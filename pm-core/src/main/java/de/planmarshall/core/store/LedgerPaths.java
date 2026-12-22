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

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import lombok.experimental.UtilityClass;

/**
 * The one rule of a ledger path (Filesystem Layout § Shared Epic Worktree; Model Work § Epic Landing): a
 * repository-relative path belongs to the epic ledger while it lies below {@code .marshall/epics/}, and one below
 * {@code .marshall/archived-epics/} belongs to it only while the epic archives. The landing's diff refusal and the
 * epic staging set of {@code StagingSets} both call this rule, so the two cannot drift apart.
 * <p>
 * A path is normalised and confined before the prefix test: an absolute path, a backslash, or a path carrying a
 * {@code ..} or {@code .} segment is never a ledger path, so {@code .marshall/epics/../config/project.json} cannot pass
 * as one.
 *
 * @since 0.1
 */
@UtilityClass
public class LedgerPaths {

    /** The active epic ledger root below the checkout, without its trailing separator. */
    public static final String ACTIVE_DIRECTORY = ".marshall/epics";

    /** The archived epic ledger root below the checkout, without its trailing separator. */
    public static final String ARCHIVED_DIRECTORY = ".marshall/archived-epics";

    /**
     * @param path      a repository-relative path
     * @param archiving whether the epic archives; read only below the archived root
     * @return whether the path, in normal form, is a ledger path: below {@code .marshall/epics/}, or below
     *         {@code .marshall/archived-epics/} while archiving
     * @throws NullPointerException if the path is {@code null}
     */
    public static boolean isLedgerPath(String path, boolean archiving) {
        Objects.requireNonNull(path, "path");
        var normal = normalForm(path);
        if (normal.isEmpty()) {
            return false;
        }
        var normalized = normal.get();
        return normalized.startsWith(ACTIVE_DIRECTORY + "/")
                || archiving && normalized.startsWith(ARCHIVED_DIRECTORY + "/");
    }

    /**
     * @param path a repository-relative path
     * @return the path in normal form, or empty when it is absolute, carries a backslash, cannot be parsed, or is
     *         not already normal
     */
    private static Optional<String> normalForm(String path) {
        if (path.isEmpty() || path.startsWith("/") || path.contains("\\")) {
            return Optional.empty();
        }
        Path candidate;
        try {
            candidate = Path.of(path);
        } catch (InvalidPathException _) {
            return Optional.empty();
        }
        if (candidate.isAbsolute() || !candidate.normalize().equals(candidate)) {
            return Optional.empty();
        }
        return Optional.of(candidate.toString());
    }
}
