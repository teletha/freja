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
import laevatain.preference.Preferences;

/** Observable defaults for toast notifications, persisted by {@link Preferences}. */
public class NotificationSettings extends Preferences {

    /** Seconds before a notice closes itself; zero keeps it open. */
    public final IntPreference timeoutSeconds = initialize(7).requireBetween(0, 60)
            .label("Display duration")
            .description("Seconds before a notice closes itself; 0 keeps it open.")
            .keywords("toast", "notification", "duration", "seconds", "timeout");

    /** Maximum number of simultaneous notices. */
    public final IntPreference max = initialize(5).requireBetween(1, 10)
            .label("Maximum notices")
            .description("Oldest notices are dismissed when the limit is reached.")
            .keywords("toast", "notification", "limit", "max", "count");

    /** Vertical gap between stacked notices. */
    public final IntPreference gap = initialize(10).requireBetween(0, 40)
            .label("Notification gap")
            .description("Pixels between stacked notices.")
            .keywords("toast", "notification", "gap", "spacing", "pixels");

    /** Highest opacity of a notice, in percent. */
    public final IntPreference opacity = initialize(75).requireBetween(0, 100)
            .label("Notice opacity")
            .description("Background opacity of notices, in percent.")
            .keywords("toast", "notification", "opacity", "transparent", "percent");

    /** The corner new toasts are pinned to. */
    public final Preference<ARXToast.Corner> corner = initialize(ARXToast.Corner.BOTTOM_RIGHT).label("Notification area")
            .description("The window or screen corner notices are pinned to.")
            .keywords("toast", "notification", "corner", "position", "area");

    /** Where notices appear: inside the app window, on its display or on the main display. */
    public final Preference<ARXToast.Display> location = initialize(ARXToast.Display.WINDOW).label("Notification location")
            .description("Show notices in the app window, on the app's display or on the main display.")
            .keywords("toast", "notification", "location", "display", "screen", "monitor");

    NotificationSettings() {
        title("Notifications");
        description("Choose where notices appear and how long they stay.");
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
        ARXToast.setDefaultGap(gap.get());
        ARXToast.setDefaultOpacity(opacity.get() / 100f);
        ARXToast.setDefaultDisplay(location.get());
    }
}
