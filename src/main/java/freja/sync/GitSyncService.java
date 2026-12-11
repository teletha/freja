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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import javax.swing.SwingUtilities;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.MergeCommand.FastForwardMode;
import org.eclipse.jgit.api.MergeResult;
import org.eclipse.jgit.api.MergeResult.MergeStatus;
import org.eclipse.jgit.api.PullResult;
import org.eclipse.jgit.api.Status;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.lib.BranchTrackingStatus;
import org.eclipse.jgit.lib.ConfigConstants;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.RepositoryState;
import org.eclipse.jgit.transport.CredentialsProvider;

import freja.setting.GitSyncSettings;
import freja.sync.GitRepositoryActions.Head;

/**
 * Keeps the configured folder's direct Git repositories up to date.
 * <p>
 * The automatic run happens only at minute 0 of an hour and never when the application starts.
 * A repository is fetched even while it has local changes, but its working tree is only updated
 * when the working tree is clean and the upstream can fast-forward. The user's Git credentials are
 * reused through {@link GitCredentials}; nothing is prompted from a background run.
 * </p>
 */
public final class GitSyncService {

    /** One result for a single repository. */
    public record Result(Path repository, String branch, Outcome outcome, int behind, String detail) {
    }

    /** The remote and full ref name of a tracking branch. */
    public record RemoteBranch(String remote, String ref) {
        public String displayName() {
            return remote + "/" + Repository.shortenRefName(ref);
        }
    }

    /** The current state of one repository, including the HEAD and changed files shown for confirmation. */
    public record RepositoryStatus(Path path, String branch, String head, int ahead, int behind, Set<String> changedPaths,
            Set<String> untrackedPaths, RemoteBranch remoteBranch, List<String> pushRemotes, boolean clean,
            boolean trackingKnown, String state, String error) {
        public RepositoryStatus {
            changedPaths = Set.copyOf(changedPaths);
            untrackedPaths = Set.copyOf(untrackedPaths);
            pushRemotes = List.copyOf(pushRemotes);
        }

        public int modified() {
            return changedPaths.size();
        }

        public int untracked() {
            return untrackedPaths.size();
        }

        public boolean upstream() {
            return remoteBranch != null;
        }

        public String upstreamBranch() {
            return upstream() ? remoteBranch.displayName() : "";
        }
    }

    /** How one repository ended. */
    public enum Outcome {
        UPDATED, PUSHED, RESTORED, UP_TO_DATE, SKIPPED, FAILED
    }

    /** The complete outcome of one synchronization pass. */
    public record Report(Instant startedAt, Instant finishedAt, int updated, int upToDate, int skipped, int failed,
            List<Result> results) {
    }

    /** Receives synchronization state on the event dispatch thread. */
    public interface Listener {
        void syncStarted();

        void syncFinished(Report report);
    }

    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();

    private static final ScheduledExecutorService SCHEDULER = Executors.newSingleThreadScheduledExecutor(runnable -> daemon(runnable,
            "freja-git-sync-scheduler"));

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(runnable -> daemon(runnable, "freja-git-sync"));

    private static final AtomicBoolean STARTED = new AtomicBoolean();

    private static final AtomicBoolean RUNNING = new AtomicBoolean();

    /** The hourly pass and individual actions share the same Git working trees. */
    private static final Object REPOSITORY_WRITE_LOCK = new Object();

    private static volatile ScheduledFuture<?> scheduled;

    private static volatile Report lastReport;

    private GitSyncService() {
    }

    /** Starts the hourly scheduler; it deliberately does not synchronize at startup. */
    public static void start() {
        if (!STARTED.compareAndSet(false, true)) {
            return;
        }
        GitSyncSettings.get().enabled.observe().to(ignored -> schedule());
        schedule();
    }

    /** Stops the scheduler and any running synchronization. */
    public static void stop() {
        STARTED.set(false);
        synchronized (GitSyncService.class) {
            if (scheduled != null) {
                scheduled.cancel(false);
                scheduled = null;
            }
        }
        SCHEDULER.shutdownNow();
        WORKER.shutdownNow();
    }

    /** Runs a synchronization immediately, regardless of the hourly schedule. */
    public static void syncNow() {
        if (STARTED.get()) {
            launch(false);
        }
    }

    /** Whether a synchronization is currently running. */
    public static boolean isRunning() {
        return RUNNING.get();
    }

    /** The last completed pass, or null before the first one. */
    public static Report lastReport() {
        return lastReport;
    }

    public static Path logFile() {
        return GitSyncLog.get().file();
    }

    public static void addListener(Listener listener) {
        if (listener != null) {
            LISTENERS.add(listener);
        }
    }

    public static void removeListener(Listener listener) {
        LISTENERS.remove(listener);
    }

    /** Schedules the next top of the hour; called after every firing as well. */
    private static synchronized void schedule() {
        if (scheduled != null) {
            scheduled.cancel(false);
            scheduled = null;
        }
        if (!STARTED.get() || !GitSyncSettings.get().enabled.get()) {
            return;
        }
        Instant now = Instant.now();
        Instant next = nextHourlyRun(now, ZoneId.systemDefault());
        long delay = Math.max(100, Duration.between(now, next).toMillis() + 50);
        scheduled = SCHEDULER.schedule(GitSyncService::onHour, delay, TimeUnit.MILLISECONDS);
    }

    private static void onHour() {
        synchronized (GitSyncService.class) {
            scheduled = null;
        }
        // Queue the next top of the hour before doing the potentially slow work. If a run takes
        // longer than an hour, the next firing sees RUNNING and skips itself.
        schedule();
        if (!GitSyncSettings.get().enabled.get()) {
            return;
        }
        Instant now = Instant.now();
        if (!isRunWindow(now, ZoneId.systemDefault())) {
            GitSyncLog.get().note("Skipped scheduled sync at " + now + ": outside minute 0");
            return;
        }
        launch(true);
    }

    /** Starts one pass; the boolean records whether the caller is the hourly or manual trigger. */
    private static void launch(boolean hourly) {
        if (!RUNNING.compareAndSet(false, true)) {
            if (hourly) {
                GitSyncLog.get().note("Skipped scheduled sync: the previous pass is still running");
            }
            return;
        }
        notifyStarted();
        try {
            WORKER.execute(() -> {
                Report report;
                try {
                    report = runConfiguredRoot();
                } catch (Throwable error) {
                    report = failedReport(error);
                } finally {
                    RUNNING.set(false);
                }
                lastReport = report;
                GitSyncLog.get().append(report);
                notifyFinished(report);
            });
        } catch (RejectedExecutionException error) {
            RUNNING.set(false);
            GitSyncLog.get().note("Skipped sync: the service is shutting down");
        }
    }

    private static Report runConfiguredRoot() {
        String configured = GitSyncSettings.get().root.get();
        if (configured == null || configured.isBlank()) {
            return report(Instant.now(), List.of(new Result(null, "", Outcome.SKIPPED, 0, "No repository folder configured")));
        }
        try {
            return run(Path.of(configured.trim()));
        } catch (RuntimeException error) {
            return failedReport(error);
        }
    }

    /** Runs one pass over the direct repositories below the given folder. */
    static Report run(Path root) {
        Instant started = Instant.now();
        List<Result> results = new ArrayList<>();
        if (root == null || !Files.isDirectory(root)) {
            results.add(new Result(root, "", Outcome.FAILED, 0, "Not a directory"));
            return report(started, results);
        }

        List<Path> repositories;
        try {
            repositories = discover(root);
        } catch (IOException error) {
            results.add(new Result(root, "", Outcome.FAILED, 0, message(error)));
            return report(started, results);
        }
        if (repositories.isEmpty()) {
            results.add(new Result(root, "", Outcome.SKIPPED, 0, "No Git repositories found"));
            return report(started, results);
        }

        CredentialsProvider credentials = new GitCredentials();
        for (Path repository : repositories) {
            synchronized (REPOSITORY_WRITE_LOCK) {
                results.add(sync(repository, credentials));
            }
        }
        return report(started, results);
    }

    /** Reads the current state of every direct repository below the folder without changing it. */
    public static List<RepositoryStatus> scan(Path root) throws IOException {
        if (root == null) {
            return List.of();
        }
        List<RepositoryStatus> repositories = new ArrayList<>();
        for (Path directory : discover(root)) {
            if (Thread.currentThread().isInterrupted()) {
                break;
            }
            repositories.add(scanRepository(directory));
        }
        return repositories;
    }

    private static RepositoryStatus scanRepository(Path directory) {
        try (Git git = Git.open(directory.toFile())) {
            Repository repository = git.getRepository();
            String state = repository.getRepositoryState().name();
            Head head = GitRepositoryActions.head(repository);
            RemoteBranch upstream = GitRepositoryActions.upstream(repository, head.branch());
            int ahead = 0;
            int behind = 0;
            BranchTrackingStatus tracking = upstream == null ? null : BranchTrackingStatus.of(repository, head.branch());
            if (tracking != null) {
                ahead = tracking.getAheadCount();
                behind = tracking.getBehindCount();
            }
            Status status = git.status().call();
            return new RepositoryStatus(directory, head.branch(), head.commit(), ahead, behind, status.getUncommittedChanges(),
                    status.getUntracked(), upstream, GitRepositoryActions.pushRemotes(repository),
                    status.isClean(), tracking != null, state, null);
        } catch (IOException | GitAPIException | RuntimeException error) {
            return new RepositoryStatus(directory, "", null, 0, 0, Set.of(), Set.of(), null, List.of(), false, false,
                    "", message(error));
        }
    }

    /** Fetches one repository without touching its working tree. */
    public static Result fetch(Path directory) {
        return runOne(() -> fetchRepository(directory, new GitCredentials(), "Fetched only"));
    }

    /** Pulls one clean repository with fast-forward only. */
    public static Result pull(Path directory) {
        return runOne(() -> pullRepository(directory, new GitCredentials()));
    }

    /** Pushes the confirmed commit without force. A first push sets the upstream on success. */
    public static Result push(RepositoryStatus expected, String firstRemote) {
        return runOne(() -> GitRepositoryActions.push(expected, firstRemote));
    }

    /** Commits the confirmed local changes and pushes the new commit without force. */
    public static Result commitAndPush(RepositoryStatus expected, String message, String firstRemote) {
        return runOne(() -> GitRepositoryActions.commitAndPush(expected, message, firstRemote));
    }

    /** Restores the confirmed tracked changes to HEAD without moving any branch. */
    public static Result restoreHead(RepositoryStatus expected) {
        return runOne(() -> GitRepositoryActions.restoreHead(expected));
    }

    private static Result runOne(Supplier<Result> operation) {
        Instant started = Instant.now();
        Result result;
        synchronized (REPOSITORY_WRITE_LOCK) {
            result = operation.get();
        }
        GitSyncLog.get().append(report(started, List.of(result)));
        return result;
    }

    private static Result fetchRepository(Path directory, CredentialsProvider credentials, String detail) {
        try (Git git = Git.open(directory.toFile())) {
            Repository repository = git.getRepository();
            String fullBranch = repository.getFullBranch();
            if (fullBranch == null || !fullBranch.startsWith(Constants.R_HEADS)) {
                return new Result(directory, "", Outcome.SKIPPED, 0, "Detached HEAD");
            }
            String branch = Repository.shortenRefName(fullBranch);
            String remote = repository.getConfig().getString(ConfigConstants.CONFIG_BRANCH_SECTION, branch,
                    ConfigConstants.CONFIG_KEY_REMOTE);
            String merge = repository.getConfig().getString(ConfigConstants.CONFIG_BRANCH_SECTION, branch,
                    ConfigConstants.CONFIG_KEY_MERGE);
            if (remote == null || merge == null || ".".equals(remote)) {
                return new Result(directory, branch, Outcome.SKIPPED, 0, "No remote upstream");
            }
            git.fetch().setRemote(remote).setTimeout(60).setCredentialsProvider(credentials).call();
            BranchTrackingStatus tracking = BranchTrackingStatus.of(repository, branch);
            return new Result(directory, branch, Outcome.SKIPPED, tracking == null ? 0 : tracking.getBehindCount(),
                    detail);
        } catch (IOException | GitAPIException | RuntimeException error) {
            return new Result(directory, "", Outcome.FAILED, 0, message(error));
        }
    }

    private static Result pullRepository(Path directory, CredentialsProvider credentials) {
        try (Git git = Git.open(directory.toFile())) {
            Repository repository = git.getRepository();
            RepositoryState state = repository.getRepositoryState();
            if (state != RepositoryState.SAFE) {
                return new Result(directory, "", Outcome.SKIPPED, 0, "Repository is busy: " + state.name());
            }
            String fullBranch = repository.getFullBranch();
            if (fullBranch == null || !fullBranch.startsWith(Constants.R_HEADS)) {
                return new Result(directory, "", Outcome.SKIPPED, 0, "Detached HEAD");
            }
            String branch = Repository.shortenRefName(fullBranch);
            String remote = repository.getConfig().getString(ConfigConstants.CONFIG_BRANCH_SECTION, branch,
                    ConfigConstants.CONFIG_KEY_REMOTE);
            String merge = repository.getConfig().getString(ConfigConstants.CONFIG_BRANCH_SECTION, branch,
                    ConfigConstants.CONFIG_KEY_MERGE);
            if (remote == null || merge == null || ".".equals(remote)) {
                return new Result(directory, branch, Outcome.SKIPPED, 0, "No remote upstream");
            }
            Status status = git.status().call();
            if (!status.isClean()) {
                return fetchRepository(directory, credentials, "Local changes; fetched only");
            }
            PullResult pulled = git.pull()
                    .setRemote(remote)
                    .setRebase(false)
                    .setFastForward(FastForwardMode.FF_ONLY)
                    .setTimeout(60)
                    .setCredentialsProvider(credentials)
                    .call();
            MergeResult mergeResult = pulled.getMergeResult();
            MergeStatus mergeStatus = mergeResult == null ? null : mergeResult.getMergeStatus();
            if (mergeStatus == MergeStatus.FAST_FORWARD) {
                return new Result(directory, branch, Outcome.UPDATED, 0, null);
            }
            if (mergeStatus == MergeStatus.ALREADY_UP_TO_DATE) {
                return new Result(directory, branch, Outcome.UP_TO_DATE, 0, null);
            }
            if (mergeStatus == MergeStatus.ABORTED) {
                return new Result(directory, branch, Outcome.SKIPPED, 0, "Not fast-forward");
            }
            return new Result(directory, branch, Outcome.FAILED, 0, "Merge ended with " + mergeStatus);
        } catch (IOException | GitAPIException | RuntimeException error) {
            return new Result(directory, "", Outcome.FAILED, 0, message(error));
        }
    }

    /** The root itself when it is a repository, otherwise its direct repository children. */
    static List<Path> discover(Path root) throws IOException {
        Path normalized = root.toAbsolutePath().normalize();
        if (isRepository(normalized)) {
            return List.of(normalized);
        }
        Set<Path> found = new LinkedHashSet<>();
        try (var children = Files.list(normalized)) {
            children.filter(Files::isDirectory).map(path -> path.toAbsolutePath().normalize()).filter(GitSyncService::isRepository)
                    .sorted().forEach(found::add);
        }
        return List.copyOf(found);
    }

    private static boolean isRepository(Path folder) {
        return Files.exists(folder.resolve(Constants.DOT_GIT));
    }

    private static Result sync(Path directory, CredentialsProvider credentials) {
        try (Git git = Git.open(directory.toFile())) {
            Repository repository = git.getRepository();
            RepositoryState state = repository.getRepositoryState();
            if (state != RepositoryState.SAFE) {
                return new Result(directory, "", Outcome.SKIPPED, 0, "Repository is busy: " + state.name());
            }

            String fullBranch = repository.getFullBranch();
            if (fullBranch == null || !fullBranch.startsWith(Constants.R_HEADS)) {
                return new Result(directory, "", Outcome.SKIPPED, 0, "Detached HEAD");
            }
            String branch = Repository.shortenRefName(fullBranch);
            String remote = repository.getConfig().getString(ConfigConstants.CONFIG_BRANCH_SECTION, branch,
                    ConfigConstants.CONFIG_KEY_REMOTE);
            String merge = repository.getConfig().getString(ConfigConstants.CONFIG_BRANCH_SECTION, branch,
                    ConfigConstants.CONFIG_KEY_MERGE);
            if (remote == null || merge == null) {
                return new Result(directory, branch, Outcome.SKIPPED, 0, "No upstream branch");
            }
            if (".".equals(remote)) {
                return new Result(directory, branch, Outcome.SKIPPED, 0, "Local upstream only");
            }

            Status status = git.status().call();
            if (!status.isClean()) {
                git.fetch().setRemote(remote).setTimeout(60).setCredentialsProvider(credentials).call();
                BranchTrackingStatus tracking = BranchTrackingStatus.of(repository, branch);
                int behind = tracking == null ? 0 : tracking.getBehindCount();
                return new Result(directory, branch, Outcome.SKIPPED, behind, "Local changes; fetched only");
            }
            if (!GitSyncSettings.get().autoPull.get()) {
                return fetchRepository(directory, credentials, "Automatic update disabled; fetched only");
            }

            PullResult pulled = git.pull()
                    .setRemote(remote)
                    .setRebase(false)
                    .setFastForward(FastForwardMode.FF_ONLY)
                    .setTimeout(60)
                    .setCredentialsProvider(credentials)
                    .call();
            MergeResult mergeResult = pulled.getMergeResult();
            MergeStatus mergeStatus = mergeResult == null ? null : mergeResult.getMergeStatus();
            if (mergeStatus == MergeStatus.FAST_FORWARD) {
                return new Result(directory, branch, Outcome.UPDATED, 0, null);
            }
            if (mergeStatus == MergeStatus.ALREADY_UP_TO_DATE) {
                return new Result(directory, branch, Outcome.UP_TO_DATE, 0, null);
            }
            if (mergeStatus == MergeStatus.ABORTED) {
                return new Result(directory, branch, Outcome.SKIPPED, 0, "Not fast-forward");
            }
            return new Result(directory, branch, Outcome.FAILED, 0, "Merge ended with " + mergeStatus);
        } catch (IOException | GitAPIException | RuntimeException error) {
            return new Result(directory, "", Outcome.FAILED, 0, message(error));
        }
    }

    private static Report report(Instant started, List<Result> results) {
        int updated = 0;
        int upToDate = 0;
        int skipped = 0;
        int failed = 0;
        for (Result result : results) {
            switch (result.outcome()) {
            case UPDATED, PUSHED, RESTORED -> updated++;
            case UP_TO_DATE -> upToDate++;
            case SKIPPED -> skipped++;
            case FAILED -> failed++;
            }
        }
        return new Report(started, Instant.now(), updated, upToDate, skipped, failed, List.copyOf(results));
    }

    private static Report failedReport(Throwable error) {
        return report(Instant.now(), List.of(new Result(null, "", Outcome.FAILED, 0, message(error))));
    }

    static String message(Throwable error) {
        String text = error.getMessage();
        return text == null || text.isBlank() ? error.getClass().getSimpleName() : text;
    }

    /** The next whole hour strictly after {@code now}. */
    static Instant nextHourlyRun(Instant now, ZoneId zone) {
        return ZonedDateTime.ofInstant(now, zone).truncatedTo(ChronoUnit.HOURS).plusHours(1).toInstant();
    }

    /** True while a delayed task is still allowed to run, i.e. inside the promised 0th minute. */
    static boolean isRunWindow(Instant now, ZoneId zone) {
        return ZonedDateTime.ofInstant(now, zone).getMinute() == 0;
    }

    private static void notifyStarted() {
        SwingUtilities.invokeLater(() -> {
            for (Listener listener : LISTENERS) {
                try {
                    listener.syncStarted();
                } catch (RuntimeException ignored) {
                    // A broken listener must not break the synchronizer.
                }
            }
        });
    }

    private static void notifyFinished(Report report) {
        SwingUtilities.invokeLater(() -> {
            for (Listener listener : LISTENERS) {
                try {
                    listener.syncFinished(report);
                } catch (RuntimeException ignored) {
                    // A broken listener must not break the synchronizer.
                }
            }
        });
    }

    private static Thread daemon(Runnable runnable, String name) {
        Thread thread = new Thread(runnable, name);
        thread.setDaemon(true);
        return thread;
    }
}
