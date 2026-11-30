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
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableModel;

import freja.Icons;
import freja.Theme;
import laevatain.component.ARXButton;
import laevatain.component.ARXCheckBox;
import laevatain.component.ARXComboBox;
import laevatain.component.ARXLabel;
import laevatain.component.ARXList;
import laevatain.component.ARXPopup;
import laevatain.component.ARXScrollPane;
import laevatain.component.ARXSearchField;
import laevatain.component.ARXTable;
import laevatain.component.ARXTextField;
import laevatain.component.ARXToggle;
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
        JPanel body = new ScrollBody(new MigLayout("insets 16 28 28 28, gap 16", "[grow,fill,sg col][grow,fill,sg col]"));
        body.setBackground(Theme.BACKGROUND);

        body.add(new Card("ボタン", "バリエーションと無効状態", buttons()), "span 2, growx, wrap");
        body.add(new Card("入力", "テキスト・検索・選択", inputs()), "grow, aligny top");
        body.add(new Card("スイッチ", "オン／オフの切り替え", switches()), "grow, aligny top, wrap");
        body.add(new Card("リスト", "項目を選択すると結果が表示されます", listWidget()), "grow, aligny top");
        body.add(new Card("テーブル", "ヘッダー付きの表", table()), "grow, aligny top, wrap");
        body.add(new Card("タイポグラフィ", "文字の階層とアイコン付きラベル", typography()), "grow, aligny top");
        body.add(new Card("ポップアップ", "アンカーの上下左右に開きます", popupDemo()), "grow, aligny top");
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
        JPanel row = transparent(new MigLayout("insets 0, gap 10", "[sg btn][sg btn][sg btn][sg btn][sg btn]"));
        row.add(button("プライマリ", ARXButton.Variant.PRIMARY));
        row.add(button("セカンダリ", ARXButton.Variant.SECONDARY));
        row.add(button("ティント", ARXButton.Variant.TINTED));
        row.add(button("デンジャー", ARXButton.Variant.DANGER));
        ARXButton disabled = button("無効", ARXButton.Variant.PRIMARY);
        disabled.setEnabled(false);
        row.add(disabled);
        return row;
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
        form.add(combo, "growx, wmin 0");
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
        column.add(label("本文テキスト。読みやすさを基準にした標準の大きさです。", Theme.font(Font.PLAIN, 13), Theme.TEXT), "wrap");
        column.add(label("補足の説明テキスト", Theme.font(Font.PLAIN, 12), Theme.MUTED), "wrap, gapbottom 8");

        ARXLabel icon = new ARXLabel("アイコン付きラベル", Icons.folder(16, Theme.MUTED), SwingConstants.LEFT);
        icon.setFont(Theme.font(Font.PLAIN, 12));
        icon.setForeground(Theme.TEXT);
        column.add(icon);
        return column;
    }

    private JComponent popupDemo() {
        JPanel column = transparent(new MigLayout("insets 0, gap 0 14", "[grow,fill]"));

        JPanel sides = transparent(new MigLayout("insets 0, gap 8", "[sg side][sg side][sg side][sg side]"));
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

    // ------------------------------------------------------------------
    // widgets
    // ------------------------------------------------------------------

    private ARXButton button(String text, ARXButton.Variant variant) {
        return new ARXButton(text, null, variant, () -> report(text + " ボタンを押しました"));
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
        JPanel panel = transparent(new MigLayout("insets 6, gap 4, fillx", "[fill]", "[]"));
        for (String text : new String[] {"項目 1", "項目 2", "項目 3"}) {
            ARXButton item = new ARXButton(text, null, ARXButton.Variant.SECONDARY, () -> report("ポップアップ項目: " + text));
            item.setForeground(ThemedColor.of("PopupMenu.foreground", Color.WHITE));
            panel.add(item, "wrap, growx");
        }
        return new ARXPopup(owner, panel).size(150, 120).anchor(owner, side).gap(8);
    }

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    private void report(String message) {
        status.setText(message);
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
            add(label(description, Theme.font(Font.PLAIN, 11), Theme.MUTED), "gapbottom 10");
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