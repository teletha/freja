/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package freja.setting.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JPopupMenu;
import javax.swing.JSpinner;
import javax.swing.ListCellRenderer;
import javax.swing.SpinnerNumberModel;

import freja.Icons;
import freja.Theme;
import freja.setting.Preferences;
import freja.setting.Preferences.Preference;
import kiss.I;
import kiss.Variable;
import laevatain.ARXTextBinding;
import laevatain.Labeled;
import laevatain.component.ARXButton;
import laevatain.component.ARXCheckBox;
import laevatain.component.ARXComboBox;
import laevatain.component.ARXLabel;
import laevatain.component.ARXMenuItem;
import laevatain.component.ARXTextField;
import laevatain.composite.ARXSettingsPane;

/**
 * Builds settings rows straight from annotated {@link Preference} fields. Each row gets a control
 * matching the value type and a right-click menu which shows the default and resets that value. The
 * whole page can be reset from the icon beside the section heading.
 */
public final class PreferenceControls {

    private PreferenceControls() {
    }

    /** Creates a section from the preferences' own title and description, then fills it. */
    public static ARXSettingsPane.Section addTo(ARXSettingsPane pane, String id, Icon icon, Preferences preferences, ARXSettingsPane.Row... extra) {
        String description = preferences.description();
        ARXSettingsPane.Section section = pane.addSection(id, ARXSettingsPane.Text.of(preferences.title()),
                description.isEmpty() ? null : ARXSettingsPane.Text.of(description), icon);
        addTo(section, preferences, extra);
        return section;
    }

    /** Appends all generated rows to one card, so they share borders and hairlines like other pages. */
    public static void addTo(ARXSettingsPane.Section section, Preferences preferences) {
        addTo(section, preferences, new ARXSettingsPane.Row[0]);
    }

    /** Same as {@link #addTo(ARXSettingsPane.Section, Preferences)}, with extra rows in the same card. */
    public static void addTo(ARXSettingsPane.Section section, Preferences preferences, ARXSettingsPane.Row... extra) {
        ARXButton resetAll = new ARXButton((String) null, Icons.refresh(14, Theme.MUTED), ARXButton.Variant.SECONDARY, preferences::reset);
        resetAll.setToolTipText(I.translate("Reset all defaults"));
        resetAll.setPreferredSize(new Dimension(30, 30));
        section.accessory(resetAll);
        List<ARXSettingsPane.Row> all = rows(preferences);
        all.addAll(List.of(extra));
        section.addCard(all);
    }

    /** Creates the rows for all preferences of the given object. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static List<ARXSettingsPane.Row> rows(Preferences preferences) {
        List<ARXSettingsPane.Row> rows = new ArrayList<>();
        for (Map.Entry<String, Preference<?>> entry : preferences.fields()) {
            Preference<?> preference = entry.getValue();
            JComponent control = control(preference);
            if (control == null) {
                continue;
            }
            String caption = preference.label() == null ? entry.getKey() : preference.label();
            String hint = preference.description() == null ? "" : preference.description();
            ARXSettingsPane.Row row = ARXSettingsPane.row(ARXSettingsPane.Text.of(caption), ARXSettingsPane.Text
                    .of(hint), control);
            List<String> words = new ArrayList<>(preference.keywords());
            words.add(caption);
            words.add(entry.getKey());
            words.add("reset");
            row.keywords(words.toArray(String[]::new));
            installMenu(row, preference);
            rows.add(row);
        }
        return rows;
    }

    /** Installs a right-click menu on the row and every control inside it. */
    private static void installMenu(Component component, Preference<?> preference) {
        JPopupMenu menu = new JPopupMenu();
        ARXMenuItem defaultValue = new ARXMenuItem(defaultText(preference.defaultValue()));
        defaultValue.setEnabled(false);
        ARXMenuItem reset = new ARXMenuItem(I.translate("Reset to default"), Icons.refresh(14, Theme.MUTED));
        reset.addActionListener(event -> preference.reset());
        menu.add(defaultValue);
        menu.addSeparator();
        menu.add(reset);

        MouseAdapter listener = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                if (event.isPopupTrigger()) {
                    show(event, reset);
                }
            }

            @Override
            public void mouseReleased(MouseEvent event) {
                if (event.isPopupTrigger()) {
                    show(event, reset);
                }
            }

            private void show(MouseEvent event, ARXMenuItem item) {
                item.setEnabled(!Objects.equals(preference.get(), preference.defaultValue()));
                menu.show(event.getComponent(), event.getX(), event.getY());
            }
        };
        component.addMouseListener(listener);
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                installMenu(child, preference);
            }
        }
    }

    /** Builds the live "Default: value" caption, translating enum captions through {@link Labeled}. */
    private static Variable<String> defaultText(Object value) {
        if (value instanceof Labeled labeled) {
            return I.translate("Default").flatMap(prefix -> I.translate(labeled.label()).map(label -> prefix + ": " + label));
        }
        return I.translate("Default").map(prefix -> prefix + ": " + value);
    }

    /** The translated wording of an enum constant, falling back to its string form. */
    private static String display(Object value) {
        return value instanceof Labeled labeled ? I.translate(labeled.label()).get() : String.valueOf(value);
    }

    /** Creates the input matching the preference's runtime type. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static JComponent control(Preference preference) {
        Object value = preference.get();
        if (value instanceof Boolean) {
            ARXCheckBox check = new ARXCheckBox();
            check.setSelected(Boolean.TRUE.equals(value));
            check.addActionListener(event -> preference.set(check.isSelected()));
            ARXTextBinding.onChange(preference, next -> check.setSelected(Boolean.TRUE.equals(next)));
            return check;
        }
        if (value instanceof Enum<?>) {
            Object[] constants = value.getClass().getEnumConstants();
            ARXComboBox<Object> combo = new ARXComboBox<>(constants);
            combo.setFont(Theme.font(Font.PLAIN, 13));
            combo.setRenderer(new EnumRenderer());
            combo.setSelectedItem(value);
            combo.addActionListener(event -> preference.set(combo.getSelectedItem()));
            ARXTextBinding.onChange(preference, next -> {
                if (combo.getSelectedItem() != next) {
                    combo.setSelectedItem(next);
                }
            });
            return combo;
        }
        if (preference instanceof Preferences.IntPreference integer) {
            int min = integer.min() == Integer.MIN_VALUE ? 0 : integer.min();
            int max = integer.max() == Integer.MAX_VALUE ? 100 : integer.max();
            JSpinner spinner = spinner(new SpinnerNumberModel(integer.getAsInt(), min, max, 1));
            spinner.addChangeListener(event -> integer.set((Integer) spinner.getValue()));
            ARXTextBinding.onChange(integer, next -> {
                if (!Objects.equals(spinner.getValue(), next)) {
                    spinner.setValue(next);
                }
            });
            return spinner;
        }
        if (preference instanceof Preferences.LongPreference number) {
            long min = number.min() == Long.MIN_VALUE ? 0 : number.min();
            long max = number.max() == Long.MAX_VALUE ? 100 : number.max();
            JSpinner spinner = new JSpinner(new SpinnerNumberModel(number.getAsLong(), min, max, 1L));
            style(spinner);
            spinner.addChangeListener(event -> number.set(((Number) spinner.getValue()).longValue()));
            ARXTextBinding.onChange(number, next -> {
                if (((Number) spinner.getValue()).longValue() != ((Number) next).longValue()) {
                    spinner.setValue(next);
                }
            });
            return spinner;
        }
        if (preference instanceof Preferences.DoublePreference number) {
            double min = Double.isInfinite(number.min()) ? 0d : number.min();
            double max = Double.isInfinite(number.max()) ? 100d : number.max();
            JSpinner spinner = new JSpinner(new SpinnerNumberModel(number.getAsDouble(), min, max, 0.1d));
            style(spinner);
            spinner.addChangeListener(event -> number.set(((Number) spinner.getValue()).doubleValue()));
            ARXTextBinding.onChange(number, next -> {
                if (((Number) spinner.getValue()).doubleValue() != ((Number) next).doubleValue()) {
                    spinner.setValue(next);
                }
            });
            return spinner;
        }
        if (value instanceof String) {
            ARXTextField field = new ARXTextField((String) value);
            field.setFont(Theme.font(Font.PLAIN, 13));
            field.setPreferredSize(new Dimension(200, 30));
            field.addActionListener(event -> preference.set(field.getText()));
            ARXTextBinding.onChange(preference, next -> {
                String text = next == null ? "" : next.toString();
                if (!field.getText().equals(text)) {
                    field.setText(text);
                }
            });
            return field;
        }
        return ARXSettingsPane.value(value == null ? "" : value.toString());
    }

    private static JSpinner spinner(SpinnerNumberModel model) {
        JSpinner spinner = new JSpinner(model);
        style(spinner);
        return spinner;
    }

    private static void style(Component component) {
        component.setFont(Theme.font(Font.PLAIN, 13));
        component.setPreferredSize(new Dimension(110, 30));
    }

    /** Shows a {@link Labeled} enum's translated caption instead of its constant name. */
    private static final class EnumRenderer extends ARXLabel implements ListCellRenderer<Object> {

        @Override
        public Component getListCellRendererComponent(JList<? extends Object> list, Object value, int index, boolean selected, boolean focused) {
            setOpaque(true);
            setBackground(selected ? list.getSelectionBackground() : list.getBackground());
            setForeground(selected ? list.getSelectionForeground() : list.getForeground());
            setText(value == null ? Variable.of("") : value instanceof Labeled ? I.translate(((Labeled) value).label()) : Variable
                    .of(display(value)));
            return this;
        }
    }
}
