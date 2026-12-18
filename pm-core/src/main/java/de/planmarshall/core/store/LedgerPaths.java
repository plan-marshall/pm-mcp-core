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

import java.util.Objects;
import lombok.experimental.UtilityClass;

/**
 * The one rule of a ledger path (Filesystem Layout § Shared Epic Worktree; Model Work § Epic Landing, item 3): a
 * repository-relative path belongs to the epic ledger while it lies below {@code .marshall/epics/}, and one below
 * {@code .marshall/archived-epics/} belongs to it only while the epic archives. The landing's diff refusal and the
 * epic staging set of {@code StagingSets} both call this rule, so the two cannot drift apart.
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
     * @return whether the path is a ledger path: below {@code .marshall/epics/}, or below
     *         {@code .marshall/archived-epics/} while archiving
     * @throws NullPointerException if the path is {@code null}
     */
    public static boolean isLedgerPath(String path, boolean archiving) {
        Objects.requireNonNull(path, "path");
        return path.startsWith(ACTIVE_DIRECTORY + "/")
                || archiving && path.startsWith(ARCHIVED_DIRECTORY + "/");
    }
}
