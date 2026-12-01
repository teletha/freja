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

import static laevatain.preference.Theme.Key.*;

import java.awt.Color;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Insets;
import java.awt.Toolkit;

import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.UIManager;

import com.formdev.flatlaf.ui.FlatLineBorder;
import com.formdev.flatlaf.util.UIScale;

import kiss.Disposable;
import kiss.Variable;
import laevatain.ARXTextBinding;
import laevatain.api.ButtonHelper;
import laevatain.api.ComponentHelper;
import laevatain.util.InspectorSupport;

/**
 * A reusable FlatLaf button with a flat look, rounded corners and a hover style. All colours and
 * the
 * corner radius come from the active FlatLaf theme, so the button follows runtime theme changes.
 */
public class ARXButton extends JButton implements ComponentHelper<ARXButton>, ButtonHelper<ARXButton> {

    /** Predefined button roles, each mapped to FlatLaf UI defaults. */
    public enum Variant {
        PRIMARY, SECONDARY, TINTED, DANGER
    }

    /** Large enough that FlatLaf always clamps it to half the button height. */
    private static final int PILL_ARC = 999;

    /** A comfortable width so a short label still reads as a pill rather than a tiny capsule. */
    private static final int PILL_MIN_WIDTH = 88;

    private final Variant variant;

    /** -1 follows the theme; a non-negative value overrides the corner diameter in pixels. */
    private int arc = -1;

    /** -1 follows the label; a non-negative value becomes the lower bound of the button width. */
    private int minWidth = -1;

    /**
     * When true, the resting state blends into the enclosing panel and only hover paints a colour.
     */
    private final boolean blendWithParent;

    private boolean hovering;

    /** Toggle buttons use a soft accent fill instead of a check mark to show their active state. */
    private boolean selected;

    /**
     * @param text the button label, or null for an icon-only button
     * @param icon the icon, or null for a text-only button
     * @param variant the role whose FlatLaf colours are used
     * @param action invoked on click
     */
    public ARXButton(String text, Icon icon, Variant variant, Runnable action) {
        // Secondary buttons have no resting fill of their own: they merge into the surrounding
        // panel and only paint FlatLaf's hover colour while the pointer is over them.
        this(text, icon, variant, action, variant == Variant.SECONDARY);
        InspectorSupport.register(this);
    }

    /**
     * @param text the button label, or null for an icon-only button
     * @param icon the icon, or null for a text-only button
     * @param variant the role whose FlatLaf colours are used
     * @param action invoked on click
     */
    public ARXButton(Variable<String> text, Icon icon, Variant variant, Runnable action) {
        // Secondary buttons have no resting fill of their own: they merge into the surrounding
        // panel and only paint FlatLaf's hover colour while the pointer is over them.
        this(text, icon, variant, action, variant == Variant.SECONDARY);
        InspectorSupport.register(this);
    }

    /**
     * @param blendWithParent whether the resting background matches the enclosing panel instead of
     *            the FlatLaf button background
     */
    public ARXButton(String text, Icon icon, Variant variant, Runnable action, boolean blendWithParent) {
        this(text == null ? null : Variable.of(text), icon, variant, action, blendWithParent);
        InspectorSupport.register(this);
    }

    /**
     * @param blendWithParent whether the resting background matches the enclosing panel instead of
     *            the FlatLaf button background
     */
    public ARXButton(Variable<String> text, Icon icon, Variant variant, Runnable action, boolean blendWithParent) {
        super(text == null ? null : text.get(), icon);
        setText(text);
        this.variant = variant;
        this.blendWithParent = blendWithParent;
        focusable(false).opaque(true).contentAreaFilled(true).borderPainted(true);
        onAction(action).onEntered(event -> {
            hovering = true;
            applyStyle();
        }).onExited(event -> {
            hovering = false;
            applyStyle();
        });
        applyStyle();
        InspectorSupport.register(this);
    }

    /**
     * Overrides the corner diameter in pixels; -1 restores the active theme's {@code Button.arc}.
     */
    public ARXButton arc(int arc) {
        this.arc = arc;
        applyStyle();
        return this;
    }

    /**
     * Makes the button fully rounded and gives it a comfortable minimum width, so a short label
     * does not collapse the pill to the text width.
     */
    public ARXButton pill() {
        return pill(PILL_MIN_WIDTH);
    }

    /** Makes the button fully rounded with the given minimum width in pixels. */
    public ARXButton pill(int minWidth) {
        arc(PILL_ARC);
        return minWidth(minWidth);
    }

    /** Ensures the button is at least {@code width} pixels wide, whatever the label needs. */
    public ARXButton minWidth(int width) {
        this.minWidth = width;
        revalidate();
        repaint();
        return this;
    }

    @Override
    public Dimension getPreferredSize() {
        return withMinWidth(super.getPreferredSize());
    }

    @Override
    public Dimension getMinimumSize() {
        return withMinWidth(super.getMinimumSize());
    }

    private Dimension withMinWidth(Dimension size) {
        if (minWidth > size.width) {
            size.width = minWidth;
        }
        return size;
    }

    /**
     * The height an ARX button with the given font prefers under the current look and feel. Sibling
     * controls which sit beside buttons use this to share their vertical rhythm without pinning a
     * pixel height that would break when the font or theme changes. The active theme must publish
     * its padding under {@code BUTTON_PADDING}.
     */
    static int preferredHeight(Font font) {
        FontMetrics metrics = Toolkit.getDefaultToolkit().getFontMetrics(font);
        Insets padding = UIManager.getInsets(BUTTON_PADDING);
        // FlatLineBorder scales its insets with the display scale, so do the same here.
        return metrics.getHeight() + UIScale.scale(padding.top) + UIScale.scale(padding.bottom);
    }

    /**
     * Gives a sibling control this button's height, unless the caller pinned an explicit size.
     *
     * @param size the sibling's own preferred or minimum size
     * @param explicit whether the caller set that size explicitly
     * @param font the font the sibling renders with
     */
    static Dimension withButtonHeight(Dimension size, boolean explicit, Font font) {
        if (!explicit) {
            size.height = preferredHeight(font);
        }
        return size;
    }

    /** Whether this button is in its active state, painted with the soft accent fill. */
    @Override
    public boolean isSelected() {
        return selected;
    }

    /** Changes the active state and repaints with the corresponding style. */
    @Override
    public void setSelected(boolean selected) {
        if (this.selected == selected) {
            return;
        }
        this.selected = selected;
        applyStyle();
    }

    private Disposable textBinding;

    private Disposable tipBinding;

    public void setText(Variable<String> text) {
        if (textBinding != null) {
            textBinding.dispose();
            textBinding = null;
        }
        if (text == null) {
            super.setText(null);
        } else {
            textBinding = ARXTextBinding.onEDT(text, this::setText);
        }
    }

    /** Binds the tooltip to a live value; passing null clears it. */
    public void setToolTipText(Variable<String> text) {
        if (tipBinding != null) {
            tipBinding.dispose();
        }
        if (text == null) {
            super.setToolTipText(null);
            tipBinding = null;
        } else {
            tipBinding = ARXTextBinding.onEDT(text, this::setToolTipText);
        }
    }

    @Override
    public void updateUI() {
        super.updateUI();
        // The superclass constructor calls updateUI() before 'variant' is assigned.
        if (variant != null) {
            applyStyle();
        }
    }

    private void applyStyle() {
        Color background = background();
        Color foreground = foreground();
        background(background).color(foreground);
        // A zero-width flat line border supplies the arc FlatLaf paints the background with. The
        // active theme is expected to publish its padding under BUTTON_PADDING.
        border(new FlatLineBorder(UIManager.getInsets(BUTTON_PADDING), background, 0,
                arc >= 0 ? arc : UIManager.getInt("Button.arc")));
    }

    @Override
    public void addNotify() {
        super.addNotify();
        if (variant != null) {
            applyStyle();
        }
    }

    private Color background() {
        if (selected) {
            return color(hovering ? BUTTON_SELECTED_HOVER_BACKGROUND : BUTTON_SELECTED_BACKGROUND, BUTTON_TINTED_BACKGROUND);
        }
        if (blendWithParent && !hovering) {
            return enclosingBackground();
        }
        if (variant == Variant.PRIMARY) {
            return color(hovering ? "Button.defaultHoverBackground" : "Button.defaultBackground", "Button.background");
        }
        if (variant == Variant.TINTED) {
            // A soft accent fill: visible as an action, but far lighter than a solid primary.
            return color(hovering ? BUTTON_TINTED_HOVER_BACKGROUND : BUTTON_TINTED_BACKGROUND, "Button.background");
        }
        if (variant == Variant.TINTED) {
            // A soft accent fill: prominent without the weight of a solid primary button.
            return color(hovering ? BUTTON_TINTED_HOVER_BACKGROUND : BUTTON_TINTED_BACKGROUND, "Button.background");
        }
        if (hovering && blendWithParent) {
            // Use the shared hover shade supplied by the active theme; fall back to deriving one
            // from the enclosing panel when the key is absent.
            Color themed = UIManager.getColor(BUTTON_HOVER_BACKGROUND);
            return themed != null ? themed : derivedHover(enclosingBackground());
        }
        if (hovering) {
            return color("Button.hoverBackground", "Button.background");
        }
        return color("Button.background", "Button.background");
    }

    private Color foreground() {
        if (selected) {
            return color(BUTTON_SELECTED_FOREGROUND, BUTTON_TINTED_FOREGROUND);
        }
        if (variant == Variant.DANGER) {
            return color("Component.error.borderColor", "Button.foreground");
        }
        if (variant == Variant.PRIMARY) {
            return color(hovering ? "Button.defaultHoverForeground" : "Button.defaultForeground", "Button.foreground");
        }
        if (variant == Variant.TINTED) {
            return color(hovering ? BUTTON_TINTED_HOVER_FOREGROUND : BUTTON_TINTED_FOREGROUND, "Button.foreground");
        }
        return color(hovering ? "Button.hoverForeground" : "Button.foreground", "Button.foreground");
    }

    /** Finds the first opaque ancestor so a flat button can visually merge into its panel. */
    private Color enclosingBackground() {
        for (Container parent = getParent(); parent != null; parent = parent.getParent()) {
            if (parent.isOpaque() && parent.getBackground() != null) {
                return parent.getBackground();
            }
        }
        return color("Panel.background", "Button.background");
    }

    /** Darkens a light base slightly and lightens a dark one, keeping its hue and saturation. */
    private static Color derivedHover(Color base) {
        float[] hsb = Color.RGBtoHSB(base.getRed(), base.getGreen(), base.getBlue(), null);
        float brightness = (base.getRed() * 0.299f + base.getGreen() * 0.587f + base.getBlue() * 0.114f) / 255f;
        float delta = brightness > 0.5f ? -0.06f : 0.12f;
        float value = Math.max(0f, Math.min(1f, hsb[2] + delta));
        Color derived = new Color(Color.HSBtoRGB(hsb[0], hsb[1], value));
        return new Color(derived.getRed(), derived.getGreen(), derived.getBlue(), base.getAlpha());
    }

    private static Color color(String key, String fallbackKey) {
        Color value = UIManager.getColor(key);
        return value != null ? value : UIManager.getColor(fallbackKey);
    }
}
