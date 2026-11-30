/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain;

import java.util.function.Consumer;

import javax.swing.SwingUtilities;

import kiss.Disposable;
import kiss.Variable;

/**
 * Keeps one live text subscription for a component. Rebinding disposes the previous observer, so a
 * component can switch sources - for example when its language changes - without leaking or being
 * written by two translations at once.
 */
public final class ARXTextBinding {

    private Disposable current;

    /** Points the setter at {@code value} now and on every later change. */
    public void bind(Variable<String> value, Consumer<String> setter) {
        if (current != null) {
            current.dispose();
            current = null;
        }
        if (value != null) {
            current = onEDT(value, setter);
        }
    }

    /**
     * Subscribes a Swing setter to a live text variable. Translations can resolve on a background
     * thread, so a change which arrives away from the EDT is handed over before the component is
     * touched. A change which already arrives on the EDT is applied immediately.
     */
    public static Disposable onEDT(Variable<String> value, Consumer<String> setter) {
        if (value == null) {
            return null;
        }
        return value.observing().to(text -> {
            if (SwingUtilities.isEventDispatchThread()) {
                setter.accept(text);
            } else {
                SwingUtilities.invokeLater(() -> setter.accept(text));
            }
        });
    }

    /** The current wording, or null while nothing is bound. */
    public static String get(Variable<String> value) {
        return value == null ? null : value.get();
    }

}
