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

import laevatain.preference.Preferences.IntPreference;
import laevatain.preference.Preferences.Preference;

/** Persisted appearance values, read by {@link Theme}. */
public class ThemeSettings extends Preferences {

    public final Preference<String> theme = initialize("light");

    public final Preference<Boolean> dark = initialize(false);

    /** Empty means the automatically detected face should be used. */
    public final Preference<String> fontFamily = initialize("");

    public final IntPreference fontSize = initialize(13).requireBetween(8, 28);

    public final IntPreference fileListFontSize = initialize(12).requireBetween(8, 28);

    public final IntPreference fileListRowHeight = initialize(30).requireBetween(20, 80);

    public static ThemeSettings get() {
        return Preferences.of(ThemeSettings.class);
    }
}
