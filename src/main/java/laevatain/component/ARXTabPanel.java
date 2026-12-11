/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.component;

import java.awt.Color;
import java.awt.Graphics;
import java.awt.Rectangle;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;

import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.Timer;
import javax.swing.UIManager;

import com.formdev.flatlaf.ui.FlatTabbedPaneUI;
import javax.swing.event.ChangeEvent;
import javax.swing.event.ChangeListener;

import kiss.Variable;
import laevatain.ARXTextBinding;
import laevatain.preference.Theme;

/**
 * A reusable tab panel whose selection indicator slides to the selected tab.
 *
 * <p>
 * FlatLaf paints a static underline for the selected tab, so this component turns that indicator off
 * with the {@code JTabbedPane.tabType} client property and paints an animated one instead. Selection
 * changes ease the underline from its previous position to the new tab.
 * </p>
 */
public class ARXTabPanel extends JTabbedPane {

    private static final int DURATION = 240;

    private static final int UNDERLINE_HEIGHT = 3;

    private final Timer animator = new Timer(16, event -> animate());

    private int lastSelected = -1;

    private double x;

    private double width;

    private double fromX;

    private double fromWidth;

    private double toX;

    private double toWidth;

    private long started;

    private Color underline;

    public ARXTabPanel() {
        Color themed = UIManager.getColor("TabbedPane.underlineColor");
        underline = themed == null ? Theme.ACCENT : new Color(themed.getRGB(), true);
        setTabPlacement(JTabbedPane.TOP);
        installIndicatorUI();

        addChangeListener((ChangeListener) this::selectionChanged);
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent event) {
                if (!animator.isRunning()) {
                    snapToSelectedTab();
                }
                repaint();
            }
        });
        animator.setRepeats(true);
    }

    /** Adds a tab whose caption follows {@code title} when the language changes. */
    public ARXTabPanel addTab(Variable<String> title, JPanel pane) {
        String caption = title == null ? "" : title.get();
        int index = getTabCount();
        super.addTab(caption, pane);
        ARXTextBinding.onEDT(title, text -> {
            if (index < getTabCount()) {
                setTitleAt(index, text);
            }
        });
        return this;
    }

    /** Adds a tab with a fixed caption. */
    public ARXTabPanel addTab(String title, JPanel pane) {
        super.addTab(title, pane);
        return this;
    }

    /** Changes the colour of the sliding indicator. */
    public ARXTabPanel underline(Color color) {
        underline = color == null ? Theme.ACCENT : color;
        repaint();
        return this;
    }

    @Override
    public void paint(Graphics graphics) {
        super.paint(graphics);
        if (getSelectedIndex() < 0) {
            return;
        }
        if (width <= 0) {
            snapToSelectedTab();
        }
        Rectangle bounds = getBoundsAt(getSelectedIndex());
        int bottom = bounds == null ? getHeight() : bounds.y + bounds.height;
        int y = bottom - UNDERLINE_HEIGHT;
        Graphics g = graphics.create();
        g.setColor(underline);
        g.fillRoundRect((int) x, y, (int) width, UNDERLINE_HEIGHT, UNDERLINE_HEIGHT, UNDERLINE_HEIGHT);
        g.dispose();
    }

    private void snapToSelectedTab() {
        snapToTab(getSelectedIndex());
    }

    private void snapToTab(int index) {
        if (index < 0) {
            return;
        }
        Rectangle bounds = getBoundsAt(index);
        if (bounds == null) {
            return;
        }
        x = toX = bounds.x;
        width = toWidth = bounds.width;
    }

    private void selectionChanged(ChangeEvent event) {
        int index = getSelectedIndex();
        if (index < 0) {
            return;
        }
        if (lastSelected < 0) {
            snapToTab(index);
            repaint();
        } else {
            // The indicator may still be uninitialised if the panel was never resized. Start from
            // the previously selected tab so the first user click still slides visibly.
            if (width <= 0) {
                snapToTab(lastSelected);
            }
            Rectangle bounds = getBoundsAt(index);
            if (bounds != null) {
                toX = bounds.x;
                toWidth = bounds.width;
            }
            fromX = x;
            fromWidth = width;
            started = System.currentTimeMillis();
            if (!animator.isRunning()) {
                animator.start();
            }
        }
        lastSelected = index;
    }

    private void animate() {
        // Read the live tab bounds on every frame: a layout change while the animation runs must not
        // leave the indicator travelling towards an obsolete position.
        Rectangle bounds = getBoundsAt(getSelectedIndex());
        if (bounds == null) {
            return;
        }
        toX = bounds.x;
        toWidth = bounds.width;
        double progress = Math.min(1d, (double) (System.currentTimeMillis() - started) / DURATION);
        double eased = progress < 0.5d ? 2d * progress * progress
                : 1d - Math.pow(-2d * progress + 2d, 2d) / 2d;
        x = fromX + (toX - fromX) * eased;
        width = fromWidth + (toWidth - fromWidth) * eased;
        repaint();
        if (progress >= 1d) {
            animator.stop();
        }
    }

    @Override
    public void updateUI() {
        super.updateUI();
        installIndicatorUI();
    }

    /** Suppresses FlatLaf's static underline; the animated one below replaces it. */
    private void installIndicatorUI() {
        if (getUI() instanceof FlatTabbedPaneUI && !(getUI() instanceof IndicatorTabbedPaneUI)) {
            setUI(new IndicatorTabbedPaneUI());
        }
    }

    private static final class IndicatorTabbedPaneUI extends FlatTabbedPaneUI {
        @Override
        protected void paintTabSelection(Graphics graphics, int tabPlacement, int x, int y, int width, int height,
                int tabIndex) {
            // Painted by ARXTabPanel.paint instead.
        }
    }

    double indicatorX() {
        return x;
    }

    double targetX() {
        return toX;
    }

    double indicatorWidth() {
        return width;
    }

    Color underlineColorForTest() {
        return underline;
    }

    void tick() {
        animate();
    }
}
