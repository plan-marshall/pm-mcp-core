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
 * The commits of a plan's remediation fixes in the order of its change ledger (Store Schemas § Fix Attribution,
 * PM-WF-7): one per class and round, and beside them every row a round recorded. The reader over the ledger is
 * {@code core.store.FixCommits}.
 * <p>
 * A round has one fix commit, the latest row that names it, and the balance has one row per round. A round can record
 * several rows all the same: a fix in two commits, and the commit a rebase replayed beside the one it replaced. The
 * comparison of a finding with the fixes reads every row, and so does the search for the first fix commit, because
 * the earlier commit of a round wrote lines too.
 *
 * @param commits         the fix commit of each class and round, in ledger order
 * @param rows            every {@code commit} row of the origin {@code remediation_fix}, in ledger order
 * @param unreadableLines the numbers of the ledger's lines that could not be read; one of them may be a fix, so the list
 *                        is complete only without any
 * @since 0.1
 */
public record RemediationFixes(List<FixCommit> commits, List<FixCommit> rows, List<Long> unreadableLines) {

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
        rows = List.copyOf(Objects.requireNonNull(rows, "rows"));
        unreadableLines = List.copyOf(Objects.requireNonNull(unreadableLines, "unreadableLines"));
    }

    /**
     * The fixes of a plan whose rounds recorded one row each, so that the rows are the fix commits.
     *
     * @param commits         the fix commit of each class and round, in ledger order
     * @param unreadableLines the lines of the ledger that could not be read
     * @throws NullPointerException if a list or an element is {@code null}
     */
    public RemediationFixes(List<FixCommit> commits, List<Long> unreadableLines) {
        this(commits, commits, unreadableLines);
    }

    /** @return whether every line of the ledger was read, so that no fix can be missing from the list */
    public boolean complete() {
        return unreadableLines.isEmpty();
    }
}
