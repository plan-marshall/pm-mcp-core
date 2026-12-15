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

/**
 * The engine port through which {@code epic.next-work} reads whether the epic archive commit stepped out and whether the
 * archived ledger landed (Model Work § Epic Workflow, _Next work_; watch PM-WATCH-DISP-50). The epic landing job and
 * its {@code LandingOutcome} belong to {@code PLAN-CL-84}; the archive declares the port and the assembly fills it, so
 * the engine holds no hard edge to the landing job.
 *
 * @since 0.1
 */
public interface EpicArchiveLandingPort {

    /**
     * @param epicId the epic whose archive landing is read
     * @return what the landing recorded for the epic's archive
     */
    ArchiveLanding landing(String epicId);

    /**
     * The landing facts of one epic archive.
     *
     * @param commitSteppedOut whether the archive commit stepped out and left the move uncommitted
     * @param ledgerLanded     whether the archived ledger is landed on the default branch
     */
    record ArchiveLanding(boolean commitSteppedOut, boolean ledgerLanded) {
    }
}
