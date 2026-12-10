/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.component;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.beans.PropertyChangeEvent;
import java.beans.PropertyChangeListener;
import java.util.ArrayList;
import java.util.List;

import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JRootPane;
import javax.swing.JWindow;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.UIManager;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.util.UIScale;

import kiss.I;
import laevatain.preference.Icons;
import laevatain.preference.Labeled;
import laevatain.preference.Theme;
import laevatain.util.ThemedColor;
import net.miginfocom.swing.MigLayout;

/**
 * A transient notice or task progress indicator anchored to a corner of the owner's window.
 * <p>
 * Toasts never grab focus or block input. A plain notice disappears after its timeout; a toast
 * bound to a {@link SwingWorker} follows the worker's progress and state and offers a cancel button.
 * Several toasts in the same corner stack downwards or upwards depending on the anchor.
 * </p>
 */
public final class ARXToast {

    /** The window corner a toast is pinned to. */
    public enum Corner implements Labeled {
        TOP_LEFT("Top left"), TOP_RIGHT("Top right"), BOTTOM_LEFT("Bottom left"), BOTTOM_RIGHT("Bottom right");

        private final String label;

        Corner(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

    /** Where a notice is shown: inside the app window, or on one of the display edges. */
    public enum Display implements Labeled {
        /** Inside the owner window. */
        WINDOW("App window"),
        /** Screen edge of the display containing the owner window. */
        DISPLAY("App display"),
        /** Screen edge of the primary display. */
        PRIMARY("Main display");

        private final String label;

        Display(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

    /** The kind of notice; chooses its icon, accent colour and default title. */
    public enum Severity implements Labeled {
        INFO("Information", "mdi:information", Theme.ACCENT),
        SUCCESS("Success", "mdi:check", Theme.ACCENT),
        WARNING("Warning", "mdi:alert", Theme.GOLD),
        ERROR("Error", "mdi:alert-circle", Theme.DANGER);

        private final String label;

        private final String iconName;

        private final Color color;

        Severity(String label, String icon, Color color) {
            this.label = label;
            this.iconName = icon;
            this.color = color;
        }

        @Override
        public String label() {
            return label;
        }

        /** The severity icon at its default toast size. */
        public Icon icon() {
            return icon(16);
        }

        /** The severity icon at the given size, tinted with the severity colour. */
        public Icon icon(int size) {
            return Icons.of(iconName, size, color);
        }

        private Color color() {
            return color;
        }
    }

    private static int defaultTimeout = 5000;

    private static int maxToasts = 5;

    private static Corner defaultCorner = Corner.BOTTOM_RIGHT;

    private static Display defaultDisplay = Display.WINDOW;

    private static final int DEFAULT_MARGIN = 20;

    /** Smallest notice width, so short messages still read as a card. */
    private static final int MIN_WIDTH = 190;

    /** Vertical gap between stacked notices, in pixels. */
    private static int defaultGap = 10;

    /** Highest opacity a notice reaches while open, 0..1. */
    private static float defaultOpacity = 0.75f;

    /** The toast card colour; labels bake it behind their text so LCD AA can be used. */
    private static final Color BACKGROUND = ThemedColor.of("ToolTip.background", new Color(40, 44, 52), 0.96f);

    private static final Color FOREGROUND = ThemedColor.of("ToolTip.foreground", Color.WHITE);

    /** Duration of the stack reflow, in milliseconds. */
    private static final int REFLOW_DURATION = 500;

    /** Toasts currently visible, used to stack them per window and corner. */
    private static final List<ARXToast> VISIBLE = new ArrayList<>();

    private final Component owner;

    private final Corner corner;

    private Display display = defaultDisplay;

    /** True when the caller explicitly asked for a screen-edge notice. */
    private boolean screenExplicit;

    private ARXLayer layer;

    /** The panel itself, reused between notices. */
    private final JPanel panel;

    /** When true the toast lives in a borderless always-on-top window at the screen edge. */
    private boolean screen = defaultDisplay != Display.WINDOW;

    private JWindow screenWindow;

    private int exitDuration = 500;

    private int timeout = defaultTimeout;

    private int margin = DEFAULT_MARGIN;

    /** Animated distance from the window/screen corner, used by the stacking reflow. */
    private int stackOffset;

    private Timer slideTimer;

    private Timer dismissTimer;

    /** Removes this toast from the stack when its close animation has finished. */
    private Timer deregisterTimer;

    private PropertyChangeListener workerListener;

    private SwingWorker<?, ?> worker;

    private boolean counted;

    private JProgressBar manualProgressBar;

    private JLabel manualStatus;

    private JLabel manualTitle;

    private JLabel manualPercent;

    /**
     * @param owner the component whose window hosts the toast
     */
    public ARXToast(Component owner) {
        this(owner, defaultCorner);
    }

    /**
     * @param owner the component whose window hosts the toast
     * @param corner the corner of that window to pin the toast to
     */
    public ARXToast(Component owner, Corner corner) {
        if (owner == null) {
            throw new IllegalArgumentException("owner is required");
        }
        this.owner = owner;
        this.corner = corner == null ? defaultCorner : corner;

        panel = new JPanel(new MigLayout("insets 12 14, gap 10, fillx", "[grow,fill]"));
        panel.setOpaque(false);
        layer = buildLayer(owner);
    }

    /** Pins the toast to a screen corner instead of the owner's window corner. */
    public ARXToast screen() {
        screenExplicit = true;
        screen = true;
        return this;
    }

    /** Builds a layer for the given host component (either the owner or the screen window's dummy). */
    private ARXLayer buildLayer(Component host) {
        ARXLayer created = new ARXLayer(host, panel)
                .layer(JLayeredPane.DRAG_LAYER)
                .bounds(this::bounds)
                .background(BACKGROUND)
                .round(10)
                .maximumOpacity(defaultOpacity)
                .shadow(ARXLayer.Shadow.NONE)
                .backdrop(null)
                .blocking(false)
                .focusOnShow(false)
                .dismissOnOutsideClick(false)
                .closeOnEscape(false)
                .duration(220, exitDuration)
                .easing(ARXLayer.Easing.EASE_OUT_QUART, ARXLayer.Easing.EASE_IN_QUART)
                .scale(0.96f)
                .scaleOrigin(cornerScaleX(), cornerScaleY());
        applySlide(created);
        return created;
    }

    /** Default time a plain notice stays visible; 0 disables automatic dismissal. */
    public static void setDefaultTimeout(int milliseconds) {
        defaultTimeout = Math.max(0, milliseconds);
    }

    /** Maximum number of toasts visible at once; the oldest ones are closed first. */
    public static void setMaxToasts(int count) {
        maxToasts = Math.max(1, count);
    }

    /** Sets the vertical gap between stacked notices. */
    public static void setDefaultGap(int pixels) {
        defaultGap = Math.max(0, pixels);
    }

    /** Sets the highest opacity a notice reaches while open. */
    public static void setDefaultOpacity(float value) {
        defaultOpacity = Math.max(0f, Math.min(1f, value));
        for (ARXToast toast : VISIBLE) {
            if (toast.layer != null) {
                toast.layer.maximumOpacity(defaultOpacity);
            }
        }
    }

    /** Default corner for toasts created without an explicit one. */
    public static void setDefaultCorner(Corner corner) {
        defaultCorner = corner == null ? Corner.BOTTOM_RIGHT : corner;
    }

    /** Default display for screen-edge toasts. */
    public static void setDefaultDisplay(Display value) {
        defaultDisplay = value == null ? Display.WINDOW : value;
    }

    /** Chooses where the notice is shown; a display other than {@link Display#WINDOW} uses a screen window. */
    public ARXToast display(Display value) {
        Display next = value == null ? Display.WINDOW : value;
        boolean wasScreen = screen;
        display = next;
        screen = screenExplicit || next != Display.WINDOW;
        if (wasScreen != screen) {
            if (!screen && screenWindow != null) {
                screenWindow.dispose();
                screenWindow = null;
                layer = buildLayer(owner);
            } else if (screen && screenWindow == null) {
                installScreenWindow();
            }
        }
        return this;
    }

    /** Sets how long this notice stays visible; 0 disables the automatic dismissal. */
    public ARXToast timeout(int milliseconds) {
        timeout = Math.max(0, milliseconds);
        return this;
    }

    /** Sets the distance between the toast and the window or screen edge. */
    public ARXToast margin(int pixels) {
        margin = Math.max(0, pixels);
        return this;
    }

    /** Shows a plain notice. */
    public void show(String message) {
        show((String) null, message, (Icon) null);
    }

    /** Shows a notice with a title. */
    public void show(String title, String message) {
        show(title, message, null);
    }

    /** Shows a notice with a title and an optional icon. */
    public void show(String title, String message, Icon icon) {
        clearContent();
        JPanel panel = content();
        if (title != null && !title.isBlank()) {
            panel.add(caption(title), "wrap");
        }
        if (icon != null) {
            panel.add(new JLabel(icon), "split 2, aligny top");
        }
        panel.add(detail(message == null ? "" : message), icon == null ? "wrap" : "growx, wrap");
        open(timeout);
    }

    /** Shows a notice of the given severity, using that severity's default title. */
    public void show(Severity severity, String message) {
        show(severity, I.translate(severity.label()).get(), message);
    }

    /** Shows a notice of the given severity with an explicit title. */
    public void show(Severity severity, String title, String message) {
        if (severity == null) {
            show(title, message);
            return;
        }
        clearContent();
        JPanel panel = content();
        if (title != null && !title.isBlank()) {
            panel.add(caption(title, severity.color()), "wrap");
        }
        panel.add(new JLabel(severity.icon()), "split 2, aligny top");
        panel.add(detail(message == null ? "" : message), "growx, wrap");
        open(timeout);
    }

    /** Shows a persistent progress toast updated by explicit callbacks. */
    public void showProgress(String title) {
        showProgress(title, null);
    }

    /** Shows a progress toast whose close button cancels the running task. */
    public void showProgress(String title, Runnable onCancel) {
        clearContent();
        JPanel panel = content();
        manualPercent = percentLabel();
        manualStatus = detail("準備中…");
        JLabel titleLabel = caption(title == null ? "処理中" : title);
        manualTitle = titleLabel;
        if (onCancel == null) {
            panel.add(titleLabel, "split 2, growx");
            panel.add(manualPercent, "right, wrap");
        } else {
            panel.add(titleLabel, "split 3, growx");
            panel.add(manualPercent, "right");
            JButton cancel = new JButton("×");
            cancel.setToolTipText("処理をキャンセル");
            cancel.setBorderPainted(false);
            cancel.setContentAreaFilled(false);
            cancel.setFocusPainted(false);
            cancel.setForeground(FOREGROUND);
            cancel.addActionListener(event -> {
                cancel.setEnabled(false);
                manualStatus.setText("キャンセル中…");
                onCancel.run();
            });
            panel.add(cancel, "right, wrap");
        }
        manualProgressBar = progressBar();
        manualProgressBar.setIndeterminate(true);
        panel.add(manualProgressBar, "growx, wrap");
        panel.add(manualStatus, "wrap");
        open(0);
    }

    /** Changes the title of a manual progress toast as the task moves through its phases. */
    public void updateProgressTitle(String title) {
        if (manualTitle != null) {
            manualTitle.setText(title == null ? "" : title);
        }
    }

    /** Updates a manually controlled progress toast; a negative percentage is indeterminate. */
    public void updateProgress(int percent, String status) {
        if (manualProgressBar == null || manualStatus == null) {
            return;
        }
        manualProgressBar.setIndeterminate(percent < 0);
        if (percent >= 0) {
            int value = Math.max(0, Math.min(100, percent));
            manualProgressBar.setValue(value);
            manualPercent.setText(value + "%");
        } else {
            manualPercent.setText("");
        }
        manualStatus.setText(status == null ? "" : status);
        layer.relayout();
    }

    /** Completes a manually controlled progress toast and dismisses it after existing notice timeouts. */
    public void completeProgress(Exception error) {
        if (manualProgressBar == null || manualStatus == null) {
            return;
        }
        manualProgressBar.setIndeterminate(false);
        if (error == null) {
            manualProgressBar.setValue(100);
            manualPercent.setText("100%");
            manualStatus.setText("完了しました");
            closeSoon(1400);
        } else {
            manualPercent.setText("");
            manualStatus.setText("失敗: " + (error.getMessage() == null ? "操作に失敗しました" : error.getMessage()));
            closeSoon(3000);
        }
        layer.relayout();
        manualProgressBar = null;
        manualStatus = null;
        manualPercent = null;
        manualTitle = null;
    }

    /** A slim notice progress bar; its percentage is shown in a separate readable label. */
    private static JProgressBar progressBar() {
        JProgressBar bar = new JProgressBar(0, 100);
        bar.setStringPainted(false);
        bar.setBorderPainted(false);
        bar.setForeground(Theme.ACCENT);
        bar.setBackground(Theme.HOVER);
        bar.putClientProperty(FlatClientProperties.STYLE, "arc: 999");
        bar.setPreferredSize(new Dimension(0, UIScale.scale(6)));
        return bar;
    }

    /** A right-aligned percentage which does not change the card width as it grows. */
    private static JLabel percentLabel() {
        JLabel label = sharpLabel("", Theme.font(Font.PLAIN, 12));
        label.setForeground(FOREGROUND);
        label.setHorizontalAlignment(SwingConstants.RIGHT);
        FontMetrics metrics = label.getFontMetrics(label.getFont());
        label.setPreferredSize(new Dimension(metrics.stringWidth("100%") + UIScale.scale(3),
                label.getPreferredSize().height));
        return label;
    }

    /** Shows progress for a worker, with a cancel button and automatic completion feedback. */
    public void show(SwingWorker<?, ?> worker, String title) {
        if (worker == null) {
            throw new IllegalArgumentException("worker is required");
        }
        this.worker = worker;
        clearContent();
        JPanel panel = content();
        JLabel status = detail("準備中…");
        JLabel percent = percentLabel();
        panel.add(caption(title == null ? "処理中" : title), "split 3, growx");
        panel.add(percent, "right");

        JButton cancel = new JButton("×");
        cancel.setToolTipText("処理をキャンセル");
        cancel.setBorderPainted(false);
        cancel.setContentAreaFilled(false);
        cancel.setFocusPainted(false);
        cancel.setForeground(FOREGROUND);
        cancel.addActionListener(event -> {
            worker.cancel(true);
            percent.setText("");
            status.setText("キャンセルしました");
            closeSoon(700);
        });
        panel.add(cancel, "right, wrap");

        JProgressBar bar = progressBar();
        bar.setIndeterminate(true);
        panel.add(bar, "growx, wrap");
        panel.add(status, "wrap");

        workerListener = new PropertyChangeListener() {
            @Override
            public void propertyChange(PropertyChangeEvent event) {
                if (!SwingUtilities.isEventDispatchThread()) {
                    SwingUtilities.invokeLater(() -> update(event));
                } else {
                    update(event);
                }
            }

            private void update(PropertyChangeEvent event) {
                if (!isShowing()) {
                    return;
                }
                switch (event.getPropertyName()) {
                case "progress" -> {
                    int value = (Integer) event.getNewValue();
                    bar.setIndeterminate(value < 0);
                    if (value >= 0) {
                        bar.setValue(value);
                        percent.setText(value + "%");
                    } else {
                        percent.setText("");
                    }
                }
                case "state" -> {
                    if (worker.isDone()) {
                        if (worker.isCancelled()) {
                            percent.setText("");
                            status.setText("キャンセルされました");
                        } else {
                            try {
                                if (worker.get() instanceof Exception error) {
                                    percent.setText("");
                                    status.setText("失敗: " + error.getMessage());
                                    cancel.setEnabled(false);
                                    closeSoon(2000);
                                    return;
                                }
                            } catch (Exception ignored) {
                                percent.setText("");
                                status.setText("失敗しました");
                                cancel.setEnabled(false);
                                closeSoon(2000);
                                return;
                            }
                            bar.setIndeterminate(false);
                            bar.setValue(100);
                            percent.setText("100%");
                            status.setText("完了しました");
                        }
                        cancel.setEnabled(false);
                        closeSoon(1400);
                    }
                }
                default -> {
                }
                }
            }
        };
        worker.addPropertyChangeListener(workerListener);
        open(0);
    }

    /** Closes the toast with its close animation. */
    public void close() {
        if (dismissTimer != null) {
            dismissTimer.stop();
            dismissTimer = null;
        }
        if (workerListener != null && worker != null) {
            worker.removePropertyChangeListener(workerListener);
            workerListener = null;
        }
        layer.close();
        // Keep this toast in the stack until it has actually faded out, so the remaining notices
        // start sliding at the same moment it disappears instead of while it is still visible.
        deregisterTimer = new Timer(exitDuration, event -> {
            deregisterTimer = null;
            deregister();
        });
        deregisterTimer.setRepeats(false);
        deregisterTimer.start();
        if (screenWindow != null) {
            JWindow window = screenWindow;
            screenWindow = null;
            Timer disposal = new Timer(exitDuration + 80, event -> {
                window.dispose();
            });
            disposal.setRepeats(false);
            disposal.start();
        }
    }

    /** @return true while the toast is showing */
    public boolean isShowing() {
        return layer.isShowing();
    }

    /** Removes the widgets of a previous notice so the panel can be reused. */
    private void clearContent() {
        if (dismissTimer != null) {
            dismissTimer.stop();
            dismissTimer = null;
        }
        manualProgressBar = null;
        manualStatus = null;
        manualTitle = null;
        content().removeAll();
    }

    private JPanel content() {
        return (JPanel) layer.content();
    }

    private JLabel caption(String text) {
        return sharpLabel(text, Theme.font(Font.BOLD, 13));
    }

    private JLabel caption(String text, Color color) {
        JLabel label = caption(text);
        label.setForeground(color);
        return label;
    }

    private JLabel detail(String text) {
        return sharpLabel(text, Theme.font(Font.PLAIN, 13));
    }

    private static JLabel sharpLabel(String text, Font font) {
        JLabel label = new JLabel(text) {
            @Override
            protected void paintComponent(Graphics graphics) {
                int width = getWidth();
                int height = getHeight();
                if (width <= 0 || height <= 0) {
                    return;
                }
                // The toast layer is translucent, so painting here would force grayscale AA.
                // Instead, draw the text onto an opaque card at device resolution and fade that
                // card with the toast.
                float scale = UIScale.getUserScaleFactor();
                int scaledWidth = Math.max(1, Math.round(width * scale));
                int scaledHeight = Math.max(1, Math.round(height * scale));
                BufferedImage card = new BufferedImage(scaledWidth, scaledHeight, BufferedImage.TYPE_INT_ARGB);
                Graphics2D text = card.createGraphics();
                try {
                    text.scale(scale, scale);
                    text.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                            RenderingHints.VALUE_ANTIALIAS_ON);
                    text.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                            RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    text.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,
                            RenderingHints.VALUE_FRACTIONALMETRICS_OFF);
                    String value = getText();
                    if (value != null && value.regionMatches(true, 0, "<html", 0, 5)) {
                        // Let the label lay out any HTML the caller supplied.
                        super.paintComponent(text);
                    } else {
                        // Use the same drawString path as the drag card so both read identically.
                        text.setFont(getFont());
                        text.setColor(getForeground());
                        FontMetrics metrics = text.getFontMetrics();
                        String drawn = value == null ? "" : value;
                        int x = switch (getHorizontalAlignment()) {
                        case SwingConstants.CENTER -> (width - metrics.stringWidth(drawn)) / 2;
                        case SwingConstants.RIGHT -> width - metrics.stringWidth(drawn);
                        default -> 0;
                        };
                        int baseline = (height - metrics.getHeight()) / 2 + metrics.getAscent();
                        text.drawString(drawn, x, baseline);
                    }
                } finally {
                    text.dispose();
                }
                Graphics2D out = (Graphics2D) graphics.create();
                try {
                    out.drawImage(card, 0, 0, width, height, null);
                } finally {
                    out.dispose();
                }
            }
        };
        label.setFont(font);
        label.setForeground(FOREGROUND);
        return label;
    }

    private void open(int autoClose) {
        // A toast is rebuilt for each notice so its content always matches the message.
        if (isShowing()) {
            close();
        }
        if (screen && screenWindow == null) {
            installScreenWindow();
        }
        register();
        if (screen && screenWindow != null) {
            // installScreenWindow() ran before register(), so its placement used the default offset.
            screenWindow.setBounds(screenRectangle());
        }
        layer.show();
        if (screen && screenWindow != null) {
            screenWindow.setVisible(true);
        }
        if (autoClose > 0) {
            dismissTimer = new Timer(autoClose, event -> close());
            dismissTimer.setRepeats(false);
            dismissTimer.start();
        }
    }

    private void closeSoon(int millis) {
        if (dismissTimer != null) {
            dismissTimer.stop();
        }
        dismissTimer = new Timer(millis, event -> close());
        dismissTimer.setRepeats(false);
        dismissTimer.start();
    }

    private void register() {
        if (deregisterTimer != null) {
            deregisterTimer.stop();
            deregisterTimer = null;
            // The same toast is being reopened before its old stack entry was removed.
            deregister();
        }
        if (counted) {
            return;
        }
        while (VISIBLE.size() >= maxToasts) {
            ARXToast oldest = VISIBLE.get(0);
            oldest.close();
            // close() now only schedules the removal at the end of the fade; the limit still has
            // to be enforced immediately, so drop the oldest entry here instead of spinning.
            oldest.removeNow();
        }
        stackOffset = stackingOffset();
        VISIBLE.add(this);
        counted = true;
    }

    /** Removes this toast from the stack now, cancelling a pending fade-out removal. */
    private void removeNow() {
        if (deregisterTimer != null) {
            deregisterTimer.stop();
            deregisterTimer = null;
        }
        deregister();
    }

    private void deregister() {
        if (counted) {
            VISIBLE.remove(this);
            counted = false;
            reflow();
        }
    }

    /** Slides every remaining toast to its new place after one was removed. */
    private static void reflow() {
        for (ARXToast toast : VISIBLE) {
            toast.slideTo(toast.stackingOffset());
        }
    }

    private void slideTo(int target) {
        if (stackOffset == target) {
            return;
        }
        if (slideTimer != null) {
            slideTimer.stop();
        }
        int from = stackOffset;
        int delta = target - from;
        long started = System.nanoTime();
        slideTimer = new Timer(16, event -> {
            float elapsed = Math.min(1f, (System.nanoTime() - started) / (REFLOW_DURATION * 1_000_000f));
            float eased = 1f - (1f - elapsed) * (1f - elapsed) * (1f - elapsed);
            stackOffset = from + Math.round(delta * eased);
            reposition();
            if (elapsed >= 1f) {
                ((Timer) event.getSource()).stop();
                slideTimer = null;
            }
        });
        slideTimer.start();
    }

    private void reposition() {
        if (screen && screenWindow != null) {
            screenWindow.setBounds(screenRectangle());
        } else {
            layer.relayout();
        }
    }

    /** The panel size with the minimum card width applied. */
    private Dimension contentSize() {
        Dimension preferred = content().getPreferredSize();
        return new Dimension(Math.max(preferred.width, UIScale.scale(MIN_WIDTH)), preferred.height);
    }

    /** Computes the panel rectangle from the chosen corner and the toasts already stacked there. */
    private Rectangle bounds() {
        JRootPane root = SwingUtilities.getRootPane(owner);
        if (!screen && root == null) {
            return null;
        }
        JLayeredPane pane = screenWindow == null ? root.getLayeredPane() : screenWindow.getLayeredPane();
        Dimension preferred = contentSize();
        int width = preferred.width;
        int height = preferred.height;
        if (screen) {
            // The surrounding JWindow is already at the screen corner and fits the panel exactly.
            return new Rectangle(0, 0, width, height);
        }
        int offset = stackOffset;
        int x = corner == Corner.TOP_LEFT || corner == Corner.BOTTOM_LEFT
                ? margin : pane.getWidth() - width - margin;
        int y = corner == Corner.TOP_LEFT || corner == Corner.TOP_RIGHT
                ? margin + offset : pane.getHeight() - height - margin - offset;
        return new Rectangle(x, Math.max(0, y), width, height);
    }

    /** Sum of the heights of toasts already visible in the same corner. */
    private int stackingOffset() {
        Object key = stackKey();
        int offset = 0;
        for (ARXToast other : VISIBLE) {
            if (other == this) {
                break;
            }
            if (other.corner == corner && key.equals(other.stackKey())) {
                // Stack by the visible panel's height rather than the window's.
                offset += other.content().getHeight() + defaultGap;
            }
        }
        return offset;
    }

    private Object stackKey() {
        return screen ? graphicsConfiguration() : SwingUtilities.getRootPane(owner);
    }

    /** Creates the borderless always-on-top window and rebuilds the layer around a dummy host. */
    private void installScreenWindow() {
        Window parent = SwingUtilities.getWindowAncestor(owner);
        screenWindow = new JWindow(parent);
        screenWindow.setAlwaysOnTop(true);
        screenWindow.setFocusableWindowState(false);
        // Like JavaFX's Popup, the window itself is fully transparent; only the layer's rounded
        // panel paints. SharpLabel forces antialiasing explicitly because Swing disables LCD text
        // rendering on translucent native windows.
        screenWindow.setBackground(new Color(0, 0, 0, 0));
        JRootPane root = screenWindow.getRootPane();
        root.setOpaque(false);
        root.getLayeredPane().setOpaque(false);
        root.getGlassPane().setVisible(false);
        JPanel host = new JPanel();
        host.setOpaque(false);
        screenWindow.setContentPane(host);
        Rectangle place = screenRectangle();
        screenWindow.setBounds(place);
        layer = buildLayer(host);
    }

    /** Screen-corner rectangle, honouring the taskbar/work-area insets and the toast margin. */
    private Rectangle screenRectangle() {
        GraphicsConfiguration configuration = graphicsConfiguration();
        Rectangle screen = configuration.getBounds();
        Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(configuration);
        Dimension preferred = contentSize();
        int width = preferred.width;
        int height = preferred.height;
        int offset = stackOffset;
        int x = corner == Corner.TOP_LEFT || corner == Corner.BOTTOM_LEFT
                ? screen.x + insets.left + margin : screen.x + screen.width - insets.right - width - margin;
        int y = corner == Corner.TOP_LEFT || corner == Corner.TOP_RIGHT
                ? screen.y + insets.top + margin + offset
                : screen.y + screen.height - insets.bottom - height - margin - offset;
        return new Rectangle(Math.max(screen.x, x), Math.max(screen.y, y), width, height);
    }

    private GraphicsConfiguration graphicsConfiguration() {
        if (display == Display.DISPLAY) {
            Window window = SwingUtilities.getWindowAncestor(owner);
            if (window != null && window.getGraphicsConfiguration() != null) {
                return window.getGraphicsConfiguration();
            }
        }
        return GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getDefaultScreenDevice().getDefaultConfiguration();
    }

    private float cornerScaleX() {
        return corner == Corner.TOP_LEFT || corner == Corner.BOTTOM_LEFT ? 0f : 1f;
    }

    private float cornerScaleY() {
        return corner == Corner.TOP_LEFT || corner == Corner.TOP_RIGHT ? 0f : 1f;
    }

    /** Slides in and out horizontally from the nearest window edge. */
    private void applySlide(ARXLayer target) {
        int travel = 24;
        int x = corner == Corner.TOP_LEFT || corner == Corner.BOTTOM_LEFT ? -travel : travel;
        target.enterFrom(x, 0).exitTo(x, 0);
    }
}
