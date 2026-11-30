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

import laevatain.util.ThemedColor;
import raven.modal.option.BorderOption;

/**
 * An animated popup built on {@link ARXLayer}.
 * <p>
 * The layer owns the overlay lifecycle, animation and input handling; this class only decides where
 * the popup sits (centred above its owner, or below when there is not enough room) and exposes a
 * small builder-style configuration API.
 * </p>
 */
public final class ARXPopup {

    private static final String BACKGROUND_KEY = "PopupMenu.background";

    private static final Color BACKGROUND_FALLBACK = new Color(24, 24, 24);

    private final Component owner;

    private final ARXLayer layer;

    private int gap = 10;

    private int width = -1;

    private int height = -1;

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
        this.layer = new ARXLayer(owner, content)
                .layer(JLayeredPane.POPUP_LAYER)
                .bounds(this::bounds)
                .duration(160)
                .animateDistance(0, 8)
                .round(8)
                .shadow(ARXLayer.Shadow.SMALL)
                .background(ThemedColor.of(BACKGROUND_KEY, BACKGROUND_FALLBACK, 0.7f))
                .dismissOnOutsideClick(true)
                .closeOnEscape(true);
    }

    /** Shows the popup above its owner, or below when there is not enough room above. */
    public void show() {
        layer.show();
    }

    /** Closes the popup with its close animation. */
    public void close() {
        layer.close();
    }

    /** Closes the popup at once, so it can be reopened immediately with new settings. */
    public void closeImmediately() {
        layer.closeImmediately();
    }

    /** @return true while the popup is showing */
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
    public ARXPopup border(int round, BorderOption.Shadow shadow) {
        layer.round(round).shadow(map(shadow));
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

    /** Sets the panel's background opacity; 0 is fully transparent, 1 is opaque. */
    public ARXPopup backgroundOpacity(float opacity) {
        layer.background(ThemedColor.of(BACKGROUND_KEY, BACKGROUND_FALLBACK,
                Math.max(0f, Math.min(1f, opacity))));
        return this;
    }

    /** Returns the popup's content component. */
    public JComponent content() {
        return layer.content();
    }

    private Dimension size() {
        Dimension preferred = layer.content().getPreferredSize();
        return new Dimension(width >= 0 ? width : preferred.width, height >= 0 ? height : preferred.height);
    }

    /** Computes the surface rectangle in layered-pane coordinates. */
    private Rectangle bounds() {
        RootPaneContainer container = rootPane(owner);
        if (container == null) {
            return null;
        }
        JComponent root = container.getRootPane().getLayeredPane();
        Dimension size = size();
        Rectangle area = SwingUtilities.convertRectangle(owner,
                new Rectangle(owner.getWidth(), owner.getHeight()), root);
        int x = area.x + (area.width - size.width) / 2;
        int y = area.y - gap - size.height;
        if (y < 0) {
            y = area.y + area.height + gap;
        }
        return new Rectangle(x, y, size.width, size.height);
    }

    private static ARXLayer.Shadow map(BorderOption.Shadow shadow) {
        if (shadow == null) {
            return ARXLayer.Shadow.NONE;
        }
        return switch (shadow) {
            case NONE -> ARXLayer.Shadow.NONE;
            case SMALL -> ARXLayer.Shadow.SMALL;
            case MEDIUM -> ARXLayer.Shadow.MEDIUM;
            case LARGE -> ARXLayer.Shadow.LARGE;
            default -> ARXLayer.Shadow.LARGE;
        };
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
