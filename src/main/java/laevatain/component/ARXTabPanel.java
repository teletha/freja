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

import javax.swing.JPanel;
import javax.swing.JTabbedPane;

import kiss.Variable;
import laevatain.ARXTextBinding;

/**
 * A reusable tab panel built on {@link JTabbedPane}.
 *
 * <p>
 * FlatLaf 2 and later animates the selected-tab indicator when the look and feel is installed, so
 * this class keeps only the application conventions: translated captions and fluent tab insertion.
 * </p>
 */
public class ARXTabPanel extends JTabbedPane {

    public ARXTabPanel() {
        setTabPlacement(JTabbedPane.TOP);
    }

    /** Adds a tab whose caption follows {@code title} when the language changes. */
    public ARXTabPanel addTab(Variable<String> title, JPanel pane) {
        String caption = title == null ? "" : title.get();
        int index = getTabCount();
        super.addTab(caption, pane);
        ARXTextBinding.onEDT(title, text -> {
            if (index < getTabCount()) {
                setTitleAt(index, text);
            }
        });
        return this;
    }

    /** Adds a tab with a fixed caption. */
    public ARXTabPanel addTab(String title, JPanel pane) {
        super.addTab(title, pane);
        return this;
    }
}
