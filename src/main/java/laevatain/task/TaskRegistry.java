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

import java.time.Duration;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import javax.swing.SwingUtilities;
import javax.swing.Timer;

/** The shared collection of submitted tasks which backs the progress view and status badges. */
public final class TaskRegistry {

    private static final TaskRegistry GLOBAL = new TaskRegistry();

    /** How long a finished task stays visible before the view drops it. */
    private static final Duration FINISHED_LINGER = Duration.ofSeconds(3);

    private final Map<Task<?>, Timer> removals = new HashMap<>();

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
        if (task != null && task.state().isTerminal()) {
            lingerThenRemove(task);
        }
    }

    /** Removes a task from the registry. */
    public void remove(Task<?> task) {
        cancelRemoval(task);
        if (tasks.remove(task)) {
            publish();
        }
    }

    /** Immediately removes all finished tasks, e.g. when the user clears the view. */
    public void clearFinished() {
        for (Task<?> task : List.copyOf(tasks)) {
            if (task.state().isTerminal()) {
                cancelRemoval(task);
                tasks.remove(task);
            }
        }
        publish();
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
        if (task.state().isTerminal()) {
            lingerThenRemove(task);
        }
        if (SwingUtilities.isEventDispatchThread()) {
            publishNow();
        } else {
            publish();
        }
    }

    /** Keeps a completed row briefly, then drops it so the view only shows live work. */
    private void lingerThenRemove(Task<?> task) {
        if (SwingUtilities.isEventDispatchThread()) {
            lingerOnEdt(task);
        } else {
            SwingUtilities.invokeLater(() -> lingerOnEdt(task));
        }
    }

    private void lingerOnEdt(Task<?> task) {
        if (!tasks.contains(task) || removals.containsKey(task) || !task.state().isTerminal()) {
            return;
        }
        Timer timer = new Timer((int) FINISHED_LINGER.toMillis(), event -> {
            removals.remove(task);
            remove(task);
        });
        timer.setRepeats(false);
        removals.put(task, timer);
        timer.start();
    }

    private void cancelRemoval(Task<?> task) {
        Timer timer = removals.remove(task);
        if (timer != null) {
            timer.stop();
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
