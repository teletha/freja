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

import com.formdev.flatlaf.ui.FlatComboBoxUI;

import javax.swing.plaf.basic.ComboPopup;

/**
 * FlatLaf combo styling with the multi-select {@link ARXMultiComboPopup} drop-down.
 */
final class ARXMultiComboBoxUI extends FlatComboBoxUI {

    @Override
    protected ComboPopup createPopup() {
        return new ARXMultiComboPopup(comboBox);
    }

    /** Exposes the popup so the combo can sync its selection. */
    public ComboPopup getComboPopup() {
        return popup;
    }
}
