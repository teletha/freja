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

/** Persisted console tabs and the tab which was selected. */
public class ConsoleSettings extends Preferences {

    /** One absolute working directory per line. */
    public final Preference<String> tabs = initialize("");

    public final IntPreference selected = initialize(0);

    /** Empty means the automatic monospace family. */
    public final Preference<String> fontFamily = initialize("");

    public final IntPreference fontSize = initialize(14).requireBetween(6, 48)
            .label("Console font size")
            .description("Size of the terminal text, independent of the application font.")
            .keywords("console", "terminal", "font", "size");

    /** False only before the first console, so a fresh install still opens one tab. */
    public final Preference<Boolean> initialized = initialize(false);

    public static ConsoleSettings get() {
        return Preferences.of(ConsoleSettings.class);
    }
}
