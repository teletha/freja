/*
 * Copyright (C) 2026 The FREJA Development Team
 * Copyright (C) 2026 The DIANA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package freja.launcher;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsDevice.WindowTranslucency;
import java.awt.MouseInfo;
import java.awt.PointerInfo;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.Icon;
import javax.swing.ImageIcon;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.LayoutFocusTraversalPolicy;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileSystemView;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.util.UIScale;
import com.sun.jna.Native;
import com.sun.jna.Platform;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.DWORD;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinDef.LPARAM;
import com.sun.jna.platform.win32.WinDef.WORD;
import com.sun.jna.platform.win32.WinDef.WPARAM;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.platform.win32.WinUser.INPUT;
import com.sun.jna.platform.win32.WinUser.KEYBDINPUT;
import com.sun.jna.win32.StdCallLibrary;

import freja.file.WindowsShellExecute;
import freja.setting.LauncherSettings;
import kiss.Disposable;
import kiss.I;
import laevatain.component.ARXTextField;
import laevatain.preference.Icons;
import laevatain.preference.Preferences;
import laevatain.preference.Theme;

/** Diana's keyboard-driven application launcher, owned by Freja's application lifecycle. */
public final class LauncherWindow extends JFrame implements AutoCloseable {

    private enum Command {
        AMAZON("a", "Amazon", "https://www.amazon.co.jp/s?k="),
        CONFIG("config"),
        CONSOLE("console"),
        EXIT("/exit"),
        FILE("file"),
        GOOGLE("g", "Google", "https://www.google.co.jp/search?q="),
        MEDIA("media"),
        SCAN("/scan");

        private final String text;
        private final String site;
        private final String url;

        Command(String text) {
            this(text, "", "");
        }

        Command(String text, String site, String url) {
            this.text = text;
            this.site = site;
            this.url = url;
        }

        private String slashForm() {
            return text.startsWith("/") ? text : "/" + text;
        }

        @Override
        public String toString() {
            return text;
        }
    }

    private record WebSearch(Command command, String query) {
        private String url() {
            return command.url + URLEncoder.encode(query, StandardCharsets.UTF_8);
        }

        @Override
        public String toString() {
            return I.translate("Search {0} for {1}", command.site, query).get();
        }
    }

    private static final Pattern COMMAND_SEPARATOR = Pattern.compile("\\p{javaWhitespace}+");

    private static final int WM_IME_CONTROL = 0x0283;

    private static final int IMC_SETOPENSTATUS = 0x0006;

    private static final int SEARCH_ICON_PADDING = 4;

    private static final Icon EMPTY_ICON = new ImageIcon(new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB));

    private final ARXTextField input = new ARXTextField();

    private final DefaultListModel<Object> matches = new DefaultListModel<>();

    private final JList<Object> results = new JList<>(matches);

    private final JScrollPane scroll = new JScrollPane(results);

    private final JLabel status = new JLabel();

    private final Timer activationRetry = new Timer(25, event -> activate());

    private final Map<Path, Icon> icons = new ConcurrentHashMap<>();

    private final ExecutorService iconLoader = worker("freja-launcher-icons");

    private final ExecutorService launches = worker("freja-launcher-open");

    private final LauncherSettings settings = LauncherSettings.get();

    private final LaunchHistory history;

    private final ApplicationIndex index;

    private final GlobalHotkey hotkey;

    private final Disposable settingsChanges;

    private final Disposable locationChanges;

    private final Consumer<String> openPane;

    private final Runnable exit;

    private boolean hotkeyAvailable = true;

    private boolean launching;

    private boolean closed;

    private final Runnable themeListener = () -> SwingUtilities.invokeLater(() -> {
        if (!closed) {
            applySettings();
        }
    });

    private long activationDeadline;

    private boolean altSent;

    private boolean focusedSinceShow;

    private int presentation;

    public static boolean supported() {
        return Platform.isWindows();
    }

    public LauncherWindow(Consumer<String> openPane, Runnable exit) {
        super("Freja — " + I.translate("Launcher").get());
        this.openPane = openPane;
        this.exit = exit;
        Path data = Preferences.directory().resolve("launcher");
        Path legacy = LauncherSettings.dianaDirectory();
        history = new LaunchHistory(data.resolve("history.txt"), legacy.resolve("history.txt"));
        index = new ApplicationIndex(data.resolve("apps.txt"), legacy.resolve("apps.txt"), settings::locations, history);

        setUndecorated(true);
        setAlwaysOnTop(true);
        setType(Type.UTILITY);
        setDefaultCloseOperation(HIDE_ON_CLOSE);
        if (getGraphicsConfiguration().getDevice().isWindowTranslucencySupported(WindowTranslucency.PERPIXEL_TRANSLUCENT)) {
            setBackground(new Color(0, 0, 0, 0));
        }
        getRootPane().setOpaque(false);
        getLayeredPane().setOpaque(false);
        setFocusTraversalPolicy(new LayoutFocusTraversalPolicy() {
            @Override
            public Component getDefaultComponent(Container container) {
                return input;
            }
        });
        input.getAccessibleContext().setAccessibleName(I.translate("Launcher").get());
        input.putClientProperty(FlatClientProperties.TEXT_FIELD_LEADING_ICON, searchIcon());
        input.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, I.translate("Search applications or enter a command").get());
        input.addActionListener(event -> execute());
        input.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                refresh(false);
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                refresh(false);
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                refresh(false);
            }
        });
        bind("UP", () -> moveSelection(-1));
        bind("DOWN", () -> moveSelection(1));
        bind("ESCAPE", this::hideLauncher);
        input.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.VK_BACK_SPACE && input.getDocument().getLength() == 0) {
                    event.consume();
                }
            }
        });
        input.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent event) {
                disableIme();
            }
        });
        addWindowFocusListener(new WindowAdapter() {
            @Override
            public void windowGainedFocus(WindowEvent event) {
                if (isShowing()) {
                    focusedSinceShow = true;
                    input.requestFocusInWindow();
                }
            }

            @Override
            public void windowLostFocus(WindowEvent event) {
                // An earlier hide can still have a focus-loss event queued when we reopen.
                if (focusedSinceShow) {
                    hideLauncher();
                }
            }
        });

        results.setFocusable(false);
        results.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        results.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int row, boolean selected, boolean focused) {
                super.getListCellRendererComponent(list, value, row, selected, focused);
                putClientProperty("html.disable", true);
                if (value instanceof Path path) {
                    setText(settings.showFullPath.get() ? path.toString() : path.getFileName().toString());
                    setIcon(icon(path));
                }
                return this;
            }
        });
        results.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                int row = results.locationToIndex(event.getPoint());
                if (SwingUtilities.isLeftMouseButton(event) && event.getClickCount() == 2 && row >= 0
                        && results.getCellBounds(row, row).contains(event.getPoint())) {
                    execute();
                }
            }
        });

        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setVisible(false);
        status.putClientProperty("html.disable", true);
        status.setOpaque(true);
        status.setBackground(Theme.SURFACE);
        status.setBorder(BorderFactory.createEmptyBorder(3, 6, 3, 6));
        status.setVisible(false);
        JPanel content = new JPanel(new BorderLayout(0, 6));
        content.setOpaque(false);
        content.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        content.add(input, BorderLayout.NORTH);
        content.add(scroll, BorderLayout.CENTER);
        content.add(status, BorderLayout.SOUTH);
        setContentPane(content);

        applySettings();
        launches.execute(() -> {
            history.load();
            SwingUtilities.invokeLater(() -> refresh(true));
        });
        index.start(() -> refresh(true));
        hotkey = new GlobalHotkey(() -> SwingUtilities.invokeLater(this::toggle),
                available -> SwingUtilities.invokeLater(() -> hotkeyAvailable = available));
        bindHotkey();
        settingsChanges = settings.observe().to(value -> SwingUtilities.invokeLater(() -> {
            if (!closed) {
                applySettings();
                bindHotkey();
            }
        }));
        locationChanges = settings.scanLocations.observe().to(value -> SwingUtilities.invokeLater(() -> {
            if (!closed) {
                rescan();
            }
        }));
        Theme.onChange(themeListener);
    }

    public void toggle() {
        if (closed) {
            return;
        }
        if (isVisible()) {
            hideLauncher();
            return;
        }
        input.setText("");
        status(settings.globalHotkey.get() && !hotkeyAvailable ? I.translate("The launcher shortcut is unavailable.").get() : "");
        PointerInfo pointer = MouseInfo.getPointerInfo();
        GraphicsConfiguration display = pointer == null ? getGraphicsConfiguration() : pointer.getDevice().getDefaultConfiguration();
        Rectangle bounds = display.getBounds();
        setLocation(bounds.x + (bounds.width - getWidth()) / 2, bounds.y + bounds.height / 3);
        focusedSinceShow = false;
        altSent = false;
        activationDeadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(500);
        setVisible(true);
        toFront();
        activate();
    }

    private void activate() {
        if (!isShowing()) {
            activationRetry.stop();
            return;
        }
        try {
            User32 windows = User32.INSTANCE;
            HWND launcher = new HWND(Native.getComponentPointer(this));
            if (!launcher.equals(windows.GetForegroundWindow()) && !windows.SetForegroundWindow(launcher)
                    && activationDeadline - System.nanoTime() > 0) {
                // An IME hotkey handled by the keyboard hook may leave foreground permission
                // with the previous app. Alt lets Windows accept a new foreground request.
                if (!altSent && modifiersReleased(windows)) {
                    altSent = true;
                    tapAlt(windows);
                }
                activationRetry.start();
                return;
            }
        } catch (RuntimeException | LinkageError e) {
            System.err.println("Launcher focus: " + e.getMessage());
        }
        activationRetry.stop();
        input.requestFocusInWindow();
    }

    private static boolean modifiersReleased(User32 windows) {
        return windows.GetAsyncKeyState(WinUser.VK_SHIFT) >= 0 && windows.GetAsyncKeyState(WinUser.VK_CONTROL) >= 0
                && windows.GetAsyncKeyState(WinUser.VK_MENU) >= 0
                && windows.GetAsyncKeyState(0x5B) >= 0 && windows.GetAsyncKeyState(0x5C) >= 0; // Left and right Windows keys.
    }

    private static void tapAlt(User32 windows) {
        INPUT[] events = (INPUT[]) new INPUT().toArray(2);
        for (int i = 0; i < events.length; i++) {
            INPUT event = events[i];
            event.type = new DWORD(INPUT.INPUT_KEYBOARD);
            event.input.setType(KEYBDINPUT.class);
            event.input.ki.wVk = new WORD(WinUser.VK_MENU);
            event.input.ki.dwFlags = new DWORD(i == 0 ? 0 : KEYBDINPUT.KEYEVENTF_KEYUP);
        }
        if (windows.SendInput(new DWORD(events.length), events, events[0].size()).intValue() == 1) {
            windows.SendInput(new DWORD(1), new INPUT[] {events[1]}, events[1].size());
        }
    }

    private void hideLauncher() {
        activationRetry.stop();
        focusedSinceShow = false;
        presentation++;
        launching = false;
        setVisible(false);
    }

    private void bindHotkey() {
        hotkey.bind(settings.globalHotkey.get(), settings.modifier.get().mask, settings.virtualKey());
    }

    private void applySettings() {
        Font font = Theme.font(Font.PLAIN, 13);
        input.setFont(font);
        results.setFont(font);
        results.setFixedCellHeight(Math.max(24, results.getFontMetrics(font).getHeight() + 6));
        status.setFont(font);
        results.repaint();
        resizeToContents();
    }

    private void bind(String key, Runnable action) {
        input.getInputMap().put(KeyStroke.getKeyStroke(key), key);
        input.getActionMap().put(key, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                action.run();
            }
        });
    }

    private void refresh(boolean keepSelection) {
        if (closed) {
            return;
        }
        Object selected = keepSelection ? results.getSelectedValue() : null;
        String text = input.getText().strip();
        matches.clear();
        if (!text.isEmpty()) {
            WebSearch web = webSearch(text);
            if (web != null) {
                matches.addElement(web);
            } else if (text.startsWith("/")) {
                String prefix = text.toLowerCase(Locale.ROOT);
                for (Command command : Command.values()) {
                    if (command.slashForm().startsWith(prefix)) {
                        matches.addElement(command);
                    }
                }
            } else {
                for (Command command : Command.values()) {
                    if (command.url.isEmpty() && command.text.equalsIgnoreCase(text)) {
                        matches.addElement(command);
                        break;
                    }
                }
                index.search(text, 30).forEach(matches::addElement);
            }
        }
        if (!matches.isEmpty()) {
            results.setSelectedIndex(Math.max(0, matches.indexOf(selected)));
            results.ensureIndexIsVisible(results.getSelectedIndex());
        }
        scroll.setVisible(!matches.isEmpty());
        resizeToContents();
    }

    private void moveSelection(int direction) {
        if (!matches.isEmpty()) {
            int row = Math.clamp(results.getSelectedIndex() + direction, 0, matches.size() - 1);
            results.setSelectedIndex(row);
            results.ensureIndexIsVisible(row);
        }
    }

    private static WebSearch webSearch(String text) {
        String commandText = text.startsWith("/") ? text.substring(1) : text;
        String[] parts = COMMAND_SEPARATOR.split(commandText, 2);
        if (parts.length != 2) {
            return null;
        }
        for (Command command : Command.values()) {
            if (!command.url.isEmpty() && command.text.equalsIgnoreCase(parts[0])) {
                return new WebSearch(command, parts[1]);
            }
        }
        return null;
    }

    private void execute() {
        if (launching) {
            return;
        }
        String text = input.getText().strip();
        Object selected = results.getSelectedValue();
        if (selected instanceof WebSearch web) {
            launch(web.url(), null);
        } else if (selected instanceof Command command) {
            switch (command) {
                case CONFIG -> showPane("settings");
                case CONSOLE -> showPane("console");
                case FILE -> showPane("files");
                case MEDIA -> showPane("viewer");
                case EXIT -> {
                    hideLauncher();
                    exit.run();
                }
                case SCAN -> {
                    input.setText("");
                    rescan();
                }
                case AMAZON, GOOGLE -> status(I.translate("Enter a query after {0}.", command.text).get());
            }
        } else if (text.isEmpty()) {
            hideLauncher();
        } else {
            launch(text, selected instanceof Path path ? path : null);
        }
    }

    private void showPane(String pane) {
        hideLauncher();
        openPane.accept(pane);
    }

    private void rescan() {
        int current = presentation;
        if (isVisible()) {
            status(I.translate("Scanning for applications…").get());
        }
        index.rescan(() -> {
            refresh(true);
            if (isVisible() && presentation == current) {
                status(I.translate("Indexed {0} applications.", index.size()).get());
            }
        });
    }

    private void launch(String text, Path selected) {
        int current = presentation;
        launching = true;
        launches.execute(() -> {
            String failure = null;
            try {
                if (selected != null) {
                    open(selected);
                } else if (text.regionMatches(true, 0, "https://", 0, 8) || text.regionMatches(true, 0, "http://", 0, 7)) {
                    Desktop.getDesktop().browse(URI.create(text));
                } else {
                    Path path = existingPath(text);
                    if (path == null) {
                        new ProcessBuilder(text.split("\\s+")).start();
                    } else {
                        open(path);
                    }
                }
            } catch (Exception e) {
                failure = e.getMessage() == null ? e.toString() : e.getMessage();
            }
            String message = failure;
            SwingUtilities.invokeLater(() -> {
                if (!closed && isVisible() && current == presentation) {
                    launching = false;
                    if (message == null) {
                        hideLauncher();
                    } else {
                        status(I.translate("Could not launch: {0}", message).get());
                    }
                }
            });
        });
    }

    private void open(Path path) throws IOException {
        WindowsShellExecute.open(path);
        history.record(path);
    }

    private static Path existingPath(String text) {
        try {
            Path file = Path.of(text);
            return Files.exists(file) ? file : null;
        } catch (InvalidPathException ignored) {
            return null;
        }
    }

    private static Icon searchIcon() {
        Icon magnifier = Icons.search(18, Theme.MUTED);
        return new Icon() {
            @Override
            public void paintIcon(Component component, Graphics graphics, int x, int y) {
                magnifier.paintIcon(component, graphics, x + UIScale.scale(SEARCH_ICON_PADDING), y + 1);
            }

            @Override
            public int getIconWidth() {
                return magnifier.getIconWidth() + 2 * UIScale.scale(SEARCH_ICON_PADDING);
            }

            @Override
            public int getIconHeight() {
                return magnifier.getIconHeight();
            }
        };
    }

    private Icon icon(Path path) {
        return icons.computeIfAbsent(path, file -> {
            if (!closed) {
                iconLoader.execute(() -> {
                    try {
                        Icon icon = FileSystemView.getFileSystemView().getSystemIcon(file.toFile(), 16, 16);
                        if (icon != null) {
                            icons.put(path, icon);
                            SwingUtilities.invokeLater(results::repaint);
                        }
                    } catch (RuntimeException ignored) {
                        // The file or its shell extension may no longer be available.
                    }
                });
            }
            return EMPTY_ICON;
        });
    }

    private void status(String message) {
        status.setText(message);
        status.setToolTipText(message);
        status.setVisible(!message.isBlank());
        resizeToContents();
    }

    private void resizeToContents() {
        scroll.setPreferredSize(new Dimension(0, Math.min(6, matches.size()) * results.getFixedCellHeight() + 4));
        setSize(settings.width.get(), getContentPane().getPreferredSize().height);
        validate();
    }

    /** Reset the Windows IME on focus, like Diana, without waiting on the Swing thread. */
    private void disableIme() {
        try {
            HWND launcher = new HWND(Native.getComponentPointer(this));
            Thread.ofVirtual().name("freja-launcher-ime").start(() -> {
                try {
                    HWND ime = Imm32.INSTANCE.ImmGetDefaultIMEWnd(launcher);
                    if (ime != null) {
                        User32.INSTANCE.SendMessageTimeout(ime, WM_IME_CONTROL, new WPARAM(IMC_SETOPENSTATUS), new LPARAM(0),
                                WinUser.SMTO_BLOCK | WinUser.SMTO_ABORTIFHUNG, 200, null);
                    }
                } catch (RuntimeException | LinkageError e) {
                    System.err.println("Launcher IME: " + e.getMessage());
                }
            });
        } catch (RuntimeException | LinkageError e) {
            System.err.println("Launcher IME: " + e.getMessage());
        }
    }

    private interface Imm32 extends StdCallLibrary {
        Imm32 INSTANCE = Native.load("imm32", Imm32.class);

        HWND ImmGetDefaultIMEWnd(HWND window);
    }

    private static ExecutorService worker(String name) {
        return Executors.newSingleThreadExecutor(runnable -> Thread.ofPlatform().daemon().name(name).unstarted(runnable));
    }

    @Override
    public void close() {
        closed = true;
        Theme.removeOnChange(themeListener);
        activationRetry.stop();
        settingsChanges.dispose();
        locationChanges.dispose();
        hotkey.close();
        index.close();
        launches.shutdown();
        iconLoader.shutdownNow();
        dispose();
    }
}
