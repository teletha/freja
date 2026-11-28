/*
 * Copyright (C) 2026 Nameless Production Committee
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          http://opensource.org/licenses/mit-license.php
 */
package laevatain.util;

/**
 * The UIManager keys published by the ARX look and feel. The host writes these defaults once in its
 * theme setup and the ARX components read them back; keeping the names here avoids string literals
 * scattered across the UI code.
 */
public final class ARXTheme {
    private ARXTheme() {
    }

    public static final String BACKGROUND = "ARX.background";
    public static final String SURFACE = "ARX.surface";
    public static final String NAV_BACKGROUND = "ARX.navBackground";
    public static final String HAIRLINE = "ARX.hairline";
    public static final String TEXT = "ARX.text";
    public static final String TEXT_MUTED = "ARX.textMuted";
    public static final String SELECTION = "ARX.selection";
    public static final String HOVER = "ARX.hover";

    public static final String FONT_TITLE = "ARX.font.title";
    public static final String FONT_GROUP = "ARX.font.group";
    public static final String FONT_SUBTITLE = "ARX.font.subtitle";
    public static final String FONT_LABEL = "ARX.font.label";
    public static final String FONT_HINT = "ARX.font.hint";
    public static final String FONT_VALUE = "ARX.font.value";
    public static final String FONT_ROW = "ARX.font.row";
    public static final String FONT_ANNOTATION = "ARX.font.annotation";
    public static final String FONT_SECTION = "ARX.font.section";

    public static final String NAV_ICON_SIZE = "ARX.navIconSize";

    public static final String BUTTON_HOVER_BACKGROUND = "ARXButton.hoverBackground";
    public static final String BUTTON_TINTED_BACKGROUND = "ARXButton.tintedBackground";
    public static final String BUTTON_TINTED_HOVER_BACKGROUND = "ARXButton.tintedHoverBackground";
    public static final String BUTTON_TINTED_FOREGROUND = "ARXButton.tintedForeground";
    public static final String BUTTON_TINTED_HOVER_FOREGROUND = "ARXButton.tintedHoverForeground";
    public static final String BUTTON_SELECTED_BACKGROUND = "ARXButton.selectedBackground";
    public static final String BUTTON_SELECTED_HOVER_BACKGROUND = "ARXButton.selectedHoverBackground";
    public static final String BUTTON_SELECTED_FOREGROUND = "ARXButton.selectedForeground";
}
