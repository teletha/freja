/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.component;

import javax.swing.plaf.basic.ComboPopup;

import com.formdev.flatlaf.ui.FlatComboBoxUI;

/**
 * Keeps FlatLaf's combo styling - including the arrow button - but renders the drop-down through
 * {@link ARXPopup} instead of the native popup.
 */
final class ARXComboBoxUI extends FlatComboBoxUI {

    @Override
    protected ComboPopup createPopup() {
        return new ARXComboPopup(comboBox);
    }
}
