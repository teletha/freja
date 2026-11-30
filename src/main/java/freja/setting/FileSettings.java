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

import laevatain.preference.Preferences;

/** File manager preferences shared by the settings page and the browser. */
public class FileSettings extends Preferences {

    public final Preference<Boolean> hideHidden = initialize(true)
            .label("Hide hidden files")
            .description("Exclude items with the hidden attribute from the file list.")
            .keywords("hidden", "files", "folders", "filter", "file manager");

    public static FileSettings get() {
        return Preferences.of(FileSettings.class);
    }

    /** Whether hidden files and folders are left out of the file list. */
    public static boolean hideHidden() {
        return get().hideHidden.get();
    }

    public static void hideHidden(boolean enabled) {
        get().hideHidden.set(enabled);
    }
}
