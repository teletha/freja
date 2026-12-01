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
import java.awt.Component;
import java.awt.Insets;
import java.awt.Point;
import java.awt.image.BufferedImage;
import java.lang.ref.WeakReference;

import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JRootPane;
import javax.swing.Popup;
import javax.swing.SwingUtilities;
import javax.swing.border.Border;

import com.formdev.flatlaf.ui.FlatPopupMenuUI;

/** A Swing menu that uses ARXPopup for display, including its submenus. */
public final class ARXContextMenu extends JPopupMenu {

    @Override
    public void updateUI() {
        super.updateUI();
        if (getUI() instanceof FlatPopupMenuUI) {
            setUI(new LayerMenuUI());
        }
    }

    private static final class LayerMenuUI extends FlatPopupMenuUI {

        private static final String CLOSING_POPUP = "ARXContextMenu.closingPopup";

        @Override
        public Popup getPopup(JPopupMenu menu, int x, int y) {
            Component owner = menu.getInvoker();
            JRootPane root = owner == null ? null : SwingUtilities.getRootPane(owner);
            if (root == null || !owner.isShowing()) {
                return super.getPopup(menu, x, y);
            }
            if (menu.getClientProperty(CLOSING_POPUP) instanceof WeakReference<?> closing && closing.get() instanceof ARXPopup previous) {
                previous.closeImmediately();
            }
            menu.putClientProperty(CLOSING_POPUP, null);
            for (Component child : menu.getComponents()) {
                if (child instanceof JMenu submenu) {
                    JPopupMenu childPopup = submenu.getPopupMenu();
                    if (!(childPopup.getUI() instanceof LayerMenuUI)) {
                        childPopup.setUI(new LayerMenuUI());
                    }
                }
            }

            int depth = 0;
            for (Component ancestor = owner; ancestor instanceof JMenu;) {
                if (!(ancestor.getParent() instanceof JPopupMenu parent)) {
                    break;
                }
                depth++;
                ancestor = parent.getInvoker();
            }
            Point position = new Point(x, y);
            SwingUtilities.convertPointFromScreen(position, owner);
            if (depth > 0) {
                var pane = root.getLayeredPane();
                Point inPane = SwingUtilities.convertPoint(owner, position, pane);
                int width = menu.getPreferredSize().width;
                if (inPane.x + width > pane.getWidth()) {
                    position.x = -width;
                }
            }

            JPanel holder = new JPanel(new BorderLayout());
            ARXPopup popup = new ARXPopup(owner, () -> holder).hostMenu(depth)
                    .border(12, ARXPopup.Shadow.SMALL)
                    .backgroundOpacity(0.88f)
                    .duration(220, 140)
                    .animation(ARXPopup.Animation.HORIZONTAL)
                    .animateDistance(16, 0);
            return new Popup() {
                private boolean opaque;

                private Border border;

                @Override
                public void show() {
                    opaque = menu.isOpaque();
                    border = menu.getBorder();
                    Insets insets = menu.getInsets();
                    menu.setOpaque(false);
                    menu.setBorder(BorderFactory.createEmptyBorder(insets.top, 0, insets.bottom, 0));
                    holder.add(menu);
                    popup.showAt(position.x, position.y);
                    holder.doLayout();
                    menu.doLayout();
                }

                @Override
                public void hide() {
                    BufferedImage frame = null;
                    if (popup.isShowing() && menu.getWidth() > 0 && menu.getHeight() > 0) {
                        frame = new BufferedImage(menu.getWidth(), menu.getHeight(), BufferedImage.TYPE_INT_ARGB);
                        var graphics = frame.createGraphics();
                        try {
                            menu.printAll(graphics);
                        } finally {
                            graphics.dispose();
                        }
                    }
                    holder.remove(menu);
                    menu.setOpaque(opaque);
                    menu.setBorder(border);
                    if (frame == null) {
                        popup.closeImmediately();
                        return;
                    }
                    // Swing releases the live menu immediately; animate a non-interactive copy.
                    holder.add(new JLabel(new ImageIcon(frame)));
                    holder.doLayout();
                    menu.putClientProperty(CLOSING_POPUP, new WeakReference<>(popup));
                    popup.close();
                }
            };
        }
    }
}
