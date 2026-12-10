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

import static freja.action.FrejaActions.PRESENTATION;
import static freja.action.FrejaActions.REGISTRY;
import static freja.action.FrejaActions.SHORTCUTS;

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
import java.awt.KeyboardFocusManager;
import java.awt.MouseInfo;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Function;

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
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import freja.action.ActionCategory;
import freja.action.ActionId;
import freja.action.ActionSurface;
import freja.media.Photo;
import freja.setting.WindowSettings;
import kiss.I;
import laevatain.action.ActionBindings;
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

    /** Twenty-four cached neighbours on each side of the current photo. */
    private static final int PREFETCH_RADIUS = 24;

    @FunctionalInterface
    public interface PhotoLoader {
        Photo load(int index) throws IOException;
    }

    private final int itemCount;

    private final PhotoLoader source;

    private final ExecutorService sourceLoader;

    private Future<?> pendingLoad;

    private Future<?> prefetchPending;

    private int prefetchBase = -1;

    private final Map<Integer, Photo> prefetchPhotos = new LinkedHashMap<>();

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

    private JEditorPane helpText;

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

    private long generation;

    private final Timer slideshowTimer;

    /** Shows the window once the first decode is in place, or after a short safety delay. */
    private final Timer revealTimer;

    private boolean revealed;

    /** Set by {@link #dispose()}, so a pending reveal never shows a closed window. */
    private boolean closed;

    /** The component that had keyboard focus when the viewer opened, such as the file list. */
    private final Component focusBeforeOpen;

    private long lastWheelMove;

    private ViewerWindow(Window owner, int itemCount, int start, PhotoLoader source, boolean loadInBackground,
            ViewerListener listener, Function<Photo, BufferedImage> placeholderProvider,
            Function<Photo, BufferedImage> displayProvider) {
        super(owner, "Freja Viewer", ModalityType.MODELESS);
        focusBeforeOpen = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        setIconImages(AppIcon.applicationImages());
        this.itemCount = itemCount;
        this.source = source;
        this.sourceLoader = loadInBackground ? Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "freja-viewer-source");
            thread.setDaemon(true);
            return thread;
        }) : null;
        this.listener = listener == null ? new ViewerListener() {
            @Override
            public void onFavorite(Photo photo, boolean favorite) {
            }
        } : listener;
        this.images = new ImageViewer(this, placeholderProvider, displayProvider);
        this.videos = new VideoViewer(this);
        this.content = images;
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
        showPhoto(start);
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
        return open(owner, photos, start, listener, photo -> null, photo -> null);
    }

    /**
     * Opens a viewer at a photo, with a fallback image for unreadable originals.
     *
     * @param owner the owner window
     * @param photos the navigation set
     * @param start the initial photo
     * @param listener receives favorite changes and the last viewed photo
     * @param placeholderProvider supplies the stored placeholder image, or null when none exists
     * @param displayProvider supplies a cached display-sized image, or null to decode the original
     * @return the visible viewer
     */
    public static ViewerWindow open(Window owner, List<Photo> photos, Photo start, ViewerListener listener,
            Function<Photo, BufferedImage> placeholderProvider, Function<Photo, BufferedImage> displayProvider) {
        List<Photo> items = List.copyOf(photos);
        ViewerWindow viewer = new ViewerWindow(owner, items.size(), Math.max(0, items.indexOf(start)), items::get,
                false, listener, placeholderProvider, displayProvider);
        viewer.startReveal();
        return viewer;
    }

    /** Opens a file list at one item, preparing originals only when the viewer visits them. */
    public static ViewerWindow openFiles(Window owner, int itemCount, int start, PhotoLoader loader,
            ViewerListener listener, Function<Photo, BufferedImage> placeholderProvider) {
        return openFiles(owner, itemCount, start, loader, listener, placeholderProvider, photo -> null);
    }

    /** Opens a file list with an optional cached display image provider. */
    public static ViewerWindow openFiles(Window owner, int itemCount, int start, PhotoLoader loader,
            ViewerListener listener, Function<Photo, BufferedImage> placeholderProvider,
            Function<Photo, BufferedImage> displayProvider) {
        Map<Integer, Photo> prepared = new HashMap<>();
        ViewerWindow viewer = new ViewerWindow(owner, itemCount, start, index -> {
            Photo photo = prepared.get(index);
            if (photo == null) {
                photo = loader.load(index);
                prepared.put(index, photo);
            }
            return photo;
        }, true, listener, placeholderProvider, displayProvider);
        viewer.startReveal();
        return viewer;
    }

    /** Builds the single lightweight overlay which carries every control. */
    private void buildOverlay() {
        slideshowStop.setIcon(filledSquare(11));
        PRESENTATION.registerTooltip(slideshowPlay, ActionId.VIEWER_PLAY_PAUSE);
        PRESENTATION.registerTooltip(slideshowStop, ActionId.VIEWER_STOP_SLIDESHOW);
        slideshowPlay.addActionListener(event -> togglePlayback());
        slideshowStop.addActionListener(event -> performStopSlideshow());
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
        helpText = new JEditorPane("text/html", helpHtml());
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
        REGISTRY.on(getRootPane(), ActionSurface.VIEWER, JComponent.WHEN_IN_FOCUSED_WINDOW,
                () -> isVisible() && isDisplayable())
                .bind(ActionId.VIEWER_PREVIOUS, () -> move(-1))
                .bind(ActionId.VIEWER_NEXT, () -> move(1))
                .bind(ActionId.VIEWER_CLOSE, () -> {
                    if (helpVisible) {
                        toggleHelp();
                    } else {
                        dispose();
                    }
                })
                .bind(ActionId.VIEWER_PLAY_PAUSE, this::togglePlayback)
                .bind(ActionId.VIEWER_STOP_SLIDESHOW, this::performStopSlideshow)
                .bind(ActionId.VIEWER_ZOOM_IN, () -> content.zoomBy(1.18))
                .bind(ActionId.VIEWER_ZOOM_OUT, () -> content.zoomBy(1 / 1.18))
                .bind(ActionId.VIEWER_SEEK_BACK, () -> content.jump(-10))
                .bind(ActionId.VIEWER_SEEK_FORWARD, () -> content.jump(10))
                .bind(ActionId.VIEWER_PREVIOUS_CHAPTER, () -> content.jumpChapter(-1))
                .bind(ActionId.VIEWER_NEXT_CHAPTER, () -> content.jumpChapter(1))
                .bind(ActionId.VIEWER_MUTE, () -> content.toggleMute())
                .bind(ActionId.VIEWER_SUBTITLE, () -> content.toggleSubtitle())
                .bind(ActionId.VIEWER_VOLUME_UP, () -> content.changeVolume(5))
                .bind(ActionId.VIEWER_VOLUME_DOWN, () -> content.changeVolume(-5))
                .bind(ActionId.VIEWER_SEEK_0, () -> content.seekToPercent(0))
                .bind(ActionId.VIEWER_SEEK_1, () -> content.seekToPercent(10))
                .bind(ActionId.VIEWER_SEEK_2, () -> content.seekToPercent(20))
                .bind(ActionId.VIEWER_SEEK_3, () -> content.seekToPercent(30))
                .bind(ActionId.VIEWER_SEEK_4, () -> content.seekToPercent(40))
                .bind(ActionId.VIEWER_SEEK_5, () -> content.seekToPercent(50))
                .bind(ActionId.VIEWER_SEEK_6, () -> content.seekToPercent(60))
                .bind(ActionId.VIEWER_SEEK_7, () -> content.seekToPercent(70))
                .bind(ActionId.VIEWER_SEEK_8, () -> content.seekToPercent(80))
                .bind(ActionId.VIEWER_SEEK_9, () -> content.seekToPercent(90))
                .bind(ActionId.VIEWER_FIT, () -> content.setFit())
                .bind(ActionId.VIEWER_SPEED_DOWN, () -> content.changeSpeed(-0.25))
                .bind(ActionId.VIEWER_SPEED_UP, () -> content.changeSpeed(0.25))
                .bind(ActionId.VIEWER_HELP, this::toggleHelp);
        ActionBindings<ActionId> application = REGISTRY.on(getRootPane(), ActionSurface.APPLICATION,
                JComponent.WHEN_IN_FOCUSED_WINDOW, () -> isVisible() && isDisplayable());
        java.util.Arrays.stream(ActionId.values()).filter(action -> action.surface() == ActionSurface.APPLICATION)
                .forEach(action -> application.bind(action, () -> listener.onApplicationAction(action)));
    }

    @Override
    public void move(int delta) {
        if (itemCount == 0) {
            return;
        }
        showPhoto(Math.floorMod(index + delta, itemCount));
    }

    private void showPhoto(int next) {
        if (closed || next < 0 || next >= itemCount) {
            return;
        }
        index = next;
        long token = ++generation;
        if (sourceLoader == null) {
            loadPhoto(next, token);
            return;
        }
        if (pendingLoad != null) {
            pendingLoad.cancel(false);
        }
        if (content == videos) {
            videos.stop();
        } else {
            images.cancelPendingLoad();
        }
        pendingLoad = sourceLoader.submit(() -> loadPhoto(next, token));
    }

    private void loadPhoto(int next, long token) {
        Runnable apply;
        try {
            Photo loaded = source.load(next);
            apply = () -> displayPhoto(loaded, token);
        } catch (IOException | RuntimeException e) {
            apply = () -> displayLoadError(e.getMessage());
        }
        if (sourceLoader == null) {
            apply.run();
        } else {
            Runnable result = apply;
            SwingUtilities.invokeLater(() -> {
                if (!closed && token == generation) {
                    result.run();
                }
            });
        }
    }

    private void displayPhoto(Photo loaded, long token) {
        photo = loaded;
        selectContent(photo.isVideo() ? videos : images);
        updateOverlay();
        showOverlay();
        content.show(photo, token);
        prefetchNeighbours(token, index);
    }

    /** Keeps sixteen decoded neighbours around the current photo; old windows are cancelled. */
    private void prefetchNeighbours(long token, int base) {
        if (itemCount < 2 || content != images) {
            return;
        }
        if (prefetchPending != null) {
            prefetchPending.cancel(false);
        }
        List<Integer> offsets = new ArrayList<>();
        for (int i = 1; i <= PREFETCH_RADIUS; i++) {
            offsets.add(-i);
            offsets.add(i);
        }
        Runnable supply = () -> {
            if (closed || token != generation || content != images) {
                return;
            }
            Map<Integer, Photo> next = new LinkedHashMap<>();
            for (int offset : offsets) {
                int target = Math.floorMod(base + offset, itemCount);
                if (target == base || next.containsKey(target)) {
                    continue;
                }
                try {
                    Photo neighbour = source.load(target);
                    if (neighbour != null && !neighbour.isVideo()) {
                        next.put(target, neighbour);
                    }
                } catch (IOException | RuntimeException ignored) {
                    // Prefetch is best-effort; navigation loads the photo again if needed.
                }
            }
            List<Photo> added = new ArrayList<>();
            for (Map.Entry<Integer, Photo> entry : next.entrySet()) {
                if (!prefetchPhotos.containsKey(entry.getKey())) {
                    added.add(entry.getValue());
                }
            }
            prefetchPhotos.clear();
            prefetchPhotos.putAll(next);
            prefetchBase = base;
            images.prefetchWindow(next.values());
            for (Photo neighbour : added) {
                images.prefetch(neighbour);
            }
        };
        if (sourceLoader == null) {
            supply.run();
        } else {
            prefetchPending = sourceLoader.submit(supply);
        }
    }

    private void displayLoadError(String detail) {
        photo = null;
        selectContent(images);
        images.showError(I.translate("Could not open the file").get(), detail);
        ready();
        showOverlay();
    }

    private void selectContent(ViewerContent next) {
        if (content != next) {
            content.stop();
            content = next;
            images.component().setVisible(content == images);
            videos.component().setVisible(content == videos);
        }
    }

    private void updateOverlay() {
        metadata.setText(photo == null ? "" : photo.fileName() + "     ·     " + photo.sizeLabel() + "     ·     " + photo.capturedLabel());
        boolean video = content == videos;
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

    private void performStopSlideshow() {
        stopSlideshow();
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
        for (ActionCategory category : ActionCategory.values()) {
            List<ActionId> actions = java.util.Arrays.stream(ActionId.values())
                    .filter(action -> action.surface() == ActionSurface.VIEWER && action.category() == category)
                    .filter(action -> !SHORTCUTS.shortcuts(action).isEmpty())
                    .toList();
            if (actions.isEmpty()) {
                continue;
            }
            html.append("<h2>").append(escapeHtml(I.translate(category.label()).get())).append("</h2><table>");
            for (ActionId action : actions) {
                helpRow(html, I.translate(action.label()).get(), PRESENTATION.shortcutText(action));
            }
            html.append("</table>");
        }
        html.append("</td></tr></table></body></html>");
        return html.toString();
    }

    private static void helpRow(StringBuilder html, String label, String key) {
        html.append("<tr><td>").append(escapeHtml(label)).append("</td><td class='k'>")
                .append(escapeHtml(key)).append("</td></tr>");
    }

    private static String escapeHtml(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private void toggleHelp() {
        helpVisible = !helpVisible;
        helpPanel.setVisible(helpVisible);
        bottomPanel.setVisible(!helpVisible);
        if (helpVisible) {
            helpText.setText(helpHtml());
            helpText.setCaretPosition(0);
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

    /** Covers the remembered display, falling back to the one the owner lives on. */
    private void coverScreen() {
        GraphicsDevice device = rememberedDisplay();
        if (device == null) {
            Window owner = getOwner();
            if (owner != null && owner.getGraphicsConfiguration() != null) {
                device = owner.getGraphicsConfiguration().getDevice();
            }
        }
        if (device == null) {
            device = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice();
        }
        moveToDisplay(device);
    }

    /** Moves the viewer to the next display and remembers it for the next playback. */
    @Override
    public void switchDisplay() {
        GraphicsDevice[] devices = GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices();
        if (devices.length < 2) {
            return;
        }
        GraphicsDevice current = getGraphicsConfiguration() == null ? null : getGraphicsConfiguration().getDevice();
        int index = 0;
        for (int i = 0; i < devices.length; i++) {
            if (devices[i].equals(current)) {
                index = i;
                break;
            }
        }
        int next = (index + 1) % devices.length;
        WindowSettings.get().videoDisplay.set(devices[next].getIDstring());
        moveToDisplay(devices[next]);
        toast("ディスプレイ " + (next + 1) + " に移動しました");
    }

    /** The display stored by the last switch, or null when it is unset or no longer attached. */
    private static GraphicsDevice rememberedDisplay() {
        String id = WindowSettings.get().videoDisplay.get();
        if (id == null || id.isBlank()) {
            return null;
        }
        for (GraphicsDevice device : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
            if (id.equals(device.getIDstring())) {
                return device;
            }
        }
        return null;
    }

    private void moveToDisplay(GraphicsDevice device) {
        setBounds(device.getDefaultConfiguration().getBounds());
        setAlwaysOnTop(true);
        stage.revalidate();
        overlay.revalidate();
        setVisible(true);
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
        if (sourceLoader != null) {
            sourceLoader.shutdownNow();
        }
        showCursor();
        images.close();
        videos.close();
        chromeTimer.stop();
        toastTimer.stop();
        clickTimer.stop();
        fadeTimer.stop();
        revealTimer.stop();
        slideshowTimer.stop();
        Window owner = getOwner();
        setVisible(false);
        setAlwaysOnTop(false);
        super.dispose();
        listener.onClose(photo);
        if (owner != null) {
            owner.toFront();
        }
        restoreFocus(owner, focusBeforeOpen);
    }

    /**
     * Returns keyboard focus to the component that opened the viewer once the owner window is
     * active again. The request is deferred because the owner cannot take focus in the same event
     * as the dialog's disposal on every platform.
     */
    private static void restoreFocus(Window owner, Component preferred) {
        if (owner == null) {
            return;
        }
        Component target = preferred != null && preferred.isShowing() ? preferred : owner;
        SwingUtilities.invokeLater(() -> {
            if (!target.isShowing()) {
                return;
            }
            if (owner instanceof Frame frame) {
                frame.toFront();
            }
            if (!target.requestFocusInWindow()) {
                // Windows may still be activating the owner, so try again on the next pass.
                SwingUtilities.invokeLater(target::requestFocusInWindow);
            }
        });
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
