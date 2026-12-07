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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.HarnessUsage;
import de.planmarshall.core.store.Measurement;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.ServedModels;
import de.planmarshall.core.store.UsageAggregate;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.epic.EpicTokens;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The token facts of a running plan and of an epic (PM-WF-14, Model Work § Usage Reporting &amp; Spend Classes): the
 * total with its split and coverage derived on read, and no limit, budget line or projection.
 */
@EnableGeneratorController
@DisplayName("Token facts of a plan and an epic")
class PlanTokensTest {

    private static final Instant RECORDED_AT = Instant.parse("2026-10-27T10:00:00Z");

    private static HarnessUsage usage(long input, long output, long cacheRead, long cacheCreation, long reasoning) {
        return new HarnessUsage(Measurement.measured(input), Measurement.measured(output),
                Measurement.measured(cacheRead), Measurement.measured(cacheCreation), Measurement.measured(reasoning),
                Measurement.measured(1), null, null);
    }

    private static MetricsRow row(String task, HarnessUsage usage) {
        return MetricsRow.builder().queueTaskId("qt-" + "0".repeat(15) + task).attempt(1)
                .role(CoreGenerators.lowerCaseWords(2, 12).next())
                .jobId("l-0123456789abcdef").generationId("l-0123456789abcdef")
                .harness(CoreGenerators.lowerCaseWords(2, 12).next())
                .harnessVersion(WorkflowGenerators.identifiers(1, 12).next())
                .model(WorkflowGenerators.identifiers(1, 24).next()).effort(WorkflowGenerators.identifiers(1, 8).next())
                .servedModels(ServedModels.unmeasured())
                .form(MetricsRow.Form.FRESH).outcome(MetricsRow.Outcome.SUBMITTED)
                .causeClass(MetricsRow.CauseClass.BENIGN).spendClass(MetricsRow.SpendClass.SUBMITTED)
                .population(MetricsRow.Population.MODEL_JOB).usage(usage)
                .durationMs((long) Generators.integers(1, 10_000).next())
                .durationBasis(MetricsRow.DurationBasis.PROCESS).recordedAt(RECORDED_AT).build();
    }

    @Test
    @DisplayName("a plan's token facts carry the total, its split and its coverage")
    void planCarriesTotalSplitAndCoverage() {
        var planId = WorkflowGenerators.identifiers(3, 12).next();
        var tokens = PlanTokens.of(planId, List.of(row("1", usage(100, 40, 10, 5, 0)),
                row("2", usage(200, 60, 0, 0, 10))));

        var aggregate = tokens.aggregate(UsageAggregate.Population.MODEL_JOB).orElseThrow();
        assertAll(() -> assertEquals(425L, aggregate.totalTokens(), "the plan total covers all rows"),
                () -> assertEquals(315L, aggregate.tokensIn(), "the input tokens sum the rows"),
                () -> assertEquals(110L, aggregate.tokensOut(), "the output tokens sum the rows"),
                () -> assertEquals(2, aggregate.rows(), "both metrics rows are counted"),
                () -> assertFalse(aggregate.totalIsFloor(), "a measured total is no floor"),
                () -> assertEquals(planId, tokens.planId(), "the plan keeps its identifier"));
    }

    @Test
    @DisplayName("a plan with no metrics row has no figure")
    void emptyPlanHasNoFigure() {
        var planId = WorkflowGenerators.identifiers(3, 12).next();
        var tokens = PlanTokens.empty(planId);

        assertAll(() -> assertTrue(tokens.aggregate(UsageAggregate.Population.MODEL_JOB).isEmpty(),
                        "an empty plan has no aggregate"),
                () -> assertTrue(tokens.byPopulation().isEmpty(), "an empty plan has no population"));
    }

    @Test
    @DisplayName("an epic sums its plans and its own rows, and a floor in a part makes the whole a floor")
    void epicSumsPlansAndOwnRows() {
        var firstPlanId = WorkflowGenerators.identifiers(3, 12).next();
        var secondPlanId = WorkflowGenerators.identifiers(3, 12).next();
        var epicId = WorkflowGenerators.identifiers(3, 12).next();
        var first = PlanTokens.of(firstPlanId, List.of(row("1", usage(100, 40, 0, 0, 0))));
        var second = PlanTokens.of(secondPlanId, List.of(row("2", usage(200, 60, 0, 0, 0))));
        var refused = MetricsRow.refused("qt-" + "0".repeat(15) + "3",
                CoreGenerators.lowerCaseWords(2, 12).next(), null,
                MetricsRow.Outcome.INFEASIBLE, MetricsRow.SpendClass.UNMEASURED, MetricsRow.Population.MODEL_JOB,
                RECORDED_AT);
        var epic = EpicTokens.of(epicId, List.of(refused), List.of(first, second));

        var aggregate = epic.aggregate(UsageAggregate.Population.MODEL_JOB).orElseThrow();
        assertAll(() -> assertEquals(400L, aggregate.totalTokens(), "the epic total sums plans and rows"),
                () -> assertEquals(3, aggregate.populationCount(), "three populations feed the epic"),
                () -> assertEquals(1, aggregate.rowsUnmeasured(), "one metrics row is unmeasured"),
                () -> assertTrue(aggregate.totalIsFloor(), "an unmeasured part makes a floor"),
                () -> assertEquals(epicId, epic.epicId(), "the epic keeps its identifier"),
                () -> assertNull(aggregate.tokensIn(), "the input split stays unknown"),
                () -> assertNull(aggregate.tokensOut(), "the output split stays unknown"));
    }

    @Test
    @DisplayName("neither the plan nor the epic representation carries a limit, a budget line or a projection")
    void carriesNoLimitBudgetOrProjection() {
        var forbidden = List.of("limit", "budget", "projection", "anchor", "comparison", "remaining");
        var components = List.of(Arrays.stream(PlanTokens.class.getRecordComponents())
                        .map(RecordComponent::getName).toList(),
                Arrays.stream(EpicTokens.class.getRecordComponents()).map(RecordComponent::getName).toList());

        assertTrue(components.stream().flatMap(List::stream)
                        .noneMatch(name -> forbidden.stream().anyMatch(name::contains)),
                "no token record carries a forbidden member");
    }
}
