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

import java.awt.Dimension;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.DefaultComboBoxModel;
import javax.swing.JComboBox;

import laevatain.preference.Theme;

/**
 * A combo box that lets the user select several items at once. Uses FlatLaf's combo styling (border,
 * arrow button, hover/pressed) and an animated {@link ARXPopup} drop-down with click-to-toggle
 * selection.
 */
public final class ARXMultiComboBox<E> extends JComboBox<E> {

    private final List<E> selected = new ArrayList<>();

    private Consumer<List<E>> selectionListener;

    public ARXMultiComboBox(E[] items) {
        this(List.of(items));
    }

    public ARXMultiComboBox(List<E> items) {
        super();
        DefaultComboBoxModel<E> model = new DefaultComboBoxModel<>();
        items.forEach(model::addElement);
        setModel(model);
        setUI(new ARXMultiComboBoxUI());
    }

    /** Called by the drop-down when its selection changes. */
    void updateSelection(List<?> values) {
        selected.clear();
        for (Object value : values) {
            selected.add((E) value);
        }
        repaint();
        if (selectionListener != null) {
            selectionListener.accept(List.copyOf(selected));
        }
    }

    public List<E> getSelectedItems() {
        return List.copyOf(selected);
    }

    public void setSelectedItems(Collection<? extends E> values) {
        ARXMultiComboPopup popup = (ARXMultiComboPopup) ((ARXMultiComboBoxUI) getUI()).getComboPopup();
        javax.swing.JList<?> list = popup.getList();
        list.clearSelection();
        for (int i = 0; i < list.getModel().getSize(); i++) {
            if (values.contains(list.getModel().getElementAt(i))) {
                list.addSelectionInterval(i, i);
            }
        }
    }

    public void onSelectionChange(Consumer<List<E>> listener) {
        this.selectionListener = listener;
    }

    @Override
    public Dimension getPreferredSize() {
        Dimension size = super.getPreferredSize();
        java.awt.Font font = getFont();
        if (font == null) {
            font = javax.swing.UIManager.getFont("ComboBox.font");
        }
        if (font != null) {
            size.height = Theme.buttonHeight(font);
        }
        return size;
    }

    @Override
    public Dimension getMinimumSize() {
        Dimension size = super.getMinimumSize();
        java.awt.Font font = getFont();
        if (font == null) {
            font = javax.swing.UIManager.getFont("ComboBox.font");
        }
        if (font != null) {
            size.height = Theme.buttonHeight(font);
        }
        return size;
    }

    public void showPopup() {
        setPopupVisible(true);
    }

    public void closePopup() {
        setPopupVisible(false);
    }

    public boolean isPopupVisible() {
        return super.isPopupVisible();
    }

    /**
     * The combo's value area shows the selected items joined together (or "未選択" when empty).
     */
    @Override
    public Object getSelectedItem() {
        if (selected.isEmpty()) {
            return "未選択";
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < selected.size(); i++) {
            if (i > 0) {
                builder.append(", ");
            }
            builder.append(selected.get(i));
            if (i == 2 && selected.size() > 3) {
                builder.append(" 他").append(selected.size() - 3).append("件");
                break;
            }
        }
        return builder.toString();
    }

    /** Prevents the combo from collapsing to a single selection via keyboard navigation. */
    @Override
    public void setSelectedItem(Object anObject) {
        // Intentionally ignored: selection is tracked by the drop-down.
    }
}
