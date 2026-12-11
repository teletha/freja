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

import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import javax.swing.SwingUtilities;

/** The shared collection of submitted tasks which backs the progress view and status badges. */
public final class TaskRegistry {

    private static final TaskRegistry GLOBAL = new TaskRegistry();

    private final List<Task<?>> tasks = new CopyOnWriteArrayList<>();

    private final List<Consumer<List<Task<?>>>> listeners = new CopyOnWriteArrayList<>();

    private final AtomicBoolean publishPending = new AtomicBoolean();

    private TaskRegistry() {
    }

    /** @return the process-wide registry */
    public static TaskRegistry global() {
        return GLOBAL;
    }

    /** @return a snapshot with active tasks first and newer tasks above older ones */
    public List<Task<?>> tasks() {
        return tasks.stream().sorted(Comparator.comparing((Task<?> task) -> task.state().isActive() ? 0 : 1)
                .thenComparing((Task<?> left, Task<?> right) -> Long.compare(right.sequence(), left.sequence()))).toList();
    }

    /** @return the number of tasks which are waiting to run or running */
    public int activeCount() {
        return (int) tasks.stream().filter(task -> task.state().isActive()).count();
    }

    /** @return the number of finished tasks still kept by the registry */
    public int finishedCount() {
        return tasks.size() - activeCount();
    }

    /** Adds a task to the registry. Duplicate registrations are ignored. */
    public void add(Task<?> task) {
        if (task != null && !tasks.contains(task)) {
            tasks.add(task);
            publish();
        }
    }

    /** Removes a task from the registry. */
    public void remove(Task<?> task) {
        if (tasks.remove(task)) {
            publish();
        }
    }

    /** Removes all finished tasks so the view only keeps relevant history. */
    public void clearFinished() {
        if (tasks.removeIf(task -> task.state().isTerminal())) {
            publish();
        }
    }

    /** Requests cancellation of every registered task. */
    public void cancelAll() {
        tasks.forEach(Task::cancel);
        publish();
    }

    /**
     * Subscribes to registry changes. The listener is called on the event dispatch thread with a
     * snapshot of the current tasks, and receives an initial callback when registered.
     */
    public Task.Subscription onChanged(Consumer<List<Task<?>>> listener) {
        listeners.add(listener);
        publish();
        return () -> listeners.remove(listener);
    }

    /** Called by tasks whenever their state or progress changed. */
    void changed(Task<?> task) {
        if (SwingUtilities.isEventDispatchThread()) {
            publishNow();
        } else {
            publish();
        }
    }

    private void publish() {
        if (!publishPending.compareAndSet(false, true)) {
            return;
        }
        SwingUtilities.invokeLater(() -> {
            publishPending.set(false);
            publishNow();
        });
    }

    private void publishNow() {
        List<Task<?>> snapshot = tasks();
        for (Consumer<List<Task<?>>> listener : listeners) {
            try {
                listener.accept(snapshot);
            } catch (RuntimeException ignored) {
                // A broken view must not prevent other views from updating.
            }
        }
    }
}
