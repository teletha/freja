/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package freja.file;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry;
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileBrowserTest {

    @Test
    void listsRealFoldersAndArchiveEntries(@TempDir Path folder) throws Exception {
        Path zip = folder.resolve("album.zip");
        writeZip(zip, "nested/notes.txt", "notes".getBytes(StandardCharsets.UTF_8));

        FileBrowser browser = new FileBrowser();
        var archive = list(browser, folder).getFirst();
        assertEquals(zip, archive.path());
        assertTrue(archive.archive());

        var nested = list(browser, archive.path()).getFirst();
        assertEquals("nested", nested.name());
        assertTrue(nested.directory());
        try (var mount = nested.path().getFileSystem()) {
            var file = list(browser, nested.path()).getFirst();
            assertEquals("notes.txt", file.name());
            assertEquals(5, file.size());
            assertEquals(new FileBrowser.Up(zip, nested.path()), FileBrowser.up(nested.path()));
            assertEquals(new FileBrowser.Up(folder, zip), FileBrowser.up(nested.path().getRoot()));
            assertEquals(new FileBrowser.Up(folder, zip), FileBrowser.up(zip));

            var tab = new FileTab(folder, null);
            tab.goTo(zip);
            tab.goTo(nested.path());
            assertTrue(tab.back());
            assertEquals(zip, tab.current().path());
            assertTrue(tab.forward());
            assertEquals(nested.path(), tab.current().path());

            // The same two columns were written before the library migration.
            var columns = FileTabs.archiveColumns(nested.path());
            assertEquals(List.of(zip.toString(), "nested"), columns);
            var restored = FileTabs.restore("folder:" + nested.path(), savedFields(columns));
            try (var restoredMount = restored.path().getFileSystem()) {
                assertEquals(tab.current().key(), restored.key());
                assertEquals(zip, FileBrowser.up(restored.path()).directory());
            }
            assertEquals(zip, FileTabs.restore("", savedFields(List.of(zip.toString(), "removed"))).path());
        }
    }

    @Test
    void listsNonImageFilesInsideSevenZip(@TempDir Path folder) throws Exception {
        Path archive = folder.resolve("album.7z");
        try (var output = new SevenZOutputFile(archive.toFile())) {
            var entry = new SevenZArchiveEntry();
            entry.setName("nested/notes.txt");
            output.putArchiveEntry(entry);
            output.write("notes".getBytes(StandardCharsets.UTF_8));
            output.closeArchiveEntry();
        }
        var browser = new FileBrowser();
        var nested = list(browser, archive).getFirst();
        try (var mount = nested.path().getFileSystem()) {
            assertEquals("notes.txt", list(browser, nested.path()).getFirst().name());
            assertEquals(new FileBrowser.Up(folder, archive), FileBrowser.up(nested.path().getRoot()));
        }
    }

    @Test
    void restoresTabsInsideNestedArchives(@TempDir Path folder) throws Exception {
        Path inner = folder.resolve("inner.zip");
        writeZip(inner, "nested/notes.txt", "notes".getBytes(StandardCharsets.UTF_8));
        Path outer = folder.resolve("outer.zip");
        writeZip(outer, "inner.zip", Files.readAllBytes(inner));

        var browser = new FileBrowser();
        var source = list(browser, outer).getFirst();
        try (var outerMount = source.path().getFileSystem()) {
            var subfolder = list(browser, source.path()).getFirst();
            try (var innerMount = subfolder.path().getFileSystem()) {
                assertEquals(new FileBrowser.Up(outer, source.path()), FileBrowser.up(subfolder.path().getRoot()));
                var columns = FileTabs.archiveColumns(subfolder.path());
                assertEquals(List.of(outer.toString(), "inner.zip", "nested"), columns);
                var restored = FileTabs.restore("", savedFields(columns));
                var restoredSource = FileBrowser.archiveLocation(restored.path()).file();
                try (var restoredOuter = restoredSource.getFileSystem(); var restoredInner = restored.path().getFileSystem()) {
                    assertEquals(FileBrowser.displayPath(subfolder.path()), FileBrowser.displayPath(restored.path()));
                    assertEquals("notes.txt", list(browser, restored.path()).getFirst().name());
                }
            }
        }
    }

    private static String[] savedFields(List<String> archive) {
        var fields = new ArrayList<>(List.of("", "", "", ""));
        fields.addAll(archive);
        return fields.toArray(String[]::new);
    }

    private static void writeZip(Path target, String name, byte[] bytes) throws Exception {
        try (var output = new ZipOutputStream(Files.newOutputStream(target))) {
            output.putNextEntry(new ZipEntry(name));
            output.write(bytes);
        }
    }

    private static List<FileBrowser.Entry> list(FileBrowser browser, Path path) throws Exception {
        var result = new CompletableFuture<List<FileBrowser.Entry>>();
        browser.list(path, (entries, error) -> {
            if (error == null) {
                result.complete(entries);
            } else {
                result.completeExceptionally(error);
            }
        });
        return result.get(10, TimeUnit.SECONDS);
    }
}
