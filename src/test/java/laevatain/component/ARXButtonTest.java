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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Insets;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import org.junit.jupiter.api.Test;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLightLaf;

import laevatain.preference.Theme;

class ARXButtonTest {

    @Test
    void paintsDistinctFillsAfterSwitchingBetweenLightAndDarkSurfaces() throws Exception {
        var previousLaf = UIManager.getLookAndFeel();
        Map<String, Object> previousDefaults = new LinkedHashMap<>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                FlatLightLaf.setup();
                previousDefaults.put(Theme.Key.BUTTON_PADDING, UIManager.put(Theme.Key.BUTTON_PADDING, new Insets(7, 6, 7, 6)));
                previousDefaults.put("Button.background", UIManager.put("Button.background", Color.WHITE));
                previousDefaults.put("Button.hoverBackground", UIManager.put("Button.hoverBackground", Color.WHITE));
                previousDefaults.put(Theme.Key.BUTTON_SELECTED_BACKGROUND, UIManager.put(Theme.Key.BUTTON_SELECTED_BACKGROUND, Color.BLUE));

                JPanel surface = new JPanel();
                JPanel layout = new JPanel();
                layout.setOpaque(false);
                surface.add(layout);
                ARXButton button = new ARXButton("Action", null, ARXButton.Variant.SECONDARY, () -> {});
                surface.setBackground(Color.WHITE);
                layout.add(button);
                button.setSize(100, 32);
                assertTrue(paintedFill(button).getRed() <= 215, "A white theme button needs a darker fill");

                FlatDarkLaf.setup();
                Color darkSurface = new Color(32, 32, 32);
                surface.setBackground(darkSurface);
                UIManager.put("Button.background", darkSurface);
                UIManager.put("Button.hoverBackground", darkSurface);
                SwingUtilities.updateComponentTreeUI(surface);
                Color resting = paintedFill(button);
                assertTrue(resting.getRed() >= 55, "A dark theme button needs a lighter fill");

                button.dispatchEvent(new MouseEvent(button, MouseEvent.MOUSE_ENTERED, 0, 0, 8, 16, 0, false));
                assertNotEquals(resting, paintedFill(button));
                button.dispatchEvent(new MouseEvent(button, MouseEvent.MOUSE_EXITED, 0, 0, 8, 16, 0, false));
                assertEquals(resting, paintedFill(button));

                button.setSelected(true);
                assertEquals(Color.BLUE, paintedFill(button));
            });
        } finally {
            previousDefaults.forEach(UIManager::put);
            UIManager.setLookAndFeel(previousLaf);
        }
    }

    private static Color paintedFill(ARXButton button) {
        BufferedImage image = new BufferedImage(button.getWidth(), button.getHeight(), BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        try {
            button.paint(graphics);
        } finally {
            graphics.dispose();
        }
        return new Color(image.getRGB(8, button.getHeight() / 2));
    }
}
