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
import java.awt.Component;
import java.awt.Font;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.ExecutionException;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableRowSorter;

import freja.setting.GitSyncSettings;
import freja.sync.GitSyncLog;
import freja.sync.GitSyncService;
import freja.sync.GitSyncService.Report;
import freja.sync.GitSyncService.Result;
import freja.sync.ui.GitRepositoriesPanel.Activity;
import kiss.I;
import kiss.Variable;
import laevatain.ARXTextBinding;
import laevatain.component.ARXButton;
import laevatain.component.ARXLabel;
import laevatain.component.ARXPanel;
import laevatain.component.ARXScrollPane;
import laevatain.component.ARXTable;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import net.miginfocom.swing.MigLayout;

/** The Git management activity: repository workspace and sync history. */
public final class GitManagementPanel extends JPanel {

    private static final int INITIAL_REFRESH_DELAY_MS = 60_000;

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm").withZone(ZoneId.systemDefault());

    private final JTabbedPane views = new JTabbedPane();

    private final GitRepositoriesPanel repositories;

    private final GitGraphPanel graph = new GitGraphPanel();

    private final DefaultListModel<Report> history = new DefaultListModel<>();

    private final JList<Report> runs = new JList<>(history);

    private final ResultModel results = new ResultModel();

    private final ARXLabel runSummary = new ARXLabel().font(Theme.font(Font.PLAIN, 12)).color(Theme.MUTED);

    private final JPanel historyPane = historyPane();

    private final ARXLabel root = new ARXLabel().font(Theme.font(Font.PLAIN, 12)).color(Theme.MUTED);

    private final ARXLabel activity = new ARXLabel().font(Theme.font(Font.PLAIN, 12)).color(Theme.MUTED);

    private final ARXButton sync = new ARXButton(I.translate("Sync all"), null,
            ARXButton.Variant.TINTED, this::syncAll).focusable(true);

    private final Timer initialRefresh = new Timer(INITIAL_REFRESH_DELAY_MS, event -> refresh());

    private SwingWorker<List<Report>, Void> historyRead;

    private String requestedDirectory;

    private boolean opened;

    private Report latest;

    private Activity repositoryActivity;

    public GitManagementPanel(Runnable openSettings) {
        setLayout(new BorderLayout(0, 14));
        setBorder(BorderFactory.createEmptyBorder(18, 22, 16, 22));
        setBackground(Theme.BACKGROUND);
        repositories = new GitRepositoriesPanel(openSettings, this::showActivity);

        add(toolbar(), BorderLayout.NORTH);
        views.setBackground(Theme.BACKGROUND);
        views.setFont(Theme.font(Font.BOLD, 13));
        addTab("Repositories", repositories);
        addTab("Graph", graph);
        addTab("History", historyPane);
        views.addChangeListener(event -> {
            if (views.getSelectedComponent() == graph) {
                graph.onShown();
            }
        });
        add(views, BorderLayout.CENTER);
        initialRefresh.setRepeats(false);

        showInitialState(configuredDirectory());
        runSummary.setText(I.translate("Waiting for the initial load…").get());

        GitSyncService.addListener(new GitSyncService.Listener() {
            @Override
            public void syncStarted() {
                if (repositoryActivity != null && !repositoryActivity.running()) {
                    repositoryActivity = null;
                }
                updateToolbar();
                repositories.updateSelection();
            }

            @Override
            public void syncFinished(Report report) {
                latest = report;
                if (requestedDirectory == null) {
                    updateToolbar();
                } else {
                    refresh();
                }
            }
        });
    }

    private JPanel toolbar() {
        ARXLabel title = new ARXLabel(I.translate("Git management")).font(Theme.font(Font.BOLD, 23)).color(Theme.TEXT);
        root.setIcon(Icons.folder(14, Theme.MUTED));
        root.setIconTextGap(6);
        root.putClientProperty("html.disable", Boolean.TRUE);
        activity.putClientProperty("html.disable", Boolean.TRUE);
        ARXButton reload = new ARXButton((String) null, Icons.refresh(), ARXButton.Variant.SECONDARY, this::refresh)
                .focusable(true);
        reload.setToolTipText(I.translate("Reload"));
        reload.getAccessibleContext().setAccessibleName(I.translate("Reload").get());
        sync.setToolTipText(I.translate("Run a synchronization immediately."));

        JPanel toolbar = new ARXPanel(new MigLayout("insets 0, gap 6 4, wrap 3, fillx", "[grow,fill][][]")).opaque(false);
        toolbar.add(title, "wmin 0");
        toolbar.add(reload);
        toolbar.add(sync);
        toolbar.add(root, "wmin 0");
        toolbar.add(activity, "span 2, alignx right, wmin 0, wmax 420");
        return toolbar;
    }

    private void addTab(String source, JPanel pane) {
        Variable<String> caption = I.translate(source);
        int index = views.getTabCount();
        views.addTab(caption.get(), pane);
        ARXTextBinding.onEDT(caption, text -> views.setTitleAt(index, text));
    }

    /** Opens the same history tab reached from the Git management settings. */
    public void showHistory() {
        views.setSelectedComponent(historyPane);
    }

    /** Prepares the repository list and history shortly after the application starts. */
    public void scheduleInitialRefresh() {
        if (requestedDirectory == null) {
            initialRefresh.start();
        }
    }

    public void cancelInitialRefresh() {
        initialRefresh.stop();
    }

    /** Reuses the initial load on the first visit and refreshes older results on later visits. */
    public void onShown() {
        String directory = configuredDirectory();
        if (requestedDirectory == null) {
            showInitialState(directory);
        } else if (!requestedDirectory.equals(directory) || (opened && historyRead == null && !repositories.isScanning())) {
            refresh();
        }
        opened = true;
    }

    /** Reloads the repository state and the structured log off the event dispatch thread. */
    public void refresh() {
        initialRefresh.stop();
        String directory = configuredDirectory();
        requestedDirectory = directory;
        showDirectory(directory);
        updateToolbar();
        repositories.refresh(directory);
        graph.refresh(directory);
        refreshHistory();
    }

    private static String configuredDirectory() {
        String configured = GitSyncSettings.get().root.get();
        return configured == null ? "" : configured.strip();
    }

    private void showInitialState(String directory) {
        showDirectory(directory);
        repositories.showInitialState(!directory.isEmpty());
        graph.showInitialState(directory);
        updateToolbar();
    }

    private void showDirectory(String directory) {
        root.setText(directory.isEmpty() ? I.translate("No repository folder selected.").get() : directory);
        root.setToolTipText(directory.isEmpty() ? null : directory);
    }

    private void syncAll() {
        GitSyncService.syncNow();
        updateToolbar();
        repositories.updateSelection();
    }

    private void showActivity(Activity operation) {
        repositoryActivity = operation;
        if (operation.running()) {
            updateToolbar();
        } else {
            refresh();
        }
    }

    private void updateToolbar() {
        boolean syncing = GitSyncService.isRunning();
        boolean working = repositoryActivity != null && repositoryActivity.running();
        String configured = GitSyncSettings.get().root.get();
        sync.setEnabled(!syncing && !working && configured != null && !configured.isBlank());

        activity.setForeground(Theme.MUTED);
        if (syncing) {
            activity.setText(I.translate("Syncing…").get());
            activity.setToolTipText(activity.getText());
        } else if (repositoryActivity != null) {
            activity.setText(repositoryActivity.text());
            activity.setToolTipText(repositoryActivity.detail());
            activity.setForeground(repositoryActivity.failed() ? Theme.DANGER : Theme.TEXT);
        } else if (latest != null) {
            activity.setText(I.translate("Last run: {0}", TIME.format(latest.startedAt())).get());
            activity.setToolTipText(summary(latest));
        } else {
            activity.setText(I.translate("Not run yet").get());
            activity.setToolTipText((String) null);
        }
    }

    private JPanel historyPane() {
        runs.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        runs.setBackground(Theme.SURFACE);
        runs.setCellRenderer(new RunRenderer());
        runs.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                showRun(runs.getSelectedValue());
            }
        });
        ARXScrollPane runScroll = new ARXScrollPane(runs).background(Theme.SURFACE)
                .border(BorderFactory.createLineBorder(Theme.BORDER));

        JTable table = new ARXTable(results);
        table.setFont(Theme.font(Font.PLAIN, 12));
        table.setBackground(Theme.SURFACE);
        table.setForeground(Theme.TEXT);
        table.setSelectionBackground(Theme.ACCENT_SOFT);
        table.setSelectionForeground(Theme.TEXT);
        table.setRowHeight(26);
        table.setShowGrid(false);
        table.setFillsViewportHeight(true);
        table.getTableHeader().setReorderingAllowed(false);
        table.setRowSorter(new TableRowSorter<>(results));
        table.getColumnModel().getColumn(0).setPreferredWidth(90);
        table.getColumnModel().getColumn(1).setPreferredWidth(240);
        table.getColumnModel().getColumn(2).setPreferredWidth(100);
        table.getColumnModel().getColumn(3).setPreferredWidth(55);
        table.getColumnModel().getColumn(4).setPreferredWidth(240);
        ARXScrollPane resultScroll = new ARXScrollPane(table).background(Theme.SURFACE)
                .border(BorderFactory.createLineBorder(Theme.BORDER));

        JPanel panel = new ARXPanel(new MigLayout("insets 12 0 0 0, gap 12 8, fill",
                "[200:270:340,fill][0:520,grow,fill]", "[][grow,fill]")).opaque(false);
        panel.add(runScroll, "spany 2, grow");
        panel.add(runSummary, "cell 1 0, wmin 0");
        panel.add(resultScroll, "cell 1 1, grow");
        return panel;
    }

    private void refreshHistory() {
        if (historyRead != null) {
            historyRead.cancel(true);
        }
        historyRead = new SwingWorker<>() {
            @Override
            protected List<Report> doInBackground() throws Exception {
                return GitSyncLog.get().read();
            }

            @Override
            protected void done() {
                if (historyRead != this) {
                    return;
                }
                historyRead = null;
                try {
                    List<Report> reports = get();
                    Report selected = runs.getSelectedIndex() > 0 ? runs.getSelectedValue() : null;
                    history.clear();
                    history.addAll(reports);
                    latest = reports.isEmpty() ? null : reports.getFirst();
                    if (latest != null) {
                        runs.setSelectedIndex(selected == null ? 0 : Math.max(0, reports.indexOf(selected)));
                    } else {
                        showRun(null);
                    }
                    updateToolbar();
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException error) {
                    history.clear();
                    results.setResults(List.of());
                    runSummary.setText(I.translate("Could not read the sync log.").get());
                }
            }
        };
        historyRead.execute();
    }

    private void showRun(Report report) {
        results.setResults(report == null ? List.of() : report.results());
        runSummary.setText(report == null ? I.translate("No synchronization history yet.").get() : summary(report));
    }

    private static String summary(Report report) {
        return I.translate("{0} updated, {1} up to date, {2} skipped, {3} failed", report.updated(), report.upToDate(),
                report.skipped(), report.failed()).get();
    }

    static String status(Result result) {
        return I.translate(switch (result.outcome()) {
        case UPDATED -> "Updated";
        case PUSHED -> "Pushed";
        case RESTORED -> "Restored to HEAD";
        case UP_TO_DATE -> "Up to date";
        case SKIPPED -> "Fetched only".equals(result.detail()) ? "Fetched" : "Skipped";
        case FAILED -> "Failed";
        }).get();
    }

    private static final class RunRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focused) {
            super.getListCellRendererComponent(list, value, index, selected, focused);
            setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
            setFont(Theme.font(Font.PLAIN, 12));
            if (value instanceof Report report) {
                setText(TIME.format(report.startedAt()) + "  ·  " + summary(report));
            }
            setBackground(selected ? Theme.ACCENT_SOFT : Theme.SURFACE);
            setForeground(Theme.TEXT);
            return this;
        }
    }

    private static final class ResultModel extends AbstractTableModel {

        private static final String[] COLUMNS = {"Status", "Repository", "Branch", "Behind", "Detail"};

        private List<Result> values = List.of();

        void setResults(List<Result> values) {
            this.values = values;
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return values.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return I.translate(COLUMNS[column]).get();
        }

        @Override
        public Object getValueAt(int row, int column) {
            Result result = values.get(row);
            return switch (column) {
            case 0 -> status(result);
            case 1 -> result.repository() == null ? "" : result.repository().toString();
            case 2 -> result.branch() == null ? "" : result.branch();
            case 3 -> result.behind() > 0 ? Integer.toString(result.behind()) : "";
            default -> result.detail() == null ? "" : result.detail();
            };
        }
    }
}
