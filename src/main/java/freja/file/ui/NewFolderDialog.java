/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package freja.file.ui;

import java.awt.Component;
import java.nio.file.Path;
import java.util.function.Consumer;
import java.util.function.Function;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import kiss.I;
import laevatain.component.ARXButton;
import laevatain.component.ARXDialog;
import laevatain.component.ARXLabel;
import laevatain.component.ARXTextField;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import net.miginfocom.swing.MigLayout;

/** The ARX-styled prompt used to name a new folder inside the file manager window. */
final class NewFolderDialog {

    private final ARXDialog dialog;

    private final ARXTextField name = new ARXTextField(24);

    private final ARXLabel error = new ARXLabel(" ");

    private final Path parent;

    private final Function<String, String> validate;

    private final Consumer<Path> created;

    private boolean submitted;

    /**
     * @param owner the component whose window hosts the overlay
     * @param parent the directory the folder is created in
     * @param initialName the name shown and selected when the dialog opens
     * @param validate returns a problem message for an unusable name, or null when it is valid
     * @param created receives the resolved folder path after confirmation
     */
    static void show(Component owner, Path parent, String initialName, Function<String, String> validate,
            Consumer<Path> created) {
        new NewFolderDialog(owner, parent, initialName, validate, created).open();
    }

    private NewFolderDialog(Component owner, Path parent, String initialName, Function<String, String> validate,
            Consumer<Path> created) {
        this.parent = parent;
        this.validate = validate;
        this.created = created;
        name.setText(initialName);
        name.addActionListener(event -> submit());
        name.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                clearError();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                clearError();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                clearError();
            }
        });

        error.setForeground(Theme.DANGER);

        JPanel content = new JPanel(new MigLayout("insets 2, fillx, wrap 1, gap 8", "[grow,fill]"));
        content.setOpaque(false);
        content.add(new ARXLabel(I.translate("Folder name")), "gapbottom -2");
        content.add(name, "hmin 34");
        content.add(error, "hmin 18");

        JPanel actions = new JPanel(new MigLayout("insets 0, gap 8, align right", "[][]"));
        actions.setOpaque(false);
        actions.add(new ARXButton(I.translate("Cancel"), null, ARXButton.Variant.SECONDARY, this::close).focusable(true));
        actions.add(new ARXButton(I.translate("Create"), Icons.check(16, null), ARXButton.Variant.PRIMARY, this::submit)
                .focusable(true));
        content.add(actions, "growx, gaptop 2");

        dialog = new ARXDialog(owner, content).title(I.translate("New folder").get()).size(380, -1);
    }

    private void open() {
        dialog.show();
        SwingUtilities.invokeLater(() -> {
            name.requestFocusInWindow();
            name.selectAll();
        });
    }

    private void submit() {
        if (submitted) {
            return;
        }
        String requested = name.getText().strip();
        String problem = validate.apply(requested);
        if (problem != null) {
            error.setText(problem);
            name.requestFocusInWindow();
            return;
        }
        submitted = true;
        close();
        created.accept(parent.resolve(requested));
    }

    private void clearError() {
        if (!" ".equals(error.getText())) {
            error.setText(" ");
        }
    }

    private void close() {
        dialog.close();
    }
}
