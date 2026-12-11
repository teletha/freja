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

/** A progress snapshot: {@code done} units of {@code total}, plus a human readable status. */
public record TaskProgress(long done, long total, String message) {

    /** The initial state of every task, where the amount of work is not known yet. */
    public static final TaskProgress INDETERMINATE = new TaskProgress(0, -1, null);

    /** @return true when the total is unknown and a progress bar should be indeterminate */
    public boolean indeterminate() {
        return total <= 0;
    }

    /** @return the completion percentage in {@code 0..100}, or -1 when indeterminate */
    public int percent() {
        if (indeterminate()) {
            return -1;
        }
        return (int) Math.clamp(Math.round(done * 100d / total), 0, 100);
    }

    /** @return the completion ratio in {@code 0..1}, or 0 when indeterminate */
    public double fraction() {
        return indeterminate() ? 0 : Math.clamp((double) done / total, 0, 1);
    }

    /** @return a copy with the given status message */
    public TaskProgress withMessage(String text) {
        return new TaskProgress(done, total, text);
    }

    /** @return the status message, never null */
    public String status() {
        return message == null ? "" : message;
    }
}
