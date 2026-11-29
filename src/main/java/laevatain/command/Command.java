/*
 * Copyright (C) 2026 Nameless Production Committee
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          http://opensource.org/licenses/mit-license.php
 */
package laevatain.command;

import javax.swing.Icon;

/** One flat action shown at the right end of the heading. */
public record Command(String text, Icon icon, String tooltip, Runnable action) {

    public Command(Icon icon, String tooltip, Runnable action) {
        this(null, icon, tooltip, action);
    }
}