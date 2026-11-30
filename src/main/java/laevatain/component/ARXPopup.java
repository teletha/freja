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
import java.awt.Rectangle;

import javax.swing.JComponent;
import javax.swing.JLayeredPane;
import javax.swing.RootPaneContainer;
import javax.swing.SwingUtilities;

/**
 * An animated popup which floats above its owner inside the owning window.
 * <p>
 * Positioning and the overlay lifecycle are handled by {@link ARXLayer}; this class only decides
 * where the popup sits relative to its owner and exposes a small builder-style configuration API.
 * </p>
 */
public final class ARXPopup {

    private static final Color BACKGROUND = new Color(24, 24, 24);

    private final Component owner;

    private final JComponent content;

    private final ARXLayer layer;

    private int gap = 10;

    private int width = -1;

    private int height = -1;

    private float opacity = 0.7f;

    /**
     * Creates a popup which appears above its owner.
     *
     * @param owner the component the popup belongs to
     * @param content the content shown inside the popup
     */
    public ARXPopup(Component owner, JComponent content) {
        if (owner == null || content == null) {
            throw new IllegalArgumentException("owner and content are required");
        }
        this.owner = owner;
        this.content = content;
        this.layer = new ARXLayer(owner, content)
                .layer(JLayeredPane.POPUP_LAYER)
                .duration(160)
                .animateDistance(0, 8)
                .round(8)
                .shadow(ARXLayer.Shadow.SMALL)
                .background(withOpacity(BACKGROUND, opacity))
                .dismissOnOutsideClick(true)
                .closeOnEscape(true);
    }

    /** Shows the popup above its owner, or below when there is not enough room above. */
    public void show() {
        Dimension size = size();
        layer.bounds(() -> bounds(size));
        layer.show();
    }

    /** Closes the popup with its close animation. */
    public void close() {
        layer.close();
    }

    /**
     * Whether the popup is currently open.
     *
     * @return true while the popup is showing
     */
    public boolean isShowing() {
        return layer.isShowing();
    }

    /** Sets the distance between the owner and the popup. */
    public ARXPopup gap(int pixels) {
        gap = Math.max(0, pixels);
        return this;
    }

    /** Pins the popup to an explicit size; -1 uses the content's preferred size. */
    public ARXPopup size(int width, int height) {
        this.width = width;
        this.height = height;
        return this;
    }

    /** Sets the open/close animation duration in milliseconds. */
    public ARXPopup duration(int milliseconds) {
        layer.duration(milliseconds);
        return this;
    }

    /** Sets how far the popup travels while animating. */
    public ARXPopup animateDistance(int x, int y) {
        layer.animateDistance(x, y);
        return this;
    }

    /** Sets the corner radius and the shadow preset. */
    public ARXPopup border(int round, ARXLayer.Shadow shadow) {
        layer.round(round).shadow(shadow);
        return this;
    }

    /** Sets whether an outside click dismisses the popup. */
    public ARXPopup dismissOnOutsideClick(boolean dismiss) {
        layer.dismissOnOutsideClick(dismiss);
        return this;
    }

    /** Sets whether Escape dismisses the popup. */
    public ARXPopup closeOnEscape(boolean close) {
        layer.closeOnEscape(close);
        return this;
    }

    /**
     * Sets the panel's background opacity: 0 is fully transparent, 1 is opaque. The default is 0.7.
     */
    public ARXPopup backgroundOpacity(float value) {
        opacity = Math.max(0f, Math.min(1f, value));
        layer.background(withOpacity(BACKGROUND, opacity));
        return this;
    }

    /** Returns the popup's content component. */
    public JComponent content() {
        return content;
    }

    private Dimension size() {
        Dimension preferred = content.getPreferredSize();
        return new Dimension(width >= 0 ? width : preferred.width, height >= 0 ? height : preferred.height);
    }

    private Rectangle bounds(Dimension size) {
        RootPaneContainer container = rootPane(owner);
        if (container == null) {
            return null;
        }
        Rectangle source = new Rectangle(owner.getWidth(), owner.getHeight());
        Rectangle area = SwingUtilities.convertRectangle(owner, source, container.getRootPane().getLayeredPane());
        int x = area.x + (area.width - size.width) / 2;
        int y = area.y - gap - size.height;
        if (y < 0) {
            y = area.y + area.height + gap;
        }
        return new Rectangle(x, y, size.width, size.height);
    }

    private static Color withOpacity(Color color, float opacity) {
        return new Color(color.getRed(), color.getGreen(), color.getBlue(), (int) Math.round(opacity * 255));
    }

    private static RootPaneContainer rootPane(Component component) {
        for (Component current = component; current != null; current = current.getParent()) {
            if (current instanceof RootPaneContainer container) {
                return container;
            }
        }
        return null;
    }
}
