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

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;

import javax.swing.JComponent;
import javax.swing.SwingUtilities;

import freja.media.Photo;
import freja.media.store.Archives;
import freja.media.store.Exif;
import freja.util.ImageTransforms;
import imagify.Imagify;
import laevatain.preference.Theme;

/**
 * The image side of {@link ViewerWindow}: decodes a photo, draws it with fit or zoom, and pans it
 * with the mouse. It knows nothing about video or window chrome.
 */
final class ImageViewer implements ViewerContent {

    private final ViewerHost host;

    private final Canvas canvas = new Canvas();

    private final ExecutorService loader = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "freja-image-viewer");
        thread.setDaemon(true);
        return thread;
    });

    /** Prefetch runs on its own thread so it never delays the photo being shown. */
    private final ExecutorService prefetchLoader = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "freja-image-prefetch");
        thread.setDaemon(true);
        return thread;
    });

    private Function<Photo, BufferedImage> placeholderProvider;

    private Function<Photo, BufferedImage> displayProvider;

    private Photo photo;

    private BufferedImage image;

    /** A display-sized copy used for painting, so repaints never rescale the full original. */
    private BufferedImage displayImage;

    private Photo loadedPhoto;

    private String errorTitle;

    private String error;

    private final Set<Photo> unreadable = ConcurrentHashMap.newKeySet();

    private final Set<Photo> pendingPrefetch = ConcurrentHashMap.newKeySet();

    private final Map<Long, BufferedImage> placeholders = new ConcurrentHashMap<>();

    private final Set<Long> missingPlaceholders = ConcurrentHashMap.newKeySet();

    private boolean fit = true;

    private double zoom = 1;

    private Point dragStart;

    private double panX;

    private double panY;

    private double panStartX;

    private double panStartY;

    private long generation;

    /** Up to three decoded frames on each side of the current one. */
    private static final int PREFETCH_LIMIT = 49;

    private final Map<Photo, BufferedImage> prefetched = new LinkedHashMap<>(64, 0.75f, true);

    /** The current sliding window of photos worth keeping decoded. */
    private volatile Set<Photo> prefetchWindow = Set.of();

    private boolean closed;

    ImageViewer(ViewerHost host, Function<Photo, BufferedImage> placeholderProvider,
            Function<Photo, BufferedImage> displayProvider) {
        this.host = host;
        this.placeholderProvider = placeholderProvider == null ? photo -> null : placeholderProvider;
        this.displayProvider = displayProvider == null ? photo -> null : displayProvider;
        canvas.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                dragStart = event.getPoint();
                panStartX = panX;
                panStartY = panY;
            }

            @Override
            public void mouseReleased(MouseEvent event) {
                dragStart = null;
            }
        });
        canvas.addMouseMotionListener(new MouseAdapter() {
            @Override
            public void mouseDragged(MouseEvent event) {
                if (dragStart != null && !fit) {
                    panX = panStartX + event.getX() - dragStart.x;
                    panY = panStartY + event.getY() - dragStart.y;
                    canvas.repaint();
                }
            }
        });
        canvas.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent event) {
                if (fit) {
                    panX = 0;
                    panY = 0;
                }
                canvas.repaint();
            }
        });
    }

    void placeholderProvider(Function<Photo, BufferedImage> provider) {
        this.placeholderProvider = provider == null ? photo -> null : provider;
    }

    @Override
    public JComponent component() {
        return canvas;
    }

    @Override
    public void show(Photo target, long token) {
        generation = token;
        photo = target;
        errorTitle = null;
        error = null;
        if (target.equals(loadedPhoto)) {
            resetView();
            canvas.repaint();
            host.ready();
            return;
        }
        // A frame decoded ahead of time is used without touching the loader queue.
        BufferedImage ahead = takePrefetched(target);
        if (ahead != null) {
            image = ahead;
            displayImage = ahead;
            loadedPhoto = target;
            errorTitle = null;
            error = null;
            resetView();
            canvas.repaint();
            host.ready();
            return;
        }
        // Keep the current frame and its transform until the replacement is ready.
        canvas.repaint();
        loader.execute(() -> {
            // A folder may supply a display-sized image directly; no full decode is needed.
            try {
                BufferedImage prepared = displayProvider.apply(target);
                if (prepared != null) {
                    SwingUtilities.invokeLater(() -> {
                        if (token == generation && !closed) {
                            image = prepared;
                            displayImage = prepared;
                            loadedPhoto = target;
                            errorTitle = null;
                            error = null;
                            resetView();
                            canvas.repaint();
                            host.ready();
                        }
                    });
                    return;
                }
            } catch (RuntimeException ignored) {
                // Fall back to the original image.
            }
            BufferedImage loaded = null;
            String failure = null;
            if (!unreadable.contains(target)) {
                try {
                    loaded = loadImage(target);
                } catch (IOException | RuntimeException | Error e) {
                    unreadable.add(target);
                    failure = e.getMessage() == null ? "画像を読み込めません" : e.getMessage();
                }
            }
            if (loaded == null && unreadable.contains(target)) {
                BufferedImage fallback = placeholder(target);
                if (fallback != null) {
                    loaded = fallback;
                    failure = null;
                } else if (failure == null) {
                    failure = "画像を読み込めません";
                }
            }
            BufferedImage result = loaded;
            String message = failure;
            SwingUtilities.invokeLater(() -> {
                if (token != generation || closed) {
                    return;
                }
                errorTitle = message == null ? null : "画像を読み込めません";
                error = message;
                image = result;
                displayImage = prepare(result);
                loadedPhoto = image == null ? null : target;
                resetView();
                canvas.repaint();
                host.ready();
            });
        });
    }

    /** Moves the cache window; entries outside it are dropped immediately. */
    void prefetchWindow(java.util.Collection<Photo> photos) {
        prefetchWindow = photos == null ? Set.of() : Set.copyOf(photos);
        synchronized (this) {
            prefetched.keySet().removeIf(photo -> !prefetchWindow.contains(photo));
        }
    }

    /** Decodes one photo of the current window on the prefetch thread. */
    @Override
    public void prefetch(Photo photo) {
        if (photo == null || closed || !prefetchWindow.contains(photo) || photo.equals(loadedPhoto)
                || unreadable.contains(photo)) {
            return;
        }
        if (hasPrefetched(photo) || photo.equals(this.photo) || !pendingPrefetch.add(photo)) {
            return;
        }
        prefetchLoader.execute(() -> {
            try {
                if (closed || !prefetchWindow.contains(photo) || photo.equals(loadedPhoto)) {
                    return;
                }
                try {
                    BufferedImage decoded = displayProvider.apply(photo);
                    if (decoded == null) {
                        decoded = loadImage(photo);
                    }
                    if (!closed && decoded != null) {
                        rememberPrefetched(photo, prepare(decoded));
                    }
                } catch (IOException | RuntimeException | Error e) {
                    unreadable.add(photo);
                }
            } finally {
                pendingPrefetch.remove(photo);
            }
        });
    }

    private synchronized boolean hasPrefetched(Photo photo) {
        return prefetched.containsKey(photo);
    }

    /** Takes a decoded frame out of the cache when the matching photo is shown. */
    private synchronized BufferedImage takePrefetched(Photo target) {
        BufferedImage image = prefetched.remove(target);
        return image;
    }

    /** Keeps the cache bounded, dropping the least recently used frame. */
    private synchronized void rememberPrefetched(Photo photo, BufferedImage image) {
        prefetched.put(photo, image);
        while (prefetched.size() > PREFETCH_LIMIT) {
            Photo oldest = prefetched.keySet().iterator().next();
            prefetched.remove(oldest);
        }
    }

    private synchronized void clearPrefetched() {
        prefetched.clear();
    }

    /** Drops any in-progress decode while keeping the displayed frame. */
    void cancelPendingLoad() {
        generation++;
    }

    void showError(String title, String detail) {
        stop();
        errorTitle = title;
        error = detail;
        canvas.repaint();
    }

    @Override
    public void stop() {
        cancelPendingLoad();
        clearPrefetched();
        prefetchWindow = Set.of();
        image = null;
        displayImage = null;
        loadedPhoto = null;
        photo = null;
        errorTitle = null;
        error = null;
    }

    @Override
    public void close() {
        closed = true;
        generation++;
        clearPrefetched();
        prefetchWindow = Set.of();
        displayImage = null;
        loader.shutdownNow();
        prefetchLoader.shutdownNow();
    }

    @Override
    public void zoomBy(double factor) {
        if (image == null) {
            return;
        }
        double current = fit ? fitScale() : zoom;
        fit = false;
        zoom = Math.max(0.05, Math.min(8, current * factor));
        canvas.repaint();
    }

    @Override
    public void setFit() {
        fit = true;
        zoom = image == null ? 1 : fitScale();
        panX = 0;
        panY = 0;
        canvas.repaint();
    }

    private void resetView() {
        fit = true;
        zoom = 1;
        dragStart = null;
        panX = 0;
        panY = 0;
    }

    private double fitScale() {
        BufferedImage drawn = displayImage == null ? image : displayImage;
        if (drawn == null) {
            return 1;
        }
        double width = Math.max(100, canvas.getWidth() - 80);
        double height = Math.max(100, canvas.getHeight() - 60);
        return Math.min(2.5, Math.min(width / drawn.getWidth(), height / drawn.getHeight()));
    }

    private static BufferedImage loadImage(Photo photo) throws IOException {
        byte[] encoded = Archives.read(photo);
        int orientation = photo.catalogued() ? photo.orientation() : Exif.read(encoded).orientation();
        return ImageTransforms.orient(Imagify.read(encoded).toBufferedImage(), orientation);
    }

    /**
     * Returns the stored placeholder for a photo, decoding it once and remembering the result.
     *
     * @param photo an unreadable photo
     * @return the placeholder image, or null when the catalog has none
     */
    /** Builds a display-ready copy; painting then only performs a cheap final scale. */
    private BufferedImage prepare(BufferedImage source) {
        if (source == null) {
            return null;
        }
        int edge = Math.max(800, Math.max(canvas.getWidth(), canvas.getHeight()) * 2);
        return ImageTransforms.downscale(source, edge);
    }

    private BufferedImage placeholder(Photo photo) {
        if (!photo.catalogued()) {
            return null;
        }
        long id = photo.id();
        if (missingPlaceholders.contains(id)) {
            return null;
        }
        BufferedImage cached = placeholders.get(id);
        if (cached != null) {
            return cached;
        }
        BufferedImage loaded;
        try {
            loaded = placeholderProvider.apply(photo);
        } catch (RuntimeException e) {
            loaded = null;
        }
        if (loaded == null) {
            missingPlaceholders.add(id);
            return null;
        }
        placeholders.put(id, loaded);
        return loaded;
    }

    private final class Canvas extends JComponent {

        Canvas() {
            setBackground(Theme.VIEWER);
            setOpaque(true);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                g.setColor(Theme.VIEWER);
                g.fillRect(0, 0, getWidth(), getHeight());
                if (image == null) {
                    if (errorTitle != null) {
                        paintCentered(g, errorTitle, new Color(0xC9CDD3));
                        if (error != null) {
                            paintCentered(g, error, new Color(0x777D86), 24);
                        }
                    } else if (photo == null) {
                        paintCentered(g, "写真を選択してください", Theme.FAINT);
                    }
                    return;
                }
                BufferedImage drawn = displayImage == null ? image : displayImage;
                double scale = fit ? fitScale() : zoom;
                int w = Math.max(1, (int) Math.round(drawn.getWidth() * scale));
                int h = Math.max(1, (int) Math.round(drawn.getHeight() * scale));
                int x = (getWidth() - w) / 2 + (int) Math.round(panX);
                int y = (getHeight() - h) / 2 + (int) Math.round(panY);
                g.setColor(new Color(0, 0, 0, 130));
                g.fillRoundRect(x + 6, y + 10, w, h, 8, 8);
                g.drawImage(drawn, x, y, w, h, null);
            } finally {
                g.dispose();
            }
        }

        private void paintCentered(Graphics2D g, String text, Color color) {
            paintCentered(g, text, color, 0);
        }

        private void paintCentered(Graphics2D g, String text, Color color, int offsetY) {
            g.setFont(Theme.font(Font.PLAIN, 13));
            g.setColor(color);
            int width = g.getFontMetrics().stringWidth(text);
            g.drawString(text, (getWidth() - width) / 2, getHeight() / 2 + offsetY);
        }
    }
}
