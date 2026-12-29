/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import de.cuioss.tools.concurrent.Ticker;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.config.LimitProperties;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.log.RuntimeLogMessages.ERROR;
import de.planmarshall.runtime.log.RuntimeLogMessages.INFO;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;
import de.planmarshall.runtime.metrics.MachineStoreSize;
import de.planmarshall.runtime.start.RecoveryStep.Outcome;

/**
 * The periodic sweep over the enrolled projects with recording steps, run directly and on a capturing executor. The
 * intervals, the step names and the log texts are the specified contract; the projects, the instant of a run and the
 * failure reasons are generated.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Periodic sweep")
class PeriodicSweepTest {

    private Instant now;
    private Clock clock;
    private String p1;
    private String p2;
    private String p3;
    private String reason;
    private final AtomicLong awake = new AtomicLong();
    private final RuntimeSelfWatch selfWatch = new RuntimeSelfWatch(ticker());
    private final MachineStoreSize diskUse = niceDiskUse();

    private final List<String> calls = new CopyOnWriteArrayList<>();
    private final CapturingExecutor executor = new CapturingExecutor();

    @BeforeEach
    void draw() {
        now = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 2_000_000_000L).next());
        clock = Clock.fixed(now, ZoneOffset.UTC);
        // A start above one sweep period pins the anchor at start(): a last-run instant left at the default 0 would then
        // make the first raw tick run immediately instead of a period after the start, which the first-tick cell catches.
        awake.set(Generators.longs(RuntimeSelfWatch.SWEEP_PERIOD.toNanos(), 10_000_000_000_000L).next());
        p1 = "first-" + CoreGenerators.lowerCaseWords(3, 12).next();
        p2 = "second-" + CoreGenerators.lowerCaseWords(3, 12).next();
        p3 = "third-" + CoreGenerators.lowerCaseWords(3, 12).next();
        reason = Generators.letterStrings(3, 30).next();
    }

    @AfterEach
    void stopExecutor() {
        executor.shutdownNow();
    }

    private Ticker ticker() {
        Ticker ticker = createMock(Ticker.class);
        expect(ticker.read()).andAnswer(awake::get).anyTimes();
        replay(ticker);
        return ticker;
    }

    private static MachineStoreSize niceDiskUse() {
        MachineStoreSize size = createNiceMock(MachineStoreSize.class);
        expect(size.measure()).andReturn(Optional.empty()).anyTimes();
        replay(size);
        return size;
    }

    private void advanceOnePeriod() {
        awake.addAndGet(RuntimeSelfWatch.SWEEP_PERIOD.toNanos());
    }

    /**
     * An executor that keeps what was scheduled at a fixed rate, so a test can run a tick by hand. The real schedule
     * never fires in a test: it is submitted with an unreachable delay, so a stalled test thread cannot receive a
     * background tick and change the counts. A hand-run tick first advances the awake clock by one sweep period: the
     * ticks between two runs only stamp, so a driven tick that is to run the sweep stands for the tick at which the
     * period has passed. {@link #tick} is the raw tick, for a test that advances the clock itself.
     */
    private final class CapturingExecutor extends ScheduledThreadPoolExecutor {

        /** The delay the real schedule is submitted with, so it never fires inside a test. */
        private static final long NEVER = Long.MAX_VALUE;

        private Runnable command;
        private Runnable tick;
        private long initialDelay;
        private long period;
        private TimeUnit unit;
        private ScheduledFuture<?> future;

        CapturingExecutor() {
            super(1);
        }

        @Override
        public ScheduledFuture<?> scheduleAtFixedRate(Runnable scheduled, long initialDelay, long period,
                TimeUnit unit) {
            tick = scheduled;
            command = () -> {
                awake.addAndGet(RuntimeSelfWatch.SWEEP_PERIOD.toNanos());
                scheduled.run();
            };
            this.initialDelay = initialDelay;
            this.period = period;
            this.unit = unit;
            future = super.scheduleAtFixedRate(scheduled, NEVER, NEVER, TimeUnit.MILLISECONDS);
            return future;
        }
    }

    /** @return an EasyMock step that records each call as {@code "TAG NAME project at"} and then runs its body */
    private SweepStep step(SweepStep.Name name) {
        return step(name, "step");
    }

    private SweepStep step(SweepStep.Name name, String tag) {
        var report = new Outcome.Done(Generators.letterStrings(3, 30).next());
        return step(name, tag, (_, _) -> report);
    }

    private SweepStep step(SweepStep.Name name, String tag, BiFunction<String, Instant, Outcome> body) {
        SweepStep mock = createMock(SweepStep.class);
        expect(mock.name()).andReturn(name).anyTimes();
        expect(mock.run(anyObject(String.class), anyObject(Instant.class))).andAnswer(() -> {
            var arguments = getCurrentArguments();
            calls.add(tag + " " + name + " " + arguments[0] + " " + arguments[1]);
            return body.apply((String) arguments[0], (Instant) arguments[1]);
        }).anyTimes();
        replay(mock);
        return mock;
    }

    private PeriodicSweep sweep(EnrolledProjects enrolled, Predicate<String> recovered,
            SweepStep... steps) {
        return new PeriodicSweep(enrolled, recovered, List.of(steps), clock, selfWatch, diskUse);
    }

    private String call(String tag, String projectId) {
        return tag + " PENDING_ENTRY_RECORDS " + projectId + " " + now;
    }

    private static void assertFinishedLogged(int swept, int skipped, int failed) {
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                INFO.PERIODIC_SWEEP_FINISHED.resolveIdentifierString());
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                "Periodic sweep finished: %d projects swept, %d skipped, %d failed".formatted(swept, skipped, failed));
    }

    @Test
    @DisplayName("the period is the heartbeat threshold times the multiple of self-watch.properties")
    void shouldDeriveThePeriodFromTheSelfWatchProperties() {
        var thresholdFromTheFile = Duration
                .ofSeconds(LimitProperties.read(RuntimeSelfWatch.LIMITS, RuntimeSelfWatch.THRESHOLD_KEY));
        var multipleFromTheFile = LimitProperties.read(RuntimeSelfWatch.LIMITS, RuntimeSelfWatch.MULTIPLE_KEY);

        assertAll(
                () -> assertEquals(RuntimeSelfWatch.THRESHOLD, Duration.ofSeconds(60),
                        "the heartbeat threshold must be 60 seconds"),
                () -> assertEquals(RuntimeSelfWatch.THRESHOLD, thresholdFromTheFile,
                        "the threshold must be the value of the properties file"),
                () -> assertEquals(60L, multipleFromTheFile, "the sweep multiple must be 60"),
                () -> assertEquals(
                        RuntimeSelfWatch.SWEEP_PERIOD, thresholdFromTheFile.multipliedBy(multipleFromTheFile),
                        "the period must be the threshold times the multiple"),
                () -> assertEquals(RuntimeSelfWatch.TICK, thresholdFromTheFile.dividedBy(2),
                        "the tick must be half the threshold"));
    }

    @Test
    @DisplayName("the steps of the sweep are the technical residue removals, and no step of fenced generations")
    void shouldRegisterOnlyResidueSteps() {
        // PM-ARCH-10 bullet 4: the periodic sweep removes technical residue and never work history. The steps are the
        // residue of a start, of the workspace stores, of the ended records, of the filesystem and of the audit
        // rotation; no step removes work history.
        var names = Arrays.stream(SweepStep.Name.values()).map(Enum::name).toList();

        assertEquals(List.of("PENDING_ENTRY_RECORDS", "WORKSPACE_ROWS", "ENDED_TASK_AND_JOB_RECORDS",
                        "FILESYSTEM_RESIDUE", "ROTATED_AUDIT_FILES", "RETIRED_LESSON_BODIES", "CLEANUP_CHECK",
                        "SHORT_DISK"), names, "every residue removal and both machine steps are listed");
    }

    @Test
    @DisplayName("a run passes the instant of the run to every step, in order, for every enrolled project")
    void shouldRunEveryStepForEveryProject() {
        var summary = sweep(() -> List.of(p1, p2), _ -> true,
                step(SweepStep.Name.PENDING_ENTRY_RECORDS, "first"),
                step(SweepStep.Name.PENDING_ENTRY_RECORDS, "second")).runOnce(now);

        assertAll(
                () -> assertEquals(List.of(call("first", p1), call("second", p1), call("first", p2),
                        call("second", p2)), calls, "every step must run for every project in order"),
                () -> assertEquals(new PeriodicSweep.Summary(2, 0, 0), summary, "both projects must be swept"),
                () -> assertFinishedLogged(2, 0, 0));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = SweepStep.Name.class, names = {"CLEANUP_CHECK", "SHORT_DISK"})
    @DisplayName("a machine-wide step runs once without enrolled projects")
    void machineStepRunsWithoutEnrolledProjects(SweepStep.Name name) {
        var cleanup = step(name, "cleanup");

        var summary = sweep(List::of, _ -> true, cleanup).runOnce(now);

        assertAll("the machine-wide cleanup check",
                () -> assertEquals(1, calls.size(), "the machine-wide step runs once"),
                () -> assertEquals("cleanup " + name + " machine " + now, calls.getFirst(),
                        "the step is invoked for the machine"),
                () -> assertEquals(new PeriodicSweep.Summary(0, 0, 0), summary, "no project is counted"));
    }

    @Test
    @DisplayName("each pass measures the machine store once through the port")
    void shouldMeasureTheMachineStoreOncePerPass() {
        MachineStoreSize size = createMock(MachineStoreSize.class);
        expect(size.measure()).andReturn(Optional.empty()).times(2);
        replay(size);
        var sweep = new PeriodicSweep(() -> List.of(p1, p2), _ -> true,
                List.of(step(SweepStep.Name.PENDING_ENTRY_RECORDS)), clock, selfWatch, size);

        sweep.runOnce(now);
        sweep.scheduledRun();

        verify(size);
    }

    @Test
    @DisplayName("a project whose recovery has not finished is skipped")
    void shouldSkipProjectNotRecovered() {
        var summary = sweep(() -> List.of(p1, p2), p1::equals, step(SweepStep.Name.PENDING_ENTRY_RECORDS))
                .runOnce(now);

        assertAll(
                () -> assertEquals(List.of(call("step", p1)), calls, "only the recovered project must be swept"),
                () -> assertEquals(new PeriodicSweep.Summary(1, 1, 0), summary,
                        "one project swept and one project skipped"),
                () -> assertFinishedLogged(1, 1, 0));
    }

    @Test
    @DisplayName("a failing step stops neither the other steps nor the other projects")
    void shouldGoOnAfterFailingStep() {
        var diskGone = Generators.letterStrings(3, 30).next();
        var failing = step(SweepStep.Name.PENDING_ENTRY_RECORDS, "failing", (projectId, _) -> {
            if (p1.equals(projectId)) {
                return new Outcome.Failed(reason);
            }
            if (p2.equals(projectId)) {
                throw new UncheckedIOException(diskGone, new IOException(diskGone));
            }
            return new Outcome.Done(Generators.letterStrings(3, 30).next());
        });

        var summary = sweep(() -> List.of(p1, p2, p3), _ -> true, failing,
                step(SweepStep.Name.PENDING_ENTRY_RECORDS, "second")).runOnce(now);

        assertAll(
                () -> assertEquals(6, calls.size(), "both steps must run for all three projects"),
                () -> assertEquals(new PeriodicSweep.Summary(1, 0, 2), summary,
                        "one project swept and two projects failed"),
                () -> assertEquals(2, warnings(WARN.PERIODIC_SWEEP_STEP_FAILED.resolveIdentifierString()),
                        "each failed step must be logged by its record"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        "Periodic sweep of project '" + p1 + "' failed in step 'PENDING_ENTRY_RECORDS': " + reason),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        "Periodic sweep of project '" + p2 + "' failed in step 'PENDING_ENTRY_RECORDS': the step threw"),
                () -> assertFinishedLogged(1, 0, 2));
    }

    @Test
    @DisplayName("a step throwing an unchecked exception is failed, and the following steps and projects still run")
    void shouldGoOnAfterUncheckedStepFailure() {
        var throwing = step(SweepStep.Name.PENDING_ENTRY_RECORDS, "throwing", (projectId, _) -> {
            if (p1.equals(projectId)) {
                throw new IllegalStateException(reason);
            }
            return new Outcome.Done(Generators.letterStrings(3, 30).next());
        });

        var summary = sweep(() -> List.of(p1, p2), _ -> true, throwing,
                step(SweepStep.Name.PENDING_ENTRY_RECORDS, "second")).runOnce(now);

        assertAll(
                () -> assertEquals(List.of(call("throwing", p1), call("second", p1), call("throwing", p2),
                        call("second", p2)), calls, "the steps after the throwing one must still run"),
                () -> assertEquals(new PeriodicSweep.Summary(1, 0, 1), summary,
                        "one project swept and one project failed"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.PERIODIC_SWEEP_STEP_FAILED.resolveIdentifierString()),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        "Periodic sweep of project '" + p1 + "' failed in step 'PENDING_ENTRY_RECORDS': the step threw "
                                + "java.lang.IllegalStateException: " + reason));
    }

    private static int warnings(String text) {
        return TestLoggerFactory.getTestHandler().resolveLogMessagesContaining(TestLogLevel.WARN, text).size();
    }

    @Test
    @DisplayName("a run whose steps outlast the threshold refreshes the heartbeat between its projects")
    void shouldRefreshTheHeartbeatBetweenProjectsOfALongRun() {
        var longStep = step(SweepStep.Name.PENDING_ENTRY_RECORDS, "long", (projectId, _) -> {
            if (p1.equals(projectId)) {
                advanceOnePeriod();
            }
            return new Outcome.Done(Generators.letterStrings(3, 30).next());
        });
        var sweep = sweep(() -> List.of(p1, p2), _ -> true, longStep);
        selfWatch.heartbeat(HeartbeatName.PERIODIC_SWEEP);
        sweep.start(executor);

        var lateBeforeTheRun = selfWatch.late();
        sweep.scheduledRun();
        var lateAfterTheRun = selfWatch.late();

        assertAll(
                () -> assertEquals(2, calls.size(), "the step must run for both projects"),
                () -> assertEquals(List.of(), lateBeforeTheRun, "the heartbeat must be fresh before the run"),
                () -> assertEquals(List.of(), lateAfterTheRun,
                        "the run must refresh the heartbeat between the projects"));
    }

    @Test
    @DisplayName("a run keeps its heartbeat fresh at the project boundary and at each step boundary")
    void shouldRefreshTheHeartbeatAtBothBoundariesOfAScheduledRun() {
        var lateAfterTheSkippedProject = new AtomicReference<List<RuntimeSelfWatch.LateHeartbeat>>();
        Predicate<String> recovered = projectId -> {
            if (p1.equals(projectId)) {
                advanceOnePeriod();
                return false;
            }
            lateAfterTheSkippedProject.set(selfWatch.late());
            return true;
        };
        var first = step(SweepStep.Name.PENDING_ENTRY_RECORDS, "first", (projectId, _) -> {
            if (p2.equals(projectId)) {
                advanceOnePeriod();
            }
            return new Outcome.Done(Generators.letterStrings(3, 30).next());
        });
        var lateBeforeTheSecondStep = new AtomicReference<List<RuntimeSelfWatch.LateHeartbeat>>();
        var second = step(SweepStep.Name.PENDING_ENTRY_RECORDS, "second", (projectId, _) -> {
            if (p2.equals(projectId)) {
                lateBeforeTheSecondStep.set(selfWatch.late());
            }
            return new Outcome.Done(Generators.letterStrings(3, 30).next());
        });
        var sweep = sweep(() -> List.of(p1, p2), recovered, first, second);
        selfWatch.heartbeat(HeartbeatName.PERIODIC_SWEEP);
        sweep.start(executor);

        sweep.scheduledRun();

        assertAll(
                () -> assertEquals(List.of(), lateAfterTheSkippedProject.get(),
                        "the project-level touch must refresh the heartbeat"),
                () -> assertEquals(List.of(), lateBeforeTheSecondStep.get(),
                        "the step-level touch must refresh the heartbeat"));
    }

    @Nested
    @DisplayName("schedule")
    class Schedule {

        @Test
        @DisplayName("a scheduled run whose enrolled projects throw is logged, and the next scheduled run still sweeps")
        void shouldKeepScheduleAfterThrowingProjectIds() {
            var first = new AtomicBoolean(true);
            EnrolledProjects flaky = () -> {
                if (first.getAndSet(false)) {
                    throw new IllegalStateException(reason);
                }
                return List.of(p1);
            };
            var sweep = sweep(flaky, _ -> true, step(SweepStep.Name.PENDING_ENTRY_RECORDS));
            sweep.start(executor);
            advanceOnePeriod();

            assertDoesNotThrow(executor.command::run, "a failing scheduled run must not throw");
            executor.command.run();

            assertAll(
                    () -> assertEquals(List.of(call("step", p1)), calls, "the next scheduled run must still sweep"),
                    () -> assertFalse(executor.future.isDone(), "the schedule must stay alive after a failure"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.ERROR,
                            ERROR.PERIODIC_SWEEP_RUN_FAILED.resolveIdentifierString()),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.ERROR,
                            "Periodic sweep run failed, the next run takes place at the next tick once the period has "
                                    + "passed: "
                                    + "java.lang.IllegalStateException: " + reason));
        }

        @Test
        @DisplayName("a scheduled run whose recovered predicate throws is logged, and the next scheduled run still sweeps")
        void shouldKeepScheduleAfterThrowingPredicate() {
            var first = new AtomicBoolean(true);
            Predicate<String> flaky = _ -> {
                if (first.getAndSet(false)) {
                    throw new IllegalStateException(reason);
                }
                return true;
            };
            var sweep = sweep(() -> List.of(p1), flaky, step(SweepStep.Name.PENDING_ENTRY_RECORDS));
            sweep.start(executor);
            advanceOnePeriod();

            assertDoesNotThrow(executor.command::run, "a failing scheduled run must not throw");
            executor.command.run();

            assertAll(
                    () -> assertEquals(List.of(call("step", p1)), calls, "the next scheduled run must still sweep"),
                    () -> assertFalse(executor.future.isDone(), "the schedule must stay alive after a failure"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.ERROR,
                            ERROR.PERIODIC_SWEEP_RUN_FAILED.resolveIdentifierString()),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.ERROR,
                            "java.lang.IllegalStateException: " + reason));
        }

        @ParameterizedTest
        @MethodSource("namedRuntimeExceptions")
        @DisplayName("a scheduled run logs each named runtime exception and keeps the schedule alive")
        void shouldContainTheThreeNamedRuntimeExceptions(RuntimeException failure) {
            var sweep = sweep(() -> List.of(p1), _ -> {
                throw failure;
            }, step(SweepStep.Name.PENDING_ENTRY_RECORDS));
            sweep.start(executor);
            advanceOnePeriod();

            assertDoesNotThrow(executor.command::run, "a named failure must not end the schedule");

            assertAll(
                    () -> assertEquals(List.of(), calls, "the failing predicate must have run no step"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.ERROR,
                            ERROR.PERIODIC_SWEEP_RUN_FAILED.resolveIdentifierString()),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.ERROR,
                            failure.getMessage()));
        }

        @Test
        @DisplayName("a scheduled run lets an unnamed runtime exception escape and suppresses the task")
        void shouldLetAnUnnamedRuntimeExceptionEscape() {
            var failure = new ClassCastException(Generators.letterStrings(3, 30).next());
            var sweep = sweep(() -> List.of(p1), _ -> {
                throw failure;
            }, step(SweepStep.Name.PENDING_ENTRY_RECORDS));
            sweep.start(executor);
            advanceOnePeriod();

            var escaped = assertThrows(ClassCastException.class, executor.command::run,
                    "the unnamed exception must escape the run");

            assertAll(
                    () -> assertEquals(failure, escaped, "the escaping exception is the one thrown"),
                    () -> assertEquals(List.of(), calls, "no step must run for a failing predicate"));
        }

        /** @return the three runtime exceptions a scheduled run contains, each typed as {@link RuntimeException} */
        private static Stream<RuntimeException> namedRuntimeExceptions() {
            var reason = Generators.letterStrings(3, 30).next();
            return Stream.of(new IllegalStateException(reason), new IllegalArgumentException(reason),
                    new UncheckedIOException(reason, new IOException(reason)));
        }

        @Test
        @DisplayName("the schedule fires at the tick, stamps the heartbeat, and runs the steps once per period")
        void shouldTickAndRunOncePerPeriod() {
            var sweep = sweep(() -> List.of(p1), _ -> true, step(SweepStep.Name.PENDING_ENTRY_RECORDS));
            var heartbeat = selfWatch.heartbeat(HeartbeatName.PERIODIC_SWEEP);

            sweep.start(executor);
            var firstDelay = executor.initialDelay;
            var tick = executor.period;
            executor.tick.run();
            var callsAfterTheFirstTick = calls.size();
            var stampsAfterTheFirstTick = heartbeat.stamps();
            advanceOnePeriod();
            executor.tick.run();
            var callsAfterTheFirstRun = List.copyOf(calls);
            var stampsAfterTheFirstRun = heartbeat.stamps();
            executor.tick.run();
            var callsAfterAnUnadvancedTick = calls.size();
            advanceOnePeriod();
            executor.tick.run();
            var callsAfterTheSecondRun = calls.size();
            advanceOnePeriod();
            var lateBeforeTheStop = selfWatch.late();
            sweep.stop();
            var lateAfterTheStop = selfWatch.late();

            assertAll(
                    () -> assertEquals(RuntimeSelfWatch.TICK.toMillis(), firstDelay,
                            "the first tick must be one tick after the start"),
                    () -> assertEquals(RuntimeSelfWatch.TICK.toMillis(), tick,
                            "the schedule must tick at half the threshold"),
                    () -> assertEquals(TimeUnit.MILLISECONDS, executor.unit,
                            "the schedule must count milliseconds"),
                    () -> assertEquals(0, callsAfterTheFirstTick,
                            "the steps must not run before the period passed"),
                    () -> assertEquals(1, stampsAfterTheFirstTick,
                            "the first tick must stamp the sweep heartbeat"),
                    () -> assertEquals(List.of(call("step", p1)), callsAfterTheFirstRun,
                            "the first run must run its one step for the one project"),
                    () -> assertEquals(2, stampsAfterTheFirstRun,
                            "every tick must stamp, the boundary refresh must not"),
                    () -> assertEquals(1, callsAfterAnUnadvancedTick,
                            "a tick without advancing a period must not run again"),
                    () -> assertEquals(2, callsAfterTheSecondRun,
                            "a tick after one more period must run again"),
                    () -> assertEquals(1, lateBeforeTheStop.size(),
                            "the untended sweep heartbeat must be reported late"),
                    () -> assertEquals(List.of(), lateAfterTheStop,
                            "a stopped sweep must report no late heartbeat"));
            assertEquals(2, TestLoggerFactory.getTestHandler()
                            .resolveLogMessagesContaining(TestLogLevel.INFO,
                                    INFO.PERIODIC_SWEEP_FINISHED.resolveIdentifierString()).size(),
                    "each completed run must log its counts");
        }

        @Test
        @DisplayName("a sweep built without the registry ticks without a null pointer and stamps nothing")
        void shouldTickWithoutARegistry() {
            var sweep = new PeriodicSweep(() -> List.of(p1), _ -> true,
                    List.of(step(SweepStep.Name.PENDING_ENTRY_RECORDS)), clock, diskUse);
            sweep.start(executor);

            assertDoesNotThrow(executor.tick::run, "a registry-less tick must not throw");
            var summary = sweep.runOnce(now);

            assertAll(
                    () -> assertEquals(new PeriodicSweep.Summary(1, 0, 0), summary,
                            "the registry-less run must sweep its project"),
                    () -> assertEquals(List.of(call("step", p1)), calls,
                            "the step must run without a heartbeat to stamp"));
        }

        @Test
        @DisplayName("stop cancels the schedule; a second start is refused, a stop without start does nothing")
        void shouldStopSchedule() {
            var sweep = sweep(EnrolledProjects.NONE, _ -> true);
            sweep.stop();

            sweep.start(executor);
            sweep.stop();

            assertAll(
                    () -> assertTrue(executor.future.isCancelled(), "stop must cancel the scheduled runs"),
                    () -> assertThrows(IllegalStateException.class, () -> sweep.start(executor),
                            "a second start must be refused"));
        }
    }

    @Nested
    @DisplayName("with the per-project recovery")
    class WithRecovery {

        @Test
        @DisplayName("a project counts as recovered only once its recovery finished without a failure")
        void shouldTakeUpRecoveredProjectsOnly() {
            var verified = Generators.letterStrings(3, 30).next();
            RecoveryStep recoveryStep = createMock(RecoveryStep.class);
            expect(recoveryStep.name()).andReturn(RecoveryStep.Name.ENROLMENT_INTEGRITY).anyTimes();
            expect(recoveryStep.run(anyObject(String.class))).andAnswer(() -> p2.equals(getCurrentArguments()[0])
                    ? new Outcome.Failed(reason)
                    : new Outcome.Done(verified)).anyTimes();
            replay(recoveryStep);
            var recovery = new ProjectRecovery(() -> List.of(p1, p2),
                    RecoveryStepFixtures.completeSteps(recoveryStep), Runnable::run);
            var sweep = sweep(() -> List.of(p1, p2), recovery::isRecovered,
                    step(SweepStep.Name.PENDING_ENTRY_RECORDS));

            var beforeRecovery = sweep.runOnce(now);
            recovery.startBackgroundPass();
            var afterRecovery = sweep.runOnce(now);

            assertAll(
                    () -> assertEquals(new PeriodicSweep.Summary(0, 2, 0), beforeRecovery,
                            "both projects are skipped before the recovery"),
                    () -> assertEquals(new PeriodicSweep.Summary(1, 1, 0), afterRecovery,
                            "the failed project is still skipped afterwards"),
                    () -> assertFalse(recovery.isRecovered(p2), "a failed recovery is not recovered"));
        }
    }
}
