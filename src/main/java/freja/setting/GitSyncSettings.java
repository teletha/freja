/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package freja.setting;

import java.nio.file.Files;
import java.nio.file.Path;

import laevatain.preference.Preferences;

/** Persisted preferences for the background Git synchronizer. */
public class GitSyncSettings extends Preferences {

    /** Periodic synchronization is opt-in and only runs at minute 0 of each hour. */
    public final Preference<Boolean> enabled = initialize(false)
            .label("Scheduled Git sync")
            .description("Fetch and fast-forward repositories at minute 0 of every hour.")
            .keywords("git", "sync", "pull", "fetch", "repository", "hourly");

    /** When off, periodic synchronization fetches without changing the working tree. */
    public final Preference<Boolean> autoPull = initialize(true)
            .label("Update working trees")
            .description("When off, scheduled synchronization only fetches; pull explicitly instead.")
            .keywords("git", "pull", "fetch", "update", "working tree", "fast-forward");

    /** The folder whose direct children are Git repositories. */
    public final Preference<String> root = initialize(defaultRoot())
            .label("Repository folder")
            .description("Folder whose direct subfolders are Git repositories.")
            .keywords("git", "repository", "repositories", "folder", "root", "development");

    public static GitSyncSettings get() {
        return Preferences.of(GitSyncSettings.class);
    }

    /** A convenient starting point, without making a missing path a hard requirement. */
    private static String defaultRoot() {
        Path development = Path.of("D:\\Development");
        if (Files.isDirectory(development)) {
            return development.toString();
        }
        Path home = Path.of(System.getProperty("user.home"), "Development");
        return Files.isDirectory(home) ? home.toString() : "";
    }
}
