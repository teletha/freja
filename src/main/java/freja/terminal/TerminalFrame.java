/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package freja.terminal;

import java.util.List;

/** A copy of the visible terminal grid; safe to paint without holding any native resources. */
public record TerminalFrame(int columns, int rows, int foreground, int background, int cursorColor,
        int cursorColumn, int cursorRow, Cursor cursor, List<Cell> cells) {

    public TerminalFrame {
        cells = List.copyOf(cells);
        if (cells.size() != columns * rows) {
            throw new IllegalArgumentException("Terminal frame does not match its grid size");
        }
    }

    public enum Cursor {
        HIDDEN, BLOCK, BAR, UNDERLINE
    }

    /** Colors are packed RGB. Width is 0 for a spacer and 1 or 2 for a drawable grapheme. */
    public record Cell(String text, int foreground, int background, int width, boolean bold,
            boolean italic, boolean underline, boolean strikethrough) {
    }
}
