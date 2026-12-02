/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License").
 * You may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package freja.file;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.lang.foreign.Arena;
import java.lang.foreign.SymbolLookup;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.SwingUtilities;

import psychopath.Locator;

class FileOperationsTest {

    @TempDir
    Path temporary;

    @Test
    void extractsAllSevenZipEntries() throws Exception {
        Path source = temporary.resolve("payload.txt");
        Files.writeString(source, "not an image");
        Path archive = temporary.resolve("bundle.7z");
        Locator.file(source).packTo(Locator.file(archive));

        Path output = temporary.resolve("output");
        Completion completion = extract(archive, output);

        assertNull(completion.error.get());
        assertEquals("not an image", Files.readString(output.resolve("payload.txt")));
    }

    @Test
    void corruptArchiveReportsSingleFailure() throws Exception {
        Path archive = temporary.resolve("broken.7z");
        Files.writeString(archive, "not an archive");
        Completion completion = extract(archive, temporary.resolve("output"));

        assertTrue(completion.error.get() != null);
        assertEquals(1, completion.doneCount.get());
    }

    @Test
    void windowsShellExportsTheOpenWithDialog() {
        assumeTrue(WindowsOpenWith.supported());
        try (Arena arena = Arena.ofConfined()) {
            assertTrue(SymbolLookup.libraryLookup("shell32.dll", arena).find("SHOpenWithDialog").isPresent());
        }
    }

    @Test
    void windowsShellExportsTheElevatedLaunch() {
        assumeTrue(FileOperations.canRunAs(Path.of("app.exe")));
        assertTrue(FileOperations.canRunAs(Path.of("tool.com")));
        assertFalse(FileOperations.canRunAs(Path.of("movie.mp4")));
        assertFalse(FileOperations.canRunAs(Path.of("note.txt")));
        try (Arena arena = Arena.ofConfined()) {
            assertTrue(SymbolLookup.libraryLookup("shell32.dll", arena).find("ShellExecuteW").isPresent());
        }
    }

    @Test
    void materializesMountedEntryByStreamingAndKeepsSuffix() throws Exception {
        Path archive = temporary.resolve("files.zip");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archive))) {
            zip.putNextEntry(new ZipEntry("folder/note.txt"));
            zip.write("mounted content".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        Path root = Locator.file(archive).asArchiveDirectory().asJavaPath();
        Path materialized = null;
        try {
            Path entry = root.resolve("folder/note.txt");
            materialized = FileOperations.materialize(entry);
            String name = materialized.getFileName().toString();
            assertEquals(".txt", name.substring(name.lastIndexOf('.')));
            assertEquals("mounted content", Files.readString(materialized));
        } finally {
            if (materialized != null) {
                Files.deleteIfExists(materialized);
            }
            root.getFileSystem().close();
        }
    }

    private Completion extract(Path archive, Path output) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Exception> error = new AtomicReference<>();
        AtomicInteger doneCount = new AtomicInteger();
        new FileOperations().extract(archive, output, new FileOperations.Listener() {
            @Override
            public void progress(psychopath.Progress progress) {
            }

            @Override
            public void done(Exception failure) {
                error.set(failure);
                doneCount.incrementAndGet();
                done.countDown();
            }
        });
        assertTrue(done.await(30, TimeUnit.SECONDS));
        SwingUtilities.invokeAndWait(() -> {
        });
        return new Completion(error, doneCount);
    }

    private record Completion(AtomicReference<Exception> error, AtomicInteger doneCount) {
    }
}
