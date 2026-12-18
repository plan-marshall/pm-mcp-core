/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Objects;

/**
 * The machine level of the workflow units, {@code <PM_MCP_BASE>/workflows/} (Workflow DSL § Designable Workflow Units,
 * levels; Filesystem Layout § Machine-Wide Runtime Layout). The store is the one reader of that directory for
 * {@code pm-workflow}, so the workflow module opens no machine path itself.
 * <p>
 * A read is confined to the store's directory: a name that carries a path separator, an empty name or a symbolic link
 * is refused, and a file larger than the caller's bound is refused before it is read whole. An absent file is
 * {@link Absent}, never an error: the unit resolver defers to the next level on absence and never on a refusal.
 *
 * @since 0.1
 */
public final class MachineUnitStore {

    /** The directory of the machine unit files relative to {@code <PM_MCP_BASE>}. */
    public static final String DIRECTORY = "workflows";

    private final Path directory;

    private final String label;

    /**
     * @param baseDirectory the runtime base directory {@code <PM_MCP_BASE>}; its {@code workflows/} subdirectory is
     *                      the machine unit store
     * @throws NullPointerException if the argument is {@code null}
     */
    public MachineUnitStore(Path baseDirectory) {
        Objects.requireNonNull(baseDirectory, "baseDirectory");
        this.directory = baseDirectory.resolve(DIRECTORY).normalize();
        this.label = DIRECTORY + "/";
    }

    /**
     * @return the directory the store reads from
     */
    public Path directory() {
        return directory;
    }

    /**
     * @param unitFile the file name of a unit, for example {@code replan.pmwf}
     * @return the path as findings name it, {@code workflows/<unitFile>}
     */
    public String pathOf(String unitFile) {
        return label + unitFile;
    }

    /**
     * Reads one unit file of the machine level.
     *
     * @param unitFile the file name below {@code workflows/}
     * @param maxBytes the largest file that is read; a larger file is refused before it is read whole
     * @return the text, absent when the file does not exist, or the refusal
     * @throws NullPointerException if the file name is {@code null}
     */
    public Reading read(String unitFile, int maxBytes) {
        Objects.requireNonNull(unitFile, "unitFile");
        if (!isSimpleName(unitFile)) {
            return new Refused(Refused.Kind.INVALID_NAME,
                    "the unit file '%s' names no file of the machine unit store".formatted(unitFile));
        }
        try {
            var directoryAttributes = Files.readAttributes(directory, BasicFileAttributes.class,
                    LinkOption.NOFOLLOW_LINKS);
            if (directoryAttributes.isSymbolicLink()) {
                return new Refused(Refused.Kind.SYMBOLIC_LINK,
                        "the machine unit directory '%s' is a symbolic link".formatted(directory));
            }
            var path = directory.resolve(unitFile).normalize();
            if (!path.startsWith(directory)) {
                return new Refused(Refused.Kind.LEAVES_STORE,
                        "the unit file '%s' leaves the machine unit store".formatted(unitFile));
            }
            BasicFileAttributes attributes;
            try {
                attributes = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            } catch (NoSuchFileException _) {
                return new Absent();
            }
            if (attributes.isSymbolicLink()) {
                return new Refused(Refused.Kind.SYMBOLIC_LINK,
                        "the unit file '%s' is a symbolic link".formatted(pathOf(unitFile)));
            }
            if (!attributes.isRegularFile()) {
                return new Refused(Refused.Kind.NOT_REGULAR,
                        "the unit file '%s' is not a regular file".formatted(pathOf(unitFile)));
            }
            if (attributes.size() > maxBytes) {
                return tooLarge(unitFile, maxBytes);
            }
            try (InputStream source = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
                var cap = (long) maxBytes + 1;
                var bytes = source.readNBytes((int) Math.min(cap, Integer.MAX_VALUE));
                if (bytes.length > maxBytes
                        || (bytes.length == Integer.MAX_VALUE && source.read() >= 0)) {
                    return tooLarge(unitFile, maxBytes);
                }
                return new Present(decode(bytes));
            }
        } catch (NoSuchFileException _) {
            return new Absent();
        } catch (CharacterCodingException _) {
            return new Refused(Refused.Kind.NOT_UTF8,
                    "the unit file '%s' is not UTF-8".formatted(pathOf(unitFile)));
        } catch (IOException exception) {
            return new Refused(Refused.Kind.UNREADABLE, "the unit file '%s' cannot be read: %s".formatted(pathOf(unitFile),
                    exception.getMessage()));
        }
    }

    private static Refused tooLarge(String unitFile, int maxBytes) {
        return new Refused(Refused.Kind.TOO_LARGE, "the unit file '%s' holds more than %d bytes"
                .formatted(DIRECTORY + "/" + unitFile, maxBytes));
    }

    private static boolean isSimpleName(String name) {
        if (name.isEmpty() || ".".equals(name) || "..".equals(name) || name.contains("/") || name.contains("\\")) {
            return false;
        }
        try {
            var path = Path.of(name);
            return path.getNameCount() == 1 && !path.isAbsolute();
        } catch (InvalidPathException _) {
            return false;
        }
    }

    private static String decode(byte[] bytes) throws CharacterCodingException {
        return StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString();
    }

    /**
     * What a read of the machine store answered.
     *
     * @since 0.1
     */
    public sealed interface Reading permits Absent, Present, Refused {
    }

    /** The file does not exist; the unit resolver defers to the next level. */
    public record Absent() implements Reading {
    }

    /**
     * The file exists and was read.
     *
     * @param text the text of the unit file
     * @since 0.1
     */
    public record Present(String text) implements Reading {

        /** @throws NullPointerException if the text is {@code null} */
        public Present {
            Objects.requireNonNull(text, "text");
        }
    }

    /**
     * The file exists but cannot be used; the unit resolver never falls back to another level.
     *
     * @param kind   the closed refusal kind
     * @param reason what is wrong with the file
     * @since 0.1
     */
    public record Refused(Kind kind, String reason) implements Reading {

        /**
         * The closed kind of a refused machine unit reading.
         *
         * @since 0.1
         */
        public enum Kind {
            /** The file name is not a simple name of the store. */
            INVALID_NAME,
            /** The directory or the file is a symbolic link. */
            SYMBOLIC_LINK,
            /** The file path leaves the machine unit store. */
            LEAVES_STORE,
            /** The path is not a regular file. */
            NOT_REGULAR,
            /** The file is larger than the caller's bound. */
            TOO_LARGE,
            /** The file cannot be read. */
            UNREADABLE,
            /** The file is not strict UTF-8. */
            NOT_UTF8
        }

        /**
         * @throws NullPointerException if the kind or reason is {@code null}
         */
        public Refused {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(reason, "reason");
        }
    }
}
