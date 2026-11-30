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

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.concurrent.atomic.AtomicLong;

import javax.swing.JComponent;
import javax.swing.RootPaneContainer;
import javax.swing.SwingUtilities;

import raven.modal.ModalDialog;
import raven.modal.component.Modal;
import raven.modal.option.BorderOption;
import raven.modal.option.Option;

/**
 * An animated popup backed by {@code swing-modal-dialog}.
 * <p>
 * Unlike {@code JPopupMenu}, the popup stays inside the owning window, is drawn on the window's
 * layered pane and animates both open and close. It is positioned relative to the component that
 * owns it (by default centred above it) and is dismissed by an outside click or Escape.
 * </p>
 */
public final class ARXPopup {

    private static final AtomicLong IDS = new AtomicLong();

    private static final Color BACKGROUND = new Color(24, 24, 24);

    private final Component owner;

    private final PopupModal modal;

    private final Option option;

    private final String id = "arx-popup-" + IDS.incrementAndGet();

    private int gap = 10;

    private int width = -1;

    private int height = -1;

    private float opacity = 0.7f;

    /** Optional point, in the owner's coordinates, where the popup's top-left corner is placed. */
    private Point anchor;

    /**
     * Guards the window between {@code showModal} and the EDT task that actually registers the
     * modal. Without it a rapid second call could add the same id twice.
     */
    private volatile boolean pendingShow;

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
        this.modal = new PopupModal(content);
        this.option = createOption();
    }

    private static Option createOption() {
        Option option = new Option();
        option.setAnimationEnabled(true)
                .setAnimationOnClose(true)
                .setDuration(160)
                .setOpacity(0f)
                .setBackgroundClickType(Option.BackgroundClickType.CLOSE_MODAL)
                .setCloseOnPressedEscape(true)
                .setHeavyWeight(false);
        option.getLayoutOption()
                .setMargin(0)
                .setAnimateDistance(0, 8)
                .setAnimateScale(0)
                .setRelativeToOwner(false)
                .setOverflowAlignmentAuto(false);
        option.getBorderOption()
                .setRound(8)
                .setShadow(BorderOption.Shadow.SMALL);
        return option;
    }

    /** Shows the popup above its owner, or below when there is not enough room above. */
    public void show() {
        if (rootPane(owner) == null || pendingShow || ModalDialog.isIdExist(id)) {
            return;
        }
        Dimension size = size();
        option.getLayoutOption().setSize(size.width, size.height);
        JComponent root = rootPane(owner);
        Rectangle bounds = SwingUtilities.convertRectangle(owner.getParent(), owner.getBounds(), root);
        int x;
        int y;
        if (anchor != null) {
            Point at = SwingUtilities.convertPoint(owner, anchor, root);
            x = at.x;
            y = at.y + gap;
            if (y + size.height > root.getHeight()) {
                y = at.y - gap - size.height;
            }
        } else {
            x = bounds.x + (bounds.width - size.width) / 2;
            y = bounds.y - gap - size.height;
            if (y < 0) {
                y = bounds.y + bounds.height + gap;
            }
        }
        option.getLayoutOption().setLocation(x, y);
        pendingShow = true;
        ModalDialog.showModal(owner, modal, option, id);
        // showModal registers the modal on the EDT; clear the guard once that has happened.
        SwingUtilities.invokeLater(() -> pendingShow = false);
    }

    /** Closes the popup with its close animation. */
    public void close() {
        if (ModalDialog.isIdExist(id)) {
            ModalDialog.closeModal(id);
        }
    }

    /**
     * Whether the popup is currently open.
     *
     * @return true while the popup is showing
     */
    public boolean isShowing() {
        return ModalDialog.isIdExist(id);
    }

    /**
     * Anchors the popup's top-left corner at a point in the owner's coordinates, or centres it above
     * the owner when null.
     */
    public ARXPopup anchor(Point point) {
        anchor = point == null ? null : new Point(point);
        return this;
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
        option.setDuration(Math.max(0, milliseconds));
        return this;
    }

    /** Sets how far the popup travels while animating. */
    public ARXPopup animateDistance(int x, int y) {
        option.getLayoutOption().setAnimateDistance(x, y);
        return this;
    }

    /** Sets the corner radius and the shadow preset. */
    public ARXPopup border(int round, BorderOption.Shadow shadow) {
        option.getBorderOption().setRound(round).setShadow(shadow);
        return this;
    }

    /** Sets whether an outside click dismisses the popup. */
    public ARXPopup dismissOnOutsideClick(boolean dismiss) {
        option.setBackgroundClickType(dismiss ? Option.BackgroundClickType.CLOSE_MODAL
                : Option.BackgroundClickType.NONE);
        return this;
    }

    /** Sets whether Escape dismisses the popup. */
    public ARXPopup closeOnEscape(boolean close) {
        option.setCloseOnPressedEscape(close);
        return this;
    }

    /**
     * Sets the panel's background opacity: 0 is fully transparent, 1 is opaque. The default is 0.7.
     */
    public ARXPopup backgroundOpacity(float opacity) {
        float value = Math.max(0f, Math.min(1f, opacity));
        modal.setBackground(new Color(BACKGROUND.getRed(), BACKGROUND.getGreen(), BACKGROUND.getBlue(),
                (int) Math.round(value * 255)));
        return this;
    }

    /** Returns the popup's content component. */
    public JComponent content() {
        return (JComponent) modal.getComponent(0);
    }

    private Dimension size() {
        Dimension preferred = modal.getPreferredSize();
        return new Dimension(width >= 0 ? width : preferred.width, height >= 0 ? height : preferred.height);
    }

    private static JComponent rootPane(Component component) {
        for (Component current = component; current != null; current = current.getParent()) {
            if (current instanceof RootPaneContainer container) {
                return container.getRootPane();
            }
        }
        return null;
    }

    /** The modal wrapper which holds the caller's content. */
    private static final class PopupModal extends Modal {

        PopupModal(JComponent content) {
            setLayout(new BorderLayout());
            // The library's PanelSlider paints its own background from this colour. Keeping this
            // wrapper and the content non-opaque leaves a single translucent layer, so the video
            // underneath stays visible through the panel.
            setOpaque(false);
            setBackground(new Color(BACKGROUND.getRed(), BACKGROUND.getGreen(), BACKGROUND.getBlue(), 178));
            content.setOpaque(false);
            add(content, BorderLayout.CENTER);
        }
    }
}
