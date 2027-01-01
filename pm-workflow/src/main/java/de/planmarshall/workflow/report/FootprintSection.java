/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.report;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ReportCount;
import de.planmarshall.core.store.ReportCount.ZeroReason;
import de.planmarshall.core.store.ReportFootprint;
import de.planmarshall.core.store.ReportFootprint.Deliverable;
import de.planmarshall.core.store.ReportFootprint.Difference;
import de.planmarshall.workflow.finalize.FootprintReconciliation;
import de.planmarshall.workflow.finalize.FootprintReconciliation.Comparison;
import de.planmarshall.workflow.finalize.FootprintReconciliation.Coverage;
import de.planmarshall.workflow.finalize.FootprintReconciliation.Indeterminate;
import de.planmarshall.workflow.finalize.FootprintReconciliation.IndeterminateComparison;
import de.planmarshall.workflow.finalize.FootprintReconciliation.IndeterminateCoverage;
import de.planmarshall.workflow.finalize.FootprintReconciliation.Measured;
import de.planmarshall.workflow.finalize.FootprintReconciliation.MeasuredComparison;
import de.planmarshall.workflow.finalize.FootprintReconciliation.MeasuredCoverage;
import de.planmarshall.workflow.finalize.FootprintReconciliation.NotDerivableCoverage;

/**
 * The footprint section of the quality report (PM-WF-30, Phase Workflows § Footprint Reconciliation): the three-way
 * reconciliation over the persisted capture of the plan's own worktree, never over a footprint resolved from a pull
 * request.
 */
@UtilityClass
class FootprintSection {

    /** The state of a plan whose reference record cannot be read. */
    static final String NOT_CAPTURED = "not_captured";

    /** The reason of a figure over a capture that was not measured. */
    static final String INDETERMINATE = "indeterminate";

    static ReportFootprint of(QualityInputs inputs) {
        var referencesReading = inputs.footprint().references();
        var references = referencesReading.content();
        var changesReading = inputs.footprint().changeLedger();
        var changes = changesReading.content();
        var deliverables = inputs.footprint().deliverables();
        var unreadDeliverables = deliverablesUnread(inputs);
        if (references == null || referencesReading.partial()) {
            return unmeasured(inputs, NOT_CAPTURED, references == null ? referencesReading.missing()
                    : referencesReading.partialReason());
        }
        var result = FootprintReconciliation.reconcile(references, Objects.requireNonNullElse(changes, List.of()),
                unreadDeliverables.isPresent() ? List.of() : Objects.requireNonNullElse(deliverables.content(),
                        List.of()));
        var published = published(inputs, result);
        if (changes != null && !changesReading.partial() || !ReportFootprint.MEASURED.equals(published.state())) {
            return published;
        }
        return published.toBuilder().state(ReportFootprint.CHANGE_LEDGER_UNREAD)
                .cause(changes == null ? changesReading.missing() : changesReading.partialReason())
                .unplanned(List.of()).autofixPaths(List.of()).build();
    }

    private static ReportFootprint published(QualityInputs inputs, FootprintReconciliation.Reconciliation result) {
        return ReportFootprint.builder().planId(inputs.planId())
                .state(switch (result.status()) {
                    case Measured() -> ReportFootprint.MEASURED;
                    case Indeterminate(var state, _) -> state;
                })
                .cause(result.status() instanceof Indeterminate(_, var cause) ? cause : null)
                .declaredDerived(difference(result.declaredVsDerived()).orElse(null))
                .declaredRealized(difference(result.declaredVsRealized()).orElse(null))
                .derivedRealized(difference(result.derivedVsRealized()).orElse(null))
                .modifyShortfall(sorted(result.modifyShortfall()))
                .untouchedConditional(sorted(result.untouchedConditionalModifications()))
                .untouchedReadOnly(sorted(result.untouchedReadOnlyReferences()))
                .coverage(count(result.coverage())).unplanned(sorted(result.unplanned()))
                .autofixPaths(sorted(result.qualityGateAutofixPaths()))
                .deliverables(result.deliverables().stream().map(each -> new Deliverable(each.deliverable(),
                        count(each.coverage()), sorted(each.modifyShortfall()))).toList())
                .deliverablesUnread(deliverablesUnread(inputs).orElse(null))
                .build();
    }

    private static ReportFootprint unmeasured(QualityInputs inputs, String state, @Nullable String cause) {
        return ReportFootprint.builder().planId(inputs.planId()).state(state).cause(cause)
                .modifyShortfall(List.of()).untouchedConditional(List.of()).untouchedReadOnly(List.of())
                .coverage(ReportCount.withheld(0, INDETERMINATE)).unplanned(List.of()).autofixPaths(List.of())
                .deliverables(List.of()).deliverablesUnread(deliverablesUnread(inputs).orElse(null)).build();
    }

    private static Optional<String> deliverablesUnread(QualityInputs inputs) {
        var deliverables = inputs.footprint().deliverables();
        return deliverables.content() == null ? Optional.ofNullable(deliverables.missing())
                : Optional.ofNullable(deliverables.partialReason());
    }

    private static Optional<Difference> difference(Comparison comparison) {
        return switch (comparison) {
            case MeasuredComparison(var first, var second) ->
                Optional.of(new Difference(sorted(first), sorted(second)));
            case IndeterminateComparison _ -> Optional.empty();
        };
    }

    private static ReportCount count(Coverage coverage) {
        return switch (coverage) {
            case MeasuredCoverage(var expected, var realized, _) ->
                ReportCount.measured(realized, expected, ZeroReason.FIRED);
            case NotDerivableCoverage() -> ReportCount.unmeasurable();
            case IndeterminateCoverage _ -> ReportCount.withheld(0, INDETERMINATE);
        };
    }

    private static List<String> sorted(Collection<String> paths) {
        return paths.stream().sorted().toList();
    }
}
