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
import java.time.Instant;
import java.util.Optional;

/**
 * The engine port through which the epic archive asks the epic ledger resolution seam of the shared epic worktree for
 * the two directories it moves between (Filesystem Layout § Plan &amp; Epic Archives; Model Work § An Epic's Actions):
 * the active ledger directory and the archived directory with its UTC date suffix. The resolver belongs to
 * {@code PLAN-CL-84}; the archive declares the port and the assembly fills it, so the engine holds no path rule of its
 * own.
 *
 * @since 0.1
 */
public interface EpicLedgerResolverPort {

    /**
     * Resolves the epic's active ledger directory in the shared epic worktree without creating it.
     *
     * @param epicId the epic whose ledger is resolved
     * @return the epic's active ledger directory in the shared epic worktree
     */
    Path ledgerDirectory(String epicId);

    /**
     * @param epicId the epic whose archive directory is resolved
     * @param at     the instant of the archive; its UTC date is the dated suffix, never parsed for identity
     * @return the epic's archived ledger directory in the shared epic worktree
     */
    Path archivedDirectory(String epicId, Instant at);

    /**
     * Finds the archived ledger directory that holds the epic's header, identified only by the {@code epic_id} in
     * {@code epic.json} and never by the dated directory suffix.
     *
     * @param epicId the epic whose archived ledger is located
     * @return the archived directory, or empty when no archived ledger names the epic
     */
    Optional<Path> existingArchivedDirectory(String epicId);
}
