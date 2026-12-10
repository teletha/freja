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

import javax.swing.JComponent;

import freja.media.Photo;

/**
 * One media implementation inside {@link ViewerWindow}. Images and videos share the navigation,
 * chrome and keyboard handling of the window, but load and draw their media differently.
 */
interface ViewerContent {

    /**
     * Returns the component which fills the window.
     *
     * @return the media surface
     */
    JComponent component();

    /**
     * Returns the optional strip which belongs under the media, e.g. video transport controls.
     *
     * @return the controls, or null for images
     */
    default JComponent controls() {
        return null;
    }

    /**
     * Starts showing a photo.
     *
     * @param photo the photo to show
     * @param token the window's navigation token; stale results are discarded
     */
    void show(Photo photo, long token);

    /** Decodes the following photo in advance so navigation feels immediate. */
    default void prefetch(Photo photo) {
    }

    /** Stops the current media without discarding the component. */
    void stop();

    /** Releases every resource. The component must not be used afterwards. */
    void close();

    /**
     * Whether this content is a video.
     *
     * @return true for videos
     */
    default boolean video() {
        return false;
    }

    /**
     * Whether video playback is currently paused.
     *
     * @return true when paused; images always return false
     */
    default boolean paused() {
        return false;
    }

    /**
     * Whether the user is holding a control which must keep the overlay visible.
     *
     * @return true while scrubbing or dragging
     */
    default boolean interacting() {
        return false;
    }

    default void togglePlayback() {
    }

    default void zoomBy(double factor) {
    }

    default void setFit() {
    }

    default void jump(double seconds) {
    }

    default void jumpChapter(int delta) {
    }

    default void changeVolume(int delta) {
    }

    default void toggleMute() {
    }

    default void toggleSubtitle() {
    }

    default void changeSpeed(double delta) {
    }

    default void seekToPercent(int percent) {
    }

    /** Drops transient hover state when the overlay hides. */
    default void clearPreview() {
    }
}
