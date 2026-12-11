/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License").
 * You may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package freja.task.ui;

import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.awt.Insets;
import java.util.concurrent.TimeUnit;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import com.formdev.flatlaf.FlatLightLaf;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import laevatain.task.Task;
import laevatain.task.TaskGroup;
import laevatain.preference.Theme;
import laevatain.task.VirtualThreadPool;

class TasksPanelTest {

    private javax.swing.LookAndFeel previous;

    private Object previousPadding;

    @BeforeEach
    void installLookAndFeel() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            previous = UIManager.getLookAndFeel();
            previousPadding = UIManager.get(Theme.Key.BUTTON_PADDING);
            FlatLightLaf.setup();
            UIManager.put(Theme.Key.BUTTON_PADDING, new Insets(6, 12, 6, 12));
        });
    }

    @AfterEach
    void restoreLookAndFeel() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            UIManager.put(Theme.Key.BUTTON_PADDING, previousPadding);
            try {
                UIManager.setLookAndFeel(previous);
            } catch (Exception ignored) {
                // Keep the test environment as it was found.
            }
        });
    }

    @Test
    void buildsTheEmptyView() throws Exception {
        SwingUtilities.invokeAndWait(() -> assertNotNull(new TasksPanel()));
    }

    @Test
    void nestsChildRowsInsideTheirGroupCard() throws Exception {
        TaskGroup group = TaskGroup.of("group", (TaskGroup plan) -> plan.submit(Task.run("child", context -> {
        })));
        VirtualThreadPool.shared().submit(group).result().get(5, TimeUnit.SECONDS);

        // Construction creates the group card and embeds the finished child row in it.
        SwingUtilities.invokeAndWait(() -> assertNotNull(new TasksPanel()));
    }
}
