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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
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
        var usage = new HarnessUsage(Measurement.measured(input), Measurement.measured(output),
                Measurement.notApplicable(), Measurement.notApplicable(), Measurement.notApplicable(),
                Measurement.measured(1), null, null);
        return metricsRow(role, model, recordedAt, usage);
    }

    private MetricsRow metricsRow(String role, String model, Instant recordedAt, HarnessUsage usage) {
        var jobId = "l-" + "%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next());
        var harness = "harness-" + CoreGenerators.lowerCaseWords(3, 6).next();
        return MetricsRow.builder().queueTaskId("qt-" + "%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next()))
                .attempt(1).role(role).jobId(jobId).generationId(jobId).harness(harness).harnessVersion("1.0")
                .model(model).effort("high").servedModels(ServedModels.unmeasured()).form(Form.FRESH)
                .phase(MetricsRow.Phase.PHASE_5_EXECUTE).outcome(Outcome.SUBMITTED).causeClass(CauseClass.BENIGN)
                .spendClass(SpendClass.SUBMITTED).population(Population.MODEL_JOB).usage(usage).durationMs(1000L)
                .durationBasis(DurationBasis.PROCESS).recordedAt(recordedAt).build();
    }

    private static UsageAggregateRow.UsageAggregateRowBuilder baseBuilder(UsageAggregateRow row) {
        return UsageAggregateRow.builder().formatVersion(row.formatVersion()).day(row.day())
                .projectId(row.projectId()).model(row.model()).role(row.role()).calls(row.calls())
                .tokensIn(row.tokensIn()).tokensOut(row.tokensOut()).totalTokens(row.totalTokens())
                .tasks(row.tasks()).tasksUnmeasured(row.tasksUnmeasured()).totalIsFloor(row.totalIsFloor())
                .planId(row.planId()).epicId(row.epicId()).addedAt(row.addedAt());
    }

    private static String json(UsageAggregateRow row) {
        return new String(UsageAggregateRowCodec.write(row), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("a row refuses a bad version, task relation, floor marker, label and count")
    void rowRefusesInvalidValues() {
        var valid = row("plan-" + CoreGenerators.lowerCaseWords(3, 8).next(), null);
        var longModel = "m".repeat(UsageAggregateRow.MAX_MODEL_LENGTH + 1);
        var longRole = "r".repeat(UsageAggregateRow.MAX_ROLE_LENGTH + 1);
        var badVersion = baseBuilder(valid).formatVersion(2);
        var unmeasuredOverTasks = baseBuilder(valid).tasks(1).tasksUnmeasured(2).totalIsFloor(true);
        var wrongFloor = baseBuilder(valid).tasksUnmeasured(1).totalIsFloor(false);
        var blankModel = baseBuilder(valid).model("   ");
        var modelTooLong = baseBuilder(valid).model(longModel);
        var roleTooLong = baseBuilder(valid).role(longRole);
        var negativeCalls = baseBuilder(valid).calls(-1);
        var negativeTokens = baseBuilder(valid).tokensIn(-1L);

        assertAll("the row refusals",
                () -> assertThrows(IllegalArgumentException.class, badVersion::build,
                        "another format version is refused"),
                () -> assertThrows(IllegalArgumentException.class, unmeasuredOverTasks::build,
                        "unmeasured above tasks is refused"),
                () -> assertThrows(IllegalArgumentException.class, wrongFloor::build,
                        "a wrong floor marker is refused"),
                () -> assertThrows(IllegalArgumentException.class, blankModel::build,
                        "a blank model is refused"),
                () -> assertThrows(IllegalArgumentException.class, modelTooLong::build,
                        "a model over 128 chars is refused"),
                () -> assertThrows(IllegalArgumentException.class, roleTooLong::build,
                        "a role over 64 chars is refused"),
                () -> assertThrows(IllegalArgumentException.class, negativeCalls::build,
                        "negative calls are refused"),
                () -> assertThrows(IllegalArgumentException.class, negativeTokens::build,
                        "negative tokens_in is refused"));
    }

    @Test
    @DisplayName("fromMetrics refuses a missing project or exactly one id and skips unlabelled or unmeasured rows")
    void fromMetricsValidatesAndSkips() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var role = CoreGenerators.lowerCaseWords(3, 8).next();
        var model = CoreGenerators.lowerCaseWords(3, 8).next();
        var day = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        var unlabelled = metricsRow(role, "   ", day, 10, 20);
        var unmeasured = metricsRow(role, model, day,
                new HarnessUsage(Measurement.measured(10), Measurement.measured(20),
                        Measurement.notApplicable(), Measurement.notApplicable(),
                        Measurement.unmeasured(),
                        Measurement.measured(1), null, HarnessUsage.UnmeasuredReason.TERMINATED));
        var rows = UsageAggregateRow.fromMetrics(List.of(unlabelled, unmeasured), project, planId, null, now);
        var emptyMetrics = List.<MetricsRow>of();

        assertAll("the aggregation edges",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> UsageAggregateRow.fromMetrics(emptyMetrics, null, planId, null, now),
                        "a missing project is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> UsageAggregateRow.fromMetrics(emptyMetrics, project, planId, "epic-1", now),
                        "both ids are refused"),
                () -> assertEquals(1, rows.size(), "only the labelled row is aggregated"),
                () -> assertNull(rows.getFirst().totalTokens(), "the unmeasured total stays absent"),
                () -> assertEquals(1, rows.getFirst().tasksUnmeasured(), "the unmeasured task count is kept"),
                () -> assertTrue(rows.getFirst().totalIsFloor(), "an unmeasured total marks the floor"));
    }

    @Test
    @DisplayName("the codec refuses malformed dates, tokens, unknown members, overflow and invalid rows")
    void codecRefusesMalformedDocuments() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var valid = baseBuilder(row(planId, null))
                .day(LocalDate.ofEpochDay(Generators.longs(20_000, 21_000).next())).build();
        var text = json(valid);
        var file = base.resolve("usage-aggregate.jsonl");
        var invalidDate = text.replace("\"day\":\"" + valid.day() + "\"", "\"day\":\"2026-13-40\"")
                .getBytes(StandardCharsets.UTF_8);
        var nonCanonicalDate = text.replace("\"day\":\"" + valid.day() + "\"", "\"day\":\"+" + valid.day() + "\"")
                .getBytes(StandardCharsets.UTF_8);
        var badTokenString = text.replace("\"tokens_in\":" + valid.tokensIn(), "\"tokens_in\":\"bad\"")
                .getBytes(StandardCharsets.UTF_8);
        var badTokenType = text.replace("\"tokens_out\":" + valid.tokensOut(), "\"tokens_out\":true")
                .getBytes(StandardCharsets.UTF_8);
        var unknownMember = text.replace("\"format_version\":1,", "\"format_version\":1,\"unknown\":1,")
                .getBytes(StandardCharsets.UTF_8);
        var overflowed = text.replace("\"format_version\":1", "\"format_version\":9999999999999")
                .getBytes(StandardCharsets.UTF_8);
        var brokenRow = text.replace("\"tasks\":2,\"tasks_unmeasured\":0,\"total_is_floor\":false",
                "\"tasks\":1,\"tasks_unmeasured\":2,\"total_is_floor\":true").getBytes(StandardCharsets.UTF_8);

        assertAll("the codec refusals",
                () -> assertThrows(StoreRefusal.class, () -> UsageAggregateRowCodec.read(file, invalidDate),
                        "an invalid date is refused"),
                () -> assertThrows(StoreRefusal.class,
                        () -> UsageAggregateRowCodec.read(file, nonCanonicalDate),
                        "a non-canonical date is refused"),
                () -> assertThrows(StoreRefusal.class,
                        () -> UsageAggregateRowCodec.read(file, badTokenString),
                        "a non-integer token string is refused"),
                () -> assertThrows(StoreRefusal.class, () -> UsageAggregateRowCodec.read(file, badTokenType),
                        "a boolean token value is refused"),
                () -> assertThrows(StoreRefusal.class, () -> UsageAggregateRowCodec.read(file, unknownMember),
                        "an undeclared member is refused"),
                () -> assertThrows(StoreRefusal.class, () -> UsageAggregateRowCodec.read(file, overflowed),
                        "an overflowed format version is refused"),
                () -> assertThrows(StoreRefusal.class, () -> UsageAggregateRowCodec.read(file, brokenRow),
                        "a row breaking its constructor is refused"));
    }

    @Test
    @DisplayName("the store exposes its file and clock, appends one row, refuses an empty block and a bad line")
    void storeEdgesAndRefusedLine() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var single = new UsageAggregateRowStore(base);
        var stored = row(planId, null);
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(store.lockKey());
            store.append(transaction, audit::add, stored);
        }
        var beforeCorruption = store.storedRows();
        var emptyBlock = List.<UsageAggregateRow>of();
        try {
            Files.writeString(store.file(), "{bad\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        assertAll("the store edges",
                () -> assertTrue(single.file().endsWith(Path.of("state", "usage-aggregate.jsonl")),
                        "the store names its journal file"),
                () -> assertNotNull(single.clock(), "the default store carries a clock"),
                () -> assertEquals(List.of(stored), beforeCorruption, "the single append stores the row"),
                () -> assertThrows(IllegalArgumentException.class, () -> append(store, emptyBlock),
                        "an empty block is refused"),
                () -> assertThrows(StoreRefusal.class, single::storedRows, "a bad line is refused"));
    }

    private void append(UsageAggregateRowStore target, List<UsageAggregateRow> rows) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(target.lockKey());
            target.append(transaction, audit::add, rows);
        }
    }

    @Test
    @DisplayName("a usage aggregate store refuses a base whose state member is a regular file")
    void storeRefusesUncreatableDirectory() {
        var root = base.resolve("blocked");
        try {
            Files.createDirectories(root);
            Files.writeString(root.resolve("state"), "not a directory");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        assertThrows(UncheckedIOException.class, () -> new UsageAggregateRowStore(root),
                "a state file in place of the directory is refused");
    }

    @Test
    @DisplayName("appendMissing completes a stored prefix without duplicating rows already stored")
    void appendMissingAddsOnlyMissingRows() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var first = row(planId, null);
        var second = baseBuilder(first).day(first.day().plusDays(1)).build();
        append(first);
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(store.lockKey());
            store.appendMissing(transaction, audit::add, List.of(first, second));
        }

        var rows = store.storedRows();
        assertAll("the completed aggregate batch",
                () -> assertEquals(2, rows.size(), "both rows are stored once"),
                () -> assertEquals(first, rows.getFirst(), "the stored prefix stays unchanged"),
                () -> assertEquals(second, rows.getLast(), "the missing row is appended"));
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
