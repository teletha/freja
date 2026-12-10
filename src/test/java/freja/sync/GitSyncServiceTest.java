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

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.transport.URIish;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import freja.sync.GitSyncService.Outcome;
import freja.sync.GitSyncService.Report;

class GitSyncServiceTest {

    private static final PersonIdent AUTHOR = new PersonIdent("Freja Test", "freja@example.com");

    @Test
    void schedulesOnlyAtTheTopOfAnHour() {
        ZoneId zone = ZoneId.of("Asia/Tokyo");
        Instant noon = ZonedDateTime.of(2026, 1, 1, 12, 34, 0, 0, zone).toInstant();
        Instant one = ZonedDateTime.of(2026, 1, 1, 13, 0, 0, 0, zone).toInstant();

        assertEquals(one, GitSyncService.nextHourlyRun(noon, zone));
        assertFalse(GitSyncService.isRunWindow(noon, zone));
        assertTrue(GitSyncService.isRunWindow(one, zone));
        assertTrue(GitSyncService.isRunWindow(one.plusSeconds(59), zone));
        assertFalse(GitSyncService.isRunWindow(one.plusSeconds(60), zone));
        assertEquals(one.plusSeconds(3600), GitSyncService.nextHourlyRun(one, zone));
    }

    @Test
    void discoversDirectRepositoryChildren(@TempDir Path directory) throws Exception {
        Path root = directory.resolve("projects");
        Path repository = root.resolve("repo");
        Files.createDirectories(root);
        Files.createDirectories(root.resolve("plain"));
        try (Git ignored = Git.init().setDirectory(repository.toFile()).call()) {
        }

        assertEquals(java.util.List.of(repository.toAbsolutePath().normalize()), GitSyncService.discover(root));
    }

    @Test
    void scanReportsTheCurrentState(@TempDir Path directory) throws Exception {
        Path root = directory.resolve("projects");
        Path repository = root.resolve("repo");
        Files.createDirectories(root);
        try (Git git = Git.init().setDirectory(repository.toFile()).call()) {
            write(git, repository, "tracked.txt", "one", "first");
        }
        Files.writeString(repository.resolve("untracked.txt"), "new");

        var statuses = GitSyncService.scan(root);

        assertEquals(1, statuses.size());
        var status = statuses.getFirst();
        assertFalse(status.branch().isBlank());
        assertFalse(status.clean());
        assertEquals(0, status.modified());
        assertEquals(1, status.untracked());
        assertFalse(status.upstream());
        assertEquals("SAFE", status.state());
        assertNull(status.error());
    }

    @Test
    void fastForwardsCleanRepositoriesAndFetchesDirtyOnes(@TempDir Path directory) throws Exception {
        Path remote = directory.resolve("remote.git");
        try (Git ignored = Git.init().setBare(true).setDirectory(remote.toFile()).call()) {
        }

        Path source = directory.resolve("source");
        String branch;
        try (Git git = Git.init().setDirectory(source.toFile()).call()) {
            write(git, source, "file.txt", "first", "first");
            branch = git.getRepository().getBranch();
            git.remoteAdd().setName("origin").setUri(new URIish(remote.toUri().toString())).call();
            git.push().setRemote("origin").add("refs/heads/" + branch).call();
        }
        setRemoteHead(remote, branch);

        Path projects = directory.resolve("projects");
        Path local = projects.resolve("local");
        Files.createDirectories(projects);
        try (Git ignored = Git.cloneRepository().setURI(remote.toUri().toString()).setDirectory(local.toFile()).call()) {
        }

        try (Git git = Git.open(source.toFile())) {
            write(git, source, "file.txt", "second", "second");
            git.push().setRemote("origin").add("refs/heads/" + branch).call();
        }

        Report updated = GitSyncService.run(projects);
        assertEquals(1, updated.updated());
        assertEquals("second", Files.readString(local.resolve("file.txt")));

        Files.writeString(local.resolve("file.txt"), "local change");
        try (Git git = Git.open(source.toFile())) {
            write(git, source, "file.txt", "third", "third");
            git.push().setRemote("origin").add("refs/heads/" + branch).call();
        }

        Report dirty = GitSyncService.run(projects);
        assertEquals(1, dirty.skipped());
        assertEquals("local change", Files.readString(local.resolve("file.txt")));
        assertEquals(Outcome.SKIPPED, dirty.results().getFirst().outcome());
    }

    @Test
    void leavesDivergedRepositoriesAlone(@TempDir Path directory) throws Exception {
        Path remote = directory.resolve("remote.git");
        try (Git ignored = Git.init().setBare(true).setDirectory(remote.toFile()).call()) {
        }

        Path source = directory.resolve("source");
        String branch;
        try (Git git = Git.init().setDirectory(source.toFile()).call()) {
            write(git, source, "file.txt", "first", "first");
            branch = git.getRepository().getBranch();
            git.remoteAdd().setName("origin").setUri(new URIish(remote.toUri().toString())).call();
            git.push().setRemote("origin").add("refs/heads/" + branch).call();
        }
        setRemoteHead(remote, branch);

        Path projects = directory.resolve("projects");
        Path local = projects.resolve("local");
        Files.createDirectories(projects);
        try (Git ignored = Git.cloneRepository().setURI(remote.toUri().toString()).setDirectory(local.toFile()).call()) {
        }
        try (Git git = Git.open(local.toFile())) {
            write(git, local, "local.txt", "local", "local work");
        }
        try (Git git = Git.open(source.toFile())) {
            write(git, source, "remote.txt", "remote", "remote work");
            git.push().setRemote("origin").add("refs/heads/" + branch).call();
        }

        Report report = GitSyncService.run(projects);

        assertEquals(1, report.skipped());
        assertTrue(Files.exists(local.resolve("local.txt")));
        assertFalse(Files.exists(local.resolve("remote.txt")));
    }

    private static void setRemoteHead(Path remote, String branch) throws Exception {
        try (var repository = new FileRepositoryBuilder().setGitDir(remote.toFile()).build()) {
            repository.updateRef(Constants.HEAD).link("refs/heads/" + branch);
        }
    }

    private static void write(Git git, Path directory, String name, String content, String message) throws Exception {
        Files.writeString(directory.resolve(name), content);
        git.add().addFilepattern(name).call();
        git.commit().setMessage(message).setAuthor(AUTHOR).setCommitter(AUTHOR).call();
    }
}
