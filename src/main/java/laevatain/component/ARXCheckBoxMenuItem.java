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

import javax.swing.Icon;
import javax.swing.JCheckBoxMenuItem;

import kiss.Variable;
import laevatain.ARXTextBinding;
import laevatain.api.ComponentHelper;
import laevatain.util.InspectorSupport;

/** A checkable menu item whose caption can follow a {@link Variable}. */
public final class ARXCheckBoxMenuItem extends JCheckBoxMenuItem implements ComponentHelper<ARXCheckBoxMenuItem> {

    private final ARXTextBinding textBinding = new ARXTextBinding();

    public ARXCheckBoxMenuItem(String text, boolean selected) {
        this(text, null, selected);
    }

    public ARXCheckBoxMenuItem(String text, Icon icon, boolean selected) {
        super(text, icon, selected);
        InspectorSupport.register(this);
    }

    public ARXCheckBoxMenuItem(Variable<String> text, boolean selected) {
        this(text, null, selected);
    }

    public ARXCheckBoxMenuItem(Variable<String> text, Icon icon, boolean selected) {
        this(ARXTextBinding.get(text), icon, selected);
        setText(text);
    }

    /** Binds the caption to a live value; passing null clears it. */
    public void setText(Variable<String> text) {
        textBinding.bind(text, super::setText);
        if (text == null) {
            super.setText(null);
        }
    }
}
