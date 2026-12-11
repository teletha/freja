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
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;

import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.SwingWorker;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.diff.DiffFormatter;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;

import freja.sync.GitSyncService;
import kiss.I;
import laevatain.component.ARXButton;
import laevatain.component.ARXComboBox;
import laevatain.component.ARXLabel;
import laevatain.component.ARXPanel;
import laevatain.component.ARXScrollPane;
import laevatain.component.ARXSearchField;
import laevatain.component.ARXTextArea;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import net.miginfocom.swing.MigLayout;

/** A GitTree-style commit graph with the working tree, stashes and every ref in one view. */
final class GitGraphPanel extends JPanel {

    /** Fixed lane colours stay recognisable in every theme. */
    private static final Color[] LANES = {
            new Color(0x4C8BF5), new Color(0x35C4A0), new Color(0xF2A23B),
            new Color(0xC471E8), new Color(0x7EC850), new Color(0xE86A6A)
    };

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm")
            .withZone(ZoneId.systemDefault());

    private static final int ROW = 30;

    private static final int LANE_WIDTH = 24;

    private static final int REF_WIDTH = 190;

    /** A large docs commit can produce a multi-megabyte patch; keep the graph responsive. */
    private static final int PATCH_LIMIT = 200_000;

    /** One row of the graph, including the synthetic working-tree and stash rows. */
    record Entry(String id, String shortId, String message, String meta, List<String> parents, List<String> refs,
            List<String> files, String patch, int lane, boolean wip, boolean stash) {
    }

    private final ARXComboBox<String> chooser = new ARXComboBox<>();

    private final ARXButton refresh = new ARXButton((String) null, Icons.refresh(), ARXButton.Variant.SECONDARY,
            this::reload).focusable(true);

    private final ARXSearchField search = new ARXSearchField(I.translate("Search commits"), null);

    private final GraphCanvas canvas = new GraphCanvas();

    private final ARXLabel detailTitle = new ARXLabel().font(Theme.font(Font.BOLD, 15)).color(Theme.TEXT);

    private final ARXLabel detailMeta = new ARXLabel().font(Theme.font(Font.PLAIN, 12)).color(Theme.MUTED);

    private final ARXTextArea files = new ARXTextArea(4, 42).wrapWords();

    private final ARXTextArea patch = new ARXTextArea(14, 90);

    private final List<Path> repositories = new ArrayList<>();

    private List<Entry> allEntries = List.of();

    private List<Entry> visible = List.of();

    private Entry selected;

    private Path current;

    private String configured;

    private boolean showing;

    private SwingWorker<List<Path>, Void> discovery;

    private SwingWorker<List<Entry>, Void> loader;

    GitGraphPanel() {
        setLayout(new BorderLayout(0, 12));
        setOpaque(false);
        setBorder(javax.swing.BorderFactory.createEmptyBorder(16, 20, 16, 20));
        setBackground(Theme.BACKGROUND);

        refresh.setToolTipText(I.translate("Reload"));
        refresh.getAccessibleContext().setAccessibleName(I.translate("Reload").get());
        search.getAccessibleContext().setAccessibleName(I.translate("Search commits").get());
        search.onTextChanged(this::applyFilter);
        chooser.getAccessibleContext().setAccessibleName(I.translate("Repositories").get());
        chooser.addActionListener(event -> {
            int index = chooser.getSelectedIndex();
            if (index >= 0 && index < repositories.size()) {
                load(repositories.get(index));
            }
        });
        files.setEditable(false);
        files.setCaretPosition(0);
        patch.setEditable(false);
        patch.setCaretPosition(0);
        patch.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));

        JPanel toolbar = new ARXPanel(new MigLayout("insets 0, gap 8 6, fillx", "[grow,fill][]")).opaque(false);
        toolbar.add(chooser, "wmin 0");
        toolbar.add(refresh);
        toolbar.add(search, "growx, wmin 0, span 2");

        JPanel detail = new ARXPanel(new MigLayout("insets 14, gap 8 0, wrap, fillx", "[grow,fill]"))
                .background(Theme.SURFACE).border(javax.swing.BorderFactory.createLineBorder(Theme.BORDER));
        detail.add(detailTitle, "wmin 0");
        detail.add(detailMeta, "wmin 0, gapbottom 8");
        detail.add(new ARXLabel(I.translate("Files")).font(Theme.font(Font.PLAIN, 12)).color(Theme.MUTED), "wmin 0");
        detail.add(new ARXScrollPane(files).border(javax.swing.BorderFactory.createLineBorder(Theme.BORDER)),
                "growx, wmin 0, gapbottom 8");
        detail.add(new ARXLabel(I.translate("Diff")).font(Theme.font(Font.PLAIN, 12)).color(Theme.MUTED), "wmin 0");
        detail.add(new ARXScrollPane(patch).border(javax.swing.BorderFactory.createLineBorder(Theme.BORDER)),
                "growx, wmin 0, growy");

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,
                new ARXScrollPane(canvas).background(Theme.SURFACE), new ARXScrollPane(detail).background(Theme.SURFACE));
        split.setDividerLocation(0.55);
        split.setResizeWeight(0.55);
        split.setBorder(null);
        split.setDividerSize(5);
        split.setContinuousLayout(true);
        add(toolbar, BorderLayout.NORTH);
        add(split, BorderLayout.CENTER);
        showDetail(null);
    }

    /** Re-reads the configured root and rebuilds the repository picker. */
    void refresh(String directory) {
        configured = directory;
        discover();
    }

    void showInitialState(String directory) {
        configured = directory;
        discover();
    }

    /** Loads the graph only once the tab is actually opened. */
    void onShown() {
        showing = true;
        if (current == null && !repositories.isEmpty()) {
            chooser.setSelectedIndex(0);
        }
    }

    private void reload() {
        discover();
    }

    private void discover() {
        if (discovery != null) {
            discovery.cancel(true);
        }
        String root = configured;
        discovery = new SwingWorker<>() {
            @Override
            protected List<Path> doInBackground() throws Exception {
                if (root == null || root.isBlank()) {
                    return List.of();
                }
                try {
                    return GitSyncService.scan(Path.of(root).toAbsolutePath().normalize()).stream()
                            .map(status -> status.path()).toList();
                } catch (InvalidPathException error) {
                    return List.of();
                }
            }

            @Override
            protected void done() {
                if (discovery != this) {
                    return;
                }
                discovery = null;
                try {
                    repositories.clear();
                    repositories.addAll(get());
                    chooser.removeAllItems();
                    for (Path repository : repositories) {
                        Path name = repository.getFileName();
                        chooser.addItem((name == null ? repository.toString() : name.toString()) + " — " + repository);
                    }
                    if (repositories.isEmpty()) {
                        allEntries = List.of();
                        visible = List.of();
                        canvas.setEntries(visible);
                        showDetail(null);
                    } else if (showing || current != null) {
                        int index = repositories.indexOf(current);
                        chooser.setSelectedIndex(Math.max(0, index));
                    }
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException error) {
                    I.warn("freja", error.getCause());
                }
            }
        };
        discovery.execute();
    }

    private void load(Path repository) {
        if (loader != null) {
            loader.cancel(true);
        }
        current = repository;
        loader = new SwingWorker<>() {
            private List<Entry> loaded = List.of();

            @Override
            protected List<Entry> doInBackground() throws Exception {
                loaded = read(repository);
                return loaded;
            }

            @Override
            protected void done() {
                if (loader != this) {
                    return;
                }
                loader = null;
                try {
                    get();
                    allEntries = loaded;
                    applyFilter();
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException error) {
                    I.warn("freja", error.getCause());
                }
            }
        };
        loader.execute();
    }

    private static List<Entry> read(Path directory) throws Exception {
        try (Git git = Git.open(directory.toFile())) {
            Repository repository = git.getRepository();
            Map<String, List<String>> refs = new LinkedHashMap<>();
            String branch = repository.getBranch();
            for (Ref ref : repository.getAllRefs().values()) {
                ObjectId id = ref.getPeeledObjectId() == null ? ref.getObjectId() : ref.getPeeledObjectId();
                if (id == null) {
                    continue;
                }
                String name = Repository.shortenRefName(ref.getName());
                if (name.equals(branch) || name.equals("HEAD")) {
                    continue;
                }
                refs.computeIfAbsent(id.name(), key -> new ArrayList<>()).add(name);
            }
            if (branch != null && !branch.isBlank()) {
                ObjectId head = repository.resolve(Constants.HEAD);
                if (head != null) {
                    refs.computeIfAbsent(head.name(), key -> new ArrayList<>()).add("* " + branch);
                }
            }

            List<Entry> rows = new ArrayList<>();
            var status = git.status().call();
            Set<String> dirty = new java.util.TreeSet<>();
            dirty.addAll(status.getUncommittedChanges());
            dirty.addAll(status.getUntracked());
            rows.add(new Entry("wip", "", I.translate("Working tree changes").get(),
                    dirty.isEmpty() ? I.translate("Clean").get()
                            : I.translate("{0} modified · {1} untracked", status.getUncommittedChanges().size(),
                                    status.getUntracked().size()).get(),
                    List.of(), List.of("WIP"), List.copyOf(dirty), "", 0, true, false));

            int stashIndex = 0;
            for (RevCommit stash : git.stashList().call()) {
                rows.add(commitEntry(repository, stash, "stash@{" + stashIndex++ + "}", refs, List.of(), 0, false, true));
            }

            Map<String, Integer> lanes = new HashMap<>();
            int nextLane = 0;
            Iterable<RevCommit> log;
            try {
                log = git.log().all().setMaxCount(400).call();
            } catch (org.eclipse.jgit.api.errors.NoHeadException error) {
                log = List.of();
            }
            for (RevCommit commit : log) {
                Integer assigned = lanes.get(commit.name());
                int lane;
                if (assigned == null) {
                    lane = nextLane++;
                    lanes.put(commit.name(), lane);
                } else {
                    lane = assigned;
                }
                List<String> parents = new ArrayList<>();
                for (int i = 0; i < commit.getParentCount(); i++) {
                    String parent = commit.getParent(i).name();
                    parents.add(parent);
                    if (i == 0) {
                        lanes.putIfAbsent(parent, lane);
                    } else {
                        lanes.putIfAbsent(parent, nextLane++);
                    }
                }
                rows.add(commitEntry(repository, commit, null, refs, parents, lane, false, false));
            }
            return rows;
        }
    }

    private static Entry commitEntry(Repository repository, RevCommit commit, String extraRef,
            Map<String, List<String>> refs, List<String> parents, int lane, boolean wip, boolean stash) {
        List<String> labels = new ArrayList<>(refs.getOrDefault(commit.name(), List.of()));
        if (extraRef != null) {
            labels.add(0, extraRef);
        }
        String message = commit.getShortMessage();
        Instant when = Instant.ofEpochSecond(commit.getCommitTime());
        String meta = commit.getAuthorIdent().getName() + " · " + TIME.format(when);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        List<String> paths = new ArrayList<>();
        if (commit.getParentCount() == 0) {
            try (org.eclipse.jgit.treewalk.TreeWalk walk = new org.eclipse.jgit.treewalk.TreeWalk(repository)) {
                walk.addTree(commit.getTree());
                walk.setRecursive(true);
                while (walk.next()) {
                    paths.add(walk.getPathString());
                }
            } catch (Exception error) {
                I.warn("freja", error);
            }
        } else {
            try (DiffFormatter formatter = new DiffFormatter(output)) {
                formatter.setRepository(repository);
                formatter.format(commit.getParent(0).getTree(), commit.getTree());
            } catch (Exception error) {
                I.warn("freja", error);
            }
            paths.addAll(readPaths(output.toString(StandardCharsets.UTF_8)));
        }
        return new Entry(commit.name(), commit.name().substring(0, 7), message, meta, List.copyOf(parents),
                List.copyOf(labels), List.copyOf(paths), limit(output.toString(StandardCharsets.UTF_8)), lane, wip, stash);
    }

    private static List<String> readPaths(String patch) {
        List<String> paths = new ArrayList<>();
        for (String line : patch.split("\\R")) {
            if (line.startsWith("+++ b/")) {
                paths.add(line.substring(6));
            } else if (line.startsWith("--- a/") && !paths.contains(line.substring(6))) {
                paths.add(0, line.substring(6));
            }
            if (paths.size() >= 200) {
                break;
            }
        }
        return paths;
    }

    private static String limit(String patch) {
        return patch.length() <= PATCH_LIMIT ? patch
                : patch.substring(0, PATCH_LIMIT) + "\n… (" + (patch.length() - PATCH_LIMIT) + " chars omitted)";
    }

    private void applyFilter() {
        String query = search.query() == null ? "" : search.query().toLowerCase(Locale.ROOT);
        List<Entry> filtered = new ArrayList<>();
        for (Entry entry : allEntries) {
            if (query.isEmpty() || entry.message().toLowerCase(Locale.ROOT).contains(query)
                    || entry.shortId().contains(query) || entry.meta().toLowerCase(Locale.ROOT).contains(query)
                    || entry.refs().stream().anyMatch(ref -> ref.toLowerCase(Locale.ROOT).contains(query))) {
                filtered.add(entry);
            }
        }
        visible = filtered;
        canvas.setEntries(visible);
        if (!visible.contains(selected)) {
            selected = visible.isEmpty() ? null : visible.getFirst();
        }
        showDetail(selected);
    }

    private void showDetail(Entry entry) {
        selected = entry;
        if (entry == null) {
            detailTitle.setText(I.translate("Select a commit to see its details.").get());
            detailMeta.setText("");
            files.setText("");
            patch.setText("");
            canvas.repaint();
            return;
        }
        detailTitle.setText(entry.message());
        detailMeta.setText(entry.shortId().isEmpty() ? entry.meta() : entry.shortId() + " · " + entry.meta());
        files.setText(String.join("\n", entry.files()));
        patch.setText(entry.patch());
        patch.setCaretPosition(0);
        canvas.repaint();
    }

    private final class GraphCanvas extends JPanel {

        private List<Entry> rows = List.of();

        GraphCanvas() {
            setBackground(Theme.SURFACE);
            setBorder(javax.swing.BorderFactory.createLineBorder(Theme.BORDER));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent event) {
                    int row = (event.getY() - 10) / ROW;
                    if (row >= 0 && row < rows.size()) {
                        showDetail(rows.get(row));
                    }
                }
            });
        }

        void setEntries(List<Entry> value) {
            rows = value;
            revalidate();
            repaint();
        }

        @Override
        public java.awt.Dimension getPreferredSize() {
            return new java.awt.Dimension(Math.max(560, getWidth()), 10 + rows.size() * ROW + 10);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                FontMetrics metrics = g.getFontMetrics(Theme.font(Font.PLAIN, 12));
                for (int i = 0; i < rows.size(); i++) {
                    Entry entry = rows.get(i);
                    int center = 10 + i * ROW + ROW / 2;
                    if (entry == selected) {
                        g.setColor(Theme.ACCENT_SOFT);
                        g.fillRect(0, center - ROW / 2, getWidth(), ROW);
                    }
                    int x = REF_WIDTH + entry.lane() * LANE_WIDTH + LANE_WIDTH / 2;
                    for (String parent : entry.parents()) {
                        for (int j = i + 1; j < rows.size(); j++) {
                            if (!rows.get(j).id().equals(parent)) {
                                continue;
                            }
                            int px = REF_WIDTH + rows.get(j).lane() * LANE_WIDTH + LANE_WIDTH / 2;
                            int py = 10 + j * ROW + ROW / 2;
                            g.setColor(laneColor(entry.lane()));
                            g.drawLine(x, center, px, py);
                            break;
                        }
                    }
                    int dot = entry.wip() ? 10 : entry.stash() ? 7 : 9;
                    g.setColor(laneColor(entry.lane()));
                    if (entry.wip()) {
                        g.drawOval(x - dot / 2, center - dot / 2, dot, dot);
                    } else {
                        g.fillOval(x - dot / 2, center - dot / 2, dot, dot);
                    }
                    int labelX = 8;
                    for (String ref : entry.refs()) {
                        int width = metrics.stringWidth(ref) + 10;
                        g.setColor(ref.startsWith("* ") ? Theme.DANGER : ref.contains("/") ? Theme.MUTED : Theme.GOLD);
                        g.fillRoundRect(labelX, center - 9, width, 18, 8, 8);
                        g.setColor(Theme.BACKGROUND);
                        g.drawString(ref, labelX + 5, center + 4);
                        labelX += width + 4;
                    }
                    g.setColor(Theme.TEXT);
                    g.setFont(Theme.font(Font.PLAIN, 12));
                    g.drawString(entry.message(), REF_WIDTH + 6 * LANE_WIDTH + 12, center + 4);
                    g.setColor(Theme.MUTED);
                    if (!entry.shortId().isEmpty()) {
                        g.drawString(entry.shortId(), getWidth() - 70, center + 4);
                    }
                }
            } finally {
                g.dispose();
            }
        }

        private Color laneColor(int lane) {
            return LANES[Math.abs(lane) % LANES.length];
        }
    }
}
