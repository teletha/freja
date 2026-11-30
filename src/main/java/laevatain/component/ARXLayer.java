/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.component;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.KeyboardFocusManager;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

import javax.swing.AbstractAction;
import javax.swing.ActionMap;
import javax.swing.InputMap;
import javax.swing.JComponent;
import javax.swing.JLayeredPane;
import javax.swing.JRootPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

import com.formdev.flatlaf.util.Animator;
import com.formdev.flatlaf.util.CubicBezierEasing;

/**
 * A reusable home for lightweight overlays such as popups, toasts and dialogs.
 * <p>
 * The layer hosts a component in the owning window's {@link JLayeredPane}, animates it in and
 * out, and owns every listener and key binding it installs. All of that lives in a per-opening
 * {@code Session} that is created on {@link #show()} and discarded when the overlay is gone, so
 * a dismissal always leaves the layer able to open again. Everything runs on the calling (EDT)
 * thread.
 * </p>
 * <p>
 * {@link #isShowing()} turns {@code false} as soon as {@link #close()} is called, even while the
 * close animation is still running. Calling {@link #show()} in that window reverses the animation
 * from where it currently is.
 * </p>
 */
public final class ARXLayer {

    private static final AtomicLong IDS = new AtomicLong();

    private static final KeyStroke ESCAPE = KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0);

    /** Presets for the soft edge drawn behind the panel. */
    public enum Shadow {
        NONE(0), SMALL(4), MEDIUM(8), LARGE(12);

        private final int size;

        Shadow(int size) {
            this.size = size;
        }

        int size() {
            return size;
        }
    }

    private final Component owner;

    private final JComponent content;

    private final String actionKey = "arx-layer-escape-" + IDS.incrementAndGet();

    // ---- configuration ----

    private Supplier<Rectangle> bounds = () -> null;

    private int layer = JLayeredPane.POPUP_LAYER;

    private int duration = 160;

    private int animateX;

    private int animateY;

    private int round = 8;

    private Shadow shadow = Shadow.SMALL;

    private Color background = new Color(24, 24, 24);

    private boolean outsideClick = true;

    private boolean closeOnEscape = true;

    // ---- runtime state ----

    /** User intent: true from show() until close(). */
    private boolean showing;

    /** Animation progress, 0 = hidden, 1 = fully shown. */
    private float progress;

    /** Non-null while the overlay is attached to a window (including the close animation). */
    private Session session;

    private Animator animator;

    /** Invalidates callbacks of animations that were superseded. */
    private int generation;

    /**
     * @param owner the component whose window hosts the overlay
     * @param content the component drawn inside the overlay
     */
    public ARXLayer(Component owner, JComponent content) {
        if (owner == null || content == null) {
            throw new IllegalArgumentException("owner and content are required");
        }
        this.owner = owner;
        this.content = content;
        // The surface paints the background; an opaque child would hide it.
        content.setOpaque(false);
    }

    // ------------------------------------------------------------------
    // configuration
    // ------------------------------------------------------------------

    /**
     * Supplies the surface bounds in layered-pane coordinates, recomputed on show and resize. When
     * the supplier is absent or returns {@code null} the content is centered at its preferred size.
     */
    public ARXLayer bounds(Supplier<Rectangle> supplier) {
        bounds = supplier == null ? () -> null : supplier;
        return this;
    }

    /** Sets the JLayeredPane layer used by the surface (the click shield sits just below it). */
    public ARXLayer layer(int layer) {
        this.layer = layer;
        return this;
    }

    /** Sets the open/close animation duration in milliseconds; 0 disables animation. */
    public ARXLayer duration(int milliseconds) {
        duration = Math.max(0, milliseconds);
        return this;
    }

    /** Sets how far the surface travels while animating. */
    public ARXLayer animateDistance(int x, int y) {
        animateX = x;
        animateY = y;
        return this;
    }

    /** Sets the corner radius of the surface background. */
    public ARXLayer round(int pixels) {
        round = Math.max(0, pixels);
        return this;
    }

    /** Sets the shadow preset drawn around the surface. */
    public ARXLayer shadow(Shadow shadow) {
        this.shadow = shadow == null ? Shadow.NONE : shadow;
        return this;
    }

    /** Sets the surface background colour; alpha is honoured for translucent overlays. */
    public ARXLayer background(Color color) {
        background = color == null ? new Color(0, 0, 0, 0) : color;
        return this;
    }

    /** Sets whether a click outside the surface dismisses the overlay. */
    public ARXLayer dismissOnOutsideClick(boolean dismiss) {
        outsideClick = dismiss;
        return this;
    }

    /** Sets whether Escape dismisses the overlay. */
    public ARXLayer closeOnEscape(boolean close) {
        closeOnEscape = close;
        return this;
    }

    // ------------------------------------------------------------------
    // lifecycle
    // ------------------------------------------------------------------

    /** Shows the overlay. Does nothing if it is already open or the owner is not in a window. */
    public void show() {
        if (showing) {
            return;
        }
        JRootPane root = SwingUtilities.getRootPane(owner);
        if (root == null) {
            return;
        }
        showing = true;
        if (session == null) {
            session = new Session(root);
        }
        animateTo(1f);
    }

    /** Closes the overlay with its close animation. Safe to call when it is not open. */
    public void close() {
        if (!showing) {
            return;
        }
        showing = false;
        animateTo(0f);
    }

    /** Closes the overlay immediately, without waiting for the animation. */
    public void closeImmediately() {
        if (session == null) {
            return;
        }
        showing = false;
        dispose();
    }

    /** @return true from {@link #show()} until {@link #close()} is called */
    public boolean isShowing() {
        return showing;
    }

    /** @return the content component held by this layer */
    public JComponent content() {
        return content;
    }

    // ------------------------------------------------------------------
    // animation
    // ------------------------------------------------------------------

    private void animateTo(float target) {
        cancelAnimation();

        float start = progress;
        if (duration == 0 || start == target) {
            progress = target;
            repaintSurface();
            settle();
            return;
        }

        int token = generation;
        // Reversing midway only needs the remaining distance, so scale the time accordingly.
        int time = Math.max(1, Math.round(duration * Math.abs(target - start)));

        Animator created = new Animator(time, new Animator.TimingTarget() {
            @Override
            public void begin() {
            }

            @Override
            public void timingEvent(float fraction) {
                if (token == generation) {
                    progress = start + (target - start) * fraction;
                    repaintSurface();
                }
            }

            @Override
            public void end() {
                if (token == generation) {
                    animator = null;
                    progress = target;
                    repaintSurface();
                    settle();
                }
            }
        });
        created.setInterpolator(CubicBezierEasing.STANDARD_EASING);
        animator = created;
        created.start();
    }

    /** Stops the running animation; its callbacks become no-ops even if stop() fires end(). */
    private void cancelAnimation() {
        generation++;
        Animator running = animator;
        animator = null;
        if (running != null && running.isRunning()) {
            running.stop();
        }
    }

    /** Called once an animation has reached its target. */
    private void settle() {
        if (!showing) {
            dispose();
        }
    }

    private void dispose() {
        cancelAnimation();
        Session old = session;
        session = null;
        progress = 0f;
        if (old != null) {
            old.uninstall();
        }
    }

    private void repaintSurface() {
        if (session != null) {
            session.surface.repaint();
        }
    }

    // ------------------------------------------------------------------
    // per-opening resources
    // ------------------------------------------------------------------

    /** Everything that exists only while the overlay is attached to a window. */
    private final class Session {

        private final JRootPane root;

        private final JLayeredPane layeredPane;

        private final Surface surface = new Surface();

        private final JComponent shield = new JComponent() {
            @Override
            public boolean contains(int x, int y) {
                return true;
            }
        };

        private final ComponentAdapter resizeListener = new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent event) {
                layout();
            }
        };

        private final Component previousFocus;

        /** The Escape binding that was in place before ours, restored on uninstall. */
        private final Object previousBinding;

        Session(JRootPane root) {
            this.root = root;
            this.layeredPane = root.getLayeredPane();

            shield.addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent event) {
                    if (outsideClick && !surface.getBounds().contains(event.getPoint())) {
                        close();
                        event.consume();
                    }
                }
            });

            layout();
            layeredPane.add(shield, Integer.valueOf(layer - 1));
            layeredPane.add(surface, Integer.valueOf(layer));
            layeredPane.addComponentListener(resizeListener);

            InputMap inputs = root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
            previousBinding = inputs.get(ESCAPE);
            inputs.put(ESCAPE, actionKey);
            root.getActionMap().put(actionKey, new AbstractAction() {
                @Override
                public boolean isEnabled() {
                    // A disabled action leaves the key event unconsumed for others.
                    return closeOnEscape;
                }

                @Override
                public void actionPerformed(ActionEvent event) {
                    close();
                }
            });

            previousFocus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            content.requestFocusInWindow();
        }

        void layout() {
            Rectangle area = bounds.get();
            if (area == null) {
                int pad = shadow.size();
                Dimension size = content.getPreferredSize();
                int width = size.width + pad;
                int height = size.height + pad;
                area = new Rectangle((layeredPane.getWidth() - width) / 2, (layeredPane.getHeight() - height) / 2, width, height);
            }
            surface.setBounds(area);
            surface.doLayout();
            shield.setBounds(0, 0, layeredPane.getWidth(), layeredPane.getHeight());
        }

        void uninstall() {
            Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            boolean restoreFocus = focus != null && SwingUtilities.isDescendingFrom(focus, content);

            layeredPane.removeComponentListener(resizeListener);
            surface.remove(content); // leave the content reusable
            layeredPane.remove(surface);
            layeredPane.remove(shield);
            layeredPane.revalidate();
            layeredPane.repaint();

            InputMap inputs = root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
            ActionMap actions = root.getActionMap();
            if (actionKey.equals(inputs.get(ESCAPE))) {
                // Hand Escape back to whichever layer (if any) was underneath us.
                if (previousBinding != null && actions.get(previousBinding) != null) {
                    inputs.put(ESCAPE, previousBinding);
                } else {
                    inputs.remove(ESCAPE);
                }
            }
            actions.remove(actionKey);

            // Only pull focus back if the user had not already moved it elsewhere.
            if (restoreFocus && previousFocus != null && previousFocus.isShowing()) {
                previousFocus.requestFocusInWindow();
            }
        }
    }

    // ------------------------------------------------------------------
    // surface
    // ------------------------------------------------------------------

    /** The animated, rounded panel. Painting is done directly so alpha reaches the children too. */
    private final class Surface extends JComponent {

        Surface() {
            setOpaque(false);
            add(content);
        }

        @Override
        public void doLayout() {
            int pad = shadow.size();
            content.setBounds(0, 0, Math.max(0, getWidth() - pad), Math.max(0, getHeight() - pad));
        }

        @Override
        public void paint(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                float p = Math.max(0f, Math.min(1f, progress));
                g.setComposite(AlphaComposite.SrcOver.derive(p));
                g.translate(Math.round(animateX * (1f - p)), Math.round(animateY * (1f - p)));
                super.paint(g);
            } finally {
                g.dispose();
            }
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            int pad = shadow.size();
            int width = getWidth() - pad;
            int height = getHeight() - pad;
            if (width <= 0 || height <= 0) {
                return;
            }

            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

                g.setColor(new Color(0, 0, 0, 16));
                for (int offset = pad; offset > 0; offset--) {
                    g.fill(new RoundRectangle2D.Float(offset, offset, width, height, round, round));
                }

                g.setColor(background);
                g.fill(new RoundRectangle2D.Float(0, 0, width, height, round, round));
            } finally {
                g.dispose();
            }
        }
    }
}