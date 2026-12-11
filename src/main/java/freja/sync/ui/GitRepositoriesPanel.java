/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package freja.sync.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.Font;
import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.border.Border;

import freja.sync.GitSyncService;
import freja.sync.GitSyncService.Outcome;
import freja.sync.GitSyncService.RepositoryStatus;
import freja.sync.GitSyncService.Result;
import freja.sync.ui.GitRepositoryDetails.State;
import kiss.I;
import laevatain.component.ARXButton;
import laevatain.component.ARXComboBox;
import laevatain.component.ARXDialog;
import laevatain.component.ARXFlexPanel;
import laevatain.component.ARXLabel;
import laevatain.component.ARXList;
import laevatain.component.ARXPanel;
import laevatain.component.ARXScrollPane;
import laevatain.component.ARXSearchField;
import laevatain.component.ARXTextArea;
import laevatain.component.ARXWrapLabel;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import net.miginfocom.swing.MigLayout;

/** Browses the configured root and keeps repository operations tied to the selected path. */
final class GitRepositoriesPanel extends JPanel {

    private static final int CONFIRMATION_WIDTH = 500;

    private static final int NEEDS_ATTENTION_FILTER = 1;

    record Activity(String text, String detail, boolean running, boolean failed) {
    }

    private final CardLayout cards = new CardLayout();

    private final CardLayout detailCards = new CardLayout();

    private final DefaultListModel<RepositoryStatus> visible = new DefaultListModel<>();

    private final JList<RepositoryStatus> list = new ARXList<>(visible) {
        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }
    };

    private final ARXSearchField search = new ARXSearchField(I.translate("Search by name or branch"), null);

    private final ARXComboBox<String> filter = new ARXComboBox<>();

    private final ARXLabel counts = new ARXLabel().font(Theme.font(Font.PLAIN, 12)).color(Theme.MUTED);

    private final ARXLabel emptyTitle = new ARXLabel().font(Theme.font(Font.BOLD, 18)).color(Theme.TEXT);

    private final ARXLabel emptyHint = new ARXLabel().font(Theme.font(Font.PLAIN, 12)).color(Theme.MUTED);

    private final ARXButton settings;

    private final GitRepositoryDetails details = new GitRepositoryDetails(() -> syncRepository(false),
            () -> syncRepository(true), this::confirmPush, this::confirmCommitPush, this::confirmRestore, this::openFolder);

    private final JPanel detailPane = new ARXPanel(detailCards).opaque(false);

    private final Consumer<Activity> onActivity;

    private List<RepositoryStatus> repositories = List.of();

    private Path root;

    private SwingWorker<List<RepositoryStatus>, Void> scan;

    private boolean working;

    GitRepositoriesPanel(Runnable openSettings, Consumer<Activity> onActivity) {
        this.onActivity = onActivity;
        setLayout(cards);
        setOpaque(false);

        search.getAccessibleContext().setAccessibleName(I.translate("Search by name or branch").get());
        search.onTextChanged(this::filterRepositories);
        filter.setSources("All repositories", "Needs attention", "Up to date");
        filter.setSelectedIndex(NEEDS_ATTENTION_FILTER);
        filter.getAccessibleContext().setAccessibleName(I.translate("Status").get());
        filter.addActionListener(event -> filterRepositories());
        list.getAccessibleContext().setAccessibleName(I.translate("Repositories").get());
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setBackground(Theme.SURFACE);
        list.setFont(Theme.font(Font.PLAIN, 13));
        list.setCellRenderer(new RepositoryRow());
        list.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                updateSelection();
            }
        });

        ARXButton clear = new ARXButton(I.translate("Clear filters"), null, ARXButton.Variant.SECONDARY, () -> {
            search.setText("");
            if (filter.getSelectedIndex() == 0) {
                filterRepositories();
            } else {
                filter.setSelectedIndex(0);
            }
        }).focusable(true);
        detailPane.add(new ARXScrollPane(details).background(Theme.BACKGROUND), "details");
        detailPane.add(emptyPane(new ARXLabel(I.translate("No matching repositories")).font(Theme.font(Font.BOLD, 18))
                .color(Theme.TEXT), new ARXLabel(I.translate("Try another search or status filter.")).color(Theme.MUTED),
                clear), "no matches");

        JPanel workspace = new ARXPanel(new MigLayout("insets 12 0 0 0, gap 16 0, fill",
                "[240:310:340,fill][0:520,grow,fill]", "[grow,fill]")).opaque(false);
        workspace.add(repositoryList(), "grow");
        workspace.add(detailPane, "grow");
        add(workspace, "workspace");

        settings = new ARXButton(I.translate("Settings"), Icons.settings(), ARXButton.Variant.SECONDARY, openSettings)
                .focusable(true);
        add(new ARXFlexPanel().vertical().padding(12, 0, 0, 0).fill(emptyPane(emptyTitle, emptyHint, settings)), "empty");
        showUnconfiguredRoot();
    }

    private JPanel repositoryList() {
        JPanel controls = new ARXPanel(new MigLayout("insets 12, gap 0 8, wrap, fillx", "[grow,fill]")).opaque(false)
                .border(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER));
        controls.add(search, "wmin 0");
        controls.add(filter, "wmin 0");

        counts.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(8, 12, 8, 12)));
        JPanel panel = new ARXPanel(new BorderLayout()).background(Theme.SURFACE)
                .border(BorderFactory.createLineBorder(Theme.BORDER));
        panel.add(controls, BorderLayout.NORTH);
        panel.add(new ARXScrollPane(list).background(Theme.SURFACE), BorderLayout.CENTER);
        panel.add(counts, BorderLayout.SOUTH);
        return panel;
    }

    private static JPanel emptyPane(ARXLabel title, ARXLabel hint, ARXButton action) {
        JPanel panel = new ARXPanel(new MigLayout("insets 24, gap 0 8, wrap, fill",
                "[grow,center]", "[grow][][][][][grow]")).background(Theme.SURFACE)
                .border(BorderFactory.createLineBorder(Theme.BORDER));
        panel.add(new ARXLabel(Icons.of("mdi:source-branch", 24, Theme.ACCENT_DARK)).padding(9)
                .background(Theme.ACCENT_SOFT).opaque(true), "cell 0 1");
        panel.add(title, "wmin 0");
        panel.add(hint, "wmin 0");
        panel.add(action, "gaptop 4");
        return panel;
    }

    void refresh(String configured) {
        if (scan != null) {
            scan.cancel(true);
            scan = null;
        }
        try {
            Path next = configured == null || configured.isBlank() ? null : Path.of(configured).toAbsolutePath().normalize();
            if (!Objects.equals(root, next)) {
                repositories = List.of();
                visible.clear();
                root = next;
            }
        } catch (InvalidPathException error) {
            root = null;
            repositories = List.of();
            visible.clear();
            showUnavailableRoot();
            return;
        }
        if (root == null) {
            showUnconfiguredRoot();
            return;
        }
        Path directory = root;
        scan = new SwingWorker<>() {
            @Override
            protected List<RepositoryStatus> doInBackground() throws IOException {
                return GitSyncService.scan(directory);
            }

            @Override
            protected void done() {
                if (scan != this) {
                    return;
                }
                scan = null;
                try {
                    repositories = get();
                    if (repositories.isEmpty()) {
                        visible.clear();
                        showEmpty("No repositories found.", "Choose a Git repository or a folder containing repositories.", true);
                    } else {
                        cards.show(GitRepositoriesPanel.this, "workspace");
                        filterRepositories();
                    }
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException error) {
                    repositories = List.of();
                    visible.clear();
                    showUnavailableRoot();
                }
            }
        };
        if (repositories.isEmpty()) {
            showEmpty("Scanning repositories…", "Checking branches and local changes.", false);
        } else {
            updateSelection();
            updateCounts();
        }
        scan.execute();
    }

    boolean isScanning() {
        return scan != null;
    }

    void showInitialState(boolean configured) {
        if (configured) {
            showEmpty("Waiting for the initial load…", "Use Reload to check now.", false);
        } else {
            showUnconfiguredRoot();
        }
    }

    private void showUnconfiguredRoot() {
        showEmpty("No repository folder selected.", "Choose a repository folder under Git management in Settings.", true);
    }

    private void showUnavailableRoot() {
        showEmpty("Could not read the repository folder.", "Check the repository folder under Git management in Settings.", true);
    }

    private void showEmpty(String title, String hint, boolean showSettings) {
        emptyTitle.setText(I.translate(title));
        emptyHint.setText(I.translate(hint));
        settings.setVisible(showSettings);
        cards.show(this, "empty");
    }

    private void filterRepositories() {
        RepositoryStatus selected = list.getSelectedValue();
        String query = search.query().toLowerCase(Locale.ROOT);
        int scope = filter.getSelectedIndex();
        int selection = -1;
        List<RepositoryStatus> matches = new ArrayList<>();
        for (RepositoryStatus repository : repositories) {
            if (!matchesScope(repository, scope) || !matchesQuery(repository, query)) {
                continue;
            }
            if (selected != null && selected.path().equals(repository.path())) {
                selection = matches.size();
            }
            matches.add(repository);
        }
        list.getSelectionModel().setValueIsAdjusting(true);
        visible.clear();
        visible.addAll(matches);
        if (!matches.isEmpty()) {
            list.setSelectedIndex(Math.max(0, selection));
            list.ensureIndexIsVisible(list.getSelectedIndex());
        }
        list.getSelectionModel().setValueIsAdjusting(false);
        updateSelection();
        updateCounts();
    }

    private static boolean matchesScope(RepositoryStatus repository, int scope) {
        return switch (scope) {
        case NEEDS_ATTENTION_FILTER -> State.of(repository) != State.CURRENT;
        case 2 -> State.of(repository) == State.CURRENT;
        default -> true;
        };
    }

    private static boolean matchesQuery(RepositoryStatus repository, String query) {
        return GitRepositoryDetails.nameOf(repository).toLowerCase(Locale.ROOT).contains(query)
                || repository.branch().toLowerCase(Locale.ROOT).contains(query);
    }

    private void updateCounts() {
        if (scan != null) {
            counts.setText(I.translate("Scanning repositories…").get());
        } else if (visible.size() < repositories.size()) {
            counts.setText(I.translate("Showing {0} of {1} repositories", visible.size(), repositories.size()).get());
        } else {
            long attention = repositories.stream().filter(repository -> State.of(repository) != State.CURRENT).count();
            counts.setText(I.translate("{0} repositories, {1} need attention", repositories.size(), attention).get());
        }
    }

    void updateSelection() {
        RepositoryStatus selected = list.getSelectedValue();
        if (selected == null) {
            detailCards.show(detailPane, "no matches");
        } else {
            details.showRepository(selected, working || GitSyncService.isRunning(), scan != null);
            detailCards.show(detailPane, "details");
        }
    }

    private RepositoryStatus actionSelection() {
        return working || scan != null || GitSyncService.isRunning() ? null : list.getSelectedValue();
    }

    private void syncRepository(boolean pull) {
        RepositoryStatus selected = actionSelection();
        if (selected != null) {
            runAction(selected, pull ? "Pulling {0}…" : "Fetching {0}…", null,
                    () -> pull ? GitSyncService.pull(selected.path()) : GitSyncService.fetch(selected.path()));
        }
    }

    private void confirmPush() {
        RepositoryStatus selected = actionSelection();
        if (selected == null || GitRepositoryDetails.pushProblem(selected) != null) {
            return;
        }
        ARXFlexPanel preview = confirmationPreview(selected);
        Runnable confirmed;
        if (selected.upstream()) {
            preview.add(wrapped(I.translate("Push committed changes to {0}?", selected.upstreamBranch()).get()), "growx");
            confirmed = () -> push(selected, null);
        } else {
            preview.add(wrapped(I.translate("Choose a remote. The branch {0} will be pushed and set as the upstream.",
                    selected.branch()).get()), "growx");
            ARXComboBox<String> remotes = new ARXComboBox<>(selected.pushRemotes().toArray(String[]::new));
            if (selected.pushRemotes().contains("origin")) {
                remotes.setSelectedItem("origin");
            }
            remotes.getAccessibleContext().setAccessibleName(I.translate("Remote").get());
            preview.add(remotes, "growx, wmin 0");
            confirmed = () -> push(selected, (String) remotes.getSelectedItem());
        }
        preview.add(wrapped(I.translate("Uncommitted changes are not pushed.").get()), "growx");
        String title = I.translate("Push").get();
        new ARXDialog(this, preview).title(title).size(CONFIRMATION_WIDTH, -1)
                .confirm(title, Icons.of("mdi:arrow-up"), confirmed).show();
    }

    private void push(RepositoryStatus selected, String firstRemote) {
        runAction(selected, "Pushing {0}…", "Push", () -> GitSyncService.push(selected, firstRemote));
    }

    private void confirmCommitPush() {
        RepositoryStatus selected = actionSelection();
        if (selected == null || GitRepositoryDetails.commitPushProblem(selected) != null) {
            return;
        }
        ARXFlexPanel preview = confirmationPreview(selected);
        preview.add(wrapped(I.translate("Commit all local changes with this message and push them to the remote.").get()),
                "growx");

        preview.add(new ARXLabel(I.translate("Commit message")).font(Theme.font(Font.PLAIN, 12)).color(Theme.MUTED),
                "growx");
        ARXTextArea message = new ARXTextArea(3, 42).wrapWords();
        message.getAccessibleContext().setAccessibleName(I.translate("Commit message").get());
        preview.add(new ARXScrollPane(message).border(BorderFactory.createLineBorder(Theme.BORDER)), "growx, wmin 0");

        ARXLabel error = new ARXLabel().font(Theme.font(Font.PLAIN, 12)).color(Theme.DANGER);
        preview.add(error, "growx");

        Set<String> paths = new TreeSet<>(selected.changedPaths());
        paths.addAll(selected.untrackedPaths());
        preview.add(new ARXLabel(I.translate("Files to commit · {0} modified · {1} untracked", selected.modified(),
                selected.untracked())).font(Theme.font(Font.PLAIN, 12)).color(Theme.MUTED), "growx");
        ARXTextArea files = new ARXTextArea(Math.min(7, Math.max(2, paths.size())), 42).wrapWords();
        files.setText(String.join("\n", paths));
        files.setEditable(false);
        files.setCaretPosition(0);
        preview.add(new ARXScrollPane(files).border(BorderFactory.createLineBorder(Theme.BORDER)), "growx, wmin 0");

        ARXComboBox<String> remotes = selected.upstream() ? null
                : new ARXComboBox<>(selected.pushRemotes().toArray(String[]::new));
        if (remotes == null) {
            preview.add(wrapped(I.translate("The new commit will be pushed to {0}.", selected.upstreamBranch()).get()),
                    "growx");
        } else {
            if (selected.pushRemotes().contains("origin")) {
                remotes.setSelectedItem("origin");
            }
            remotes.getAccessibleContext().setAccessibleName(I.translate("Remote").get());
            preview.add(wrapped(I.translate("Choose a remote. The branch {0} will be pushed and set as the upstream.",
                    selected.branch()).get()), "growx");
            preview.add(remotes, "growx, wmin 0");
        }

        String title = I.translate("Commit & push").get();
        ARXDialog dialog = new ARXDialog(this, preview).title(title).size(CONFIRMATION_WIDTH, -1);
        dialog.confirmIf(title, Icons.of("mdi:check"), () -> {
            String text = message.getText().strip();
            if (text.isEmpty()) {
                error.setText(I.translate("Enter a commit message.").get());
                dialog.relayout();
                message.requestFocusInWindow();
                return false;
            }
            String remote = remotes == null ? null : (String) remotes.getSelectedItem();
            commitAndPush(selected, text, remote);
            return true;
        }).show();
        SwingUtilities.invokeLater(message::requestFocusInWindow);
    }

    private void commitAndPush(RepositoryStatus selected, String message, String firstRemote) {
        runAction(selected, "Committing and pushing {0}…", "Commit & push",
                () -> GitSyncService.commitAndPush(selected, message, firstRemote));
    }

    private void confirmRestore() {
        RepositoryStatus selected = actionSelection();
        if (selected == null || GitRepositoryDetails.restoreProblem(selected) != null) {
            return;
        }
        ARXFlexPanel preview = confirmationPreview(selected);
        preview.add(wrapped(I.translate("Discard changes to {0} tracked files, including staged changes?", selected.modified())
                .get()), "growx");
        ARXTextArea files = new ARXTextArea(Math.min(7, selected.modified()), 42).wrapWords();
        files.setText(String.join("\n", selected.changedPaths().stream().sorted().toList()));
        files.setEditable(false);
        files.setCaretPosition(0);
        preview.add(new ARXScrollPane(files).border(BorderFactory.createLineBorder(Theme.BORDER)), "growx, wmin 0");
        preview.add(wrapped(I.translate("Untracked and ignored files are kept. This operation cannot be undone.").get()), "growx");
        String title = I.translate("Restore to HEAD").get();
        new ARXDialog(this, preview).title(title).size(CONFIRMATION_WIDTH, -1).confirm(title, null,
                () -> runAction(selected, "Restoring {0} to HEAD…", "Restore to HEAD", () -> GitSyncService.restoreHead(selected)))
                .show();
    }

    private static ARXFlexPanel confirmationPreview(RepositoryStatus repository) {
        ARXFlexPanel preview = new ARXFlexPanel().vertical().gap(8);
        String head = repository.head() == null ? "—" : repository.head().substring(0, 7);
        String target = GitRepositoryDetails.nameOf(repository) + " · " + GitRepositoryDetails.branchOf(repository)
                + " · " + head;
        preview.add(wrapped(target).font(Theme.font(Font.BOLD, 14)), "growx");
        preview.add(wrapped(repository.path().toString()).color(Theme.MUTED), "growx");
        return preview;
    }

    private static ARXWrapLabel wrapped(String text) {
        ARXWrapLabel label = new ARXWrapLabel();
        label.setSource(text);
        // Measure wrapped text at the content width before the dialog has laid out its first frame.
        label.setSize(CONFIRMATION_WIDTH - 40, 1);
        return label;
    }

    private void runAction(RepositoryStatus selected, String progress, String writeAction, Supplier<Result> operation) {
        if (working || repositories.stream().noneMatch(repository -> repository.path().equals(selected.path()))) {
            return;
        }
        working = true;
        String name = GitRepositoryDetails.nameOf(selected);
        onActivity.accept(new Activity(I.translate(progress, name).get(), null, true, false));
        updateSelection();
        new SwingWorker<Result, Void>() {
            @Override
            protected Result doInBackground() {
                return operation.get();
            }

            @Override
            protected void done() {
                working = false;
                try {
                    Result result = get();
                    String status = GitManagementPanel.status(result);
                    onActivity.accept(completed(name, status, result.detail(), result.outcome() == Outcome.FAILED));
                    if (writeAction != null && result.detail() != null
                            && (result.outcome() == Outcome.FAILED || result.outcome() == Outcome.SKIPPED)) {
                        JOptionPane.showMessageDialog(GitRepositoriesPanel.this, wrapped(result.detail()),
                                I.translate(writeAction).get(), JOptionPane.WARNING_MESSAGE);
                    }
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    onActivity.accept(completed(name, I.translate("Failed").get(), null, true));
                } catch (ExecutionException error) {
                    onActivity.accept(completed(name, I.translate("Failed").get(), error.getCause().getMessage(), true));
                }
            }
        }.execute();
    }

    private static Activity completed(String name, String status, String detail, boolean failed) {
        String caption = status + " · " + name;
        return new Activity(caption, detail == null ? caption : caption + " — " + detail, false, failed);
    }

    private void openFolder() {
        RepositoryStatus selected = list.getSelectedValue();
        if (selected == null) {
            return;
        }
        try {
            Desktop.getDesktop().open(selected.path().toFile());
        } catch (IOException | RuntimeException error) {
            JOptionPane.showMessageDialog(this, selected.path().toString(), I.translate("Could not open the folder.").get(),
                    JOptionPane.WARNING_MESSAGE);
        }
    }

    private static final class RepositoryRow extends JPanel implements ListCellRenderer<RepositoryStatus> {

        private static final Border PADDING = BorderFactory.createEmptyBorder(6, 9, 6, 10);

        private static final Border PLAIN = BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BACKGROUND), BorderFactory.createEmptyBorder(6, 12, 6, 10));

        private static final Border SELECTED = BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 3, 1, 0, Theme.ACCENT_SOFT), PADDING);

        private static final Border FOCUSED = BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 3, 1, 0, Theme.ACCENT), PADDING);

        private final ARXLabel name = new ARXLabel().color(Theme.TEXT);

        private final ARXLabel branch = new ARXLabel().color(Theme.MUTED);

        private final ARXLabel status = new ARXLabel();

        RepositoryRow() {
            super(new BorderLayout(8, 0));
            name.putClientProperty("html.disable", Boolean.TRUE);
            branch.putClientProperty("html.disable", Boolean.TRUE);

            JPanel metadata = new ARXPanel(new BorderLayout(8, 0)).opaque(false);
            metadata.add(branch, BorderLayout.CENTER);
            metadata.add(status, BorderLayout.EAST);
            JPanel text = new ARXPanel(new BorderLayout(0, 2)).opaque(false);
            text.add(name, BorderLayout.NORTH);
            text.add(metadata, BorderLayout.CENTER);
            add(new ARXLabel(Icons.folder(18, Theme.MUTED)), BorderLayout.WEST);
            add(text, BorderLayout.CENTER);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends RepositoryStatus> list, RepositoryStatus repository,
                int index, boolean selected, boolean focused) {
            Font font = list.getFont();
            name.setFont(font.deriveFont(Font.BOLD));
            branch.setFont(font.deriveFont(Math.max(8, font.getSize2D() - 1)));
            status.setFont(branch.getFont());
            setBackground(selected ? Theme.ACCENT_SOFT : Theme.SURFACE);
            setBorder(focused ? FOCUSED : selected ? SELECTED : PLAIN);
            setToolTipText(repository.path().toString());
            name.setText(GitRepositoryDetails.nameOf(repository));
            String tracking = (repository.ahead() > 0 ? "  ↑" + repository.ahead() : "")
                    + (repository.behind() > 0 ? "  ↓" + repository.behind() : "");
            branch.setText(GitRepositoryDetails.branchOf(repository) + tracking);
            State state = State.of(repository);
            status.setText(state.label());
            status.setForeground(state.color);
            return this;
        }
    }
}
