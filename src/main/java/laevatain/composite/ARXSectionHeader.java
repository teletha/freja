/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.composite;

import static laevatain.util.ARXTheme.*;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.UIManager;

import laevatain.api.ComponentHelper;
import laevatain.component.ARXLabel;
import laevatain.util.Colors;
import laevatain.util.InspectorSupport;
import net.miginfocom.swing.MigLayout;

/**
 * The section heading shared by the library sidebar and the file manager: a label on the left and
 * flat icon actions on the right.
 */
public final class ARXSectionHeader extends JPanel implements ComponentHelper<ARXSectionHeader> {

    /** One flat action shown at the right end of the heading. */
    public record Action(String text, Icon icon, String tooltip, Runnable action) {

        public Action(Icon icon, String tooltip, Runnable action) {
            this(null, icon, tooltip, action);
        }
    }

    public ARXSectionHeader(String title, Action... actions) {
        this(title, null, actions);
    }

    public ARXSectionHeader(String title, Component detail, Action... actions) {
        setLayout(new MigLayout("align center"));

        JPanel heading = new JPanel(new MigLayout());
        ARXLabel label = new ARXLabel(title).font(uiFont(FONT_SECTION, Font.BOLD, 11)).color(TEXT_MUTED);
        heading.add(label);
        if (detail != null) {
            heading.add(detail);
        }
        add(heading, BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        buttons.setOpaque(false);
        for (Action action : actions) {
            buttons.add(headerButton(action));
        }
        add(buttons, BorderLayout.EAST);
        InspectorSupport.register(this);
    }

    private static JButton headerButton(Action action) {
        JButton button = new JButton(action.text(), action.icon()) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    if (getModel().isRollover()) {
                        g.setColor(Colors.parse(HOVER));
                        g.fillRoundRect(0, 0, getWidth(), getHeight(), 4, 4);
                    }
                } finally {
                    g.dispose();
                }
                super.paintComponent(graphics);
            }
        };
        button.setFont(uiFont(FONT_LABEL, Font.PLAIN, 13));
        button.setForeground(Colors.parse(TEXT_MUTED));
        button.setToolTipText(action.tooltip());
        button.setBorder(BorderFactory.createEmptyBorder(5, 8, 5, 8));
        button.setContentAreaFilled(false);
        button.setFocusable(false);
        button.addActionListener(event -> action.action().run());
        button.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent event) {
                button.repaint();
            }

            @Override
            public void mouseExited(MouseEvent event) {
                button.repaint();
            }
        });
        return button;
    }

    private static Font uiFont(String key, int style, int size) {
        Object value = UIManager.get(key);
        return value instanceof Font chosen ? chosen : new Font(Font.DIALOG, style, size);
    }
}
