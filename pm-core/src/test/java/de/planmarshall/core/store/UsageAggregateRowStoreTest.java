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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.spi.UsageRow;
import de.planmarshall.core.spi.UsageRows;
import de.planmarshall.core.store.MetricsRow.CauseClass;
import de.planmarshall.core.store.MetricsRow.DurationBasis;
import de.planmarshall.core.store.MetricsRow.Form;
import de.planmarshall.core.store.MetricsRow.Outcome;
import de.planmarshall.core.store.MetricsRow.Population;
import de.planmarshall.core.store.MetricsRow.SpendClass;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The machine's usage aggregate and its store (Store Schemas § Machine Stores, Usage aggregate): a plan's row and an
 * epic's row round-trip through the strict codec, a row naming both or neither is refused naming both members, the
 * store answers the {@code UsageRows} port with the rows written, and the aggregation from a plan's metrics rows keeps
 * the figures equal across a reload.
 */
@EnableGeneratorController
@DisplayName("Usage aggregate row store")
class UsageAggregateRowStoreTest {

    @TempDir
    Path base;

    private SerializingLockManager locks;
    private List<AuditEvent> audit;
    private UsageAggregateRowStore store;
    private String project;
    private Instant now;

    @BeforeEach
    void setUp() {
        locks = new SerializingLockManager();
        audit = new ArrayList<>();
        now = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 2_000_000_000L).next());
        project = "proj-" + CoreGenerators.lowerCaseWords(3, 8).next();
        store = new UsageAggregateRowStore(base, Clock.fixed(now, ZoneOffset.UTC));
    }

    private UsageAggregateRow row(String planId, String epicId) {
        return UsageAggregateRow.builder().formatVersion(UsageAggregateRow.FORMAT_VERSION)
                .day(LocalDate.of(2026, 12, Generators.integers(1, 28).next()))
                .projectId(project).model("model-" + CoreGenerators.lowerCaseWords(3, 6).next())
                .role("role-" + CoreGenerators.lowerCaseWords(3, 6).next())
                .calls(Generators.longs(1, 100).next()).tokensIn(Generators.longs(0, 10_000).next())
                .tokensOut(Generators.longs(0, 10_000).next()).totalTokens(Generators.longs(0, 20_000).next())
                .tasks(2).tasksUnmeasured(0).totalIsFloor(false).planId(planId).epicId(epicId).addedAt(now).build();
    }

    private void append(UsageAggregateRow... rows) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(store.lockKey());
            store.append(transaction, audit::add, List.of(rows));
        }
    }

    @Test
    @DisplayName("a row with plan_id and a row with epic_id round-trip and are answered by UsageRows")
    void planAndEpicRowsRoundTrip() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var epicId = "epic-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var planRow = row(planId, null);
        var epicRow = row(null, epicId);

        append(planRow, epicRow);

        var stored = store.storedRows();
        var portRows = ((UsageRows) store).rows();
        assertAll("the round trip",
                () -> assertEquals(List.of(planRow, epicRow), stored, "both rows round-trip unchanged"),
                () -> assertEquals(planId, stored.get(0).planId(), "the plan row carries plan_id"),
                () -> assertNull(stored.get(0).epicId(), "the plan row carries no epic_id"),
                () -> assertNull(stored.get(1).planId(), "the epic row carries no plan_id"),
                () -> assertEquals(epicId, stored.get(1).epicId(), "the epic row carries epic_id"),
                () -> assertEquals(List.of(planRow.toUsageRow(), epicRow.toUsageRow()), portRows,
                        "the UsageRows port answers the rows written"));
    }

    @Test
    @DisplayName("a row with both plan_id and epic_id and a row with neither are refused naming both members")
    void bothOrNeitherIsRefused() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var epicId = "epic-" + CoreGenerators.lowerCaseWords(3, 8).next();

        var both = assertThrows(IllegalArgumentException.class, () -> row(planId, epicId),
                "a row with both ids is refused");
        var neither = assertThrows(IllegalArgumentException.class, () -> row(null, null),
                "a row with neither id is refused");

        assertAll("the both-or-neither refusal",
                () -> assertTrue(both.getMessage().contains("plan_id") && both.getMessage().contains("epic_id"),
                        "the refusal names plan_id and epic_id"),
                () -> assertTrue(neither.getMessage().contains("plan_id") && neither.getMessage().contains("epic_id"),
                        "the refusal names plan_id and epic_id"));
    }

    @Test
    @DisplayName("the figures read from the aggregate rows equal the metrics aggregate before and after a restart")
    void figuresEqualAcrossReload() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var role = CoreGenerators.lowerCaseWords(3, 8).next();
        var model = CoreGenerators.lowerCaseWords(3, 8).next();
        var day = Instant.parse("2026-12-10T09:00:00Z");
        var first = metricsRow(role, model, day, 100, 200);
        var second = metricsRow(role, model, day.plusSeconds(3600), 300, 400);
        var metrics = List.of(first, second);
        var aggregate = UsageAggregate.of(metrics);
        var rows = UsageAggregateRow.fromMetrics(metrics, project, planId, null, now);

        append(rows.toArray(UsageAggregateRow[]::new));
        var afterWrite = store.rows();
        var restarted = new UsageAggregateRowStore(base, Clock.fixed(now, ZoneOffset.UTC));
        var afterRestart = restarted.rows();

        assertAll("the aggregate figures",
                () -> assertEquals(1, rows.size(), "one day, model and role is one row"),
                () -> assertEquals(aggregate.tokensIn(), rows.getFirst().tokensIn(), "tokens_in equals the aggregate"),
                () -> assertEquals(aggregate.tokensOut(), rows.getFirst().tokensOut(),
                        "tokens_out equals the aggregate"),
                () -> assertEquals(aggregate.totalTokens(), rows.getFirst().totalTokens(),
                        "total_tokens equals the aggregate"),
                () -> assertEquals(aggregate.populationCount(), rows.getFirst().tasks(), "tasks equals the aggregate"),
                () -> assertEquals(aggregate.rowsUnmeasured(), rows.getFirst().tasksUnmeasured(),
                        "unmeasured tasks equal the aggregate"),
                () -> assertEquals(aggregate.totalIsFloor(), rows.getFirst().totalIsFloor(),
                        "the floor marker equals the aggregate"),
                () -> assertEquals(afterWrite, afterRestart, "the rows survive a restart unchanged"));
    }

    private MetricsRow metricsRow(String role, String model, Instant recordedAt, long input, long output) {
        var jobId = "l-" + "%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next());
        var harness = "harness-" + CoreGenerators.lowerCaseWords(3, 6).next();
        var usage = new HarnessUsage(Measurement.measured(input), Measurement.measured(output),
                Measurement.notApplicable(), Measurement.notApplicable(), Measurement.notApplicable(),
                Measurement.measured(1), null, null);
        return MetricsRow.builder().queueTaskId("qt-" + "%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next()))
                .attempt(1).role(role).jobId(jobId).generationId(jobId).harness(harness).harnessVersion("1.0")
                .model(model).effort("high").servedModels(ServedModels.unmeasured()).form(Form.FRESH)
                .phase(MetricsRow.Phase.PHASE_5_EXECUTE).outcome(Outcome.SUBMITTED).causeClass(CauseClass.BENIGN)
                .spendClass(SpendClass.SUBMITTED).population(Population.MODEL_JOB).usage(usage).durationMs(1000L)
                .durationBasis(DurationBasis.PROCESS).recordedAt(recordedAt).build();
    }

    @Test
    @DisplayName("a UsageRow of the port carries the stored figure's day, labels and tokens")
    void portRowCarriesTheStoredFigure() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var stored = row(planId, null);
        append(stored);

        UsageRow portRow = store.rows().getFirst();

        assertAll("the port row",
                () -> assertEquals(stored.day(), portRow.day(), "the port row carries the stored day"),
                () -> assertEquals(stored.projectId(), portRow.projectId(), "the port row carries the stored project"),
                () -> assertEquals(stored.model(), portRow.model(), "the port row carries the stored model"),
                () -> assertEquals(stored.role(), portRow.role(), "the port row carries the stored role"),
                () -> assertEquals(stored.calls(), portRow.calls(), "the port row carries the stored call count"),
                () -> assertEquals(stored.tokensIn(), portRow.tokensIn(),
                        "the port row carries the stored input tokens"));
    }
}
