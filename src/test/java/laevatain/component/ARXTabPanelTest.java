/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.component;

import static org.junit.jupiter.api.Assertions.assertEquals;

import javax.swing.JPanel;

import org.junit.jupiter.api.Test;

import kiss.Variable;

class ARXTabPanelTest {

    @Test
    void addsTranslatedTabsAndSelectsByComponent() {
        ARXTabPanel tabs = new ARXTabPanel();
        JPanel first = new JPanel();
        JPanel second = new JPanel();

        tabs.addTab(Variable.of("First"), first).addTab(Variable.of("Second"), second);

        assertEquals(2, tabs.getTabCount());
        assertEquals("First", tabs.getTitleAt(0));
        assertEquals(0, tabs.getSelectedIndex());

        tabs.setSelectedComponent(second);

        assertEquals(1, tabs.getSelectedIndex());
        assertEquals(second, tabs.getSelectedComponent());
    }
}
