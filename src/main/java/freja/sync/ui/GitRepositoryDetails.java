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
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Rectangle;
import java.nio.file.Path;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JPanel;
import javax.swing.Scrollable;

import freja.sync.GitSyncService.RepositoryStatus;
import kiss.I;
import laevatain.component.ARXButton;
import laevatain.component.ARXDivider;
import laevatain.component.ARXFlexPanel;
import laevatain.component.ARXLabel;
import laevatain.component.ARXPanel;
import laevatain.component.ARXWrapLabel;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import net.miginfocom.swing.MigLayout;

/** The state and actions of the selected repository. */
final class GitRepositoryDetails extends JPanel implements Scrollable {

    private final ARXLabel name = value(22, Font.BOLD);

    private final ARXLabel path = value(12, Font.PLAIN).color(Theme.MUTED);

    private final ARXLabel status = value(12, Font.BOLD);

    private final ARXLabel branch = value(14, Font.PLAIN);

    private final ARXLabel upstream = value(14, Font.PLAIN);

    private final ARXLabel ahead = value(22, Font.BOLD);

    private final ARXLabel behind = value(22, Font.BOLD);

    private final ARXLabel changes = value(22, Font.BOLD);

    private final ARXLabel changeSummary = value(12, Font.PLAIN).color(Theme.MUTED);

    private final ARXWrapLabel help = new ARXWrapLabel().font(Theme.font(Font.PLAIN, 12)).color(Theme.MUTED);

    private final ARXButton fetch;

    private final ARXButton pull;

    GitRepositoryDetails(Runnable onFetch, Runnable onPull, Runnable onOpenFolder) {
        super(new BorderLayout());
        setOpaque(false);

        fetch = new ARXButton(I.translate("Fetch"), Icons.refresh(14, Theme.MUTED),
                ARXButton.Variant.SECONDARY, onFetch).focusable(true);
        fetch.setToolTipText(I.translate("Fetch remote changes without updating local files."));
        pull = new ARXButton(I.translate("Pull"), Icons.of("mdi:download", 14, Theme.ACCENT_DARK),
                ARXButton.Variant.PRIMARY, onPull).focusable(true);
        ARXButton openFolder = new ARXButton(I.translate("Open folder"), Icons.folder(),
                ARXButton.Variant.SECONDARY, onOpenFolder).focusable(true);

        JPanel identity = new ARXPanel(new MigLayout("insets 0, gap 10 2, fillx", "[][grow,fill][pref!]")).opaque(false);
        ARXLabel folderIcon = new ARXLabel(Icons.folder(22, Theme.ACCENT_DARK)).padding(8)
                .background(Theme.ACCENT_SOFT).opaque(true);
        identity.add(folderIcon, "cell 0 0, spany 2");
        identity.add(name, "cell 1 0, wmin 0");
        identity.add(status, "cell 2 0, alignx right");
        identity.add(path, "cell 1 1, spanx 2, wmin 0");

        JPanel refs = new ARXPanel(new GridLayout(1, 2, 12, 0)).opaque(false);
        refs.add(valuePane("Branch", branch));
        refs.add(valuePane("Upstream", upstream));

        JPanel metrics = new ARXPanel(new GridLayout(1, 3, 8, 0)).opaque(false);
        metrics.add(metric("Ahead", ahead));
        metrics.add(metric("Behind", behind));
        metrics.add(metric("Changes", changes));

        ARXFlexPanel actions = new ARXFlexPanel().gap(8);
        actions.add(pull);
        actions.add(fetch);
        actions.add(openFolder);

        JPanel card = new ARXPanel(new MigLayout("insets 20, gap 0, fillx, wrap", "[grow,fill]"))
                .background(Theme.SURFACE).border(BorderFactory.createLineBorder(Theme.BORDER));
        card.add(identity, "wmin 0");
        card.add(new ARXDivider(), "gaptop 18, gapbottom 16");
        card.add(refs, "wmin 0, gapbottom 16");
        card.add(metrics, "wmin 0, gapbottom 8");
        card.add(changeSummary, "wmin 0");
        card.add(new ARXDivider(), "gaptop 18, gapbottom 14");
        card.add(actions, "alignx left");
        card.add(help, "wmin 0, gaptop 8");
        add(card, BorderLayout.NORTH);
    }

    void showRepository(RepositoryStatus repository, boolean syncing, boolean scanning) {
        State state = State.of(repository);
        String problem = pullProblem(repository);
        boolean idle = !syncing && !scanning;

        name.setText(nameOf(repository));
        name.setToolTipText(name.getText());
        path.setText(repository.path().toString());
        path.setToolTipText(path.getText());
        status.setText(state.label());
        status.setForeground(state.color);
        status.setIcon(state.icon);
        branch.setText(branchOf(repository));
        branch.setToolTipText(branch.getText());
        upstream.setText(repository.upstream() ? repository.upstreamBranch() : "—");
        upstream.setToolTipText(upstream.getText());

        ahead.setText(repository.trackingKnown() ? Integer.toString(repository.ahead()) : "—");
        behind.setText(repository.trackingKnown() ? Integer.toString(repository.behind()) : "—");
        behind.setForeground(repository.behind() > 0 ? Theme.ACCENT_DARK : Theme.TEXT);
        changes.setText(state == State.ERROR ? "—" : Integer.toString(repository.modified() + repository.untracked()));
        changes.setForeground(repository.clean() || state == State.ERROR ? Theme.TEXT : Theme.GOLD);
        changeSummary.setText(state == State.ERROR ? " " : I.translate("{0} modified · {1} untracked",
                repository.modified(), repository.untracked()).get());

        fetch.setEnabled(idle && repository.error() == null && repository.upstream());
        pull.setEnabled(idle && problem == null);
        pull.setToolTipText(problem == null ? I.translate("Update with a fast-forward pull.").get() : problem);
        help.setSource(syncing ? I.translate("Synchronization in progress…").get() : scanning
                ? I.translate("Scanning repositories…").get() : problem == null
                        ? I.translate("Pull updates this branch with a fast-forward only.").get() : problem);
        help.setForeground(!syncing && !scanning && state == State.ERROR ? Theme.DANGER : Theme.MUTED);
    }

    private static String pullProblem(RepositoryStatus repository) {
        if (repository.error() != null) {
            return repository.error();
        }
        if (!"SAFE".equals(repository.state())) {
            return I.translate("Finish the current Git operation ({0}) before pulling.", repository.state()).get();
        }
        if (repository.branch().isEmpty()) {
            return I.translate("Check out a branch to fetch or pull.").get();
        }
        if (!repository.upstream()) {
            return I.translate("Set a remote upstream branch to fetch or pull.").get();
        }
        if (!repository.clean()) {
            return I.translate("Commit or stash local changes before pulling.").get();
        }
        if (repository.ahead() > 0) {
            return I.translate("This branch has local commits. A fast-forward pull is unavailable.").get();
        }
        return null;
    }

    private static ARXLabel value(int size, int style) {
        ARXLabel label = new ARXLabel().font(Theme.font(style, size)).color(Theme.TEXT);
        label.putClientProperty("html.disable", Boolean.TRUE);
        return label;
    }

    private static JPanel valuePane(String caption, ARXLabel value) {
        return new ARXFlexPanel().vertical().gap(3)
                .add(new ARXLabel(I.translate(caption)).font(Theme.font(Font.PLAIN, 12)).color(Theme.MUTED))
                .add(value, "growx, wmin 0");
    }

    private static JPanel metric(String caption, ARXLabel value) {
        return new ARXFlexPanel().vertical().padding(10, 12, 9, 12).gap(2).background(Theme.BACKGROUND).opaque(true)
                .add(new ARXLabel(I.translate(caption)).font(Theme.font(Font.PLAIN, 12)).color(Theme.MUTED))
                .add(value);
    }

    static String nameOf(RepositoryStatus repository) {
        Path name = repository.path().getFileName();
        return name == null ? repository.path().toString() : name.toString();
    }

    static String branchOf(RepositoryStatus repository) {
        if (repository.error() != null) {
            return "—";
        }
        return repository.branch().isEmpty() ? I.translate("Detached HEAD").get() : repository.branch();
    }

    @Override
    public Dimension getPreferredScrollableViewportSize() {
        return getPreferredSize();
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
        return 28;
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
        return Math.max(28, visible.height - 28);
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return false;
    }

    enum State {
        ERROR("Error", Theme.DANGER, "mdi:alert-circle"),
        BUSY("Busy", Theme.GOLD, "mdi:clock"),
        DETACHED("Detached HEAD", Theme.MUTED, "mdi:source-branch"),
        NO_UPSTREAM("No upstream", Theme.MUTED, "mdi:information"),
        DIVERGED("Diverged", Theme.GOLD, "mdi:source-branch"),
        DIRTY("Local changes", Theme.GOLD, "mdi:pencil"),
        NOT_FETCHED("No tracking data", Theme.MUTED, "mdi:information"),
        BEHIND("Behind", Theme.ACCENT_DARK, "mdi:download"),
        AHEAD("Ahead", Theme.ACCENT_DARK, "mdi:arrow-up"),
        CURRENT("Up to date", Theme.MUTED, "mdi:check");

        private final String caption;

        final Color color;

        private final Icon icon;

        State(String caption, Color color, String icon) {
            this.caption = caption;
            this.color = color;
            this.icon = Icons.of(icon, 14, color);
        }

        String label() {
            return I.translate(caption).get();
        }

        static State of(RepositoryStatus repository) {
            if (repository.error() != null) {
                return ERROR;
            }
            if (!"SAFE".equals(repository.state())) {
                return BUSY;
            }
            if (repository.branch().isEmpty()) {
                return DETACHED;
            }
            if (!repository.upstream()) {
                return NO_UPSTREAM;
            }
            if (repository.ahead() > 0 && repository.behind() > 0) {
                return DIVERGED;
            }
            if (!repository.clean()) {
                return DIRTY;
            }
            if (!repository.trackingKnown()) {
                return NOT_FETCHED;
            }
            if (repository.behind() > 0) {
                return BEHIND;
            }
            return repository.ahead() > 0 ? AHEAD : CURRENT;
        }
    }
}
