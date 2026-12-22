/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.ChangeOrigin;
import de.planmarshall.core.store.ReferencesRecord;
import de.planmarshall.core.store.ReferencesRecord.Derived;
import de.planmarshall.core.store.ReferencesRecord.RealizedState;
import de.planmarshall.core.store.ReferencesRecord.State;
import de.planmarshall.workflow.finalize.FootprintReconciliation.DeliverableResult;
import de.planmarshall.workflow.finalize.FootprintReconciliation.DeliverableScope;
import de.planmarshall.workflow.finalize.FootprintReconciliation.Indeterminate;
import de.planmarshall.workflow.finalize.FootprintReconciliation.IndeterminateComparison;
import de.planmarshall.workflow.finalize.FootprintReconciliation.IndeterminateCoverage;
import de.planmarshall.workflow.finalize.FootprintReconciliation.MeasuredComparison;
import de.planmarshall.workflow.finalize.FootprintReconciliation.MeasuredCoverage;
import de.planmarshall.workflow.finalize.FootprintReconciliation.NotDerivableCoverage;

/**
 * The pure three-way footprint reconciliation ({@link FootprintReconciliation}): the symmetric difference in both
 * directions over two equal-sized disjoint sets, {@code modify_shortfall}, the coverage populations and
 * {@code not_derivable}, a changed read-only path as unplanned, the autofix paths apart, the per-deliverable results
 * and the indeterminate answer over a state other than measured.
 */
@SuppressWarnings("java:S5778")
@DisplayName("Footprint reconciliation")
class FootprintReconciliationTest {

    private static ReferencesRecord references(List<String> declared, List<String> expected, List<String> conditional,
            List<String> readOnly, List<String> realized, RealizedState state) {
        return ReferencesRecord.builder()
                .declaredFiles(declared)
                .derivedFiles(new Derived(expected, conditional, readOnly))
                .unplannedChanges(List.of())
                .realizedFiles(realized)
                .realizedRenames(List.of())
                .realizedState(state)
                .capturedChanges(null)
                .build();
    }

    private static RealizedState measured() {
        return RealizedState.builder().state(State.MEASURED).baseRef("a".repeat(40)).baseCommitsBehind(0)
                .capturedAt(Instant.parse("2026-12-21T10:15:30Z")).build();
    }

    @Test
    @DisplayName("reports two equal-sized disjoint sets fully disagreeing in both directions")
    void equalSizedDisjointSetsDisagree() {
        var references = references(List.of("declared.java"), List.of("expected.java"), List.of(), List.of(),
                List.of("realized.java"), measured());

        var result = FootprintReconciliation.reconcile(references, List.of(), List.of());

        var declaredVsDerived = assertInstanceOf(MeasuredComparison.class, result.declaredVsDerived(),
                "The declared versus derived comparison is measured");
        var declaredVsRealized = assertInstanceOf(MeasuredComparison.class, result.declaredVsRealized(),
                "The declared versus realized comparison is measured");
        var derivedVsRealized = assertInstanceOf(MeasuredComparison.class, result.derivedVsRealized(),
                "The derived versus realized comparison is measured");
        assertAll("The symmetric differences",
                () -> assertEquals(Set.of("declared.java"), declaredVsDerived.firstOnly(),
                        "The declared-only path is reported"),
                () -> assertEquals(Set.of("expected.java"), declaredVsDerived.secondOnly(),
                        "The derived-only path is reported"),
                () -> assertEquals(Set.of("declared.java"), declaredVsRealized.firstOnly(),
                        "The declared-only path is reported against realized"),
                () -> assertEquals(Set.of("realized.java"), declaredVsRealized.secondOnly(),
                        "The realized-only path is reported against declared"),
                () -> assertEquals(Set.of("expected.java"), derivedVsRealized.firstOnly(),
                        "The derived-only path is reported against realized"),
                () -> assertEquals(Set.of("realized.java"), derivedVsRealized.secondOnly(),
                        "The realized-only path is reported against derived"),
                () -> assertEquals(declaredVsDerived.firstOnly().size(),
                        declaredVsDerived.secondOnly().size(),
                        "Equal-sized disjoint sets are fully disagreeing"));
    }

    @Test
    @DisplayName("compares the union of the three derived keys with declared and realized files")
    void derivedSetCarriesAllThreeKeys() {
        var references = references(List.of("a.java", "c.java"), List.of("a.java"), List.of("c.java"),
                List.of("r.java"), List.of("a.java", "c.java", "r.java"), measured());

        var result = FootprintReconciliation.reconcile(references, List.of(), List.of());

        var declaredVsDerived = assertInstanceOf(MeasuredComparison.class, result.declaredVsDerived(),
                "The declared versus derived comparison is measured");
        var derivedVsRealized = assertInstanceOf(MeasuredComparison.class, result.derivedVsRealized(),
                "The derived versus realized comparison is measured");
        assertAll("The derived union",
                () -> assertEquals(Set.of(), declaredVsDerived.firstOnly(),
                        "Every declared path is in the derived union"),
                () -> assertEquals(Set.of("r.java"), declaredVsDerived.secondOnly(),
                        "The read-only reference is derived and not declared"),
                () -> assertEquals(Set.of(), derivedVsRealized.firstOnly(),
                        "The derived union is realized"),
                () -> assertEquals(Set.of(), derivedVsRealized.secondOnly(),
                        "Every realized path is in the derived union"));
    }

    @Test
    @DisplayName("reports modify_shortfall and the coverage populations")
    void modifyShortfallAndCoveragePopulations() {
        var references = references(List.of(), List.of("a.java", "b.java"), List.of(), List.of(),
                List.of("a.java"), measured());

        var result = FootprintReconciliation.reconcile(references, List.of(), List.of());

        var coverage = assertInstanceOf(MeasuredCoverage.class, result.coverage(), "The coverage is measured");
        assertAll("The coverage and shortfall",
                () -> assertEquals(Set.of("b.java"), result.modifyShortfall(),
                        "The untouched expected modification is a modify shortfall"),
                () -> assertEquals(2, coverage.expectedPopulation(),
                        "The denominator population is published"),
                () -> assertEquals(1, coverage.realizedExpectedPopulation(),
                        "The numerator population is published"),
                () -> assertEquals(0.5, coverage.fraction(), "The fraction is the realized share"));
    }

    @Test
    @DisplayName("reports coverage not_derivable when expected_modifications is empty")
    void coverageNotDerivableWhenExpectedIsEmpty() {
        var references = references(List.of(), List.of(), List.of(), List.of(), List.of("a.java"), measured());

        var result = FootprintReconciliation.reconcile(references, List.of(), List.of());

        assertAll("The not derivable coverage",
                () -> assertInstanceOf(NotDerivableCoverage.class, result.coverage(),
                        "An empty expected population is not derivable"),
                () -> assertFalse(result.coverage() instanceof MeasuredCoverage,
                        "An empty expected population is never 100 percent"));
    }

    @Test
    @DisplayName("reports a changed read-only path as unplanned")
    void readOnlyPathChangedIsUnplanned() {
        var references = references(List.of(), List.of(), List.of(), List.of("read-only.java"),
                List.of("read-only.java"), measured());

        var result = FootprintReconciliation.reconcile(references, List.of(), List.of());

        assertAll("The read-only path",
                () -> assertEquals(Set.of("read-only.java"), result.unplanned(),
                        "A read-only reference outside the allow set is unplanned"),
                () -> assertTrue(result.unplanned().contains("read-only.java"),
                        "The unplanned list names the path"));
    }

    @Test
    @DisplayName("reports quality_gate_autofix ledger paths apart from unplanned changes")
    void autofixPathsReportedApart() {
        var references = references(List.of(), List.of(), List.of(), List.of(),
                List.of("auto.java", "other.java"), measured());
        var ledgerEntry = ChangeLedgerRecord.builder()
                .kind(ChangeLedgerRecord.Kind.CHANGE)
                .worktreeSha("c".repeat(64))
                .worktreeShaVersion(1)
                .changedPaths(List.of("auto.java"))
                .changeOrigin(ChangeOrigin.QUALITY_GATE_AUTOFIX)
                .dirtyPaths(List.of())
                .testFiles(List.of())
                .failedTests(List.of())
                .modules(List.of())
                .recordedAt(Instant.parse("2026-12-21T10:15:30Z"))
                .build();

        var result = FootprintReconciliation.reconcile(references, List.of(ledgerEntry), List.of());

        assertAll("The autofix paths",
                () -> assertEquals(Set.of("auto.java"), result.qualityGateAutofixPaths(),
                        "The autofix path is reported apart"),
                () -> assertEquals(Set.of("other.java"), result.unplanned(),
                        "The autofix path is not mixed into unplanned changes"));
    }

    @Test
    @DisplayName("publishes per-deliverable results beside the plan-level figures")
    void perDeliverableResultsBesidePlanLevel() {
        var references = references(List.of(), List.of("a.java", "b.java"), List.of(), List.of(),
                List.of("a.java"), measured());

        var result = FootprintReconciliation.reconcile(references, List.of(),
                List.of(new DeliverableScope(1, List.of("a.java")),
                        new DeliverableScope(2, List.of("b.java"))));

        var first = result.deliverables().getFirst();
        var second = result.deliverables().get(1);
        assertAll("The deliverable figures",
                () -> assertEquals(1, first.deliverable(), "The first deliverable is reported"),
                () -> assertEquals(new MeasuredCoverage(1, 1, 1.0), first.coverage(),
                        "The first deliverable is covered"),
                () -> assertEquals(Set.of(), first.modifyShortfall(),
                        "The first deliverable has no shortfall"),
                () -> assertEquals(new MeasuredCoverage(1, 0, 0.0), second.coverage(),
                        "The second deliverable is uncovered"),
                () -> assertEquals(Set.of("b.java"), second.modifyShortfall(),
                        "The second deliverable names its shortfall"),
                () -> assertEquals(new MeasuredCoverage(2, 1, 0.5), result.coverage(),
                        "The plan-level coverage is published beside them"));
    }

    @Test
    @DisplayName("reports every comparison indeterminate over a state other than measured")
    void indeterminateOverANonMeasuredState() {
        var references = references(List.of("declared.java"), List.of("expected.java"), List.of("conditional.java"),
                List.of("read-only.java"), List.of("realized.java"), RealizedState.unresolvedPending());

        var result = FootprintReconciliation.reconcile(references, List.of(),
                List.of(new DeliverableScope(1, List.of("expected.java"))));

        var coverage = assertInstanceOf(IndeterminateCoverage.class, result.coverage(),
                "The coverage is indeterminate");
        var first = assertInstanceOf(DeliverableResult.class, result.deliverables().getFirst(),
                "The deliverable result is published");
        assertAll("The indeterminate reconciliation",
                () -> assertEquals(new Indeterminate("unresolved", "pending"), result.status(),
                        "The status names the state and cause"),
                () -> assertEquals(new IndeterminateComparison("unresolved", "pending"), result.declaredVsDerived(),
                        "The declared versus derived comparison names state and cause"),
                () -> assertEquals(new IndeterminateComparison("unresolved", "pending"), result.declaredVsRealized(),
                        "Declared versus realized names state and cause"),
                () -> assertEquals(new IndeterminateComparison("unresolved", "pending"), result.derivedVsRealized(),
                        "The derived versus realized comparison names state and cause"),
                () -> assertEquals("unresolved", coverage.state(), "The coverage names the state"),
                () -> assertEquals("pending", coverage.cause(), "The coverage names the cause"),
                () -> assertInstanceOf(IndeterminateCoverage.class, first.coverage(),
                        "The per-deliverable coverage is indeterminate too"),
                () -> assertTrue(result.unplanned().isEmpty(), "No unplanned set is claimed as clean"));
    }
}
