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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.config.MetricKind;
import de.planmarshall.core.config.MetricTag;
import de.planmarshall.core.config.MetricsRegistry;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.MetricsStore;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.SleepSpan;
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.core.store.WaitRow;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.metrics.MetricsRecorder.WaitHandle;

/**
 * The recording of the runtime's figures (Runtime Lifecycle Specification § The Runtime's Metrics): a wait of this plan
 * appends its {@code wait} row when it ends — its own, and the {@code paused} slice of a sleep span it crossed — and
 * none while it is open; every owner's figure is set once per event; a start rebuilds the waits from the store; and the
 * machine-store figure carries the sweep's size and instant, or reads {@code unavailable}.
 * <p>
 * The clock and the machine-store port are EasyMock doubles, so every duration and instant is exact; the figure and
 * label names, the three reasons and the phases are the catalogue's and the schema's vocabulary.
 */
@EnableGeneratorController
@DisplayName("Metrics recorder")
class MetricsRecorderTest {

    @TempDir
    Path base;

    private Instant start;
    private Instant end;
    private JournalScope scope;
    private MetricsStore store;
    private MetricsRegistry registry;
    private FileLockManager locks;
    private AuditSink audit;

    @BeforeEach
    void createRecorder() throws IOException {
        start = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        end = start.plusSeconds(Generators.integers(1, 600).next());
        scope = JournalScope.plan(base, "pm-mcp-core", "plan-" + CoreGenerators.lowerCaseWords(2, 20).next());
        Files.createDirectories(scope.journalFile().getParent());
        store = new MetricsStore(scope);
        registry = MetricCatalogue.inMemoryRegistry();
        audit = createNiceMock(AuditSink.class);
        replay(audit);
        locks = new FileLockManager(audit);
    }

    private MetricsRecorder recorder(Instant from, Instant to, List<SleepSpan> spans) {
        Clock clock = createMock(Clock.class);
        expect(clock.instant()).andReturn(from).andReturn(to);
        expect(clock.getZone()).andReturn(ZoneOffset.UTC).anyTimes();
        replay(clock);
        return new MetricsRecorder(registry, store, () -> spans, clock);
    }

    private <T> T inTransaction(Function<ScopeTransaction, T> write) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var scopeTransaction = ScopeTransaction.open(transaction, scope, audit, Clock.systemUTC());
            var result = write.apply(scopeTransaction);
            scopeTransaction.commit();
            return result;
        }
    }

    private List<WaitRow> endWait(WaitHandle handle) {
        return inTransaction(handle::end);
    }

    private long waits(WaitReason reason) {
        return registry.figure(MetricCatalogue.WORK_WAITS, MetricCatalogue.waitKind(reason)).measuredValue()
                .stream().mapToLong(value -> (long) value).sum();
    }

    @Nested
    @DisplayName("a wait of this plan")
    class Waits {

        @ParameterizedTest(name = "appends exactly one row for the {0} wait")
        @EnumSource(value = WaitReason.class, names = {"BUILD", "MODEL_JOB", "GIT"})
        void oneRowPerInterval(WaitReason reason) {
            var recorder = recorder(start, end, List.of());

            var rows = endWait(recorder.beginWait(reason, MetricsRow.Phase.PHASE_5_EXECUTE));

            var stored = store.snapshot().waitRows();
            assertAll(
                    () -> assertEquals(1, rows.size(), "one ended interval should append one wait row"),
                    () -> assertEquals(reason, rows.getFirst().waitReason(),
                            "the row should carry the wait's reason"),
                    () -> assertEquals(start, rows.getFirst().startedAt(), "the row should carry its start"),
                    () -> assertEquals(Duration.between(start, end).toMillis(), rows.getFirst().durationMs(),
                            "the row should carry its measured duration"),
                    () -> assertEquals(rows, stored, "the store should hold the appended row"),
                    () -> assertEquals(1, waits(reason), "the wait should be counted once"));
        }

        @Test
        @DisplayName("refuses a reason another owner records")
        void refusesAnotherOwnersReason() {
            var recorder = recorder(start, end, List.of());

            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> recorder.beginWait(WaitReason.OPERATOR_WAIT, MetricsRow.Phase.PHASE_5_EXECUTE),
                    "a reason of another owner should be refused");

            assertTrue(refusal.getMessage().contains("operator_wait"),
                    "the refusal should name the reason it does not own");
        }

        @Test
        @DisplayName("appends its own row per slice of the interval and the paused slice of a crossed span")
        void pausedSliceBesideItsOwn() {
            var spanStart = start.plusSeconds(20);
            var span = new SleepSpan(spanStart, Duration.ofSeconds(30), spanStart.plusSeconds(30));
            var recorder = recorder(start, start.plusSeconds(100), List.of(span));

            var rows = endWait(recorder.beginWait(WaitReason.GIT, MetricsRow.Phase.PHASE_6_FINALIZE));

            assertAll(
                    () -> assertEquals(3, rows.size(), "a crossed span should split the interval in three rows"),
                    () -> assertEquals(List.of(WaitReason.GIT, WaitReason.PAUSED, WaitReason.GIT),
                            rows.stream().map(WaitRow::waitReason).toList(),
                            "the paused slice should ride beside the wait's own rows"),
                    () -> assertTrue(rows.get(1).deliberate(), "the paused slice should be deliberate"),
                    () -> assertEquals(100_000, rows.stream().mapToLong(WaitRow::durationMs).sum(),
                            "the rows should sum to the interval"),
                    () -> assertEquals(2, waits(WaitReason.GIT), "the own slices should be counted"),
                    () -> assertEquals(1, waits(WaitReason.PAUSED), "the paused slice should be counted"));
        }

        @Test
        @DisplayName("appends none while it is still open and ends at most once")
        void openWaitAppendsNone() {
            var recorder = recorder(start, end, List.of());
            var handle = recorder.beginWait(WaitReason.MODEL_JOB, MetricsRow.Phase.PHASE_5_EXECUTE);

            assertAll(
                    () -> assertTrue(handle.isOpen(), "a begun wait should be open"),
                    () -> assertTrue(store.snapshot().waitRows().isEmpty(),
                            "an open wait should append no row"),
                    () -> {
                        endWait(handle);
                        assertThrows(IllegalStateException.class, () -> endWait(handle),
                                "a wait should end at most once");
                    });
        }

        @Test
        @DisplayName("rebuilds the counted waits and the gauges from the recovered state after a restart")
        void restartEqualsBefore() {
            for (var index = 0; index < 2; index++) {
                endWait(recorder(start, end.plusSeconds(index), List.of())
                        .beginWait(WaitReason.BUILD, MetricsRow.Phase.PHASE_5_EXECUTE));
            }
            endWait(recorder(start, end, List.of())
                    .beginWait(WaitReason.GIT, MetricsRow.Phase.PHASE_5_EXECUTE));
            var first = recorder(start, end, List.of());
            first.recordJobs("build", "running", 3L);
            first.recordWorkers("writer", "opencode", "m", "busy", 2L);
            first.recordLocksAndLeases(4L, 5L);
            var recovered = MetricsSnapshot.capture(registry);

            var afterRestart = MetricCatalogue.inMemoryRegistry();
            var restored = new MetricsRecorder(afterRestart, store, List::of, Clock.systemUTC());
            restored.restore();
            restored.restoreGauges(recovered);

            assertAll(
                    () -> assertEquals(2D, afterRestart.figure(MetricCatalogue.WORK_WAITS,
                                    MetricCatalogue.waitKind(WaitReason.BUILD)).measuredValue().orElseThrow(),
                            "a restart should rebuild the build waits"),
                    () -> assertEquals(1D, afterRestart.figure(MetricCatalogue.WORK_WAITS,
                                    MetricCatalogue.waitKind(WaitReason.GIT)).measuredValue().orElseThrow(),
                            "a restart should rebuild the git waits"),
                    () -> assertEquals(recovered.figures().stream().filter(value -> value.kind() == MetricKind.GAUGE)
                                    .toList(),
                            MetricsSnapshot.capture(afterRestart).figures().stream()
                                    .filter(value -> value.kind() == MetricKind.GAUGE).toList(),
                            "the gauges after a restart should equal those before"));
        }
    }

    @Nested
    @DisplayName("the figures of the owners")
    class Figures {

        @Test
        @DisplayName("sets each owner's figure once per event")
        void oneFigurePerOwner() {
            var recorder = recorder(start, end, List.of());
            var inUse = Generators.longs(1, 5).next();
            var role = CoreGenerators.lowerCaseWords(2, 20).next();
            var harness = CoreGenerators.lowerCaseWords(2, 20).next();
            var model = CoreGenerators.lowerCaseWords(2, 20).next();
            var project = CoreGenerators.lowerCaseWords(2, 20).next();
            // The job, worker and task states are the specification's vocabulary, not test data.
            recorder.recordJobs("build", "running", inUse);
            recorder.recordWorkers(role, harness, model, "busy", inUse);
            recorder.recordTasks("queued", role, inUse);
            recorder.recordScopes(project, "plan", "running", inUse);
            recorder.recordSlots("build", "in_use", inUse);
            recorder.recordLocksAndLeases(inUse, inUse);

            assertAll(
                    () -> assertEquals((double) inUse, registry.figure(MetricCatalogue.WORK_JOBS, List.of(
                                    new MetricTag(MetricCatalogue.KIND, "build"),
                                    new MetricTag(MetricCatalogue.STATE, "running"))).measuredValue().orElseThrow(),
                            "the job figure should be the owner's count"),
                    () -> assertEquals((double) inUse, registry.figure(MetricCatalogue.WORK_WORKERS, List.of(
                            new MetricTag("role", role), new MetricTag("harness", harness),
                            new MetricTag("model", model), new MetricTag(MetricCatalogue.STATE, "busy")))
                            .measuredValue().orElseThrow(), "the worker figure should be the owner's count"),
                    () -> assertEquals((double) inUse, registry.figure(MetricCatalogue.WORK_TASKS, List.of(
                            new MetricTag(MetricCatalogue.STATE, "queued"), new MetricTag("role", role)))
                            .measuredValue().orElseThrow(), "the queue's depth should be the queued count"),
                    () -> assertEquals((double) inUse, registry.figure(MetricCatalogue.WORK_SCOPES, List.of(
                                    new MetricTag("project", project), new MetricTag(MetricCatalogue.KIND, "plan"),
                                    new MetricTag(MetricCatalogue.STATE, "running"))).measuredValue().orElseThrow(),
                            "the scope figure should be the transition's count"),
                    () -> assertEquals((double) inUse, registry.figure(MetricCatalogue.WORK_SLOTS, List.of(
                                    new MetricTag(MetricCatalogue.KIND, "build"),
                                    new MetricTag(MetricCatalogue.STATE, "in_use"))).measuredValue().orElseThrow(),
                            "the slot figure should be the scheduler's count"),
                    () -> assertEquals((double) inUse, registry.figure(MetricCatalogue.WORK_LOCKS, List.of())
                            .measuredValue().orElseThrow(), "the lock figure should be the held locks"),
                    () -> assertEquals((double) inUse, registry.figure(MetricCatalogue.WORK_LEASES, List.of())
                            .measuredValue().orElseThrow(), "the lease figure should be the held leases"));
        }

        @Test
        @DisplayName("refuses the held and paused states of a scope, which other plans own")
        void refusesTheReservedStates() {
            var recorder = recorder(start, end, List.of());

            var held = assertThrows(IllegalArgumentException.class,
                    () -> recorder.recordScopes("project", "plan", "held", 1L),
                    "the held state of a scope should be refused");
            var paused = assertThrows(IllegalArgumentException.class,
                    () -> recorder.recordScopes("project", "plan", "paused", 1L),
                    "the paused state of a scope should be refused");

            assertAll(
                    () -> assertTrue(held.getMessage().contains("PLAN-CL-17"),
                            "the refusal should name the owner of the hold"),
                    () -> assertTrue(paused.getMessage().contains("PLAN-CL-14"),
                            "the refusal should name the owner of the pause"));
        }

        @Test
        @DisplayName("does not restore a held or a paused scope value")
        void restoreSkipsTheReservedStates() {
            var before = registry;
            var afterRestart = MetricCatalogue.inMemoryRegistry();
            var restored = new MetricsRecorder(afterRestart, store, List::of, Clock.systemUTC());
            var states = List.of("held", "paused");
            for (var state : states) {
                var tags = List.of(new MetricTag("project", "project"), new MetricTag(MetricCatalogue.KIND, "plan"),
                        new MetricTag(MetricCatalogue.STATE, state));
                before.setGauge(MetricCatalogue.WORK_SCOPES, tags, 1D);

                restored.restoreGauges(MetricsSnapshot.capture(before));

                assertFalse(afterRestart.figure(MetricCatalogue.WORK_SCOPES, tags).isMeasured(),
                        "a reserved scope value should stay unavailable");
            }
        }

        @Test
        @DisplayName("refuses an interval that ends before it starts and leaves the wait open")
        void refusesAReversedInterval() {
            var reversed = recorder(end, start, List.of());
            var handle = reversed.beginWait(WaitReason.BUILD, MetricsRow.Phase.PHASE_5_EXECUTE);

            var refusal = assertThrows(IllegalStateException.class,
                    () -> endWait(handle),
                    "an interval that ends before it starts should be refused");

            assertAll(
                    () -> assertTrue(refusal.getMessage().contains("build"),
                            "the refusal should name the reason of the wait"),
                    () -> assertTrue(handle.isOpen(), "the refused wait should stay open"));
        }

        @Test
        @DisplayName("leaves the held and paused states unavailable after every owner recorded")
        void ownerNotLanded() {
            var recorder = recorder(start, end, List.of());
            var project = CoreGenerators.lowerCaseWords(2, 20).next();
            var role = CoreGenerators.lowerCaseWords(2, 20).next();
            recorder.recordScopes(project, "plan", "waiting", 1L);
            recorder.recordTasks("queued", role, 1L);
            recorder.recordJobs("build", "queued", 1L);

            assertAll(
                    () -> assertFalse(registry.figure(MetricCatalogue.WORK_SCOPES, List.of(
                                    new MetricTag("project", project), new MetricTag(MetricCatalogue.KIND, "plan"),
                                    new MetricTag(MetricCatalogue.STATE, "held"))).isMeasured(),
                            "the held figure should read unavailable"),
                    () -> assertFalse(registry.figure(MetricCatalogue.WORK_SCOPES, List.of(
                                    new MetricTag("project", project), new MetricTag(MetricCatalogue.KIND, "plan"),
                                    new MetricTag(MetricCatalogue.STATE, "paused"))).isMeasured(),
                            "the paused figure should read unavailable"));
        }
    }

    @Nested
    @DisplayName("the machine store's figure")
    class MachineStore {

        @Test
        @DisplayName("carries the size and the instant the port measured")
        void measured() {
            var recorder = recorder(start, end, List.of());
            var bytes = Generators.longs(0, 1_000_000_000L).next();
            var measuredAt = start.minusSeconds(Generators.integers(1, 600).next());
            MachineStoreSize source = createMock(MachineStoreSize.class);
            expect(source.measure()).andReturn(Optional.of(new MachineStoreSize.Size(bytes, measuredAt)));
            replay(source);

            recorder.recordMachineStoreSize(source);

            var figure = registry.figure(MetricCatalogue.RUNTIME_DISK_MACHINE_STORE, List.of());
            assertAll(
                    () -> assertEquals(bytes, (long) figure.measuredValue().orElseThrow(),
                            "the figure should carry the port's size"),
                    () -> assertEquals(measuredAt, figure.measuredAt(),
                            "the figure should carry the port's instant"));
        }

        @Test
        @DisplayName("reads unavailable while the port answers none")
        void unavailable() {
            var recorder = recorder(start, end, List.of());
            MachineStoreSize source = createMock(MachineStoreSize.class);
            expect(source.measure()).andReturn(Optional.empty());
            replay(source);

            recorder.recordMachineStoreSize(source);

            assertFalse(registry.figure(MetricCatalogue.RUNTIME_DISK_MACHINE_STORE, List.of()).isMeasured(),
                    "an unmeasured store should read unavailable");
        }
    }
}
