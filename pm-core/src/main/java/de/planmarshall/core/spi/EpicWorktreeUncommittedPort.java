/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import java.nio.file.Path;
import java.util.SortedSet;

/**
 * The read half of the stranded-change guard for uncommitted epic-ledger changes (Filesystem Layout § Shared Epic
 * Worktree, *Stranded-Change Guard*): the changed, deleted and untracked paths under {@code .marshall/epics/**} of an
 * enrolled project's primary checkout, read before the first ledger write is routed into the shared epic worktree. The
 * adapter of the git contract and the guard of the shared epic worktree consume this port; it declares no path rule of
 * its own and lets a failed read surface as a fault, so the guard fails closed rather than reading a failure as clean.
 *
 * @since 0.1
 */
public interface EpicWorktreeUncommittedPort {

    /**
     * @param primaryCheckout the canonical root of the primary checkout
     * @return the repository-relative paths under {@code .marshall/epics/**} that are changed, deleted or untracked in
     *         the primary checkout, sorted; empty when the checkout is clean there
     */
    SortedSet<String> uncommittedPaths(Path primaryCheckout);
}
