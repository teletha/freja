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

/** Launches a file through the Windows shell's elevated {@code runas} verb. */
final class WindowsRunAs {

    /** {@code SW_SHOWNORMAL}: let the target application decide how its window appears. */
    private static final int SW_SHOWNORMAL = 1;

    private static volatile MethodHandle execute;

    private static volatile Throwable failure;

    private WindowsRunAs() {
    }

    /** Whether this platform supports the Windows shell verb. */
    static boolean supported() {
        return WindowsNative.supported();
    }

    /**
     * Opens the file with administrator privileges, showing the UAC prompt when needed.
     *
     * @param file an existing executable file
     * @throws Throwable when the shell cannot launch it
     */
    static void open(Path file) throws Throwable {
        MethodHandle handle = binding();
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment verb = WindowsNative.wideString(arena, "runas");
            MemorySegment target = WindowsNative.wideString(arena, file.toString());
            MemorySegment result = (MemorySegment) handle.invokeExact(MemorySegment.NULL, verb, target,
                    MemorySegment.NULL, MemorySegment.NULL, SW_SHOWNORMAL);
            // ShellExecuteW reports failures as small integers below 32, not as null.
            if (result.address() <= 32) {
                throw new IOException("ShellExecuteW runas failed: " + result.address());
            }
        }
    }

    private static MethodHandle binding() throws Throwable {
        MethodHandle current = execute;
        if (current != null) {
            return current;
        }
        synchronized (WindowsRunAs.class) {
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
