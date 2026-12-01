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
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LayoutManager;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;

import laevatain.component.ARXButton;
import laevatain.component.ARXCheckBox;
import laevatain.component.ARXComboBox;
import laevatain.component.ARXDialog;
import laevatain.component.ARXLabel;
import laevatain.component.ARXList;
import laevatain.component.ARXMenu;
import laevatain.component.ARXMenuItem;
import laevatain.component.ARXMultiComboBox;
import laevatain.component.ARXPopup;
import laevatain.component.ARXRadioButtonMenuItem;
import laevatain.component.ARXScrollPane;
import laevatain.component.ARXSearchField;
import laevatain.component.ARXSpinner;
import laevatain.component.ARXTable;
import laevatain.component.ARXTextField;
import laevatain.component.ARXToast;
import laevatain.component.ARXToggle;
import laevatain.component.ARXWrapLabel;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import laevatain.util.ThemedColor;
import net.miginfocom.swing.MigLayout;

/**
 * A playground for the ARX widgets.
 * <p>
 * The page is a two-column grid of rounded cards, each grouping related controls under a short
 * title: buttons, inputs, switches, data views, typography and the popup. Everything reports what
 * it
 * did in the status bar at the bottom, so theme changes and interaction states can be checked
 * without opening a dialog.
 * </p>
 */
public final class ShowcasePanel extends JPanel {

    private final ARXLabel status = new ARXLabel("操作するとここに結果が表示されます");

    /** Every popup demo, so the animation switch can retarget all of them. */
    private final List<ARXPopup> popups = new ArrayList<>();

    public ShowcasePanel() {
        super(new BorderLayout());
        setBackground(Theme.BACKGROUND);

        add(header(), BorderLayout.NORTH);
        add(new ARXScrollPane(body()), BorderLayout.CENTER);
        add(statusBar(), BorderLayout.SOUTH);
    }

    // ------------------------------------------------------------------
    // page structure
    // ------------------------------------------------------------------

    private JComponent header() {
        JPanel header = new JPanel(new MigLayout("insets 24 28 8 28, gap 0 2", "[grow,fill]"));
        header.setOpaque(false);
        header.add(label("UI ショーケース", Theme.font(Font.BOLD, 22), Theme.TEXT), "wrap");
        header.add(label("ARX ウィジェットの見た目と操作をまとめて確認できます", Theme.font(Font.PLAIN, 12), Theme.MUTED));
        return header;
    }

    private JComponent body() {
        JPanel body = new ScrollBody(new MigLayout("insets 16 28 28 28, gap 16, fillx", "[33%,fill][33%,fill][33%,fill]"));
        body.setBackground(Theme.BACKGROUND);

        body.add(new Card("ボタン", "バリエーション・アイコン付き・無効状態", buttons()), "grow, aligny top");
        body.add(new Card("入力", "テキスト・検索・選択", inputs()), "grow, aligny top");
        body.add(new Card("スイッチ", "オン／オフの切り替え", switches()), "grow, aligny top, wrap");
        body.add(new Card("タイポグラフィ", "文字の階層とアイコン付きラベル", typography()), "grow, aligny top");
        body.add(new Card("ポップアップ", "アンカーの上下左右に開きます", popupDemo()), "grow, aligny top");
        body.add(new Card("コンテキストメニュー", "右クリックで項目・サブメニュー・ラジオ選択を確認できます", contextMenu()), "grow, aligny top, wrap");
        body.add(new Card("ダイアログ", "中央にモーダル風のパネルを表示します", dialogDemo()), "grow, aligny top");
        body.add(new Card("トースト", "四隅への通知と進捗表示・キャンセル", toastDemo()), "grow, aligny top");
        body.add(new Card("リスト", "項目を選択すると結果が表示されます", listWidget()), "grow, aligny top, wrap");
        body.add(new Card("テーブル", "ヘッダー付きの表", table()), "grow, aligny top, wrap");
        return body;
    }

    private JComponent statusBar() {
        JPanel bar = new JPanel(new MigLayout("insets 10 28, gap 12", "[][grow,fill]"));
        bar.setBackground(Theme.SURFACE);
        bar.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER));
        bar.add(label("状態", Theme.font(Font.BOLD, 11), Theme.MUTED));
        status.setFont(Theme.font(Font.PLAIN, 12));
        status.setForeground(Theme.TEXT);
        bar.add(status);
        return bar;
    }

    // ------------------------------------------------------------------
    // card contents
    // ------------------------------------------------------------------

    private JComponent buttons() {
        JPanel column = transparent(new MigLayout("insets 0, gap 10", "[grow,fill]"));

        JPanel variants = transparent(new MigLayout("insets 0, gap 8, wrap 2", "[grow,fill,sg btn][grow,fill,sg btn]"));
        variants.add(button("プライマリ", ARXButton.Variant.PRIMARY));
        variants.add(button("セカンダリ", ARXButton.Variant.SECONDARY));
        variants.add(button("ティント", ARXButton.Variant.TINTED));
        variants.add(button("デンジャー", ARXButton.Variant.DANGER));
        ARXButton disabled = button("無効", ARXButton.Variant.PRIMARY);
        disabled.setEnabled(false);
        variants.add(disabled);
        column.add(variants, "wrap");

        JPanel icons = transparent(new MigLayout("insets 0, gap 8, wrap 3", "[grow,fill,sg icon][grow,fill,sg icon][grow,fill,sg icon]"));
        icons.add(button("追加", Icons.plus(14, Theme.MUTED), ARXButton.Variant.SECONDARY));
        icons.add(button("更新", Icons.refresh(14, Theme.MUTED), ARXButton.Variant.SECONDARY));
        icons.add(button("削除", Icons.trash(14, Theme.DANGER), ARXButton.Variant.DANGER));
        column.add(icons, "growx");
        return column;
    }

    private JComponent inputs() {
        JPanel form = transparent(new MigLayout("insets 0, gap 12 10", "[72!][grow,fill]"));

        ARXTextField text = new ARXTextField("テキストを入力して Enter", 18);
        text.onAction(() -> report("テキスト: " + text.getText()));
        form.add(fieldLabel("テキスト"));
        form.add(text, "growx, wmin 0, wrap");

        ARXSearchField search = new ARXSearchField("検索キーワード", Icons.search(14, Theme.MUTED));
        search.onAction(() -> report("検索: " + search.getText()));
        form.add(fieldLabel("検索"));
        form.add(search, "growx, wmin 0, wrap");

        ARXComboBox<String> combo = new ARXComboBox<>(new String[] {"one", "two", "three"});
        combo.addActionListener(event -> report("コンボボックス: " + combo.getSelectedItem()));
        form.add(fieldLabel("選択"));
        form.add(combo, "growx, wmin 0, wrap");

        String[] many = new String[30];
        for (int i = 0; i < many.length; i++) {
            many[i] = "アイテム " + (i + 1);
        }
        ARXComboBox<String> manyCombo = new ARXComboBox<>(many);
        manyCombo.addActionListener(event -> report("多数の選択: " + manyCombo.getSelectedItem()));
        form.add(fieldLabel("多数の選択"));
        form.add(manyCombo, "growx, wmin 0, wrap");

        ARXMultiComboBox<String> multiCombo = new ARXMultiComboBox<>(new String[] {"りんご", "バナナ", "ぶどう", "みかん", "いちご", "もも"});
        multiCombo.onSelectionChange(values -> report("複数選択: " + values));
        form.add(fieldLabel("複数選択"));
        form.add(multiCombo, "growx, wmin 0");
        return form;
    }

    private JComponent switches() {
        JPanel rows = transparent(new MigLayout("insets 0, gap 0 14", "[grow,fill][]"));

        ARXToggle toggle = new ARXToggle(false);
        toggle.onChange(event -> report("トグル: " + (toggle.isSelected() ? "ON" : "OFF")));
        rows.add(label("トグルスイッチ", Theme.font(Font.PLAIN, 13), Theme.TEXT));
        rows.add(toggle, "wrap");

        ARXCheckBox box = new ARXCheckBox("チェックボックス", false);
        box.onChange(event -> report("チェックボックス: " + (box.isSelected() ? "ON" : "OFF")));
        rows.add(box, "span 2, wrap");

        ARXCheckBox disabled = new ARXCheckBox("無効なチェックボックス", true);
        disabled.setEnabled(false);
        rows.add(disabled, "span 2");
        return rows;
    }

    private JComponent listWidget() {
        ARXList<String> list = new ARXList<>(new String[] {"りんご", "バナナ", "ぶどう", "みかん", "いちご", "もも"});
        list.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                report("リスト: " + list.getSelectedValue());
            }
        });
        ARXScrollPane pane = new ARXScrollPane(list);
        pane.setPreferredSize(new Dimension(0, 150));
        return pane;
    }

    private JComponent table() {
        DefaultTableModel model = new DefaultTableModel(new Object[] {"名前", "値"}, 0);
        for (int i = 0; i < 6; i++) {
            model.addRow(new Object[] {"項目 " + (char) ('A' + i), String.valueOf(i + 1)});
        }
        ARXScrollPane pane = new ARXScrollPane(new ARXTable(model));
        pane.setPreferredSize(new Dimension(0, 150));
        return pane;
    }

    private JComponent typography() {
        JPanel column = transparent(new MigLayout("insets 0, gap 0 6", "[grow,fill]"));
        column.add(label("見出しテキスト", Theme.font(Font.BOLD, 18), Theme.TEXT), "wrap");
        column.add(wrapped("本文テキスト。読みやすさを基準にした標準の大きさです。", Theme.font(Font.PLAIN, 13), Theme.TEXT), "wrap, wmin 0");
        column.add(label("補足の説明テキスト", Theme.font(Font.PLAIN, 12), Theme.MUTED), "wrap, gapbottom 8");

        ARXLabel icon = new ARXLabel("アイコン付きラベル", Icons.folder(16, Theme.MUTED), SwingConstants.LEFT);
        icon.setFont(Theme.font(Font.PLAIN, 12));
        icon.setForeground(Theme.TEXT);
        column.add(icon);
        return column;
    }

    private JComponent popupDemo() {
        JPanel column = transparent(new MigLayout("insets 0, gap 0 14", "[grow,fill]"));

        JPanel sides = transparent(new MigLayout("insets 0, gap 8, wrap 2", "[grow,fill,sg side][grow,fill,sg side]"));
        sides.add(popupButton("上", ARXPopup.Side.TOP));
        sides.add(popupButton("下", ARXPopup.Side.BOTTOM));
        sides.add(popupButton("左", ARXPopup.Side.LEFT));
        sides.add(popupButton("右", ARXPopup.Side.RIGHT));
        column.add(sides, "wrap");

        ARXToggle slide = new ARXToggle(false);
        slide.onChange(event -> {
            ARXPopup.Animation animation = slide.isSelected() ? ARXPopup.Animation.HORIZONTAL : ARXPopup.Animation.DIRECTIONAL;
            popups.forEach(popup -> popup.animation(animation));
            report("ポップアップのアニメーション: " + (slide.isSelected() ? "横スライド" : "アンカーから展開"));
        });
        JPanel option = transparent(new MigLayout("insets 0, gap 10", "[grow,fill][]"));
        option.add(label("横スライドで開く", Theme.font(Font.PLAIN, 13), Theme.TEXT));
        option.add(slide);
        column.add(option);
        return column;
    }

    private JComponent contextMenu() {
        JPopupMenu menu = new JPopupMenu();
        menu.add(menuItem("開く", Icons.folder(14, Theme.MUTED), () -> report("コンテキストメニュー: 開く")));
        menu.add(menuItem("コピー", Icons.of("mdi:content-copy", 14, Theme.MUTED), () -> report("コンテキストメニュー: コピー")));
        menu.addSeparator();

        JMenu sort = new ARXMenu("並べ替え");
        sort.setIcon(Icons.sortOrder(14, Theme.MUTED));
        ButtonGroup group = new ButtonGroup();
        for (String order : new String[] {"名前順", "日付順", "サイズ順"}) {
            ARXRadioButtonMenuItem item = new ARXRadioButtonMenuItem(order, order.equals("名前順"));
            item.addActionListener(event -> report("並べ替え: " + order));
            group.add(item);
            sort.add(item);
        }
        menu.add(sort);
        menu.addSeparator();

        ARXMenuItem disabled = new ARXMenuItem("無効な項目", Icons.close(14, Theme.MUTED));
        disabled.setEnabled(false);
        menu.add(disabled);
        menu.add(menuItem("削除", Icons.trash(14, Theme.DANGER), () -> report("コンテキストメニュー: 削除")));

        ARXButton trigger = new ARXButton("ここを右クリック", null, ARXButton.Variant.SECONDARY, () -> report("左クリックです。右クリックでメニューが開きます"));
        trigger.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                showMenu(event);
            }

            @Override
            public void mouseReleased(MouseEvent event) {
                showMenu(event);
            }

            private void showMenu(MouseEvent event) {
                if (event.isPopupTrigger()) {
                    report("コンテキストメニューを開きました");
                    menu.show(event.getComponent(), event.getX(), event.getY());
                }
            }
        });
        JPanel row = transparent(new MigLayout("insets 0", "[grow,fill]"));
        row.add(trigger, "growx");
        return row;
    }

    private JComponent dialogDemo() {
        JPanel row = transparent(new MigLayout("insets 0, gap 10", "[][]"));
        row.add(new ARXButton("情報ダイアログ", null, ARXButton.Variant.SECONDARY, () -> messageDialog("情報", "これは ARXDialog のサンプルです。", false)));
        row.add(new ARXButton("確認ダイアログ", null, ARXButton.Variant.SECONDARY, () -> messageDialog("確認", "この操作を実行しますか？", true)));
        return row;
    }

    private void messageDialog(String title, String message, boolean confirm) {
        ARXDialog[] holder = new ARXDialog[1];
        JPanel content = transparent(new MigLayout("insets 4, gap 12", "[grow,fill]", "[][]"));
        content.add(label(message, Theme.font(Font.PLAIN, 13), Theme.TEXT), "wrap");

        JPanel actions = transparent(new MigLayout("insets 0, gap 10, align right", "[][]"));
        if (confirm) {
            actions.add(new ARXButton("キャンセル", null, ARXButton.Variant.SECONDARY, () -> holder[0].close()).pill());
        }
        actions.add(new ARXButton("OK", null, ARXButton.Variant.PRIMARY, () -> {
            report("ダイアログ: OK を押しました");
            holder[0].close();
        }).pill());
        content.add(actions, "growx");

        holder[0] = new ARXDialog(this, content).title(title);
        holder[0].show();
    }

    private JComponent toastDemo() {
        JPanel column = transparent(new MigLayout("insets 0, gap 10", "[grow,fill]"));
        ARXComboBox<ARXToast.Corner> corner = new ARXComboBox<>(ARXToast.Corner.values());
        corner.setSelectedItem(ARXToast.Corner.BOTTOM_RIGHT);
        ARXSpinner seconds = new ARXSpinner(3).range(0, 60);
        ARXSpinner maximum = new ARXSpinner(5).range(1, 10);
        JPanel options = transparent(new MigLayout("insets 0, gap 8, wrap 2", "[][grow,fill]"));
        options.add(fieldLabel("表示位置"));
        options.add(corner);
        options.add(fieldLabel("表示時間 (秒・0で固定)"));
        options.add(seconds);
        options.add(fieldLabel("通知の上限"));
        options.add(maximum);
        column.add(options, "wrap");

        JPanel actions = transparent(new MigLayout("insets 0, gap 8", "[grow,fill,sg toast][grow,fill,sg toast][grow,fill,sg toast]"));
        actions.add(new ARXButton("通知", null, ARXButton.Variant.SECONDARY, () -> {
            ARXToast.setMaxToasts(maximum.intValue());
            showNotice((ARXToast.Corner) corner.getSelectedItem(), seconds(seconds));
        }));
        actions.add(new ARXButton("進捗タスク", null, ARXButton.Variant.SECONDARY, () -> showProgress((ARXToast.Corner) corner
                .getSelectedItem())));
        actions.add(new ARXButton("画面端", null, ARXButton.Variant.SECONDARY, () -> {
            ARXToast.setMaxToasts(maximum.intValue());
            showScreenNotice((ARXToast.Corner) corner.getSelectedItem(), seconds(seconds));
        }));
        column.add(actions, "growx");
        return column;
    }

    private static int seconds(ARXSpinner spinner) {
        return spinner.intValue() * 1000;
    }

    private void showNotice(ARXToast.Corner corner, int timeout) {
        new ARXToast(this, corner == null ? ARXToast.Corner.BOTTOM_RIGHT : corner).timeout(timeout)
                .show("お知らせ", "これはトースト通知です。", Icons.check(14, Theme.ACCENT));
    }

    private void showScreenNotice(ARXToast.Corner corner, int timeout) {
        new ARXToast(this, corner == null ? ARXToast.Corner.BOTTOM_RIGHT : corner).screen()
                .timeout(timeout)
                .show("画面端の通知", "アプリの外、ディスプレイの端に表示します。", Icons.check(14, Theme.ACCENT));
    }

    private void showProgress(ARXToast.Corner corner) {
        SwingWorker<Integer, Void> worker = new SwingWorker<>() {
            @Override
            protected Integer doInBackground() throws Exception {
                for (int i = 0; i <= 100; i++) {
                    if (isCancelled()) {
                        return 0;
                    }
                    setProgress(i);
                    Thread.sleep(40);
                }
                return 100;
            }
        };
        new ARXToast(this, corner == null ? ARXToast.Corner.BOTTOM_RIGHT : corner).show(worker, "ファイルを処理中");
        worker.execute();
    }

    // ------------------------------------------------------------------
    // widgets
    // ------------------------------------------------------------------

    private ARXButton button(String text, ARXButton.Variant variant) {
        return button(text, null, variant);
    }

    private ARXButton button(String text, Icon icon, ARXButton.Variant variant) {
        return new ARXButton(text, icon, variant, () -> report(text + " ボタンを押しました"));
    }

    private JMenuItem menuItem(String text, Icon icon, Runnable action) {
        ARXMenuItem item = new ARXMenuItem(text, icon);
        item.addActionListener(event -> action.run());
        return item;
    }

    private ARXButton popupButton(String text, ARXPopup.Side side) {
        ARXPopup[] holder = new ARXPopup[1];
        ARXButton button = new ARXButton(text, null, ARXButton.Variant.SECONDARY, () -> {
            report("ポップアップを開きました(" + text + ")");
            holder[0].show();
        });
        holder[0] = buildPopup(button, side);
        popups.add(holder[0]);
        return button;
    }

    private ARXPopup buildPopup(Component owner, ARXPopup.Side side) {
        return new ARXPopup(owner, () -> {
            JPanel panel = transparent(new MigLayout("insets 6, gap 4, fillx", "[fill]", "[]"));
            for (String text : new String[] {"項目 1", "項目 2", "項目 3"}) {
                ARXButton item = new ARXButton(text, null, ARXButton.Variant.SECONDARY, () -> report("ポップアップ項目: " + text));
                item.setForeground(ThemedColor.of("PopupMenu.foreground", Color.WHITE));
                panel.add(item, "wrap, growx");
            }
            return panel;
        }).size(150, 120).anchor(owner, side).gap(8);
    }

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    private void report(String message) {
        status.setText(message);
    }

    private static ARXWrapLabel wrapped(String text, Font font, Color color) {
        ARXWrapLabel label = new ARXWrapLabel();
        label.setText(text);
        label.setFont(font);
        label.setForeground(color);
        return label;
    }

    private static ARXLabel label(String text, Font font, Color color) {
        ARXLabel label = new ARXLabel(text);
        label.setFont(font);
        label.setForeground(color);
        return label;
    }

    private static ARXLabel fieldLabel(String text) {
        return label(text, Theme.font(Font.PLAIN, 12), Theme.MUTED);
    }

    private static JPanel transparent(LayoutManager layout) {
        JPanel panel = new JPanel(layout);
        panel.setOpaque(false);
        return panel;
    }

    // ------------------------------------------------------------------
    // building blocks
    // ------------------------------------------------------------------

    /** A rounded surface with a title, a one-line description and one block of content. */
    private static final class Card extends JPanel {

        private static final int ARC = 24;

        Card(String title, String description, JComponent content) {
            super(new MigLayout("insets 18, gap 0 12, wrap 1", "[grow,fill]"));
            setOpaque(false);
            add(label(title, Theme.font(Font.BOLD, 14), Theme.TEXT), "gapbottom 2");
            add(wrapped(description, Theme.font(Font.PLAIN, 11), Theme.MUTED), "gapbottom 10, growx, wmin 0");
            add(content, "growx");
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                g.setColor(Theme.SURFACE);
                g.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), ARC, ARC));
                g.setColor(Theme.BORDER);
                g.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1, getHeight() - 1, ARC - 1, ARC - 1));
            } finally {
                g.dispose();
            }
        }
    }

    /** The scrolled page: follows the viewport's width so the grid never scrolls sideways. */
    private static final class ScrollBody extends JPanel implements Scrollable {

        ScrollBody(LayoutManager layout) {
            super(layout);
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
            return 24;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return Math.max(24, (orientation == SwingConstants.VERTICAL ? visible.height : visible.width) - 24);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }
}