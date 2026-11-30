/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package freja.setting;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Bulk export and import of the application's settings.
 * <p>
 * A backup is a zip holding one JSON file per {@link freja.setting.Preferences} class under {@code preferences/},
 * plus a {@code legacy.properties} entry for the settings which still live in Java
 * {@link Preferences} nodes. Restoring replaces both stores so stale values from the current machine
 * cannot survive an import. Preference keys outside the roots owned by Freja are never touched.
 * </p>
 */
public final class SettingsBackup {

    /** The format marker written to every export. */
    private static final String VERSION = "2";

    private static final String VERSION_KEY = "freja.backup.version";

    /** Separates the preference node path from the key inside a properties name. */
    private static final String SEPARATOR = "|";

    /** The preference roots which still hold settings written by UI components. */
    private static final String[] ROOTS = {"/freja", "/laevatain"};

    private static final String LEGACY_ENTRY = "legacy.properties";

    private static final String PREFERENCES_ENTRY = "preferences/";

    private SettingsBackup() {
    }

    /**
     * Writes every application setting to a portable zip file.
     *
     * @param file the destination
     * @throws IOException when the settings or the file cannot be accessed
     */
    public static void exportTo(Path file) throws IOException {
        Properties legacy = new Properties();
        legacy.setProperty(VERSION_KEY, VERSION);
        try {
            for (String root : ROOTS) {
                collect(Preferences.userRoot().node(root), legacy);
            }
        } catch (BackingStoreException e) {
            throw new IOException("Cannot read the user preferences", e);
        }

        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(file))) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            legacy.store(bytes, "Freja settings: theme, fonts, language and window layout");
            put(zip, LEGACY_ENTRY, bytes.toByteArray());

            Path directory = freja.setting.Preferences.directory();
            if (Files.isDirectory(directory)) {
                try (Stream<Path> files = Files.list(directory)) {
                    for (Path path : files.filter(SettingsBackup::isJson).sorted().toList()) {
                        put(zip, PREFERENCES_ENTRY + path.getFileName(), Files.readAllBytes(path));
                    }
                }
            }
        }
    }

    /**
     * Replaces the current settings with the contents of a backup file.
     *
     * @param file the file written by {@link #exportTo(Path)}
     * @throws IOException when the file is not a valid backup or the settings cannot be written
     */
    public static void importFrom(Path file) throws IOException {
        Properties legacy = new Properties();
        List<Map.Entry<String, byte[]>> json = new ArrayList<>();
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(file))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                if (entry.isDirectory()) {
                    continue;
                }
                if (LEGACY_ENTRY.equals(name)) {
                    legacy.load(zip);
                } else if (name.startsWith(PREFERENCES_ENTRY) && safeName(name.substring(PREFERENCES_ENTRY
                        .length())) != null) {
                    json.add(Map.entry(name.substring(PREFERENCES_ENTRY.length()), zip.readAllBytes()));
                }
            }
        }
        if (!VERSION.equals(legacy.getProperty(VERSION_KEY))) {
            throw new IOException("This file is not a Freja settings backup");
        }

        try {
            for (String root : ROOTS) {
                clear(Preferences.userRoot().node(root));
            }
            for (String name : legacy.stringPropertyNames()) {
                if (VERSION_KEY.equals(name)) {
                    continue;
                }
                int separator = name.indexOf(SEPARATOR);
                if (separator < 0) {
                    continue;
                }
                String path = name.substring(0, separator);
                if (owned(path)) {
                    Preferences.userRoot().node(path).put(name.substring(separator + SEPARATOR.length()), legacy.getProperty(name));
                }
            }
            for (String root : ROOTS) {
                Preferences.userRoot().node(root).flush();
            }
        } catch (BackingStoreException e) {
            throw new IOException("Cannot restore the user preferences", e);
        }

        Path directory = freja.setting.Preferences.directory();
        Files.createDirectories(directory);
        try (Stream<Path> files = Files.list(directory)) {
            for (Path path : files.filter(SettingsBackup::isJson).toList()) {
                Files.deleteIfExists(path);
            }
        }
        for (Map.Entry<String, byte[]> entry : json) {
            Files.write(directory.resolve(entry.getKey()), entry.getValue());
        }
        freja.setting.Preferences.reload();
    }

    private static void put(ZipOutputStream zip, String name, byte[] bytes) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(bytes);
        zip.closeEntry();
    }

    private static boolean isJson(Path path) {
        return path.getFileName().toString().endsWith(".json");
    }

    /** Returns the entry name only when it is a plain file name, never a path. */
    private static String safeName(String name) {
        return name != null && !name.isBlank() && !name.contains("/") && !name.contains("\\") && !name.contains("..") && Path
                .of(name).getFileName().toString().equals(name) ? name : null;
    }

    private static void collect(Preferences node, Properties properties) throws BackingStoreException {
        for (String key : node.keys()) {
            properties.setProperty(node.absolutePath() + SEPARATOR + key, node.get(key, ""));
        }
        for (String child : node.childrenNames()) {
            collect(node.node(child), properties);
        }
    }

    private static void clear(Preferences node) throws BackingStoreException {
        // Keep the node itself: components hold on to their Preferences object, and removing it
        // would make every later read throw "Node has been removed".
        node.clear();
        for (String child : node.childrenNames()) {
            clear(node.node(child));
        }
    }

    /** True only for the nodes this application owns, so a hand-edited file cannot reach others. */
    private static boolean owned(String path) {
        for (String root : ROOTS) {
            if (path.equals(root) || path.startsWith(root + "/")) {
                return true;
            }
        }
        return false;
    }
}
