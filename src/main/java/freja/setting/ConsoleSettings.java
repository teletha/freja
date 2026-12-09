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

    /** A classpath resource or file path for the terminal background in light themes; empty hides it. */
    public final Preference<String> backgroundImageLight = initialize("images/console-background.jpg")
            .label("Console background (light)")
            .description("Picture behind the terminal text in light themes, or empty for a plain background.")
            .keywords("console", "terminal", "background", "image", "wallpaper", "picture", "light");

    /** A classpath resource or file path for the terminal background in dark themes; empty hides it. */
    public final Preference<String> backgroundImageDark = initialize("images/console-background.jpg")
            .label("Console background (dark)")
            .description("Picture behind the terminal text in dark themes, or empty for a plain background.")
            .keywords("console", "terminal", "background", "image", "wallpaper", "picture", "dark");

    /** False only before the first console, so a fresh install still opens one tab. */
    public final Preference<Boolean> initialized = initialize(false);

    public static ConsoleSettings get() {
        return Preferences.of(ConsoleSettings.class);
    }
}
