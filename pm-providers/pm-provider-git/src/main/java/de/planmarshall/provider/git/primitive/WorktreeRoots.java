/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.git.primitive;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import lombok.experimental.UtilityClass;

/**
 * The place of a worktree the primitives of this package create below {@code .marshall/local/worktrees/} of a
 * project: the shared epic worktree and the short-lived worktree of a short landing. The confinement looks at the
 * file system, not at the spelling of the path alone: a symbolic link at {@code .marshall}, {@code .marshall/local},
 * {@code .marshall/local/worktrees} or at the worktree's own name would lead the worktree, and every write into it,
 * out of the project, so it is refused and never followed.
 *
 * @since 0.1
 */
@UtilityClass
class WorktreeRoots {

    /** The directory of a project's worktrees, relative to the project root. */
    static final String WORKTREES = ".marshall/local/worktrees";

    /**
     * @param projectRoot the root of the project's primary checkout
     * @param key         the name of the worktree, one path segment
     * @return the absolute, normalised path of the worktree below the project's worktree directory
     * @throws IllegalStateException if the key leaves the worktree directory, or a symbolic link stands at a
     *                               directory between the project root and the worktree, or at the worktree itself
     */
    static Path below(Path projectRoot, String key) {
        Objects.requireNonNull(key, "key");
        var root = Objects.requireNonNull(projectRoot, "projectRoot").toAbsolutePath().normalize();
        var base = root.resolve(WORKTREES).normalize();
        var path = base.resolve(key).normalize();
        if (!path.startsWith(base) || path.equals(base)) {
            throw new IllegalStateException("The worktree leaves " + WORKTREES + ": " + path);
        }
        var current = root;
        for (var segment : root.relativize(path)) {
            current = current.resolve(segment);
            if (Files.isSymbolicLink(current)) {
                throw new IllegalStateException("A symbolic link is never followed on the way to a worktree: "
                        + current);
            }
        }
        return path;
    }

    /**
     * @param listed   a worktree path as git lists it
     * @param expected the path a primitive derived
     * @return whether both name the same directory
     */
    static boolean samePath(Path listed, Path expected) {
        try {
            return listed.toRealPath().equals(expected.toRealPath());
        } catch (IOException _) {
            return listed.toAbsolutePath().normalize().equals(expected.toAbsolutePath().normalize());
        }
    }
}
