/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package freja.media.ui;

import java.awt.Component;
import java.awt.Font;
import java.awt.Window;
import java.nio.file.Path;

import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import freja.media.DanbooruImporter;
import laevatain.component.ARXButton;
import laevatain.component.ARXComboBox;
import laevatain.component.ARXLabel;
import laevatain.component.ARXPanel;
import laevatain.component.ARXToggle;
import laevatain.component.ARXTextField;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import net.miginfocom.swing.MigLayout;

/** Collects the single tag and rating used for one Danbooru download. */
public final class DanbooruDialog extends JDialog {

    /** What the user chose; null when the dialog was cancelled. */
    public record Request(String tag, DanbooruImporter.Rating rating, int count, boolean resetProgress) {
    }

    private final ARXTextField tag = new ARXTextField("");

    private final ARXComboBox<DanbooruImporter.Rating> rating = new ARXComboBox<>(DanbooruImporter.Rating.values());

    private final ARXComboBox<Integer> count = new ARXComboBox<>(new Integer[] {10, 30, 50, 100, 300, 500, 1000});

    private final ARXToggle resetProgress = new ARXToggle(false);

    private final JLabel destination = new ARXLabel();

    private final Path root;

    private Request request;

    private DanbooruDialog(Window owner, Path root, String initialTag) {
        super(owner, "Danbooru から画像を取得", ModalityType.APPLICATION_MODAL);
        this.root = root;
        setBackground(Theme.BACKGROUND);
        setResizable(false);
        ARXPanel body = new ARXPanel(new MigLayout("insets 20 24 14 24, gap 8 10, hideMode 3"));
        body.background(Theme.BACKGROUND);

        JLabel title = new ARXLabel("タグと取得枚数を指定します（同じタグの続きから取得）");
        title.setFont(Theme.font(Font.BOLD, 15));
        title.setForeground(Theme.TEXT);
        body.add(title, "span 2, wrap");

        tag.setFont(Theme.font(Font.PLAIN, 13));
        tag.setPreferredSize(new java.awt.Dimension(300, 30));
        if (initialTag != null && !initialTag.isBlank()) {
            tag.setText(initialTag.trim());
        }
        tag.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { updateDestination(); }
            @Override public void removeUpdate(DocumentEvent event) { updateDestination(); }
            @Override public void changedUpdate(DocumentEvent event) { updateDestination(); }
        });
        rating.setFont(Theme.font(Font.PLAIN, 13));
        rating.setPreferredSize(new java.awt.Dimension(180, 30));
        rating.setSelectedItem(DanbooruImporter.Rating.NONE);
        count.setFont(Theme.font(Font.PLAIN, 13));
        count.setPreferredSize(new java.awt.Dimension(90, 30));
        count.setSelectedItem(30);
        count.setToolTipText("取得する画像の枚数");
        resetProgress.setToolTipText("チェックすると、このタグとレーティングの取得済み記録を消して最初から取得します");
        destination.setFont(Theme.font(Font.PLAIN, 12));
        destination.setForeground(Theme.MUTED);

        body.add(label("タグ"), "");
        body.add(tag, "wrap");
        body.add(label("レーティング"), "");
        body.add(rating, "wrap");
        body.add(label("取得枚数"), "");
        body.add(count, "wrap");
        body.add(label("進捗リセット"), "");
        body.add(resetProgress, "wrap");
        body.add(label("保存先"), "");
        body.add(destination, "wrap");
        updateDestination();

        JPanel footer = new ARXPanel(new MigLayout("insets 0 24 18 24, gap 8, hideMode 3"));
        footer.setOpaque(false);
        ARXButton download = new ARXButton("取得する", Icons.image(14, Theme.MUTED), ARXButton.Variant.PRIMARY,
                this::confirm);
        ARXButton cancel = new ARXButton("キャンセル", null, ARXButton.Variant.SECONDARY, this::dispose);
        footer.add(cancel, "tag cancel");
        footer.add(download, "tag ok");

        JPanel content = new JPanel(new java.awt.BorderLayout());
        content.setOpaque(false);
        content.add(body, java.awt.BorderLayout.CENTER);
        content.add(footer, java.awt.BorderLayout.SOUTH);
        setContentPane(content);
        getRootPane().setDefaultButton(download);
        pack();
        setLocationRelativeTo(getOwner());
    }

    private static JLabel label(String text) {
        JLabel label = new ARXLabel(text);
        label.setFont(Theme.font(Font.PLAIN, 13));
        label.setForeground(Theme.MUTED);
        return label;
    }

    private void updateDestination() {
        String value = tag.getText().trim();
        destination.setText(root.resolve("danbooru").resolve(DanbooruImporter.safeTag(value)).toString());
    }

    private void confirm() {
        String value = tag.getText().trim();
        if (value.isEmpty()) {
            tag.requestFocusInWindow();
            return;
        }
        int wanted = count.getSelectedItem() instanceof Integer count ? count : 30;
        request = new Request(value, rating.getSelectedItem() instanceof DanbooruImporter.Rating chosen
                ? chosen : DanbooruImporter.Rating.NONE, wanted, resetProgress.isSelected());
        dispose();
    }

    /** Shows the dialog and returns the chosen request, or null when cancelled. */
    public static Request show(Component parent, Path root) {
        return show(parent, root, null);
    }

    /** Shows the dialog with a pre-filled tag and returns the chosen request. */
    public static Request show(Component parent, Path root, String initialTag) {
        Window owner = parent == null ? null : SwingUtilities.getWindowAncestor(parent);
        DanbooruDialog dialog = new DanbooruDialog(owner, root, initialTag);
        dialog.setVisible(true);
        return dialog.request;
    }
}
