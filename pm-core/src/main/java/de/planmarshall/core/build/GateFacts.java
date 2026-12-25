/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The server-derived gate coverage facts of a gate result (Job Runtime § Gate Honesty Verification, item 2), typed from
 * the {@code gate_facts} object of {@code job-record.schema.json}.
 * <p>
 * The record carries all ten members the schema declares. Six are produced here — {@link #gateCoverage()},
 * {@link #degraded()}, {@link #emptyScope()}, {@link #structuralLimits()}, {@link #uncovered()} and
 * {@link #parityPopulation()} — while {@link #skippedTests()} carries the run-time skips of item 3,
 * {@link #sideState()} the untracked side state of item 5, {@link #uncoveredChanges()} the uncovered changed-line
 * ranges or {@code not_derived} verdict, and {@link #diagnosticPathsOutsideRoot()} the count of located diagnostics
 * whose absolute path lay outside the worktree root and stayed absolute. Those members are typed here because the
 * schema requires them, and are filled through the public mutators by the steps that produce them; this type never
 * grows a member the schema does not declare.
 * <p>
 * The two consistency rules the schema states are invariants of this type: {@code degraded} is non-empty exactly when
 * the verdict is {@link GateCoverage#PARTIAL}, and {@code parity_population} is never empty, because a parity table over
 * nothing reads as perfect parity.
 *
 * @param gateCoverage                the coverage verdict, never null
 * @param degraded                    the dimensions not fully checked with their reasons; non-empty exactly for
 *                                    {@link GateCoverage#PARTIAL}
 * @param emptyScope                  the dimensions attempted over an empty scope: neither a pass nor a gap
 * @param structuralLimits            per checked analysis kind what the analysis cannot evaluate,
 *                                    {@link StructuralLimits#UNKNOWN} when none is registered
 * @param uncovered                   the dimensions the run did not cover, split by why
 * @param parityPopulation            the recorded local-versus-CI dimensions, never empty
 * @param skippedTests                the tests that skipped themselves at run time, per module
 * @param sideState                   the ignored paths the gate may have rested on
 * @param uncoveredChanges            the uncovered changed-line ranges or {@code not_derived} verdict
 * @param diagnosticPathsOutsideRoot  the count of located diagnostics kept absolute because their path lay outside the
 *                                    worktree root or could not be normalised
 * @since 0.1
 */
@Builder(toBuilder = true)
public record GateFacts(
GateCoverage gateCoverage,
List<DegradedDimension> degraded,
List<String> emptyScope,
Map<String, String> structuralLimits,
Uncovered uncovered,
List<ParityDimension> parityPopulation,
List<SkippedTest> skippedTests,
SideState sideState,
UncoveredChanges uncoveredChanges,
int diagnosticPathsOutsideRoot) {

    /** The reason of a dimension that could have run at the scope of the invocation and was not attempted. */
    private static final String NOT_ATTEMPTED = "not attempted, although it could have run at this scope";

    /**
     * Validates the facts and freezes their collections.
     *
     * @throws IllegalArgumentException if {@code degraded} is non-empty for a verdict other than
     *                                  {@link GateCoverage#PARTIAL}, if a dimension, reason or limit is blank, if the
     *                                  parity population is empty, or if the outside-root count is negative
     * @throws NullPointerException     if a member is null
     */
    public GateFacts {
        Objects.requireNonNull(gateCoverage, "gateCoverage");
        Objects.requireNonNull(uncovered, "uncovered");
        Objects.requireNonNull(sideState, "sideState");
        Objects.requireNonNull(uncoveredChanges, "uncoveredChanges");
        if (diagnosticPathsOutsideRoot < 0) {
            throw new IllegalArgumentException("the outside-root diagnostic count must not be negative");
        }
        degraded = List.copyOf(degraded);
        emptyScope = List.copyOf(emptyScope);
        skippedTests = List.copyOf(skippedTests);
        parityPopulation = List.copyOf(parityPopulation);
        for (String dimension : emptyScope) {
            if (dimension == null || dimension.isBlank()) {
                throw new IllegalArgumentException("an empty-scope dimension must not be blank");
            }
        }
        if ((gateCoverage == GateCoverage.PARTIAL) != !degraded.isEmpty()) {
            throw new IllegalArgumentException("degraded is non-empty exactly for a PARTIAL verdict: " + gateCoverage);
        }
        if (parityPopulation.isEmpty()) {
            throw new IllegalArgumentException("the parity population must not be empty");
        }
        Map<String, String> copied = new LinkedHashMap<>();
        structuralLimits.forEach((kind, limit) -> {
            if (kind == null || kind.isBlank() || limit == null || limit.isBlank()) {
                throw new IllegalArgumentException("a structural limit names its kind and its limit");
            }
            copied.put(kind, limit);
        });
        structuralLimits = Collections.unmodifiableMap(copied);
    }

    /**
     * Derives the facts from what a run recorded, with the run-time skips and the side state empty.
     * <p>
     * A dimension the gate performs, that could have run at this scope and that the run did not attempt is added to the
     * degraded ones with that reason, so the verdict of a run that left it out is never {@link GateCoverage#COMPLETE}.
     * Where the caller did not say what the gate performs or what could have run, no such dimension is known and the
     * verdict rests on the recorded dimensions alone.
     *
     * @param checkedDimensions the dimensions checked over their full scope, in recorded order
     * @param degraded          the recorded dimensions not fully checked, with their reasons
     * @param emptyScope        the dimensions attempted over an empty scope
     * @param couldRun          the dimension stems this invocation could have run, or {@code null} when it did not say
     * @param gateDimensions    the dimension stems the gate performs at any scope, or {@code null} when it did not say
     * @return the derived facts
     */
    public static GateFacts derive(List<String> checkedDimensions, List<DegradedDimension> degraded,
            List<String> emptyScope, @Nullable Set<String> couldRun, @Nullable Set<String> gateDimensions) {
        var attempted = attempted(checkedDimensions, degraded, emptyScope);
        var allDegraded = new ArrayList<>(degraded);
        allDegraded.addAll(notAttempted(gateDimensions, couldRun, attempted));
        var coverage = GateCoverage.derive(!checkedDimensions.isEmpty(), !allDegraded.isEmpty());
        return GateFacts.builder()
                .gateCoverage(coverage)
                .degraded(allDegraded)
                .emptyScope(emptyScope)
                .structuralLimits(StructuralLimits.forDimensions(checkedDimensions))
                .uncovered(Uncovered.split(gateDimensions, couldRun, attempted))
                .parityPopulation(recordedParityPopulation())
                .skippedTests(List.of())
                .sideState(SideState.none())
                .uncoveredChanges(UncoveredChanges.notComputed())
                .diagnosticPathsOutsideRoot(0)
                .build();
    }

    /**
     * @return a copy of these facts carrying the given run-time skips
     * @param skipped the skipped tests
     */
    public GateFacts withSkippedTests(List<SkippedTest> skipped) {
        return new GateFacts(gateCoverage, degraded, emptyScope, structuralLimits, uncovered,
                parityPopulation, skipped, sideState, uncoveredChanges, diagnosticPathsOutsideRoot);
    }

    /**
     * @return a copy of these facts carrying the given side state
     * @param state the side state
     */
    public GateFacts withSideState(SideState state) {
        return new GateFacts(gateCoverage, degraded, emptyScope, structuralLimits, uncovered,
                parityPopulation, skippedTests, state, uncoveredChanges, diagnosticPathsOutsideRoot);
    }

    /**
     * @return a copy of these facts carrying the given uncovered-changes join result
     * @param changes the uncovered-changes verdict and ranges
     */
    public GateFacts withUncoveredChanges(UncoveredChanges changes) {
        return new GateFacts(gateCoverage, degraded, emptyScope, structuralLimits, uncovered,
                parityPopulation, skippedTests, sideState, changes, diagnosticPathsOutsideRoot);
    }

    /**
     * @return a copy of these facts carrying the given count of diagnostics whose path lay outside the worktree root
     * @param count the count of outside-root diagnostic paths
     */
    public GateFacts withDiagnosticPathsOutsideRoot(int count) {
        return new GateFacts(gateCoverage, degraded, emptyScope, structuralLimits, uncovered,
                parityPopulation, skippedTests, sideState, uncoveredChanges, count);
    }

    /**
     * The RECORDED local-gate-versus-CI parity population, ported from {@code _gate_coverage.py} (verified at
     * {@code plan-marshall} commit {@code 88fcfc9ef}).
     * <p>
     * The cells are a recorded literal, not a derivation: they were established by reading both sides of the ported
     * gate, and nothing recomputes them. The type records only the dimension and the relation, the members the schema
     * requires; no cell is re-checked here, and the original's substrate cross-check was not carried, so a stale cell is
     * possible and is a spec-level observation rather than a property of this type.
     *
     * @return the recorded cells, never empty
     */
    public static List<ParityDimension> recordedParityPopulation() {
        return List.of(
                new ParityDimension("mypy-production", ParityDimension.Relation.EQUAL),
                new ParityDimension("ruff-rules", ParityDimension.Relation.EQUAL),
                new ParityDimension("ruff-paths", ParityDimension.Relation.EQUAL),
                new ParityDimension("mypy-test", ParityDimension.Relation.EQUAL),
                new ParityDimension("spdx-paths", ParityDimension.Relation.EQUAL),
                new ParityDimension("plugin-doctor", ParityDimension.Relation.EQUAL),
                new ParityDimension("pytest-scope", ParityDimension.Relation.SUBSET),
                new ParityDimension("freshness", ParityDimension.Relation.CLOSED),
                new ParityDimension("coverage-boundary", ParityDimension.Relation.CLOSED),
                new ParityDimension("ruff-mypy-build-py", ParityDimension.Relation.EQUAL),
                new ParityDimension("ruff-mypy-targets", ParityDimension.Relation.EQUAL));
    }

    /** The dimensions the gate performs that could have run and were not attempted, sorted, each with that reason. */
    private static List<DegradedDimension> notAttempted(@Nullable Set<String> gateDimensions,
            @Nullable Set<String> couldRun, Set<String> attempted) {
        if (gateDimensions == null || couldRun == null) {
            return List.of();
        }
        return gateDimensions.stream().filter(couldRun::contains).filter(dimension -> !attempted.contains(dimension))
                .sorted().map(dimension -> new DegradedDimension(dimension, NOT_ATTEMPTED)).toList();
    }

    private static Set<String> attempted(List<String> checked, List<DegradedDimension> degraded,
            List<String> emptyScope) {
        var attempted = new LinkedHashSet<String>();
        checked.forEach(dimension -> attempted.add(StructuralLimits.stem(dimension)));
        degraded.forEach(entry -> attempted.add(StructuralLimits.stem(entry.dimension())));
        emptyScope.forEach(dimension -> attempted.add(StructuralLimits.stem(dimension)));
        return attempted;
    }

    /**
     * One dimension the gate did not check over its full scope, with the reason.
     *
     * @param dimension the dimension's label as recorded
     * @param reason    why it was not fully checked
     * @since 0.1
     */
    public record DegradedDimension(String dimension, String reason) {

        /**
         * Validates the entry.
         *
         * @throws IllegalArgumentException if the dimension or the reason is blank
         */
        public DegradedDimension {
            Objects.requireNonNull(dimension, "dimension");
            Objects.requireNonNull(reason, "reason");
            if (dimension.isBlank() || reason.isBlank()) {
                throw new IllegalArgumentException("a degraded dimension names itself and its reason");
            }
        }
    }

    /**
     * The dimensions a run did not cover, split by WHY — each reason implying its own remedy.
     * <p>
     * A dimension absent from a run leaves no trace, so the record names it. The three clauses are separable because
     * their remedies differ: {@code not_at_this_scope} is performed by the gate but not at this invocation's scope (a
     * wider run reaches it), {@code not_by_this_gate} is performed by no invocation of this gate (only another command
     * or CI reaches it), and {@code undeclared} is the honest unknown of a caller that did not state its scope. A
     * degraded dimension is excluded from both derived sets, because the PARTIAL verdict already reports it. A dimension
     * the gate performs, that could have run at this scope and was not attempted is in none of the three either:
     * {@link GateFacts#derive} names it in {@link GateFacts#degraded()} with that reason, because nothing about the scope
     * explains why it did not run.
     *
     * @param notAtThisScope the dimensions the gate performs, but not at this scope
     * @param notByThisGate  the dimensions no invocation of this gate performs at any scope
     * @param undeclared     the candidate dimensions of a run that did not declare its scope; empty when it did
     * @since 0.1
     */
    public record Uncovered(List<String> notAtThisScope, List<String> notByThisGate, List<String> undeclared) {

        /**
         * Validates the split.
         *
         * @throws IllegalArgumentException if a listed dimension is blank, or if {@code undeclared} is combined with a
         *                                  derived clause
         */
        public Uncovered {
            notAtThisScope = List.copyOf(notAtThisScope);
            notByThisGate = List.copyOf(notByThisGate);
            undeclared = List.copyOf(undeclared);
            validate(notAtThisScope);
            validate(notByThisGate);
            validate(undeclared);
            if (!undeclared.isEmpty() && (!notAtThisScope.isEmpty() || !notByThisGate.isEmpty())) {
                throw new IllegalArgumentException("an undeclared scope carries no derived clause");
            }
        }

        /**
         * Classifies the registered dimensions a run left uncovered.
         *
         * @param gateDimensions the dimensions the gate performs at any scope, or {@code null} when not declared
         * @param couldRun       the dimensions this invocation could have run, or {@code null} when not declared
         * @param attempted      the stems the run attempted, in any form
         * @return the split, or the undeclared candidates when either declaration is absent
         */
        public static Uncovered split(@Nullable Set<String> gateDimensions, @Nullable Set<String> couldRun,
                Collection<String> attempted) {
            var attemptedStems = new LinkedHashSet<String>();
            attempted.forEach(dimension -> attemptedStems.add(StructuralLimits.stem(dimension)));
            if (gateDimensions == null || couldRun == null) {
                var candidates = new ArrayList<>(StructuralLimits.registeredKinds());
                candidates.removeAll(attemptedStems);
                candidates.sort(String::compareTo);
                return new Uncovered(List.of(), List.of(), candidates);
            }
            var notAtThisScope = new ArrayList<String>();
            for (String dimension : gateDimensions) {
                if (!couldRun.contains(dimension) && !attemptedStems.contains(dimension)) {
                    notAtThisScope.add(dimension);
                }
            }
            notAtThisScope.sort(String::compareTo);
            var notByThisGate = new ArrayList<String>();
            for (String dimension : StructuralLimits.registeredKinds()) {
                if (!gateDimensions.contains(dimension) && !attemptedStems.contains(dimension)) {
                    notByThisGate.add(dimension);
                }
            }
            notByThisGate.sort(String::compareTo);
            return new Uncovered(notAtThisScope, notByThisGate, List.of());
        }

        private static void validate(List<String> dimensions) {
            for (String dimension : dimensions) {
                if (dimension == null || dimension.isBlank()) {
                    throw new IllegalArgumentException("an uncovered dimension must not be blank");
                }
            }
        }
    }

    /**
     * One dimension along which the local gate's coverage is compared with CI's.
     *
     * @param dimension the check dimension
     * @param relation  how the two sides compare
     * @since 0.1
     */
    public record ParityDimension(String dimension, Relation relation) {

        /**
         * Validates the cell.
         *
         * @throws IllegalArgumentException if the dimension is blank
         */
        public ParityDimension {
            Objects.requireNonNull(dimension, "dimension");
            Objects.requireNonNull(relation, "relation");
            if (dimension.isBlank()) {
                throw new IllegalArgumentException("a parity cell names its dimension");
            }
        }

        /**
         * How the local gate's coverage compares with CI's.
         *
         * @since 0.1
         */
        public enum Relation {

            /** The local gate covers exactly what CI does. */
            EQUAL("equal"),

            /** The local gate can cover less than CI. */
            SUBSET("subset"),

            /** A former divergence now reconciled. */
            CLOSED("closed");

            private final String wire;

            Relation(String wire) {
                this.wire = wire;
            }

            /**
             * @return the value as the schema spells it
             */
            public String wire() {
                return wire;
            }
        }
    }

    /**
     * The ignored paths a whole-tree gate may have rested on (item 5), typed here and filled by the step that produces
     * it.
     *
     * @param paths the ignored paths, at most {@value #MAX_PATHS}
     * @param total the total count, at least the number of listed paths
     * @since 0.1
     */
    public record SideState(List<String> paths, int total) {

        /** The schema's bound on the listed paths. */
        public static final int MAX_PATHS = 100;

        /** The schema's bound on one listed path. */
        public static final int MAX_PATH = 1024;

        /**
         * Validates the state.
         *
         * @throws IllegalArgumentException if a path is blank or longer than the schema's bound, the list exceeds the
         *                                  bound, or the total is below the listed count
         */
        public SideState {
            paths = List.copyOf(paths);
            if (paths.size() > MAX_PATHS) {
                throw new IllegalArgumentException("the side state lists at most " + MAX_PATHS + " paths");
            }
            for (String path : paths) {
                if (path == null || path.isBlank()) {
                    throw new IllegalArgumentException("a side-state path must not be blank");
                }
                if (path.length() > MAX_PATH) {
                    throw new IllegalArgumentException("a side-state path is at most " + MAX_PATH + " characters");
                }
            }
            if (total < paths.size()) {
                throw new IllegalArgumentException("the side-state total covers the listed paths");
            }
        }

        /**
         * @return the empty state of a module gate
         */
        public static SideState none() {
            return new SideState(List.of(), 0);
        }
    }
}
