/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package freja.media.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.Locale;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.SwingConstants;

import freja.Icons;
import freja.Theme;
import freja.mpv.Mpv;
import laevatain.component.ARXFlexPanel;
import laevatain.component.ARXLabel;

/**
 * The transport strip under a video: a seek bar with chapter marks, the playback buttons, volume,
 * subtitles and speed.
 * <p>
 * The component only draws state and reports gestures through {@link Actions}; the player stays
 * with {@link VideoViewer}. It is an ordinary lightweight panel, so it can sit directly on top of
 * the video surface.
 * </p>
 */
final class VideoControls extends JPanel {

    /** Callbacks for the gestures the strip cannot perform by itself. */
    interface Actions {

        void togglePlayback();

        void moveSection(int delta);

        void jump(double seconds);

        void jumpChapter(int delta);

        /** Called while the seek bar moves; the fraction is between 0 and 1. */
        void seekPreview(double fraction);

        /** Called when the seek bar is released; the fraction is between 0 and 1. */
        void seekCommit(double fraction);

        void volumeChanged(int level);

        void toggleMute();

        void toggleSubtitle();

        void speedChanged(double value);
    }

    private final Actions actions;

    private final Slider seek;

    private final Slider volume;

    private final JButton play = control(Icons.play(15, Color.WHITE), "再生");

    private final JButton prevSection = control(Icons.chevron(15, Color.WHITE, true), "前の項目");

    private final JButton nextSection = control(Icons.chevron(15, Color.WHITE, false), "次の項目");

    private final JButton rewind10 = control(textIcon("-10", Color.WHITE), "10秒戻る");

    private final JButton forward10 = control(textIcon("+10", Color.WHITE), "10秒進む");

    private final JButton prevChapter = control(textIcon("|<", Color.WHITE), "前のチャプター");

    private final JButton nextChapter = control(textIcon(">|", Color.WHITE), "次のチャプター");

    private final JButton mute = control(speaker(false), "ミュート");

    private final JButton subtitle = control(textIcon("CC", Color.WHITE), "字幕の表示");

    private final JButton speed = control(textIcon("1.0x", Color.WHITE), "再生速度");

    private final JPopupMenu speedMenu = new JPopupMenu();

    private final JLabel videoTitle = new ARXLabel();

    private final JLabel time = new ARXLabel("00:00 / 00:00");

    private double duration;

    private boolean paused = true;

    private boolean muted;

    private boolean subtitleVisible;

    private double speedValue = 1;

    VideoControls(Actions actions) {
        super(new BorderLayout());
        this.actions = actions;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
        setPreferredSize(new Dimension(0, 86));

        seek = new Slider(this::previewSeek, this::commitSeek);
        seek.setRange(0, 1000);
        // Taller than the painted bar so the pointer does not have to land on a 4px line.
        seek.setPreferredSize(new Dimension(600, 48));
        volume = new Slider(this::applyVolume, () -> {
        });
        volume.setRange(0, 100);
        volume.value(100);
        volume.setPreferredSize(new Dimension(110, 18));

        videoTitle.setForeground(Color.WHITE);
        videoTitle.setFont(Theme.font(Font.PLAIN, 12));
        videoTitle.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
        time.setForeground(Color.WHITE);
        time.setFont(Theme.font(Font.PLAIN, 13));
        time.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 0));
        time.setHorizontalAlignment(SwingConstants.LEFT);

        ARXFlexPanel rowLeft = new ARXFlexPanel().gap(6);
        rowLeft.setOpaque(false);
        rowLeft.add(subtitle);
        rowLeft.add(mute);
        rowLeft.add(volume);
        rowLeft.add(time);

        ARXFlexPanel rowCentre = new ARXFlexPanel().gap(12);
        rowCentre.setOpaque(false);
        rowCentre.spacer();
        rowCentre.add(prevSection);
        rowCentre.add(prevChapter);
        rowCentre.add(rewind10);
        rowCentre.add(play);
        rowCentre.add(speed);
        rowCentre.add(forward10);
        rowCentre.add(nextChapter);
        rowCentre.add(nextSection);
        rowCentre.spacer();

        ARXFlexPanel rowRight = new ARXFlexPanel().gap(8);
        rowRight.setOpaque(false);
        rowRight.spacer();
        rowRight.add(videoTitle);

        ARXFlexPanel buttons = new ARXFlexPanel().gap(0).padding(0, 18, 0, 18);
        buttons.setOpaque(false);
        buttons.add(rowLeft);
        buttons.grow(rowCentre);
        buttons.add(rowRight);

        add(seek, BorderLayout.NORTH);
        add(buttons, BorderLayout.SOUTH);

        play.addActionListener(event -> actions.togglePlayback());
        mute.addActionListener(event -> actions.toggleMute());
        subtitle.addActionListener(event -> actions.toggleSubtitle());
        speed.addActionListener(event -> speedMenu.show(speed, 0, -speedMenu.getPreferredSize().height));
        for (int step = 1; step <= 8; step++) {
            double value = step * 0.25;
            JMenuItem item = new JMenuItem(speedLabel(value) + "x");
            item.addActionListener(event -> actions.speedChanged(value));
            speedMenu.add(item);
        }
        prevSection.addActionListener(event -> actions.moveSection(-1));
        nextSection.addActionListener(event -> actions.moveSection(1));
        rewind10.addActionListener(event -> actions.jump(-10));
        forward10.addActionListener(event -> actions.jump(10));
        prevChapter.addActionListener(event -> actions.jumpChapter(-1));
        nextChapter.addActionListener(event -> actions.jumpChapter(1));
    }

    /**
     * Updates the clock, the seek knob and the play icon from the player.
     *
     * @param position the current position in seconds
     * @param duration the total length in seconds
     * @param paused whether playback is paused
     */
    void progress(double position, double duration, boolean paused) {
        this.duration = duration;
        if (!seek.dragging()) {
            String text = clock(position) + " / " + clock(duration);
            if (!text.equals(time.getText())) {
                time.setText(text);
            }
            seek.value(duration > 0 ? position / duration * 1000 : 0);
        }
        if (paused != this.paused) {
            this.paused = paused;
            play.setIcon(paused ? Icons.play(15, Color.WHITE) : Icons.pause(15, Color.WHITE));
            play.setToolTipText(paused ? "再生" : "一時停止");
        }
    }

    /**
     * Places chapter starts on the seek bar.
     *
     * @param chapters the chapters of the loaded file
     * @param duration the total length in seconds
     */
    void chapters(List<Mpv.Chapter> chapters, double duration) {
        this.duration = duration;
        if (duration <= 0) {
            seek.marks(List.of());
            return;
        }
        seek.marks(chapters.stream().map(chapter -> Math.max(0, Math.min(1, chapter.time() / duration))).toList());
    }

    void title(String title) {
        videoTitle.setText(title == null ? "" : title);
    }

    void volume(int level) {
        volume.value(level);
    }

    int volume() {
        return (int) Math.rint(volume.value());
    }

    void muted(boolean muted) {
        if (muted != this.muted) {
            this.muted = muted;
            mute.setIcon(speaker(muted));
            mute.setToolTipText(muted ? "ミュート解除" : "ミュート");
        }
    }

    void subtitleVisible(boolean visible) {
        if (visible != subtitleVisible) {
            subtitleVisible = visible;
            subtitle.setIcon(textIcon("CC", visible ? Color.WHITE : new Color(0x9AA0A8)));
            subtitle.setToolTipText(visible ? "字幕を隠す" : "字幕を表示");
        }
    }

    void speed(double value) {
        if (value != speedValue) {
            speedValue = value;
            String label = speedLabel(value);
            speed.setIcon(textIcon(label + "x", value == 1 ? Color.WHITE : new Color(0x3EA6FF)));
            speed.setToolTipText("再生速度 " + label + "x");
        }
    }

    /** Clears the strip when no video is loaded. */
    void reset() {
        duration = 0;
        time.setText("00:00 / 00:00");
        seek.marks(List.of());
        seek.value(0);
        paused = true;
        play.setIcon(Icons.play(15, Color.WHITE));
        play.setToolTipText("再生");
    }

    /** Whether the user is holding the seek or volume knob. */
    boolean interacting() {
        return seek.dragging() || volume.dragging();
    }

    private void previewSeek() {
        double target = duration * seek.value() / 1000;
        time.setText(clock(target) + " / " + clock(duration));
        actions.seekPreview(seek.value() / 1000);
    }

    private void commitSeek() {
        actions.seekCommit(seek.value() / 1000);
    }

    private void applyVolume() {
        actions.volumeChanged(volume());
    }

    private static JButton control(Icon icon, String tooltip) {
        JButton button = new JButton(icon) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setColor(new Color(255, 255, 255, 30));
                    g.fillOval(1, 1, getWidth() - 2, getHeight() - 2);
                } finally {
                    g.dispose();
                }
                super.paintComponent(graphics);
            }
        };
        button.setToolTipText(tooltip);
        button.setForeground(Color.WHITE);
        button.setFocusPainted(false);
        button.setBorderPainted(false);
        button.setContentAreaFilled(false);
        button.setOpaque(false);
        button.setPreferredSize(new Dimension(38, 38));
        return button;
    }

    private static Icon textIcon(String text, Color color) {
        return new Icon() {
            @Override
            public void paintIcon(java.awt.Component component, Graphics graphics, int x, int y) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    g.setFont(Theme.font(Font.BOLD, 10));
                    g.setColor(color);
                    java.awt.FontMetrics metrics = g.getFontMetrics();
                    int width = metrics.stringWidth(text);
                    g.drawString(text, x + (getIconWidth() - width) / 2,
                            y + (getIconHeight() + metrics.getAscent()) / 2 - 2);
                } finally {
                    g.dispose();
                }
            }

            @Override
            public int getIconWidth() {
                return Math.max(26, 10 + text.length() * 7);
            }

            @Override
            public int getIconHeight() {
                return 16;
            }
        };
    }

    private static Icon speaker(boolean muted) {
        return new Icon() {
            @Override
            public void paintIcon(java.awt.Component component, Graphics graphics, int x, int y) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setColor(Color.WHITE);
                    java.awt.Polygon cone = new java.awt.Polygon();
                    cone.addPoint(x, y + 5);
                    cone.addPoint(x + 4, y + 5);
                    cone.addPoint(x + 9, y + 1);
                    cone.addPoint(x + 9, y + 13);
                    cone.addPoint(x + 4, y + 9);
                    cone.addPoint(x, y + 9);
                    g.fill(cone);
                    if (muted) {
                        g.setStroke(new java.awt.BasicStroke(1.5f));
                        g.drawLine(x + 11, y + 4, x + 16, y + 10);
                        g.drawLine(x + 16, y + 4, x + 11, y + 10);
                    } else {
                        g.drawArc(x + 9, y + 2, 6, 10, -60, 120);
                        g.drawArc(x + 9, y - 1, 10, 16, -55, 110);
                    }
                } finally {
                    g.dispose();
                }
            }

            @Override
            public int getIconWidth() {
                return 17;
            }

            @Override
            public int getIconHeight() {
                return 14;
            }
        };
    }

    private static String speedLabel(double value) {
        return value == Math.rint(value) ? String.format(Locale.ROOT, "%.1f", value)
                : String.format(Locale.ROOT, "%.2f", value);
    }

    private static String clock(double seconds) {
        long whole = (long) seconds;
        return String.format(Locale.ROOT, "%02d:%02d", whole / 60, whole % 60);
    }

    /**
     * A double-valued slider so the knob follows the pointer exactly. Swing's JSlider works on
     * integer values, which made the handle jump in visible steps, and its partial repaints left
     * the old knob behind.
     */
    private static final class Slider extends JComponent {

        /** Half the knob width; the track is inset by this much so the knob stays inside the bar. */
        private static final int KNOB = 6;

        private double minimum;

        private double maximum = 1;

        private double value;

        private boolean dragging;

        /** Chapter start positions as a fraction of the track; empty for other sliders. */
        private List<Double> marks = List.of();

        private final Runnable onChange;

        private final Runnable onRelease;

        Slider(Runnable onChange, Runnable onRelease) {
            this.onChange = onChange;
            this.onRelease = onRelease;
            setOpaque(false);
            MouseAdapter pointer = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent event) {
                    dragging = true;
                    update(event.getX());
                }

                @Override
                public void mouseDragged(MouseEvent event) {
                    update(event.getX());
                }

                @Override
                public void mouseReleased(MouseEvent event) {
                    dragging = false;
                    onRelease.run();
                }
            };
            addMouseListener(pointer);
            addMouseMotionListener(pointer);
        }

        void setRange(double min, double max) {
            minimum = min;
            maximum = max;
        }

        void marks(List<Double> positions) {
            marks = positions;
            repaint();
        }

        double value() {
            return value;
        }

        void value(double next) {
            double clamped = Math.max(minimum, Math.min(maximum, next));
            if (clamped == value) {
                return;
            }
            value = clamped;
            repaint();
        }

        boolean dragging() {
            return dragging;
        }

        private void update(int x) {
            double track = Math.max(1, getWidth() - 2 * KNOB);
            double fraction = Math.max(0, Math.min(1, (double) (x - KNOB) / track));
            double next = minimum + (maximum - minimum) * fraction;
            if (next != value) {
                value = next;
                repaint();
            }
            onChange.run();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                // No background fill: the video shows through the strip.
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int width = getWidth();
                int height = getHeight();
                // Keep the painted bar at its old position while the hit target grows upward.
                int trackY = height - 9;
                int trackWidth = Math.max(1, width - 2 * KNOB);
                double fraction = maximum > minimum ? (value - minimum) / (maximum - minimum) : 0;
                double centre = KNOB + fraction * trackWidth;
                g.setColor(new Color(255, 255, 255, 90));
                g.fillRoundRect(KNOB, trackY - 2, trackWidth, 4, 3, 3);
                g.setColor(new Color(0x3EA6FF));
                g.fillRoundRect(KNOB, trackY - 2, (int) Math.round(centre - KNOB), 4, 3, 3);
                for (double mark : marks) {
                    int x = (int) Math.round(KNOB + mark * trackWidth);
                    g.setColor(new Color(0, 0, 0, 110));
                    g.fillRect(x - 1, trackY - 5, 3, 10);
                    g.setColor(new Color(255, 255, 255, 190));
                    g.fillRect(x, trackY - 4, 1, 8);
                }
                g.setColor(new Color(0x3EA6FF));
                g.fillOval((int) Math.round(centre) - KNOB, trackY - 6, 2 * KNOB, 2 * KNOB);
            } finally {
                g.dispose();
            }
        }
    }
}
