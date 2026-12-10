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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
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
import laevatain.preference.Preferences;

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

    /** How one repository ended. */
    public enum Outcome {
        UPDATED, UP_TO_DATE, SKIPPED, FAILED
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

    private static final DateTimeFormatter LOG_TIME = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    private static final Path LOG = Preferences.directory().resolve("git-sync.log");

    private static final long LOG_LIMIT = 1_000_000L;

    private static final Object LOG_LOCK = new Object();

    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();

    private static final ScheduledExecutorService SCHEDULER = Executors.newSingleThreadScheduledExecutor(runnable -> daemon(runnable,
            "freja-git-sync-scheduler"));

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(runnable -> daemon(runnable, "freja-git-sync"));

    private static final AtomicBoolean STARTED = new AtomicBoolean();

    private static final AtomicBoolean RUNNING = new AtomicBoolean();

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
        return LOG;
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
            appendLog("Skipped scheduled sync at " + LOG_TIME.format(ZonedDateTime.ofInstant(now, ZoneId.systemDefault()))
                    + ": outside minute 0");
            return;
        }
        launch(true);
    }

    /** Starts one pass; the boolean records whether the caller is the hourly or manual trigger. */
    private static void launch(boolean hourly) {
        if (!RUNNING.compareAndSet(false, true)) {
            if (hourly) {
                appendLog("Skipped scheduled sync: the previous pass is still running");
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
                logReport(report);
                notifyFinished(report);
            });
        } catch (RejectedExecutionException error) {
            RUNNING.set(false);
            appendLog("Skipped sync: the service is shutting down");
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
            results.add(sync(repository, credentials));
        }
        return report(started, results);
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
            case UPDATED -> updated++;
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

    private static String message(Throwable error) {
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

    private static void logReport(Report report) {
        StringBuilder text = new StringBuilder();
        text.append(LOG_TIME.format(ZonedDateTime.ofInstant(report.finishedAt(), ZoneId.systemDefault())))
                .append(" sync ")
                .append(report.updated())
                .append(" updated, ")
                .append(report.upToDate())
                .append(" up to date, ")
                .append(report.skipped())
                .append(" skipped, ")
                .append(report.failed())
                .append(" failed")
                .append(System.lineSeparator());
        for (Result result : report.results()) {
            text.append("  ").append(result.outcome()).append(' ').append(result.repository() == null ? "-" : result.repository());
            if (result.branch() != null && !result.branch().isBlank()) {
                text.append(" [").append(result.branch()).append(']');
            }
            if (result.behind() > 0) {
                text.append(" behind ").append(result.behind());
            }
            if (result.detail() != null) {
                text.append(" - ").append(result.detail());
            }
            text.append(System.lineSeparator());
        }
        appendLog(text.toString());
    }

    private static void appendLog(String message) {
        synchronized (LOG_LOCK) {
            try {
                Files.createDirectories(LOG.getParent());
                if (Files.isRegularFile(LOG) && Files.size(LOG) > LOG_LIMIT) {
                    Files.move(LOG, LOG.resolveSibling("git-sync.old.log"), StandardCopyOption.REPLACE_EXISTING);
                }
                Files.writeString(LOG, message + (message.endsWith(System.lineSeparator()) ? "" : System.lineSeparator()),
                        StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException error) {
                kiss.I.error("freja", error);
            }
        }
    }

    private static Thread daemon(Runnable runnable, String name) {
        Thread thread = new Thread(runnable, name);
        thread.setDaemon(true);
        return thread;
    }
}
