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
import java.awt.Point;
import java.awt.Rectangle;

import javax.swing.JComponent;
import javax.swing.JLayeredPane;
import javax.swing.JRootPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import laevatain.util.ThemedColor;

/**
 * An animated popup built on {@link ARXLayer}.
 * <p>
 * The layer owns the overlay lifecycle, animation and input handling; this class only decides where
 * the popup sits and exposes a small builder-style configuration API.
 * </p>
 * <p>
 * Placement: the popup is attached to an <em>anchor</em> component on one of its four
 * {@link Side sides}, {@link #gap(int) gap} pixels away and centred along that side. By default the
 * anchor is the owner and the side is {@link Side#TOP}. When the popup does not fit on the chosen
 * side it flips to the opposite side if that one fits, and it is finally kept inside the window.
 * </p>
 * <p>
 * Animation, chosen with {@link #animation(Animation)}: {@link Animation#DIRECTIONAL} (the default)
 * grows out of the anchor, fading in while sliding away from it and scaling up from the edge that
 * faces it, then shrinks back toward it when closing; {@link Animation#HORIZONTAL} fades in while
 * sliding from the left to its place and fades out while sliding to the right.
 * </p>
 */
public final class ARXPopup {

    /** The side of the anchor on which the popup appears. */
    public enum Side {
        TOP, BOTTOM, LEFT, RIGHT;

        Side opposite() {
            return switch (this) {
            case TOP -> BOTTOM;
            case BOTTOM -> TOP;
            case LEFT -> RIGHT;
            case RIGHT -> LEFT;
            };
        }
    }

    /** Presets for the soft shadow drawn around the popup. */
    public enum Shadow {
        NONE, SMALL, MEDIUM, LARGE
    }

    /** The motion used when the popup opens and closes; both patterns fade as they slide. */
    public enum Animation {
        /** Slides in from the left and out to the right. */
        HORIZONTAL,
        /**
         * Slides in away from the anchor along the placement side, and back toward it when closing.
         */
        DIRECTIONAL
    }

    private static final String BACKGROUND_KEY = "PopupMenu.background";

    private static final Color BACKGROUND_FALLBACK = new Color(24, 24, 24);

    private static final int TRAVEL = 24;

    private static final int SHIFT = 15;

    private static final float OPACITY = 0.95f;

    private final Component owner;

    private final ARXLayer layer;

    private Component anchor;

    private Side side = Side.TOP;

    private Animation animation = Animation.DIRECTIONAL;

    private int travelX = TRAVEL;

    private int travelY;

    private int shift = SHIFT;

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
        this.layer = new ARXLayer(owner, content).layer(JLayeredPane.POPUP_LAYER)
                .bounds(this::bounds)
                .duration(200, 140)
                .easing(ARXLayer.Easing.EASE_OUT_QUART, ARXLayer.Easing.EASE_IN_QUART)
                .scale(1)
                .round(menuRound())
                .shadow(ARXLayer.Shadow.MEDIUM)
                .background(ThemedColor.of(BACKGROUND_KEY, BACKGROUND_FALLBACK, OPACITY))
                .dismissOnOutsideClick(true)
                .closeOnEscape(true);
        applyAnimation(side);
    }

    /** Shows the popup next to its anchor, on the opposite side when the chosen one has no room. */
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

    /** Sets the component the popup is attached to; {@code null} means the owner. */
    public ARXPopup anchor(Component anchor) {
        this.anchor = anchor;
        return this;
    }

    /** Sets the side of the anchor the popup appears on; {@code null} means {@link Side#TOP}. */
    public ARXPopup side(Side side) {
        this.side = side == null ? Side.TOP : side;
        return this;
    }

    /** Attaches the popup to {@code anchor} on the given side. */
    public ARXPopup anchor(Component anchor, Side side) {
        return anchor(anchor).side(side);
    }

    /** Sets the distance between the anchor and the popup. */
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

    /** Sets the same open and close duration in milliseconds. */
    public ARXPopup duration(int milliseconds) {
        layer.duration(milliseconds);
        return this;
    }

    /** Sets separate open and close durations in milliseconds; closing is usually quicker. */
    public ARXPopup duration(int enter, int exit) {
        layer.duration(enter, exit);
        return this;
    }

    /** Uses the same timing curve for opening and closing. */
    public ARXPopup easing(ARXLayer.Easing easing) {
        layer.easing(easing);
        return this;
    }

    /**
     * Sets separate timing curves for opening and closing, e.g. {@code EASE_OUT} then
     * {@code EASE_IN}.
     */
    public ARXPopup easing(ARXLayer.Easing enter, ARXLayer.Easing exit) {
        layer.easing(enter, exit);
        return this;
    }

    /**
     * Uses a custom cubic-bezier timing curve (CSS {@code cubic-bezier} values) in both directions.
     */
    public ARXPopup easing(float x1, float y1, float x2, float y2) {
        layer.easing(x1, y1, x2, y2);
        return this;
    }

    /** Chooses how the popup appears and disappears. */
    public ARXPopup animation(Animation animation) {
        this.animation = animation == null ? Animation.DIRECTIONAL : animation;
        applyAnimation(side);
        return this;
    }

    /**
     * Sets how far a {@link Animation#HORIZONTAL} popup travels. It slides in from {@code (-x, -y)}
     * and out to {@code (x, y)}, so the default horizontal travel enters from the left and leaves
     * to the right.
     */
    public ARXPopup animateDistance(int x, int y) {
        travelX = x;
        travelY = y;
        applyAnimation(side);
        return this;
    }

    /** Sets how far a {@link Animation#DIRECTIONAL} popup travels along its placement axis. */
    public ARXPopup animateDistance(int pixels) {
        shift = Math.max(0, pixels);
        applyAnimation(side);
        return this;
    }

    /** Sets the corner radius and the shadow preset. */
    public ARXPopup border(int round, Shadow shadow) {
        layer.round(round).shadow(map(shadow));
        return this;
    }

    /** Sets the scale the popup grows from while opening (e.g. 0.96); 1 disables scaling. */
    public ARXPopup scale(float scale) {
        layer.scale(scale);
        return this;
    }

    /** Sets the 1px outline colour; {@code null} derives a faint one from the background. */
    public ARXPopup outline(Color color) {
        layer.outline(color);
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
        layer.background(ThemedColor.of(BACKGROUND_KEY, BACKGROUND_FALLBACK, Math.max(0f, Math.min(1f, opacity))));
        return this;
    }

    /** Returns the popup's content component. */
    public JComponent content() {
        return layer.content();
    }

    /**
     * Configures the layer's entrance and exit offsets for the chosen pattern and placement side.
     */
    private void applyAnimation(Side placed) {
        if (animation == Animation.HORIZONTAL) {
            layer.enterFrom(-travelX, -travelY).exitTo(travelX, travelY).scaleOrigin(0.5f, 0.5f);
            return;
        }
        // Start next to the anchor and move away from it; closing returns the same way.
        int dx = 0;
        int dy = 0;
        switch (placed) {
        case TOP -> dy = shift;
        case BOTTOM -> dy = -shift;
        case LEFT -> dx = shift;
        case RIGHT -> dx = -shift;
        }
        layer.enterFrom(dx, dy).exitTo(dx, dy);
        // Grow out of the edge that faces the anchor, like it is attached to it.
        switch (placed) {
        case TOP -> layer.scaleOrigin(0.5f, 1f);
        case BOTTOM -> layer.scaleOrigin(0.5f, 0f);
        case LEFT -> layer.scaleOrigin(1f, 0.5f);
        case RIGHT -> layer.scaleOrigin(0f, 0.5f);
        }
    }

    /** The size of the visible panel; the shadow is drawn around it by the layer. */
    private Dimension size() {
        Dimension preferred = layer.content().getPreferredSize();
        return new Dimension(width >= 0 ? width : preferred.width, height >= 0 ? height : preferred.height);
    }

    /** Computes the surface rectangle in layered-pane coordinates. */
    private Rectangle bounds() {
        JRootPane root = SwingUtilities.getRootPane(owner);
        if (root == null) {
            return null;
        }
        JLayeredPane pane = root.getLayeredPane();
        Component target = anchor != null ? anchor : owner;
        Dimension size = size();
        Rectangle area = SwingUtilities.convertRectangle(target, new Rectangle(target.getSize()), pane);

        Side placed = side;
        Point point = place(placed, area, size);
        if (!fits(placed, point, size, pane)) {
            Side flipped = placed.opposite();
            Point other = place(flipped, area, size);
            if (fits(flipped, other, size, pane)) {
                placed = flipped;
                point = other;
            }
        }
        // The slide direction follows the side actually used, which may have been flipped above.
        applyAnimation(placed);

        // Last resort: never leave the window (the left/top edge wins when the pane is too small).
        int x = Math.max(0, Math.min(point.x, pane.getWidth() - size.width));
        int y = Math.max(0, Math.min(point.y, pane.getHeight() - size.height));

        // The layer draws the shadow outside these bounds.
        return new Rectangle(x, y, size.width, size.height);
    }

    private Point place(Side side, Rectangle anchor, Dimension size) {
        return switch (side) {
        case TOP -> new Point(anchor.x + (anchor.width - size.width) / 2, anchor.y - gap - size.height);
        case BOTTOM -> new Point(anchor.x + (anchor.width - size.width) / 2, anchor.y + anchor.height + gap);
        case LEFT -> new Point(anchor.x - gap - size.width, anchor.y + (anchor.height - size.height) / 2);
        case RIGHT -> new Point(anchor.x + anchor.width + gap, anchor.y + (anchor.height - size.height) / 2);
        };
    }

    /** Only the axis the popup was pushed along matters; the other axis is handled by clamping. */
    private static boolean fits(Side side, Point point, Dimension size, JLayeredPane pane) {
        return switch (side) {
        case TOP -> point.y >= 0;
        case BOTTOM -> point.y + size.height <= pane.getHeight();
        case LEFT -> point.x >= 0;
        case RIGHT -> point.x + size.width <= pane.getWidth();
        };
    }

    /** The same corner radius FlatLaf uses for its popup menus, so both menus look alike. */
    private static int menuRound() {
        int arc = UIManager.getInt("PopupMenu.borderCornerRadius");
        return arc > 0 ? arc : 4;
    }

    private static ARXLayer.Shadow map(Shadow shadow) {
        if (shadow == null) {
            return ARXLayer.Shadow.NONE;
        }
        return switch (shadow) {
        case NONE -> ARXLayer.Shadow.NONE;
        case SMALL -> ARXLayer.Shadow.SMALL;
        case MEDIUM -> ARXLayer.Shadow.MEDIUM;
        case LARGE -> ARXLayer.Shadow.LARGE;
        };
    }
}