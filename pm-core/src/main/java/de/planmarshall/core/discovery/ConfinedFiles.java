/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Optional;
import lombok.experimental.UtilityClass;

/**
 * The canonical containment check and the confined, size-bounded read of the discovery package (R09): a file or
 * directory the crawl would read is accepted only when its canonical form, with every symbolic link resolved, lies
 * inside the confined project root.
 * <p>
 * The crawl confines the project root once ({@code PathConfinement}); a descriptor, a scan directory or a symlinked
 * documentation file can still point outside it, and reading it would escape the root the confinement accepted. This
 * check is applied at each read boundary, so a symbolic link whose target lies inside the root keeps working, and no
 * class of the package reads a file around it.
 *
 * @since 0.1
 */
@UtilityClass
final class ConfinedFiles {

    /**
     * @param root      the canonical confined project root
     * @param candidate the file or directory as the descriptor names it
     * @return the canonical path when it lies inside the root; empty when it escapes, does not exist or is no path
     */
    static Optional<Path> canonicalUnder(Path root, Path candidate) {
        try {
            var canonical = candidate.toRealPath();
            return canonical.startsWith(root) ? Optional.of(canonical) : Optional.empty();
        } catch (IOException | InvalidPathException _) {
            return Optional.empty();
        }
    }

    /**
     * @param root     the canonical confined project root
     * @param base     the directory the raw path is relative to
     * @param rawPath  the path as untrusted text
     * @return the canonical path when it lies inside the root; empty when it escapes or is no path of the platform
     */
    static Optional<Path> canonicalUnder(Path root, Path base, String rawPath) {
        try {
            return canonicalUnder(root, base.resolve(rawPath).normalize());
        } catch (InvalidPathException _) {
            return Optional.empty();
        }
    }

    /**
     * @param root the project root a scan was handed
     * @return the canonical root the confinement compares against; the absolute normalized path when the root cannot be
     *         resolved
     */
    static Path canonicalRoot(Path root) {
        try {
            return root.toRealPath();
        } catch (IOException _) {
            return root.toAbsolutePath().normalize();
        }
    }

    /**
     * Reads one file confined to the project root and bounded to the given size: the canonical path must lie inside
     * the root and name a regular file of at most {@code maxBytes} bytes. The bound is enforced on the bytes actually
     * read, so a file that grows after the size check is refused rather than read in full.
     *
     * @param root      the project root, canonical or not
     * @param candidate the file as the descriptor names it
     * @param maxBytes  the largest file the caller reads, in bytes
     * @return the file content; empty when it escapes the root, is no regular file, exceeds the bound or is unreadable
     */
    static Optional<byte[]> readBounded(Path root, Path candidate, long maxBytes) {
        return canonicalUnder(canonicalRoot(root), candidate)
                .filter(Files::isRegularFile)
                .filter(file -> sizeWithin(file, maxBytes))
                .flatMap(file -> read(file, maxBytes));
    }

    private static boolean sizeWithin(Path file, long maxBytes) {
        try {
            return Files.size(file) <= maxBytes;
        } catch (IOException _) {
            return false;
        }
    }

    private static Optional<byte[]> read(Path file, long maxBytes) {
        var limit = (int) Math.min(maxBytes + 1, Integer.MAX_VALUE);
        try (InputStream stream = Files.newInputStream(file)) {
            var content = stream.readNBytes(limit);
            return content.length > maxBytes ? Optional.empty() : Optional.of(content);
        } catch (IOException _) {
            return Optional.empty();
        }
    }
}
