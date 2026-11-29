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

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import freja.media.Photo;
import freja.mpv.Mpv;
import freja.mpv.MpvNative;

/**
 * The video side of {@link ViewerWindow}: owns the libmpv instance, feeds the lightweight
 * {@link VideoSurface}, and wires {@link VideoControls} to playback.
 * <p>
 * The player is created and loaded off the UI thread. The first visible frame is the saved
 * position because the file is seeked while still paused, and playback starts afterwards.
 * </p>
 */
final class VideoViewer implements ViewerContent {

    private final ViewerHost host;

    private final VideoSurface surface = new VideoSurface();

    private final VideoControls controls;

    private final ExecutorService loader = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "freja-video-viewer");
        thread.setDaemon(true);
        return thread;
    });

    /** Position saves outlive the decode queue so closing the viewer cannot drop the last one. */
    private final ExecutorService saves = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "freja-video-save");
        thread.setDaemon(true);
        return thread;
    });

    private final Timer progress = new Timer(16, event -> updateProgress());

    private Mpv player;

    /** Identifies the video whose position is being played, not the photo currently on screen. */
    private long playingPhotoId = -1;

    private List<Mpv.Chapter> chapters = List.of();

    private long lastScrubNanos;

    private long generation;

    private boolean closed;

    /** Whether a player is attached and the transport strip may be shown. */
    private volatile boolean ready;

    VideoViewer(ViewerHost host) {
        this.host = host;
        this.controls = new VideoControls(new Actions());
    }

    @Override
    public JComponent component() {
        return surface;
    }

    @Override
    public JComponent controls() {
        return controls;
    }

    /**
     * Whether a video is loaded and its transport strip is usable.
     *
     * @return true once the first video of the current view is playing
     */
    boolean ready() {
        return ready;
    }

    @Override
    public boolean video() {
        return true;
    }

    @Override
    public boolean paused() {
        Mpv current = player;
        if (current == null) {
            return false;
        }
        try {
            return "yes".equals(current.property("pause"));
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Override
    public boolean interacting() {
        return controls.interacting();
    }

    @Override
    public void show(Photo target, long token) {
        stop();
        generation = token;
        ready = false;
        controls.reset();
        controls.title(withoutExtension(target.fileName()));
        surface.error(null);
        // Videos take a while to open; show the window with the black surface instead of waiting.
        host.ready();
        Photo requested = target;
        loader.execute(() -> {
            Mpv created = null;
            String failure = null;
            try {
                if (!MpvNative.isAvailable()) {
                    throw new IllegalStateException("libmpv is not available");
                }
                created = Mpv.openRender(Map.of("config", "no", "pause", "yes", "osc", "no"));
                created.set("sub-visibility", "no");
                created.load(requested.path());
                long saved = host.listener().playbackPosition(requested.id());
                double length = parseSeconds(created.property("duration"));
                if (saved > 0 && length > 0) {
                    double resume = Math.min(saved / 1000.0, Math.max(0, length - 0.5));
                    if (resume > 0) {
                        created.command("seek", Double.toString(resume), "absolute+exact");
                        awaitSeek(created);
                    }
                }
                created.set("pause", "no");
            } catch (Throwable e) {
                if (created != null) {
                    created.close();
                }
                created = null;
                failure = e.getMessage() == null ? "動画を再生できません" : e.getMessage();
            }
            Mpv result = created;
            String message = failure;
            SwingUtilities.invokeLater(() -> {
                if (token != generation || closed) {
                    if (result != null) {
                        result.close();
                    }
                    return;
                }
                if (result == null) {
                    surface.error(message);
                    controls.reset();
                    host.ready();
                    return;
                }
                player = result;
                playingPhotoId = requested.id();
                ready = true;
                surface.play(result);
                controls.title(withoutExtension(requested.fileName()));
                controls.volume(parseInt(result.property("volume"), 100));
                controls.muted("yes".equals(result.property("mute")));
                controls.subtitleVisible(false);
                controls.speed(parseSeconds(result.property("speed")));
                chapters = result.chapters();
                controls.chapters(chapters, parseSeconds(result.property("duration")));
                progress.start();
                updateProgress();
                host.showOverlay();
                host.ready();
            });
        });
    }

    @Override
    public void stop() {
        generation++;
        progress.stop();
        ready = false;
        surface.stop();
        Mpv old = player;
        player = null;
        if (old != null) {
            double position = parseSeconds(old.property("time-pos"));
            double length = parseSeconds(old.property("duration"));
            // A video watched to the end starts from the beginning the next time.
            long millis = length > 0 && position >= length - 0.5 ? 0 : Math.round(position * 1000);
            long id = playingPhotoId;
            playingPhotoId = -1;
            old.close();
            if (id >= 0) {
                saves.execute(() -> host.listener().onPlaybackPosition(id, millis));
            }
        }
        controls.reset();
    }

    @Override
    public void close() {
        closed = true;
        stop();
        // Graceful shutdown lets the last position write finish before the viewer goes away.
        saves.shutdown();
        loader.shutdownNow();
        surface.close();
    }

    @Override
    public void togglePlayback() {
        Mpv current = player;
        if (current == null) {
            return;
        }
        try {
            boolean paused = "yes".equals(current.property("pause"));
            current.set("pause", paused ? "no" : "yes");
            controls.progress(parseSeconds(current.property("time-pos")),
                    parseSeconds(current.property("duration")), !paused);
            host.toast(paused ? "再生" : "一時停止");
        } catch (RuntimeException e) {
            host.toast("再生できません");
        }
    }

    @Override
    public void seekToPercent(int percent) {
        Mpv current = player;
        if (current == null) {
            return;
        }
        double duration = parseSeconds(current.property("duration"));
        if (duration <= 0) {
            return;
        }
        current.command("seek", Double.toString(duration * percent / 100), "absolute+exact");
        host.toast(percent + "%");
    }

    @Override
    public void jump(double seconds) {
        Mpv current = player;
        if (current == null) {
            return;
        }
        double duration = parseSeconds(current.property("duration"));
        double position = parseSeconds(current.property("time-pos"));
        if (duration <= 0) {
            return;
        }
        double target = Math.max(0, Math.min(duration - 0.05, position + seconds));
        current.command("seek", Double.toString(target), "absolute+exact");
        host.toast(seconds < 0 ? "10秒戻る" : "10秒進む");
    }

    /** Moves to the previous or next chapter, showing its title when mpv reports one. */
    @Override
    public void jumpChapter(int delta) {
        Mpv current = player;
        if (current == null) {
            return;
        }
        if (chapters.isEmpty()) {
            host.toast("チャプターがありません");
            return;
        }
        double position = parseSeconds(current.property("time-pos"));
        int index = -1;
        for (int i = 0; i < chapters.size(); i++) {
            if (chapters.get(i).time() <= position + 0.2) {
                index = i;
            }
        }
        int target = Math.max(0, Math.min(chapters.size() - 1, index + delta));
        current.chapter(target);
        Mpv.Chapter chapter = chapters.get(target);
        host.toast(chapter.title().isEmpty() ? "チャプター " + (target + 1) : chapter.title());
    }

    @Override
    public void changeVolume(int delta) {
        Mpv current = player;
        if (current == null) {
            return;
        }
        int level = (int) Math.max(0, Math.min(100, Math.rint(controls.volume()) + delta));
        controls.volume(level);
        current.set("volume", Double.toString(level));
        host.toast("音量 " + level + "%");
    }

    @Override
    public void toggleMute() {
        Mpv current = player;
        if (current == null) {
            return;
        }
        boolean muted = "yes".equals(current.property("mute"));
        current.set("mute", muted ? "no" : "yes");
        controls.muted(!muted);
        host.toast(muted ? "ミュート解除" : "ミュート");
    }

    @Override
    public void toggleSubtitle() {
        Mpv current = player;
        if (current == null) {
            return;
        }
        boolean visible = !"no".equals(current.property("sub-visibility"));
        current.set("sub-visibility", visible ? "no" : "yes");
        controls.subtitleVisible(!visible);
        host.toast(visible ? "字幕 OFF" : "字幕 ON");
    }

    @Override
    public void changeSpeed(double delta) {
        Mpv current = player;
        if (current == null) {
            return;
        }
        double speed = parseSeconds(current.property("speed"));
        if (speed <= 0) {
            speed = 1;
        }
        setSpeed(Math.max(0.25, Math.min(2.0, Math.rint((speed + delta) * 100) / 100)));
    }

    private void setSpeed(double value) {
        Mpv current = player;
        if (current == null) {
            return;
        }
        current.set("speed", Double.toString(value));
        controls.speed(value);
        host.toast(speedLabel(value) + "x");
    }

    private void updateProgress() {
        Mpv current = player;
        if (current == null) {
            return;
        }
        try {
            double position = parseSeconds(current.property("time-pos"));
            double duration = parseSeconds(current.property("duration"));
            boolean paused = "yes".equals(current.property("pause"));
            controls.progress(position, duration, paused);
        } catch (RuntimeException ignored) {
            // A property can be briefly unavailable while a new file is being loaded.
        }
    }

    /**
     * Waits until a seek has really finished, so the first frame shown is the resume position.
     * mpv updates {@code time-pos} the moment the seek is issued while the picture still shows the
     * first frame.
     */
    private static void awaitSeek(Mpv mpv) {
        long deadline = System.nanoTime() + 2_000_000_000L;
        while (System.nanoTime() < deadline) {
            try {
                if (!"yes".equals(mpv.property("seeking"))) {
                    return;
                }
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private static double parseSeconds(String value) {
        try {
            return value == null ? 0 : Double.parseDouble(value.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static int parseInt(String value, int fallback) {
        try {
            return value == null ? fallback : Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static String withoutExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static String speedLabel(double value) {
        return value == Math.rint(value) ? String.format(Locale.ROOT, "%.1f", value)
                : String.format(Locale.ROOT, "%.2f", value);
    }

    /** Connects the transport strip to this viewer. */
    private final class Actions implements VideoControls.Actions {

        @Override
        public void togglePlayback() {
            VideoViewer.this.togglePlayback();
        }

        @Override
        public void moveSection(int delta) {
            host.move(delta);
        }

        @Override
        public void jump(double seconds) {
            VideoViewer.this.jump(seconds);
        }

        @Override
        public void jumpChapter(int delta) {
            VideoViewer.this.jumpChapter(delta);
        }

        @Override
        public void seekPreview(double fraction) {
            Mpv current = player;
            if (current == null) {
                return;
            }
            double duration = parseSeconds(current.property("duration"));
            double target = duration * fraction;
            long now = System.nanoTime();
            if (now - lastScrubNanos >= 60_000_000L) {
                lastScrubNanos = now;
                // Exact seeks keep the picture in step with the knob; throttled so they stay smooth.
                current.command("seek", Double.toString(target), "absolute+exact");
            }
        }

        @Override
        public void seekCommit(double fraction) {
            Mpv current = player;
            if (current == null) {
                return;
            }
            lastScrubNanos = 0;
            double duration = parseSeconds(current.property("duration"));
            current.command("seek", Double.toString(duration * fraction), "absolute+exact");
        }

        @Override
        public void volumeChanged(int level) {
            Mpv current = player;
            if (current != null) {
                current.set("volume", Double.toString(level));
            }
        }

        @Override
        public void toggleMute() {
            VideoViewer.this.toggleMute();
        }

        @Override
        public void toggleSubtitle() {
            VideoViewer.this.toggleSubtitle();
        }

        @Override
        public void speedChanged(double value) {
            VideoViewer.this.setSpeed(value);
        }
    }
}
