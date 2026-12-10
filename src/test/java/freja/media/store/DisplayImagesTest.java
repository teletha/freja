/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package freja.media.store;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import freja.media.Folder;

class DisplayImagesTest {

    @TempDir
    Path temp;

    @Test
    void displayImagesAreStoredAndReplaced() throws Exception {
        Path folder = Files.createDirectories(temp.resolve("photos"));
        try (Library library = new Library(temp.resolve("library.db"))) {
            Folder registered = library.addFolder(folder);
            BufferedImage image = new BufferedImage(64, 48, BufferedImage.TYPE_INT_RGB);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            ImageIO.write(image, "png", bytes);
            Path file = folder.resolve("photo.png");
            Files.write(file, bytes.toByteArray());
            PhotoImporter.AnalyzedPhoto analyzed = PhotoImporter.analyze(bytes.toByteArray(), "photo.png", 1234);
            long photoId = library.savePhoto(registered.id(), file, bytes.size(), 1234, analyzed, null);

            assertTrue(library.displayImage(photoId).isEmpty());
            library.setDisplayImage(photoId, 32, 24, new byte[] {1, 2, 3});
            Library.DisplayImage stored = library.displayImage(photoId).orElseThrow();
            assertEquals(32, stored.width());
            assertEquals(24, stored.height());
            assertArrayEquals(new byte[] {1, 2, 3}, stored.data());

            library.setDisplayImage(photoId, 16, 12, new byte[] {4});
            stored = library.displayImage(photoId).orElseThrow();
            assertEquals(16, stored.width());
            assertArrayEquals(new byte[] {4}, stored.data());
        }
    }
}
