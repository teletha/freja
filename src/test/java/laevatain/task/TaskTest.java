/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License").
 * You may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

class TaskTest {

    @Test
    void publishesProgressAndCompletionOnTheEventDispatchThread() throws Exception {
        AtomicReference<TaskState> lastState = new AtomicReference<>();
        AtomicBoolean onEdt = new AtomicBoolean();
        Task<Integer> task = Task.of("addition", context -> {
            for (int index = 1; index <= 4; index++) {
                context.progress(index, 4, "step " + index);
            }
            return 42;
        });
        task.onState(state -> {
            lastState.set(state);
            onEdt.set(SwingUtilities.isEventDispatchThread());
        });
        CountDownLatch completed = new CountDownLatch(1);
        task.onDone(ignored -> completed.countDown());

        task.run();

        assertEquals(TaskState.SUCCEEDED, task.state());
        assertEquals(42, task.result().join());
        assertEquals(4, task.progress().done());
        assertEquals(100, task.progress().percent());
        assertTrue(completed.await(5, TimeUnit.SECONDS));
        assertSame(TaskState.SUCCEEDED, lastState.get());
        assertTrue(onEdt.get());
    }

    @Test
    void cancellationStopsAtTheNextCheckpoint() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch stopped = new CountDownLatch(1);
        Task<Void> task = Task.run("cancellable", context -> {
            started.countDown();
            try {
                while (true) {
                    context.checkCancelled();
                    Thread.sleep(2);
                }
            } finally {
                stopped.countDown();
            }
        });
        Thread worker = new Thread(task::run, "task-test-cancel");
        worker.setDaemon(true);
        worker.start();
        assertTrue(started.await(5, TimeUnit.SECONDS));

        assertTrue(task.cancel());
        assertFalse(task.cancel());
        assertTrue(stopped.await(5, TimeUnit.SECONDS));
        worker.join(5000);
        assertEquals(TaskState.CANCELLED, task.state());
        assertTrue(task.result().isCompletedExceptionally());
    }

    @Test
    void aFailureIsKeptAsTheTaskError() {
        IllegalStateException failure = new IllegalStateException("broken");
        Task<Void> task = Task.run("failing", context -> {
            throw failure;
        });

        task.run();

        assertEquals(TaskState.FAILED, task.state());
        assertSame(failure, task.error());
        assertTrue(task.result().isCompletedExceptionally());
    }

    @Test
    void finishedTasksLeaveTheRegistryAutomatically() throws Exception {
        TaskRegistry registry = TaskRegistry.global();
        registry.clearFinished();
        Task<Void> task = Task.run("short", context -> {
        });
        registry.add(task);
        task.run();
        SwingUtilities.invokeAndWait(() -> {
        });
        assertTrue(registry.tasks().contains(task));

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(6);
        while (registry.tasks().contains(task) && System.nanoTime() < deadline) {
            Thread.sleep(50);
        }
        assertFalse(registry.tasks().contains(task));
    }

    @Test
    void progressValuesDescribeDeterminateAndIndeterminateWork() {
        assertEquals(-1, TaskProgress.INDETERMINATE.percent());
        assertTrue(TaskProgress.INDETERMINATE.indeterminate());
        assertEquals(0, TaskProgress.INDETERMINATE.fraction());

        TaskProgress half = new TaskProgress(3, 6, "half");
        assertEquals(50, half.percent());
        assertEquals(0.5, half.fraction());
        assertFalse(half.indeterminate());
        assertEquals("half", half.status());
    }
}
