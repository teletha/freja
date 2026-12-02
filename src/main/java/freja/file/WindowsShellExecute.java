/*
 * Copyright (C) 2026 The FREJA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package freja.file;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.nio.file.Path;

/** Launches explicit executable files through the Windows shell. */
final class WindowsShellExecute {

    /** {@code SW_SHOWNORMAL}: let the target application decide how its window appears. */
    private static final int SW_SHOWNORMAL = 1;

    private static volatile MethodHandle execute;

    private static volatile Throwable failure;

    private WindowsShellExecute() {
    }

    /** Performs the normal Windows launch, with the executable's folder as the working directory. */
    static void open(Path file) throws IOException {
        Path executable = file.toAbsolutePath();
        launch(executable, "open", executable.getParent());
    }

    /** Opens an executable with administrator privileges, subject to Windows' UAC prompt. */
    static void runAs(Path file) throws IOException {
        launch(file.toAbsolutePath(), "runas", null);
    }

    private static void launch(Path file, String operation, Path directory) throws IOException {
        try (Arena arena = Arena.ofConfined()) {
            MethodHandle handle = binding();
            MemorySegment verb = WindowsNative.wideString(arena, operation);
            MemorySegment target = WindowsNative.wideString(arena, file.toString());
            MemorySegment workingDirectory = directory == null ? MemorySegment.NULL
                    : WindowsNative.wideString(arena, directory.toString());
            MemorySegment result = (MemorySegment) handle.invokeExact(MemorySegment.NULL, verb, target,
                    MemorySegment.NULL, workingDirectory, SW_SHOWNORMAL);
            // ShellExecuteW returns a failure code of 32 or less.
            if (result.address() <= 32) {
                throw new IOException("ShellExecuteW " + operation + " failed: " + result.address());
            }
        } catch (IOException e) {
            throw e;
        } catch (Throwable e) {
            throw new IOException(e);
        }
    }

    private static MethodHandle binding() throws Throwable {
        MethodHandle current = execute;
        if (current != null) {
            return current;
        }
        synchronized (WindowsShellExecute.class) {
            if (execute != null) {
                return execute;
            }
            if (failure != null) {
                throw failure;
            }
            try {
                SymbolLookup shell = SymbolLookup.libraryLookup("shell32.dll", Arena.global());
                return execute = Linker.nativeLinker().downcallHandle(shell.findOrThrow("ShellExecuteW"),
                        FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS, JAVA_INT));
            } catch (Throwable e) {
                failure = e;
                throw e;
            }
        }
    }
}
