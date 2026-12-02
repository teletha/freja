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

import static java.lang.foreign.MemoryLayout.PathElement.groupElement;
import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_CHAR;
import static java.lang.foreign.ValueLayout.JAVA_INT;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Batches a Windows directory's names and attributes in the same Win32 search. */
final class WindowsDirectory {

    private static final int MAX_PATH = 260;
    private static final int FIND_EX_INFO_BASIC = 1;
    private static final int FIND_EX_SEARCH_NAME_MATCH = 0;
    private static final int FIND_FIRST_EX_LARGE_FETCH = 2;

    private static final int ERROR_FILE_NOT_FOUND = 2;
    private static final int ERROR_NO_MORE_FILES = 18;
    private static final int ERROR_NOT_SUPPORTED = 50;
    private static final int ERROR_INVALID_PARAMETER = 87;

    private static final int FILE_ATTRIBUTE_HIDDEN = 0x2;
    private static final int FILE_ATTRIBUTE_DIRECTORY = 0x10;
    private static final int FILE_ATTRIBUTE_REPARSE_POINT = 0x400;

    private static final long EPOCH_IN_FILETIME_TICKS = 116_444_736_000_000_000L;

    private static final MemoryLayout FILE_TIME = MemoryLayout.structLayout(JAVA_INT.withName("low"), JAVA_INT.withName("high"));

    private static final MemoryLayout FILE_NAME = MemoryLayout.sequenceLayout(MAX_PATH, JAVA_CHAR);

    private static final MemoryLayout FIND_DATA = MemoryLayout.structLayout(
            JAVA_INT.withName("attributes"),
            FILE_TIME.withName("creationTime"),
            FILE_TIME.withName("lastAccessTime"),
            FILE_TIME.withName("lastWriteTime"),
            JAVA_INT.withName("sizeHigh"),
            JAVA_INT.withName("sizeLow"),
            MemoryLayout.paddingLayout(2 * Integer.BYTES),
            FILE_NAME.withName("fileName"),
            MemoryLayout.sequenceLayout(14, JAVA_CHAR));

    private static final long ATTRIBUTES = FIND_DATA.byteOffset(groupElement("attributes"));
    private static final long WRITE_LOW = FIND_DATA.byteOffset(groupElement("lastWriteTime"), groupElement("low"));
    private static final long WRITE_HIGH = FIND_DATA.byteOffset(groupElement("lastWriteTime"), groupElement("high"));
    private static final long SIZE_HIGH = FIND_DATA.byteOffset(groupElement("sizeHigh"));
    private static final long SIZE_LOW = FIND_DATA.byteOffset(groupElement("sizeLow"));
    private static final long NAME = FIND_DATA.byteOffset(groupElement("fileName"));

    private static final Bindings BINDINGS = Bindings.load();

    record Item(String name, int attributes, long size, long modified) {
        boolean directory() {
            return (attributes & FILE_ATTRIBUTE_DIRECTORY) != 0;
        }

        boolean hidden() {
            return (attributes & FILE_ATTRIBUTE_HIDDEN) != 0;
        }

        boolean reparsePoint() {
            return (attributes & FILE_ATTRIBUTE_REPARSE_POINT) != 0;
        }
    }

    private WindowsDirectory() {
    }

    /** Returns null when native access is unavailable and the caller should use NIO. */
    static List<Item> list(Path directory) throws IOException {
        if (BINDINGS == null) {
            return null;
        }
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment pattern = WindowsNative.wideString(arena, searchPattern(directory));
            MemorySegment data = arena.allocate(FIND_DATA);
            MemorySegment state = arena.allocate(BINDINGS.state());
            MemorySegment cursor = findFirst(state, pattern, data, FIND_FIRST_EX_LARGE_FETCH);
            if (invalidHandle(cursor)) {
                int error = BINDINGS.error(state);
                if (error == ERROR_NOT_SUPPORTED || error == ERROR_INVALID_PARAMETER) {
                    cursor = findFirst(state, pattern, data, 0);
                    error = BINDINGS.error(state);
                }
                if (invalidHandle(cursor)) {
                    if (error == ERROR_FILE_NOT_FOUND) {
                        return List.of();
                    }
                    throw failure("FindFirstFileExW", directory, error);
                }
            }
            try {
                List<Item> items = new ArrayList<>();
                MemorySegment nameBuffer = data.asSlice(NAME, FILE_NAME.byteSize());
                do {
                    String name = nameBuffer.getString(0, StandardCharsets.UTF_16LE);
                    if (!name.equals(".") && !name.equals("..")) {
                        long size = readLong(data, SIZE_HIGH, SIZE_LOW);
                        long modified = (readLong(data, WRITE_HIGH, WRITE_LOW) - EPOCH_IN_FILETIME_TICKS) / 10_000;
                        items.add(new Item(name, data.get(JAVA_INT, ATTRIBUTES), size, modified));
                    }
                } while ((int) BINDINGS.next().invokeExact(state, cursor, data) != 0);
                int error = BINDINGS.error(state);
                if (error != ERROR_NO_MORE_FILES) {
                    throw failure("FindNextFileW", directory, error);
                }
                return items;
            } finally {
                BINDINGS.close().invoke(cursor);
            }
        } catch (IOException e) {
            throw e;
        } catch (RuntimeException | LinkageError e) {
            throw new IOException("Cannot list Windows directory: " + directory, e);
        } catch (Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IOException("Cannot list Windows directory: " + directory, e);
        }
    }

    private static String searchPattern(Path directory) {
        String path = directory.toAbsolutePath().normalize().toString();
        String pattern = path + (path.endsWith("\\") ? "*" : "\\*");
        if (pattern.length() < MAX_PATH || pattern.startsWith("\\\\?\\") || pattern.startsWith("\\\\.\\")) {
            return pattern;
        }
        return pattern.startsWith("\\\\") ? "\\\\?\\UNC\\" + pattern.substring(2) : "\\\\?\\" + pattern;
    }

    private static MemorySegment findFirst(MemorySegment state, MemorySegment pattern, MemorySegment data, int flags) throws Throwable {
        return (MemorySegment) BINDINGS.first().invokeExact(state, pattern, FIND_EX_INFO_BASIC, data,
                FIND_EX_SEARCH_NAME_MATCH, MemorySegment.NULL, flags);
    }

    private static boolean invalidHandle(MemorySegment handle) {
        return handle.address() == -1L;
    }

    private static long readLong(MemorySegment data, long high, long low) {
        return ((long) data.get(JAVA_INT, high) << 32) | Integer.toUnsignedLong(data.get(JAVA_INT, low));
    }

    private static IOException failure(String operation, Path directory, int error) {
        return new IOException(operation + " failed (" + error + "): " + directory);
    }

    private record Bindings(MethodHandle first, MethodHandle next, MethodHandle close, MemoryLayout state, long lastError) {
        static Bindings load() {
            try {
                Linker linker = Linker.nativeLinker();
                SymbolLookup kernel = SymbolLookup.libraryLookup("kernel32.dll", Arena.global());
                Linker.Option capture = Linker.Option.captureCallState("GetLastError");
                MemoryLayout state = Linker.Option.captureStateLayout();
                return new Bindings(
                        linker.downcallHandle(kernel.findOrThrow("FindFirstFileExW"),
                                FunctionDescriptor.of(ADDRESS, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT), capture),
                        linker.downcallHandle(kernel.findOrThrow("FindNextFileW"),
                                FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS), capture),
                        linker.downcallHandle(kernel.findOrThrow("FindClose"), FunctionDescriptor.of(JAVA_INT, ADDRESS)),
                        state, state.byteOffset(groupElement("GetLastError")));
            } catch (RuntimeException | LinkageError unavailable) {
                return null;
            }
        }

        int error(MemorySegment captured) {
            return captured.get(JAVA_INT, lastError);
        }
    }
}
