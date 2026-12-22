/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ChangeLedgerRecord;

/**
 * The build scope of one deliverable in the state {@code execute.deliverable-build} (Phase Workflows § Per-Deliverable
 * Module Build).
 * <p>
 * The scope is derived from the {@code changed_paths} of the deliverable's change entries in the change ledger, its
 * chain-tail commit and the remediation commits made for it, over the build map, by the rules of the end-of-phase
 * sweep ({@link VerificationScope}). The declared {@code deliverables[].module} plays no part: the function does not
 * take it. A deliverable whose entries changed no path, which a read-only deliverable ending {@code clean} is, and a
 * deliverable none of whose paths a module claims, builds nothing: the state ends {@value #SUCCEEDED} with the empty
 * scope recorded.
 *
 * @since 0.1
 */
@UtilityClass
public class DeliverableBuildScope {

    /** The end of the state when the scope is empty and no build runs. */
    public static final String SUCCEEDED = "succeeded";

    /**
     * The build scope of a deliverable.
     *
     * @param deliverableId the deliverable, {@code D<n>}
     * @param changedPaths  the paths of its change entries, sorted
     * @param decision      the scope decision over those paths
     * @param endState      {@value DeliverableBuildScope#SUCCEEDED} when no build runs; {@code null} when the state
     *                      runs the build and ends with its fate
     * @since 0.1
     */
    @Builder
    public record Scope(String deliverableId, List<String> changedPaths, VerificationScope.Decision decision,
    @Nullable String endState) {

        /**
         * @throws NullPointerException if a required value is {@code null}
         */
        public Scope {
            Objects.requireNonNull(deliverableId, "deliverableId");
            changedPaths = List.copyOf(Objects.requireNonNull(changedPaths, "changedPaths"));
            Objects.requireNonNull(decision, "decision");
        }

        /** @return whether the deliverable runs no build */
        public boolean buildsNothing() {
            return decision.buildsNothing();
        }
    }

    /**
     * Derives the build scope of a deliverable from its change entries.
     *
     * @param deliverableId  the deliverable, {@code D<n>}
     * @param ledger         the rows of the plan's change ledger; only the {@code change} rows of the deliverable
     *                       are read
     * @param relocatedPaths the paths the commits of this deliverable deleted or renamed, both sides of a rename; a
     *                       side its change rows do not name counts too. Not read for a deliverable without a
     *                       change entry
     * @param routing        the routes of the build map
     * @return the scope, with the end {@value #SUCCEEDED} when it is empty
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static Scope of(String deliverableId, List<ChangeLedgerRecord> ledger, Collection<String> relocatedPaths,
            BuildMapRouting routing) {
        Objects.requireNonNull(deliverableId, "deliverableId");
        Objects.requireNonNull(ledger, "ledger");
        Objects.requireNonNull(relocatedPaths, "relocatedPaths");
        var changed = new TreeSet<String>();
        for (var row : ledger) {
            Objects.requireNonNull(row, "row");
            if (row.kind() == ChangeLedgerRecord.Kind.CHANGE && deliverableId.equals(row.deliverableId())) {
                changed.addAll(row.changedPaths());
            }
        }
        var decision = VerificationScope.of(changed, changed.isEmpty() ? List.of() : relocatedPaths, routing);
        return Scope.builder()
                .deliverableId(deliverableId)
                .changedPaths(new ArrayList<>(changed))
                .decision(decision)
                .endState(decision.buildsNothing() ? SUCCEEDED : null)
                .build();
    }
}
