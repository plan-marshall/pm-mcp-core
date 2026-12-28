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
 * deliverable whose paths are all build-neutral, builds nothing: the state ends {@value #SUCCEEDED} with the empty
 * scope recorded. A changed path that no route claims never ends so: the modules of the claimed paths are still built,
 * the path is named in the decision, and the state ends {@value #INDETERMINATE} whatever the build answers, because a
 * change nobody can build is not built. The change entries are the history of the deliverable, so a path a remediation
 * commit took back is still among them: an unclaimed path that no longer differs from the plan's base at {@code HEAD}
 * is dropped from the unclaimed ones, where the caller can read that. Deleted and renamed paths the caller cannot read
 * end the same way, and a build map that is absent or invalid ends {@value #REFUSED} with the map's reason.
 *
 * @since 0.1
 */
@UtilityClass
public class DeliverableBuildScope {

    /** The end of the state when the scope is empty and no build runs. */
    public static final String SUCCEEDED = "succeeded";

    /**
     * The end of the state when a changed path is left that no route claims, or the deleted and renamed paths are not
     * known.
     */
    public static final String INDETERMINATE = "indeterminate";

    /** The end of the state when the build map is absent or invalid. */
    public static final String REFUSED = "refused";

    /**
     * The build scope of a deliverable.
     *
     * @param deliverableId the deliverable, {@code D<n>}
     * @param changedPaths  the paths of its change entries, sorted
     * @param decision      the scope decision over those paths
     * @param endState      {@value DeliverableBuildScope#SUCCEEDED} when no build runs and nothing is left unbuilt;
     *                      {@value DeliverableBuildScope#INDETERMINATE} or {@value DeliverableBuildScope#REFUSED}
     *                      when the scope cannot say that the change is built, which no fate of a build of the claimed
     *                      modules turns into {@code succeeded}; {@code null} when the state runs the build and ends
     *                      with its fate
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

        /** @return whether the deliverable runs no build and leaves nothing unbuilt */
        public boolean buildsNothing() {
            return decision.buildsNothing();
        }

        /** @return whether a build of the scoped modules, or of the whole tree, runs */
        public boolean runsBuild() {
            return decision.kind() == VerificationScope.Kind.WHOLE_TREE
                    || decision.kind() == VerificationScope.Kind.MODULES && !decision.modules().isEmpty();
        }
    }

    /**
     * Derives the build scope of a deliverable from its change entries.
     *
     * @param deliverableId  the deliverable, {@code D<n>}
     * @param ledger         the rows of the plan's change ledger; only the {@code change} rows of the deliverable
     *                       are read
     * @param relocatedPaths the paths the commits of this deliverable deleted or renamed, both sides of a rename; a
     *                       side its change rows do not name counts too. {@code null} when the caller cannot read
     *                       them: they are then unknown, not none. Not read for a deliverable without a change entry
     * @param differingPaths the paths whose state at {@code HEAD} differs from the plan's base, a rename without
     *                       detection as its two sides ({@code git diff -z --name-only --no-renames <base> HEAD};
     *                       without {@code -z} git quotes a name outside ASCII or with a quote, a backslash or a
     *                       control character, which then equals no path here; the caller splits the output at the
     *                       NUL bytes and never at a line end). An
     *                       unclaimed path that is not among them was taken back and holds the deliverable no more;
     *                       {@code null} when the caller cannot read them, and then every unclaimed path counts
     * @param routing        the routes of the build map
     * @return the scope, with the end {@value #SUCCEEDED} when it is empty
     * @throws NullPointerException if the deliverable, the ledger, the routing or an element is {@code null}
     */
    public static Scope of(String deliverableId, List<ChangeLedgerRecord> ledger,
            @Nullable Collection<String> relocatedPaths, @Nullable Collection<String> differingPaths,
            BuildMapRouting routing) {
        Objects.requireNonNull(deliverableId, "deliverableId");
        Objects.requireNonNull(ledger, "ledger");
        var changed = new TreeSet<String>();
        for (var row : ledger) {
            Objects.requireNonNull(row, "row");
            if (row.kind() == ChangeLedgerRecord.Kind.CHANGE && deliverableId.equals(row.deliverableId())) {
                changed.addAll(row.changedPaths());
            }
        }
        var decision = decide(changed, relocatedPaths, differingPaths, routing);
        return Scope.builder()
                .deliverableId(deliverableId)
                .changedPaths(new ArrayList<>(changed))
                .decision(decision)
                .endState(endOf(decision))
                .build();
    }

    private static VerificationScope.Decision decide(TreeSet<String> changed,
            @Nullable Collection<String> relocatedPaths, @Nullable Collection<String> differingPaths,
            BuildMapRouting routing) {
        if (changed.isEmpty()) {
            return VerificationScope.of(changed, List.of(), routing);
        }
        if (relocatedPaths == null) {
            return VerificationScope.Decision.builder().kind(VerificationScope.Kind.INDETERMINATE).modules(List.of())
                    .noModule(List.of()).unclaimed(List.of()).widenedBy(List.of())
                    .reason("the deleted and renamed paths of the deliverable's commits are not known").build();
        }
        return VerificationScope.of(changed, relocatedPaths, differingPaths, routing);
    }

    private static @Nullable String endOf(VerificationScope.Decision decision) {
        return switch (decision.kind()) {
            case REFUSED -> REFUSED;
            case INDETERMINATE -> INDETERMINATE;
            case MODULES, WHOLE_TREE -> {
                if (decision.leavesUnclaimed()) {
                    yield INDETERMINATE;
                }
                yield decision.buildsNothing() ? SUCCEEDED : null;
            }
        };
    }
}
