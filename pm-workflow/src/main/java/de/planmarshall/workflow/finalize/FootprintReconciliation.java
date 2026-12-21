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

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.ChangeOrigin;
import de.planmarshall.core.store.ReferencesRecord;
import de.planmarshall.core.store.ReferencesRecord.State;

/**
 * The pure three-way file footprint reconciliation (Store Schemas § Three-Way File Footprint Reconciliation):
 * the symmetric difference in both directions pairwise across {@code declared_files}, {@code derived_files} and
 * {@code realized_files}; {@code derived \ realized} split by intent, with untouched
 * {@code expected_modifications} reported as {@code modify_shortfall}; the coverage over
 * {@code expected_modifications} with both populations ({@code not_derivable} when it is empty, never {@code 100%});
 * the scope-creep allow set {@code declared_files ∪ expected_modifications ∪ conditional_modifications}, a path
 * outside it unplanned and never blocking; the change-ledger paths with {@code change_origin:
 * quality_gate_autofix} reported apart; and the results per deliverable beside the plan-level figures. Every
 * comparison is {@code indeterminate} naming the state and cause unless {@code realized_state} is {@code measured}.
 *
 * @since 0.1
 */
@UtilityClass
public final class FootprintReconciliation {

    private static final String STATE = "state";

    /**
     * The expected files one deliverable contributes, for its per-deliverable result.
     *
     * @param deliverable           the deliverable number
     * @param expectedModifications the deliverable's expected modifications
     * @since 0.1
     */
    public record DeliverableScope(int deliverable, List<String> expectedModifications) {

        /**
         * @throws IllegalArgumentException if the number is below 1
         * @throws NullPointerException     if the list is {@code null}
         */
        public DeliverableScope {
            if (deliverable < 1) {
                throw new IllegalArgumentException("The deliverable number must be at least 1: " + deliverable);
            }
            expectedModifications = List.copyOf(
                    Objects.requireNonNull(expectedModifications, "expectedModifications"));
        }
    }

    /** The status of the reconciliation. */
    public sealed interface Status permits Measured, Indeterminate {
    }

    /** The reconciliation rests on a measured realized state. */
    public record Measured() implements Status {
    }

    /**
     * The reconciliation is indeterminate, naming the state and cause.
     *
     * @param state the realized state
     * @param cause the cause when the state is unresolved, else {@code null}
     * @since 0.1
     */
    public record Indeterminate(String state, @Nullable String cause) implements Status {

        /**
         * @throws NullPointerException if the state is {@code null}
         */
        public Indeterminate {
            Objects.requireNonNull(state, STATE);
        }
    }

    /** A pairwise comparison of two footprint sets. */
    public sealed interface Comparison permits MeasuredComparison, IndeterminateComparison {
    }

    /**
     * The symmetric difference of two sets in both directions.
     *
     * @param firstOnly  the paths in the first set and not the second
     * @param secondOnly the paths in the second set and not the first
     * @since 0.1
     */
    public record MeasuredComparison(Set<String> firstOnly, Set<String> secondOnly) implements Comparison {

        /**
         * @throws NullPointerException if a set is {@code null}
         */
        public MeasuredComparison {
            firstOnly = copy(firstOnly);
            secondOnly = copy(secondOnly);
        }
    }

    /**
     * A comparison that is indeterminate, naming the state and cause.
     *
     * @param state the realized state
     * @param cause the cause when the state is unresolved, else {@code null}
     * @since 0.1
     */
    public record IndeterminateComparison(String state, @Nullable String cause) implements Comparison {

        /**
         * @throws NullPointerException if the state is {@code null}
         */
        public IndeterminateComparison {
            Objects.requireNonNull(state, STATE);
        }
    }

    /** The coverage of the expected modifications over the realized footprint. */
    public sealed interface Coverage permits MeasuredCoverage, NotDerivableCoverage, IndeterminateCoverage {
    }

    /**
     * Measured coverage with both populations.
     *
     * @param expectedPopulation         the population of expected modifications
     * @param realizedExpectedPopulation the expected modifications the realized footprint holds
     * @param fraction                   the realized share of the expected population
     * @since 0.1
     */
    public record MeasuredCoverage(int expectedPopulation, int realizedExpectedPopulation, double fraction)
            implements Coverage {

        /**
         * @throws IllegalArgumentException if a population is negative or the fraction is outside 0 to 1
         */
        public MeasuredCoverage {
            if (expectedPopulation < 0 || realizedExpectedPopulation < 0
                    || realizedExpectedPopulation > expectedPopulation) {
                throw new IllegalArgumentException("The coverage populations are inconsistent: %d of %d"
                        .formatted(realizedExpectedPopulation, expectedPopulation));
            }
            if (fraction < 0 || fraction > 1) {
                throw new IllegalArgumentException("The coverage fraction is outside 0 to 1: " + fraction);
            }
        }
    }

    /** The expected modifications are empty, so coverage is never derivable and never {@code 100%}. */
    public record NotDerivableCoverage() implements Coverage {
    }

    /**
     * The coverage is indeterminate, naming the state and cause.
     *
     * @param state the realized state
     * @param cause the cause when the state is unresolved, else {@code null}
     * @since 0.1
     */
    public record IndeterminateCoverage(String state, @Nullable String cause) implements Coverage {

        /**
         * @throws NullPointerException if the state is {@code null}
         */
        public IndeterminateCoverage {
            Objects.requireNonNull(state, STATE);
        }
    }

    /**
     * The reconciliation result of one deliverable.
     *
     * @param deliverable     the deliverable number
     * @param coverage        its coverage
     * @param modifyShortfall its expected modifications the realized footprint does not hold
     * @since 0.1
     */
    public record DeliverableResult(int deliverable, Coverage coverage, Set<String> modifyShortfall) {

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public DeliverableResult {
            Objects.requireNonNull(coverage, "coverage");
            modifyShortfall = copy(modifyShortfall);
        }
    }

    /**
     * The reconciliation of the three footprint sets.
     *
     * @param status                        measured or indeterminate
     * @param declaredVsDerived             declared files against derived expected modifications
     * @param declaredVsRealized            declared files against realized files
     * @param derivedVsRealized             derived expected modifications against realized files
     * @param modifyShortfall               untouched expected modifications
     * @param untouchedConditionalModifications untouched conditional modifications
     * @param untouchedReadOnlyReferences   untouched read-only references
     * @param coverage                      the coverage over expected modifications
     * @param unplanned                     realized paths outside the scope-creep allow set, autofix paths apart
     * @param qualityGateAutofixPaths       change-ledger paths with origin quality_gate_autofix
     * @param deliverables                  the per-deliverable results
     * @since 0.1
     */
    @Builder
    public record Reconciliation(Status status, Comparison declaredVsDerived, Comparison declaredVsRealized,
    Comparison derivedVsRealized, Set<String> modifyShortfall, Set<String> untouchedConditionalModifications,
    Set<String> untouchedReadOnlyReferences, Coverage coverage, Set<String> unplanned,
    Set<String> qualityGateAutofixPaths, List<DeliverableResult> deliverables) {

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public Reconciliation {
            Objects.requireNonNull(status, "status");
            Objects.requireNonNull(declaredVsDerived, "declaredVsDerived");
            Objects.requireNonNull(declaredVsRealized, "declaredVsRealized");
            Objects.requireNonNull(derivedVsRealized, "derivedVsRealized");
            modifyShortfall = copy(modifyShortfall);
            untouchedConditionalModifications = copy(untouchedConditionalModifications);
            untouchedReadOnlyReferences = copy(untouchedReadOnlyReferences);
            Objects.requireNonNull(coverage, "coverage");
            unplanned = copy(unplanned);
            qualityGateAutofixPaths = copy(qualityGateAutofixPaths);
            deliverables = List.copyOf(Objects.requireNonNull(deliverables, "deliverables"));
        }
    }

    /**
     * Reconciles the three footprint sets of a references record.
     *
     * @param references   the references record
     * @param changeLedger the plan's change-ledger rows, for the autofix paths
     * @param deliverables the deliverable scopes, for the per-deliverable results
     * @return the reconciliation
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static Reconciliation reconcile(ReferencesRecord references, List<ChangeLedgerRecord> changeLedger,
            List<DeliverableScope> deliverables) {
        Objects.requireNonNull(references, "references");
        Objects.requireNonNull(changeLedger, "changeLedger");
        Objects.requireNonNull(deliverables, "deliverables");
        var autofix = new LinkedHashSet<String>();
        for (var entry : changeLedger) {
            var checked = Objects.requireNonNull(entry, "changeLedger entry");
            if (checked.changeOrigin() == ChangeOrigin.QUALITY_GATE_AUTOFIX) {
                autofix.addAll(checked.changedPaths());
            }
        }
        var state = references.realizedState();
        if (state.state() != State.MEASURED) {
            var stateName = state.state().wireName();
            var causeName = state.cause() == null ? null : state.cause().wireName();
            var indeterminateComparison = new IndeterminateComparison(stateName, causeName);
            var indeterminateCoverage = new IndeterminateCoverage(stateName, causeName);
            var deliverableResults = deliverables.stream()
                    .map(scope -> new DeliverableResult(scope.deliverable(), indeterminateCoverage, Set.of()))
                    .toList();
            return Reconciliation.builder()
                    .status(new Indeterminate(stateName, causeName))
                    .declaredVsDerived(indeterminateComparison)
                    .declaredVsRealized(indeterminateComparison)
                    .derivedVsRealized(indeterminateComparison)
                    .modifyShortfall(Set.of())
                    .untouchedConditionalModifications(Set.of())
                    .untouchedReadOnlyReferences(Set.of())
                    .coverage(indeterminateCoverage)
                    .unplanned(Set.of())
                    .qualityGateAutofixPaths(autofix)
                    .deliverables(deliverableResults)
                    .build();
        }
        var declared = new LinkedHashSet<>(references.declaredFiles());
        var expected = new LinkedHashSet<>(references.derivedFiles().expectedModifications());
        var conditional = new LinkedHashSet<>(references.derivedFiles().conditionalModifications());
        var readOnly = new LinkedHashSet<>(references.derivedFiles().readOnlyReferences());
        var realized = new LinkedHashSet<>(references.realizedFiles());
        var allow = new LinkedHashSet<String>();
        allow.addAll(declared);
        allow.addAll(expected);
        allow.addAll(conditional);
        var derived = new LinkedHashSet<String>();
        derived.addAll(expected);
        derived.addAll(conditional);
        derived.addAll(readOnly);
        var unplanned = new LinkedHashSet<>(realized);
        unplanned.removeAll(allow);
        unplanned.removeAll(autofix);
        var deliverableResults = deliverables.stream()
                .map(scope -> {
                    var expectedScope = new LinkedHashSet<>(scope.expectedModifications());
                    return new DeliverableResult(scope.deliverable(), coverage(expectedScope, realized),
                            difference(expectedScope, realized));
                })
                .toList();
        return Reconciliation.builder()
                .status(new Measured())
                .declaredVsDerived(compare(declared, derived))
                .declaredVsRealized(compare(declared, realized))
                .derivedVsRealized(compare(derived, realized))
                .modifyShortfall(difference(expected, realized))
                .untouchedConditionalModifications(difference(conditional, realized))
                .untouchedReadOnlyReferences(difference(readOnly, realized))
                .coverage(coverage(expected, realized))
                .unplanned(unplanned)
                .qualityGateAutofixPaths(autofix)
                .deliverables(deliverableResults)
                .build();
    }

    private static Comparison compare(Set<String> left, Set<String> right) {
        return new MeasuredComparison(difference(left, right), difference(right, left));
    }

    private static Coverage coverage(Set<String> expected, Set<String> realized) {
        if (expected.isEmpty()) {
            return new NotDerivableCoverage();
        }
        var present = 0;
        for (var path : expected) {
            if (realized.contains(path)) {
                present++;
            }
        }
        return new MeasuredCoverage(expected.size(), present, (double) present / expected.size());
    }

    private static Set<String> difference(Set<String> included, Set<String> excluded) {
        var difference = new LinkedHashSet<>(included);
        difference.removeAll(excluded);
        return difference;
    }

    private static Set<String> copy(Set<String> values) {
        return Collections.unmodifiableSet(
                new LinkedHashSet<>(Objects.requireNonNull(values, "values")));
    }
}
