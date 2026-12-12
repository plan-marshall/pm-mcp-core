/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

/**
 * The closed list of the acts an operator performs on an epic (Model Work § An Epic's Actions): next plan, decompose
 * again, the automatic switch, the overlap and parallelization settings, review, archive and cancel. Chat is listed
 * read-only, because it writes nothing. The list is the vocabulary {@link EpicActGuard} answers over; a new act is added
 * here and given its rule in the guard, and the completeness test derives the expected set from this enum at run time.
 *
 * @since 0.1
 */
public enum EpicAct {

    /** Start the next launchable row now. */
    NEXT_PLAN("next-plan", false),
    /** Run the decomposition again over the staged rows. */
    DECOMPOSE_AGAIN("decompose-again", false),
    /** Switch {@code auto_start} on or off. */
    AUTOMATIC_SWITCH("automatic-switch", false),
    /** Change {@code overlap_max_files} or {@code parallelization_scope}. */
    SETTINGS("settings", false),
    /** Open the review of the findings or the watches. */
    REVIEW("review", false),
    /** Run the archive check and archive the epic. */
    ARCHIVE("archive", false),
    /** End the epic through its archive path as cancelled. */
    CANCEL("cancel", false),
    /** Chat about the epic; a read-only act. */
    CHAT("chat", true);

    private final String wireName;
    private final boolean readOnly;

    EpicAct(String wireName, boolean readOnly) {
        this.wireName = wireName;
        this.readOnly = readOnly;
    }

    /** @return the name of the act in a representation */
    public String wireName() {
        return wireName;
    }

    /** @return whether the act writes nothing */
    public boolean readOnly() {
        return readOnly;
    }
}
