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

import java.util.prefs.Preferences;

import laevatain.component.ARXToast;

/** Persisted defaults for toast notifications, edited from the settings page. */
public final class NotificationSettings {

    private static final Preferences PREFERENCES = Preferences.userNodeForPackage(NotificationSettings.class);

    private static final String CORNER = "corner";

    private static final String TIMEOUT = "timeout";

    private static final String MAX = "max";

    private static final String DISPLAY = "display";

    private NotificationSettings() {
    }

    /** @return the corner new toasts use, or {@code null} for the popup default */
    public static ARXToast.Corner corner() {
        try {
            return ARXToast.Corner.valueOf(PREFERENCES.get(CORNER, ARXToast.Corner.BOTTOM_RIGHT.name()));
        } catch (IllegalArgumentException invalid) {
            return ARXToast.Corner.BOTTOM_RIGHT;
        }
    }

    public static void corner(ARXToast.Corner corner) {
        PREFERENCES.put(CORNER, (corner == null ? ARXToast.Corner.BOTTOM_RIGHT : corner).name());
    }

    /** @return how long a notice stays visible, in seconds; 0 keeps it until dismissed */
    public static int timeoutSeconds() {
        return PREFERENCES.getInt(TIMEOUT, 4);
    }

    public static void timeoutSeconds(int seconds) {
        PREFERENCES.putInt(TIMEOUT, Math.max(0, seconds));
    }

    /** @return the maximum number of simultaneous notices */
    public static int max() {
        return PREFERENCES.getInt(MAX, 5);
    }

    public static void max(int count) {
        PREFERENCES.putInt(MAX, Math.max(1, count));
    }

    /** @return which display screen-edge notices are placed on */
    public static ARXToast.Display display() {
        try {
            return ARXToast.Display.valueOf(PREFERENCES.get(DISPLAY, ARXToast.Display.WINDOW.name()));
        } catch (IllegalArgumentException invalid) {
            return ARXToast.Display.WINDOW;
        }
    }

    public static void display(ARXToast.Display value) {
        PREFERENCES.put(DISPLAY, (value == null ? ARXToast.Display.WINDOW : value).name());
    }

    /** Publishes the saved values to the toast component. */
    public static void apply() {
        ARXToast.setDefaultCorner(corner());
        ARXToast.setDefaultTimeout(timeoutSeconds() * 1000);
        ARXToast.setMaxToasts(max());
        ARXToast.setDefaultDisplay(display());
    }
}
