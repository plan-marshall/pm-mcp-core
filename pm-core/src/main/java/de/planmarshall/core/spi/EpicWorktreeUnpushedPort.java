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
 * The read half of the stranded-change guard for unpushed epic-ledger commits (Filesystem Layout § Shared Epic
 * Worktree, *Stranded-Change Guard*): the paths under {@code .marshall/epics/**} that the commits of the primary
 * checkout's HEAD not reachable from its remote default-branch tracking ref touch, supplemented by any epic-ledger path
 * whose tree differs between the merge base of HEAD and that ref and HEAD (so remote-only advances are excluded and a
 * local merge retaining divergent ledger content is included). The adapter of the git contract's path-limited log and
 * diff, and the guard of the shared epic worktree consume this port; a failed read surfaces as a fault, so the guard
 * fails closed rather than reading a failure as clean.
 *
 * @since 0.1
 */
public interface EpicWorktreeUnpushedPort {

    /**
     * @param primaryCheckout the canonical root of the primary checkout
     * @return the repository-relative paths under {@code .marshall/epics/**} touched by the unpushed commits of the
     *         primary checkout or differing between the remote default-branch tracking ref and HEAD, sorted; empty when
     *         every epic-ledger commit is reachable from that ref and no epic-ledger path differs
     */
    SortedSet<String> unpushedPaths(Path primaryCheckout);
}
