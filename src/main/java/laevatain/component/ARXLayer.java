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
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.KeyboardFocusManager;
import java.awt.RenderingHints;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Supplier;

import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JLayeredPane;
import javax.swing.JRootPane;
import javax.swing.KeyStroke;
import javax.swing.RootPaneContainer;
import javax.swing.SwingUtilities;

import com.formdev.flatlaf.util.Animator;
import com.formdev.flatlaf.util.CubicBezierEasing;

/**
 * A reusable home for lightweight overlays such as popups, toasts and dialogs.
 * <p>
 * The layer adds a component to the owning window's {@link JLayeredPane}, animates it in and out,
 * and owns every listener it installs. State is a single {@code showing} flag: unlike a modal
 * dialog there is no external id registry, so a dismissal always leaves the layer able to open
 * again. Everything runs on the calling (EDT) thread, so there is no deferred registration race.
 * </p>
 */
public final class ARXLayer {

    private static final String ESCAPE_ACTION = "arx-layer-escape";

    private static final KeyStroke ESCAPE_KEY = KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0);

    private static final List<ARXLayer> ACTIVE = new ArrayList<>();

    private static final Map<JRootPane, Integer> ESCAPE_USERS = new WeakHashMap<>();

    private static final AbstractAction ESCAPE_HANDLER = new AbstractAction() {
        @Override
        public void actionPerformed(ActionEvent event) {
            for (int i = ACTIVE.size() - 1; i >= 0; i--) {
                ARXLayer layer = ACTIVE.get(i);
                if (layer.closeOnEscape) {
                    layer.close();
                    return;
                }
            }
        }
    };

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

    private final ComponentAdapter resizeListener = new ComponentAdapter() {
        @Override
        public void componentResized(ComponentEvent event) {
            updateBounds();
        }
    };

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

    private JLayeredPane layeredPane;

    private JRootPane keyRoot;

    private Surface surface;

    private JComponent shield;

    private Animator animator;

    private Component previousFocus;

    private boolean showing;

    private boolean installed;

    private boolean opening = true;

    private float progress;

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

    /** Supplies the surface bounds in layered-pane coordinates, recomputed on show and resize. */
    public ARXLayer bounds(Supplier<Rectangle> supplier) {
        this.bounds = supplier == null ? () -> null : supplier;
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
        this.background = color == null ? new Color(0, 0, 0, 0) : color;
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

    /** Shows the overlay, or restarts its animation if it is already open. */
    public void show() {
        if (showing || rootPane(owner) == null) {
            return;
        }
        showing = true;
        if (!installed) {
            install();
        }
        animate(true);
    }

    /** Closes the overlay with its close animation. Safe to call when it is not open. */
    public void close() {
        if (!showing) {
            return;
        }
        showing = false;
        animate(false);
    }

    /** Closes the overlay immediately, without waiting for the animation. */
    public void closeImmediately() {
        if (!showing) {
            return;
        }
        showing = false;
        finishClose();
    }

    /** @return true while the overlay is open (including its close animation) */
    public boolean isShowing() {
        return showing;
    }

    /** @return the content component held by this layer */
    public JComponent content() {
        return content;
    }

    private void install() {
        JRootPane root = rootPane(owner).getRootPane();
        layeredPane = root.getLayeredPane();
        surface = new Surface();

        shield = new JComponent() {
            @Override
            public boolean contains(int x, int y) {
                return true;
            }
        };
        shield.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                if (!outsideClick || surface == null || !isTopDismissible()) {
                    return;
                }
                Rectangle area = surface.getBounds();
                if (!area.contains(event.getPoint())) {
                    close();
                    event.consume();
                }
            }
        });

        updateBounds();
        layeredPane.add(shield, Integer.valueOf(layer - 1));
        layeredPane.add(surface, Integer.valueOf(layer));
        layeredPane.addComponentListener(resizeListener);

        keyRoot = root;
        ACTIVE.add(this);
        int users = ESCAPE_USERS.getOrDefault(keyRoot, 0);
        if (users == 0) {
            keyRoot.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(ESCAPE_KEY, ESCAPE_ACTION);
            keyRoot.getActionMap().put(ESCAPE_ACTION, ESCAPE_HANDLER);
        }
        ESCAPE_USERS.put(keyRoot, users + 1);

        previousFocus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        content.requestFocusInWindow();
        installed = true;
    }

    /** Only the newest dismissible layer on this window reacts to an outside click. */
    private boolean isTopDismissible() {
        for (int i = ACTIVE.size() - 1; i >= 0; i--) {
            ARXLayer candidate = ACTIVE.get(i);
            if (candidate.outsideClick && candidate.layeredPane == layeredPane) {
                return candidate == this;
            }
        }
        return true;
    }

    private void updateBounds() {
        if (layeredPane == null || surface == null) {
            return;
        }
        Rectangle area = bounds.get();
        if (area != null) {
            surface.setBounds(area);
            surface.doLayout();
        }
        if (shield != null) {
            shield.setBounds(0, 0, layeredPane.getWidth(), layeredPane.getHeight());
        }
    }

    private void animate(boolean open) {
        opening = open;
        if (duration == 0) {
            progress = open ? 1f : 0f;
            if (surface != null) {
                surface.repaint();
            }
            if (!showing && installed) {
                finishClose();
            }
            return;
        }
        if (animator == null) {
            animator = new Animator(duration, new Animator.TimingTarget() {
                @Override
                public void begin() {
                }

                @Override
                public void timingEvent(float value) {
                    progress = opening ? value : 1f - value;
                    if (surface != null) {
                        surface.repaint();
                    }
                }

                @Override
                public void end() {
                    if (!showing && installed) {
                        finishClose();
                    } else if (surface != null) {
                        surface.repaint();
                    }
                }
            });
            animator.setInterpolator(CubicBezierEasing.STANDARD_EASING);
        } else if (animator.isRunning()) {
            animator.stop();
        }
        animator.setDuration(duration);
        progress = open ? 0f : 1f;
        animator.start();
    }

    private void finishClose() {
        if (animator != null && animator.isRunning()) {
            animator.stop();
        }
        if (layeredPane != null) {
            layeredPane.removeComponentListener(resizeListener);
            if (surface != null) {
                layeredPane.remove(surface);
            }
            if (shield != null) {
                layeredPane.remove(shield);
            }
            layeredPane.revalidate();
            layeredPane.repaint();
        }
        ACTIVE.remove(this);
        if (keyRoot != null) {
            int users = ESCAPE_USERS.getOrDefault(keyRoot, 1) - 1;
            if (users <= 0) {
                keyRoot.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).remove(ESCAPE_KEY);
                keyRoot.getActionMap().remove(ESCAPE_ACTION);
                ESCAPE_USERS.remove(keyRoot);
            } else {
                ESCAPE_USERS.put(keyRoot, users);
            }
        }
        installed = false;
        layeredPane = null;
        keyRoot = null;
        surface = null;
        shield = null;
        if (previousFocus != null && previousFocus.isShowing()) {
            previousFocus.requestFocusInWindow();
        }
        previousFocus = null;
    }

    private static RootPaneContainer rootPane(Component component) {
        for (Component current = component; current != null; current = current.getParent()) {
            if (current instanceof RootPaneContainer container) {
                return container;
            }
        }
        return null;
    }

    /** The animated, rounded panel. Painting is done directly so alpha reaches the children too. */
    private final class Surface extends JComponent {

        Surface() {
            setOpaque(true);
            setBackground(new Color(0, 0, 0, 0));
            add(content);
        }

        @Override
        public void doLayout() {
            int padding = shadow.size();
            content.setBounds(0, 0, Math.max(0, getWidth() - padding), Math.max(0, getHeight() - padding));
        }

        @Override
        public void paint(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setComposite(AlphaComposite.SrcOver.derive(Math.max(0f, Math.min(1f, progress))));
                g.translate(Math.round(animateX * (1f - progress)), Math.round(animateY * (1f - progress)));
                super.paint(g);
            } finally {
                g.dispose();
            }
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int width = getWidth() - shadow.size();
                int height = getHeight() - shadow.size();
                if (width <= 0 || height <= 0) {
                    return;
                }
                for (int offset = shadow.size(); offset > 0; offset--) {
                    g.setColor(new Color(0, 0, 0, 16));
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
