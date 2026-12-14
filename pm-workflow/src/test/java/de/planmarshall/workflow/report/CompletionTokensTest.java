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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.HarnessUsage;
import de.planmarshall.core.store.HarnessUsage.UnmeasuredReason;
import de.planmarshall.core.store.MetricsCodec;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.MetricsRow.CauseClass;
import de.planmarshall.core.store.MetricsRow.DurationBasis;
import de.planmarshall.core.store.MetricsRow.Form;
import de.planmarshall.core.store.MetricsRow.Outcome;
import de.planmarshall.core.store.MetricsRow.Phase;
import de.planmarshall.core.store.MetricsRow.SpendClass;
import de.planmarshall.core.store.ServedModels;
import de.planmarshall.core.store.UsageAggregate;
import de.planmarshall.core.store.UsageAggregate.Population;

/**
 * The tokens section of a plan's completion report (PM-WF-14, Model Work § Usage Reporting &amp; Spend Classes): every
 * figure is the one of {@link UsageAggregate}, derived from the plan's metrics rows, so each grouping equals the
 * aggregate of the same rows computed directly, an unmeasured task shows the total as a floor with its reason, and the
 * figures survive a restart because they are derived from the persisted rows.
 * <p>
 * The section carries usage only: the last test asserts the section and its records name no member of cost, limit,
 * budget or projection. The phases, the roles, the harness and the model are contract literals of the metrics schema;
 * the task and job identifiers are generated in the schema's shape.
 */
@EnableGeneratorController
@DisplayName("Completion tokens")
class CompletionTokensTest {

    private static final Instant RECORDED = Instant.parse("2026-12-03T09:00:00Z");

    private static final Duration WALL_TIME = Duration.ofHours(3);

    /** The role, harness and effort the fixtures pin, contract literals of the metrics schema. */
    private static final String IMPLEMENTER = "implementer";
    private static final String REVIEWER = "reviewer";
    private static final String HARNESS = "opencode";
    private static final String EFFORT = "high";

    /** The two models the fixtures pin; two distinct values in the schema's general model grammar. */
    private final String modelA = "model-" + Generators.letterStrings(6, 10).next().toLowerCase(Locale.ROOT) + "-a";
    private final String modelB = modelA + "-b";

    /** The job and generation identifiers, in the row grammar's {@code l-} and sixteen hexadecimal digits. */
    private final String job = "l-%016x".formatted(Generators.integers(1, Integer.MAX_VALUE).next());
    private final String generation = "l-%016x".formatted(Generators.integers(1, Integer.MAX_VALUE).next());

    /** The counter that gives every fixture row its own queue task. */
    private static final AtomicInteger TASKS = new AtomicInteger();

    @TempDir
    Path base;

    private List<MetricsRow> rows;
    private MetricsRow unmeasured;

    @BeforeEach
    void createRows() {
        unmeasured = row(Phase.PHASE_5_EXECUTE, IMPLEMENTER, modelA, SpendClass.UNMEASURED, CauseClass.STALL,
                HarnessUsage.unmeasured(UnmeasuredReason.NOT_REPORTED_BY_HARNESS));
        rows = List.of(
                row(Phase.PHASE_5_EXECUTE, IMPLEMENTER, modelA, SpendClass.SUBMITTED, CauseClass.BENIGN,
                        HarnessUsage.fromEndpoint(100L, 20L)),
                row(Phase.PHASE_6_FINALIZE, REVIEWER, modelB, SpendClass.NO_PRODUCT, CauseClass.RETRYABLE,
                        HarnessUsage.fromEndpoint(50L, 10L)),
                unmeasured);
    }

    @Nested
    @DisplayName("The groupings")
    class Groupings {

        @Test
        @DisplayName("each grouping equals the aggregate of the same rows computed directly")
        void groupingsMatchTheDirectAggregates() {
            var tokens = CompletionTokens.of(identifier("plan"), rows, WALL_TIME);
            var population = tokens.population(Population.MODEL_TASK).orElseThrow();
            var implementer = population.byRole().get(IMPLEMENTER);
            var summed = population.byPhase().values().stream().reduce(UsageAggregate::plus).orElseThrow();

            assertAll("the groupings",
                    () -> assertEquals(UsageAggregate.of(rows), population.total(),
                            "the total is the aggregate of every row"),
                    () -> assertEquals(Long.valueOf(180L), population.total().totalTokens(),
                            "the measured rows total 100 + 20 + 50 + 10"),
                    () -> assertEquals(Long.valueOf(150L),
                            measuredOnly().total().tokensIn(), "the input split is 100 + 50"),
                    () -> assertEquals(Long.valueOf(30L),
                            measuredOnly().total().tokensOut(), "the output split is 20 + 10"),
                    () -> assertNull(population.total().tokensIn(),
                            "an unmeasured task leaves the input split unmeasured"),
                    () -> assertNull(population.total().tokensOut(),
                            "an unmeasured task leaves the output split unmeasured"),
                    () -> assertEquals(UsageAggregate.of(List.of(rows.getFirst(), unmeasured)),
                            population.byPhase().get(Phase.PHASE_5_EXECUTE),
                            "a phase's figure is the aggregate of the phase's rows"),
                    () -> assertEquals(population.total(), summed, "the phase figures sum to the total"),
                    () -> assertEquals(IMPLEMENTER, implementer.role(), "the role's figure is keyed by the role"),
                    () -> assertEquals(modelA, implementer.model(), "the role pins its model"),
                    () -> assertEquals(HARNESS, implementer.harness(), "the role pins its harness"),
                    () -> assertEquals(EFFORT, implementer.effort(), "the role pins its effort"),
                    () -> assertEquals(UsageAggregate.of(List.of(rows.getFirst(), unmeasured)), implementer.usage(),
                            "the role's figure is the aggregate of the role's rows"),
                    () -> assertEquals(UsageAggregate.of(List.of(rows.get(1))), population.byModelAndHarness().get(
                                    new UsageAggregate.ModelHarness(modelB, HARNESS, HARNESS + "-1")),
                            "the model and harness figure is the aggregate of its rows"),
                    () -> assertEquals(UsageAggregate.of(List.of(rows.get(1))),
                            population.bySpendClass().get(SpendClass.NO_PRODUCT),
                            "the waste is the aggregate of the no_product rows"),
                    () -> assertEquals(UsageAggregate.of(List.of(rows.get(1))),
                            population.byCauseClass().get(CauseClass.RETRYABLE),
                            "a cause class's figure is the aggregate of its rows"),
                    () -> assertEquals(UsageAggregate.of(List.of(rows.get(1))), population.noProduct().orElseThrow(),
                            "the waste of no_product is readable alone"),
                    () -> assertEquals(WALL_TIME, tokens.wallTime(), "the section carries the plan's wall time"));
        }
    }

    /** @return the tokens of the measured rows alone, whose split is measured */
    private CompletionTokens.PopulationTokens measuredOnly() {
        return CompletionTokens.of(identifier("plan"), List.of(rows.getFirst(), rows.get(1)), WALL_TIME)
                .population(Population.MODEL_TASK).orElseThrow();
    }

    @Nested
    @DisplayName("The coverage")
    class Coverage {

        @Test
        @DisplayName("shows the total as a floor with the reason of the unmeasured task")
        void floorWithReason() {
            var tokens = CompletionTokens.of(identifier("plan"), rows, WALL_TIME);

            var coverage = tokens.population(Population.MODEL_TASK).orElseThrow().coverage();

            assertAll("the coverage",
                    () -> assertTrue(coverage.totalIsFloor(), "an unmeasured task makes the total a floor"),
                    () -> assertEquals(1, coverage.unmeasuredTasks(), "one task of the plan is unmeasured"),
                    () -> assertEquals(Map.of(UnmeasuredReason.NOT_REPORTED_BY_HARNESS, 1L), coverage.reasons(),
                            "the floor names the reason of the unmeasured task"),
                    () -> assertEquals(Long.valueOf(180L), coverage.totalTokens(),
                            "the floor is the sum of the measured rows"));
        }

        @Test
        @DisplayName("is exact when every task of the plan is measured")
        void exactWithoutUnmeasuredTask() {
            var coverage = CompletionTokens.of(identifier("plan"), List.of(rows.getFirst()), WALL_TIME)
                    .population(Population.MODEL_TASK).orElseThrow().coverage();

            assertAll("the exact coverage",
                    () -> assertFalse(coverage.totalIsFloor(), "a measured plan's total is no floor"),
                    () -> assertEquals(0, coverage.unmeasuredTasks(), "no task of the plan is unmeasured"),
                    () -> assertEquals(Map.of(), coverage.reasons(), "the figure names no unmeasured reason"));
        }
    }

    @Nested
    @DisplayName("The usage-only section")
    class UsageOnly {

        @Test
        @DisplayName("names no member of cost, limit, budget or projection")
        void noCostNoLimitNoBudgetNoProjection() {
            var forbidden = List.of("cost", "limit", "budget", "projection");
            var types = List.of(CompletionTokens.class, CompletionTokens.PopulationTokens.class,
                    CompletionTokens.RoleUsage.class, CompletionTokens.Coverage.class);

            assertAll("the section's members", () -> types.forEach(type -> assertAll(type.getSimpleName(),
                    () -> assertTrue(Arrays.stream(type.getRecordComponents()).map(RecordComponent::getName)
                                    .noneMatch(name -> names(forbidden, name)),
                            "no component names cost, limit, budget or projection"),
                    () -> assertTrue(Arrays.stream(type.getDeclaredMethods()).map(Method::getName)
                                    .noneMatch(name -> names(forbidden, name)),
                            "no method names cost, limit, budget or projection"))));
        }

        /** @return whether a name carries one of the forbidden members */
        private static boolean names(List<String> forbidden, String name) {
            var lower = name.toLowerCase(Locale.ROOT);
            return forbidden.stream().anyMatch(lower::contains);
        }
    }

    @Nested
    @DisplayName("After a restart")
    class AfterRestart {

        @Test
        @DisplayName("the figures of a plan are the same before and after a restart")
        void sameFiguresAfterRestart() throws Exception {
            var planId = identifier("plan");
            var file = base.resolve("metrics.json");
            Files.write(file, MetricsCodec.write(new MetricsCodec.Document(rows, List.of(), List.of(), List.of())));

            var before = CompletionTokens.of(planId, rows, WALL_TIME);
            var after = CompletionTokens.of(planId, persistedRows(file), WALL_TIME);

            assertEquals(before.population(Population.MODEL_TASK).orElseThrow(),
                    after.population(Population.MODEL_TASK).orElseThrow(),
                    "the persisted rows yield the same figures after a restart");
        }

        /** @return the rows of the persisted document */
        private static List<MetricsRow> persistedRows(Path file) {
            try {
                return MetricsCodec.read(file, Files.readAllBytes(file)).taskRows();
            } catch (IOException e) {
                throw new UncheckedIOException("The metrics store cannot be read: " + file, e);
            }
        }
    }

    /**
     * @param phase the phase of the row
     * @param role  the role of the row
     * @param model the model of the row
     * @param spend the spend class of the row
     * @param cause the cause class of the row
     * @param usage the usage of the row
     * @return the row of the population {@code model_task}
     */
    private MetricsRow row(Phase phase, String role, String model, SpendClass spend, CauseClass cause,
            HarnessUsage usage) {
        return MetricsRow.builder()
                .queueTaskId("qt-%016x".formatted(TASKS.incrementAndGet()))
                .attempt(1)
                .role(role)
                .jobId(job)
                .generationId(generation)
                .harness(HARNESS)
                .harnessVersion(HARNESS + "-1")
                .model(model)
                .effort(EFFORT)
                .servedModels(ServedModels.of(List.of(model)))
                .form(Form.FRESH)
                .phase(phase)
                .outcome(Outcome.SUBMITTED)
                .causeClass(cause)
                .spendClass(spend)
                .population(MetricsRow.Population.MODEL_TASK)
                .usage(usage)
                .durationMs(1_000L)
                .durationBasis(DurationBasis.TASK)
                .recordedAt(RECORDED)
                .build();
    }

    /** @return an identifier of the plan's grammar, generated */
    private static String identifier(String prefix) {
        return prefix + "-" + Generators.letterStrings(4, 10).next().toLowerCase(Locale.ROOT);
    }
}
