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

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import lombok.Builder;

import de.planmarshall.core.store.ChangeLedgerRecord.ChangeOrigin;

/**
 * The commits of a plan's remediation fixes, read from the rows of its change ledger (Store Schemas § Fix Attribution,
 * PM-WF-7): the {@code commit} rows of the origin {@code remediation_fix}, in ledger order.
 * <p>
 * A rebase that replays a fix appends a new row for the new commit, so the latest row of a class and round is the fix
 * and stands at its own place in the order. A commit that does not resolve any more stays in the list with that state,
 * and so does one whose state could not be read; neither is dropped. A line of the ledger that cannot be read could be a
 * fix as well, so its number is reported: a reader that needs every fix cannot take the list as complete then.
 *
 * @param commits         the fix commits, one per class and round, in ledger order
 * @param unreadableLines the numbers of the ledger's lines that could not be read; empty when the list is complete
 * @since 0.1
 */
public record FixCommits(List<FixCommit> commits, List<Long> unreadableLines) {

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
    public FixCommits {
        commits = List.copyOf(Objects.requireNonNull(commits, "commits"));
        unreadableLines = List.copyOf(Objects.requireNonNull(unreadableLines, "unreadableLines"));
    }

    /**
     * Lists the fix commits of a plan.
     *
     * @param entries the lines of the plan's change ledger ({@link ChangeLedger#read()}), in ledger order
     * @param state   answers for a commit whether the repository still holds it
     * @return the fix commits
     * @throws NullPointerException if an argument is {@code null}
     */
    public static FixCommits of(List<JsonlStoreFile.Entry<ChangeLedgerRecord>> entries,
            Function<String, CommitState> state) {
        Objects.requireNonNull(entries, "entries");
        Objects.requireNonNull(state, "state");
        var latest = new LinkedHashMap<RemediationRound, ChangeLedgerRecord>();
        var unreadable = new ArrayList<Long>();
        for (var entry : entries) {
            switch (entry) {
                case JsonlStoreFile.Accepted<ChangeLedgerRecord>(var _, var row)
                        when row.changeOrigin() == ChangeOrigin.REMEDIATION_FIX -> {
                    latest.remove(row.remediation());
                    latest.put(row.remediation(), row);
                }
                case JsonlStoreFile.Accepted<ChangeLedgerRecord> _ -> {
                    // a row of another origin is no fix
                }
                case JsonlStoreFile.Refused<ChangeLedgerRecord>(var line, var _) -> unreadable.add(line);
            }
        }
        var commits = latest.entrySet().stream().map(fix -> FixCommit.builder().remediation(fix.getKey())
                .commitSha(fix.getValue().commitSha()).recordedAt(fix.getValue().recordedAt())
                .state(state.apply(fix.getValue().commitSha())).build()).toList();
        return new FixCommits(commits, unreadable);
    }

    /** @return whether every line of the ledger was read, so that no fix can be missing from the list */
    public boolean complete() {
        return unreadableLines.isEmpty();
    }
}
