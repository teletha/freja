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

import java.awt.event.InputEvent;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.swing.KeyStroke;

import freja.action.ActionId;
import freja.action.ActionSurface;
import laevatain.preference.Preferences;

/** User-defined keyboard shortcuts for actions. Unchanged actions use their catalog defaults. */
public final class ShortcutSettings extends Preferences {

    public record Conflict(KeyStroke shortcut, ActionId action) {
    }

    public final Preference<String> bindings = initialize("");

    public static ShortcutSettings get() {
        return Preferences.of(ShortcutSettings.class);
    }

    public static List<KeyStroke> shortcuts(ActionId action) {
        return resolve(action, get().overrides());
    }

    public static Map<ActionId, List<KeyStroke>> snapshot() {
        Map<ActionId, List<KeyStroke>> overrides = get().overrides();
        Map<ActionId, List<KeyStroke>> result = new EnumMap<>(ActionId.class);
        for (ActionId action : ActionId.values()) {
            result.put(action, resolve(action, overrides));
        }
        return Map.copyOf(result);
    }

    public static Conflict conflict(ActionId action, List<KeyStroke> shortcuts) {
        return findConflict(action, shortcuts, get().overrides());
    }

    /** Saves the entire assignment together, or returns the first conflict without saving. */
    public static Conflict setShortcuts(ActionId action, List<KeyStroke> shortcuts) {
        if (shortcuts.stream().anyMatch(key -> key == null || key.getKeyCode() <= 0 || key.isOnKeyRelease())) {
            throw new IllegalArgumentException("Shortcuts must use key presses");
        }
        List<KeyStroke> keys = shortcuts.stream().distinct().toList();
        ShortcutSettings settings = get();
        Map<ActionId, List<KeyStroke>> overrides = settings.overrides();
        Conflict conflict = findConflict(action, keys, overrides);
        if (conflict != null) {
            return conflict;
        }
        if (keys.equals(action.defaultShortcuts())) {
            overrides.remove(action);
        } else {
            overrides.put(action, keys);
        }
        settings.save(overrides);
        return null;
    }

    public static void resetAll() {
        get().bindings.set("");
    }

    private static List<KeyStroke> resolve(ActionId action, Map<ActionId, List<KeyStroke>> overrides) {
        return overrides.getOrDefault(action, action.defaultShortcuts());
    }

    private static Conflict findConflict(ActionId action, List<KeyStroke> shortcuts, Map<ActionId, List<KeyStroke>> overrides) {
        for (ActionId other : ActionId.values()) {
            if (other == action || !surfacesOverlap(action.surface(), other.surface())) {
                continue;
            }
            List<KeyStroke> assigned = resolve(other, overrides);
            for (KeyStroke shortcut : shortcuts) {
                if (assigned.contains(shortcut)) {
                    return new Conflict(shortcut, other);
                }
            }
        }
        return null;
    }

    private Map<ActionId, List<KeyStroke>> overrides() {
        Map<ActionId, List<KeyStroke>> parsed = new LinkedHashMap<>();
        String encoded = bindings.get();
        if (encoded == null || encoded.isBlank()) {
            return parsed;
        }
        for (String item : encoded.split(";")) {
            int equals = item.indexOf('=');
            if (equals < 1) {
                continue;
            }
            try {
                ActionId action = ActionId.valueOf(item.substring(0, equals));
                List<KeyStroke> shortcuts = new ArrayList<>();
                String value = item.substring(equals + 1);
                if (!value.isEmpty()) {
                    for (String pair : value.split(",")) {
                        String[] parts = pair.split(":", -1);
                        int code = Integer.parseInt(parts[0]);
                        int modifiers = parts.length == 2 ? Integer.parseInt(parts[1]) : 0;
                        KeyStroke stroke = KeyStroke.getKeyStroke(code, modifiers);
                        if (stroke != null && stroke.getKeyCode() != 0 && !shortcuts.contains(stroke)) {
                            shortcuts.add(stroke);
                        }
                    }
                }
                parsed.put(action, List.copyOf(shortcuts));
            } catch (IllegalArgumentException ignored) {
                // Unknown IDs and malformed entries can occur in preferences from older builds.
            }
        }
        return parsed;
    }

    private void save(Map<ActionId, List<KeyStroke>> all) {
        List<String> items = new ArrayList<>();
        for (ActionId action : ActionId.values()) {
            List<KeyStroke> shortcuts = all.get(action);
            if (shortcuts == null) {
                continue;
            }
            String value = shortcuts.stream().map(stroke -> stroke.getKeyCode() + ":" + normalizeModifiers(stroke.getModifiers()))
                    .reduce((left, right) -> left + "," + right).orElse("");
            items.add(action.name() + "=" + value);
        }
        bindings.set(String.join(";", items));
    }

    private static int normalizeModifiers(int modifiers) {
        int legacy = InputEvent.SHIFT_MASK | InputEvent.CTRL_MASK | InputEvent.META_MASK | InputEvent.ALT_MASK | InputEvent.ALT_GRAPH_MASK;
        if ((modifiers & legacy) != 0) {
            int normalized = 0;
            if ((modifiers & (InputEvent.SHIFT_MASK | InputEvent.SHIFT_DOWN_MASK)) != 0) {
                normalized |= InputEvent.SHIFT_DOWN_MASK;
            }
            if ((modifiers & (InputEvent.CTRL_MASK | InputEvent.CTRL_DOWN_MASK)) != 0) {
                normalized |= InputEvent.CTRL_DOWN_MASK;
            }
            if ((modifiers & (InputEvent.META_MASK | InputEvent.META_DOWN_MASK)) != 0) {
                normalized |= InputEvent.META_DOWN_MASK;
            }
            if ((modifiers & (InputEvent.ALT_MASK | InputEvent.ALT_DOWN_MASK)) != 0) {
                normalized |= InputEvent.ALT_DOWN_MASK;
            }
            if ((modifiers & (InputEvent.ALT_GRAPH_MASK | InputEvent.ALT_GRAPH_DOWN_MASK)) != 0) {
                normalized |= InputEvent.ALT_GRAPH_DOWN_MASK;
            }
            return normalized;
        }
        return modifiers;
    }

    private static boolean surfacesOverlap(ActionSurface left, ActionSurface right) {
        if (left == right) {
            return true;
        }
        return left == ActionSurface.APPLICATION || right == ActionSurface.APPLICATION;
    }
}
