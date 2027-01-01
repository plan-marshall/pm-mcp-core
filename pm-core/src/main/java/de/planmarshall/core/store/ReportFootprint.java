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

import java.util.List;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The three-way footprint reconciliation of one plan in a quality report (PM-WF-30, Store Schemas § Three-Way File
 * Footprint Reconciliation), taken from the persisted capture of the plan's own worktree. A capture that was not
 * measured is published as what it is and never as an empty reconciliation.
 *
 * @param planId               the plan
 * @param state                the state of the capture, or that the change ledger was not read
 * @param cause                why one of the two is missing; {@code null} when no cause is recorded
 * @param declaredDerived      the declared files against the derived ones; {@code null} unless measured
 * @param declaredRealized     the declared files against the realized ones; {@code null} unless measured
 * @param derivedRealized      the derived files against the realized ones; {@code null} unless measured
 * @param modifyShortfall      the expected modifications nobody made
 * @param untouchedConditional the conditional modifications nobody made
 * @param untouchedReadOnly    the read-only references nobody touched
 * @param coverage             the expected modifications that were made, over all of them
 * @param unplanned            the changed files nobody planned
 * @param autofixPaths         the files a quality gate changed
 * @param deliverables         the result per deliverable
 * @param deliverablesUnread   why the deliverables could not be read; {@code null} when they were
 * @since 0.1
 */
@Builder(toBuilder = true)
public record ReportFootprint(String planId, String state, @Nullable String cause, @Nullable Difference declaredDerived,
@Nullable Difference declaredRealized, @Nullable Difference derivedRealized, List<String> modifyShortfall,
List<String> untouchedConditional, List<String> untouchedReadOnly, ReportCount coverage, List<String> unplanned,
List<String> autofixPaths, List<Deliverable> deliverables, @Nullable String deliverablesUnread) {

    /** The state of a capture that was measured. */
    public static final String MEASURED = "measured";

    /**
     * The state of a measured capture when the change ledger of the plan cannot be read. Who made a change is not known
     * then, so no file is named as unplanned or as changed by a quality gate.
     */
    public static final String CHANGE_LEDGER_UNREAD = "change_ledger_unread";

    /**
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if the state is blank, a comparison is given for a capture that was not
     *                                  measured or is missing, or a change is attributed without the change ledger
     */
    public ReportFootprint {
        Objects.requireNonNull(planId, "planId");
        if (state.isBlank()) {
            throw new IllegalArgumentException("a capture names its state");
        }
        Objects.requireNonNull(coverage, "coverage");
        modifyShortfall = List.copyOf(modifyShortfall);
        untouchedConditional = List.copyOf(untouchedConditional);
        untouchedReadOnly = List.copyOf(untouchedReadOnly);
        unplanned = List.copyOf(unplanned);
        autofixPaths = List.copyOf(autofixPaths);
        deliverables = List.copyOf(deliverables);
        var isLedgerUnread = CHANGE_LEDGER_UNREAD.equals(state);
        if (isLedgerUnread && !(unplanned.isEmpty() && autofixPaths.isEmpty())) {
            throw new IllegalArgumentException("without the change ledger nobody knows who made a change");
        }
        var isMeasured = isLedgerUnread || MEASURED.equals(state);
        if ((declaredDerived != null) != isMeasured || (declaredRealized != null) != isMeasured
                || (derivedRealized != null) != isMeasured) {
            throw new IllegalArgumentException("a measured capture, and only that, has the three comparisons");
        }
        if (deliverablesUnread != null && !deliverables.isEmpty()) {
            throw new IllegalArgumentException("unread deliverables bring no deliverable result");
        }
    }

    /**
     * What two sets of files do not share.
     *
     * @param firstOnly  the files of the first set alone
     * @param secondOnly the files of the second set alone
     */
    public record Difference(List<String> firstOnly, List<String> secondOnly) {

        /** @throws NullPointerException if a list is {@code null} */
        public Difference {
            firstOnly = List.copyOf(firstOnly);
            secondOnly = List.copyOf(secondOnly);
        }
    }

    /**
     * The result of one deliverable.
     *
     * @param deliverable     its number
     * @param coverage        its expected modifications that were made, over all of them
     * @param modifyShortfall those nobody made
     */
    public record Deliverable(int deliverable, ReportCount coverage, List<String> modifyShortfall) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the number is negative
         */
        public Deliverable {
            if (deliverable < 0) {
                throw new IllegalArgumentException("a deliverable has no negative number");
            }
            Objects.requireNonNull(coverage, "coverage");
            modifyShortfall = List.copyOf(modifyShortfall);
        }
    }
}
