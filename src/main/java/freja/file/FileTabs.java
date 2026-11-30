/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package freja.file;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import freja.setting.FileTabsSettings;

/** The pinned folders of the file manager, persisted as a vertical tab strip. */
public final class FileTabs {

    public interface Listener {
        void changed();
    }

    private final List<FileTab> tabs = new ArrayList<>();

    private final Listener listener;

    private int selected = -1;

    public FileTabs(Listener listener) {
        this.listener = listener;
        load();
    }

    public List<FileTab> tabs() {
        return tabs;
    }

    public int selectedIndex() {
        return selected;
    }

    public FileTab active() {
        return selected < 0 || selected >= tabs.size() ? null : tabs.get(selected);
    }

    public void add(Path folder) {
        tabs.add(new FileTab(folder, null));
        selected = tabs.size() - 1;
        changed();
    }

    /** Opens the virtual home page in a new tab. */
    public void addHome() {
        tabs.add(FileTab.home());
        selected = tabs.size() - 1;
        changed();
    }

    /** Inserts a copy of the tab right after it and selects the copy. */
    public void duplicate(int index) {
        if (index < 0 || index >= tabs.size()) {
            return;
        }
        tabs.add(index + 1, tabs.get(index).duplicate());
        selected = index + 1;
        changed();
    }

    public void remove(int index) {
        if (index < 0 || index >= tabs.size()) {
            return;
        }
        tabs.remove(index);
        if (tabs.isEmpty()) {
            selected = -1;
        } else {
            selected = Math.min(selected, tabs.size() - 1);
        }
        changed();
    }

    public void select(int index) {
        if (index < 0 || index >= tabs.size() || selected == index) {
            return;
        }
        selected = index;
        changed();
    }

    public void rename(int index, String name) {
        if (index < 0 || index >= tabs.size()) {
            return;
        }
        tabs.get(index).displayName(name);
        changed();
    }

    public void move(int from, int to) {
        if (from < 0 || from >= tabs.size() || to < 0 || to >= tabs.size() || from == to) {
            return;
        }
        FileTab tab = tabs.remove(from);
        tabs.add(to, tab);
        selected = to;
        changed();
    }

    public void navigate(Path path) {
        navigate(FileLocation.folder(path));
    }

    public void navigate(FileLocation location) {
        FileTab tab = active();
        if (tab == null) {
            return;
        }
        tab.goTo(location);
        changed();
    }

    public boolean back() {
        FileTab tab = active();
        if (tab == null || !tab.back()) {
            return false;
        }
        changed();
        return true;
    }

    public boolean forward() {
        FileTab tab = active();
        if (tab == null || !tab.forward()) {
            return false;
        }
        changed();
        return true;
    }

    private void changed() {
        save();
        listener.changed();
    }

    private void load() {
        FileTabsSettings settings = FileTabsSettings.get();
        for (String line : settings.tabs.get().split("\\R")) {
            if (line.isBlank()) {
                continue;
            }
            String[] fields = line.split("\t", -1);
            if (fields.length < 6 || fields[0].isBlank()) {
                continue;
            }
            String root = fields[0];
            String name = fields[1].isBlank() ? null : fields[1];
            boolean custom = Boolean.parseBoolean(fields[2]);
            String current = fields[3];
            String archive = fields[4];
            String entry = fields[5];
            try {
                FileTab tab;
                if ("@home".equals(root)) {
                    tab = FileTab.home();
                    if (name != null && custom) {
                        tab.displayName(name);
                    }
                } else {
                    Path rootPath = Path.of(root);
                    tab = new FileTab(rootPath, custom ? name : null);
                }
                if (!current.isBlank()) {
                    tab.goTo(restore(current, archive, entry));
                }
                tabs.add(tab);
            } catch (InvalidPathException ignored) {
                // A stale or platform-specific path is simply skipped.
            }
        }
        selected = tabs.isEmpty() ? -1 : Math.max(0, Math.min(settings.selected.get(), tabs.size() - 1));
    }

    private void save() {
        FileTabsSettings settings = FileTabsSettings.get();
        settings.selected.set(selected);
        StringBuilder saved = new StringBuilder();
        for (FileTab tab : tabs) {
            FileLocation current = tab.current();
            Path archivePath = current.path() == null ? null : FileBrowser.archiveFile(current.path());
            Path root = current.path() == null ? null : current.path().getRoot();
            String entry = archivePath == null || root == null ? ""
                    : root.relativize(current.path()).toString().replace('\\', '/');
            saved.append(tab.isHome() ? "@home" : tab.root()).append('\t')
                    .append(tab.displayName() == null ? "" : tab.displayName()).append('\t')
                    .append(tab.customName()).append('\t')
                    .append(current.key() == null ? "" : current.key()).append('\t')
                    .append(archivePath == null ? "" : archivePath).append('\t')
                    .append(entry).append('\n');
        }
        settings.tabs.set(saved.toString());
    }

    /** Restores a remembered location, reopening an archive when the tab was inside one. */
    private static FileLocation restore(String current, String archiveKey, String entryKey) {
        FileLocation location = FileLocation.from(current);
        if (archiveKey == null || archiveKey.isBlank() || entryKey == null || entryKey.isBlank()) {
            return location;
        }
        try {
            return FileLocation.folder(FileBrowser.restoreArchive(Path.of(archiveKey), entryKey));
        } catch (RuntimeException e) {
            // The archive may have moved or been deleted; keep the plain path rather than fail.
            return location;
        }
    }

    private static String folderName(Path path) {
        Path name = path.getFileName();
        return name == null ? path.toString() : name.toString();
    }
}
