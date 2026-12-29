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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.tools.concurrent.Ticker;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.RecordComponent;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.config.LimitProperties;
import de.planmarshall.core.id.CommandId;
import de.planmarshall.core.id.CorrelationId;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.ProgressAwakeClock;
import de.planmarshall.core.store.AuditRecord;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatus.CallFrame;
import de.planmarshall.core.store.WorkflowStatus.JobEntry;
import de.planmarshall.core.store.WorkflowStatus.PendingCondition;
import de.planmarshall.core.store.WorkflowStatus.TaskEntry;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.start.StalledScopeDetector.Activity;
import de.planmarshall.runtime.start.StalledScopeDetector.Cause;
import de.planmarshall.runtime.start.StalledScopeDetector.EndedStall;
import de.planmarshall.runtime.start.StalledScopeDetector.OperatorPort;
import de.planmarshall.runtime.start.StalledScopeDetector.StalledHold;
import de.planmarshall.runtime.start.StalledScopeDetector.View;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The stalled-scope detection (PM-ARCH-8; Runtime Lifecycle Specification, Stalled Plans; Timeouts Specification,
 * Stalled Threshold): a plan or epic with no transition and no task progress for the stalled threshold, awaiting no
 * event, is held {@code stalled} with the cause {@code no_progress} and the idle span.
 * <p>
 * The detection is derived on read and kept nowhere: the stored status gains no member, the one
 * {@code plan_stalled} record of an episode carries the stall, and a hold that clears by itself announces the report
 * {@code plan.hold_released}. The runtime module holds no model-facing representation yet; the stored status is the
 * only persisted representation the runtime serves, and it stays untouched (PM-ARCH-8, Hypermedia Format
 * Specification, Model-Facing Minimality).
 * <p>
 * The threshold boundary, the record name, its detail keys, the cause and the report are the specified contract; the
 * project, the scope ids, the instant of the last progress, the idle spans past the threshold and the failure
 * messages are generated.
 * <p>
 * The rows of {@code awaitedEvents} and {@code instanceVersions} fix their {@code updatedAt} to 2020-01-01 instead of
 * deriving it from {@code lastProgress}: an instant before any drawn progress keeps every row idle whatever the seed, so
 * no row turns on the threshold — {@code awaitedEvents} then decides by its awaited, held, ended or stored-pause
 * predicate, and
 * {@code instanceVersions} by the version it carries. The detector reads that instant only as the anchor of the idle
 * span — the absolute date never matters, only its distance from the read's {@code now} — so a relative instant would let
 * a row fall below the threshold without changing what either row asserts.
 */
@EnableGeneratorController
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@DisplayName("Stalled scope detector")
class StalledScopeDetectorTest {

    /** The specified stalled threshold in seconds; the boundary cases of the idle span are counted from it. */
    private static final long THRESHOLD = 600;
    private Instant lastProgress;
    private String project;
    private String planId;
    private String epicId;
    /** Fixture: the state a plan rests in; any state that awaits no event serves. */
    private static final String STATE = "execute.review";

    private final List<AuditEvent> records = new ArrayList<>();
    private final List<Hold> opened = new ArrayList<>();
    private final List<EndedStall> released = new ArrayList<>();
    private final List<String> reports = new ArrayList<>();
    private String failure;
    private boolean failNextRelease;
    private Runnable onReleased = () -> {
    };
    private final AtomicLong awake = new AtomicLong();
    private final AtomicLong sleep = new AtomicLong();
    private final AtomicReference<Instant> wall = new AtomicReference<>();

    @BeforeEach
    void draw() {
        records.clear();
        opened.clear();
        released.clear();
        reports.clear();
        awake.set(0L);
        sleep.set(0L);
        lastProgress = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 2_000_000_000L).next());
        project = RuntimeGenerators.projectIds().next();
        planId = RuntimeGenerators.planIds().next();
        epicId = "epic-" + CoreGenerators.lowerCaseWords(3, 12).next();
        failure = Generators.letterStrings(3, 40).next();
        failNextRelease = false;
        onReleased = () -> {
        };
        wall.set(lastProgress);
    }

    /** @return a generated id with the given prefix and 16 hexadecimal digits */
    private static String hexId(String prefix) {
        return prefix + Generators.strings("0123456789abcdef", 16, 16).next();
    }

    /** @return a generated idle span of at least the threshold, in seconds */
    private static long overThreshold() {
        return THRESHOLD + Generators.longs(0, 3_600).next();
    }

    /** @return a generated span of at least one second */
    private static long span() {
        return Generators.longs(1, 3_600).next();
    }

    private Detector detector() {
        return new Detector(records::add, port());
    }

    private OperatorPort port() {
        return new OperatorPort() {

            @Override
            public void holdOpened(Hold hold) {
                opened.add(hold);
            }

            @Override
            public void holdReleased(EndedStall ended, String report) {
                if (failNextRelease) {
                    failNextRelease = false;
                    throw new IllegalStateException("the operator port is down");
                }
                onReleased.run();
                released.add(ended);
                reports.add(report);
            }
        };
    }

    private SleepSpanObserver observer() {
        Ticker awakeTicker = createMock(Ticker.class);
        expect(awakeTicker.read()).andAnswer(awake::get).anyTimes();
        replay(awakeTicker);
        Ticker sleepTicker = createMock(Ticker.class);
        expect(sleepTicker.read()).andAnswer(sleep::get).anyTimes();
        replay(sleepTicker);
        return new SleepSpanObserver(awakeTicker, sleepTicker, SleepSpanObserver.THRESHOLD, wall::get);
    }

    /** @return the reading of an instant on the awake clock */
    private static long nanos(Instant instant) {
        return instant.getEpochSecond() * 1_000_000_000L + instant.getNano();
    }

    /**
     * The detector of a test. Its {@code detect} advances the awake clock to the read's instant, so the test's
     * synthetic wall clock and the awake clock advance together; a test that simulates a sleep or a wall-clock jump
     * passes the awake reading itself.
     */
    private final class Detector {

        private final StalledScopeDetector delegate;

        Detector(AuditSink sink, OperatorPort port) {
            this(sink, port, observer(), new ProgressAwakeStamps());
        }

        Detector(AuditSink sink, OperatorPort port, SleepSpanObserver observer, ProgressAwakeClock progress) {
            delegate = new StalledScopeDetector(sink, port, observer, progress);
        }

        Activity detect(View view, Instant now) {
            return detect(view, now, now == null ? 0L : nanos(now));
        }

        Activity detect(View view, Instant now, long awakeNanos) {
            awake.set(awakeNanos);
            if (now != null) {
                wall.set(now);
            }
            return delegate.detect(view, now);
        }
    }

    /** @return the status of a plan that rests in a state and made no progress since {@link #lastProgress} */
    private WorkflowStatus.WorkflowStatusBuilder plan() {
        return planAt(planId, lastProgress);
    }

    private WorkflowStatus.WorkflowStatusBuilder planAt(String scopeId, Instant at) {
        return statusAt(JournalScopeType.PLAN, scopeId, at);
    }

    private WorkflowStatus.WorkflowStatusBuilder epic() {
        return epicAt(epicId, lastProgress);
    }

    private WorkflowStatus.WorkflowStatusBuilder epicAt(String scopeId, Instant at) {
        return statusAt(JournalScopeType.EPIC, scopeId, at);
    }

    private static WorkflowStatus.WorkflowStatusBuilder statusAt(JournalScopeType scopeType, String scopeId,
            Instant at) {
        // Fixture: the phase of the state the scope rests in
        return WorkflowStatus.builder()
                .scopeType(scopeType)
                .scopeId(scopeId)
                .phase("phase-5-execute")
                .state(STATE)
                .callStack(List.of())
                .policyCounters(Map.of())
                .waiverRequests(List.of())
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .createdAt(at)
                .phaseEnteredAt(at)
                .updatedAt(at)
                .retained(Map.of());
    }

    /** @return the pause record of an act that reached its point at the given instant */
    private static PlanPauseRecord pausedAt(Instant at) {
        return PlanPauseRecord.builder()
                .point(PlanPauseRecord.AFTER_TASK)
                .requestedAt(at)
                .reachedAt(at)
                .channel(PlanPauseRecord.CLI)
                .build();
    }

    /** @return a call frame whose call-site state id is the given one; the other members are generated fixture data */
    private CallFrame frame(String callSite) {
        return frameAt(callSite, lastProgress);
    }

    private static CallFrame frameAt(String callSite, Instant at) {
        return new CallFrame(RuntimeGenerators.words().next(), callSite, RuntimeGenerators.words().next(),
                RuntimeGenerators.words().next(), Map.of(), Map.of(),
                new CommandId("cmd-" + Generators.strings("0123456789abcdef", 16, 16).next()),
                new CorrelationId("cor-" + Generators.strings("0123456789abcdef", 16, 16).next()),
                at);
    }

    Stream<Arguments> idleSpans() {
        return Stream.of(
                Arguments.of(-1L, false),
                Arguments.of(0L, false),
                Arguments.of(THRESHOLD - 1, false),
                Arguments.of(THRESHOLD, true),
                Arguments.of(THRESHOLD + 1, true),
                Arguments.of(THRESHOLD + 1 + span(), true));
    }

    @ParameterizedTest(name = "{0} seconds idle")
    @MethodSource("idleSpans")
    @DisplayName("a scope is held stalled at the threshold and past it, never one second below it (the boundary cases)")
    void shouldHoldFromTheThresholdOn(long idleSeconds, boolean stalled) {
        var activity = detector().detect(View.of(project, plan().build()), lastProgress.plusSeconds(idleSeconds));

        assertAll(
                () -> assertEquals(stalled, activity.hold() != null, "the hold must follow the threshold"),
                () -> assertEquals(stalled ? 1 : 0, activity.needsOperator(),
                        "a stall must need the operator once"));
        if (stalled) {
            var hold = activity.hold();
            assertAll(
                    () -> assertEquals(THRESHOLD, StalledScopeDetector.THRESHOLD.toSeconds(),
                            "the threshold must be 600 seconds"),
                    () -> assertEquals("stalled", StalledHold.KIND, "the hold kind must be stalled"),
                    () -> assertEquals(Cause.NO_PROGRESS, hold.cause(), "the cause must be no progress"),
                    () -> assertEquals("no_progress", hold.cause().wireName(), "the wire name must be no_progress"),
                    () -> assertEquals(AuditRecord.Scope.PLAN, hold.scopeType(), "the hold must name the plan scope"),
                    () -> assertEquals(planId, hold.scopeId(), "the hold must name the plan id"),
                    () -> assertEquals(STATE, hold.state(), "the hold must name the resting state"),
                    () -> assertEquals(lastProgress, hold.idleSince(), "the hold must name the last progress"),
                    () -> assertEquals(idleSeconds, hold.idleSeconds(), "the hold must carry the idle span"));
            assertEquals(1, records.size(), "a stall must record one plan_stalled record");
        } else {
            assertEquals(List.of(), records, "no record must be appended below the threshold");
        }
    }

    Stream<Arguments> awaitedEvents() {
        var localPlan = RuntimeGenerators.planIds().next();
        var localAt = Instant.parse("2020-01-01T00:00:00Z");
        var jobId = hexId("b-");
        var taskId = hexId("qt-");
        // Contract literals: the declared job kind and task role, the job and task states, the pending condition kind
        // and the ended phases and states
        var kind = "build";
        var role = "reviewer";
        return Stream.of(
                Arguments.of("an active job", planAt(localPlan, localAt).activeJobs(Map.of(kind,
                                new JobEntry(jobId, kind, "running", localAt))).build(),
                        false, false, false),
                Arguments.of("an active job binding", planAt(localPlan, localAt).activeJob(
                                new WorkflowStatus.ActiveJob(STATE, jobId)).build(),
                        false, false, false),
                Arguments.of("a CI or review wait", planAt(localPlan, localAt).build(), false, false, true),
                Arguments.of("a queued task", planAt(localPlan, localAt).activeTasks(Map.of(role,
                                new TaskEntry(taskId, role, "queued", null, null))).build(), false,
                        false, false),
                Arguments.of("a leased task", planAt(localPlan, localAt).activeTasks(Map.of(role,
                                new TaskEntry(taskId, role, "leased", null, null))).build(), false,
                        false, false),
                Arguments.of("a pending condition", planAt(localPlan, localAt).pendingCondition(
                                new PendingCondition("job_incomplete", 0, List.of(), "{}", localAt)).build(), false,
                        false, false),
                Arguments.of("an operator wait", planAt(localPlan, localAt).build(), true, false, false),
                Arguments.of("a pause", planAt(localPlan, localAt).pause(pausedAt(localAt)).build(),
                        false, false, false),
                Arguments.of("another hold", planAt(localPlan, localAt).build(), false, true, false),
                Arguments.of("a workspace scope",
                        statusAt(JournalScopeType.WORKSPACE, null, localAt).build(),
                        false, false, false),
                Arguments.of("an ended plan", planAt(localPlan, localAt).phase("completed").state("completed").build(),
                        false, false, false),
                Arguments.of("an aborted plan", planAt(localPlan, localAt).phase("aborted").state("plan.aborted").build(),
                        false, false, false));
    }

    @ParameterizedTest(name = "not stalled: {0}")
    @MethodSource("awaitedEvents")
    @DisplayName("a scope that awaits an event, waits, is paused, is held, or ended is never stalled, however idle")
    void shouldNotHoldScopeAwaitingAnEvent(String ignored, WorkflowStatus status, boolean operatorWait,
            boolean otherHold, boolean awaitsExternalEvent) {
        var activity = detector().detect(new View(project, status, operatorWait, otherHold, awaitsExternalEvent),
                lastProgress.plusSeconds(overThreshold()));

        assertAll(
                () -> assertNull(activity.hold(), "a scope awaiting an event must not be held"),
                () -> assertEquals(0, activity.needsOperator(), "a scope awaiting an event needs no operator"),
                () -> assertEquals(List.of(), records, "no plan_stalled record must be appended"),
                () -> assertEquals(List.of(), released, "no hold must be released"));
    }

    @Test
    @DisplayName("an epic is stalled by the same definition, and names its scope type")
    void shouldHoldAnEpic() {
        var activity = detector().detect(View.of(project, epic().build()), lastProgress.plusSeconds(overThreshold()));

        assertEquals(AuditRecord.Scope.EPIC, activity.hold().scopeType(),
                "the hold of an epic must name the epic scope");
    }

    Stream<Arguments> callStacks() {
        var localAt = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 2_000_000_000L).next());
        return IntStream.of(0, 1, WorkflowStatus.MAX_CALL_DEPTH).mapToObj(depth -> {
            var frames = IntStream.range(0, depth).mapToObj(index -> frameAt("state-" + index, localAt)).toList();
            return Arguments.of(depth, frames, frames.stream().map(CallFrame::callerStateId).toList());
        });
    }

    @ParameterizedTest(name = "{0} frames")
    @MethodSource("callStacks")
    @DisplayName("a stalled plan carries the call-site state ids of its call stack, from the root frame outward")
    void shouldCarryTheCallPath(int depth, List<CallFrame> frames, List<String> expected) {
        var activity = detector().detect(View.of(project, plan().callStack(frames).build()),
                lastProgress.plusSeconds(overThreshold()));

        var hold = activity.hold();
        assertNotNull(hold, "the plan with a call stack must be held");
        assertAll(
                () -> assertEquals(expected, hold.callPath(), "the hold must carry the call path"),
                () -> assertEquals(depth, hold.callPath().size(), "one id must stand for each frame"));
    }

    @Test
    @DisplayName("a stalled epic at the root frame carries the empty call path")
    void shouldCarryNoCallPathForAnEpic() {
        var activity = detector().detect(View.of(project, epic().build()), lastProgress.plusSeconds(overThreshold()));

        var hold = activity.hold();
        assertNotNull(hold, "the epic must be held");
        assertEquals(List.of(), hold.callPath(), "an epic at the root frame carries the empty path");
    }

    @Test
    @DisplayName("the record of a plan in a sub-workflow carries its call path and its instance version")
    void shouldRecordThePosition() {
        var version = Generators.integers(1, 100).next();
        var callSite = RuntimeGenerators.words().next();
        var status = plan().callStack(List.of(frame(callSite))).instanceVersion(version).build();

        detector().detect(View.of(project, status), lastProgress.plusSeconds(overThreshold()));

        var details = records.getFirst().details();
        assertAll(
                () -> assertEquals(List.of(callSite), details.get("call_path"),
                        "the record must carry the call path"),
                () -> assertEquals(version, details.get("instance_version"),
                        "the record must carry the instance version"));
    }

    @Test
    @DisplayName("the hold keeps its own unmodifiable copy of the call path")
    void shouldCopyTheCallPath() {
        var callSite = RuntimeGenerators.words().next();
        var deeperCallSite = RuntimeGenerators.words().next();
        var callPath = new ArrayList<>(List.of(callSite));

        var hold = StalledHold.builder()
                .scopeType(AuditRecord.Scope.PLAN)
                .scopeId(planId)
                .state(STATE)
                .cause(Cause.NO_PROGRESS)
                .idleSince(lastProgress)
                .idleSeconds(overThreshold())
                .callPath(callPath)
                .build();
        callPath.add(deeperCallSite);
        var copied = hold.callPath();

        assertAll(
                () -> assertEquals(List.of(callSite), copied,
                        "the hold must keep its own copy"),
                () -> assertThrows(UnsupportedOperationException.class, () -> copied.add("x"),
                        "the copied call path must be unmodifiable"));
    }

    @Test
    @DisplayName("the awaited kinds are the four objects the hold record names")
    void awaitedKindsAreTheClosedSet() {
        var kinds = Stream.of(Awaited.Kind.values()).map(Awaited.Kind::wireName).toList();

        assertEquals(List.of("job", "task", "wait", "lease"), kinds, "the awaited kinds must be the four");
    }

    Stream<Arguments> instanceVersions() {
        var version = Generators.integers(1, 100).next();
        var localPlan = RuntimeGenerators.planIds().next();
        var localEpic = "epic-" + CoreGenerators.lowerCaseWords(3, 12).next();
        var localAt = Instant.parse("2020-01-01T00:00:00Z");
        return Stream.of(
                Arguments.of(planAt(localPlan, localAt).instanceVersion(version).build(), version),
                Arguments.of(planAt(localPlan, localAt).build(), null),
                Arguments.of(epicAt(localEpic, localAt).build(), null));
    }

    @ParameterizedTest(name = "version {1}")
    @MethodSource("instanceVersions")
    @DisplayName("a plan carries its instance version, a plan without one and an epic carry none")
    void shouldCarryTheInstanceVersion(WorkflowStatus status, Integer expected) {
        var activity = detector().detect(View.of(project, status), lastProgress.plusSeconds(overThreshold()));

        var hold = activity.hold();
        assertNotNull(hold, "the scope must be held");
        assertEquals(expected, hold.instanceVersion(), "the hold must carry the version the status has");
    }

    @Test
    @DisplayName("a stalled hold carries no awaited and no correlation ids")
    void shouldCarryNoAwaitedAndNoCorrelationIds() {
        var detector = detector();
        var idle = overThreshold();

        detector.detect(View.of(project, plan().build()), lastProgress.plusSeconds(idle));
        detector.detect(View.of(project, epic().build()), lastProgress.plusSeconds(idle + span()));

        var holds = List.copyOf(opened);
        assertAll(
                () -> assertEquals(2, holds.size(), "both stalled scopes must announce their hold"),
                () -> assertTrue(holds.stream().allMatch(hold -> hold.awaited() == null),
                        "no stalled hold must carry an awaited"),
                () -> assertTrue(holds.stream().allMatch(hold -> hold.correlationIds() == null),
                        "no stalled hold must carry correlation ids"));
    }

    /*
     * The first half is a guard against a future episode key rather than a scenario the engine can produce today: the
     * engine writes the call stack and `updatedAt` — the episode key — together at the end of a step, in
     * `WorkflowEngine#finish()`, so the key moves whenever the clock returns a new instant. Two steps that read the same
     * instant would leave the key unchanged while the path moved; the comment does not claim the clock excludes that,
     * and the second half is a real new episode.
     */
    @Test
    @DisplayName("a changed call path appends nothing in one episode, a new episode appends one record")
    void shouldKeepOneRecordPerEpisodeAcrossCallPaths() {
        var detector = detector();
        var idle = overThreshold();
        var callSite = RuntimeGenerators.words().next();
        var deeperCallSite = RuntimeGenerators.words().next();
        var first = plan().callStack(List.of(frame(callSite))).build();
        var deeper = plan().callStack(List.of(frame(callSite), frame(deeperCallSite))).build();

        detector.detect(View.of(project, first), lastProgress.plusSeconds(idle));
        detector.detect(View.of(project, deeper), lastProgress.plusSeconds(idle + span()));

        assertEquals(1, records.size(), "one episode must append one record across call paths");

        var progressAt = lastProgress.plusSeconds(idle + 2 * span());
        var progressed = deeper.toBuilder().updatedAt(progressAt).build();
        detector.detect(View.of(project, progressed), progressAt.plusSeconds(idle));

        assertAll(
                () -> assertEquals(2, records.size(), "the new episode must append its own record"),
                () -> assertEquals(2, opened.size(), "each episode must announce its hold once"),
                () -> assertEquals(1, released.size(), "the ended episode must be released once"));
    }

    @Test
    @DisplayName("the record of an episode is one plan_stalled transition with the warning, the cause and the span")
    void shouldRecordTheStall() {
        var idle = overThreshold();

        detector().detect(View.of(project, plan().build()), lastProgress.plusSeconds(idle));

        var stalled = records.getFirst();
        assertAll(
                () -> assertEquals(1, records.size(), "the episode must append one record"),
                () -> assertEquals("plan_stalled", stalled.event(), "the record must be named plan_stalled"),
                () -> assertEquals(AuditEvent.PLAN_STALLED, stalled.event(), "the record must be the PLAN_STALLED one"),
                () -> assertEquals("transition", stalled.category(), "the record must be a transition"),
                () -> assertEquals("warning", stalled.outcome(), "the record must carry the warning outcome"),
                // Contract literals: the detail keys and values of plan_stalled
                () -> assertEquals(Map.of("scope_type", "plan", "scope_id", planId, "state", STATE,
                                "cause", "no_progress", "idle_since", lastProgress.toString(), "idle_seconds", idle),
                        stalled.details(), "the record must carry the cause and the span"));
    }

    @Test
    @DisplayName("two scopes of one project, and the same plan id of another project, keep their own episodes")
    void shouldKeepEpisodesPerScope() {
        var detector = detector();
        var idle = overThreshold();

        detector.detect(View.of(project, plan().build()), lastProgress.plusSeconds(idle));
        detector.detect(View.of(project, epic().build()), lastProgress.plusSeconds(idle + span()));
        detector.detect(View.of("other-" + CoreGenerators.lowerCaseWords(3, 12).next(), plan().build()),
                lastProgress.plusSeconds(idle + 2 * span()));

        assertEquals(3, records.size(), "each scope must keep its own episode");
    }

    @Test
    @DisplayName("a progress no read observed ends the episode and starts a new one")
    void shouldStartANewEpisodeAfterUnobservedProgress() {
        var detector = detector();
        var firstRead = overThreshold();
        detector.detect(View.of(project, plan().build()), lastProgress.plusSeconds(firstRead));
        var progressAt = lastProgress.plusSeconds(firstRead + span());
        var idle = overThreshold();

        var progressed = plan().updatedAt(progressAt).build();
        var activity = detector.detect(View.of(project, progressed), progressAt.plusSeconds(idle));

        assertAll(
                () -> assertEquals(2, records.size(), "the new episode must append its own record"),
                () -> assertEquals(1, released.size(), "the old episode must be released"),
                () -> assertEquals(lastProgress, released.getFirst().hold().since(),
                        "the released hold is the old episode"),
                () -> assertEquals(progressAt, activity.hold().idleSince(),
                        "the new hold must count from the progress"),
                () -> assertEquals(idle, activity.hold().idleSeconds(),
                        "the new hold must carry its own idle span"));
    }

    @Test
    @DisplayName("a further detection of one episode reports the idle span of that read")
    void shouldReportTheSpanOfTheRead() {
        var detector = detector();
        var firstIdle = overThreshold();
        var secondIdle = firstIdle + span();

        var first = detector.detect(View.of(project, plan().build()), lastProgress.plusSeconds(firstIdle));
        var second = detector.detect(View.of(project, plan().build()), lastProgress.plusSeconds(secondIdle));

        assertAll(
                () -> assertEquals(firstIdle, first.hold().idleSeconds(),
                        "the first read must report its span"),
                () -> assertEquals(secondIdle, second.hold().idleSeconds(),
                        "the second read must report its span"),
                () -> assertEquals(1, records.size(), "one episode must append one record"));
    }

    @Test
    @DisplayName("a second detection in one episode appends no second record, and announces the hold once")
    void shouldKeepOneRecordPerEpisode() {
        var detector = detector();
        var idle = overThreshold();

        detector.detect(View.of(project, plan().build()), lastProgress.plusSeconds(idle));
        detector.detect(View.of(project, plan().build()), lastProgress.plusSeconds(idle + span()));
        detector.detect(View.of(project, plan().build()), lastProgress.plusSeconds(idle + 3_600 + span()));

        assertAll(
                () -> assertEquals(1, records.size(), "one episode must append one record"),
                () -> assertEquals(1, opened.size(), "the hold must be announced once"),
                () -> assertEquals(List.of(), released, "no hold must be released"));
    }

    @Test
    @DisplayName("a hold that clears by itself announces plan.hold_released, and a new episode records again")
    void shouldReleaseByItselfAndStartANewEpisode() {
        var detector = detector();
        var firstRead = overThreshold();
        detector.detect(View.of(project, plan().build()), lastProgress.plusSeconds(firstRead));
        var progressAt = lastProgress.plusSeconds(firstRead + span());

        var progressed = plan().updatedAt(progressAt).build();
        var cleared = detector.detect(View.of(project, progressed),
                progressAt.plusSeconds(Generators.longs(0, THRESHOLD - 1).next()));
        var again = detector.detect(View.of(project, progressed), progressAt.plusSeconds(overThreshold()));

        assertAll(
                () -> assertEquals("plan.hold_released", StalledScopeDetector.HOLD_RELEASED,
                        "the report must be plan.hold_released"),
                () -> assertNull(cleared.hold(), "the hold must clear after the progress"),
                () -> assertEquals(1, released.size(), "the cleared hold must be released once"),
                () -> assertEquals(List.of("plan.hold_released"), reports, "the release must announce the report"),
                () -> assertEquals(lastProgress, released.getFirst().hold().since(),
                        "the released hold is the old episode"),
                () -> assertNotNull(again.hold(), "a new stall must be held again"),
                () -> assertEquals(2, records.size(), "the new episode must append a record"));
    }

    @Test
    @DisplayName("a stall ends with the progress after it, not with the read that sees it")
    void shouldEndTheStallWithTheProgress() {
        var detector = detector();
        var firstRead = overThreshold();
        detector.detect(View.of(project, plan().build()), lastProgress.plusSeconds(firstRead));
        var progressAt = lastProgress.plusSeconds(firstRead + span());

        // Fixture: a phase the plan moved on to
        detector.detect(View.of(project, plan().phase("phase-6-finalize").updatedAt(progressAt).build()),
                progressAt.plusSeconds(1 + span() % 60));

        assertAll(
                () -> assertEquals(progressAt, released.getFirst().endedAt(), "the progress must end the stall"),
                () -> assertEquals(lastProgress.plusSeconds(firstRead), released.getFirst().foundAt(),
                        "the stall must name the read that found it"));
    }

    @Test
    @DisplayName("a stall that ends without progress ends with the read that found it")
    void shouldEndTheStallWithTheReadWithoutProgress() {
        var detector = detector();
        var idle = overThreshold();
        detector.detect(View.of(project, plan().build()), lastProgress.plusSeconds(idle));
        var read = lastProgress.plusSeconds(idle + span());

        detector.detect(new View(project, plan().pause(pausedAt(lastProgress)).build(), false, false, false), read);

        assertEquals(read, released.getFirst().endedAt(), "the read must end a stall without progress");
    }

    @Test
    @DisplayName("an epic's hold clears by itself with the same report")
    void shouldReleaseAnEpic() {
        var detector = detector();
        var firstRead = overThreshold();
        detector.detect(View.of(project, epic().build()), lastProgress.plusSeconds(firstRead));
        var progressAt = lastProgress.plusSeconds(firstRead + span());

        detector.detect(View.of(project, epic().updatedAt(progressAt).build()), progressAt.plusSeconds(span() % 60));

        assertAll(
                () -> assertEquals(1, released.size(), "the epic's hold must be released once"),
                () -> assertEquals(epicId, released.getFirst().hold().scopeId(),
                        "the released hold must name the epic"),
                () -> assertEquals(List.of("plan.hold_released"), reports, "the release must announce the report"));
    }

    @Test
    @DisplayName("two detections racing on one episode append one record and announce one hold")
    void shouldKeepOneRecordUnderConcurrentDetections() {
        var shared = detector();
        var view = View.of(project, plan().build());
        var now = lastProgress.plusSeconds(overThreshold());
        var start = new CyclicBarrier(2);

        var first = new Thread(() -> await(start, shared, view, now));
        var second = new Thread(() -> await(start, shared, view, now));
        first.start();
        second.start();
        join(first);
        join(second);

        assertAll(
                () -> assertEquals(1, records.size(), "the race must append one record"),
                () -> assertEquals(1, opened.size(), "the race must announce one hold"));
    }

    private static void await(CyclicBarrier start, Detector detector, View view, Instant now) {
        try {
            start.await();
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
            return;
        } catch (BrokenBarrierException _) {
            return;
        }
        detector.detect(view, now);
    }

    private static void join(Thread thread) {
        try {
            thread.join();
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    @DisplayName("a refused audit record leaves the episode open, and the next detection records it once")
    void shouldRetryARefusedRecord() {
        var fail = new AtomicBoolean(true);
        var detector = new Detector(event -> {
            if (fail.getAndSet(false)) {
                throw new UncheckedIOException(new IOException(failure));
            }
            records.add(event);
        }, new OperatorPort() {

            @Override
            public void holdOpened(Hold hold) {
                opened.add(hold);
            }

            @Override
            public void holdReleased(EndedStall ended, String report) {
                released.add(ended);
            }
        });

        var view = View.of(project, plan().build());
        var idle = overThreshold();
        var failedAt = lastProgress.plusSeconds(idle);

        assertThrows(UncheckedIOException.class, () -> detector.detect(view, failedAt),
                "the refused record must fail the detection");
        detector.detect(view, lastProgress.plusSeconds(idle + span()));

        assertAll(
                () -> assertEquals(1, records.size(), "the next detection must record once"),
                () -> assertEquals(1, opened.size(), "the hold must be announced once"));
    }

    @Test
    @DisplayName("a release announcement that fails still announces the hold of the new episode")
    void shouldAnnounceTheNewHoldWhenTheReleaseFails() {
        var fail = new AtomicBoolean(true);
        var detector = new Detector(records::add, new OperatorPort() {

            @Override
            public void holdOpened(Hold hold) {
                opened.add(hold);
            }

            @Override
            public void holdReleased(EndedStall ended, String report) {
                if (fail.getAndSet(false)) {
                    throw new IllegalStateException(failure);
                }
                released.add(ended);
            }
        });
        var firstRead = overThreshold();
        detector.detect(View.of(project, plan().build()), lastProgress.plusSeconds(firstRead));
        var progressAt = lastProgress.plusSeconds(firstRead + span());
        var progressed = plan().updatedAt(progressAt).build();
        var view = View.of(project, progressed);
        var idle = overThreshold();
        var failedAt = progressAt.plusSeconds(idle);

        var thrown = assertThrows(IllegalStateException.class, () -> detector.detect(view, failedAt),
                "the failing release must fail the detection");

        detector.detect(view, progressAt.plusSeconds(idle + span()));

        assertAll(
                () -> assertEquals(failure, thrown.getMessage(), "the failure of the release must be passed on"),
                () -> assertEquals(2, records.size(), "both episodes must append their record"),
                () -> assertEquals(2, opened.size(), "both holds must be announced"),
                () -> assertEquals(1, released.size(), "the release must be announced once"));
    }

    @Test
    @DisplayName("an opening announcement that fails is retried by the next read, without a second record")
    void shouldRetryAFailedOpeningAnnouncement() {
        var fail = new AtomicBoolean(true);
        var detector = new Detector(records::add, new OperatorPort() {

            @Override
            public void holdOpened(Hold hold) {
                if (fail.getAndSet(false)) {
                    throw new IllegalStateException(failure);
                }
                opened.add(hold);
            }

            @Override
            public void holdReleased(EndedStall ended, String report) {
                released.add(ended);
            }
        });

        var view = View.of(project, plan().build());
        var idle = overThreshold();
        var failedAt = lastProgress.plusSeconds(idle);

        assertThrows(IllegalStateException.class, () -> detector.detect(view, failedAt),
                "the failing announcement must fail the detection");
        detector.detect(view, lastProgress.plusSeconds(idle + span()));

        assertAll(
                () -> assertEquals(1, records.size(), "the retry must not append a second record"),
                () -> assertEquals(1, opened.size(), "the retry must announce the hold once"));
    }

    @Test
    @DisplayName("a refused replacement record queues no release until the append succeeds")
    void shouldNotQueueAReleaseForARefusedReplacementRecord() {
        var fail = new AtomicBoolean(false);
        var detector = new Detector(event -> {
            if (fail.getAndSet(false)) {
                throw new UncheckedIOException(new IOException(failure));
            }
            records.add(event);
        }, new OperatorPort() {

            @Override
            public void holdOpened(Hold hold) {
                opened.add(hold);
            }

            @Override
            public void holdReleased(EndedStall ended, String report) {
                released.add(ended);
            }
        });
        var firstRead = overThreshold();
        detector.detect(View.of(project, plan().build()), lastProgress.plusSeconds(firstRead));
        var progressAt = lastProgress.plusSeconds(firstRead + span());
        var progressed = plan().updatedAt(progressAt).build();
        fail.set(true);
        var view = View.of(project, progressed);
        var idle = overThreshold();
        var failedAt = progressAt.plusSeconds(idle);

        assertThrows(UncheckedIOException.class, () -> detector.detect(view, failedAt),
                "the refused replacement must fail the detection");
        detector.detect(view, progressAt.plusSeconds(idle + span()));

        assertAll(
                () -> assertEquals(2, records.size(), "both episodes must append their record"),
                () -> assertEquals(1, released.size(), "the release must be announced once"),
                () -> assertEquals(lastProgress, released.getFirst().hold().since(),
                        "the released hold is the old episode"));
    }

    @Test
    @DisplayName("a paused scope that has a stall episode open releases it by itself as well")
    void shouldReleaseWhenTheScopeIsPaused() {
        var detector = detector();
        var idle = overThreshold();
        detector.detect(View.of(project, plan().build()), lastProgress.plusSeconds(idle));

        var activity = detector.detect(new View(project, plan().pause(pausedAt(lastProgress)).build(), false, false,
                false), lastProgress.plusSeconds(idle + span()));

        assertAll(
                () -> assertNull(activity.hold(), "a paused scope must not be held"),
                () -> assertEquals(1, released.size(), "the open episode must be released"));
    }

    @Test
    @DisplayName("the detection keeps the stall out of the stored status: no member is added or changed")
    void shouldKeepTheStallOutOfTheStoredStatus() {
        var status = plan().build();

        detector().detect(View.of(project, status), lastProgress.plusSeconds(overThreshold()));

        var components = Stream.of(WorkflowStatus.class.getRecordComponents())
                .map(RecordComponent::getName).toList();
        assertAll(
                () -> assertEquals(plan().build(), status, "the stored status must stay unchanged"),
                () -> assertTrue(status.retained().isEmpty(), "nothing must be retained in the status"),
                () -> assertFalse(components.contains("hold"), "the status must have no hold member"),
                () -> assertFalse(components.contains("stalled"), "the status must have no stalled member"),
                () -> assertFalse(components.contains(AuditEvent.PLAN_STALLED),
                        "the status must have no plan_stalled member"));
    }

    @Test
    @DisplayName("the cause is the one closed value of the specification")
    void shouldNameOneCause() {
        var causes = Stream.of(Cause.values()).map(Cause::wireName).toList();

        assertEquals(List.of("no_progress"), causes, "no_progress must be the only cause");
    }

    @Test
    @DisplayName("a missing project, status or required hold part is refused; a null hold is absent")
    void shouldRefuseMissingValues() {
        var status = plan().build();
        var target = detector();
        var view = View.of(project, status);
        var idle = overThreshold();

        assertAll(
                () -> assertThrows(NullPointerException.class, () -> new View(null, status, false, false, false),
                        "a view without a project must be refused"),
                () -> assertThrows(NullPointerException.class, () -> new View(project, null, false, false, false),
                        "a view without a status must be refused"),
                () -> assertThrows(NullPointerException.class, () -> target.detect(view, null),
                        "a detection without an instant is refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> new StalledHold(null, planId, STATE, Cause.NO_PROGRESS, lastProgress, idle, List.of(),
                                null, null, null),
                        "a hold without a scope type must be refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> new StalledHold(AuditRecord.Scope.PLAN, null, STATE, Cause.NO_PROGRESS,
                                lastProgress, idle, List.of(), null, null, null),
                        "a hold without a scope id must be refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> new StalledHold(AuditRecord.Scope.PLAN, planId, null, Cause.NO_PROGRESS, lastProgress,
                                idle, List.of(), null, null, null),
                        "a hold without a state must be refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> new StalledHold(AuditRecord.Scope.PLAN, planId, STATE, null, lastProgress, idle,
                                List.of(), null, null, null),
                        "a hold without a cause must be refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> new StalledHold(AuditRecord.Scope.PLAN, planId, STATE, Cause.NO_PROGRESS, null, idle,
                                List.of(), null, null, null),
                        "a hold without an idle start must be refused"),
                () -> assertNull(new Activity(null).hold(),
                        "an activity without a hold is null"));
    }

    @Test
    @DisplayName("the threshold is read from the module's limits resource")
    void thresholdIsReadFromTheLimitsResource() {
        var value = LimitProperties.read(StalledScopeDetector.LIMITS, StalledScopeDetector.THRESHOLD_KEY);

        assertEquals(value, StalledScopeDetector.THRESHOLD.toSeconds(), "the threshold must come from the resource");
    }

    @Test
    @DisplayName("an alternate resource yields its own value, never a fixed one")
    void readsAnAlternateResource() {
        // contract: 42 and alternate-limits.properties are the fixture's own values
        var alternate = "/de/planmarshall/runtime/start/alternate-limits.properties";

        assertEquals(42, LimitProperties.read(alternate, StalledScopeDetector.THRESHOLD_KEY),
                "the reader must return the value of the resource");
    }

    @Test
    @DisplayName("an absent limits resource fails the load instead of defaulting")
    void anAbsentLimitsResourceFailsTheLoad() {
        var absent = "/de/planmarshall/runtime/start/absent-limits.properties";

        assertThrows(IllegalStateException.class,
                () -> LimitProperties.read(absent, StalledScopeDetector.THRESHOLD_KEY),
                "an absent limits resource must fail the load");
    }

    @Test
    @DisplayName("an absent key fails the load instead of defaulting")
    void anAbsentKeyFailsTheLoad() {
        var properties = new Properties();

        assertThrows(IllegalStateException.class,
                () -> LimitProperties.value(properties, StalledScopeDetector.THRESHOLD_KEY, "limits"),
                "an absent limit key must fail the load");
    }

    @Test
    @DisplayName("a value that is not a number fails the load instead of defaulting")
    void aNonNumericValueFailsTheLoad() {
        var properties = new Properties();
        properties.setProperty(StalledScopeDetector.THRESHOLD_KEY, "not-a-number");

        assertThrows(IllegalStateException.class,
                () -> LimitProperties.value(properties, StalledScopeDetector.THRESHOLD_KEY, "limits"),
                "a non-numeric limit must fail the load");
    }

    @Test
    @DisplayName("the seam reads the threshold of the resource it is given")
    void theSeamReadsTheResourceItIsGiven() {
        // contract: 42 and alternate-limits.properties are the fixture's own values
        var alternate = "/de/planmarshall/runtime/start/alternate-limits.properties";

        assertEquals(Duration.ofSeconds(42), StalledScopeDetector.threshold(alternate),
                "the seam must return the value of its resource");
    }

    @Test
    @DisplayName("the threshold constant follows the resource the class loads, never a fixed number")
    void theThresholdConstantFollowsTheLoadedResource() throws Exception {
        // contract: 42 and alternate-limits.properties are the fixture's own values
        var alternate = "/de/planmarshall/runtime/start/alternate-limits.properties";
        var loader = new AlternateLimitsLoader(getClass().getClassLoader(), StalledScopeDetector.LIMITS, alternate);

        var loaded = Class.forName(StalledScopeDetector.class.getName(), true, loader);
        var threshold = (Duration) loaded.getField("THRESHOLD").get(null);

        assertEquals(Duration.ofSeconds(42), threshold, "the constant follows the loader, not the 600 default");
    }

    @Test
    @DisplayName("an idle span that is a sleep opens no hold and writes no plan_stalled record")
    void shouldNotHoldASleep() {
        var detector = detector();
        var status = plan().updatedAt(lastProgress).build();
        detector.detect(View.of(project, status), lastProgress, nanos(lastProgress));
        sleep.addAndGet(3_600L * 1_000_000_000L);

        var activity = detector.detect(View.of(project, status), lastProgress.plusSeconds(3_600),
                nanos(lastProgress));

        assertAll(
                () -> assertNull(activity.hold(), "a sleep must not hold the scope"),
                () -> assertEquals(0, activity.needsOperator(), "a sleep must need no operator"),
                () -> assertEquals(List.of(), records, "a sleep must write no record"));
    }

    @Test
    @DisplayName("the same idle span awake is held stalled and writes one record")
    void shouldHoldTheSameIdleSpanAwake() {
        var detector = detector();
        var status = plan().updatedAt(lastProgress).build();
        detector.detect(View.of(project, status), lastProgress, nanos(lastProgress));

        var activity = detector.detect(View.of(project, status), lastProgress.plusSeconds(3_600),
                nanos(lastProgress.plusSeconds(3_600)));

        assertAll(
                () -> assertNotNull(activity.hold(), "an awake idle must hold the scope"),
                () -> assertEquals(3_600L, activity.hold().idleSeconds(), "the hold must carry the awake span"),
                () -> assertEquals(1, records.size(), "the awake idle must write one record"));
    }

    @Test
    @DisplayName("a hold open before a sleep stays open and appends no second record")
    void shouldKeepAHoldOpenAcrossASleep() {
        var detector = detector();
        var updatedAt = lastProgress.minusSeconds(3_600);
        var status = plan().updatedAt(updatedAt).build();
        detector.detect(View.of(project, status), lastProgress, nanos(lastProgress));
        assertEquals(1, records.size(), "the first read must open the hold");
        sleep.addAndGet(3_600L * 1_000_000_000L);

        var activity = detector.detect(View.of(project, status), lastProgress.plusSeconds(3_600),
                nanos(lastProgress));

        assertAll(
                () -> assertNotNull(activity.hold(), "the hold must stay open across the sleep"),
                () -> assertEquals(1, records.size(), "the sleep must append no second record"),
                () -> assertEquals(List.of(), released, "the sleep must not release the hold"));
    }

    @Test
    @DisplayName("a wall-clock jump alone keeps no span and changes no stall clock")
    void shouldNotHoldOnAWallClockJump() {
        var detector = detector();
        var status = plan().updatedAt(lastProgress.minusSeconds(500)).build();
        detector.detect(View.of(project, status), lastProgress, nanos(lastProgress));

        var activity = detector.detect(View.of(project, status), lastProgress.plusSeconds(3_600),
                nanos(lastProgress));

        assertAll(
                () -> assertNull(activity.hold(), "a wall jump must not hold the scope"),
                () -> assertEquals(List.of(), records, "a wall jump must write no record"));
    }

    @Test
    @DisplayName("a recorded progress stamp counts awake time from the progress, not the wall instant")
    void shouldCountFromTheProgressStamp() {
        var stamps = new ProgressAwakeStamps();
        var detector = new Detector(records::add, port(), observer(), stamps);
        var status = plan().updatedAt(lastProgress).build();
        stamps.progressed(project, JournalScopeType.PLAN, planId, nanos(lastProgress));

        var activity = detector.detect(View.of(project, status), lastProgress.plusSeconds(3_600),
                nanos(lastProgress.plusSeconds(300)));

        assertAll(
                () -> assertNull(activity.hold(), "the awake idle must be below the threshold"),
                () -> assertEquals(List.of(), records, "no record must be written"));
    }

    @Test
    @DisplayName("a stamp outside the observer's lifetime falls back to the wall instant")
    void shouldIgnoreAStaleStamp() {
        var stamps = new ProgressAwakeStamps();
        var detector = new Detector(records::add, port(), observer(), stamps);
        stamps.progressed(project, JournalScopeType.PLAN, planId, Long.MAX_VALUE - 1);

        var activity = detector.detect(View.of(project, plan().build()), lastProgress.plusSeconds(overThreshold()));

        assertAll(
                () -> assertNotNull(activity.hold(), "the wall fallback must hold the scope"),
                () -> assertEquals(1, records.size(), "the wall fallback must write one record"));
    }

    @Test
    @DisplayName("a sleep that begins after the last progress and before the first sighting opens no hold")
    void shouldNotHoldASleepThatStartsAfterTheLastProgress() {
        var detector = detector();
        var progressedAt = lastProgress.plusSeconds(15 * 60);
        var status = plan().updatedAt(progressedAt).build();
        var asleepAt = lastProgress.plusSeconds(8 * 3_600L + 16 * 60);
        sleep.addAndGet(Duration.ofSeconds(8 * 3_600L + 16 * 60).toNanos());

        var activity = detector.detect(View.of(project, status), asleepAt, Duration.ofMinutes(16).toNanos());
        var asleepRecords = List.copyOf(records);
        var held = detector.detect(View.of(project, status), asleepAt.plusSeconds(540),
                Duration.ofMinutes(16).plusSeconds(540).toNanos());

        assertAll(
                () -> assertNull(activity.hold(), "a sleep before the first sighting must not hold"),
                () -> assertEquals(0, activity.needsOperator(), "the sleep must need no operator"),
                () -> assertEquals(List.of(), asleepRecords, "the sleep must write no plan_stalled record"),
                () -> assertNotNull(held.hold(), "the 60-second residual plus awake time must hold"),
                () -> assertEquals(600L, held.hold().idleSeconds(),
                        "the residual is 60 s at the 8-hour input"));
    }

    @Test
    @DisplayName("the same idle span without a sleep holds the scope")
    void shouldHoldTheSameIdleSpanWithoutASleep() {
        var detector = detector();
        var progressedAt = lastProgress.plusSeconds(15 * 60);
        var status = plan().updatedAt(progressedAt).build();

        var activity = detector.detect(View.of(project, status), lastProgress.plusSeconds(8 * 3_600L + 16 * 60),
                Duration.ofSeconds(8 * 3_600L + 16 * 60).toNanos());

        assertAll(
                () -> assertNotNull(activity.hold(), "an awake idle must hold the scope"),
                () -> assertEquals(28_860L, activity.hold().idleSeconds(),
                        "the awake idle must be the whole wall idle"));
    }

    @Test
    @DisplayName("the fallback subtracts a whole sleep span that begins after the last progress")
    void shouldSubtractTheWholeSpanOnTheFallbackPath() {
        var detector = detector();
        var progressedAt = lastProgress.plusSeconds(15 * 60);
        var status = plan().updatedAt(progressedAt).build();
        var asleepAt = lastProgress.plusSeconds(8 * 3_600L + 16 * 60);
        sleep.addAndGet(Duration.ofSeconds(8 * 3_600L + 16 * 60).toNanos());

        var asleep = detector.detect(View.of(project, status), asleepAt, Duration.ofMinutes(16).toNanos());
        var awakeAt = asleepAt.plusSeconds(600);
        var held = detector.detect(View.of(project, status), awakeAt,
                Duration.ofMinutes(16).plusSeconds(600).toNanos());

        assertAll(
                () -> assertNull(asleep.hold(), "the 60-second residual must not hold"),
                () -> assertNotNull(held.hold(), "the residual plus awake time must hold"),
                () -> assertEquals(660L, held.hold().idleSeconds(),
                        "the whole span must leave sixty awake seconds"));
    }

    @Test
    @DisplayName("a forward wall step before the first sighting is counted as idle")
    void shouldCountAForwardWallStepBeforeTheFirstSighting() {
        var detector = detector();

        var activity = detector.detect(View.of(project, plan().build()), lastProgress.plusSeconds(3_600));

        assertAll(
                () -> assertNotNull(activity.hold(), "a forward step must be counted as idle"),
                () -> assertEquals(3_600L, activity.hold().idleSeconds(),
                        "the forward step must be the whole wall idle"));
    }

    @Test
    @DisplayName("a backward wall step before the first sighting opens no hold")
    void shouldNotHoldABackwardWallStepBeforeTheFirstSighting() {
        var detector = detector();

        var activity = detector.detect(View.of(project, plan().build()), lastProgress.minusSeconds(3_600));

        assertNull(activity.hold(), "a backward step must not open a hold");
    }

    @Test
    @DisplayName("a span that starts before the window and ends inside it is subtracted in full at the first sighting")
    void shouldSubtractASpanInsideTheWindowAtTheFirstSighting() {
        wall.set(lastProgress.minusSeconds(1_200));
        var detector = detector();
        var status = plan().updatedAt(lastProgress.minusSeconds(600)).build();
        sleep.addAndGet(Duration.ofSeconds(3_600 + 600).toNanos());

        var activity = detector.detect(View.of(project, status), lastProgress.plusSeconds(3_600 + 600),
                Duration.ofSeconds(600).toNanos());

        assertAll(
                () -> assertNotNull(activity.hold(), "the awake part must still hold"),
                () -> assertEquals(1_200L, activity.hold().idleSeconds(),
                        "the whole interval is subtracted from before the window"));
    }

    @Test
    @DisplayName("a sleep shorter than the gap after the last progress opens no hold")
    void shouldNotHoldASleepShorterThanTheGapAfterTheProgress() {
        var detector = detector();
        var status = plan().updatedAt(lastProgress.plusSeconds(2 * 3_600L)).build();
        sleep.addAndGet(Duration.ofSeconds(2 * 3_600L + 21 * 60).toNanos());

        var activity = detector.detect(View.of(project, status), lastProgress.plusSeconds(2 * 3_600L + 21 * 60),
                Duration.ofSeconds(2 * 3_600L + 60).toNanos());

        assertAll(
                () -> assertNull(activity.hold(), "a sleep after the progress must not hold"),
                () -> assertEquals(List.of(), records, "the sleep must write no record"));
    }

    @Test
    @DisplayName("an over-long span is capped at the wall idle so awake time still holds")
    void shouldCapTheSpanAtTheWallIdle() {
        var detector = detector();
        var status = plan().updatedAt(lastProgress.plusSeconds(5 * 60)).build();
        sleep.addAndGet(Duration.ofSeconds(360).toNanos());
        var first = detector.detect(View.of(project, status), lastProgress.plusSeconds(6 * 60),
                Duration.ofSeconds(60).toNanos());
        var later = detector.detect(View.of(project, status), lastProgress.plusSeconds(6 * 60 + 700),
                Duration.ofSeconds(60 + 700).toNanos());

        assertAll(
                () -> assertNull(first.hold(), "the one-minute wall idle must not hold"),
                () -> assertNotNull(later.hold(), "the awake time after the cap must hold"),
                () -> assertEquals(700L, later.hold().idleSeconds(), "the cap must leave the awake time"));
    }

    @Test
    @DisplayName("a failed sleep-clock read opens no hold and the next good read subtracts the sleep")
    void shouldNotAnchorOnAFailedSleepClockRead() {
        Ticker sleepTicker = createMock(Ticker.class);
        expect(sleepTicker.read()).andReturn(0L);
        expect(sleepTicker.read()).andThrow(new IllegalStateException("clock_gettime refused"));
        expect(sleepTicker.read()).andAnswer(sleep::get).anyTimes();
        replay(sleepTicker);
        Ticker awakeTicker = createMock(Ticker.class);
        expect(awakeTicker.read()).andAnswer(awake::get).anyTimes();
        replay(awakeTicker);
        var observer = new SleepSpanObserver(awakeTicker, sleepTicker, SleepSpanObserver.THRESHOLD, wall::get);
        var detector = new Detector(records::add, port(), observer, new ProgressAwakeStamps());
        var progressedAt = lastProgress.plusSeconds(15 * 60);
        var status = plan().updatedAt(progressedAt).build();
        var sighting = lastProgress.plusSeconds(8 * 3_600L + 16 * 60);

        var failed = detector.detect(View.of(project, status), sighting, Duration.ofMinutes(16).toNanos());
        sleep.addAndGet(Duration.ofSeconds(8 * 3_600L + 16 * 60).toNanos());
        var good = detector.detect(View.of(project, status), sighting, Duration.ofMinutes(16).toNanos());

        assertAll(
                () -> assertNull(failed.hold(), "a failed read must open no hold"),
                () -> assertNull(good.hold(), "the next good read must subtract the whole sleep"),
                () -> assertEquals(List.of(), records, "neither read must write a record"),
                () -> assertEquals(List.of(), opened, "neither read must open a hold"));
    }

    @Test
    @DisplayName("the detector reads the outcome of its own observation, not a second consumer's read")
    void shouldReadTheOutcomeOfItsOwnObservation() {
        Ticker sleepTicker = createMock(Ticker.class);
        expect(sleepTicker.read()).andReturn(0L).times(3);
        expect(sleepTicker.read()).andThrow(new IllegalStateException("clock_gettime refused")).once();
        expect(sleepTicker.read()).andReturn(0L).anyTimes();
        replay(sleepTicker);
        Ticker awakeTicker = createMock(Ticker.class);
        expect(awakeTicker.read()).andAnswer(awake::get).anyTimes();
        replay(awakeTicker);
        var observer = new SleepSpanObserver(awakeTicker, sleepTicker, SleepSpanObserver.THRESHOLD, wall::get);
        var detector = new Detector(records::add, port(), observer, new ProgressAwakeStamps());
        var status = plan().build();
        var first = lastProgress.plusSeconds(overThreshold());
        failNextRelease = true;
        onReleased = observer::observe;

        detector.detect(View.of(project, status), first);
        var paused = View.of(project, status.toBuilder().pause(pausedAt(lastProgress)).build());
        var pausedAtFirst = first.plusSeconds(1);
        assertThrows(IllegalStateException.class, () -> detector.detect(paused, pausedAtFirst),
                "the down port keeps the release pending");
        var afterSecondConsumer = detector.detect(View.of(project, status), first.plusSeconds(2));

        assertAll(
                () -> assertEquals(1, opened.size(), "the first read must open the hold"),
                () -> assertNull(afterSecondConsumer.hold(),
                        "the failed observation keeps its own outcome"));
    }

    @Test
    @DisplayName("a failed constructor read is no baseline: the first read after it opens no hold")
    void shouldNotAnchorOnAFailedConstructorRead() {
        Ticker sleepTicker = createMock(Ticker.class);
        expect(sleepTicker.read()).andThrow(new IllegalStateException("clock_gettime refused")).once();
        expect(sleepTicker.read()).andAnswer(sleep::get).anyTimes();
        replay(sleepTicker);
        Ticker awakeTicker = createMock(Ticker.class);
        expect(awakeTicker.read()).andAnswer(awake::get).anyTimes();
        replay(awakeTicker);
        var observer = new SleepSpanObserver(awakeTicker, sleepTicker, SleepSpanObserver.THRESHOLD, wall::get);
        var detector = new Detector(records::add, port(), observer, new ProgressAwakeStamps());
        var status = plan().build();
        var now = lastProgress.plusSeconds(8 * 3_600L);
        sleep.addAndGet(Duration.ofSeconds(8 * 3_600L).toNanos());

        var activity = detector.detect(View.of(project, status), now, 0L);

        assertAll(
                () -> assertNull(activity.hold(), "the first read after a failed constructor is no baseline"),
                () -> assertEquals(0, activity.needsOperator(), "the read needs no operator"),
                () -> assertEquals(List.of(), records, "the read writes no record"));
    }

    @Test
    @DisplayName("a failed sleep-clock read still uses the progress stamp, which needs no sleep clock")
    void shouldUseTheStampOnAFailedSleepClockRead() {
        Ticker sleepTicker = createMock(Ticker.class);
        expect(sleepTicker.read()).andThrow(new IllegalStateException("clock_gettime refused")).anyTimes();
        replay(sleepTicker);
        Ticker awakeTicker = createMock(Ticker.class);
        expect(awakeTicker.read()).andAnswer(awake::get).anyTimes();
        replay(awakeTicker);
        var observer = new SleepSpanObserver(awakeTicker, sleepTicker, SleepSpanObserver.THRESHOLD, wall::get);
        var stamps = new ProgressAwakeStamps();
        stamps.progressed(project, JournalScopeType.PLAN, planId, 0L);
        var detector = new Detector(records::add, port(), observer, stamps);
        var idle = overThreshold();
        var now = lastProgress.plusSeconds(idle);

        var activity = detector.detect(View.of(project, plan().build()), now, Duration.ofSeconds(idle).toNanos());

        assertAll(
                () -> assertNotNull(activity.hold(), "the stamp path must hold on a failed read"),
                () -> assertEquals(idle, activity.hold().idleSeconds(), "the idle must come from the stamp"));
    }

    @Test
    @DisplayName("a paused scope releases its hold even when the sleep-clock read fails")
    void shouldReleaseAnIneligibleScopeOnAFailedRead() {
        Ticker sleepTicker = createMock(Ticker.class);
        expect(sleepTicker.read()).andReturn(0L);
        expect(sleepTicker.read()).andReturn(0L);
        expect(sleepTicker.read()).andThrow(new IllegalStateException("clock_gettime refused"));
        expect(sleepTicker.read()).andReturn(0L).anyTimes();
        replay(sleepTicker);
        Ticker awakeTicker = createMock(Ticker.class);
        expect(awakeTicker.read()).andAnswer(awake::get).anyTimes();
        replay(awakeTicker);
        var observer = new SleepSpanObserver(awakeTicker, sleepTicker, SleepSpanObserver.THRESHOLD, wall::get);
        var detector = new Detector(records::add, port(), observer, new ProgressAwakeStamps());
        var idle = overThreshold();
        detector.detect(View.of(project, plan().build()), lastProgress.plusSeconds(idle));

        var failed = detector.detect(new View(project, plan().pause(pausedAt(lastProgress)).build(), false, false,
                false), lastProgress.plusSeconds(idle + span()));

        assertAll(
                () -> assertEquals(1, records.size(), "the first read must open the hold"),
                () -> assertNull(failed.hold(), "the paused scope must release on a failed read"),
                () -> assertEquals(1, released.size(), "the paused scope must release once"));
    }

    @Test
    @DisplayName("a stamp older than the observer's lifetime is ignored")
    void shouldIgnoreAStampOlderThanTheLifetime() {
        var stamps = new ProgressAwakeStamps();
        var detector = new Detector(records::add, port(), observer(), stamps);
        var idle = overThreshold();
        stamps.progressed(project, JournalScopeType.PLAN, planId, -1L);

        var activity = detector.detect(View.of(project, plan().build()), lastProgress.plusSeconds(idle));

        assertAll(
                () -> assertNotNull(activity.hold(), "the wall fallback must hold the scope"),
                () -> assertEquals(idle, activity.hold().idleSeconds(), "the stale stamp must not count"),
                () -> assertEquals(1, records.size(), "the stale stamp must write one record"));
    }

    @Test
    @DisplayName("the two constructors detect through their sink, and the three-argument one through its observer too")
    void shouldConstructWithThePublicConvenienceConstructors() {
        var fromTheTwoArgument = new ArrayList<AuditEvent>();
        var fromTheControlledObserver = new ArrayList<AuditEvent>();
        var fromTheStallingObserver = new ArrayList<AuditEvent>();
        var twoArgument = new StalledScopeDetector(fromTheTwoArgument::add, port());
        var controlledObserver = new StalledScopeDetector(fromTheControlledObserver::add, port(), observer());
        var idle = overThreshold();
        var now = lastProgress.plusSeconds(idle);
        wall.set(now);

        var fromTwo = twoArgument.detect(View.of(project, plan().build()), now);
        // The matched control of the observer: the clock shows a sleep of the whole idle span, so the given observer
        // finds no stall and a detector that ignores its observer would hold here
        sleep.addAndGet(Duration.ofSeconds(idle).toNanos());
        var fromTheControl = controlledObserver.detect(View.of(project, plan().build()), now);
        // Now a real stall for a detector whose own observer is built on the quiet sleep clock
        sleep.set(0L);
        awake.set(nanos(now));
        var stallingObserver = new StalledScopeDetector(fromTheStallingObserver::add, port(), observer());
        var fromTheStall = stallingObserver.detect(View.of(project, plan().build()), now);

        assertAll(
                () -> assertNotNull(fromTwo.hold(), "the two-argument constructor must detect"),
                () -> assertNull(fromTheControl.hold(), "the three-argument constructor uses its observer"),
                () -> assertNotNull(fromTheStall.hold(), "the quiet observer must see the stall"),
                () -> assertEquals(1, fromTheTwoArgument.size(), "the two-argument sink receives its record"),
                () -> assertEquals(0, fromTheControlledObserver.size(),
                        "a sleep the observer sees writes no record"),
                () -> assertEquals(1, fromTheStallingObserver.size(),
                        "the three-argument sink receives its record"));
    }
}

