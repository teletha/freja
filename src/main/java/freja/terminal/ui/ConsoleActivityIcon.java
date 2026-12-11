/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package freja.terminal.ui;

import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

import javax.swing.Icon;

import com.formdev.flatlaf.util.UIScale;

import laevatain.preference.Theme;

/** An OpenCode icon with a pulsing activity dot at its bottom-right corner. */
final class ConsoleActivityIcon implements Icon {

    private final Icon base;

    private final int size;

    private final float phase;

    ConsoleActivityIcon(Icon base, int size, float phase) {
        this.base = base;
        this.size = size;
        this.phase = phase;
    }

    @Override
    public int getIconWidth() {
        return size;
    }

    @Override
    public int getIconHeight() {
        return size;
    }

    @Override
    public void paintIcon(Component component, Graphics graphics, int x, int y) {
        base.paintIcon(component, graphics, x + (size - base.getIconWidth()) / 2,
                y + (size - base.getIconHeight()) / 2);

        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            float pulse = (float) ((Math.sin(phase * Math.PI * 2) + 1) / 2);
            int dot = Math.round(UIScale.scale(3 + pulse * 2));
            int alpha = 90 + Math.round(pulse * 165);
            Color accent = Theme.ACCENT;
            g.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), alpha));
            g.fillOval(x + size - dot, y + size - dot, dot, dot);
        } finally {
            g.dispose();
        }
    }
}
