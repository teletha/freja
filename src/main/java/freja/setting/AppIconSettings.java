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
import laevatain.preference.Preferences.Preference;

/** The persisted window and taskbar icon design. */
public class AppIconSettings extends Preferences {

    public final Preference<String> icon = initialize("square");

    public static AppIconSettings get() {
        return Preferences.of(AppIconSettings.class);
    }
}
