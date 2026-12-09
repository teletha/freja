/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package freja.terminal.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.InputEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.nio.file.Path;
import java.util.List;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.WindowConstants;

import freja.terminal.TerminalFrame;
import freja.terminal.TerminalSession;

/** A single modeless native terminal surface. */
public final class TerminalWindow extends JDialog {
    private static final Color EMPTY_BACKGROUND = new Color(0x101318);

    private final Path directory;
    private final JPanel body = new JPanel(new BorderLayout());
    private final JLabel message = new JLabel("ターミナルを準備しています…", JLabel.CENTER);
    private final TerminalCanvas canvas = new TerminalCanvas();
    private final JPanel footer = new JPanel();
    private final JLabel exitStatus = new JLabel();
    private final Timer poll;
    private TerminalSession session;
    private final List<CompletableFuture<Void>> sessionTerminations = new ArrayList<>();
    private final CompletableFuture<Void> closedAndTerminated = new CompletableFuture<>();
    private TerminalFrame lastFrame;
    private boolean closed;
    private boolean exitControlsShown;
    private char pendingHighSurrogate;

    public TerminalWindow(java.awt.Window owner, Path directory) {
        super(owner, "ターミナル — " + directory, ModalityType.MODELESS);
        this.directory = directory.toAbsolutePath().normalize();
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(560, 320));
        setSize(900, 580);
        setLocationRelativeTo(owner);
        body.setBackground(EMPTY_BACKGROUND);
        message.setForeground(new Color(0xC7CDD5));
        body.add(message, BorderLayout.CENTER);
        setContentPane(body);
        poll = new Timer(40, event -> refresh());
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowOpened(java.awt.event.WindowEvent event) { canvas.requestFocusInWindow(); }
            @Override public void windowClosing(java.awt.event.WindowEvent event) { closeSession(); }
            @Override public void windowClosed(java.awt.event.WindowEvent event) {
                closeSession();
            }
        });
        startSession();
    }

    /** libghostty preparation is asynchronous inside open(), so retain its handle immediately. */
    private void startSession() {
        if (closed) return;
        poll.stop();
        lastFrame = null;
        exitControlsShown = false;
        pendingHighSurrogate = 0;
        body.removeAll();
        message.setText("ターミナルを準備しています…");
        body.add(message, BorderLayout.CENTER);
        body.revalidate();
        FontMetrics metrics = canvas.getFontMetrics(canvas.getFont());
        Insets insets = canvas.getInsets();
        int width = canvas.getWidth() > 0 ? canvas.getWidth() : 884;
        int height = canvas.getHeight() > 0 ? canvas.getHeight() : 540;
        TerminalSession.Size size = sizeFor(width, height, insets,
                metrics.charWidth('M'), metrics.getHeight());
        try {
            session = TerminalSession.open(directory, size);
            sessionTerminations.add(session.termination());
            poll.start();
        } catch (RuntimeException error) {
            session = null;
            showFailure(error.getMessage());
        }
    }

    private static TerminalSession.Size sizeFor(int width, int height, Insets insets, int cellWidth, int cellHeight) {
        int cw = Math.max(1, cellWidth), ch = Math.max(1, cellHeight);
        int availableWidth = Math.max(cw * 2, width - insets.left - insets.right);
        int availableHeight = Math.max(ch * 2, height - insets.top - insets.bottom);
        return new TerminalSession.Size(Math.max(2, Math.min(500, availableWidth / cw)),
                Math.max(2, Math.min(300, availableHeight / ch)), cw, ch);
    }

    private void showFailure(String detail) {
        JPanel failure = new JPanel(new BorderLayout(8, 12));
        failure.setBorder(BorderFactory.createEmptyBorder(28, 32, 28, 32));
        failure.setBackground(new Color(0x171B21));
        JLabel label = new JLabel("<html><div style='text-align:center;width:520px'>"
                + "ターミナルを起動できませんでした。<br><br>" + escape(detail == null ? "原因を特定できませんでした。" : detail)
                + "</div></html>", JLabel.CENTER);
        label.setForeground(new Color(0xE3E7EC));
        javax.swing.JButton retry = new javax.swing.JButton("再試行");
        retry.addActionListener(event -> startSession());
        JPanel buttons = new JPanel();
        buttons.setOpaque(false);
        buttons.add(retry);
        failure.add(label, BorderLayout.CENTER);
        failure.add(buttons, BorderLayout.SOUTH);
        body.removeAll();
        body.add(failure);
        body.revalidate();
        body.repaint();
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private void refresh() {
        TerminalSession current = session;
        if (current == null) return;
        TerminalSession.State state = current.state();
        TerminalFrame frame = current.frame();
        if (frame != null && frame != lastFrame) {
            lastFrame = frame;
                if (body.getComponent(0) != canvas) {
                    body.removeAll();
                    body.add(canvas, BorderLayout.CENTER);
                    body.revalidate();
                    body.repaint();
                    SwingUtilities.invokeLater(canvas::requestFocusInWindow);
                }
            canvas.setFrame(frame);
        }
        if (state == TerminalSession.State.FAILED) {
            poll.stop();
            session = null;
            current.close();
            showFailure(current.error());
        } else if (state == TerminalSession.State.EXITED && !exitControlsShown) {
            poll.stop();
            exitControlsShown = true;
            exitStatus.setText("シェルは終了しました（終了コード " + current.exitCode() + "）");
            javax.swing.JButton restart = new javax.swing.JButton("シェルを再起動");
            restart.addActionListener(event -> {
                current.close();
                session = null;
                startSession();
            });
            footer.removeAll();
            footer.setBackground(new Color(0x171B21));
            exitStatus.setForeground(new Color(0xD6DBE2));
            footer.add(exitStatus);
            footer.add(restart);
            body.add(footer, BorderLayout.SOUTH);
            body.revalidate();
        }
    }

    private void resizeSession() {
        if (session == null || !canvas.isShowing()) return;
        FontMetrics metrics = canvas.getFontMetrics(canvas.getFont());
        session.resize(sizeFor(canvas.getWidth(), canvas.getHeight(), canvas.getInsets(),
                metrics.charWidth('M'), metrics.getHeight()));
    }

    private void closeSession() {
        if (closed) return;
        closed = true;
        poll.stop();
        if (session != null) {
            session.close();
            session = null;
        }
        CompletableFuture<?>[] pending = sessionTerminations.toArray(CompletableFuture[]::new);
        CompletableFuture.allOf(pending).whenComplete((ignored, error) -> closedAndTerminated.complete(null));
    }

    /** Called before the main frame is disposed; never waits on the EDT. */
    public void closeForApplicationExit() {
        closeSession();
        dispose();
    }

    public CompletableFuture<Void> termination() {
        return closedAndTerminated;
    }

    private final class TerminalCanvas extends JComponent {
        private final Font terminalFont = new Font(Font.MONOSPACED, Font.PLAIN, 14);
        private final Font boldFont = terminalFont.deriveFont(Font.BOLD);
        private final Font italicFont = terminalFont.deriveFont(Font.ITALIC);
        private final Font boldItalicFont = terminalFont.deriveFont(Font.BOLD | Font.ITALIC);
        private TerminalFrame frame;

        TerminalCanvas() {
            setFocusable(true);
            setFocusTraversalKeysEnabled(false);
            setFont(terminalFont);
            setBackground(EMPTY_BACKGROUND);
            setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
            addComponentListener(new java.awt.event.ComponentAdapter() {
                @Override public void componentResized(java.awt.event.ComponentEvent event) { resizeSession(); }
            });
            addMouseWheelListener(event -> {
                if (session != null) session.scroll(event.getWheelRotation());
            });
            addMouseListener(new java.awt.event.MouseAdapter() {
                @Override public void mousePressed(java.awt.event.MouseEvent event) { requestFocusInWindow(); }
            });
            addKeyListener(new KeyAdapter() {
                @Override public void keyPressed(KeyEvent event) {
                    TerminalSession current = session;
                    if (current == null) return;
                    boolean shift = event.isShiftDown(), alt = event.isAltDown(), control = event.isControlDown();
                    if ((event.getKeyCode() == KeyEvent.VK_V && control && shift)
                            || (event.getKeyCode() == KeyEvent.VK_INSERT && shift)) {
                        pasteClipboard();
                        event.consume();
                        return;
                    }
                    TerminalSession.Key key = special(event.getKeyCode());
                    if (key != null) {
                        current.key(key, shift, alt, control);
                        event.consume();
                    } else if (control && !altGraph(event)
                            && event.getKeyCode() >= KeyEvent.VK_A && event.getKeyCode() <= KeyEvent.VK_Z) {
                        current.text(String.valueOf((char) (event.getKeyCode() - KeyEvent.VK_A + 1)));
                        event.consume();
                    }
                }

                @Override public void keyTyped(KeyEvent event) {
                    char value = event.getKeyChar();
                    boolean altGraph = altGraph(event);
                    if (session == null || (event.isControlDown() && !altGraph)
                            || (event.isAltDown() && !altGraph) || value == KeyEvent.CHAR_UNDEFINED) return;
                    if (Character.isHighSurrogate(value)) {
                        pendingHighSurrogate = value;
                    } else if (Character.isLowSurrogate(value) && pendingHighSurrogate != 0) {
                        session.text(new String(new char[] {pendingHighSurrogate, value}));
                        pendingHighSurrogate = 0;
                    } else if (Character.isLowSurrogate(value)) {
                        return;
                    } else if (!Character.isISOControl(value)) {
                        pendingHighSurrogate = 0;
                        session.text(String.valueOf(value));
                    }
                    event.consume();
                }
            });
        }

        private boolean altGraph(KeyEvent event) {
            return (event.getModifiersEx() & InputEvent.ALT_GRAPH_DOWN_MASK) != 0;
        }

        private void pasteClipboard() {
            try {
                String value = (String) java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
                        .getData(java.awt.datatransfer.DataFlavor.stringFlavor);
                if (value.length() > 100_000) {
                    javax.swing.JOptionPane.showMessageDialog(this, "クリップボードの内容が長すぎるため貼り付けできません。",
                            "ターミナル", javax.swing.JOptionPane.WARNING_MESSAGE);
                    return;
                }
                if (value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0) {
                    if (javax.swing.JOptionPane.showConfirmDialog(this,
                            "複数行の貼り付けはコマンドを実行することがあります。貼り付けますか？",
                            "ターミナルへの貼り付け", javax.swing.JOptionPane.YES_NO_OPTION,
                            javax.swing.JOptionPane.WARNING_MESSAGE) != javax.swing.JOptionPane.YES_OPTION) return;
                }
                if (session != null) session.paste(value);
            } catch (Exception ignored) {
                // Clipboard access can be denied by the desktop environment.
            }
        }

        private TerminalSession.Key special(int code) {
            return switch (code) {
            case KeyEvent.VK_ENTER -> TerminalSession.Key.ENTER;
            case KeyEvent.VK_TAB -> TerminalSession.Key.TAB;
            case KeyEvent.VK_BACK_SPACE -> TerminalSession.Key.BACKSPACE;
            case KeyEvent.VK_ESCAPE -> TerminalSession.Key.ESCAPE;
            case KeyEvent.VK_UP -> TerminalSession.Key.UP;
            case KeyEvent.VK_DOWN -> TerminalSession.Key.DOWN;
            case KeyEvent.VK_LEFT -> TerminalSession.Key.LEFT;
            case KeyEvent.VK_RIGHT -> TerminalSession.Key.RIGHT;
            case KeyEvent.VK_HOME -> TerminalSession.Key.HOME;
            case KeyEvent.VK_END -> TerminalSession.Key.END;
            case KeyEvent.VK_INSERT -> TerminalSession.Key.INSERT;
            case KeyEvent.VK_DELETE -> TerminalSession.Key.DELETE;
            case KeyEvent.VK_PAGE_UP -> TerminalSession.Key.PAGE_UP;
            case KeyEvent.VK_PAGE_DOWN -> TerminalSession.Key.PAGE_DOWN;
            case KeyEvent.VK_F1 -> TerminalSession.Key.F1; case KeyEvent.VK_F2 -> TerminalSession.Key.F2;
            case KeyEvent.VK_F3 -> TerminalSession.Key.F3; case KeyEvent.VK_F4 -> TerminalSession.Key.F4;
            case KeyEvent.VK_F5 -> TerminalSession.Key.F5; case KeyEvent.VK_F6 -> TerminalSession.Key.F6;
            case KeyEvent.VK_F7 -> TerminalSession.Key.F7; case KeyEvent.VK_F8 -> TerminalSession.Key.F8;
            case KeyEvent.VK_F9 -> TerminalSession.Key.F9; case KeyEvent.VK_F10 -> TerminalSession.Key.F10;
            case KeyEvent.VK_F11 -> TerminalSession.Key.F11; case KeyEvent.VK_F12 -> TerminalSession.Key.F12;
            default -> null;
            };
        }

        void setFrame(TerminalFrame value) {
            frame = value;
            repaint();
        }

        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g.setFont(terminalFont);
                g.setColor(frame == null ? getBackground() : new Color(frame.background() & 0xFFFFFF));
                g.fillRect(0, 0, getWidth(), getHeight());
                if (frame == null) return;
                FontMetrics metrics = g.getFontMetrics(terminalFont);
                int cw = Math.max(1, metrics.charWidth('M')), ch = Math.max(1, metrics.getHeight());
                Insets insets = getInsets();
                int x0 = insets.left + Math.max(0, (getWidth() - insets.left - insets.right - frame.columns() * cw) / 2);
                int y0 = insets.top + Math.max(0, (getHeight() - insets.top - insets.bottom - frame.rows() * ch) / 2);
                List<TerminalFrame.Cell> cells = frame.cells();
                for (int row = 0; row < frame.rows(); row++) for (int col = 0; col < frame.columns(); col++) {
                    TerminalFrame.Cell cell = cells.get(row * frame.columns() + col);
                    g.setColor(new Color(cell.background() & 0xFFFFFF));
                    g.fillRect(x0 + col * cw, y0 + row * ch, cw, ch);
                }
                for (int row = 0; row < frame.rows(); row++) for (int col = 0; col < frame.columns(); col++) {
                    TerminalFrame.Cell cell = cells.get(row * frame.columns() + col);
                    if (cell.width() == 0 || cell.text() == null || cell.text().isEmpty()) continue;
                    int x = x0 + col * cw, baseline = y0 + row * ch + metrics.getAscent();
                    g.setColor(new Color(cell.foreground() & 0xFFFFFF));
                    g.setFont(cell.bold() ? cell.italic() ? boldItalicFont : boldFont
                            : cell.italic() ? italicFont : terminalFont);
                    g.drawString(cell.text(), x, baseline);
                    if (cell.underline()) g.drawLine(x, baseline + 1, x + cw * cell.width(), baseline + 1);
                    if (cell.strikethrough()) g.drawLine(x, baseline - ch / 3, x + cw * cell.width(), baseline - ch / 3);
                }
                if (frame.cursor() != TerminalFrame.Cursor.HIDDEN) {
                    int x = x0 + frame.cursorColumn() * cw, y = y0 + frame.cursorRow() * ch;
                    g.setColor(new Color(frame.cursorColor() & 0xFFFFFF));
                    switch (frame.cursor()) {
                    case BLOCK -> { g.setComposite(java.awt.AlphaComposite.SrcOver.derive(.45f)); g.fillRect(x, y, cw, ch); }
                    case BAR -> g.fillRect(x, y, 2, ch);
                    case UNDERLINE -> g.fillRect(x, y + ch - 2, cw, 2);
                    default -> { }
                    }
                }
            } finally {
                g.dispose();
            }
        }
    }
}
