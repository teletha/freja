/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package freja.showcase;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.SwingConstants;

import freja.Icons;
import freja.Theme;
import laevatain.component.ARXButton;
import laevatain.component.ARXCheckBox;
import laevatain.component.ARXComboBox;
import laevatain.component.ARXLabel;
import laevatain.component.ARXPopup;
import laevatain.component.ARXScrollPane;
import laevatain.component.ARXSearchField;
import laevatain.component.ARXTextField;
import laevatain.component.ARXToggle;
import laevatain.util.ThemedColor;
import net.miginfocom.swing.MigLayout;
import raven.modal.option.BorderOption;

/**
 * A playground for the ARX widgets. Every control is live and reports what it did in the status
 * line, so theme changes and interaction states can be checked without opening a dialog.
 */
public final class ShowcasePanel extends JPanel {

    private final ARXLabel status = new ARXLabel("操作するとここに結果が表示されます");

    private ARXButton popupButton;

    private ARXPopup popup;

    public ShowcasePanel() {
        super(new BorderLayout());
        setBackground(Theme.BACKGROUND);

        JPanel header = new JPanel(new MigLayout("insets 16 18 10 18, gap 6", "[fill]", "[][]"));
        header.setOpaque(false);
        ARXLabel title = new ARXLabel("UI ショーケース");
        title.setFont(Theme.font(Font.BOLD, 19));
        title.setForeground(Theme.TEXT);
        header.add(title, "wrap");
        status.setFont(Theme.font(Font.PLAIN, 12));
        status.setForeground(Theme.MUTED);
        // A fixed height keeps a long status message from growing the header and moving every
        // control below it after a popup has already been positioned.
        java.awt.Dimension statusSize = new java.awt.Dimension(0, 16);
        status.setPreferredSize(statusSize);
        status.setMinimumSize(statusSize);
        header.add(status, "wrap");
        add(header, BorderLayout.NORTH);

        JPanel content = new JPanel(new MigLayout("insets 0 18 18 18, gap 12, fillx", "[fill]", "[]"));

        content.add(card("ボタン", button("プライマリ", ARXButton.Variant.PRIMARY), button("セカンダリ", ARXButton.Variant.SECONDARY), button("ティント", ARXButton.Variant.TINTED), button("デンジャー", ARXButton.Variant.DANGER)), "wrap");

        content.add(card("選択", checkBox(), toggle(), comboBox()), "wrap");

        content.add(card("入力", textField(), searchField()), "wrap");

        content.add(card("ポップアップ", popupButton()), "wrap");

        content.add(card("ラベルとアイコン", label("タイトル", Theme.font(Font.BOLD, 15), Theme.TEXT), label("説明テキスト", Theme
                .font(Font.PLAIN, 12), Theme.MUTED), iconLabel()), "wrap");

        add(new ARXScrollPane(content), BorderLayout.CENTER);
    }

    /** Builds one titled card with a row of live widgets. */
    private static JPanel card(String title, JComponent... children) {
        JPanel panel = new JPanel(new MigLayout("insets 14, gap 10, fillx", "[fill]", "[]"));
        panel.setBackground(Theme.SURFACE);
        panel.setBorder(BorderFactory.createLineBorder(Theme.BORDER, 1, true));
        ARXLabel caption = new ARXLabel(title);
        caption.setFont(Theme.font(Font.BOLD, 13));
        caption.setForeground(Theme.TEXT);
        panel.add(caption, "wrap");
        for (JComponent child : children) {
            panel.add(child, "wrap, growx");
        }
        return panel;
    }

    private ARXButton button(String text, ARXButton.Variant variant) {
        return new ARXButton(text, null, variant, () -> report(text + " ボタンを押しました"));
    }

    private ARXCheckBox checkBox() {
        ARXCheckBox box = new ARXCheckBox("チェックボックス", false);
        box.onChange(event -> report("チェックボックス: " + (box.isSelected() ? "ON" : "OFF")));
        return box;
    }

    private JPanel toggle() {
        ARXToggle toggle = new ARXToggle(false);
        toggle.onChange(event -> report("トグル: " + (toggle.isSelected() ? "ON" : "OFF")));
        JPanel row = new JPanel(new MigLayout("insets 0, gap 8", "[][fill]"));
        row.setOpaque(false);
        row.add(toggle);
        row.add(new ARXLabel("トグルスイッチ"));
        return row;
    }

    private ARXComboBox<String> comboBox() {
        ARXComboBox<String> combo = new ARXComboBox<>(new String[] {" one", "two", "three"});
        combo.addActionListener(event -> report("コンボボックス: " + combo.getSelectedItem()));
        return combo;
    }

    private ARXTextField textField() {
        ARXTextField field = new ARXTextField("テキストを入力して Enter", 20);
        field.onAction(() -> report("テキスト: " + field.getText()));
        return field;
    }

    private ARXSearchField searchField() {
        ARXSearchField field = new ARXSearchField("検索キーワード", Icons.search(14, Theme.MUTED));
        field.onAction(() -> report("検索: " + field.getText()));
        return field;
    }

    private ARXButton popupButton() {
        ARXButton button = new ARXButton("ポップアップを開く", null, ARXButton.Variant.SECONDARY, () -> {
            report("ポップアップを開きました");
            popup.show();
        });
        popupButton = button;
        popup = buildPopup(button);
        return button;
    }

    private ARXPopup buildPopup(java.awt.Component owner) {
        JPanel panel = new JPanel(new MigLayout("insets 6, gap 4, fillx", "[fill]", "[]"));
        panel.setBackground(ThemedColor.of("PopupMenu.background", new Color(24, 24, 24)));
        for (String text : new String[] {"項目 1", "項目 2", "項目 3"}) {
            ARXButton item = new ARXButton(text, null, ARXButton.Variant.SECONDARY,
                    () -> report("ポップアップ項目: " + text));
            item.setForeground(ThemedColor.of("PopupMenu.foreground", Color.WHITE));
            panel.add(item, "wrap, growx");
        }
        return new ARXPopup(owner, panel).size(150, 120).duration(140).border(8, BorderOption.Shadow.SMALL);
    }

    private static ARXLabel label(String text, Font font, Color color) {
        ARXLabel label = new ARXLabel(text);
        label.setFont(font);
        label.setForeground(color);
        return label;
    }

    private static ARXLabel iconLabel() {
        ARXLabel label = new ARXLabel("アイコン付きラベル", Icons.folder(16, Theme.MUTED), SwingConstants.LEFT);
        label.setFont(Theme.font(Font.PLAIN, 12));
        label.setForeground(Theme.TEXT);
        return label;
    }

    private void report(String message) {
        status.setText(message);
    }
}
