/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package freja.terminal;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import com.pty4j.PtyProcess;
import com.pty4j.PtyProcessBuilder;
import com.pty4j.WinSize;

import kiss.I;

/** A local shell in a PTY. All native terminal state belongs to one worker, never the Swing EDT. */
public final class TerminalSession implements AutoCloseable {

    public enum State {
        STARTING, RUNNING, EXITED, FAILED, CLOSED
    }

    public enum Key {
        ENTER, TAB, BACKSPACE, ESCAPE, UP, DOWN, LEFT, RIGHT, HOME, END, INSERT, DELETE,
        PAGE_UP, PAGE_DOWN, F1, F2, F3, F4, F5, F6, F7, F8, F9, F10, F11, F12
    }

    public record Size(int columns, int rows, int cellWidth, int cellHeight) {
        public Size {
            if (columns < 1 || rows < 1 || cellWidth < 1 || cellHeight < 1) {
                throw new IllegalArgumentException("Terminal dimensions must be positive");
            }
            columns = Math.min(columns, 512);
            rows = Math.min(rows, 256);
        }
    }

    private interface Event {
    }

    private enum Signal implements Event {
        RESIZE, EOF, CLOSE
    }

    private record Output(byte[] bytes) implements Event {
    }

    private record Text(String text, boolean paste) implements Event {
    }

    private record Keystroke(Key key, boolean shift, boolean alt, boolean control) implements Event {
    }

    private record Scroll(int rows) implements Event {
    }

    private record PipeError(IOException cause) implements Event {
    }

    private static final long FRAME_INTERVAL = TimeUnit.MILLISECONDS.toNanos(25);

    private final Path directory;
    private final AtomicReference<Size> requestedSize;
    private final AtomicBoolean resizeQueued = new AtomicBoolean();
    private final AtomicBoolean closed = new AtomicBoolean();
    private final BlockingQueue<Event> events = new LinkedBlockingQueue<>();
    /** Bound outstanding shell output without blocking or starving user input on the EDT. */
    private final Semaphore outputSlots = new Semaphore(32);
    private final BlockingQueue<byte[]> input = new ArrayBlockingQueue<>(256);
    private final CompletableFuture<Void> termination = new CompletableFuture<>();

    private volatile boolean stopping;
    private volatile State state = State.STARTING;
    private volatile TerminalFrame frame;
    private volatile String error;
    private volatile int exitCode;

    private TerminalSession(Path directory, Size size) {
        this.directory = Objects.requireNonNull(directory);
        this.requestedSize = new AtomicReference<>(Objects.requireNonNull(size));
    }

    /** Starts preparation asynchronously; no filesystem, download, or shell work is done here. */
    public static TerminalSession open(Path directory, Size size) {
        TerminalSession session = new TerminalSession(directory, size);
        start("freja-terminal", session::run);
        return session;
    }

    public State state() {
        return closed.get() ? State.CLOSED : state;
    }

    public TerminalFrame frame() {
        return frame;
    }

    public String error() {
        return error;
    }

    public int exitCode() {
        return exitCode;
    }

    public CompletableFuture<Void> termination() {
        return termination.copy();
    }

    public void resize(Size size) {
        Size previous = requestedSize.getAndSet(Objects.requireNonNull(size));
        if (!size.equals(previous) && state() == State.RUNNING && resizeQueued.compareAndSet(false, true)) {
            events.add(Signal.RESIZE);
        }
    }

    public void text(String text) {
        if (state() == State.RUNNING && !text.isEmpty()) {
            events.add(new Text(text, false));
        }
    }

    public void key(Key key, boolean shift, boolean alt, boolean control) {
        if (state() == State.RUNNING) {
            events.add(new Keystroke(key, shift, alt, control));
        }
    }

    public void paste(String text) {
        if (state() == State.RUNNING && !text.isEmpty()) {
            events.add(new Text(text, true));
        }
    }

    public void scroll(int rows) {
        if (state() == State.RUNNING && rows != 0) {
            events.add(new Scroll(rows));
        }
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            events.add(Signal.CLOSE);
        }
    }

    private void run() {
        try {
            if (closed.get()) {
                return;
            }
            Path cwd = directory.toAbsolutePath().normalize();
            if (!Files.isDirectory(cwd)) {
                throw new IOException("フォルダが見つかりません: " + cwd);
            }
            if (cwd.toString().startsWith("\\\\")) {
                throw new IOException("コマンドプロンプトはネットワークパスを作業フォルダにできません。");
            }
            GhosttyBindings bindings = GhosttyNative.bindings();
            if (closed.get()) {
                return;
            }
            Size size = requestedSize.get();
            try (GhosttyTerminal terminal = new GhosttyTerminal(bindings, size, this::send)) {
                if (!closed.get()) {
                    exitCode = runShell(terminal, startShell(cwd, size), size);
                    state = State.EXITED;
                }
            }
        } catch (IOException | RuntimeException | LinkageError e) {
            failed(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            failed(e);
        } finally {
            events.clear();
            input.clear();
            termination.complete(null);
        }
    }

    private int runShell(GhosttyTerminal terminal, PtyProcess shell, Size size) throws IOException, InterruptedException {
        Thread reader = null;
        Thread writer = null;
        try {
            reader = start("freja-terminal-output", () -> readOutput(shell.getInputStream()));
            writer = start("freja-terminal-input", () -> writeInput(shell.getOutputStream()));
            frame = terminal.frame();
            state = State.RUNNING;
            // A resize may have arrived while the library or PTY was opening.
            if (!size.equals(requestedSize.get()) && resizeQueued.compareAndSet(false, true)) {
                events.add(Signal.RESIZE);
            }
            return exchange(terminal, shell, size);
        } finally {
            stopping = true;
            if (writer != null) {
                writer.interrupt();
            }
            if (reader != null) {
                reader.interrupt();
            }
            // Keep draining the output pipe during ConPTY shutdown: closing the pseudo console
            // can block if its last output has nowhere to go. pty4j closes the pipe handles.
            shell.destroyForcibly();
            shell.waitFor(1, TimeUnit.SECONDS);
            if (reader != null) {
                reader.join(1000);
            }
            if (writer != null) {
                writer.join(200);
            }
        }
    }

    private int exchange(GhosttyTerminal terminal, PtyProcess shell, Size size) throws IOException, InterruptedException {
        long rendered = System.nanoTime();
        boolean dirty = false;
        while (!closed.get()) {
            long untilFrame = dirty ? FRAME_INTERVAL - (System.nanoTime() - rendered) : Long.MAX_VALUE;
            if (untilFrame <= 0) {
                frame = terminal.frame();
                rendered = System.nanoTime();
                dirty = false;
                continue;
            }
            Event event = dirty ? events.poll(untilFrame, TimeUnit.NANOSECONDS) : events.take();
            if (event == Signal.CLOSE || closed.get()) {
                break;
            }
            if (event == Signal.EOF) {
                if (dirty) {
                    frame = terminal.frame();
                }
                if (!shell.waitFor(1, TimeUnit.SECONDS)) {
                    throw new IOException("シェルへの接続が切れました。");
                }
                return shell.exitValue();
            }
            if (event == Signal.RESIZE) {
                resizeQueued.set(false);
                Size next = requestedSize.get();
                if (!next.equals(size) && shell.isAlive()) {
                    if (size.columns() != next.columns() || size.rows() != next.rows()) {
                        shell.setWinSize(new WinSize(next.columns(), next.rows()));
                    }
                    terminal.resize(next);
                    size = next;
                    dirty = true;
                }
            } else if (event instanceof Output output) {
                outputSlots.release();
                terminal.write(output.bytes());
                dirty = true;
            } else if (event instanceof Text text) {
                terminal.scrollToBottom();
                send(text.paste() ? terminal.paste(text.text()) : text.text().getBytes(StandardCharsets.UTF_8));
                dirty = true;
            } else if (event instanceof Keystroke key) {
                terminal.scrollToBottom();
                send(terminal.key(key.key(), key.shift(), key.alt(), key.control()));
                dirty = true;
            } else if (event instanceof Scroll scroll) {
                terminal.scroll(scroll.rows());
                dirty = true;
            } else if (event instanceof PipeError failure && shell.isAlive()) {
                throw failure.cause();
            }
        }
        return 0;
    }

    private static PtyProcess startShell(Path directory, Size size) throws IOException {
        // Launch the system cmd.exe explicitly, never look for an executable in the open folder.
        String systemRoot = System.getenv("SystemRoot");
        if (systemRoot == null || !Path.of(systemRoot).isAbsolute()) {
            throw new IOException("Windows のシステムフォルダを特定できません。");
        }
        Path shell = Path.of(systemRoot, "System32", "cmd.exe");
        return new PtyProcessBuilder(new String[] {shell.toString(), "/d"})
                .setDirectory(directory.toString())
                .setUseWinConPty(true)
                .setInitialColumns(size.columns())
                .setInitialRows(size.rows())
                .start();
    }

    private void readOutput(InputStream pipe) {
        byte[] buffer = new byte[8192];
        try {
            int count;
            while ((count = pipe.read(buffer)) >= 0) {
                if (count != 0 && !stopping) {
                    try {
                        outputSlots.acquire();
                        events.add(new Output(Arrays.copyOf(buffer, count)));
                    } catch (InterruptedException e) {
                        // Shutdown unblocks backpressure, but must still allow ConPTY to drain.
                    }
                }
            }
        } catch (IOException e) {
            events.add(new PipeError(e));
        } finally {
            events.add(Signal.EOF);
        }
    }

    private void send(byte[] bytes) {
        if (bytes.length != 0 && !input.offer(bytes)) {
            throw new IllegalStateException("シェルへの入力が滞っています。");
        }
    }

    private void writeInput(OutputStream pipe) {
        try {
            while (!stopping) {
                pipe.write(input.take());
                pipe.flush();
            }
        } catch (IOException e) {
            events.add(new PipeError(e));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void failed(Throwable cause) {
        if (!closed.get()) {
            I.warn("freja", cause);
            error = cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
            state = State.FAILED;
        }
    }

    private static Thread start(String name, Runnable action) {
        return Thread.ofPlatform().daemon().name(name).start(action);
    }
}
