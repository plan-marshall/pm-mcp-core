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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.findings.FixDiffReader;
import de.planmarshall.core.findings.RemediationFixes;
import de.planmarshall.core.findings.RemediationFixes.CommitState;
import de.planmarshall.core.findings.RemediationFixes.FixCommit;
import de.planmarshall.core.findings.RemediationRound;
import de.planmarshall.core.store.ChangeLedgerRecord.ChangeOrigin;

/**
 * Reads the commits of a plan's remediation fixes from the rows of its change ledger (Store Schemas § Fix Attribution,
 * PM-WF-7): the {@code commit} rows of the origin {@code remediation_fix}, in ledger order.
 * <p>
 * For a fix that a rebase replayed, the assembly appends a row of the new commit, so the latest row of a class and round
 * is the fix and stands at its own place in the order. A commit that does not resolve any more stays in the list with that state,
 * and so does one whose state could not be read; neither is dropped. A line of the ledger that cannot be read could be a
 * fix as well, so its number is reported.
 *
 * @since 0.1
 */
@UtilityClass
public class FixCommits {

    /**
     * Lists the fix commits of a plan.
     *
     * @param entries the lines of the plan's change ledger ({@link ChangeLedger#read()}), in ledger order
     * @param state   answers for a commit whether the repository still holds it
     * @return the fix commits
     * @throws NullPointerException if an argument is {@code null}
     */
    public static RemediationFixes of(List<JsonlStoreFile.Entry<ChangeLedgerRecord>> entries,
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
        return new RemediationFixes(commits, unreadable);
    }

    /**
     * Lists the fix commits of a plan, with the state of each commit read from the repository.
     *
     * @param entries the lines of the plan's change ledger ({@link ChangeLedger#read()}), in ledger order
     * @param git     the port the repository is read through
     * @return the fix commits
     * @throws NullPointerException if an argument is {@code null}
     */
    public static RemediationFixes of(List<JsonlStoreFile.Entry<ChangeLedgerRecord>> entries, FixDiffReader git) {
        Objects.requireNonNull(git, "git");
        // a commit the repository holds is the merge base of itself with itself
        return of(entries, commit -> switch (git.mergeBase(commit, commit)) {
            case FixDiffReader.Read<String> _ -> CommitState.RESOLVED;
            case FixDiffReader.Unresolved<String> _ -> CommitState.UNRESOLVED;
            case FixDiffReader.Failed<String> _ -> CommitState.UNREAD;
        });
    }
}
