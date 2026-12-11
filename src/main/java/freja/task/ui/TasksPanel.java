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
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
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
import javax.swing.SwingConstants;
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
import laevatain.task.TaskGroup;
import laevatain.task.TaskRegistry;
import laevatain.task.TaskState;
import laevatain.util.InspectorSupport;
import net.miginfocom.swing.MigLayout;

/** A live list of every submitted task, opened from the activity bar. */
public final class TasksPanel extends JPanel {

    private final Map<Task<?>, TaskRow> rows = new HashMap<>();

    private final JPanel list = new ARXPanel(new MigLayout("insets 6 10, gap 4 0, wrap 1", "[grow,fill]"));

    private final ARXLabel counts = new ARXLabel().font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED);

    private final JPanel empty = emptyState();

    private String signature = "";

    /** Builds the progress view and binds it to the shared task registry. */
    public TasksPanel() {
        super(new BorderLayout());
        setBackground(Theme.BACKGROUND);

        ARXFlexPanel header = new ARXFlexPanel().horizontal().gap(8).padding(8, 12, 7, 12);
        header.setOpaque(true);
        header.background(Theme.SIDEBAR);
        header.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER));
        header.add(new ARXLabel(I.translate("Tasks")).font(Theme.font(Font.BOLD, 14)));
        header.add(counts);
        header.spacer();
        ARXButton cancelAll = new ARXButton((String) null, Icons.of("mdi:close", 16, Theme.DANGER),
                ARXButton.Variant.DANGER, TaskRegistry.global()::cancelAll);
        cancelAll.setToolTipText(I.translate("Cancel all").get());
        cancelAll.getAccessibleContext().setAccessibleName(I.translate("Cancel all").get());
        cancelAll.putClientProperty(FlatClientProperties.STYLE, "arc: 6");
        header.add(cancelAll);
        add(header, BorderLayout.NORTH);

        ARXScrollPane scroll = new ARXScrollPane(list);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setBackground(Theme.BACKGROUND);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        add(scroll, BorderLayout.CENTER);

        TaskRegistry.global().onChanged(this::apply);
        if (SwingUtilities.isEventDispatchThread()) {
            apply(TaskRegistry.global().tasks());
        }
        InspectorSupport.register(this);
    }

    private void apply(List<Task<?>> tasks) {
        String nextSignature = tasks.stream().map(task -> Long.toString(task.sequence())).reduce((a, b) -> a + "," + b)
                .orElse("");
        if (!nextSignature.equals(signature)) {
            signature = nextSignature;
            rows.values().forEach(TaskRow::dispose);
            rows.clear();
            list.removeAll();
            if (tasks.isEmpty()) {
                list.add(empty, "growx, pushy");
            } else {
                Set<Task<?>> present = new HashSet<>(tasks);
                for (Task<?> task : tasks) {
                    rowOf(task, present);
                }
                // Only roots go into the list; children live inside their parent's card.
                for (Task<?> task : tasks) {
                    if (task.parent() == null || !present.contains(task.parent())) {
                        list.add(rows.get(task), "growx");
                    }
                }
            }
            list.revalidate();
        }
        int active = TaskRegistry.global().activeCount();
        int finished = (int) tasks.stream().filter(task -> task.state().isTerminal()).count();
        counts.setText(active + " " + I.translate("Running").get() + "   ·   " + finished + " "
                + I.translate("Finished").get());
        list.repaint();
    }

    /** Creates the row of a task, creating its parent card first when needed. */
    private TaskRow rowOf(Task<?> task, Set<Task<?>> present) {
        TaskRow row = rows.get(task);
        if (row != null) {
            return row;
        }
        Task<?> parent = task.parent();
        if (parent != null && present.contains(parent)) {
            TaskRow card = rowOf(parent, present);
            row = new TaskRow(task, task instanceof TaskGroup);
            rows.put(task, row);
            card.addChild(row);
        } else {
            row = new TaskRow(task, task instanceof TaskGroup);
            rows.put(task, row);
        }
        return row;
    }

    private static JPanel emptyState() {
        ARXPanel panel = new ARXPanel(new MigLayout("insets 32 20, gap 6 0, wrap 1, align center center", "[grow,fill]"));
        panel.setOpaque(false);
        ARXLabel glyph = new ARXLabel(Icons.of("mdi:clock", 28, Theme.FAINT));
        glyph.setHorizontalAlignment(SwingConstants.CENTER);
        panel.add(glyph, "align center");
        panel.add(new ARXLabel(I.translate("No tasks yet")).font(Theme.font(Font.BOLD, 14)).color(Theme.TEXT),
                "align center");
        panel.add(new ARXLabel(I.translate("Background work will appear here.")).font(Theme.font(Font.PLAIN, 12))
                .color(Theme.MUTED), "align center");
        return panel;
    }

    /** One card with a status rail, phase title, status line, progress and cancel button. */
    private static final class TaskRow extends JPanel {

        private final Task<?> task;

        private final boolean group;

        private final ARXLabel icon = new ARXLabel();

        private final ARXLabel title = new ARXLabel();

        private final ARXLabel detail = new ARXLabel().font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED);

        private final ARXLabel percent = new ARXLabel().font(Theme.font(Font.BOLD, 12));

        private final ARXLabel elapsed = new ARXLabel().font(Theme.font(Font.PLAIN, 11)).color(Theme.FAINT);

        private final ARXButton cancel;

        private final JProgressBar bar;

        private final JPanel children = new ARXPanel(new MigLayout("insets 2 0, gap 0 0, wrap 1", "[grow,fill]"));

        private boolean childrenAttached;

        private final Task.Subscription stateSubscription;

        private final Task.Subscription progressSubscription;

        private Color accent = Theme.ACCENT;

        TaskRow(Task<?> owner, boolean container) {
            this.task = owner;
            this.group = container;
            setLayout(new MigLayout(group ? "insets 7 10, gap 2 8, wrap 2" : "insets 4 6, gap 1 8, wrap 2",
                    group ? "[16px][grow,fill]" : "[14px][grow,fill]"));
            setOpaque(false);
            this.bar = bar(group);
            this.cancel = new ARXButton((String) null, Icons.foreground("mdi:close", group ? 14 : 12),
                    ARXButton.Variant.DANGER, () -> this.task.cancel());
            cancel.setToolTipText(I.translate("Cancel").get());
            detail.putClientProperty("html.disable", Boolean.TRUE);

            if (group) {
                // A group is a container header: bold title, its own status line and a full bar.
                add(icon, "spany 3, aligny top");
                title.setFont(Theme.font(Font.BOLD, 12));
                ARXFlexPanel head = new ARXFlexPanel().horizontal().gap(8);
                head.add(title, "growx, pushx");
                head.add(percent);
                head.add(elapsed);
                head.add(cancel, "aligny center");
                add(head, "growx, wrap");
                add(detail, "growx, wrap");
                add(bar, "growx");
            } else {
                // A child is a flat detail row: title and status share one line under a hairline.
                setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER));
                add(icon, "spany 2, aligny top");
                title.setFont(Theme.font(Font.PLAIN, 12));
                ARXFlexPanel line = new ARXFlexPanel().horizontal().gap(8);
                line.add(title);
                line.add(detail, "growx, pushx, wmin 0");
                line.add(percent);
                line.add(elapsed);
                line.add(cancel, "aligny center");
                add(line, "growx, wrap");
                add(bar, "growx");
            }

            children.setOpaque(false);
            stateSubscription = owner.onState(state -> update());
            progressSubscription = owner.onProgress(progress -> update());
            update();
        }

        /** Embeds a child row into this card, below the parent's progress bar. */
        void addChild(TaskRow child) {
            if (!childrenAttached) {
                add(children, "growx, span 2");
                childrenAttached = true;
            }
            children.add(child, "growx, gapleft 10px");
            children.revalidate();
        }

        void dispose() {
            stateSubscription.dispose();
            progressSubscription.dispose();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            if (!group) {
                return;
            }
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int arc = UIScale.scale(7);
                g.setColor(group ? Theme.ACCENT_SOFT : Theme.SURFACE);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), arc, arc);
            } finally {
                g.dispose();
            }
        }

        private void update() {
            TaskState state = task.state();
            accent = accentFor(state);
            icon.setIcon(iconFor(state));
            title.setText(task.title());
            String message = task.detail().isBlank() ? task.progress().status() : task.detail();
            detail.setText(shorten(message));
            detail.setToolTipText(message.isBlank() ? null : message);
            int value = task.progress().percent();
            percent.setText(value < 0 ? "…" : value + "%");
            percent.setForeground(accent);
            elapsed.setText(format(task.elapsed()));
            bar.setIndeterminate(state.isActive() && task.progress().indeterminate());
            bar.setValue(Math.max(0, value));
            bar.setForeground(accent);
            cancel.setVisible(state.isActive());
            cancel.setEnabled(state.isActive() && !task.isCancelled());
            revalidate();
            repaint();
        }

        private static Color accentFor(TaskState state) {
            return switch (state) {
            case FAILED -> Theme.DANGER;
            case CANCELLED -> Theme.FAINT;
            case SUCCEEDED -> Theme.ACCENT;
            default -> Theme.ACCENT;
            };
        }

        private static Icon iconFor(TaskState state) {
            return switch (state) {
            case PENDING -> Icons.of("mdi:clock", 14, Theme.MUTED);
            case RUNNING, CANCELLING -> Icons.of("mdi:refresh", 14, Theme.ACCENT);
            case SUCCEEDED -> Icons.of("mdi:check", 14, Theme.ACCENT);
            case FAILED -> Icons.of("mdi:alert-circle", 14, Theme.DANGER);
            case CANCELLED -> Icons.of("mdi:close", 14, Theme.MUTED);
            };
        }

        private static JProgressBar bar(boolean container) {
            JProgressBar progress = new JProgressBar(0, 100);
            progress.setStringPainted(false);
            progress.setBorderPainted(false);
            progress.setBackground(Theme.HOVER);
            progress.setForeground(Theme.ACCENT);
            progress.putClientProperty(FlatClientProperties.STYLE, "arc: 999");
            progress.setPreferredSize(new java.awt.Dimension(0, UIScale.scale(container ? 4 : 3)));
            return progress;
        }

        private static String shorten(String text) {
            return text.length() <= 100 ? text : text.substring(0, 97) + "…";
        }

        private static String format(Duration duration) {
            long seconds = duration.toSeconds();
            if (seconds < 60) {
                return seconds + "s";
            }
            if (seconds < 3600) {
                return (seconds / 60) + "m " + (seconds % 60 < 10 ? "0" : "") + (seconds % 60) + "s";
            }
            return (seconds / 3600) + "h " + (seconds % 3600 / 60) + "m";
        }
    }
}
