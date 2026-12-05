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

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.UIManager;

import laevatain.api.ComponentHelper;
import laevatain.preference.Theme;
import laevatain.util.InspectorSupport;

/**
 * A segmented, single-choice toggle control. Every option shares one rounded frame; the selected
 * segment is filled with the accent colour and the remaining segments stay on the surface colour.
 *
 * @param <T> the option type, rendered through {@link String#valueOf(Object)}
 */
public final class ARXToggleButton<T> extends JComponent implements ComponentHelper<ARXToggleButton<T>> {

    private static final int ARC = 8;

    /** Horizontal room around the longest label in one segment. */
    private static final int LABEL_PADDING = 28;

    private final List<T> items;

    private final List<Consumer<T>> listeners = new ArrayList<>();

    private int selectedIndex;

    private int hoverIndex = -1;

    /**
     * @param items the selectable options; the first one is selected initially
     */
    @SafeVarargs
    public ARXToggleButton(T... items) {
        this(Arrays.asList(items));
    }

    /**
     * @param items the selectable options; the first one is selected initially
     */
    public ARXToggleButton(List<T> items) {
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("items are required");
        }
        this.items = List.copyOf(items);
        setFocusable(true);
        setOpaque(false);
        setFont(UIManager.getFont("Button.font"));
        addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                if (!isEnabled()) {
                    return;
                }
                requestFocusInWindow();
                selectAt(event.getX());
            }

            @Override
            public void mouseExited(MouseEvent event) {
                setHover(-1);
            }
        });
        addMouseMotionListener(new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent event) {
                if (isEnabled()) {
                    setHover(indexAt(event.getX()));
                }
            }
        });
        addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusGained(java.awt.event.FocusEvent event) {
                repaint();
            }

            @Override
            public void focusLost(java.awt.event.FocusEvent event) {
                repaint();
            }
        });
        bindKey(KeyEvent.VK_LEFT, "previous", -1);
        bindKey(KeyEvent.VK_RIGHT, "next", 1);
        InspectorSupport.register(this);
    }

    /** Registers a listener invoked after the selected option changes. */
    public ARXToggleButton<T> onSelected(Consumer<T> listener) {
        if (listener != null) {
            listeners.add(listener);
        }
        return this;
    }

    /** @return the currently selected option */
    public T getSelectedItem() {
        return items.get(selectedIndex);
    }

    /** Selects an option by value; unknown values are rejected. */
    public void setSelectedItem(T item) {
        int index = items.indexOf(item);
        if (index < 0) {
            throw new IllegalArgumentException("Unknown item: " + item);
        }
        setSelectedIndex(index);
    }

    /** @return the selected option index */
    public int getSelectedIndex() {
        return selectedIndex;
    }

    /** Selects an option by position and notifies listeners when it changes. */
    public void setSelectedIndex(int index) {
        if (index < 0 || index >= items.size()) {
            throw new IllegalArgumentException("Invalid item index: " + index);
        }
        if (selectedIndex == index) {
            return;
        }
        selectedIndex = index;
        repaint();
        T selected = items.get(index);
        for (Consumer<T> listener : listeners) {
            listener.accept(selected);
        }
    }

    /** @return the number of options */
    public int getItemCount() {
        return items.size();
    }

    /** @return the option at the given index */
    public T getItemAt(int index) {
        return items.get(index);
    }

    private void bindKey(int keyCode, String name, int direction) {
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(keyCode, 0), name);
        getActionMap().put(name, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                if (!isEnabled()) {
                    return;
                }
                int next = (selectedIndex + direction + items.size()) % items.size();
                setSelectedIndex(next);
            }
        });
    }

    private void selectAt(int x) {
        int index = indexAt(x);
        if (index >= 0) {
            setSelectedIndex(index);
        }
    }

    private int indexAt(int x) {
        int width = getWidth();
        if (width <= 0 || items.isEmpty()) {
            return -1;
        }
        return Math.max(0, Math.min(items.size() - 1, x * items.size() / width));
    }

    private void setHover(int index) {
        if (hoverIndex != index) {
            hoverIndex = index;
            repaint();
        }
    }

    @Override
    public Dimension getPreferredSize() {
        FontMetrics metrics = getFontMetrics(getFont());
        int segment = 0;
        for (T item : items) {
            segment = Math.max(segment, metrics.stringWidth(String.valueOf(item)));
        }
        segment += LABEL_PADDING;
        int height = Theme.buttonHeight(getFont());
        return new Dimension(segment * items.size(), height);
    }

    @Override
    public Dimension getMinimumSize() {
        return getPreferredSize();
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int width = getWidth();
            int height = getHeight();
            if (width <= 0 || height <= 0) {
                return;
            }

            Shape frame = new RoundRectangle2D.Float(0.5f, 0.5f, width - 1f, height - 1f, ARC, ARC);
            float segment = (float) width / items.size();
            Color accent = isEnabled() ? Theme.ACCENT : Theme.FAINT;
            Color surface = isEnabled() ? Theme.SURFACE : Theme.BACKGROUND;
            Color selectedForeground = isEnabled() ? selectedText() : Theme.MUTED;
            Color unselectedForeground = isEnabled() ? Theme.ACCENT_DARK : Theme.MUTED;

            g.setColor(surface);
            g.fill(frame);

            if (isEnabled() && hoverIndex >= 0 && hoverIndex != selectedIndex) {
                Shape old = g.getClip();
                g.clip(frame);
                g.setColor(Theme.ACCENT_SOFT);
                g.fillRect(Math.round(segment * hoverIndex), 0, Math.round(segment), height);
                g.setClip(old);
            }

            Shape old = g.getClip();
            g.clip(frame);
            g.setColor(accent);
            g.fillRect(Math.round(segment * selectedIndex), 0, Math.round(segment), height);
            g.setClip(old);

            g.setColor(accent);
            g.setStroke(new BasicStroke(1.2f));
            g.draw(frame);

            FontMetrics metrics = g.getFontMetrics();
            for (int index = 0; index < items.size(); index++) {
                String label = String.valueOf(items.get(index));
                int center = Math.round(segment * index + segment / 2);
                int x = center - metrics.stringWidth(label) / 2;
                int y = (height - metrics.getHeight()) / 2 + metrics.getAscent();
                g.setColor(index == selectedIndex ? selectedForeground : unselectedForeground);
                g.drawString(label, x, y);
            }

            if (isFocusOwner()) {
                g.setColor(unselectedForeground);
                g.setStroke(new BasicStroke(1.2f));
                g.draw(new RoundRectangle2D.Float(3.5f, 3.5f, width - 7f, height - 7f, ARC - 3, ARC - 3));
            }
        } finally {
            g.dispose();
        }
    }

    private static Color selectedText() {
        Color color = UIManager.getColor("Button.defaultForeground");
        return color != null ? color : Color.WHITE;
    }
}
