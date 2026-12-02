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

import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.KeyboardFocusManager;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.RowFilter;
import javax.swing.RowSorter;
import javax.swing.SortOrder;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableRowSorter;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.ui.FlatLineBorder;

import freja.action.ActionCategory;
import freja.action.ActionId;
import freja.action.ActionPresentation;
import freja.action.ActionSurface;
import freja.setting.ShortcutSettings;
import kiss.Disposable;
import kiss.I;
import kiss.Variable;
import laevatain.ARXTextBinding;
import laevatain.component.ARXButton;
import laevatain.component.ARXComboBox;
import laevatain.component.ARXLabel;
import laevatain.component.ARXScrollPane;
import laevatain.component.ARXSearchField;
import laevatain.component.ARXTable;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import net.miginfocom.swing.MigLayout;

/** The searchable list of keyboard shortcuts in Settings. */
final class ShortcutPanel extends JPanel {

    private enum Area {
        ALL("All areas"), APPLICATION("Application"), FILE_MANAGER("File manager"), LIBRARY("Photo library"), VIEWER("Full-screen viewer");

        private final String label;

        Area(String label) {
            this.label = label;
        }

        static Area of(ActionId action) {
            return switch (action.surface()) {
            case APPLICATION -> action.category() == ActionCategory.LIBRARY ? LIBRARY : APPLICATION;
            case FILE_MANAGER -> FILE_MANAGER;
            case LIBRARY, LIBRARY_FOLDER_LIST, LIBRARY_TAG_MANAGER, LIBRARY_INSPECTOR -> LIBRARY;
            case VIEWER -> VIEWER;
            };
        }
    }

    private enum AssignmentFilter {
        ALL("All assignments"), ASSIGNED("Assigned"), UNASSIGNED("Unassigned"), CUSTOMIZED("Customized");

        private final String label;

        AssignmentFilter(String label) {
            this.label = label;
        }

        boolean matches(ShortcutRow row) {
            return switch (this) {
            case ALL -> true;
            case ASSIGNED -> !row.keys().isEmpty();
            case UNASSIGNED -> row.keys().isEmpty();
            case CUSTOMIZED -> row.customized();
            };
        }
    }

    private final Map<String, Variable<String>> captions = new LinkedHashMap<>();

    private final List<Disposable> subscriptions = new ArrayList<>();

    private final Timer refresh = new Timer(40, event -> reload());

    private final ARXSearchField search = new ARXSearchField(I.translate("Search actions or keys"), null);

    private final ARXComboBox<String> area = new ARXComboBox<>();

    private final ARXComboBox<String> assignment = new ARXComboBox<>();

    private final ShortcutModel model = new ShortcutModel();

    private final JTable table = new ARXTable(model) {
        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return new Dimension(490, 6 * getRowHeight());
        }
    };

    private final TableRowSorter<ShortcutModel> sorter = new TableRowSorter<>(model);

    private final CardLayout resultLayout = new CardLayout();

    private final JPanel results = new JPanel(resultLayout);

    private final ARXLabel count = new ARXLabel().color(Theme.MUTED);

    private final Variable<String> countPattern = I.translate("{0} of {1} actions", "{0}", "{1}");

    private final ARXButton edit = button("Edit shortcuts…", Icons.pencil(14, Theme.ACCENT), ARXButton.Variant.TINTED, this::edit);

    private final ARXButton restore = button("Restore all defaults…", null, ARXButton.Variant.SECONDARY, this::restoreAll);

    ShortcutPanel() {
        super(new MigLayout("insets 0, gap 0, fillx, flowy", "[grow,fill]"));
        setBackground(Theme.SURFACE);
        refresh.setRepeats(false);
        add(toolbar(), "growx");
        add(results, "growx");
        configureTable();
        results.add(new ARXScrollPane(table).background(Theme.SURFACE), "table");
        results.add(emptyResults(), "empty");

        JPanel footer = new JPanel(new MigLayout("insets 10 14, gap 8", "[grow,fill][][]"));
        footer.setOpaque(false);
        footer.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER));
        footer.add(count);
        footer.add(restore);
        footer.add(edit);
        add(footer, "growx");
        reload();
    }

    @Override
    public void updateUI() {
        super.updateUI();
        setBorder(new FlatLineBorder(new Insets(1, 1, 1, 1), Theme.BORDER, 1, 8));
    }

    @Override
    public void addNotify() {
        super.addNotify();
        for (Variable<String> caption : captions.values()) {
            subscriptions.add(ARXTextBinding.onEDT(caption, value -> refresh.restart()));
        }
        subscriptions.add(ARXTextBinding.onEDT(countPattern, value -> updateCount()));
        subscriptions.add(ARXTextBinding.onChange(ShortcutSettings.get().bindings, value -> reload()));
    }

    @Override
    public void removeNotify() {
        subscriptions.forEach(Disposable::dispose);
        subscriptions.clear();
        refresh.stop();
        super.removeNotify();
    }

    private JPanel toolbar() {
        JPanel toolbar = new JPanel(new MigLayout("insets 12 14, fillx, gap 8", "[grow,fill][][]"));
        toolbar.setOpaque(false);
        area.setSources(Arrays.stream(Area.values()).map(value -> value.label).toList());
        assignment.setSources(Arrays.stream(AssignmentFilter.values()).map(value -> value.label).toList());
        search.getAccessibleContext().setAccessibleName(I.translate("Search actions or keys").get());
        area.getAccessibleContext().setAccessibleName(I.translate("Area").get());
        assignment.getAccessibleContext().setAccessibleName(I.translate("Assignment filter").get());
        search.onTextChanged(this::filter);
        search.addActionListener(event -> {
            filter();
            if (table.getRowCount() != 0) {
                table.requestFocusInWindow();
            }
        });
        area.addActionListener(event -> filter());
        assignment.addActionListener(event -> filter());
        toolbar.add(search, "wmin 132");
        toolbar.add(area, "wmax 182");
        toolbar.add(assignment, "wmax 145");
        return toolbar;
    }

    private JPanel emptyResults() {
        JPanel empty = new JPanel(new MigLayout("fill, wrap, insets 14, gap 0 8, align center center"));
        empty.setOpaque(false);
        empty.add(new ARXLabel(Icons.search(23, Theme.FAINT)), "center");
        empty.add(new ARXLabel(I.translate("No shortcuts match your filters")).color(Theme.MUTED), "center");
        empty.add(button("Clear filters", null, ARXButton.Variant.SECONDARY, () -> {
            search.setText("");
            area.setSelectedIndex(0);
            assignment.setSelectedIndex(0);
            filter();
            search.requestFocusInWindow();
        }), "center, gaptop 3");
        return empty;
    }

    private void configureTable() {
        table.setRowSorter(sorter);
        sorter.setSortsOnUpdates(true);
        sorter.setSortable(1, false);
        sorter.setSortKeys(List.of(new RowSorter.SortKey(0, SortOrder.ASCENDING)));
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setFillsViewportHeight(true);
        table.setShowGrid(false);
        table.setShowHorizontalLines(true);
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setBackground(Theme.SURFACE);
        JTableHeader header = table.getTableHeader();
        header.setReorderingAllowed(false);
        header.putClientProperty(FlatClientProperties.STYLE, "height: 29; cellMargins: 0,14,0,14; sortIconPosition: right");
        header.setForeground(Theme.MUTED);
        if (header.getDefaultRenderer() instanceof JLabel label) {
            label.setHorizontalAlignment(SwingConstants.LEADING);
        }
        table.getColumnModel().getColumn(0).setPreferredWidth(280);
        table.getColumnModel().getColumn(1).setPreferredWidth(220);
        table.getColumnModel().getColumn(0).setCellRenderer(new ActionCell());
        ShortcutKeyCaps keys = new ShortcutKeyCaps();
        Variable<String> unassigned = captions.computeIfAbsent("Unassigned", I::translate);
        table.getColumnModel().getColumn(1).setCellRenderer((owner, value, selected, focused, row, column) -> {
            ShortcutRow entry = rowAt(row);
            keys.setFont(owner.getFont().deriveFont(Font.PLAIN, Math.max(10f, owner.getFont().getSize2D() - 1)));
            keys.display(entry.keys(), unassigned.get(), selected ? Theme.ACCENT_SOFT : Theme.SURFACE);
            return keys;
        });
        table.addPropertyChangeListener("font", event -> sizeRows());
        sizeRows();
        table.getSelectionModel().addListSelectionListener(event -> edit.setEnabled(selectedAction() != null));
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(event) && table.rowAtPoint(event.getPoint()) >= 0) {
                    edit();
                }
            }
        });
        bind(table, WHEN_FOCUSED, KeyEvent.VK_ENTER, "editShortcut", this::edit);
        bind(table, WHEN_FOCUSED, KeyEvent.VK_F2, "editShortcut", this::edit);
        table.setFocusTraversalKeys(KeyboardFocusManager.FORWARD_TRAVERSAL_KEYS, null);
        table.setFocusTraversalKeys(KeyboardFocusManager.BACKWARD_TRAVERSAL_KEYS, null);
    }

    private void sizeRows() {
        table.setRowHeight(Math.max(42, 2 * table.getFontMetrics(table.getFont()).getHeight() + 8));
        revalidate();
    }

    private void reload() {
        ActionId selected = selectedAction();
        Map<ActionId, List<KeyStroke>> bindings = ShortcutSettings.snapshot();
        model.setRows(Arrays.stream(ActionId.values()).map(action -> ShortcutRow.of(action, caption(action.label()),
                caption(scopeName(action.surface())), caption(action.category().label()), bindings.get(action))).toList());
        table.getColumnModel().getColumn(0).setHeaderValue(caption("Action"));
        table.getColumnModel().getColumn(1).setHeaderValue(caption("Shortcut"));
        table.getTableHeader().repaint();
        restore.setEnabled(model.rows.stream().anyMatch(ShortcutRow::customized));
        select(selected);
        updateResults();
    }

    private void filter() {
        ActionId selected = selectedAction();
        String[] words = normalize(search.query()).split("\\s+");
        Area wanted = Area.values()[Math.max(0, area.getSelectedIndex())];
        AssignmentFilter state = AssignmentFilter.values()[Math.max(0, assignment.getSelectedIndex())];
        sorter.setRowFilter(new RowFilter<>() {
            @Override
            public boolean include(Entry<? extends ShortcutModel, ? extends Integer> entry) {
                ShortcutRow row = model.rows.get(entry.getIdentifier());
                return (wanted == Area.ALL || wanted == Area.of(row.action())) && state.matches(row)
                        && Arrays.stream(words).allMatch(row.searchText()::contains);
            }
        });
        select(selected);
        updateResults();
    }

    private void updateResults() {
        resultLayout.show(results, table.getRowCount() == 0 ? "empty" : "table");
        updateCount();
        edit.setEnabled(selectedAction() != null);
    }

    private void updateCount() {
        count.setText(countPattern.get().replace("{0}", Integer.toString(table.getRowCount()))
                .replace("{1}", Integer.toString(model.getRowCount())));
    }

    private ShortcutRow rowAt(int viewIndex) {
        return model.rows.get(table.convertRowIndexToModel(viewIndex));
    }

    private ActionId selectedAction() {
        int index = table.getSelectedRow();
        return index < 0 || index >= table.getRowCount() ? null : rowAt(index).action();
    }

    private void select(ActionId action) {
        if (table.getRowCount() == 0) {
            return;
        }
        int row = action == null ? -1 : table.convertRowIndexToView(action.ordinal());
        int selected = Math.max(0, row);
        table.setRowSelectionInterval(selected, selected);
        table.scrollRectToVisible(table.getCellRect(selected, 0, true));
    }

    private void edit() {
        ActionId action = selectedAction();
        if (action != null) {
            new ShortcutEditor(SwingUtilities.getWindowAncestor(this), action).setVisible(true);
        }
    }

    void focusSearch() {
        search.reveal();
    }

    private void restoreAll() {
        String reset = I.translate("Restore defaults").get();
        String cancel = I.translate("Cancel").get();
        int choice = JOptionPane.showOptionDialog(this, I.translate("Restore the default shortcuts for every action?").get(),
                I.translate("Keyboard shortcuts").get(), JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE,
                null, new String[] {reset, cancel}, cancel);
        if (choice == JOptionPane.OK_OPTION) {
            ShortcutSettings.resetAll();
        }
    }

    private String caption(String source) {
        return captions.computeIfAbsent(source, I::translate).get();
    }

    static String scopeName(ActionSurface surface) {
        return switch (surface) {
        case APPLICATION -> "Application";
        case FILE_MANAGER -> "File manager";
        case LIBRARY -> "Photo grid";
        case LIBRARY_FOLDER_LIST -> "Library folders";
        case LIBRARY_TAG_MANAGER -> "Tag manager";
        case LIBRARY_INSPECTOR -> "Photo inspector";
        case VIEWER -> "Full-screen viewer";
        };
    }

    static ARXButton button(String title, Icon icon, ARXButton.Variant variant, Runnable run) {
        return new ARXButton(I.translate(title), icon, variant, run).focusable(true);
    }

    static void bind(JComponent component, int condition, int key, String name, Runnable run) {
        component.getInputMap(condition).put(KeyStroke.getKeyStroke(key, 0), name);
        component.getActionMap().put(name, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                run.run();
            }
        });
    }

    private static String normalize(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).strip().replaceAll("\\s*\\+\\s*", "+");
    }

    private record ShortcutRow(ActionId action, String title, String scope, List<String> keys, boolean customized, String searchText) {
        static ShortcutRow of(ActionId action, String title, String scope, String category, List<KeyStroke> shortcuts) {
            List<String> keys = shortcuts.stream().map(ActionPresentation::keyText).toList();
            String keyText = String.join(" ", keys);
            String terms = String.join(" ", title, action.label(), scope, scopeName(action.surface()), category,
                    action.category().label(), keyText, keyText.replace('+', ' '));
            return new ShortcutRow(action, title, scope, keys, !shortcuts.equals(action.defaultShortcuts()), normalize(terms));
        }
    }

    private static final class ShortcutModel extends AbstractTableModel {
        private List<ShortcutRow> rows = List.of();

        void setRows(List<ShortcutRow> rows) {
            boolean first = this.rows.isEmpty();
            this.rows = rows;
            if (first) {
                fireTableDataChanged();
            } else {
                fireTableRowsUpdated(0, rows.size() - 1);
            }
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return 2;
        }

        @Override
        public String getValueAt(int row, int column) {
            ShortcutRow item = rows.get(row);
            return column == 0 ? item.title() : String.join(" / ", item.keys());
        }
    }

    private final class ActionCell extends JPanel implements TableCellRenderer {
        private final JLabel title = new JLabel();
        private final JLabel scope = new JLabel();

        ActionCell() {
            super(new GridLayout(2, 1));
            setBorder(BorderFactory.createEmptyBorder(3, 14, 3, 8));
            title.setForeground(Theme.TEXT);
            scope.setForeground(Theme.MUTED);
            add(title);
            add(scope);
        }

        @Override
        public Component getTableCellRendererComponent(JTable owner, Object value, boolean selected, boolean focused, int row, int column) {
            ShortcutRow entry = rowAt(row);
            Font font = owner.getFont();
            title.setFont(font);
            scope.setFont(font.deriveFont(Font.PLAIN, Math.max(9f, font.getSize2D() - 2)));
            title.setText(entry.title());
            scope.setText(entry.scope());
            setToolTipText(entry.title() + " · " + entry.scope());
            getAccessibleContext().setAccessibleName(entry.title() + " · " + entry.scope());
            setBackground(selected ? Theme.ACCENT_SOFT : Theme.SURFACE);
            return this;
        }
    }
}
