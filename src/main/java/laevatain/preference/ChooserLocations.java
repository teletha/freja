/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.preference;

import java.io.File;

/** Remembers the last directory used by each file chooser, keyed by the dialog that owns it. */
public class ChooserLocations extends Preferences {

    /** One line per dialog, in the form {@code key<TAB>absolute-path}. */
    public final Preference<String> locations = initialize("");

    public static ChooserLocations get() {
        return Preferences.of(ChooserLocations.class);
    }

    /**
     * Returns the remembered directory for a chooser.
     *
     * @param key an identifier unique to one dialog
     * @return an existing directory, or the user's home directory
     */
    public static File get(String key) {
        File remembered = getOrNull(key);
        return remembered == null ? new File(System.getProperty("user.home")) : remembered;
    }

    /** Returns the remembered directory, or null when this chooser has never been used. */
    public static File getOrNull(String key) {
        String remembered = find(key);
        if (remembered != null && !remembered.isBlank()) {
            File directory = new File(remembered);
            while (directory != null && !directory.isDirectory()) {
                directory = directory.getParentFile();
            }
            if (directory != null) {
                return directory;
            }
        }
        return null;
    }

    /** Stores the directory a chooser was last left in. */
    public static void remember(String key, File location) {
        if (location == null) {
            return;
        }
        File directory = location.isDirectory() ? location : location.getParentFile();
        if (directory == null) {
            return;
        }
        String path = directory.getAbsolutePath();
        StringBuilder saved = new StringBuilder();
        for (String line : get().locations.get().split("\\R")) {
            if (!line.startsWith(key + "\t")) {
                saved.append(line).append('\n');
            }
        }
        saved.append(key).append('\t').append(path).append('\n');
        get().locations.set(saved.toString());
    }

    private static String find(String key) {
        for (String line : get().locations.get().split("\\R")) {
            int tab = line.indexOf('\t');
            if (tab > 0 && line.substring(0, tab).equals(key)) {
                return line.substring(tab + 1);
            }
        }
        return null;
    }
}
