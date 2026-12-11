/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package freja.task.ui;

import java.awt.BorderLayout;
import java.awt.Font;
import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.SwingUtilities;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.util.UIScale;

import kiss.I;
import laevatain.component.ARXButton;
import laevatain.component.ARXFlexPanel;
import laevatain.component.ARXLabel;
import laevatain.component.ARXPanel;
import laevatain.component.ARXScrollPane;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import laevatain.task.Task;
import laevatain.task.TaskRegistry;
import laevatain.task.TaskState;
import net.miginfocom.swing.MigLayout;

/** A live list of every submitted task, opened from the activity bar. */
public final class TasksPanel extends JPanel {

    private final Map<Task<?>, TaskRow> rows = new HashMap<>();

    private final JPanel list = new ARXPanel(new MigLayout("insets 8 12, gap 0 8, wrap 1", "[grow,fill]"));

    private final ARXLabel summary = new ARXLabel().font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED);

    private String signature = "";

    /** Builds the progress view and binds it to the shared task registry. */
    public TasksPanel() {
        super(new BorderLayout());
        setBackground(Theme.SURFACE);

        ARXFlexPanel header = new ARXFlexPanel().horizontal().gap(10).padding(12, 14, 10, 14);
        header.setOpaque(true);
        header.background(Theme.SIDEBAR);
        header.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER));
        header.add(new ARXLabel(I.translate("Tasks")).font(Theme.font(Font.BOLD, 14)), "aligny center");
        header.add(summary, "aligny center");
        header.spacer();
        header.add(new ARXButton(I.translate("Clear finished"), Icons.of("mdi:close", 14, Theme.MUTED),
                ARXButton.Variant.SECONDARY, TaskRegistry.global()::clearFinished));
        header.add(new ARXButton(I.translate("Cancel all"), Icons.of("mdi:alert", 14, Theme.MUTED),
                ARXButton.Variant.DANGER, TaskRegistry.global()::cancelAll));
        add(header, BorderLayout.NORTH);

        ARXScrollPane scroll = new ARXScrollPane(list);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setBackground(Theme.SURFACE);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        add(scroll, BorderLayout.CENTER);

        TaskRegistry.global().onChanged(this::apply);
        if (SwingUtilities.isEventDispatchThread()) {
            apply(TaskRegistry.global().tasks());
        }
    }

    private void apply(List<Task<?>> tasks) {
        String nextSignature = tasks.stream().map(task -> Long.toString(task.sequence())).reduce((a, b) -> a + "," + b)
                .orElse("");
        Set<Task<?>> current = new HashSet<>(tasks);
        rows.keySet().removeIf(task -> !current.contains(task));
        if (!nextSignature.equals(signature)) {
            signature = nextSignature;
            list.removeAll();
            if (tasks.isEmpty()) {
                list.add(new ARXLabel(I.translate("No tasks yet")).font(Theme.font(Font.PLAIN, 12))
                        .color(Theme.MUTED), "growx");
            }
            for (Task<?> task : tasks) {
                TaskRow row = rows.computeIfAbsent(task, value -> new TaskRow(value, depth(value)));
                list.add(row, "growx");
            }
            list.revalidate();
        }
        int active = TaskRegistry.global().activeCount();
        summary.setText(active + " " + I.translate("Running").get() + "  ·  " + tasks.size());
        list.repaint();
    }

    private static int depth(Task<?> task) {
        int depth = 0;
        Task<?> parent = task.parent();
        while (parent != null && depth < 4) {
            depth++;
            parent = parent.parent();
        }
        return depth;
    }

    /** One row with a state icon, phase title, status, progress bar and cancel button. */
    private static final class TaskRow extends JPanel {

        private final Task<?> task;

        private final ARXLabel icon = new ARXLabel();

        private final ARXLabel title = new ARXLabel().font(Theme.font(Font.PLAIN, 12));

        private final ARXLabel detail = new ARXLabel().font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED);

        private final ARXLabel percent = new ARXLabel().font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED);

        private final ARXLabel elapsed = new ARXLabel().font(Theme.font(Font.PLAIN, 11)).color(Theme.FAINT);

        private final ARXButton cancel;

        private final JProgressBar bar = bar();

        TaskRow(Task<?> owner, int depth) {
            this.task = owner;
            this.cancel = new ARXButton((String) null, Icons.foreground("mdi:close", 14),
                    ARXButton.Variant.DANGER, () -> this.task.cancel());
            setLayout(new MigLayout("insets 6 10, gap 4 8, wrap 2", "[20px][grow,fill]"));
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(0, depth * 16, 0, 0));
            add(icon, "spany 3, aligny top");

            ARXFlexPanel head = new ARXFlexPanel().horizontal().gap(8);
            head.add(title, "growx, pushx");
            head.add(percent);
            head.add(elapsed);
            cancel.setToolTipText(I.translate("Cancel").get());
            head.add(cancel, "aligny center");
            add(head, "growx, wrap");

            add(detail, "growx, wrap");
            add(bar, "growx");

            owner.onState(state -> update());
            owner.onProgress(progress -> update());
            update();
        }

        private void update() {
            TaskState state = task.state();
            icon.setIcon(stateIcon(state));
            title.setText(task.title());
            String message = task.detail().isBlank() ? task.progress().status() : task.detail();
            detail.setText(message);
            int value = task.progress().percent();
            percent.setText(value < 0 ? "…" : value + "%");
            elapsed.setText(format(task.elapsed()));
            bar.setIndeterminate(state.isActive() && task.progress().indeterminate());
            bar.setValue(task.progress().percent() < 0 ? 0 : task.progress().percent());
            bar.setForeground(state == TaskState.FAILED ? Theme.DANGER : Theme.ACCENT);
            cancel.setEnabled(state.isActive() && !task.isCancelled());
            revalidate();
            repaint();
        }

        private static Icon stateIcon(TaskState state) {
            return switch (state) {
            case PENDING -> Icons.of("mdi:clock", 16, Theme.MUTED);
            case RUNNING, CANCELLING -> Icons.of("mdi:refresh", 16, Theme.ACCENT);
            case SUCCEEDED -> Icons.of("mdi:check", 16, Theme.ACCENT);
            case FAILED -> Icons.of("mdi:alert-circle", 16, Theme.DANGER);
            case CANCELLED -> Icons.of("mdi:close", 16, Theme.MUTED);
            };
        }

        private static JProgressBar bar() {
            JProgressBar progress = new JProgressBar(0, 100);
            progress.setStringPainted(false);
            progress.setBorderPainted(false);
            progress.setBackground(Theme.HOVER);
            progress.setForeground(Theme.ACCENT);
            progress.putClientProperty(FlatClientProperties.STYLE, "arc: 999");
            progress.setPreferredSize(new java.awt.Dimension(0, UIScale.scale(6)));
            return progress;
        }

        private static String format(Duration duration) {
            long seconds = duration.toSeconds();
            if (seconds < 60) {
                return seconds + "s";
            }
            if (seconds < 3600) {
                return (seconds / 60) + "m" + (seconds % 60) + "s";
            }
            return (seconds / 3600) + "h" + (seconds % 3600 / 60) + "m";
        }
    }
}
