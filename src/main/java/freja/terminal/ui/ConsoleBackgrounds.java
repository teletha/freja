/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package freja.terminal.ui;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.imageio.ImageIO;

/** Loads and scales the picture shown behind the terminal text. */
public final class ConsoleBackgrounds {

    private ConsoleBackgrounds() {
    }

    /**
     * Reads the picture from the classpath first, so a bundled default still works from a packaged
     * install, then from the filesystem for a user chosen picture.
     *
     * @param source a classpath resource name or a file path, possibly empty
     * @return the decoded picture, or null when the source is empty or unreadable
     */
    public static BufferedImage load(String source) {
        if (source == null || source.isBlank()) {
            return null;
        }
        try (InputStream stream = open(source)) {
            return stream == null ? null : ImageIO.read(stream);
        } catch (IOException | RuntimeException error) {
            return null;
        }
    }

    private static InputStream open(String source) {
        InputStream resource = ConsoleBackgrounds.class.getClassLoader().getResourceAsStream(source);
        if (resource != null) {
            return resource;
        }
        try {
            Path path = Path.of(source);
            return Files.exists(path) ? Files.newInputStream(path) : null;
        } catch (IOException | RuntimeException error) {
            return null;
        }
    }

    /** Scales the picture to cover the target, cropping the overflow instead of distorting it. */
    public static BufferedImage cover(BufferedImage image, int width, int height) {
        int imageWidth = image.getWidth(), imageHeight = image.getHeight();
        if (imageWidth <= 0 || imageHeight <= 0 || width <= 0 || height <= 0) {
            return null;
        }
        double scale = Math.max(width / (double) imageWidth, height / (double) imageHeight);
        int drawWidth = (int) Math.ceil(imageWidth * scale), drawHeight = (int) Math.ceil(imageHeight * scale);
        int x = (width - drawWidth) / 2, y = (height - drawHeight) / 2;
        return scaled(image, width, height, drawWidth, drawHeight, x, y, BufferedImage.TYPE_INT_RGB);
    }

    /** Scales the picture down to fit inside the target while preserving its aspect ratio. */
    public static BufferedImage fit(BufferedImage image, int width, int height) {
        int imageWidth = image.getWidth(), imageHeight = image.getHeight();
        if (imageWidth <= 0 || imageHeight <= 0 || width <= 0 || height <= 0) {
            return null;
        }
        double scale = Math.min(width / (double) imageWidth, height / (double) imageHeight);
        int drawWidth = Math.max(1, (int) Math.round(imageWidth * scale));
        int drawHeight = Math.max(1, (int) Math.round(imageHeight * scale));
        return scaled(image, drawWidth, drawHeight, drawWidth, drawHeight, 0, 0, BufferedImage.TYPE_INT_ARGB);
    }

    private static BufferedImage scaled(BufferedImage image, int width, int height, int drawWidth, int drawHeight,
            int x, int y, int type) {
        BufferedImage scaled = new BufferedImage(width, height, type);
        Graphics2D g = scaled.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(image, x, y, drawWidth, drawHeight, null);
        } finally {
            g.dispose();
        }
        return scaled;
    }
}
