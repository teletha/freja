/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.task;

/**
 * The handle a running task receives. Reporting progress through this context is thread safe;
 * notifications are coalesced and delivered to the event dispatch thread.
 */
public interface TaskContext {

    /** Reports the amount of completed work. A non-positive total means indeterminate progress. */
    void progress(long done, long total, String message);

    /** Reports progress without changing the status message. */
    default void progress(long done, long total) {
        progress(done, total, null);
    }

    /** Changes the status message without changing the progress values. */
    void message(String message);

    /** Changes the title, for example when a multi-phase task moves to its next phase. */
    void title(String title);

    /** @return true when cancellation has been requested */
    boolean isCancelled();

    /**
     * Stops at the next checkpoint when cancellation has been requested, and also reacts to a
     * thread interrupt. Call this between files, posts or repositories rather than relying on
     * interruptible I/O alone.
     */
    void checkCancelled();
}
