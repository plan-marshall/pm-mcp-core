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

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

import de.planmarshall.core.findings.Finding;
import org.jspecify.annotations.Nullable;

/**
 * The port over the project's archived plans that answers the archived plans' findings and the per-round records of
 * {@code PLAN-CL-41} (Phase Workflows § Security Audit Calibration, item 5; ADR {@code workflow-finalize/007}).
 * <p>
 * {@code SecurityHistory} in {@code pm-workflow} reads the security history through this port: the {@code security_audit}
 * findings resolved {@code fixed} of the archived plans on the plan footprint, and for each such finding the per-round
 * record of the round that carried it, which names the fix commit. The finding record has no fix-commit member of a
 * resolved finding ({@code introduced_by} names the fix that introduced one), so the fix commit comes from the round
 * record alone.
 * <p>
 * The adapter over {@code PLAN-CL-15}'s archive layout is {@code core.store.ArchivedFindingsStoreReader}: it reads
 * {@code archive/<plan_id>/findings.jsonl} and names the archive entries it cannot read. The per-round record of
 * {@code PLAN-CL-41} has not landed yet; the adapter answers no round records, and a finding without a round record is
 * listed with its fix commit stated as {@code unknown}. An adapter for a round record outside {@code pm-core}'s reach
 * is owed to {@code plan-marshall-mcp}.
 *
 * @since 0.1
 */
public interface ArchivedFindingsReader {

    /**
     * Reads the archived plans: each plan's findings and per-round records, and the names of the archives that could
     * not be read.
     *
     * @return the archive read
     */
    Archive readArchive();

    /**
     * One reading of the project's archive.
     *
     * @param plans     the archived plans whose findings ledger could be read, in archive order
     * @param unreadable the names of the archives that could not be read (the archive root or a plan directory); empty
     *                   when every archive entry was read
     * @since 0.1
     */
    record Archive(List<Plan> plans, List<String> unreadable) {

        /**
         * @throws NullPointerException     if a list or an element is {@code null}
         * @throws IllegalArgumentException if an unreadable name is blank
         */
        public Archive {
            plans = List.copyOf(Objects.requireNonNull(plans, "plans"));
            unreadable = List.copyOf(Objects.requireNonNull(unreadable, "unreadable"));
            for (var name : unreadable) {
                if (name.isBlank()) {
                    throw new IllegalArgumentException("an unreadable archive name must not be blank");
                }
            }
        }
    }

    /**
     * One archived plan as the history reads it.
     *
     * @param planId       the archived plan's id (its archive directory name)
     * @param findings     every readable finding record of the plan's ledger, in archive order; empty when the plan
     *                     had no findings
     * @param roundRecords the per-round records of the plan; empty until {@code PLAN-CL-41} lands
     * @since 0.1
     */
    record Plan(String planId, List<Finding> findings, List<RoundRecord> roundRecords) {

        /**
         * @throws NullPointerException     if a component or an element is {@code null}
         * @throws IllegalArgumentException if the plan id is blank
         */
        public Plan {
            Objects.requireNonNull(planId, "planId");
            findings = List.copyOf(Objects.requireNonNull(findings, "findings"));
            roundRecords = List.copyOf(Objects.requireNonNull(roundRecords, "roundRecords"));
            if (planId.isBlank()) {
                throw new IllegalArgumentException("planId must not be blank");
            }
        }
    }

    /**
     * One per-round record of {@code PLAN-CL-41} deliverable 5: the round a charged fix belongs to, the ids of the
     * findings the round's fix task carried and the fix commit where it exists.
     *
     * @param round      the round, the value of {@code fix_used} the fix charged; at least 1
     * @param findingIds the ids of the findings the round carried, in carried order; may be empty
     * @param fixCommit  the fix commit of the round, 40 lower-case hexadecimal digits; {@code null} when the record
     *                   names no fix commit
     * @since 0.1
     */
    record RoundRecord(int round, List<String> findingIds, @Nullable String fixCommit) {

        private static final Pattern COMMIT_SHA = Pattern.compile("^[0-9a-f]{40}$");

        /**
         * @throws NullPointerException     if the finding ids list or an element is {@code null}
         * @throws IllegalArgumentException if the round is below 1, a finding id is blank or repeated, or the fix
         *                                  commit is set and is not a 40-digit lower-case SHA
         */
        public RoundRecord {
            findingIds = List.copyOf(Objects.requireNonNull(findingIds, "findingIds"));
            if (round < 1) {
                throw new IllegalArgumentException("round must be at least 1");
            }
            var seen = new HashSet<String>();
            for (var findingId : findingIds) {
                if (findingId.isBlank()) {
                    throw new IllegalArgumentException("a finding id must not be blank");
                }
                if (!seen.add(findingId)) {
                    throw new IllegalArgumentException("the finding id '%s' is listed twice".formatted(findingId));
                }
            }
            if (fixCommit != null && !COMMIT_SHA.matcher(fixCommit).matches()) {
                throw new IllegalArgumentException("fixCommit must be a 40-digit lower-case SHA");
            }
        }
    }
}
