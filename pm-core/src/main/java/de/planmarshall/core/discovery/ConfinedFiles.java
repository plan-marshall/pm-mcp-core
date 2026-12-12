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
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Optional;
import lombok.experimental.UtilityClass;

/**
 * The canonical containment check of a discovery read (R09): a file or directory the crawl would read is accepted only
 * when its canonical form, with every symbolic link resolved, lies inside the confined project root.
 * <p>
 * The crawl confines the project root once ({@code PathConfinement}); a descriptor, a scan directory or a symlinked
 * documentation file can still point outside it, and reading it would escape the root the confinement accepted. This
 * check is applied at each read boundary, so a symbolic link whose target lies inside the root keeps working.
 *
 * @since 0.1
 */
@UtilityClass
final class ConfinedFiles {

    /**
     * The real path of a scan's project root, so a root the caller reaches through a symbolic link is compared with and
     * relativized against the same canonical form every file is resolved into. A root that cannot be resolved is
     * returned as given: the scan that follows then finds nothing, as it did before.
     *
     * @param root the confined project root as the caller names it
     * @return the root's canonical form, or the root itself when it cannot be resolved
     */
    static Path canonicalRoot(Path root) {
        try {
            return root.toRealPath();
        } catch (IOException | InvalidPathException _) {
            return root;
        }
    }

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
}
