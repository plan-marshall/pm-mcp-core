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
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.core.store.WaitRow;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.lock.FileLockManager;

/**
 * The recording of the runtime's figures (Runtime Lifecycle Specification § The Runtime's Metrics): a start restores
 * the waits from the plan's metrics store and the model window gauges from its task rows, with every figure the store
 * cannot give staying {@code unavailable}; every owner's figure is set once per event; and the machine-store figure
 * carries the sweep's size and instant, or reads {@code unavailable}.
 * <p>
 * The wait rows themselves are written by the workflow engine's {@code WaitSlices} seam (PLAN-CL-23 deliverable 5) and
 * are read here; the clock and the machine-store port are EasyMock doubles, so every instant and value is exact. The
 * figure and label names are the catalogue's and the schema's vocabulary; the values are generated.
 */
@EnableGeneratorController
@DisplayName("Metrics recorder")
class MetricsRecorderTest {

    @TempDir
    Path base;

    private Instant now;
    private JournalScope scope;
    private MetricsStore store;
    private MetricsRegistry registry;
    private FileLockManager locks;
    private AuditSink audit;
    private final AtomicInteger tasks = new AtomicInteger();

    @BeforeEach
    void createRecorder() throws IOException {
        now = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next())
                .truncatedTo(ChronoUnit.HOURS).plusSeconds(60);
        scope = JournalScope.plan(base, "pm-mcp-core", "plan-" + CoreGenerators.lowerCaseWords(2, 20).next());
        Files.createDirectories(scope.journalFile().getParent());
        store = new MetricsStore(scope);
        registry = MetricCatalogue.inMemoryRegistry();
        audit = createNiceMock(AuditSink.class);
        replay(audit);
        locks = new FileLockManager(audit);
    }

    private MetricsRecorder recorder() {
        return new MetricsRecorder(registry, List.of(store), List::of, Clock.fixed(now, ZoneOffset.UTC));
    }

    private MetricsRecorder recorder(MetricsRegistry target) {
        return new MetricsRecorder(target, List.of(store), List::of, Clock.fixed(now, ZoneOffset.UTC));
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

    private void appendWait(WaitReason reason, long durationMs) {
        inTransaction(transaction -> {
            store.append(transaction, WaitRow.builder()
                    .phase(MetricsRow.Phase.PHASE_5_EXECUTE)
                    .waitReason(reason)
                    .deliberate(reason.deliberate())
                    .durationMs(durationMs)
                    .startedAt(now)
                    .build());
            return Boolean.TRUE;
        });
    }

    private void appendTask(String model, String role, long tokens) {
        appendTask(store, model, role, tokens);
    }

    private void appendTask(MetricsStore targetStore, String model, String role, long tokens) {
        var usage = new HarnessUsage(Measurement.measured(tokens), Measurement.measured(0),
                Measurement.measured(0), Measurement.measured(0), Measurement.measured(0),
                Measurement.measured(0), null, null);
        var row = MetricsRow.builder()
                .queueTaskId("qt-%016x".formatted(tasks.incrementAndGet()))
                .attempt(1).role(role)
                .jobId("l-0000000000000001").generationId("l-0000000000000001").harness("opencode")
                .harnessVersion("1.0").model(model).effort(null).servedModels(ServedModels.unmeasured())
                .form(MetricsRow.Form.FRESH).phase(MetricsRow.Phase.PHASE_5_EXECUTE).stepId(null).envelopeId(null)
                .predictedCost(null).yieldReason(null).outcome(MetricsRow.Outcome.SUBMITTED).continuation(null)
                .causeClass(MetricsRow.CauseClass.BENIGN).spendClass(MetricsRow.SpendClass.SUBMITTED)
                .population(MetricsRow.Population.MODEL_JOB).usage(usage).durationMs(null)
                .durationBasis(MetricsRow.DurationBasis.PROCESS).queuedMs(null).consultationOf(null)
                .recordedAt(now).build();
        inTransaction(transaction -> {
            targetStore.append(transaction, row);
            return Boolean.TRUE;
        });
    }

    private void appendTaskAt(JournalScope targetScope, MetricsStore targetStore, String model, String role,
            long tokens) {
        var usage = new HarnessUsage(Measurement.measured(tokens), Measurement.measured(0),
                Measurement.measured(0), Measurement.measured(0), Measurement.measured(0),
                Measurement.measured(0), null, null);
        var row = MetricsRow.builder()
                .queueTaskId("qt-%016x".formatted(tasks.incrementAndGet()))
                .attempt(1).role(role)
                .jobId("l-0000000000000001").generationId("l-0000000000000001").harness("opencode")
                .harnessVersion("1.0").model(model).effort(null).servedModels(ServedModels.unmeasured())
                .form(MetricsRow.Form.FRESH).phase(MetricsRow.Phase.PHASE_5_EXECUTE).stepId(null).envelopeId(null)
                .predictedCost(null).yieldReason(null).outcome(MetricsRow.Outcome.SUBMITTED).continuation(null)
                .causeClass(MetricsRow.CauseClass.BENIGN).spendClass(MetricsRow.SpendClass.SUBMITTED)
                .population(MetricsRow.Population.MODEL_JOB).usage(usage).durationMs(null)
                .durationBasis(MetricsRow.DurationBasis.PROCESS).queuedMs(null).consultationOf(null)
                .recordedAt(now).build();
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(targetScope.lockKey());
            var scopeTransaction = ScopeTransaction.open(transaction, targetScope, audit, Clock.systemUTC());
            targetStore.append(scopeTransaction, row);
            scopeTransaction.commit();
        }
    }

    private double waitCount(String reason) {
        return registry.figure(MetricCatalogue.WORK_WAITS, MetricCatalogue.waitKind(WaitReason.fromWireName(reason)
                .orElseThrow())).measuredValue().getAsDouble();
    }

    @Nested
    @DisplayName("restoring the waits from the store")
    class Waits {

        @Test
        @DisplayName("reads every wait reason as a measured zero from an empty store")
        void emptyStoreReadsZeroWaits() {
            recorder().restore();

            for (var reason : WaitReason.values()) {
                var figure = registry.figure(MetricCatalogue.WORK_WAITS, MetricCatalogue.waitKind(reason));
                assertAll(
                        () -> assertTrue(figure.isMeasured(), "every wait reason should be measured"),
                        () -> assertEquals(0D, figure.measuredValue().getAsDouble(),
                                "every wait reason should be zero"));
            }
        }

        @Test
        @DisplayName("counts the stored rows once and a second restore counts nothing twice")
        void restoreIsIdempotent() {
            appendWait(WaitReason.BUILD, 10_000);
            appendWait(WaitReason.BUILD, 20_000);
            appendWait(WaitReason.GIT, 5_000);
            var recorder = recorder();

            recorder.restore();
            var firstBuild = waitCount("build");
            var firstGit = waitCount("git");
            var firstModel = waitCount("model_job");
            recorder.restore();

            assertAll(
                    () -> assertEquals(2D, firstBuild, "two build rows should count two waits"),
                    () -> assertEquals(1D, firstGit, "one git row should count one wait"),
                    () -> assertEquals(0D, firstModel, "an unused reason should count zero waits"),
                    () -> assertEquals(2D, waitCount("build"), "a second restore should not double build"),
                    () -> assertEquals(1D, waitCount("git"), "a second restore should not double git"),
                    () -> assertEquals(0D, waitCount("model_job"), "zero should stay zero"));
        }
    }

    @Nested
    @DisplayName("restoring the gauges from the store")
    class Gauges {

        @Test
        @DisplayName("restores a model gauge from the stored task rows, not a caller snapshot")
        void restoreGaugeFromStore() {
            var model = CoreGenerators.lowerCaseWords(2, 20).next();
            var role = CoreGenerators.lowerCaseWords(2, 20).next();
            var tokens = Generators.longs(1, 1_000L).next();
            appendTask(model, role, tokens);
            var afterRestart = MetricCatalogue.inMemoryRegistry();

            recorder(afterRestart).restoreGauges();

            var tags = List.of(new MetricTag("model", model), new MetricTag("role", role),
                    new MetricTag(MetricCatalogue.KIND, "hour"));
            assertAll(
                    () -> assertEquals(1D, afterRestart.figure(MetricCatalogue.MODELS_CALLS, tags)
                                    .measuredValue().getAsDouble(),
                            "the stored task row should restore the hour calls"),
                    () -> assertEquals((double) tokens, afterRestart.figure(MetricCatalogue.MODELS_TOTAL_TOKENS, tags)
                                    .measuredValue().getAsDouble(),
                            "the stored task row should restore the hour tokens"),
                    () -> assertFalse(afterRestart.figure(MetricCatalogue.WORK_JOBS, List.of(
                                    new MetricTag(MetricCatalogue.KIND, "build"),
                                    new MetricTag(MetricCatalogue.STATE, "running"))).isMeasured(),
                            "a figure the store cannot give should stay unavailable"));
        }

        @Test
        @DisplayName("restores model windows from all plan stores and the machine usage aggregate")
        void restoreGaugesFromAllSources() throws Exception {
            var model = CoreGenerators.lowerCaseWords(2, 20).next();
            var role = CoreGenerators.lowerCaseWords(2, 20).next();
            var firstTokens = Generators.longs(1, 1_000L).next();
            var secondTokens = Generators.longs(1, 1_000L).next();
            appendTask(model, role, firstTokens);
            var secondScope = JournalScope.plan(base, "pm-mcp-core", "plan-2");
            Files.createDirectories(secondScope.journalFile().getParent());
            var secondStore = new MetricsStore(secondScope);
            appendTaskAt(secondScope, secondStore, model, role, secondTokens);
            var usage = UsageRow.builder()
                    .day(now.atZone(ZoneOffset.UTC).toLocalDate().minusDays(1))
                    .projectId("project")
                    .model(model)
                    .role(role)
                    .calls(3L)
                    .tokensIn(10L)
                    .tokensOut(20L)
                    .totalTokens(30L)
                    .tasks(1L)
                    .tasksUnmeasured(0L)
                    .totalIsFloor(false)
                    .build();
            UsageRows usageRows = createNiceMock(UsageRows.class);
            expect(usageRows.rows()).andReturn(List.of(usage));
            replay(usageRows);
            var afterRestart = MetricCatalogue.inMemoryRegistry();

            new MetricsRecorder(afterRestart, List.of(store, secondStore), usageRows,
                    Clock.fixed(now, ZoneOffset.UTC)).restoreGauges();

            var hourTags = List.of(new MetricTag("model", model), new MetricTag("role", role),
                    new MetricTag(MetricCatalogue.KIND, "hour"));
            var todayTags = List.of(new MetricTag("model", model), new MetricTag("role", role),
                    new MetricTag(MetricCatalogue.KIND, "today"));
            var weekTags = List.of(new MetricTag("model", model), new MetricTag("role", role),
                    new MetricTag(MetricCatalogue.KIND, "7d"));
            assertAll(
                    () -> assertEquals(2D, afterRestart.figure(MetricCatalogue.MODELS_CALLS, hourTags)
                                    .measuredValue().getAsDouble(),
                            "both plan stores contribute their hourly calls"),
                    () -> assertEquals((double) (firstTokens + secondTokens),
                            afterRestart.figure(MetricCatalogue.MODELS_TOTAL_TOKENS, hourTags)
                                    .measuredValue().getAsDouble(),
                            "both plan stores contribute their hourly tokens"),
                    () -> assertEquals(2D, afterRestart.figure(MetricCatalogue.MODELS_CALLS, todayTags)
                                    .measuredValue().getAsDouble(),
                            "the live stores contribute the day's calls"),
                    () -> assertEquals(5D, afterRestart.figure(MetricCatalogue.MODELS_CALLS, weekTags)
                                    .measuredValue().getAsDouble(),
                            "the aggregate adds the deleted plan's calls"),
                    () -> assertEquals((double) (firstTokens + secondTokens + 30L),
                            afterRestart.figure(MetricCatalogue.MODELS_TOTAL_TOKENS, weekTags)
                                    .measuredValue().getAsDouble(),
                            "the aggregate adds the deleted plan's tokens"));
        }
    }

    @Nested
    @DisplayName("the figures of the owners")
    class Figures {

        @Test
        @DisplayName("sets each owner's figure once per event")
        void oneFigurePerOwner() {
            var recorder = recorder();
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
                                    new MetricTag(MetricCatalogue.STATE, "running"))).measuredValue().getAsDouble(),
                            "the job figure should be the owner's count"),
                    () -> assertEquals((double) inUse, registry.figure(MetricCatalogue.WORK_WORKERS, List.of(
                            new MetricTag("role", role), new MetricTag("harness", harness),
                            new MetricTag("model", model), new MetricTag(MetricCatalogue.STATE, "busy")))
                            .measuredValue().getAsDouble(), "the worker figure should be the owner's count"),
                    () -> assertEquals((double) inUse, registry.figure(MetricCatalogue.WORK_TASKS, List.of(
                            new MetricTag(MetricCatalogue.STATE, "queued"), new MetricTag("role", role)))
                            .measuredValue().getAsDouble(), "the queue's depth should be the queued count"),
                    () -> assertEquals((double) inUse, registry.figure(MetricCatalogue.WORK_SCOPES, List.of(
                                    new MetricTag("project", project), new MetricTag(MetricCatalogue.KIND, "plan"),
                                    new MetricTag(MetricCatalogue.STATE, "running"))).measuredValue().getAsDouble(),
                            "the scope figure should be the transition's count"),
                    () -> assertEquals((double) inUse, registry.figure(MetricCatalogue.WORK_SLOTS, List.of(
                                    new MetricTag(MetricCatalogue.KIND, "build"),
                                    new MetricTag(MetricCatalogue.STATE, "in_use"))).measuredValue().getAsDouble(),
                            "the slot figure should be the scheduler's count"),
                    () -> assertEquals((double) inUse, registry.figure(MetricCatalogue.WORK_LOCKS, List.of())
                            .measuredValue().getAsDouble(), "the lock figure should be the held locks"),
                    () -> assertEquals((double) inUse, registry.figure(MetricCatalogue.WORK_LEASES, List.of())
                            .measuredValue().getAsDouble(), "the lease figure should be the held leases"));
        }

        @ParameterizedTest(name = "{0}")
        // the states are the values of the figure's tag (Runtime Lifecycle § The Runtime's Metrics)
        @ValueSource(strings = {"held", "paused"})
        @DisplayName("records a held and a paused scope under its state and moves it to the next one")
        void recordsTheStatesOfAScopeAtRest(String state) {
            var recorder = recorder();
            var project = CoreGenerators.lowerCaseWords(2, 20).next();
            var count = Generators.integers(1, 40).next();

            recorder.recordScopes(project, "plan", state, count);
            var atRest = scopes(project, state);
            recorder.recordScopes(project, "plan", state, 0L);
            recorder.recordScopes(project, "plan", "running", count);

            assertAll("the scope at rest and after it",
                    () -> assertEquals((double) count, atRest, "the scopes are counted under their state"),
                    () -> assertEquals(0.0, scopes(project, state), "the state the scopes left holds none"),
                    () -> assertEquals((double) count, scopes(project, "running"), "the next state counts them"));
        }

        private double scopes(String project, String state) {
            return registry.figure(MetricCatalogue.WORK_SCOPES, List.of(new MetricTag("project", project),
                    new MetricTag(MetricCatalogue.KIND, "plan"), new MetricTag(MetricCatalogue.STATE, state)))
                    .measuredValue().getAsDouble();
        }

        @Test
        @DisplayName("leaves the held and paused states unavailable until one is recorded")
        void unrecordedStatesAreUnavailable() {
            var recorder = recorder();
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
            var recorder = recorder();
            var bytes = Generators.longs(0, 1_000_000_000L).next();
            var measuredAt = now.minusSeconds(Generators.integers(1, 600).next());
            MachineStoreSize source = createMock(MachineStoreSize.class);
            expect(source.last()).andReturn(Optional.of(new MachineStoreSize.Size(bytes, measuredAt)));
            replay(source);

            recorder.recordMachineStoreSize(source);

            var figure = registry.figure(MetricCatalogue.RUNTIME_DISK_MACHINE_STORE, List.of());
            assertAll(
                    () -> assertEquals(bytes, (long) figure.measuredValue().getAsDouble(),
                            "the figure should carry the port's size"),
                    () -> assertEquals(measuredAt, figure.measuredAt(),
                            "the figure should carry the port's instant"));
        }

        @Test
        @DisplayName("reads unavailable while the port answers none")
        void unavailable() {
            var recorder = recorder();
            MachineStoreSize source = createMock(MachineStoreSize.class);
            expect(source.last()).andReturn(Optional.empty());
            replay(source);

            recorder.recordMachineStoreSize(source);

            assertFalse(registry.figure(MetricCatalogue.RUNTIME_DISK_MACHINE_STORE, List.of()).isMeasured(),
                    "an unmeasured store should read unavailable");
        }

        @Test
        @DisplayName("records the free space of the machine's disk without a label and of a project's with its label")
        void freeSpace() {
            var recorder = recorder();
            var project = CoreGenerators.lowerCaseWords(3, 12).next();
            var tags = List.of(new MetricTag("project", project));
            var machineFree = Generators.longs(0, 1_000_000_000L).next();
            var readAt = now.minusSeconds(Generators.integers(1, 600).next());

            recorder.recordFreeDiskSpace(null, machineFree, readAt);
            recorder.recordFreeDiskSpace(project, machineFree + 1, readAt);
            var measured = registry.figure(MetricCatalogue.RUNTIME_DISK_FREE, tags);
            recorder.recordFreeDiskSpace(project, null, now);

            var machine = registry.figure(MetricCatalogue.RUNTIME_DISK_FREE, List.of());
            assertAll(
                    () -> assertEquals(machineFree, (long) machine.measuredValue().getAsDouble(),
                            "the figure without a label is the machine's"),
                    () -> assertEquals(readAt, machine.measuredAt(), "the figure carries the instant"),
                    () -> assertEquals(machineFree + 1, (long) measured.measuredValue().getAsDouble(),
                            "the project's figure has its own value"),
                    () -> assertFalse(registry.figure(MetricCatalogue.RUNTIME_DISK_FREE, tags).isMeasured(),
                            "a disk that cannot be read is unavailable"));
        }
    }
}
