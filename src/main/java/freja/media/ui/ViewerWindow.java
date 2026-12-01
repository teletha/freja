/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package freja.media.ui;

import freja.AppIcon;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Frame;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.MouseInfo;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JEditorPane;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import freja.media.Photo;
import laevatain.component.ARXFlexPanel;
import laevatain.component.ARXLabel;
import laevatain.component.ARXScrollPane;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import laevatain.util.InspectorSupport;
import net.miginfocom.swing.MigLayout;

/**
 * A full-screen viewer with a video-site style overlay.
 * <p>
 * The window owns navigation, the help sheet, transient messages and the fade
 * timer. The media itself is delegated to {@link ImageViewer} or {@link VideoViewer}, and both
 * surfaces are lightweight, so the overlay is an ordinary Swing panel painted above them instead
 * of a separate window.
 * </p>
 */
public final class ViewerWindow extends JDialog implements ViewerHost {

    /** How long a failed or very slow decode holds the window back before it is shown anyway. */
    private static final int REVEAL_DELAY_MS = Integer.getInteger("freja.viewer.revealDelayMs", 1500);

    private final List<Photo> photos;

    private int index;

    private Photo photo;

    private final ViewerListener listener;

    private final ImageViewer images;

    private final VideoViewer videos;

    private ViewerContent content;

    private final JLayeredPane stage = new JLayeredPane();

    private final Overlay overlay = new Overlay();

    private ARXFlexPanel bottomPanel;

    private final ARXFlexPanel imageBottom = new ARXFlexPanel().gap(16).padding(8, 16, 8, 16);

    private final JLabel metadata = new ARXLabel();

    private final JButton slideshowPlay = button(Icons.play(15, Color.WHITE), "スライドショー再生");

    private final JButton slideshowStop = button(null, "スライドショー停止");

    private final ARXLabel toast = new ARXLabel("", SwingConstants.CENTER) {
        @Override
        protected void paintComponent(Graphics graphics) {
            if (!isVisible() || getText().isEmpty()) {
                return;
            }
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(new Color(0, 0, 0, 175));
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 18, 18);
                g.setColor(new Color(255, 255, 255, 70));
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 18, 18);
            } finally {
                g.dispose();
            }
            super.paintComponent(graphics);
        }
    };

    private final Timer toastTimer = new Timer(1200, event -> toast.setVisible(false));

    private final ARXFlexPanel helpPanel = new ARXFlexPanel().vertical().gap(0).padding(24, 24, 12, 24);

    private final ARXFlexPanel toastHost = new ARXFlexPanel() {
        @Override
        public boolean contains(int x, int y) {
            return false;
        }
    };

    private boolean helpVisible;

    private boolean chromeVisible = true;

    private boolean hoveringControls;

    private float overlayAlpha = 1;

    private boolean fadingIn = true;

    /** Last pointer position that revealed the overlay; event floods must not extend the idle timer. */
    private Point lastPointer;

    /** An invisible cursor for idle playback; a fully transparent 1x1 image hides the pointer. */
    private static final Cursor HIDDEN_CURSOR = Toolkit.getDefaultToolkit().createCustomCursor(
            new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), new Point(0, 0), "freja-hidden");

    private boolean cursorHidden;

    /** Fades the overlay out four seconds after the pointer stops moving. */
    private final Timer chromeTimer = new Timer(4000, event -> hideOverlayIfIdle());

    /** Delays a single click so a double click can close the viewer instead. */
    private final Timer clickTimer = new Timer(220, event -> togglePlayback());

    {
        clickTimer.setRepeats(false);
    }

    /** Advances the fade in small steps so the media underneath never resizes. */
    private final Timer fadeTimer = new Timer(25, event -> advanceFade());

    private final AtomicLong generation = new AtomicLong();

    private final Timer slideshowTimer;

    /** Shows the window once the first decode is in place, or after a short safety delay. */
    private final Timer revealTimer;

    private boolean revealed;

    /** Set by {@link #dispose()}, so a pending reveal never shows a closed window. */
    private boolean closed;

    private long lastWheelMove;

    private ViewerWindow(Window owner, List<Photo> photos, Photo start, ViewerListener listener,
            Function<Photo, BufferedImage> placeholderProvider) {
        super(owner, "Freja Viewer", ModalityType.MODELESS);
        setIconImages(AppIcon.applicationImages());
        this.photos = List.copyOf(photos);
        this.index = Math.max(0, this.photos.indexOf(start));
        this.listener = listener == null ? new ViewerListener() {
            @Override
            public void onFavorite(Photo photo, boolean favorite) {
            }
        } : listener;
        this.images = new ImageViewer(this, placeholderProvider);
        this.videos = new VideoViewer(this);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setUndecorated(true);
        setBackground(Theme.VIEWER);
        setLayout(new MigLayout("insets 0, hideMode 3"));
        getContentPane().setBackground(Theme.VIEWER);
        stage.setLayout(null);
        stage.add(images.component(), JLayeredPane.DEFAULT_LAYER);
        stage.add(videos.component(), JLayeredPane.DEFAULT_LAYER);
        stage.add(overlay, JLayeredPane.PALETTE_LAYER);
        videos.component().setVisible(false);
        stage.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent event) {
                int width = stage.getWidth();
                int height = stage.getHeight();
                images.component().setBounds(0, 0, width, height);
                videos.component().setBounds(0, 0, width, height);
                overlay.setBounds(0, 0, width, height);
                overlay.revalidate();
            }
        });
        add(stage, "grow, push");
        slideshowTimer = new Timer(3600, event -> move(1));
        slideshowTimer.setInitialDelay(3600);
        revealTimer = new Timer(REVEAL_DELAY_MS, event -> reveal());
        revealTimer.setRepeats(false);
        buildOverlay();
        installContentInput();
        installKeys();
        showPhoto(index);
        chromeTimer.restart();
        InspectorSupport.register(this);
    }

    /**
     * Opens a viewer at a photo.
     *
     * @param owner the owner window
     * @param photos the navigation set
     * @param start the initial photo
     * @param listener receives favorite changes and the last viewed photo
     * @return the visible viewer
     */
    public static ViewerWindow open(Window owner, List<Photo> photos, Photo start, ViewerListener listener) {
        return open(owner, photos, start, listener, photo -> null);
    }

    /**
     * Opens a viewer at a photo, with a fallback image for unreadable originals.
     *
     * @param owner the owner window
     * @param photos the navigation set
     * @param start the initial photo
     * @param listener receives favorite changes and the last viewed photo
     * @param placeholderProvider supplies the stored placeholder image, or null when none exists
     * @return the visible viewer
     */
    public static ViewerWindow open(Window owner, List<Photo> photos, Photo start, ViewerListener listener,
            Function<Photo, BufferedImage> placeholderProvider) {
        ViewerWindow viewer = new ViewerWindow(owner, photos, start, listener, placeholderProvider);
        viewer.startReveal();
        return viewer;
    }

    /** Builds the single lightweight overlay which carries every control. */
    private void buildOverlay() {
        slideshowStop.setIcon(filledSquare(11));
        slideshowStop.setToolTipText("スライドショー停止");
        slideshowPlay.addActionListener(event -> startSlideshow());
        slideshowStop.addActionListener(event -> stopSlideshow());
        ARXFlexPanel slideshow = new ARXFlexPanel().gap(6);
        slideshow.setOpaque(false);
        slideshow.add(slideshowPlay);
        slideshow.add(slideshowStop);
        metadata.setForeground(Color.WHITE);
        metadata.setFont(Theme.font(Font.PLAIN, 12));
        metadata.setHorizontalAlignment(JLabel.CENTER);
        imageBottom.setOpaque(true);
        imageBottom.setBackground(Theme.VIEWER);
        imageBottom.add(slideshow);
        imageBottom.grow(metadata);

        bottomPanel = new ARXFlexPanel() {
            @Override
            public boolean contains(int x, int y) {
                for (Component child : getComponents()) {
                    if (child.isVisible() && child.contains(x - child.getX(), y - child.getY())) {
                        return true;
                    }
                }
                return false;
            }
        };
        bottomPanel.vertical().gap(0);
        bottomPanel.setOpaque(false);
        bottomPanel.stretch(imageBottom);
        bottomPanel.stretch(videos.controls());

        toast.setForeground(Color.WHITE);
        toast.setFont(Theme.font(Font.BOLD, 22));
        toast.setOpaque(false);
        toast.setEnabled(false);
        toast.setVisible(false);
        toast.setBorder(BorderFactory.createEmptyBorder(10, 22, 10, 22));
        toastHost.setOpaque(false);
        toastHost.gap(0);
        toastHost.spacer();
        toastHost.add(toast);
        toastHost.spacer();

        helpPanel.setOpaque(true);
        helpPanel.setBackground(Theme.VIEWER_PANEL);
        JEditorPane helpText = new JEditorPane("text/html", helpHtml());
        helpText.setEditable(false);
        helpText.setOpaque(false);
        helpText.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, true);
        JScrollPane helpScroll = new ARXScrollPane(helpText);
        helpScroll.setBorder(BorderFactory.createEmptyBorder());
        helpScroll.setOpaque(false);
        helpPanel.fill(helpScroll);
        JButton closeHelp = new JButton("閉じる");
        closeHelp.setForeground(Color.WHITE);
        closeHelp.setFocusPainted(false);
        closeHelp.setContentAreaFilled(false);
        closeHelp.setBorderPainted(false);
        closeHelp.setFont(Theme.font(Font.PLAIN, 12));
        closeHelp.addActionListener(event -> toggleHelp());
        ARXFlexPanel helpFooter = new ARXFlexPanel().gap(0);
        helpFooter.setOpaque(false);
        helpFooter.spacer();
        helpFooter.add(closeHelp);
        helpPanel.stretch(helpFooter);
        helpPanel.setVisible(false);

        overlay.add(bottomPanel);
        overlay.add(helpPanel);
        overlay.add(toastHost);

        MouseAdapter hover = new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent event) {
                hoveringControls = true;
                showOverlay();
            }

            @Override
            public void mouseExited(MouseEvent event) {
                hoveringControls = false;
                chromeTimer.restart();
            }

            @Override
            public void mouseMoved(MouseEvent event) {
                showOverlay();
            }
        };
        bottomPanel.addMouseListener(hover);
        bottomPanel.addMouseMotionListener(hover);
    }

    /** Wires the media surfaces to navigation, clicks and wheel gestures. */
    private void installContentInput() {
        MouseAdapter pointer = new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                handleScreenClick(event);
            }

            @Override
            public void mouseMoved(MouseEvent event) {
                pointerMoved(event);
            }

            @Override
            public void mouseDragged(MouseEvent event) {
                pointerMoved(event);
            }
        };
        images.component().addMouseListener(pointer);
        images.component().addMouseMotionListener(pointer);
        videos.component().addMouseListener(pointer);
        videos.component().addMouseMotionListener(pointer);
        images.component().addMouseWheelListener(this::moveWithWheel);
        videos.component().addMouseWheelListener(this::moveWithWheel);
    }

    private void installKeys() {
        bind("LEFT", () -> move(-1));
        bind("RIGHT", () -> move(1));
        bind("ESCAPE", () -> {
            if (helpVisible) {
                toggleHelp();
            } else {
                dispose();
            }
        });
        bind("SPACE", this::togglePlayback);
        bind("K", this::togglePlayback);
        bind("P", this::togglePlayback);
        bind("PLUS", () -> content.zoomBy(1.18));
        bind("ADD", () -> content.zoomBy(1.18));
        bind("MINUS", () -> content.zoomBy(1 / 1.18));
        bind("SUBTRACT", () -> content.zoomBy(1 / 1.18));
        bind("J", () -> content.jump(-10));
        bind("L", () -> content.jump(10));
        bind("[", () -> content.jumpChapter(-1));
        bind("]", () -> content.jumpChapter(1));
        bind("M", () -> content.toggleMute());
        bind("C", () -> content.toggleSubtitle());
        bind("UP", () -> content.changeVolume(5));
        bind("DOWN", () -> content.changeVolume(-5));
        for (int digit = 0; digit <= 9; digit++) {
            int percent = digit * 10;
            bind(Integer.toString(digit), () -> content.seekToPercent(percent));
        }
        bind("F", () -> content.setFit());
        bind("shift COMMA", () -> content.changeSpeed(-0.25));
        bind("shift PERIOD", () -> content.changeSpeed(0.25));
        bind("shift SLASH", this::toggleHelp);
        bind("QUESTION", this::toggleHelp);
    }

    private void bind(String key, Runnable action) {
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(key), key);
        getRootPane().getActionMap().put(key, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                action.run();
            }
        });
    }

    @Override
    public void move(int delta) {
        if (photos.isEmpty()) {
            return;
        }
        showPhoto(Math.floorMod(index + delta, photos.size()));
    }

    private void showPhoto(int next) {
        if (photos.isEmpty() || next < 0 || next >= photos.size()) {
            return;
        }
        index = next;
        photo = photos.get(index);
        long token = generation.incrementAndGet();
        boolean video = photo.isVideo();
        if (content != null && (content != images || video)) {
            content.stop();
        }
        content = video ? videos : images;
        images.component().setVisible(!video);
        videos.component().setVisible(video);
        updateOverlay();
        showOverlay();
        content.show(photo, token);
    }

    private void updateOverlay() {
        if (photo == null) {
            metadata.setText("");
            return;
        }
        metadata.setText(photo.fileName() + "     ·     " + photo.sizeLabel() + "     ·     " + photo.capturedLabel());
        boolean video = photo.isVideo();
        imageBottom.setVisible(!video);
        videos.controls().setVisible(video && videos.ready());
        overlay.revalidate();
        overlay.repaint();
    }

    private void updateSlideshowButtons(boolean running) {
        slideshowPlay.setIcon(running ? Icons.pause(15, Theme.GOLD) : Icons.play(15, Color.WHITE));
        slideshowPlay.setToolTipText(running ? "スライドショー一時停止" : "スライドショー再生");
    }

    /** Starts the slideshow if it is not already running. */
    public void startSlideshow() {
        if (!slideshowTimer.isRunning()) {
            slideshowTimer.restart();
            updateSlideshowButtons(true);
        }
    }

    private void stopSlideshow() {
        slideshowTimer.stop();
        updateSlideshowButtons(false);
    }

    private void togglePlayback() {
        if (photo != null && photo.isVideo()) {
            content.togglePlayback();
        } else if (slideshowTimer.isRunning()) {
            stopSlideshow();
        } else {
            startSlideshow();
        }
    }

    /** A single click toggles video playback; a double click closes the viewer. */
    private void handleScreenClick(MouseEvent event) {
        if (!SwingUtilities.isLeftMouseButton(event)) {
            return;
        }
        if (event.getClickCount() >= 2) {
            clickTimer.stop();
            dispose();
        } else if (photo != null && photo.isVideo()) {
            clickTimer.restart();
        }
    }

    /** An mpv instance may emit identical events endlessly; only real movement reveals the controls. */
    private void pointerMoved(MouseEvent event) {
        Point now = event.getLocationOnScreen();
        if (lastPointer != null && Math.abs(now.x - lastPointer.x) <= 2 && Math.abs(now.y - lastPointer.y) <= 2) {
            return;
        }
        lastPointer = now;
        showOverlay();
    }

    @Override
    public void hoveringControls(boolean hovering) {
        hoveringControls = hovering;
        if (hovering) {
            showOverlay();
        } else {
            chromeTimer.restart();
        }
    }

    @Override
    public void showOverlay() {
        showCursor();
        if (!chromeVisible) {
            setOverlayVisible(true);
        } else {
            fade(true);
        }
    }

    /** Restores the normal pointer as soon as the controls come back. */
    private void showCursor() {
        if (cursorHidden) {
            setCursor(null);
            cursorHidden = false;
        }
    }

    /** Hides the pointer for idle playback, but only while it is over the player. */
    private void hideCursorIfOverPlayer() {
        if (cursorHidden || !isDisplayable() || MouseInfo.getPointerInfo() == null) {
            return;
        }
        Rectangle screen = getBounds();
        if (screen.contains(MouseInfo.getPointerInfo().getLocation())) {
            setCursor(HIDDEN_CURSOR);
            cursorHidden = true;
        }
    }

    private void setOverlayVisible(boolean visible) {
        chromeVisible = visible;
        fade(visible);
    }

    private void fade(boolean in) {
        if (in && !overlay.isVisible()) {
            overlay.setVisible(true);
            overlayAlpha = 0;
            overlay.alpha = 0;
        }
        fadingIn = in;
        fadeTimer.restart();
    }

    private void advanceFade() {
        overlayAlpha += fadingIn ? 0.12f : -0.12f;
        overlayAlpha = Math.max(0, Math.min(1, overlayAlpha));
        overlay.alpha = overlayAlpha;
        overlay.repaint();
        if ((fadingIn && overlayAlpha >= 1) || (!fadingIn && overlayAlpha <= 0)) {
            fadeTimer.stop();
            if (!fadingIn) {
                overlay.setVisible(false);
                if (content != null) {
                    content.clearPreview();
                }
                hideCursorIfOverPlayer();
            }
        }
    }

    private void hideOverlayIfIdle() {
        if (helpVisible || hoveringControls || (content != null && (content.interacting() || content.paused()))) {
            fade(true);
            return;
        }
        setOverlayVisible(false);
    }

    /** Wheel up goes to the previous photo, wheel down to the next one. */
    private void moveWithWheel(MouseWheelEvent event) {
        int rotation = event.getWheelRotation();
        if (rotation == 0) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastWheelMove < 120) {
            return;
        }
        lastWheelMove = now;
        move(rotation < 0 ? -1 : 1);
    }

    private static String helpHtml() {
        StringBuilder html = new StringBuilder("""
                <html><head><style>
                body { color:#dddddd; font-family:sans-serif; }
                h1 { color:white; font-size:22px; margin:0 0 18px 0; }
                h2 { color:#aaaaaa; font-size:13px; font-weight:normal; margin:14px 0 6px 0; }
                table { width:100%; border-collapse:collapse; }
                td { padding:5px 0; font-size:13px; border-bottom:1px solid #3a3a3a; }
                td.k { text-align:right; color:white; font-weight:bold; width:40%; }
                table.outer td { vertical-align:top; border:0; padding:0 20px; }
                </style></head><body>
                <h1>キーボード ショートカット</h1>
                <table class='outer'><tr><td>
                """);
        html.append("<h2>再生</h2><table>");
        helpRow(html, "再生／一時停止", "Space / K / P");
        helpRow(html, "10秒戻る", "J");
        helpRow(html, "10秒進む", "L");
        helpRow(html, "前のチャプター", "[");
        helpRow(html, "次のチャプター", "]");
        helpRow(html, "前後の項目", "← / →");
        helpRow(html, "指定位置へ移動", "0 〜 9");
        helpRow(html, "フィット表示", "F");
        html.append("</table></td><td><h2>操作</h2><table>");
        helpRow(html, "音量を上げる／下げる", "↑ / ↓");
        helpRow(html, "ミュート切替", "M");
        helpRow(html, "字幕 On／Off", "C");
        helpRow(html, "再生速度 ±0.25", "Shift + &lt; / &gt;");
        helpRow(html, "この一覧", "?");
        helpRow(html, "閉じる", "Esc");
        html.append("</table></td></tr></table></body></html>");
        return html.toString();
    }

    private static void helpRow(StringBuilder html, String label, String key) {
        html.append("<tr><td>").append(label).append("</td><td class='k'>").append(key).append("</td></tr>");
    }

    private void toggleHelp() {
        helpVisible = !helpVisible;
        helpPanel.setVisible(helpVisible);
        bottomPanel.setVisible(!helpVisible);
        if (helpVisible) {
            toast.setVisible(false);
        }
        showOverlay();
        overlay.revalidate();
    }

    private void showToast(String text) {
        if (!isDisplayable()) {
            return;
        }
        toast.setText(text);
        toast.setVisible(true);
        showOverlay();
        overlay.revalidate();
        toastTimer.restart();
    }

    @Override
    public void toast(String text) {
        showToast(text);
    }

    @Override
    public void ready() {
        updateOverlay();
        reveal();
    }

    @Override
    public ViewerListener listener() {
        return listener;
    }

    /**
     * Keeps the window hidden until the first decode is in place, so the viewer opens with the
     * finished photograph instead of an empty or loading frame. The timer is the safety net for
     * an unreadable file: the window still arrives, with the error on the canvas.
     */
    private void startReveal() {
        if (revealed) {
            return;
        }
        revealTimer.start();
    }

    private void reveal() {
        if (revealed || closed) {
            return;
        }
        revealed = true;
        revealTimer.stop();
        coverScreen();
    }

    /** Covers the screen the owner lives on without handing the display to the window manager. */
    private void coverScreen() {
        GraphicsDevice device = null;
        Window owner = getOwner();
        if (owner != null && owner.getGraphicsConfiguration() != null) {
            device = owner.getGraphicsConfiguration().getDevice();
        }
        if (device == null) {
            device = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice();
        }
        GraphicsConfiguration configuration = device.getDefaultConfiguration();
        setBounds(configuration.getBounds());
        setAlwaysOnTop(true);
        setVisible(true);
        stage.revalidate();
        overlay.revalidate();
        toFront();
        if (!requestFocusInWindow()) {
            SwingUtilities.invokeLater(this::requestFocusInWindow);
        }
    }

    @Override
    public void dispose() {
        if (closed) {
            return;
        }
        closed = true;
        showCursor();
        images.close();
        videos.close();
        chromeTimer.stop();
        toastTimer.stop();
        clickTimer.stop();
        fadeTimer.stop();
        revealTimer.stop();
        slideshowTimer.stop();
        generation.incrementAndGet();
        Window owner = getOwner();
        setVisible(false);
        setAlwaysOnTop(false);
        super.dispose();
        listener.onClose(photo);
        if (owner instanceof Frame frame) {
            frame.toFront();
            frame.requestFocusInWindow();
        } else if (owner != null) {
            owner.toFront();
        }
    }

    private static JButton button(Icon icon, String tooltip) {
        JButton button = new JButton(icon) {
            @Override
            protected void paintComponent(Graphics graphics) {
                if (getModel().isRollover()) {
                    Graphics2D g = (Graphics2D) graphics.create();
                    try {
                        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        g.setColor(new Color(255, 255, 255, getModel().isPressed() ? 70 : 40));
                        g.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                    } finally {
                        g.dispose();
                    }
                }
                super.paintComponent(graphics);
            }
        };
        button.setRolloverEnabled(true);
        button.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        button.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent event) {
                button.repaint();
            }

            @Override
            public void mouseExited(MouseEvent event) {
                button.repaint();
            }
        });
        button.setToolTipText(tooltip);
        button.setForeground(new Color(0xD7DADF));
        button.setBackground(Theme.VIEWER_PANEL);
        button.setFocusPainted(false);
        button.setContentAreaFilled(false);
        button.setBorder(BorderFactory.createEmptyBorder(5, 8, 5, 8));
        button.setFont(Theme.font(Font.PLAIN, 11));
        return button;
    }

    private static Icon filledSquare(int size) {
        return new Icon() {
            @Override
            public void paintIcon(Component component, Graphics graphics, int x, int y) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setColor(Color.WHITE);
                    g.fillRect(x, y, size, size);
                } finally {
                    g.dispose();
                }
            }

            @Override
            public int getIconWidth() {
                return size;
            }

            @Override
            public int getIconHeight() {
                return size;
            }
        };
    }

    /**
     * The lightweight overlay. It paints its children with the current fade alpha, and it only
     * claims a pointer position when one of its visible children really covers it, so clicks on the
     * empty middle reach the photo or video underneath.
     */
    private final class Overlay extends JPanel {

        private float alpha = 1;

        Overlay() {
            super(null);
            setOpaque(false);
        }

        @Override
        public boolean contains(int x, int y) {
            if (!isVisible()) {
                return false;
            }
            for (Component child : getComponents()) {
                if (child.isVisible() && child.contains(x - child.getX(), y - child.getY())) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public void doLayout() {
            int width = getWidth();
            int height = getHeight();
            if (bottomPanel != null) {
                Dimension bottom = bottomPanel.getPreferredSize();
                bottomPanel.setBounds(0, height - bottom.height, width, bottom.height);
            }
            if (helpVisible) {
                Dimension help = helpPanel.getPreferredSize();
                helpPanel.setBounds((width - help.width) / 2, (height - help.height) / 2, help.width, help.height);
            } else {
                helpPanel.setBounds(0, 0, 0, 0);
            }
            Dimension toastSize = toastHost.getPreferredSize();
            toastHost.setBounds((width - toastSize.width) / 2, (height - toastSize.height) / 2, toastSize.width,
                    toastSize.height);
        }

        @Override
        public void paint(Graphics graphics) {
            if (alpha >= 1) {
                super.paint(graphics);
                return;
            }
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
                super.paint(g);
            } finally {
                g.dispose();
            }
        }
    }
}
