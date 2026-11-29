/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package freja.media.ui;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import freja.mpv.Mpv;
import freja.mpv.MpvNative;

/**
 * Checks the software render path which keeps the video viewer lightweight. Both tests need a real
 * video file, so they only run when {@code -Dfreja.mpv.sample=<path to a local mp4>} is given.
 */
class VideoRenderTest {

    private static final int WIDTH = 640;

    private static final int HEIGHT = 360;

    private static final int STRIDE = ((WIDTH * 4 + 63) / 64) * 64;

    @Test
    void drawsFramesIntoCallerMemory() throws Exception {
        Path video = sample();
        try (Mpv player = Mpv.openRender(Map.of("audio", "no", "pause", "yes"));
                Arena arena = Arena.ofConfined()) {
            player.load(video);
            player.command("seek", "1.0", "absolute+exact");
            MemorySegment buffer = arena.allocate((long) STRIDE * HEIGHT, 64);
            assertTrue(awaitFrame(player, buffer), "The software renderer produced a black frame");
        }
    }

    @Test
    void paintsRenderedFramesInALightweightComponent() throws Exception {
        Path video = sample();
        VideoSurface surface = new VideoSurface();
        Mpv player = Mpv.openRender(Map.of("audio", "no", "pause", "yes"));
        try {
            SwingUtilities.invokeAndWait(() -> surface.setSize(WIDTH, HEIGHT));
            player.load(video);
            player.command("seek", "1.0", "absolute+exact");
            surface.play(player);
            assertTrue(awaitPainted(surface), "The surface never painted a video frame");
        } finally {
            surface.stop();
            player.close();
            surface.close();
        }
    }

    @Test
    void paintsAgainAfterNavigatingToAnotherVideo() throws Exception {
        Path video = sample();
        VideoSurface surface = new VideoSurface();
        Mpv player = Mpv.openRender(Map.of("audio", "no", "pause", "yes"));
        try {
            SwingUtilities.invokeAndWait(() -> surface.setSize(WIDTH, HEIGHT));
            player.load(video);
            player.command("seek", "1.0", "absolute+exact");
            surface.play(player);
            assertTrue(awaitPainted(surface), "The first video never painted a frame");

            // Navigation clears the previous picture while the component keeps its size.
            surface.stop();
            SwingUtilities.invokeAndWait(() -> surface.error(null));
            surface.play(player);
            assertTrue(awaitPainted(surface), "The next video was silent but never painted a frame");
        } finally {
            surface.stop();
            player.close();
            surface.close();
        }
    }

    /** Pumps frames until one is not black, which means libmpv really decoded the video. */
    private static boolean awaitFrame(Mpv player, MemorySegment buffer) throws InterruptedException {
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (System.nanoTime() < deadline) {
            player.renderFrame(WIDTH, HEIGHT, STRIDE, buffer);
            if (brightness(buffer) > 1000) {
                return true;
            }
            Thread.sleep(50);
        }
        return false;
    }

    /** Paints the component into an image until the video shows through. */
    private static boolean awaitPainted(VideoSurface surface) throws Exception {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (System.nanoTime() < deadline) {
            SwingUtilities.invokeAndWait(() -> {
                Graphics2D g = image.createGraphics();
                try {
                    surface.paint(g);
                } finally {
                    g.dispose();
                }
            });
            long bright = 0;
            for (int y = 0; y < HEIGHT; y += 4) {
                for (int x = 0; x < WIDTH; x += 4) {
                    bright += (image.getRGB(x, y) >> 16) & 0xFF;
                }
            }
            if (bright > 1000) {
                return true;
            }
            Thread.sleep(50);
        }
        return false;
    }

    /** Sums the red channel of a bgr0 buffer. */
    private static long brightness(MemorySegment buffer) {
        long total = 0;
        for (int y = 0; y < HEIGHT; y += 4) {
            for (int x = 0; x < WIDTH; x += 4) {
                total += buffer.get(ValueLayout.JAVA_BYTE, (long) y * STRIDE + (long) x * 4 + 2) & 0xFF;
            }
        }
        return total;
    }

    private static Path sample() {
        String sample = System.getProperty("freja.mpv.sample");
        assumeTrue(sample != null && !sample.isBlank(), "Set -Dfreja.mpv.sample=<path to a local mp4>");
        assumeTrue(MpvNative.isAvailable(), "libmpv is not available on this machine");
        Path video = Path.of(sample);
        assumeTrue(Files.isRegularFile(video), "Sample video does not exist: " + sample);
        return video;
    }
}
