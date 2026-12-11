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

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Rectangle;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.Timer;

import kiss.Variable;
import laevatain.ARXTextBinding;
import laevatain.preference.Theme;

/**
 * A tab panel whose selection indicator slides between tabs.
 *
 * <p>
 * The header is a plain row of buttons; the underline is painted by the header so it can be moved
 * independently of the tab buttons. Selection changes animate the underline from its previous
 * position to the newly selected tab.
 * </p>
 */
public class ARXTabPanel extends JPanel {

    private static final int DURATION = 180;

    private static final int UNDERLINE_HEIGHT = 3;

    private final List<JButton> buttons = new ArrayList<>();

    private final List<JPanel> panes = new ArrayList<>();

    private final CardLayout cards = new CardLayout();

    private final JPanel content = new JPanel(cards);

    private final JPanel header = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0)) {
        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (selected >= 0 && underline != null && width > 0) {
                Graphics g = graphics.create();
                g.setColor(underline);
                g.fillRoundRect((int) x, getHeight() - UNDERLINE_HEIGHT, (int) width, UNDERLINE_HEIGHT,
                        UNDERLINE_HEIGHT, UNDERLINE_HEIGHT);
                g.dispose();
            }
        }
    };

    private final Timer animator = new Timer(16, event -> animate());

    private int selected = -1;

    private double x;

    private double width;

    private double fromX;

    private double fromWidth;

    private double toX;

    private double toWidth;

    private long started;

    private Color underline = Theme.ACCENT;

    public ARXTabPanel() {
        setLayout(new BorderLayout(0, 10));
        setOpaque(false);
        header.setOpaque(false);
        content.setOpaque(false);
        add(header, BorderLayout.NORTH);
        add(content, BorderLayout.CENTER);

        animator.setRepeats(false);
        header.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent event) {
                if (selected >= 0) {
                    Rectangle bounds = target();
                    x = toX = bounds.x;
                    width = toWidth = bounds.width;
                    animator.stop();
                    header.repaint();
                }
            }
        });
    }

    /** Adds a tab whose caption follows {@code title} when the language changes. */
    public ARXTabPanel addTab(Variable<String> title, JPanel pane) {
        int index = buttons.size();
        JButton button = new JButton();
        button.setBorder(BorderFactory.createEmptyBorder(8, 12, 10, 12));
        button.setBorderPainted(false);
        button.setContentAreaFilled(false);
        button.setFocusable(false);
        button.setFont(Theme.font(Font.BOLD, 13));
        button.setForeground(Theme.MUTED);
        button.addActionListener(event -> setSelectedIndex(index));
        ARXTextBinding.onEDT(title, button::setText);

        buttons.add(button);
        panes.add(pane);
        header.add(button);
        content.add(pane, Integer.toString(index));
        if (selected < 0) {
            setSelectedIndex(0);
        } else {
            updateColors();
        }
        header.revalidate();
        return this;
    }

    /** Adds a tab with a fixed caption. */
    public ARXTabPanel addTab(String title, JPanel pane) {
        return addTab(Variable.of(title), pane);
    }

    public void setSelectedIndex(int index) {
        if (index < 0 || index >= buttons.size()) {
            return;
        }
        int previous = selected;
        selected = index;
        cards.show(content, Integer.toString(index));
        updateColors();

        Rectangle bounds = target();
        toX = bounds.x;
        toWidth = bounds.width;
        if (previous < 0 || !animator.isRunning() && Math.abs(x - toX) < 1 && Math.abs(width - toWidth) < 1) {
            x = toX;
            width = toWidth;
            header.repaint();
            return;
        }
        fromX = x;
        fromWidth = width;
        started = System.currentTimeMillis();
        if (!animator.isRunning()) {
            animator.start();
        }
    }

    public int getSelectedIndex() {
        return selected;
    }

    public void setSelectedComponent(JPanel pane) {
        int index = panes.indexOf(pane);
        if (index >= 0) {
            setSelectedIndex(index);
        }
    }

    public JPanel getSelectedComponent() {
        return selected < 0 ? null : panes.get(selected);
    }

    /** Changes the colour of the sliding indicator. */
    public ARXTabPanel underline(Color color) {
        underline = color == null ? Theme.ACCENT : color;
        header.repaint();
        return this;
    }

    private Rectangle target() {
        return selected < 0 ? new Rectangle() : buttons.get(selected).getBounds();
    }

    private void updateColors() {
        for (int i = 0; i < buttons.size(); i++) {
            JButton button = buttons.get(i);
            button.setForeground(i == selected ? Theme.TEXT : Theme.MUTED);
            button.setFont(Theme.font(i == selected ? Font.BOLD : Font.PLAIN, 13));
        }
    }

    private void animate() {
        double progress = Math.min(1d, (double) (System.currentTimeMillis() - started) / DURATION);
        double eased = 1d - Math.pow(1d - progress, 3);
        x = fromX + (toX - fromX) * eased;
        width = fromWidth + (toWidth - fromWidth) * eased;
        header.repaint();
        if (progress >= 1d) {
            animator.stop();
        }
    }
}
