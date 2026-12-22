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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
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
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The pure three-way footprint reconciliation ({@link FootprintReconciliation}): the symmetric difference in both
 * directions over two equal-sized disjoint sets, {@code modify_shortfall}, the coverage populations and
 * {@code not_derivable}, a changed read-only path as unplanned, the autofix paths apart, the per-deliverable results
 * and the indeterminate answer over a state other than measured.
 * <p>
 * Paths, the base reference, the worktree digest, the counts and the capture instant are generated. The literals that
 * stay are the contract: the wire names {@code unresolved} and {@code pending} of an indeterminate answer, and the
 * populations and fractions that follow from the size of the sets a test builds.
 */
@SuppressWarnings("java:S5778")
@EnableGeneratorController
@DisplayName("Footprint reconciliation")
class FootprintReconciliationTest {

    private final List<String> generated = distinctPaths(11);
    private final String declaredPath = generated.get(0);
    private final String expectedPath = generated.get(1);
    private final String realizedPath = generated.get(2);
    private final String conditionalPath = generated.get(3);
    private final String readOnlyPath = generated.get(4);
    private final String firstPath = generated.get(5);
    private final String secondPath = generated.get(6);
    private final String thirdPath = generated.get(7);
    private final String reference = generated.get(8);
    private final String autofixed = generated.get(9);
    private final String other = generated.get(10);

    private static List<String> distinctPaths(int count) {
        var paths = new LinkedHashSet<String>();
        while (paths.size() < count) {
            paths.add(WorkflowGenerators.repoPaths().next());
        }
        return List.copyOf(paths);
    }

    private static Instant instant() {
        return Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
    }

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

    /** @return sixty-four hexadecimal digits, the form of a worktree digest */
    private static String worktreeDigest() {
        return WorkflowGenerators.commitShas().next() + WorkflowGenerators.commitShas().next().substring(0, 24);
    }

    private static RealizedState measured() {
        return RealizedState.builder().state(State.MEASURED).baseRef(WorkflowGenerators.commitShas().next())
                .baseCommitsBehind(Generators.integers(0, 50).next()).capturedAt(instant()).build();
    }

    @Test
    @DisplayName("reports two equal-sized disjoint sets fully disagreeing in both directions")
    void equalSizedDisjointSetsDisagree() {
        var references = references(List.of(declaredPath), List.of(expectedPath), List.of(), List.of(),
                List.of(realizedPath), measured());

        var result = FootprintReconciliation.reconcile(references, List.of(), List.of());

        var declaredVsDerived = assertInstanceOf(MeasuredComparison.class, result.declaredVsDerived(),
                "The declared versus derived comparison is measured");
        var declaredVsRealized = assertInstanceOf(MeasuredComparison.class, result.declaredVsRealized(),
                "The declared versus realized comparison is measured");
        var derivedVsRealized = assertInstanceOf(MeasuredComparison.class, result.derivedVsRealized(),
                "The derived versus realized comparison is measured");
        assertAll("The symmetric differences",
                () -> assertEquals(Set.of(declaredPath), declaredVsDerived.firstOnly(),
                        "The declared-only path is reported"),
                () -> assertEquals(Set.of(expectedPath), declaredVsDerived.secondOnly(),
                        "The derived-only path is reported"),
                () -> assertEquals(Set.of(declaredPath), declaredVsRealized.firstOnly(),
                        "The declared-only path is reported against realized"),
                () -> assertEquals(Set.of(realizedPath), declaredVsRealized.secondOnly(),
                        "The realized-only path is reported against declared"),
                () -> assertEquals(Set.of(expectedPath), derivedVsRealized.firstOnly(),
                        "The derived-only path is reported against realized"),
                () -> assertEquals(Set.of(realizedPath), derivedVsRealized.secondOnly(),
                        "The realized-only path is reported against derived"),
                () -> assertEquals(declaredVsDerived.firstOnly().size(),
                        declaredVsDerived.secondOnly().size(),
                        "Equal-sized disjoint sets are fully disagreeing"));
    }

    @Test
    @DisplayName("compares the union of the three derived keys with declared and realized files")
    void derivedSetCarriesAllThreeKeys() {
        var references = references(List.of(firstPath, thirdPath), List.of(firstPath), List.of(thirdPath),
                List.of(reference), List.of(firstPath, thirdPath, reference), measured());

        var result = FootprintReconciliation.reconcile(references, List.of(), List.of());

        var declaredVsDerived = assertInstanceOf(MeasuredComparison.class, result.declaredVsDerived(),
                "The declared versus derived comparison is measured");
        var derivedVsRealized = assertInstanceOf(MeasuredComparison.class, result.derivedVsRealized(),
                "The derived versus realized comparison is measured");
        assertAll("The derived union",
                () -> assertEquals(Set.of(), declaredVsDerived.firstOnly(),
                        "Every declared path is in the derived union"),
                () -> assertEquals(Set.of(reference), declaredVsDerived.secondOnly(),
                        "The read-only reference is derived and not declared"),
                () -> assertEquals(Set.of(), derivedVsRealized.firstOnly(),
                        "The derived union is realized"),
                () -> assertEquals(Set.of(), derivedVsRealized.secondOnly(),
                        "Every realized path is in the derived union"));
    }

    @Test
    @DisplayName("reports modify_shortfall and the coverage populations")
    void modifyShortfallAndCoveragePopulations() {
        var references = references(List.of(), List.of(firstPath, secondPath), List.of(), List.of(),
                List.of(firstPath), measured());

        var result = FootprintReconciliation.reconcile(references, List.of(), List.of());

        var coverage = assertInstanceOf(MeasuredCoverage.class, result.coverage(), "The coverage is measured");
        assertAll("The coverage and shortfall",
                () -> assertEquals(Set.of(secondPath), result.modifyShortfall(),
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
        var references = references(List.of(), List.of(), List.of(), List.of(), List.of(firstPath), measured());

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
        var references = references(List.of(), List.of(), List.of(), List.of(readOnlyPath),
                List.of(readOnlyPath), measured());

        var result = FootprintReconciliation.reconcile(references, List.of(), List.of());

        assertAll("The read-only path",
                () -> assertEquals(Set.of(readOnlyPath), result.unplanned(),
                        "A read-only reference outside the allow set is unplanned"),
                () -> assertTrue(result.unplanned().contains(readOnlyPath),
                        "The unplanned list names the path"));
    }

    @Test
    @DisplayName("reports quality_gate_autofix ledger paths apart from unplanned changes")
    void autofixPathsReportedApart() {
        var references = references(List.of(), List.of(), List.of(), List.of(),
                List.of(autofixed, other), measured());
        var ledgerEntry = ChangeLedgerRecord.builder()
                .kind(ChangeLedgerRecord.Kind.CHANGE)
                .worktreeSha(worktreeDigest())
                .worktreeShaVersion(1)
                .changedPaths(List.of(autofixed))
                .changeOrigin(ChangeOrigin.QUALITY_GATE_AUTOFIX)
                .dirtyPaths(List.of())
                .testFiles(List.of())
                .failedTests(List.of())
                .modules(List.of())
                .recordedAt(instant())
                .build();

        var result = FootprintReconciliation.reconcile(references, List.of(ledgerEntry), List.of());

        assertAll("The autofix paths",
                () -> assertEquals(Set.of(autofixed), result.qualityGateAutofixPaths(),
                        "The autofix path is reported apart"),
                () -> assertEquals(Set.of(other), result.unplanned(),
                        "The autofix path is not mixed into unplanned changes"));
    }

    @Test
    @DisplayName("publishes per-deliverable results beside the plan-level figures")
    void perDeliverableResultsBesidePlanLevel() {
        var references = references(List.of(), List.of(firstPath, secondPath), List.of(), List.of(),
                List.of(firstPath), measured());

        var result = FootprintReconciliation.reconcile(references, List.of(),
                List.of(new DeliverableScope(1, List.of(firstPath)),
                        new DeliverableScope(2, List.of(secondPath))));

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
                () -> assertEquals(Set.of(secondPath), second.modifyShortfall(),
                        "The second deliverable names its shortfall"),
                () -> assertEquals(new MeasuredCoverage(2, 1, 0.5), result.coverage(),
                        "The plan-level coverage is published beside them"));
    }

    @Test
    @DisplayName("reports every comparison indeterminate over a state other than measured")
    void indeterminateOverANonMeasuredState() {
        var references = references(List.of(declaredPath), List.of(expectedPath), List.of(conditionalPath),
                List.of(readOnlyPath), List.of(realizedPath), RealizedState.unresolvedPending());

        var result = FootprintReconciliation.reconcile(references, List.of(),
                List.of(new DeliverableScope(1, List.of(expectedPath))));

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
