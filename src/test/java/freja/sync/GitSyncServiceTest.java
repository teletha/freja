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
import org.eclipse.jgit.lib.ObjectId;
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

    @Test
    void firstPushPublishesOnlyTheSelectedBranchAndSetsItsUpstream(@TempDir Path directory) throws Exception {
        Path remote = directory.resolve("remote.git");
        Path local = directory.resolve("local");
        try (Git bare = Git.init().setBare(true).setDirectory(remote.toFile()).call();
                Git git = Git.init().setDirectory(local.toFile()).call()) {
            write(git, local, "file.txt", "committed", "first");
            var head = git.getRepository().exactRef(Constants.HEAD);
            git.branchCreate().setName("other").call();
            git.remoteAdd().setName("publish").setUri(new URIish(remote.toUri().toString())).call();
            var config = git.getRepository().getConfig();
            config.setString("remote", "publish", "push", "refs/heads/*:refs/heads/*");
            config.save();
            Files.writeString(local.resolve("file.txt"), "uncommitted");

            var before = GitSyncService.scan(local).getFirst();
            assertFalse(before.upstream());
            assertTrue(before.pushRemotes().contains("publish"));
            assertEquals(Outcome.PUSHED, GitRepositoryActions.push(before, "publish").outcome());
            assertEquals(head.getObjectId(), bare.getRepository().resolve(head.getLeaf().getName()));
            assertNull(bare.getRepository().resolve("refs/heads/other"));
            assertEquals("uncommitted", Files.readString(local.resolve("file.txt")));

            var after = GitSyncService.scan(local).getFirst();
            assertEquals("publish/" + before.branch(), after.upstreamBranch());
            assertEquals(Outcome.UP_TO_DATE, GitRepositoryActions.push(after, null).outcome());
        }
    }

    @Test
    void commitAndPushCommitsEveryLocalChangeAndPushesTheNewCommit(@TempDir Path directory) throws Exception {
        Path remote = directory.resolve("remote.git");
        Path local = directory.resolve("local");
        try (Git ignored = Git.init().setBare(true).setDirectory(remote.toFile()).call()) {
        }
        try (Git git = Git.init().setDirectory(local.toFile()).call()) {
            write(git, local, "file.txt", "first", "first");
            write(git, local, "deleted.txt", "remove me", "add a second file");
            String branch = git.getRepository().getBranch();
            git.remoteAdd().setName("origin").setUri(new URIish(remote.toUri().toString())).call();

            var beforePush = GitSyncService.scan(local).getFirst();
            assertEquals(Outcome.PUSHED, GitRepositoryActions.push(beforePush, "origin").outcome());

            Files.writeString(local.resolve("file.txt"), "second");
            Files.writeString(local.resolve("added.txt"), "new");
            Files.delete(local.resolve("deleted.txt"));

            var beforeCommit = GitSyncService.scan(local).getFirst();
            assertEquals(2, beforeCommit.modified());
            assertEquals(1, beforeCommit.untracked());

            var result = GitRepositoryActions.commitAndPush(beforeCommit, "commit and push", null);

            assertEquals(Outcome.PUSHED, result.outcome());
            ObjectId localHead;
            try (Git current = Git.open(local.toFile())) {
                localHead = current.getRepository().resolve(Constants.HEAD);
                assertTrue(current.status().call().isClean());
                assertEquals("commit and push", current.log().call().iterator().next().getFullMessage());
            }
            try (var repository = new FileRepositoryBuilder().setGitDir(remote.toFile()).build()) {
                assertEquals(localHead, repository.resolve("refs/heads/" + branch));
            }
        }
    }

    @Test
    void commitAndPushCanCreateTheFirstCommit(@TempDir Path directory) throws Exception {
        Path remote = directory.resolve("remote.git");
        Path local = directory.resolve("local");
        try (Git ignored = Git.init().setBare(true).setDirectory(remote.toFile()).call()) {
        }
        try (Git git = Git.init().setDirectory(local.toFile()).call()) {
            Files.writeString(local.resolve("file.txt"), "first");
            git.remoteAdd().setName("origin").setUri(new URIish(remote.toUri().toString())).call();

            var before = GitSyncService.scan(local).getFirst();
            assertNull(before.head());
            assertEquals(1, before.untracked());

            var result = GitRepositoryActions.commitAndPush(before, "initial commit", "origin");

            assertEquals(Outcome.PUSHED, result.outcome());
            ObjectId localHead;
            try (Git current = Git.open(local.toFile())) {
                localHead = current.getRepository().resolve(Constants.HEAD);
                assertEquals("initial commit", current.log().call().iterator().next().getFullMessage());
            }
            assertEquals("origin/" + before.branch(), GitSyncService.scan(local).getFirst().upstreamBranch());
            try (var repository = new FileRepositoryBuilder().setGitDir(remote.toFile()).build()) {
                assertEquals(localHead, repository.resolve("refs/heads/" + before.branch()));
            }
        }
    }

    @Test
    void commitAndPushSkipsWhenTheFilesChangedAfterConfirmation(@TempDir Path directory) throws Exception {
        Path remote = directory.resolve("remote.git");
        Path local = directory.resolve("local");
        try (Git ignored = Git.init().setBare(true).setDirectory(remote.toFile()).call()) {
        }
        try (Git git = Git.init().setDirectory(local.toFile()).call()) {
            write(git, local, "file.txt", "first", "first");
            git.remoteAdd().setName("origin").setUri(new URIish(remote.toUri().toString())).call();
            Files.writeString(local.resolve("file.txt"), "second");

            var before = GitSyncService.scan(local).getFirst();
            Files.writeString(local.resolve("added.txt"), "new");

            var result = GitRepositoryActions.commitAndPush(before, "message", "origin");

            assertEquals(Outcome.SKIPPED, result.outcome());
            assertEquals(ObjectId.fromString(before.head()), git.getRepository().resolve(Constants.HEAD));
            assertEquals("second", Files.readString(local.resolve("file.txt")));
            assertTrue(Files.exists(local.resolve("added.txt")));
        }
    }

    @Test
    void aRejectedCommitAndPushKeepsTheLocalCommit(@TempDir Path directory) throws Exception {
        Path remote = directory.resolve("remote.git");
        Path source = directory.resolve("source");
        Path local = directory.resolve("local");
        try (Git bare = Git.init().setBare(true).setDirectory(remote.toFile()).call();
                Git original = Git.init().setDirectory(source.toFile()).call();
                Git unpublished = Git.init().setDirectory(local.toFile()).call()) {
            write(original, source, "file.txt", "remote", "remote commit");
            String localBranch = unpublished.getRepository().getFullBranch();
            original.remoteAdd().setName("origin").setUri(new URIish(remote.toUri().toString())).call();
            original.push().setRemote("origin").add(original.getRepository().getFullBranch() + ":" + localBranch).call();
            unpublished.remoteAdd().setName("origin").setUri(new URIish(remote.toUri().toString())).call();
            ObjectId remoteCommit = bare.getRepository().resolve(localBranch);
            Files.writeString(local.resolve("file.txt"), "local change");

            var before = GitSyncService.scan(local).getFirst();
            var result = GitRepositoryActions.commitAndPush(before, "local commit", "origin");

            assertEquals(Outcome.FAILED, result.outcome());
            String localCommit = unpublished.getRepository().resolve(Constants.HEAD).name();
            assertTrue(result.detail().contains(localCommit.substring(0, 7)));
            assertEquals("local commit", unpublished.log().call().iterator().next().getFullMessage());
            assertEquals(remoteCommit, bare.getRepository().resolve(localBranch));
            assertFalse(GitSyncService.scan(local).getFirst().upstream());
        }
    }

    @Test
    void aRejectedFirstPushLeavesTheRemoteAndUpstreamAlone(@TempDir Path directory) throws Exception {
        Path remote = directory.resolve("remote.git");
        Path source = directory.resolve("source");
        Path local = directory.resolve("local");
        try (Git bare = Git.init().setBare(true).setDirectory(remote.toFile()).call();
                Git original = Git.init().setDirectory(source.toFile()).call();
                Git unpublished = Git.init().setDirectory(local.toFile()).call()) {
            write(original, source, "file.txt", "remote", "remote commit");
            write(unpublished, local, "file.txt", "local", "local commit");
            var localBranch = unpublished.getRepository().getFullBranch();
            original.remoteAdd().setName("origin").setUri(new URIish(remote.toUri().toString())).call();
            original.push().setRemote("origin").add(original.getRepository().getFullBranch() + ":" + localBranch).call();
            unpublished.remoteAdd().setName("origin").setUri(new URIish(remote.toUri().toString())).call();
            var remoteCommit = bare.getRepository().resolve(localBranch);
            assertNotNull(remoteCommit);

            var before = GitSyncService.scan(local).getFirst();
            assertEquals(Outcome.FAILED, GitRepositoryActions.push(before, "origin").outcome());
            assertEquals(remoteCommit, bare.getRepository().resolve(localBranch));
            assertFalse(GitSyncService.scan(local).getFirst().upstream());
        }
    }

    @Test
    void restoringHeadDiscardsTrackedChangesAndKeepsOtherFiles(@TempDir Path local) throws Exception {
        try (Git git = Git.init().setDirectory(local.toFile()).call()) {
            write(git, local, "file.txt", "committed", "add file");
            write(git, local, "deleted.txt", "original", "add another file");
            write(git, local, ".gitignore", "*.local\n", "add ignores");
            var head = git.getRepository().resolve(Constants.HEAD);
            Files.writeString(local.resolve("file.txt"), "staged");
            Files.writeString(local.resolve("added.txt"), "staged addition");
            git.add().addFilepattern("file.txt").addFilepattern("added.txt").call();
            git.rm().addFilepattern("deleted.txt").call();
            Files.writeString(local.resolve("file.txt"), "unstaged");
            Files.writeString(local.resolve("untracked.txt"), "keep");
            Files.writeString(local.resolve("ignored.local"), "keep");

            var before = GitSyncService.scan(local).getFirst();
            assertEquals(3, before.modified());
            assertEquals(Outcome.RESTORED, GitRepositoryActions.restoreHead(before).outcome());
            assertEquals(head, git.getRepository().resolve(Constants.HEAD));
            assertEquals("committed", Files.readString(local.resolve("file.txt")));
            assertEquals("original", Files.readString(local.resolve("deleted.txt")));
            assertFalse(Files.exists(local.resolve("added.txt")));
            assertEquals("keep", Files.readString(local.resolve("untracked.txt")));
            assertEquals("keep", Files.readString(local.resolve("ignored.local")));
            assertTrue(git.status().call().getUncommittedChanges().isEmpty());
        }
    }

    @Test
    void restoreDoesNotOverwriteAnIgnoredFileAtAHeadPath(@TempDir Path local) throws Exception {
        try (Git git = Git.init().setDirectory(local.toFile()).call()) {
            write(git, local, "occupied.txt", "committed", "add file");
            write(git, local, ".gitignore", "occupied.txt\n", "add ignores");
            git.rm().addFilepattern("occupied.txt").call();
            Files.writeString(local.resolve("occupied.txt"), "ignored after staging deletion");
            Files.writeString(local.resolve(".gitignore"), "occupied.txt\nother.txt\n");

            var before = GitSyncService.scan(local).getFirst();
            assertEquals(Outcome.SKIPPED, GitRepositoryActions.restoreHead(before).outcome());
            assertEquals("ignored after staging deletion", Files.readString(local.resolve("occupied.txt")));
            assertEquals("occupied.txt\nother.txt\n", Files.readString(local.resolve(".gitignore")));
            assertTrue(git.status().call().getRemoved().contains("occupied.txt"));
        }
    }

    @Test
    void restoreKeepsUntrackedFilesInsideAConflictingDirectory(@TempDir Path local) throws Exception {
        try (Git git = Git.init().setDirectory(local.toFile()).call()) {
            write(git, local, "occupied", "committed file", "first");
            Path occupied = local.resolve("occupied");
            Files.delete(occupied);
            Files.createDirectory(occupied);
            Path untracked = Files.writeString(occupied.resolve("new.txt"), "keep");

            var before = GitSyncService.scan(local).getFirst();
            assertEquals(Outcome.SKIPPED, GitRepositoryActions.restoreHead(before).outcome());
            assertEquals("keep", Files.readString(untracked));
        }
    }

    @Test
    void restoreRequiresTheSameHeadThatWasConfirmed(@TempDir Path local) throws Exception {
        try (Git git = Git.init().setDirectory(local.toFile()).call()) {
            write(git, local, "file.txt", "committed", "first");
            Files.writeString(local.resolve("file.txt"), "uncommitted");
            var before = GitSyncService.scan(local).getFirst();
            write(git, local, "second.txt", "another commit", "second");
            var newHead = git.getRepository().resolve(Constants.HEAD);

            assertEquals(Outcome.SKIPPED, GitRepositoryActions.restoreHead(before).outcome());
            assertEquals(newHead, git.getRepository().resolve(Constants.HEAD));
            assertEquals("uncommitted", Files.readString(local.resolve("file.txt")));
        }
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
