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

import laevatain.component.ARXToast;

/** Observable defaults for toast notifications, persisted by {@link Preferences}. */
public class NotificationSettings extends Preferences {

    /** The corner new toasts are pinned to. */
    public final Preference<ARXToast.Corner> corner = initialize(ARXToast.Corner.BOTTOM_RIGHT)
            .label("Notification area")
            .description("The window or screen corner notices are pinned to.")
            .keywords("toast", "notification", "corner", "position", "area");

    /** Seconds before a notice closes itself; zero keeps it open. */
    public final IntPreference timeoutSeconds = initialize(5).requireBetween(0, 60)
            .label("Display duration")
            .description("Seconds before a notice closes itself; 0 keeps it open.")
            .keywords("toast", "notification", "duration", "seconds", "timeout");

    /** Maximum number of simultaneous notices. */
    public final IntPreference max = initialize(5).requireBetween(1, 10)
            .label("Maximum notices")
            .description("Oldest notices are dismissed when the limit is reached.")
            .keywords("toast", "notification", "limit", "max", "count");

    /** Which display receives screen-edge notices. */
    public final Preference<ARXToast.Display> display = initialize(ARXToast.Display.WINDOW)
            .label("Screen display")
            .description("Which display receives a screen-edge notice.")
            .keywords("toast", "notification", "display", "screen", "monitor");

    NotificationSettings() {
        applyToToast();
        observe().to(event -> applyToToast());
    }

    /** Returns the shared, restored settings instance. */
    public static NotificationSettings get() {
        return Preferences.of(NotificationSettings.class);
    }

    /** Publishes the current settings to the toast component. */
    public static void apply() {
        get().applyToToast();
    }

    private void applyToToast() {
        ARXToast.setDefaultCorner(corner.get());
        ARXToast.setDefaultTimeout(timeoutSeconds.get() * 1000);
        ARXToast.setMaxToasts(max.get());
        ARXToast.setDefaultDisplay(display.get());
    }
}
