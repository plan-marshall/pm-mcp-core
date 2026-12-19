/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.metrics;

import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.config.MetricTag;
import de.planmarshall.core.config.MetricsRegistry;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.spi.UsageRow;
import de.planmarshall.core.spi.UsageRows;
import de.planmarshall.core.store.HarnessUsage;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.Measurement;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.MetricsStore;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.ServedModels;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.metrics.ModelWindows.Window;

/**
 * The models' hourly windows (Runtime Lifecycle Specification § The Runtime's Metrics): three hours of task rows fill
 * three hourly windows per model and role, a deleted plan's usage-aggregate row keeps {@code today} and {@code 7d}
 * unchanged, and an unreadable store answers {@code unavailable} instead of a zero.
 * <p>
 * The model figures' label names and the window names are the catalogue's vocabulary; the counts are generated.
 */
@EnableGeneratorController
@DisplayName("Model windows")
class ModelWindowsTest {

    @TempDir
    Path base;

    private final AtomicInteger tasks = new AtomicInteger();
    private String project;
    private String model;
    private String role;
    private Instant now;
    private AuditSink audit;
    private FileLockManager locks;

    @BeforeEach
    void createWindows() {
        project = CoreGenerators.lowerCaseWords(2, 20).next();
        model = CoreGenerators.lowerCaseWords(2, 20).next();
        role = CoreGenerators.lowerCaseWords(2, 20).next();
        now = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next())
                .truncatedTo(ChronoUnit.DAYS).plusSeconds(12 * 3600L + 60);
        audit = createNiceMock(AuditSink.class);
        replay(audit);
        locks = new FileLockManager(audit);
    }

    /** A plan's scope with its metrics store. */
    private record Plan(JournalScope scope, MetricsStore store) {
    }

    private Plan plan() throws IOException {
        var scope = JournalScope.plan(base,
                "project-" + Generators.letterStrings(6, 12).next().toLowerCase(Locale.ROOT),
                "plan-" + Generators.letterStrings(6, 12).next().toLowerCase(Locale.ROOT));
        Files.createDirectories(scope.journalFile().getParent());
        return new Plan(scope, new MetricsStore(scope));
    }

    private void append(Plan plan, Instant recordedAt, long tokens) {
        append(plan, recordedAt, tokens, model, role);
    }

    private void append(Plan plan, Instant recordedAt, long tokens, String rowModel, String rowRole) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(plan.scope().lockKey());
            var scopeTransaction = ScopeTransaction.open(transaction, plan.scope(), audit, Clock.systemUTC());
            plan.store().append(scopeTransaction, taskRow(recordedAt, tokens, rowModel, rowRole));
            scopeTransaction.commit();
        }
    }

    private MetricsRow taskRow(Instant recordedAt, long tokens, String rowModel, String rowRole) {
        var usage = new HarnessUsage(Measurement.measured(tokens), Measurement.measured(0),
                Measurement.measured(0), Measurement.measured(0), Measurement.measured(0),
                Measurement.measured(0), null, null);
        return MetricsRow.builder().queueTaskId("qt-%016x".formatted(tasks.incrementAndGet())).attempt(1).role(rowRole)
                .jobId("l-0000000000000001").generationId("l-0000000000000001").harness("opencode")
                .harnessVersion("1.0").model(rowModel).effort(null).servedModels(ServedModels.unmeasured())
                .form(MetricsRow.Form.FRESH).phase(MetricsRow.Phase.PHASE_5_EXECUTE).stepId(null).envelopeId(null)
                .predictedCost(null).yieldReason(null).outcome(MetricsRow.Outcome.SUBMITTED).continuation(null)
                .causeClass(MetricsRow.CauseClass.BENIGN).spendClass(MetricsRow.SpendClass.SUBMITTED)
                .population(MetricsRow.Population.MODEL_JOB).usage(usage).durationMs(null)
                .durationBasis(MetricsRow.DurationBasis.PROCESS)
                .queuedMs(null).consultationOf(null).recordedAt(recordedAt).build();
    }

    private static UsageRows aggregate(List<UsageRow> rows) {
        UsageRows port = createNiceMock(UsageRows.class);
        expect(port.rows()).andReturn(rows).anyTimes();
        replay(port);
        return port;
    }

    private Clock clock() {
        return Clock.fixed(now, ZoneOffset.UTC);
    }

    @Nested
    @DisplayName("three hours of task rows")
    class Hourly {

        @Test
        @DisplayName("fill three hourly windows per model and role")
        void threeHourlyWindows() throws Exception {
            var plan = plan();
            for (var hour = 0; hour < 3; hour++) {
                append(plan, now.minusSeconds(3600L * hour), Generators.longs(1, 1_000L).next());
            }

            var derived = new ModelWindows(List.of(plan.store()), aggregate(List.of()), clock()).derive();

            var hourly = derived.matching(model, role, Window.HOUR);
            assertAll(
                    () -> assertTrue(derived.readable(), "a readable store should yield its windows"),
                    () -> assertEquals(3, hourly.size(), "three hours should fill three hourly windows"),
                    () -> assertEquals(3, derived.matching(model, role, Window.TODAY).getFirst().calls(),
                            "the day's window should count every task row"),
                    () -> assertEquals(3, derived.matching(model, role, Window.SEVEN_DAYS).getFirst().calls(),
                            "the seven days should count every task row"));
        }
    }

    @Nested
    @DisplayName("a plan the cleanup deleted")
    class DeletedSource {

        @Test
        @DisplayName("keeps today and the seven days from the aggregate, not the hourly split")
        void keepsTodayAndSevenDays() throws Exception {
            var plan = plan();
            append(plan, now.minusSeconds(30), 400L);
            append(plan, now.minusSeconds(60), 600L);
            var before = new ModelWindows(List.of(plan.store()), aggregate(List.of()), clock()).derive();

            var day = LocalDate.ofInstant(now, ZoneOffset.UTC);
            var after = new ModelWindows(List.of(), aggregate(List.of(UsageRow.builder().day(day).projectId(project)
                    .model(model).role(role).calls(2).tokensIn(1_000L).tokensOut(0L).totalTokens(1_000L).tasks(2)
                    .tasksUnmeasured(0).totalIsFloor(false).build())), clock()).derive();

            assertAll(
                    () -> assertEquals(before.matching(model, role, Window.TODAY).getFirst().calls(),
                            after.matching(model, role, Window.TODAY).getFirst().calls(),
                            "the day's calls should survive the deletion"),
                    () -> assertEquals(before.matching(model, role, Window.SEVEN_DAYS).getFirst().calls(),
                            after.matching(model, role, Window.SEVEN_DAYS).getFirst().calls(),
                            "the seven days' calls should survive the deletion"),
                    () -> assertEquals(before.matching(model, role, Window.TODAY).getFirst().tokens(),
                            after.matching(model, role, Window.TODAY).getFirst().tokens(),
                            "the day's figure should survive the deletion"),
                    () -> assertEquals(before.matching(model, role, Window.SEVEN_DAYS).getFirst().tokens(),
                            after.matching(model, role, Window.SEVEN_DAYS).getFirst().tokens(),
                            "the seven days' figure should survive the deletion"),
                    () -> assertTrue(after.matching(model, role, Window.HOUR).isEmpty(),
                            "the aggregate should keep no hourly split"));
        }

        @Test
        @DisplayName("reads a window whose rows matched nothing as an explicit zero")
        void explicitZero() throws Exception {
            var plan = plan();
            append(plan, now.minusSeconds(3600L * 3), 700L);

            var derived = new ModelWindows(List.of(plan.store()), aggregate(List.of()), clock()).derive();

            var currentHour = derived.matching(model, role, Window.HOUR).stream()
                    .filter(window -> window.windowStart().equals(now.truncatedTo(ChronoUnit.HOURS))).findFirst()
                    .orElseThrow();
            assertAll(
                    () -> assertTrue(derived.readable(), "a readable store should yield its windows"),
                    () -> assertEquals(0L, currentHour.calls(), "a read window with no row should be zero calls"),
                    () -> assertEquals(0L, currentHour.tokens(), "a read window with no row should be zero tokens"));
        }

        @Test
        @DisplayName("keeps the hourly figure unavailable when the cleanup deleted its rows")
        void deletedHourlyDetailIsUnavailable() {
            var day = LocalDate.ofInstant(now, ZoneOffset.UTC);
            var derived = new ModelWindows(List.of(), aggregate(List.of(UsageRow.builder().day(day).projectId(project)
                    .model(model).role(role).calls(2).tokensIn(1_000L).tokensOut(0L).totalTokens(1_000L).tasks(2)
                    .tasksUnmeasured(0).totalIsFloor(false).build())), clock()).derive();

            assertTrue(derived.matching(model, role, Window.HOUR).isEmpty(),
                    "a deleted plan's hourly figure should stay unavailable");
        }

        @Test
        @DisplayName("a historical aggregate row does not hide a live model's empty current hour")
        void historicalAggregateKeepsLiveHourZero() throws Exception {
            var plan = plan();
            append(plan, now.minusSeconds(86_400L), 500L);
            var oldDay = LocalDate.ofInstant(now, ZoneOffset.UTC).minusDays(8);
            var derived = new ModelWindows(List.of(plan.store()), aggregate(List.of(UsageRow.builder().day(oldDay)
                    .projectId(project).model(model).role(role).calls(2).tokensIn(1_000L).tokensOut(0L)
                    .totalTokens(1_000L).tasks(2).tasksUnmeasured(0).totalIsFloor(false).build())), clock())
                    .derive();
            var currentHour = derived.matching(model, role, Window.HOUR).stream()
                    .filter(window -> window.windowStart().equals(now.truncatedTo(ChronoUnit.HOURS))).findFirst()
                    .orElseThrow();

            assertAll(
                    () -> assertEquals(0L, currentHour.calls(), "a live model with no call this hour is zero"),
                    () -> assertEquals(0L, currentHour.tokens(), "a live model with no call this hour is zero"));
        }

        @Test
        @DisplayName("a same-day aggregate keeps the hourly figure unavailable even beside live rows")
        void todayAggregateKeepsHourUnavailable() throws Exception {
            var plan = plan();
            append(plan, now.minusSeconds(86_400L), 500L);
            var today = LocalDate.ofInstant(now, ZoneOffset.UTC);
            var derived = new ModelWindows(List.of(plan.store()), aggregate(List.of(UsageRow.builder().day(today)
                    .projectId(project).model(model).role(role).calls(2).tokensIn(1_000L).tokensOut(0L)
                    .totalTokens(1_000L).tasks(2).tasksUnmeasured(0).totalIsFloor(false).build())), clock())
                    .derive();

            assertTrue(derived.matching(model, role, Window.HOUR).isEmpty(),
                    "a same-day aggregate keeps the hourly figure unavailable");
        }

        @Test
        @DisplayName("skips a row whose model or role is blank instead of publishing a blank label")
        void skipsABlankModel() throws Exception {
            var plan = plan();
            append(plan, now.minusSeconds(30), 500L, " ", role);

            var derived = new ModelWindows(List.of(plan.store()), aggregate(List.of()), clock()).derive();

            assertTrue(derived.windows().stream().noneMatch(window -> window.model().isBlank()),
                    "a blank model should reach no window");
        }

        @Test
        @DisplayName("reads a floor total as unavailable, never as an exact figure")
        void floorTotalIsUnavailable() {
            var day = LocalDate.ofInstant(now, ZoneOffset.UTC);
            var derived = new ModelWindows(List.of(), aggregate(List.of(UsageRow.builder().day(day).projectId(project)
                    .model(model).role(role).calls(2).tokensIn(1_000L).tokensOut(0L).totalTokens(1_000L).tasks(2)
                    .tasksUnmeasured(1).totalIsFloor(true).build())), clock()).derive();

            assertNull(derived.matching(model, role, Window.TODAY).getFirst().tokens(),
                    "a floor total should read unavailable");
        }
    }

    @Nested
    @DisplayName("an unreadable store")
    class Unreadable {

        @Test
        @DisplayName("answers unavailable instead of a zero")
        void unavailable() throws Exception {
            var plan = plan();
            Files.writeString(plan.store().store(), "{\"format_version\":2,\"rows\":[]}", StandardCharsets.UTF_8);

            var derived = new ModelWindows(List.of(plan.store()), aggregate(List.of()), clock()).derive();

            assertAll(
                    () -> assertFalse(derived.readable(), "an unreadable store should answer unavailable"),
                    () -> assertTrue(derived.windows().isEmpty(), "an unreadable store should yield no window"));
        }
    }

    @Nested
    @DisplayName("the filled figures")
    class Filled {

        @Test
        @DisplayName("set the current hour's calls and tokens once per model and role")
        void fillsTheCurrentHour() throws Exception {
            var plan = plan();
            append(plan, now.minusSeconds(30), 500L);
            append(plan, now.minusSeconds(60), 500L);
            MetricsRegistry registry = MetricCatalogue.inMemoryRegistry();

            new ModelWindows(List.of(plan.store()), aggregate(List.of()), clock()).fill(registry);

            var tags = List.of(new MetricTag("model", model), new MetricTag("role", role),
                    new MetricTag(MetricCatalogue.KIND, Window.HOUR.wireName()));
            assertAll(
                    () -> assertEquals(2D, registry.figure(MetricCatalogue.MODELS_CALLS, tags)
                            .measuredValue().orElseThrow(), "the hour's calls should be the rows of the hour"),
                    () -> assertEquals(1_000D, registry.figure(MetricCatalogue.MODELS_TOTAL_TOKENS, tags)
                            .measuredValue().orElseThrow(), "the hour's tokens should be the rows' total"));
        }

        @Test
        @DisplayName("mark a previously filled window unavailable when the source cannot be read")
        void marksAStaleWindowUnavailable() throws Exception {
            var plan = plan();
            append(plan, now.minusSeconds(30), 500L);
            MetricsRegistry registry = MetricCatalogue.inMemoryRegistry();
            var windows = new ModelWindows(List.of(plan.store()), aggregate(List.of()), clock());
            windows.fill(registry);
            Files.writeString(plan.store().store(), "{\"format_version\":2,\"rows\":[]}", StandardCharsets.UTF_8);

            windows.fill(registry);

            var tags = List.of(new MetricTag("model", model), new MetricTag("role", role),
                    new MetricTag(MetricCatalogue.KIND, Window.HOUR.wireName()));
            assertFalse(registry.figure(MetricCatalogue.MODELS_CALLS, tags).isMeasured(),
                    "a stale window should read unavailable, not its old value");
        }
    }
}
