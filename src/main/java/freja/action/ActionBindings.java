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

import java.awt.event.ActionEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;

import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.KeyStroke;

import freja.setting.ShortcutSettings;

/** Installs catalogued shortcuts on a Swing component and refreshes them when preferences change. */
public final class ActionBindings {

    private static final String CLIENT_PROPERTY = "freja.actionBindings";

    private static final Map<ActionBindings, Boolean> LIVE = Collections.synchronizedMap(new WeakHashMap<>());

    static {
        ShortcutSettings.get().bindings.observe().to(value -> rebindAll());
    }

    private final JComponent component;

    private final ActionSurface surface;

    private final int condition;

    private final BooleanSupplier active;

    private final Map<ActionId, Binding> handlers = new EnumMap<>(ActionId.class);

    private final Map<ActionId, List<KeyStroke>> installed = new LinkedHashMap<>();

    private ActionBindings(JComponent component, ActionSurface surface, int condition, BooleanSupplier active) {
        this.component = component;
        this.surface = surface;
        this.condition = condition;
        this.active = active;
        Object retained = component.getClientProperty(CLIENT_PROPERTY);
        List<ActionBindings> bindings = retained instanceof List<?> existing ? new ArrayList<>(existing.size() + 1) : new ArrayList<>();
        if (retained instanceof List<?> existing) {
            for (Object candidate : existing) {
                if (candidate instanceof ActionBindings binding) {
                    bindings.add(binding);
                }
            }
        }
        bindings.add(this);
        component.putClientProperty(CLIENT_PROPERTY, List.copyOf(bindings));
        LIVE.put(this, Boolean.TRUE);
    }

    public static ActionBindings on(JComponent component, ActionSurface surface, int condition, BooleanSupplier active) {
        return new ActionBindings(component, surface, condition, active);
    }

    public ActionBindings bind(ActionId action, Runnable handler) {
        return bind(action, new Binding(handler, true));
    }

    /** Binds alternatives when a Swing menu accelerator already handles the first shortcut. */
    public ActionBindings bindAlternates(ActionId action, Runnable handler) {
        return bind(action, new Binding(handler, false));
    }

    private ActionBindings bind(ActionId action, Binding binding) {
        if (action.surface() != surface) {
            throw new IllegalArgumentException(action + " belongs to " + action.surface() + ", not " + surface);
        }
        handlers.put(action, binding);
        install(action);
        return this;
    }

    private void install(ActionId action) {
        javax.swing.InputMap input = component.getInputMap(condition);
        for (KeyStroke old : installed.getOrDefault(action, List.of())) {
            String key = key(action, old);
            if (key.equals(input.get(old))) {
                input.remove(old);
            }
            component.getActionMap().remove(key);
        }
        List<KeyStroke> shortcuts = ShortcutSettings.shortcuts(action);
        List<KeyStroke> unique = new ArrayList<>();
        Binding binding = handlers.get(action);
        for (int index = binding.includePrimary() ? 0 : 1; index < shortcuts.size(); index++) {
            KeyStroke shortcut = shortcuts.get(index);
            if (!unique.contains(shortcut)) {
                String key = key(action, shortcut);
                input.put(shortcut, key);
                component.getActionMap().put(key, new AbstractAction() {
                    @Override
                    public void actionPerformed(ActionEvent event) {
                        if (active.getAsBoolean()) {
                            binding.handler().run();
                        }
                    }
                });
                unique.add(shortcut);
            }
        }
        installed.put(action, List.copyOf(unique));
    }

    private record Binding(Runnable handler, boolean includePrimary) {
    }

    private static String key(ActionId action, KeyStroke shortcut) {
        return "freja.action." + action.name() + "." + shortcut.getKeyCode() + "." + shortcut.getModifiers();
    }

    private static void rebindAll() {
        synchronized (LIVE) {
            for (ActionBindings bindings : LIVE.keySet().toArray(ActionBindings[]::new)) {
                if (bindings != null) {
                    for (ActionId action : bindings.handlers.keySet()) {
                        bindings.install(action);
                    }
                }
            }
        }
    }
}
