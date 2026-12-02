/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package freja.action;

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.Arrays;
import java.util.List;
import java.util.Collections;
import java.util.stream.Collectors;
import java.util.WeakHashMap;

import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.KeyStroke;

import kiss.I;
import kiss.Variable;
import freja.setting.ShortcutSettings;
import laevatain.component.ARXMenuItem;

/** Shared labels and key captions for menus, settings and the viewer help. */
public final class ActionPresentation {

    private static final java.util.Map<javax.swing.JMenuItem, ActionId> MENU_ITEMS = Collections.synchronizedMap(new WeakHashMap<>());

    private static final java.util.Map<JComponent, ActionId> TOOLTIP_ITEMS = Collections.synchronizedMap(new WeakHashMap<>());

    static {
        ShortcutSettings.get().bindings.observe().to(value -> refreshMenuAccelerators());
    }

    private ActionPresentation() {
    }

    public static JMenuItem menuItem(ActionId action, Runnable handler) {
        return menuItem(action, I.translate(action.label()), null, handler);
    }

    public static JMenuItem menuItem(ActionId action, Icon icon, Runnable handler) {
        return menuItem(action, I.translate(action.label()), icon, handler);
    }

    public static JMenuItem menuItem(ActionId action, Variable<String> label, Icon icon, Runnable handler) {
        JMenuItem item = new ARXMenuItem(label, icon);
        registerAccelerator(item, action);
        item.addActionListener(event -> handler.run());
        return item;
    }

    public static void registerAccelerator(JMenuItem item, ActionId action) {
        MENU_ITEMS.put(item, action);
        item.setAccelerator(firstShortcut(action));
    }

    public static void registerTooltip(JComponent component, ActionId action) {
        TOOLTIP_ITEMS.put(component, action);
        refreshTooltip(component, action);
    }

    public static KeyStroke firstShortcut(ActionId action) {
        List<KeyStroke> shortcuts = freja.setting.ShortcutSettings.shortcuts(action);
        return shortcuts.isEmpty() ? null : shortcuts.get(0);
    }

    public static String shortcutText(ActionId action) {
        return shortcutsText(freja.setting.ShortcutSettings.shortcuts(action));
    }

    public static String primaryShortcutText(ActionId action) {
        List<KeyStroke> shortcuts = freja.setting.ShortcutSettings.shortcuts(action);
        return shortcuts.isEmpty() ? "" : keyText(shortcuts.get(0));
    }

    /** Shows the shortcuts for actions that lead to the same outcome for a menu item. */
    public static String shortcutText(ActionId... actions) {
        return shortcutsText(Arrays.stream(actions)
                .flatMap(action -> ShortcutSettings.shortcuts(action).stream()).distinct().toList());
    }

    public static String shortcutsText(List<KeyStroke> shortcuts) {
        return shortcuts.stream().map(ActionPresentation::keyText).collect(Collectors.joining(" / "));
    }

    public static String keyText(KeyStroke shortcut) {
        String modifiers = InputEvent.getModifiersExText(shortcut.getModifiers());
        String key = KeyEvent.getKeyText(shortcut.getKeyCode());
        return modifiers.isEmpty() ? key : modifiers + "+" + key;
    }

    private static void refreshMenuAccelerators() {
        synchronized (MENU_ITEMS) {
            MENU_ITEMS.forEach((item, action) -> item.setAccelerator(firstShortcut(action)));
        }
        synchronized (TOOLTIP_ITEMS) {
            TOOLTIP_ITEMS.forEach(ActionPresentation::refreshTooltip);
        }
    }

    private static void refreshTooltip(JComponent component, ActionId action) {
        String label = I.translate(action.label()).get();
        String shortcut = shortcutText(action);
        component.setToolTipText(shortcut.isEmpty() ? label : label + " (" + shortcut + ")");
    }
}
