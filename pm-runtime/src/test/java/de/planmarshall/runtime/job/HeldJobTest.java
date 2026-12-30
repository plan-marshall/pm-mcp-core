/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.makeThreadSafe;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import de.planmarshall.core.service.JobRunner;
import de.planmarshall.core.service.JobRunner.CancelCause;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.BudgetDerivation;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.JobRecord.Scope;
import de.planmarshall.core.store.JobRecord.Status;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.ProjectEnrolment.HostToolName;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.ProjectStoreIdentity;
import de.planmarshall.runtime.job.JobEvidence.ParseResult;
import de.planmarshall.runtime.job.SubprocessJobRunner.Supervision;
import de.planmarshall.runtime.log.RuntimeLogMessages.INFO;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;
import de.planmarshall.runtime.metrics.FreeDiskSpaceSink;
import de.planmarshall.runtime.start.RecoveryStep;
import de.planmarshall.runtime.start.ShortDiskStep;

/**
 * A job a short disk holds at its start (PM-EXEC-4). The free space comes from a reader the tests set; everything else is
 * the runner of the product over a fixture project.
 * <p>
 * Contract literals that stay: the modes of the fixture's {@code git}, the arguments of {@code git worktree}, the budget
 * key, the refusal of a changed program and the bounds of a short disk.
 */
@EnabledOnOs(OS.LINUX)
@EnableGeneratorController
@EnableTestLogger
@DisplayName("A job held by a short disk")
class HeldJobTest {

    private static final Duration SETTLE_TIMEOUT = Duration.ofSeconds(20);
    private static final Scope WORKSPACE = new Scope(Scope.Type.WORKSPACE, null);
    private static final Map<String, String> ENVIRONMENT = Map.of("PATH", "/usr/bin:/bin");
    private static final long GIB = 1L << 30;
    private static final long SIZE = 1000 * GIB;
    private static final long SHORT = 4 * GIB;
    private static final long BETWEEN = 6 * GIB;
    private static final long ENOUGH = 8 * GIB;

    private static final String GIT_SCRIPT = """
            #!/bin/sh
            # a build gets the arguments of its egress proxy in front of its own
            case " $* " in
              *" ok "*|*" worktree "*) echo done; exit 0 ;;
            esac
            exit 2
            """;

    private final AtomicReference<Long> free = new AtomicReference<>(SHORT);
    private final AtomicReference<Runnable> onRead = new AtomicReference<>(() -> {
    });
    private final List<FutureTask<?>> passes = new CopyOnWriteArrayList<>();
    private final AtomicReference<Runnable> onceHeld = new AtomicReference<>();
    private final AtomicReference<Runnable> onTransaction = new AtomicReference<>(() -> {
    });
    private DiskSpace space;
    private JobEnrolmentFixture fixture;
    private SubprocessJobRunner runner;

    @BeforeEach
    void setUp() throws IOException {
        fixture = new JobEnrolmentFixture();
        Files.writeString(fixture.tools.get(HostToolName.GIT), GIT_SCRIPT);
        fixture.enrol();
        DiskSpace.Reader reader = createMock(DiskSpace.Reader.class);
        expect(reader.read(anyObject(Path.class))).andAnswer(() -> {
            onRead.get().run();
            if (free.get() < 0) {
                throw new IOException("the space cannot be read");
            }
            return new DiskSpace.Reading("disk", free.get(), SIZE);
        }).anyTimes();
        // a silent disk must not stop the answer for another one inside the mock
        makeThreadSafe(reader, false);
        replay(reader);
        space = new DiskSpace(fixture.base, InstantSource.system(), reader, FreeDiskSpaceSink.NONE);
        runner = SubprocessJobRunner.builder().base(fixture.base).lockManager(locks())
                .pipeline(fixture.pipeline())
                .launcher(new PmExecLauncher(FakePmExec.install(fixture.base.resolve("home"), FakePmExec.Mode.REPORT)))
                .termination(new TerminationProtocol(ProcessGroupSignals.system()))
                .environment((job, jobId) -> ENVIRONMENT).probeEnvironment((candidate, jobId) -> ENVIRONMENT)
                .parser((job, output, cut) -> new ParseResult(output.contains("done"), 0, false, null, null))
                .primitives(request -> Optional.empty())
                .diskSpace(space).supervision(threads())
                .build();
    }

    /** The threads of the runner; the test keeps the passes that a start asks for, so that it can wait for their end. */
    private Supervision threads() {
        Supervision supervision = createMock(Supervision.class);
        supervision.start(anyString(), anyObject(), anyObject());
        expectLastCall().andAnswer(() -> {
            var arguments = getCurrentArguments();
            var name = (String) arguments[0];
            @SuppressWarnings("unchecked")
            var onFailure = (Consumer<Throwable>) arguments[1];
            var task = (Runnable) arguments[2];
            if ("admit-held".equals(name)) {
                var pass = new FutureTask<>(task, null);
                passes.add(pass);
                Supervision.VIRTUAL_THREADS.start(name, onFailure, pass);
            } else {
                Supervision.VIRTUAL_THREADS.start(name, onFailure, task);
            }
            return null;
        }).anyTimes();
        makeThreadSafe(supervision, false);
        replay(supervision);
        return supervision;
    }

    /** Waits for the passes the starts so far have asked for: while one runs, a further call admits nothing itself. */
    private void passesEnd() throws Exception {
        for (var pass : passes) {
            pass.get(SETTLE_TIMEOUT.toSeconds(), TimeUnit.SECONDS);
        }
    }

    /** The locks of the fixture; a test sets what happens when the runner opens its next transaction. */
    private LockManager locks() {
        LockManager locks = createMock(LockManager.class);
        expect(locks.openTransaction()).andAnswer(() -> {
            onTransaction.getAndSet(() -> {
            }).run();
            var transaction = fixture.locks.openTransaction();
            return onceHeld.get() == null ? transaction : watched(transaction);
        }).anyTimes();
        makeThreadSafe(locks, false);
        replay(locks);
        return locks;
    }

    /** A transaction at whose end a test does something once it has recorded a held job. */
    private LockTransaction watched(LockTransaction transaction) {
        LockTransaction watched = createMock(LockTransaction.class);
        watched.acquire(anyObject());
        expectLastCall().andDelegateTo(transaction).anyTimes();
        expect(watched.holds(anyObject())).andDelegateTo(transaction).anyTimes();
        watched.close();
        expectLastCall().andAnswer(() -> {
            transaction.close();
            if (JobRecordStore.ofProject(fixture.base, fixture.project).records().stream()
                    .anyMatch(job -> job.status() == Status.QUEUED)) {
                Optional.ofNullable(onceHeld.getAndSet(null)).ifPresent(Runnable::run);
            }
            return null;
        }).anyTimes();
        makeThreadSafe(watched, false);
        replay(watched);
        return watched;
    }

    @AfterEach
    void tearDown() {
        for (var jobId : runner.runningJobs()) {
            runner.awaitSettled(jobId, SETTLE_TIMEOUT);
        }
        fixture.close();
    }

    private JobRunner.StartResult start(JobId.Kind kind, String budgetKey, String... arguments) {
        return runner.start(new JobRunner.StartRequest<>(kind, WORKSPACE, budgetKey, 60,
                new BudgetDerivation(BudgetDerivation.Kind.FLOOR_DEFAULT, null), fixture.request(
                        fixture.root.toString(), new JobRequest.HostToolCall(HostToolName.GIT, List.of(arguments))),
                null));
    }

    private JobId build() {
        return started(start(JobId.Kind.BUILD, "maven:verify", "ok"));
    }

    private JobId git(String... arguments) {
        return started(start(JobId.Kind.GIT, "git:status", arguments));
    }

    private static JobId started(JobRunner.StartResult result) {
        return assertInstanceOf(JobRunner.StartResult.Started.class, result, "the start answers a job").jobId();
    }

    private JobRecord settled(JobId jobId) {
        return runner.awaitSettled(jobId, SETTLE_TIMEOUT)
                .orElseThrow(() -> new AssertionError("job %s did not settle".formatted(jobId)));
    }

    private Status status(JobId jobId) {
        return JobRecordStore.ofProject(fixture.base, fixture.project).read(jobId).orElseThrow().status();
    }

    @Test
    @DisplayName("a build, a script and a new worktree wait; a removal and another git operation run")
    void holdsWhatWrites() {
        var build = build();
        var script = started(start(JobId.Kind.PROJECT_SCRIPT, "maven:verify", "ok"));
        var add = git("worktree", "add", fixture.beside.resolve("new").toString());

        var removal = settled(git("worktree", "remove", fixture.worktree.toString()));
        var other = settled(git("ok"));

        assertAll(
                () -> assertEquals(List.of(Status.QUEUED, Status.QUEUED, Status.QUEUED),
                        List.of(status(build), status(script), status(add)), "what writes is recorded queued"),
                () -> assertEquals(List.of(build, script, add), runner.heldJobs().stream()
                        .map(SubprocessJobRunner.HeldJob::jobId).toList(), "the held jobs keep their order"),
                () -> assertTrue(runner.runningJobs().isEmpty(), "a held job takes no slot"),
                () -> assertEquals(Fate.SUCCEEDED, removal.fate(), "a removal is never held"),
                () -> assertEquals(Fate.SUCCEEDED, other.fate(), "another git operation is never held"),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.INFO,
                        INFO.JOB_HELD.resolveIdentifierString()));
    }

    @Test
    @DisplayName("the held jobs are admitted in their order once 8 GiB are free, and not between the bounds")
    void admittedWithSpace() throws Exception {
        var first = build();
        var second = build();
        passesEnd();

        free.set(BETWEEN);
        var between = runner.admitHeld();
        free.set(ENOUGH);
        var enough = runner.admitHeld();

        var records = List.of(settled(first), settled(second));
        assertAll(
                () -> assertTrue(between.isEmpty(), "nothing is admitted between the bounds"),
                () -> assertEquals(List.of(first, second), enough, "both are admitted in their order"),
                () -> assertTrue(records.stream().allMatch(entry -> entry.fate() == Fate.SUCCEEDED),
                        "both ran to their end"),
                () -> assertTrue(records.stream().allMatch(entry -> !entry.spawnedAt().isBefore(entry.createdAt())),
                        "the wait lies before the spawn"),
                () -> assertTrue(runner.heldJobs().isEmpty(), "nothing is held any more"));
    }

    @Test
    @DisplayName("the periodic sweep admits the held job once the space is back")
    void admittedBySweep() {
        var held = build();
        try (var transaction = fixture.locks.openTransaction()) {
            new ProjectStore(fixture.base, fixture.project).create(transaction, ProjectStoreIdentity.builder()
                    .projectId(fixture.project).projectRoot(fixture.root.toString()).displayName(fixture.project)
                    .createdAt(Instant.now()).build());
        }
        var step = new ShortDiskStep(fixture.base, () -> List.of(fixture.project), space, runner::admitHeld);

        var whileShort = step.run(fixture.project, Instant.now());
        var waiting = status(held);
        free.set(ENOUGH);
        step.run(fixture.project, Instant.now());

        assertAll(
                () -> assertTrue(space.last().stream()
                        .anyMatch(entry -> fixture.project.equals(entry.projectId())), "the pass read the project's disk"),
                () -> assertEquals(new RecoveryStep.Outcome.Done("short disks: 1, admitted jobs: 0"), whileShort,
                        "the pass found the short disk"),
                () -> assertEquals(Status.QUEUED, waiting, "the pass admits nothing without space"),
                () -> assertEquals(Fate.SUCCEEDED, settled(held).fate(), "the next pass admitted the job"));
    }

    @Test
    @DisplayName("a disk that does not answer while the held jobs are asked for stops no other start")
    void silentDisk() throws Exception {
        var held = build();
        var asked = new CountDownLatch(1);
        var answer = new CountDownLatch(1);
        onRead.set(() -> {
            onRead.set(() -> {
            });
            asked.countDown();
            awaitQuietly(answer);
        });
        var pass = Thread.ofVirtual().start(runner::admitHeld);
        assertTrue(asked.await(SETTLE_TIMEOUT.toSeconds(), TimeUnit.SECONDS), "the pass reads the silent disk");
        free.set(ENOUGH);

        var other = CompletableFuture.supplyAsync(this::build).get(SETTLE_TIMEOUT.toSeconds(), TimeUnit.SECONDS);

        var ran = settled(other);
        var waiting = status(held);
        answer.countDown();
        pass.join();
        assertAll(
                () -> assertEquals(Fate.SUCCEEDED, ran.fate(), "the other job runs meanwhile"),
                () -> assertEquals(Status.QUEUED, waiting, "the held job still waits for its disk"),
                () -> assertEquals(Fate.SUCCEEDED, settled(held).fate(), "the held job is admitted afterwards"));
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(SETTLE_TIMEOUT.toSeconds(), TimeUnit.SECONDS);
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    @DisplayName("a job that starts with space again lets the one that waited go first")
    void earlierJobFirst() {
        var first = build();
        free.set(ENOUGH);

        var second = build();

        assertAll(
                () -> assertEquals(Fate.SUCCEEDED, settled(first).fate(), "the job that waited ran"),
                () -> assertEquals(Fate.SUCCEEDED, settled(second).fate(), "the new job ran as well"),
                () -> assertTrue(runner.heldJobs().isEmpty(), "nobody else had to admit the first"));
    }

    @Test
    @DisplayName("matched control: a space that cannot be read holds nothing")
    void unreadableSpace() {
        free.set(-1L);

        assertEquals(Fate.SUCCEEDED, settled(build()).fate(), "the build runs without a reading");
    }

    @Test
    @DisplayName("a build whose start fails after its record was written is not held, so that a second attempt runs alone")
    void startFailsAtItsEnd() {
        onceHeld.set(() -> {
            throw new UncheckedIOException(new IOException("the lock file is gone"));
        });

        assertThrows(UncheckedIOException.class, this::build, "the start reports the fault");

        assertNull(onceHeld.get(), "the fault came after the record");
        assertEquals(List.of(), runner.heldJobs(), "nobody starts the build later");
    }

    @Test
    @DisplayName("a pass that begins while a job is being recorded as held finds that job")
    void passDuringTheEntry() {
        var pass = new FutureTask<>(runner::admitHeld);
        onceHeld.set(() -> {
            free.set(ENOUGH);
            var passing = Thread.ofPlatform().start(pass);
            while (!pass.isDone() && passing.getState() != Thread.State.WAITING) {
                Thread.onSpinWait();
            }
        });

        var held = build();

        assertEquals(Fate.SUCCEEDED, settled(held).fate(), "the job runs without a further pass");
    }

    @Test
    @DisplayName("a held job that is cancelled settles by its cause, without a process")
    void cancelledWhileHeld() {
        var held = build();

        var cancelled = runner.cancel(held, CancelCause.ENGINE_CANCEL);
        free.set(ENOUGH);
        var admitted = runner.admitHeld();

        var settled = settled(held);
        assertAll(
                () -> assertTrue(cancelled, "the cancel decided the end of the job"),
                () -> assertEquals(Fate.CANCELLED, settled.fate(), "the cause decides the fate"),
                () -> assertNull(settled.spawnedAt(), "no process was started"),
                () -> assertTrue(admitted.isEmpty(), "a cancelled job is not admitted"));
    }

    @Test
    @DisplayName("a pass during a drain looks at no held job, so none is refused that a withdrawal would admit")
    void untouchedDuringTheDrain() throws Exception {
        var held = build();
        var program = fixture.tools.get(HostToolName.GIT);
        Files.writeString(program, GIT_SCRIPT + "# changed");
        free.set(ENOUGH);
        runner.stopAdmitting();

        runner.admitHeld();
        var whileDraining = runner.heldJobs().size();
        Files.writeString(program, GIT_SCRIPT);
        runner.readmit();

        assertAll(
                () -> assertEquals(1, whileDraining, "the job is held on while the runtime drains"),
                () -> assertEquals(Fate.SUCCEEDED, settled(held).fate(), "it runs once the drain is withdrawn"));
    }

    @Test
    @DisplayName("a held job whose program changed while it waited is refused at its admission")
    void examinedAgain() throws Exception {
        var held = build();
        Files.writeString(fixture.tools.get(HostToolName.GIT), GIT_SCRIPT + "# changed");
        free.set(ENOUGH);

        var admitted = runner.admitHeld();

        var settled = settled(held);
        assertAll(
                () -> assertTrue(admitted.isEmpty(), "a refused job is not admitted"),
                () -> assertEquals(Status.REFUSED, settled.status(), "the queued record becomes the refusal"),
                () -> assertEquals("executable_digest_mismatch", settled.refusalReason(), "the refusal names why"),
                () -> assertTrue(runner.heldJobs().isEmpty(), "the refused job does not wait on"));
    }

    @Test
    @DisplayName("a withdrawn drain keeps a held job, and the drain that goes through settles it killed")
    void drain() {
        var kept = build();
        runner.stopAdmitting();
        free.set(ENOUGH);
        var whileDraining = runner.admitHeld();

        runner.readmit();
        var ran = settled(kept);
        free.set(SHORT);
        var ended = build();
        runner.stopAdmitting();
        var settledByDrain = runner.settleQueued();

        assertAll(
                () -> assertTrue(whileDraining.isEmpty(), "a drain admits nothing"),
                () -> assertEquals(Fate.SUCCEEDED, ran.fate(), "the held job survives a withdrawn drain"),
                () -> assertEquals(List.of(ended), settledByDrain, "the drain settles the held job"),
                () -> assertEquals(Fate.KILLED, settled(ended).fate(), "a job queued at the drain is killed"));
    }

    @Test
    @DisplayName("a held job whose store fails waits on and is logged; the job behind it is admitted")
    void failingAdmission() throws Exception {
        var broken = build();
        var next = build();
        passesEnd();
        var file = JobRecordStore.ofProject(fixture.base, fixture.project).recordPath(broken);
        var content = Files.readString(file);
        Files.writeString(file, "{");
        free.set(ENOUGH);

        var admitted = runner.admitHeld();
        Files.writeString(file, content);
        var later = runner.admitHeld();

        assertAll(
                () -> assertEquals(List.of(next), admitted, "the job behind the broken one is admitted"),
                () -> assertEquals(List.of(broken), later, "the job waited on and is admitted later"),
                () -> assertEquals(Fate.SUCCEEDED, settled(broken).fate(), "the job runs to its end"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.HELD_JOB_NOT_ADMITTED.resolveIdentifierString()));
    }

    @Test
    @DisplayName("a start reads its own disks alone; the held jobs are asked for on another thread")
    void startReadsItsOwnDisks() {
        var held = build();
        var caller = Thread.currentThread();
        var readers = new CopyOnWriteArrayList<Thread>();
        onRead.set(() -> readers.add(Thread.currentThread()));
        free.set(ENOUGH);

        var other = build();
        var byCaller = readers.stream().filter(caller::equals).count();

        assertAll(
                () -> assertEquals(2, byCaller, "the project's disk and the machine's are read"),
                () -> assertEquals(Fate.SUCCEEDED, settled(other).fate(), "the new job ran to its end"),
                () -> assertEquals(Fate.SUCCEEDED, settled(held).fate(), "the held job was asked for as well"));
    }

    @Test
    @DisplayName("a cancel that comes while a held job is admitted ends it without a process")
    void cancelledWhileAdmitted() {
        var held = build();
        var answers = new ArrayList<Boolean>();
        free.set(ENOUGH);
        onTransaction.set(() -> {
            answers.add(runner.cancel(held, CancelCause.ENGINE_CANCEL));
            answers.add(runner.cancel(held, CancelCause.DRAIN));
        });

        var admitted = runner.admitHeld();

        var settled = settled(held);
        assertAll(
                () -> assertEquals(List.of(true, false), answers, "the first cancel alone decides the end"),
                () -> assertEquals(Fate.CANCELLED, settled.fate(), "the first cause decides the fate"),
                () -> assertNull(settled.pid(), "no process was started"),
                () -> assertFalse(Files.exists(JobRecordStore.ofProject(fixture.base, fixture.project).logPath(held)),
                        "no launch was tried, so there is no log"),
                () -> assertTrue(admitted.isEmpty(), "a cancelled job counts as not admitted"),
                () -> assertTrue(runner.heldJobs().isEmpty(), "the cancelled job is not held on"));
    }

    @Test
    @DisplayName("a cancel that was accepted while the store failed ends the job at the next pass, whatever holds it")
    void cancelOutlivesFailingStore() throws Exception {
        var held = build();
        var file = JobRecordStore.ofProject(fixture.base, fixture.project).recordPath(held);
        var content = Files.readString(file);
        var accepted = new ArrayList<Boolean>();
        free.set(ENOUGH);
        onTransaction.set(() -> {
            accepted.add(runner.cancel(held, CancelCause.ENGINE_CANCEL));
            write(file, "{");
        });

        var whileFailing = runner.admitHeld();
        var heldOn = runner.heldJobs().size();
        write(file, content);
        free.set(SHORT);
        var later = runner.admitHeld();

        assertAll(
                () -> assertEquals(List.of(true), accepted, "the cancel is accepted during the admission"),
                () -> assertTrue(whileFailing.isEmpty(), "nothing is admitted while the store fails"),
                () -> assertEquals(1, heldOn, "the job waits while its end cannot be recorded"),
                () -> assertTrue(later.isEmpty(), "a cancelled job is not admitted later"),
                () -> assertEquals(Fate.CANCELLED, settled(held).fate(), "the accepted cancel decides the fate"));
    }

    private static void write(Path file, String content) {
        try {
            Files.writeString(file, content);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    @DisplayName("a new worktree is held also behind a global option of git whose value stands apart")
    void newWorktreeBehindOption() {
        var repository = fixture.root.resolve(".git").toString();

        var apart = git("--git-dir", repository, "worktree", "add", fixture.beside.resolve("one").toString());
        var joined = git("--git-dir=" + repository, "worktree", "add", fixture.beside.resolve("two").toString());

        assertEquals(List.of(apart, joined), runner.heldJobs().stream().map(SubprocessJobRunner.HeldJob::jobId).toList(),
                "both forms of the option are held");
    }
}
