/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package freja.sync;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.ConfigConstants;
import org.eclipse.jgit.transport.URIish;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import freja.sync.GitSyncEngine.Outcome;
import freja.sync.GitSyncEngine.Result;
import freja.sync.GitSyncEngine.Side;

class GitSyncEngineTest {

    @Test
    void commitsLocalChangesWithConventionalMessage() {
        assertEquals("docs(sync): update README.md", GitSyncEngine.commitMessage(List.of("README.md")));
        assertEquals("chore(sync): update 2 files", GitSyncEngine.commitMessage(List.of("a.txt", "b.txt")));
    }

    @Test
    void synchronizesBothSidesBeyondFastForward(@TempDir Path directory) throws Exception {
        Path workspace = Files.createDirectories(directory.resolve(UUID.randomUUID().toString()));
        Path bare = workspace.resolve("bare.git");
        Path local = workspace.resolve("local");
        try (Git ignored = Git.init().setBare(true).setDirectory(bare.toFile()).call()) {
        }
        try (Git git = Git.init().setDirectory(local.toFile()).call()) {
            Files.writeString(local.resolve("base.txt"), "base\n");
            Files.writeString(local.resolve("local.txt"), "local\n");
            git.add().addFilepattern(".").call();
            git.commit().setMessage("chore: initial").call();
            String branch = git.getRepository().getBranch();
            git.remoteAdd().setName("origin").setUri(new URIish(bare.toUri().toString())).call();
            git.push().setRemote("origin").setRefSpecs(new org.eclipse.jgit.transport.RefSpec(
                    "refs/heads/" + branch + ":refs/heads/" + branch)).call();
            upstream(git, branch);
        }
        Path second = workspace.resolve("second");
        try (Git ignored = Git.cloneRepository().setURI(bare.toUri().toString()).setDirectory(second.toFile()).call()) {
        }
        try (Git git = Git.open(second.toFile())) {
            Files.writeString(second.resolve("remote.txt"), "remote\n");
            git.add().addFilepattern(".").call();
            git.commit().setMessage("docs: add remote note").call();
            git.push().call();
        }
        try (Git ignored = Git.open(local.toFile())) {
            Files.writeString(local.resolve("local2.txt"), "new local\n");
        }

        Result result = GitSyncEngine.synchronize(local);

        assertEquals(Outcome.SYNCED, result.outcome(), result.detail());
        assertTrue(Files.exists(local.resolve("remote.txt")));
        assertTrue(Files.exists(local.resolve("local2.txt")));
        try (Git git = Git.open(local.toFile())) {
            assertTrue(git.status().call().isClean());
        }
        String branch = GitSyncEngine.branch(local);
        try (Git git = Git.open(bare.toFile())) {
            assertEquals(git.getRepository().resolve("refs/heads/" + branch).name(), GitSyncEngine.head(local).name());
        }
    }

    @Test
    void asksForSideChoiceOnTextConflictAndFinishesAfterChoose(@TempDir Path directory) throws Exception {
        Path workspace = Files.createDirectories(directory.resolve(UUID.randomUUID().toString()));
        Path bare = workspace.resolve("bare.git");
        Path local = workspace.resolve("local");
        try (Git ignored = Git.init().setBare(true).setDirectory(bare.toFile()).call()) {
        }
        try (Git git = Git.init().setDirectory(local.toFile()).call()) {
            Files.writeString(local.resolve("shared.txt"), "one\ntwo\nthree\n");
            git.add().addFilepattern(".").call();
            git.commit().setMessage("chore: initial").call();
            String branch = git.getRepository().getBranch();
            git.remoteAdd().setName("origin").setUri(new URIish(bare.toUri().toString())).call();
            git.push().setRemote("origin").setRefSpecs(new org.eclipse.jgit.transport.RefSpec(
                    "refs/heads/" + branch + ":refs/heads/" + branch)).call();
            upstream(git, branch);
        }
        Path second = workspace.resolve("second");
        try (Git ignored = Git.cloneRepository().setURI(bare.toUri().toString()).setDirectory(second.toFile()).call()) {
        }
        try (Git git = Git.open(second.toFile())) {
            Files.writeString(second.resolve("shared.txt"), "one\nremote\ntwo\nthree\n");
            git.add().addFilepattern(".").call();
            git.commit().setMessage("docs: remote edit").call();
            git.push().call();
        }
        try (Git ignored = Git.open(local.toFile())) {
            Files.writeString(local.resolve("shared.txt"), "one\nlocal\ntwo\nthree\n");
        }

        Result conflict = GitSyncEngine.synchronize(local);

        assertEquals(Outcome.CONFLICT, conflict.outcome(), conflict.detail());
        assertEquals(1, conflict.conflicts().size());
        assertEquals("shared.txt", conflict.conflicts().getFirst().path());
        assertTrue(Files.readString(local.resolve("shared.txt")).contains("local"));

        GitSyncPending.choose(local, "shared.txt", Side.REMOTE);
        Result resolved = GitSyncEngine.synchronize(local);

        assertEquals(Outcome.SYNCED, resolved.outcome(), resolved.detail());
        String content = Files.readString(local.resolve("shared.txt"));
        assertTrue(content.contains("remote"), content);
        assertTrue(!content.contains("<<<<<<<"), content);
        try (Git git = Git.open(local.toFile())) {
            assertTrue(git.status().call().isClean());
        }
        String branch = GitSyncEngine.branch(local);
        try (Git git = Git.open(bare.toFile())) {
            assertEquals(git.getRepository().resolve("refs/heads/" + branch).name(), GitSyncEngine.head(local).name());
        }
    }

    private static void upstream(Git git, String branch) {
        var config = git.getRepository().getConfig();
        config.setString(ConfigConstants.CONFIG_BRANCH_SECTION, branch, ConfigConstants.CONFIG_KEY_REMOTE, "origin");
        config.setString(ConfigConstants.CONFIG_BRANCH_SECTION, branch, ConfigConstants.CONFIG_KEY_MERGE,
                "refs/heads/" + branch);
        try {
            config.save();
        } catch (Exception error) {
            throw new RuntimeException(error);
        }
    }
}
