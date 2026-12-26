/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.findings;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import lombok.Builder;

/**
 * The commits of a plan's remediation fixes, one per class and round, in the order of its change ledger (Store Schemas
 * § Fix Attribution, PM-WF-7). The reader over the ledger is {@code core.store.FixCommits}.
 *
 * @param commits         the fix commits, in ledger order
 * @param unreadableLines the numbers of the ledger's lines that could not be read; one of them may be a fix, so the list
 *                        is complete only without any
 * @since 0.1
 */
public record RemediationFixes(List<FixCommit> commits, List<Long> unreadableLines) {

    /** What the repository says about a recorded commit. */
    public enum CommitState {
        /** The commit resolves. */
        RESOLVED,
        /** The repository was read and holds no such commit. */
        UNRESOLVED,
        /** The repository could not be read, so nothing is known about the commit. */
        UNREAD
    }

    /**
     * The commit of one remediation round.
     *
     * @param remediation the class and round of the fix
     * @param commitSha   the fix commit, 40 lower-case hexadecimal digits
     * @param recordedAt  the instant its row was recorded
     * @param state       what the repository says about the commit
     * @since 0.1
     */
    @Builder
    public record FixCommit(RemediationRound remediation, String commitSha, Instant recordedAt, CommitState state) {

        /** @throws NullPointerException if a component is {@code null} */
        public FixCommit {
            Objects.requireNonNull(remediation, "remediation");
            Objects.requireNonNull(commitSha, "commitSha");
            Objects.requireNonNull(recordedAt, "recordedAt");
            Objects.requireNonNull(state, "state");
        }
    }

    /** @throws NullPointerException if a list or an element is {@code null} */
    public RemediationFixes {
        commits = List.copyOf(Objects.requireNonNull(commits, "commits"));
        unreadableLines = List.copyOf(Objects.requireNonNull(unreadableLines, "unreadableLines"));
    }

    /** @return whether every line of the ledger was read, so that no fix can be missing from the list */
    public boolean complete() {
        return unreadableLines.isEmpty();
    }
}
