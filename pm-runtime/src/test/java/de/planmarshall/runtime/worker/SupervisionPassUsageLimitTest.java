/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.profile.WorkerParameters;
import de.planmarshall.core.queue.ActivityJournal;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.RoleArtifact;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.WorkerState;
import de.planmarshall.core.store.WorkerStateCodec;
import de.planmarshall.runtime.job.SettlementStep;
import de.planmarshall.runtime.launch.LaunchRequest;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The usage-limit hold as the supervision pass, the start path and the calls drive it (Model Work § Usage-Limit Hold):
 * recorded lines of the harness {@code claude} over a clock the test moves. The line is the wire format; the profile
 * member that names it is the one Harness Profiles § A Usage Limit gives for {@code claude}.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("A worker that ends at the usage limit")
class SupervisionPassUsageLimitTest {

    private static final Instant RESET = SupervisorTestFixture.NOW.plus(Duration.ofHours(2));

    private static final String DECLARATION = """
            "usage_limit": { "match_pointer": "/type", "match": ["rate_limit_event"],
                             "status": "/rate_limit_info/status", "refused": ["rejected"],
                             "resets_at": "/rate_limit_info/resetsAt" },
            """;

    /** What the worker of a case did before it ended. */
    private enum Worker {
        BEFORE_ITS_FIRST_CALL(RoleClass.WRITER),
        HOLDING_ITS_TASK(RoleClass.WRITER),
        ZERO_TOOL(RoleClass.ZERO_TOOL);

        private final RoleClass roleClass;

        Worker(RoleClass roleClass) {
            this.roleClass = roleClass;
        }
    }

    @TempDir
    Path base;

    private SupervisorTestFixture fixture;

    private FileLockManager locks;

    private JobRecordStore jobs;

    private RoleClass roleClass;

    private EffectiveRole role;

    private SupervisorEnvironment environment;

    private WorkerSupervisor supervisor;

    private SupervisorCalls calls;

    private SupervisionPass pass;

    private WorkerEnding ending;

    /** What happens at the next read of the hold's clock, which stands between the claim of an end and its hold. */
    private final AtomicReference<Runnable> meanwhile = new AtomicReference<>();

    /** Whether the audit log refuses the next record of the hold. */
    private final AtomicBoolean refusesOnce = new AtomicBoolean();

    /** Counted down by each read of the spacing's clock, which a start that waits for its turn repeats. */
    private volatile CountDownLatch spacingRead = new CountDownLatch(0);

    @BeforeEach
    void setUp() throws IOException {
        fixture = new SupervisorTestFixture(base);
        fixture.profileDocument(fixture.baseDocument().replace("\"output\": {", DECLARATION + "\"output\": {"));
        locks = new FileLockManager(_ -> {
        });
        jobs = JobRecordStore.ofProject(fixture.base, fixture.project);
        compose(RoleClass.WRITER);
    }

    private void compose(RoleClass ofClass) {
        roleClass = ofClass;
        role = fixture.role(ofClass, RoleForm.FRESH, 3);
        var guard = new StartFailureGuard(fixture.project, List::of, fixture.protocol, fixture.eventSink,
                fixture.clock);
        environment = fixture.environment(guard, SupervisorEnvironment.EligibilityGate.open());
        supervisor = new WorkerSupervisor(environment);
        ending = new WorkerEnding(environment, () -> false, () -> {
        });
        // Contract: the bounded wait and the silence grace of a harness profile, 270 s and 300 s
        var parameters = new WorkerParameters(true, 270, false, 600, 3, 300, false);
        var recycling = new WorkerRecycling(environment, ending, supervisor::generations,
                _ -> Optional.of(new RoleArtifact.Recycling(null, 20_000, null)), _ -> Optional.empty(), parameters);
        calls = new SupervisorCalls(supervisor, ending, recycling, parameters, _ -> ofClass);
        var journal = ActivityJournal.ofScope(base.resolve("activity"), fixture.project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, fixture.plan), locks);
        var recorder = new ActivityRecorder(journal, _ -> Optional.empty(), fixture.protocol, new OffTrackDetector(),
                InstantSource.fixed(SupervisorTestFixture.NOW));
        pass = new SupervisionPass(supervisor, calls, ending, recycling, _ -> Optional.empty(),
                new AgentStartedDetector(environment, _ -> new ProcessExecutables.Absent(), List::of, ending),
                _ -> new WorkerActivityPump(new ActivityEventMapper(null, Map.of()), recorder));
    }

    /** Composes the supervisor over a hold whose clock runs the step a test sets. */
    private void withAStepMeanwhile() {
        fixture.usageLimitHold = new UsageLimitHold(event -> {
            if (refusesOnce.getAndSet(false)) {
                throw new UncheckedIOException(new IOException(event.event()));
            }
            fixture.eventSink.append(event);
        }, () -> {
            var step = meanwhile.getAndSet(null);
            if (step != null) {
                step.run();
            }
            return fixture.clock.instant();
        });
        compose(roleClass);
    }

    /** @return the line in which {@code claude} reports the limit, between the lines of a worker that ended by it */
    private static String refusal(String resetsAt) {
        return """
                {"type":"system","subtype":"init"}
                {"type":"rate_limit_event","rate_limit_info":{"status":"rejected","resetsAt":%s}}
                {"type":"result","is_error":true,"result":"%s"}
                """.formatted(resetsAt, Generators.letterStrings(3, 20).next());
    }

    private static String refusal(Instant resetsAt) {
        return refusal(Long.toString(resetsAt.getEpochSecond()));
    }

    private WorkerGeneration running(Worker kind) {
        if (kind.roleClass != roleClass) {
            compose(kind.roleClass);
        }
        var worker = started();
        if (kind == Worker.HOLDING_ITS_TASK) {
            calls.callHeartbeat(worker.generationId(), fixture.clock.instant());
            calls.waitOpened(worker.generationId(), RuntimeGenerators.queueTaskIds().next(),
                    worker.configurationDigest());
        }
        return worker;
    }

    @ParameterizedTest
    @EnumSource(Worker.class)
    @DisplayName("a refusal two hours ahead holds the role, closes no task and spends no re-offer")
    void aRefusalHoldsTheRole(Worker kind) {
        var worker = running(kind);

        exits(worker, refusal(RESET));

        assertAll(
                () -> assertEquals(WorkerStartRefusal.USAGE_LIMIT_HELD, declined(), "the next start waits"),
                () -> assertEquals(List.of(), fixture.closedUnavailable, "the hold closes no task"),
                () -> assertEquals(List.of(worker.generationId()), fixture.endedAtUsageLimit,
                        "the attempt ends by the usage limit"),
                () -> assertEquals(List.of("usage_limit", "fence"), fixture.order.stream()
                                .filter(List.of("usage_limit", "fence")::contains).toList(),
                        "the attempt ends before the fence"),
                () -> assertEquals(WorkerLifecycle.LOST, lifecycleOf(worker), "the worker is no failed start"),
                () -> assertEquals(List.of("worker_starts_held"), audited(), "the hold alone is recorded"),
                () -> assertEquals(1, environment.usageLimitHold().inForce().size(), "the clients read one hold"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                WARN.WORKER_STARTS_HELD.resolveIdentifierString());
        LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, WARN.WORKER_START_FAILED.resolveIdentifierString());
    }

    @ParameterizedTest
    @EnumSource(Worker.class)
    @DisplayName("an end repeated at the reset, since the audit log refused the hold's record, stays the limit's end")
    void aRefusedRecordKeepsTheCause(Worker kind) {
        withAStepMeanwhile();
        var worker = running(kind);
        refusesOnce.set(true);
        exits(worker, refusal(RESET));
        var ended = List.copyOf(fixture.endedAtUsageLimit);

        fixture.advance(Duration.ofHours(2));
        pass.run();

        assertAll(
                () -> assertEquals(List.of(), ended, "the refused record put the end off"),
                () -> assertEquals(List.of(worker.generationId()), fixture.endedAtUsageLimit,
                        "the attempt ends by the usage limit"),
                () -> assertEquals(WorkerLifecycle.LOST, lifecycleOf(worker), "the worker is no failed start"),
                () -> assertEquals(List.of(), audited(), "no start failure is counted or recorded"),
                () -> assertInstanceOf(WorkerSupervisor.StartOutcome.Started.class, start().getFirst(),
                        "the probe starts at the reset"));
    }

    @ParameterizedTest
    // Contract: a reset two hours ahead holds the role, a past one is a start failure, and the third of these holds it
    @CsvSource({"0, PT2H, USAGE_LIMIT_HELD", "2, PT-1H, ROLE_GUARD_HELD"})
    @DisplayName("a start that waits for its turn gets it only after the hold the ended worker began, and is held")
    void theWaitingStartFindsTheHold(int failuresBefore, Duration toReset, WorkerStartRefusal refusal)
            throws Exception {
        fixture.spacing = new HarnessStartSpacing(HarnessStartSpacing.SPACING_BOUND, () -> {
            spacingRead.countDown();
            return 0L;
        });
        withAStepMeanwhile();
        var first = started();
        for (var count = 0; count < failuresBefore; count++) {
            environment.startGuard().startFailed(first.role(), first.harness(), RuntimeGenerators.words().next());
        }
        spacingRead = new CountDownLatch(1);
        var second = CompletableFuture.supplyAsync(() -> start().getFirst(), Thread::startVirtualThread);
        assertTrue(spacingRead.await(10, TimeUnit.SECONDS), "the second start waits for its turn");
        var waits = new AtomicBoolean();
        meanwhile.set(() -> waits.set(spacingIsReadAgain()));

        exits(first, refusal(SupervisorTestFixture.NOW.plus(toReset)));

        var declined = assertInstanceOf(WorkerSupervisor.StartOutcome.Declined.class, second.get(10, TimeUnit.SECONDS),
                "the waiting start brings no worker");
        assertAll(
                () -> assertTrue(waits.get(), "the turn is not handed on before the hold"),
                () -> assertEquals(refusal, declined.reason(), "the hold of the ended worker counts"),
                () -> assertEquals(1, fixture.starts.size(), "the second worker never spawns"));
    }

    /** @return whether a start still waits for its turn; the repeated reads of the clock show it */
    private boolean spacingIsReadAgain() {
        spacingRead = new CountDownLatch(1);
        try {
            return spacingRead.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            throw new IllegalStateException(interrupted);
        }
    }

    @Test
    @DisplayName("three workers at the limit never reach the start-failure guard")
    void theGuardCountsNone() {
        var workers = List.of(started(), started(), started());

        workers.forEach(worker -> exits(worker, refusal(RESET)));
        fixture.advance(Duration.ofHours(2));

        assertAll(
                () -> assertEquals(List.of("worker_starts_held"), audited(), "no start failure is counted or recorded"),
                () -> assertInstanceOf(WorkerSupervisor.StartOutcome.Started.class, start().getFirst(),
                        "the probe starts at the reset"));
    }

    @Test
    @DisplayName("the probe starts at the reset and not before, one for a whole batch, and its first call ends the hold")
    void theProbeStartsAtTheReset() {
        exits(started(), refusal(RESET));
        fixture.advance(Duration.ofHours(2).minusSeconds(1));
        var before = declined();
        fixture.advance(Duration.ofSeconds(1));
        var request = fixture.freshRequest(role);

        var batch = supervisor.start(List.of(request, request));
        var beside = declined();
        var probe = assertInstanceOf(WorkerSupervisor.StartOutcome.Started.class, batch.getFirst(),
                "the reset admits the probe").generation();
        calls.callHeartbeat(probe.generationId(), fixture.clock.instant());

        assertAll(
                () -> assertEquals(WorkerStartRefusal.USAGE_LIMIT_HELD, before, "one second early nothing starts"),
                () -> assertEquals(1, batch.size(), "one probe starts for the batch"),
                () -> assertEquals(WorkerStartRefusal.USAGE_LIMIT_HELD, beside, "no second start beside the probe"),
                () -> assertInstanceOf(WorkerSupervisor.StartOutcome.Started.class, start().getFirst(),
                        "the probe's first call ends the hold"));
    }

    @Test
    @DisplayName("a probe that reports a later reset renews the hold")
    void aLaterResetRenews() {
        exits(started(), refusal(RESET));
        fixture.advance(Duration.ofHours(2));
        var later = RESET.plus(Duration.ofHours(5));

        exits(started(), refusal(later));
        var held = declined();
        fixture.advance(Duration.ofHours(5));

        assertAll(
                () -> assertEquals(WorkerStartRefusal.USAGE_LIMIT_HELD, held, "the later reset holds the role"),
                () -> assertInstanceOf(WorkerSupervisor.StartOutcome.Started.class, start().getFirst(),
                        "the next probe starts at the later reset"),
                () -> assertEquals(List.of("worker_starts_held", "worker_starts_held"), audited(),
                        "the renewal is recorded"));
    }

    @Test
    @DisplayName("a probe that reports the same reset again is a start failure like any other")
    void theSameResetAgain() {
        exits(started(), refusal(RESET));
        fixture.advance(Duration.ofHours(2));

        var probe = started();
        exits(probe, refusal(RESET));

        assertAll(
                () -> assertEquals(WorkerLifecycle.START_FAILED, lifecycleOf(probe), "the probe failed to start"),
                () -> assertEquals(List.of("worker_starts_held", "worker_start_failed"), audited(),
                        "its end is counted as a start failure"),
                () -> assertInstanceOf(WorkerSupervisor.StartOutcome.Started.class, start().getFirst(),
                        "the hold is over after it"));
    }

    @Test
    @DisplayName("the same line of a worker that submitted its task holds nothing")
    void aSubmittingWorkerHoldsNothing() {
        var worker = running(Worker.HOLDING_ITS_TASK);
        calls.taskClosed(worker.generationId(), supervisor.generation(worker.generationId()).orElseThrow()
                .leasedTask());

        exits(worker, refusal(RESET));

        assertNothingHeld(worker);
    }

    @Test
    @DisplayName("the accepted result of a zero_tool worker holds nothing, before its end is seen and after it")
    void aZeroToolResultHoldsNothing() {
        var early = running(Worker.ZERO_TOOL);
        calls.taskClosed(early.generationId(), RuntimeGenerators.queueTaskIds().next());
        exits(early, refusal(RESET));
        var heldAfterTheEarlyResult = environment.usageLimitHold().inForce();
        var late = started();
        exits(late, refusal(RESET));

        // the protocol refuses a result after the attempt ended; a call that reached it in time takes the hold back
        calls.taskClosed(late.generationId(), RuntimeGenerators.queueTaskIds().next());

        assertAll(
                () -> assertFalse(fixture.endedAtUsageLimit.contains(early.generationId()),
                        "the attempt of the early result is not ended"),
                () -> assertEquals(List.of(), heldAfterTheEarlyResult, "a worker with a result met no limit"),
                () -> assertEquals(List.of(), environment.usageLimitHold().inForce(),
                        "a result accepted later takes the hold back"));
    }

    /** Lets the worker exit at the limit and does the given step between the claim of its end and its hold. */
    private void exitsMeanwhile(WorkerGeneration worker, Runnable step) {
        meanwhile.set(step);
        exits(worker, refusal(RESET));
    }

    @ParameterizedTest
    @EnumSource(value = Worker.class, names = {"HOLDING_ITS_TASK", "ZERO_TOOL"})
    @DisplayName("a result accepted while the output is read holds nothing")
    void aResultWhileTheOutputIsRead(Worker kind) {
        withAStepMeanwhile();
        var worker = running(kind);

        exitsMeanwhile(worker,
                () -> calls.taskClosed(worker.generationId(), RuntimeGenerators.queueTaskIds().next()));

        assertNothingHeld(worker);
    }

    @Test
    @DisplayName("a first call recorded while the output is read is no result, so the limit stays the cause")
    void aFirstCallWhileTheOutputIsRead() {
        withAStepMeanwhile();
        var worker = started();

        exitsMeanwhile(worker, () -> calls.callHeartbeat(worker.generationId(), fixture.clock.instant()));

        assertAll(
                () -> assertEquals(WorkerStartRefusal.USAGE_LIMIT_HELD, declined(), "the next start waits"),
                () -> assertEquals(List.of("worker_starts_held"), audited(), "the end counts as no failed start"));
    }

    @Test
    @DisplayName("a worker the supervisor ended as lost is read for a limit too")
    void aSilentWorkerAtTheLimit() {
        var worker = running(Worker.HOLDING_ITS_TASK);
        ending.end(worker, EndCause.LOST);

        exits(worker, refusal(RESET));

        assertAll(
                () -> assertEquals(WorkerStartRefusal.USAGE_LIMIT_HELD, declined(), "the next start waits"),
                () -> assertEquals(List.of(worker.generationId()), fixture.endedAtUsageLimit,
                        "the attempt ends by the usage limit"));
    }

    @Test
    @DisplayName("a probe that gets no model slot is given back, so the next start is the probe")
    void aProbeWithoutASlot() {
        exits(started(), refusal(RESET));
        fixture.advance(Duration.ofHours(2));
        fixture.grant = false;
        var withoutASlot = declined();
        fixture.grant = true;

        var next = start().getFirst();

        assertAll(
                () -> assertEquals(WorkerStartRefusal.NO_MODEL_SLOT, withoutASlot, "the reset admits the start"),
                () -> assertInstanceOf(WorkerSupervisor.StartOutcome.Started.class, next,
                        "the next start is the probe"));
    }

    @Test
    @DisplayName("a role on another model starts at once, and the model at the limit stays held")
    void anotherModelStartsAtOnce() {
        exits(started(), refusal(RESET));
        var atTheLimit = role;
        role = role.toBuilder().model(role.model() + "-other").build();
        var other = start().getFirst();
        role = atTheLimit;

        assertAll(
                () -> assertInstanceOf(WorkerSupervisor.StartOutcome.Started.class, other,
                        "another configuration is not held"),
                () -> assertEquals(WorkerStartRefusal.USAGE_LIMIT_HELD, declined(), "the first one waits on"));
    }

    @Test
    @DisplayName("one call with two configurations of the role is refused, so neither start passes the other's hold")
    void twoConfigurationsInOneCall() {
        exits(started(), refusal(RESET));
        var held = fixture.freshRequest(role);
        role = role.toBuilder().model(role.model() + "-other").build();
        var requests = List.of(fixture.freshRequest(role), held);
        var before = supervisor.generations().size();

        assertThrows(IllegalArgumentException.class, () -> supervisor.start(requests),
                "one start carries one configuration");

        assertEquals(before, supervisor.generations().size(), "no worker of the call started");
    }

    @ParameterizedTest
    @EnumSource(Worker.class)
    @DisplayName("without a reset ahead every worker ends as it does without the line")
    void everyEndWithoutAReset(Worker kind) {
        var plain = running(kind);
        exits(plain, refusal("null"));
        // Contract: an exit before the first call is a start failure, every other one the loss of its attempt
        var early = kind == Worker.BEFORE_ITS_FIRST_CALL;

        assertAll(
                () -> assertNothingHeld(plain),
                () -> assertEquals(early ? WorkerLifecycle.START_FAILED : WorkerLifecycle.LOST, lifecycleOf(plain),
                        "the worker ends by its own cause"),
                () -> assertEquals(early ? List.of("worker_start_failed") : List.of(), audited(),
                        "a start failure alone is counted"));
    }

    @ParameterizedTest
    // Contract: no reset, one that passed, and one beyond the bound of 604800 s
    @ValueSource(strings = {"null", "1", "99999999999"})
    @DisplayName("a refusal without a reset ahead within the bound leaves the end what it is without the line")
    void aResetThatHoldsNothing(String resetsAt) {
        var worker = started();

        exits(worker, refusal(resetsAt));

        assertAll(
                () -> assertNothingHeld(worker),
                () -> assertEquals(WorkerLifecycle.START_FAILED, lifecycleOf(worker), "the worker failed to start"),
                () -> assertEquals(List.of("worker_start_failed"), audited(), "the failure is counted"));
    }

    @Test
    @DisplayName("a text that mentions a limit holds nothing")
    void aTextHoldsNothing() {
        var worker = started();

        exits(worker, "{\"type\":\"result\",\"result\":\"usage limit reached, resets at %d\"}"
                .formatted(RESET.getEpochSecond()));

        assertNothingHeld(worker);
    }

    @Test
    @DisplayName("a profile that names no such line reads none")
    void aProfileWithoutTheLine() {
        fixture.profileDocument(fixture.baseDocument());
        compose(RoleClass.WRITER);
        var worker = started();

        exits(worker, refusal(RESET));

        assertNothingHeld(worker);
    }

    @Test
    @DisplayName("a worker the runtime ends for a reason of its own holds nothing")
    void anInstructedEndHoldsNothing() {
        var worker = running(Worker.HOLDING_ITS_TASK);
        calls.planPaused(fixture.plan);

        exits(worker, refusal(RESET));

        assertNothingHeld(worker);
    }

    @Test
    @DisplayName("a new enrolment of the harness ends the hold at once")
    void anEnrolmentEndsTheHold() {
        exits(started(), refusal(RESET));

        calls.harnessEnrolled(SupervisorTestFixture.CLIENT);

        assertInstanceOf(WorkerSupervisor.StartOutcome.Started.class, start().getFirst(), "the next start brings a worker");
    }

    private void assertNothingHeld(WorkerGeneration worker) {
        assertAll(
                () -> assertEquals(List.of(), environment.usageLimitHold().inForce(), "no role is held for a limit"),
                () -> assertFalse(audited().contains("worker_starts_held"), "the audit log names no hold"),
                () -> assertFalse(fixture.endedAtUsageLimit.contains(worker.generationId()),
                        "the attempt ends as it does without the line"));
    }

    private WorkerLifecycle lifecycleOf(WorkerGeneration worker) {
        return supervisor.generation(worker.generationId()).orElseThrow().lifecycle();
    }

    private List<String> audited() {
        return fixture.events.getValues().stream().map(AuditEvent::event)
                .filter(event -> event.startsWith("worker_start")).toList();
    }

    private List<WorkerSupervisor.StartOutcome> start() {
        return supervisor.start(List.of(
                roleClass == RoleClass.ZERO_TOOL ? zeroToolRequest() : fixture.freshRequest(role)));
    }

    private WorkerStartRequest zeroToolRequest() {
        return WorkerStartRequest.builder().role(role).workdirKind(LaunchRequest.WorkdirKind.JOB_PRIVATE)
                .stateSkills(List.of()).domainSkills(List.of()).zeroToolPrompt(RuntimeGenerators.words().next())
                .build();
    }

    private WorkerStartRefusal declined() {
        return assertInstanceOf(WorkerSupervisor.StartOutcome.Declined.class, start().getFirst(),
                "the held role starts no worker").reason();
    }

    private WorkerGeneration started() {
        return assertInstanceOf(WorkerSupervisor.StartOutcome.Started.class, start().getFirst(),
                "the role starts a worker").generation();
    }

    /** Lets the worker exit with the given output in its log and runs the pass that observes it. */
    private void exits(WorkerGeneration worker, String output) {
        try {
            var log = jobs.logPath(worker.jobId());
            Files.createDirectories(log.getParent());
            Files.write(log, output.getBytes(StandardCharsets.UTF_8));
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        var running = running(worker);
        try (var transaction = locks.openTransaction()) {
            jobs.writeAhead(transaction, running);
        }
        SettlementStep.fate(jobs, locks).run(settled(running));
        pass.run();
    }

    private SettlementStep.Settled settled(JobRecord running) {
        return new SettlementStep.Settled(running.toBuilder().status(JobRecord.Status.ENDED)
                .fate(JobRecord.Fate.FAILED).outcomeRow(2).spawnedAt(SupervisorTestFixture.NOW)
                .endedAt(SupervisorTestFixture.NOW.plusSeconds(30)).childWallMs(30_000L).exitCode(1L).build(), null);
    }

    private JobRecord running(WorkerGeneration worker) {
        var connected = lifecycleOf(worker) != WorkerLifecycle.STARTING;
        var state = WorkerState.builder().role(worker.role()).configurationDigest(worker.configurationDigest())
                .roleClass(WorkerState.RoleClass.fromWireName(roleClass.wireName()).orElseThrow())
                .form(WorkerState.Form.WARM).harness(worker.harness())
                .harnessVersion("1.5.0").profileSource(WorkerState.ProfileSource.RELEASE)
                .profileDigest("sha256:" + fixture.sha).model(worker.model()).generationId(worker.jobId())
                .workdir(new WorkerState.Workdir(WorkerState.Workdir.Kind.PROJECT_CHECKOUT, null))
                .promptDigest(fixture.sha)
                // Contract: a zero_tool worker has no connection and holds no job token
                .jobTokenSha256(roleClass == RoleClass.ZERO_TOOL ? null : fixture.sha)
                .connectedAt(connected ? SupervisorTestFixture.NOW : null)
                .state(WorkerState.State.WAITING).stateAt(SupervisorTestFixture.NOW).servedTasks(List.of())
                .idleWakeups(0L).contextTokens(WorkerState.ContextTokens.NOT_MEASURED).deliveredSkills(List.of())
                .startFailure(false).build();
        return JobRecord.builder().jobId(worker.jobId()).execution(JobRecord.Execution.PROCESS)
                .scope(new JobRecord.Scope(JobRecord.Scope.Type.PROJECT, null)).worker(WorkerStateCodec.write(state))
                .egress(JobRecord.Egress.UNENFORCED).gitMetadata(JobRecord.GitMetadata.UNENFORCED)
                .budgetKey("worker:implementer").budgetSeconds(60)
                .budgetDerivation(new JobRecord.BudgetDerivation(JobRecord.BudgetDerivation.Kind.FLOOR_DEFAULT, null))
                .status(JobRecord.Status.RUNNING).confinement(JobRecord.Confinement.UNAVAILABLE)
                .createdAt(SupervisorTestFixture.NOW).clampedValues(List.of()).build();
    }
}
