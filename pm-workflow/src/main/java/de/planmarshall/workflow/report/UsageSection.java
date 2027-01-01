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

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;


import lombok.Builder;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.Firing.Cause;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.MetricsRow.Outcome;
import de.planmarshall.core.store.MetricsRow.Phase;
import de.planmarshall.core.store.MetricsRow.Population;
import de.planmarshall.core.store.MetricsRow.SpendClass;
import de.planmarshall.core.store.ReportCount;
import de.planmarshall.core.store.ReportCount.ZeroReason;
import de.planmarshall.core.store.ReportQualityChain.Presence;
import de.planmarshall.core.store.ReportQualityChain.YieldFigures;
import de.planmarshall.core.store.ReportSpend;
import de.planmarshall.core.store.ReportSpend.Boundary;
import de.planmarshall.core.store.ReportSpend.CauseRow;
import de.planmarshall.core.store.ReportSpend.PhaseRow;
import de.planmarshall.core.store.ReportSpend.SpendClassRow;
import de.planmarshall.core.store.ReportSpend.StepRow;
import de.planmarshall.core.store.UsageAggregate;
import de.planmarshall.workflow.finalize.FinalizeStepDescriptor;

/**
 * The usage section of the quality report (PM-WF-30, Phase Workflows § Usage &amp; Measurement Window): the tokens of
 * the usage rows written until the report, per phase, per spend class with the outcome, and per finding-filing step
 * with the cause of its firing. What {@code record-metrics} composes beyond the rows is not in here.
 */
@UtilityClass
class UsageSection {

    /**
     * The usage of one plan, without the figures of the quality chain. Only while its step records could be read is it
     * known which step used the tokens.
     */
    @Builder
    record Part(Instant measuredUntil, boolean isStepKnown, List<String> excluded, List<PhaseRow> perPhase,
    List<SpendClassRow> perSpendClass, List<StepRow> perStep) {
    }

    /** @return the usage of the plan; empty when its rows cannot be read */
    static Optional<Part> examine(ReportWindow window, QualityInputs inputs) {
        var rowsReading = inputs.usage().rows();
        var rows = rowsReading.content();
        if (rows == null) {
            return Optional.empty();
        }
        var partialRows = rowsReading.partial();
        var perPhase = new ArrayList<PhaseRow>();
        var perSpendClass = new ArrayList<SpendClassRow>();
        for (var population : Population.values()) {
            var own = rows.stream().filter(row -> row.population() == population).toList();
            for (var phase : Phase.values()) {
                perPhase.add(phase(population, phase, own.stream().filter(row -> row.phase() == phase).toList(),
                        inputs.usage().reEntered(), partialRows));
            }
            for (var spendClass : SpendClass.values()) {
                for (var outcome : Outcome.values()) {
                    perSpendClass.add(new SpendClassRow(population, spendClass, outcome, total(own.stream()
                                    .filter(row -> row.spendClass() == spendClass && row.outcome() == outcome).toList(),
                            partialRows)));
                }
            }
        }
        var perStep = window.filing().stream().filter(step -> !window.isOutside(step))
                .map(step -> new StepRow(step.name(), null, causes(step, rows, inputs, partialRows))).toList();
        return Optional.of(Part.builder().measuredUntil(inputs.measuredUntil())
                .isStepKnown(inputs.steps().complete()).excluded(window.outside(inputs))
                .perPhase(perPhase).perSpendClass(perSpendClass).perStep(perStep).build());
    }

    private static PhaseRow phase(Population population, Phase phase, List<MetricsRow> rows,
            StoreReading<Set<Phase>> reEntered, boolean partialRows) {
        var usage = aggregate(rows);
        return PhaseRow.builder().population(population).phase(phase).totalTokens(total(rows, partialRows))
                .tokensIn(split(usage.map(UsageAggregate::tokensIn), rows.size(), partialRows))
                .tokensOut(split(usage.map(UsageAggregate::tokensOut), rows.size(), partialRows))
                .boundary(boundary(phase, reEntered)).build();
    }

    private static Boundary boundary(Phase phase, StoreReading<Set<Phase>> reEntered) {
        if (phase == Phase.PHASE_6_FINALIZE) {
            return Boundary.PROVISIONAL;
        }
        if (reEntered.content() == null) {
            return Boundary.NOT_KNOWN;
        }
        if (reEntered.content().contains(phase)) {
            return Boundary.RE_ENTERED;
        }
        return reEntered.partial() ? Boundary.NOT_KNOWN : Boundary.CLOSED;
    }

    private static Optional<UsageAggregate> aggregate(List<MetricsRow> rows) {
        return rows.isEmpty() ? Optional.empty() : Optional.of(UsageAggregate.of(rows));
    }

    /** The tokens of rows of one population; a lower bound when a row was not measured or the rows were read in part. */
    private static ReportCount total(List<MetricsRow> rows, boolean partialRows) {
        var isFloor = aggregate(rows).filter(UsageAggregate::totalIsFloor).isPresent();
        var count = aggregate(rows).map(UsageAggregate::totalTokens)
                .map(tokens -> isFloor ? ReportCount.floor(tokens, rows.size())
                        : ReportCount.measured(tokens, rows.size(), ZeroReason.FIRED))
                .orElseGet(() -> ReportCount.unmeasured(rows.size()));
        return lowerBound(count, partialRows);
    }

    private static ReportCount split(Optional<Long> tokens, int rows, boolean partialRows) {
        var count = tokens.map(value -> ReportCount.measured(value, rows, ZeroReason.FIRED))
                .orElseGet(() -> ReportCount.unmeasured(rows));
        return lowerBound(count, partialRows);
    }

    /** A figure over a store read in part is a lower bound. */
    private static ReportCount lowerBound(ReportCount count, boolean partial) {
        if (!partial || count.state() == ReportCount.State.WITHHELD || count.state() == ReportCount.State.FLOOR) {
            return count;
        }
        return ReportCount.floor(Objects.requireNonNullElse(count.value(), 0L), count.population()).toBuilder()
                .storesReached(count.storesReached()).storesExpected(count.storesExpected()).build();
    }

    private static List<CauseRow> causes(FinalizeStepDescriptor step, List<MetricsRow> rows, QualityInputs inputs,
            boolean partialRows) {
        var fired = inputs.steps().orElse(Map.of()).get(step.name());
        if (fired == null) {
            return List.of();
        }
        var causes = new ArrayList<CauseRow>();
        for (var population : Population.values()) {
            for (var cause : Cause.values()) {
                var firings = fired.firings().stream().filter(firing -> firing.cause() == cause).toList();
                var tasks = new HashSet<>(firings.stream().flatMap(firing -> firing.queueTaskIds().stream()).toList());
                if (!firings.isEmpty()) {
                    causes.add(new CauseRow(population, cause, total(rows.stream()
                            .filter(row -> row.population() == population && row.queueTaskId() != null
                                    && tasks.contains(row.queueTaskId())).toList(), partialRows)));
                }
            }
        }
        return causes;
    }

    /**
     * The section over the usage of all plans whose rows were read. A plan whose rows were not makes every figure a
     * lower bound, and one whose step records were not makes those of the steps one.
     *
     * @param parts the usage of those plans
     * @param plans how many plans the report covers
     * @param chain the rows of the quality chain of the same plans, whose findings stand beside the tokens of a step
     */
    static Optional<ReportSpend> derive(List<Part> parts, int plans, List<QualityChain.Row> chain) {
        if (parts.isEmpty()) {
            return Optional.empty();
        }
        Function<List<ReportCount>, ReportCount> sum = counts -> ReportCount.sum(counts).over(parts.size(), plans);
        var known = (int) parts.stream().filter(Part::isStepKnown).count();
        var phases = parts.stream().flatMap(part -> part.perPhase().stream()).toList();
        var classes = parts.stream().flatMap(part -> part.perSpendClass().stream()).toList();
        var steps = parts.stream().flatMap(part -> part.perStep().stream()).toList();
        return Optional.of(ReportSpend.builder()
                .measuredUntil(parts.stream().map(Part::measuredUntil).max(Comparator.naturalOrder()).orElseThrow())
                .excludedSteps(parts.stream().flatMap(part -> part.excluded().stream()).distinct().toList())
                .perPhase(grouped(phases, row -> List.of(row.population(), row.phase()), same -> {
                    var first = same.getFirst();
                    return PhaseRow.builder().population(first.population()).phase(first.phase())
                            .totalTokens(sum.apply(same.stream().map(PhaseRow::totalTokens).toList()))
                            .tokensIn(sum.apply(same.stream().map(PhaseRow::tokensIn).toList()))
                            .tokensOut(sum.apply(same.stream().map(PhaseRow::tokensOut).toList()))
                            .boundary(same.stream().map(PhaseRow::boundary).max(Comparator.naturalOrder())
                                    .orElseThrow()).build();
                }))
                .perSpendClass(grouped(classes, row -> List.of(row.population(), row.spendClass(), row.outcome()),
                        same -> new SpendClassRow(same.getFirst().population(), same.getFirst().spendClass(),
                                same.getFirst().outcome(),
                                sum.apply(same.stream().map(SpendClassRow::totalTokens).toList()))))
                .perStep(grouped(steps, StepRow::stepId, same -> new StepRow(same.getFirst().stepId(),
                        committed(same.getFirst().stepId(), chain).orElse(null),
                        grouped(same.stream().flatMap(row -> row.causes().stream()).toList(),
                                row -> List.of(row.population(), row.cause()),
                                equal -> new CauseRow(equal.getFirst().population(), equal.getFirst().cause(),
                                        ReportCount.sum(equal.stream().map(CauseRow::totalTokens)
                                                .toList()).over(known, plans))))))
                .build());
    }

    /** What a step committed; withheld when nobody knows whether it ran, and empty when it did not. */
    private static Optional<ReportCount> committed(String step, List<QualityChain.Row> chain) {
        var rows = chain.stream().filter(row -> row.step().stepId().equals(step)).toList();
        var fired = rows.stream().filter(row -> row.step().fired()).toList();
        if (fired.isEmpty()) {
            return rows.stream().anyMatch(row -> row.step().presence() == Presence.INDETERMINATE)
                    ? Optional.of(ReportCount.withheld(0, Presence.INDETERMINATE.wireName())) : Optional.empty();
        }
        return Optional.of(QualityChain.sum(fired, YieldFigures::committed));
    }

    /** The rows of one key as one, in the order the keys come first. */
    private static <T> List<T> grouped(List<T> rows, Function<T, Object> key, Function<List<T>, T> merged) {
        return new LinkedHashSet<>(rows.stream().map(key).toList()).stream()
                .map(each -> merged.apply(rows.stream().filter(row -> key.apply(row).equals(each)).toList())).toList();
    }
}
