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

import static org.easymock.EasyMock.anyLong;
import static org.easymock.EasyMock.anyObject;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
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
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.JobRunner;
import de.planmarshall.core.service.JobRunner.CancelCause;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.BudgetDerivation;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.JobRecord.Scope;
import de.planmarshall.core.store.JobRecord.Status;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.ProjectEnrolment.HostToolName;
import de.planmarshall.runtime.job.JobEvidence.ParseResult;
import de.planmarshall.runtime.job.ProcessGroupSignals.Signal;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;
import de.planmarshall.runtime.metrics.FreeDiskSpaceSink;

/**
 * The end of the wait for a killed process (PM-EXEC-4, PM-ARCH-7). A process in an uninterruptible system call does not
 * end by {@code SIGKILL}: without a bound its job stays {@code running}, holds its slot and holds a drain, and no budget
 * helps, because the budget has expired already. The process of these tests is a real one that no signal reaches, since
 * the signalling primitive answers for a kernel that delivers every signal and ends nothing.
 * <p>
 * Contract literals that stay: the modes of the fixture's {@code git}, the arguments of {@code git worktree}, the reason
 * {@code tree_occupied}, the event {@code process_survived} with its details, the fates and the outcome rows.
 */
@EnabledOnOs(OS.LINUX)
@EnableGeneratorController
@EnableTestLogger
@DisplayName("A process that outlives SIGKILL")
class KillSettleTest {

    private static final Duration SETTLE_TIMEOUT = Duration.ofSeconds(20);

    /** The bound of these tests, so that none of them waits the compiled one. */
    private static final Duration SHORT_SETTLE = Duration.ofMillis(300);
    private static final Scope WORKSPACE = new Scope(Scope.Type.WORKSPACE, null);
    private static final String TREE_OCCUPIED = "tree_occupied";
    private static final Map<String, String> ENVIRONMENT = Map.of("PATH", "/usr/bin:/bin");

    private static final String GIT_SCRIPT = """
            #!/bin/sh
            case "$1" in
              ok|worktree) echo done; exit 0 ;;
              release) while [ ! -e "@RELEASE@" ]; do @SLEEP@ 0.05; done; echo done; exit 0 ;;
            esac
            exit 2
            """;

    private final List<AuditEvent> events = new CopyOnWriteArrayList<>();
    private final AtomicBoolean groupGone = new AtomicBoolean();
    private final List<Long> killed = new CopyOnWriteArrayList<>();
    private final AtomicReference<Runnable> onDiskRead = new AtomicReference<>(() -> {
    });
    private JobEnrolmentFixture fixture;
    private Path home;
    private Path release;
    private SubprocessJobRunner runner;

    @BeforeEach
    void setUp() throws IOException {
        fixture = new JobEnrolmentFixture();
        release = fixture.base.resolve("release");
        Files.writeString(fixture.tools.get(HostToolName.GIT), GIT_SCRIPT
                .replace("@SLEEP@", FakePmExec.tool("sleep").toString()).replace("@RELEASE@", release.toString()));
        fixture.enrol();
        home = FakePmExec.install(fixture.base.resolve("home"), FakePmExec.Mode.REPORT);
    }

    @AfterEach
    void tearDown() throws IOException {
        endTheProcess();
        if (runner != null) {
            for (var jobId : runner.runningJobs()) {
                runner.awaitSettled(jobId, SETTLE_TIMEOUT);
            }
        }
        // a job is settled here before its process ends, and the process waits for a file of the fixture
        killed.stream().flatMap(pid -> ProcessHandle.of(pid).stream()).forEach(KillSettleTest::awaitEnd);
        fixture.close();
    }

    private static void awaitEnd(ProcessHandle process) {
        if (process.onExit().thenApply(_ -> false).completeOnTimeout(true, SETTLE_TIMEOUT.toSeconds(), TimeUnit.SECONDS)
                .join()) {
            process.destroyForcibly();
        }
    }

    private void endTheProcess() throws IOException {
        if (!Files.exists(release)) {
            Files.createFile(release);
        }
    }

    private SubprocessJobRunner runner(TerminationProtocol termination) {
        return runner(termination, events::add);
    }

    private SubprocessJobRunner runner(TerminationProtocol termination, AuditSink audit) {
        return SubprocessJobRunner.builder().base(fixture.base).lockManager(fixture.locks).pipeline(fixture.pipeline())
                .launcher(new PmExecLauncher(home)).termination(termination).environment((job, jobId) -> ENVIRONMENT)
                .probeEnvironment((candidate, jobId) -> ENVIRONMENT)
                .parser((job, output, cut) -> new ParseResult(output.contains("done"), 0, false, null, null))
                .primitives(request -> Optional.empty()).audit(audit).diskSpace(diskSpace()).build();
    }

    /** A disk with space; a test sets what happens while a start reads it. */
    private DiskSpace diskSpace() {
        DiskSpace.Reader reader = createMock(DiskSpace.Reader.class);
        try {
            expect(reader.read(anyObject(Path.class))).andAnswer(() -> {
                onDiskRead.getAndSet(() -> {
                }).run();
                return new DiskSpace.Reading("disk", 500L << 30, 1000L << 30);
            }).anyTimes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        replay(reader);
        return new DiskSpace(fixture.base, InstantSource.system(), reader, FreeDiskSpaceSink.NONE);
    }

    /**
     * A protocol over a kernel that delivers every signal: none reaches a process, and the group answers until the test
     * says that it is gone. The grace period passes on a clock of its own.
     *
     * @param onKill what happens when {@code SIGKILL} is sent
     */
    private TerminationProtocol survivingGroup(Runnable onKill) {
        ProcessGroupSignals signals = createMock(ProcessGroupSignals.class);
        expect(signals.signalGroup(anyLong(), anyObject(Signal.class))).andAnswer(() -> {
            if (getCurrentArguments()[1] == Signal.SIGKILL) {
                killed.add((Long) getCurrentArguments()[0]);
                onKill.run();
            }
            return groupGone.get() ? new ProcessGroupSignals.NoSuchProcess() : new ProcessGroupSignals.Delivered();
        }).anyTimes();
        replay(signals);
        var now = new AtomicReference<>(Instant.now());
        return new TerminationProtocol(signals, now::get,
                duration -> now.updateAndGet(instant -> instant.plus(duration)), SHORT_SETTLE);
    }

    private JobRunner.StartResult git(Path directory, long budgetSeconds, String... arguments) {
        return runner.start(new JobRunner.StartRequest<>(JobId.Kind.GIT, WORKSPACE, "git:status", budgetSeconds,
                new BudgetDerivation(BudgetDerivation.Kind.FLOOR_DEFAULT, null), fixture.request(directory.toString(),
                        new JobRequest.HostToolCall(HostToolName.GIT, List.of(arguments))), null));
    }

    private JobRecord cancelledIn(Path tree) {
        var jobId = started(git(tree, 600, "release"));
        assertTrue(runner.cancel(jobId, CancelCause.ENGINE_CANCEL), "the running job is cancelled by this call");
        return settled(jobId);
    }

    private static JobId started(JobRunner.StartResult result) {
        return assertInstanceOf(JobRunner.StartResult.Started.class, result, "the job should be started").jobId();
    }

    private static String refused(JobRunner.StartResult result) {
        return assertInstanceOf(JobRunner.StartResult.Refused.class, result, "the start should be refused").reason();
    }

    private JobRecord settled(JobId jobId) {
        return runner.awaitSettled(jobId, SETTLE_TIMEOUT)
                .orElseThrow(() -> new AssertionError("job %s did not settle".formatted(jobId)));
    }

    @Test
    @DisplayName("a process that never ends is settled within the bound, without an exit, and its group is audited")
    void settledWithinTheBound() {
        runner = runner(survivingGroup(() -> {
        }));

        var settled = cancelledIn(fixture.worktree);

        var event = events.stream().filter(entry -> "process_survived".equals(entry.event())).findFirst()
                .orElseThrow(() -> new AssertionError("the surviving group was not audited"));
        assertAll(
                () -> assertEquals(Status.ENDED, settled.status(), "the job does not stay running"),
                () -> assertEquals(Fate.CANCELLED, settled.fate(), "the termination decides the fate"),
                () -> assertEquals(2, settled.outcomeRow(), "row 2 decided the engine cancel"),
                () -> assertNull(settled.exitCode(), "no exit was observed, none is recorded"),
                () -> assertNull(settled.signal(), "no ending signal was observed"),
                () -> assertNull(settled.childWallMs(), "the child's wall time was not observed"),
                () -> assertTrue(runner.runningJobs().isEmpty(), "the job holds no slot any more"),
                () -> assertEquals(List.of(settled.pid()), killed, "the job's group was sent SIGKILL once"),
                () -> assertEquals("failed", event.outcome(), "the record states that the end failed"),
                () -> assertEquals(settled.pid(), event.details().get("pid"), "the record names the group"),
                () -> assertEquals(settled.jobId().value(), event.details().get("job_id"),
                        "the record names the job"),
                () -> assertEquals(ProcessHandle.of(settled.pid()).orElseThrow().info().startInstant().orElseThrow()
                        .toString(), event.details().get("process_started_at"), "the record names the start"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.JOB_PROCESS_SURVIVED.resolveIdentifierString()));
    }

    @Test
    @DisplayName("a job over its budget whose process never ends is timed_out")
    void budgetOfAnUnkillableProcess() {
        runner = runner(survivingGroup(() -> {
        }));

        var settled = settled(started(git(fixture.worktree, 1, "release")));

        assertAll(
                () -> assertEquals(Fate.TIMED_OUT, settled.fate(), "the budget decides the fate"),
                () -> assertEquals(3, settled.outcomeRow(), "row 3 decided the expired budget"),
                () -> assertNull(settled.exitCode(), "no exit was observed, none is recorded"));
    }

    @Test
    @DisplayName("a job in the occupied tree and its removal from the checkout are refused")
    void treeIsOccupied() {
        runner = runner(survivingGroup(() -> {
        }));
        cancelledIn(fixture.worktree);

        var second = refused(git(fixture.worktree, 60, "ok"));
        var removal = refused(git(fixture.root, 60, "worktree", "remove", fixture.worktree.toString()));
        var fromInside = refused(git(fixture.root, 60, "-C", fixture.worktree.toString(), "ok"));
        var byOption = refused(git(fixture.root, 60, "--work-tree=" + fixture.worktree, "ok"));
        var byRepository = refused(git(fixture.root, 60, "--git-dir", fixture.root.resolve(".git").toString(), "ok"));
        var move = refused(git(fixture.root, 60, "worktree", "move", fixture.worktree.toString(), "elsewhere"));
        var unplaced = refused(git(fixture.root, 60, "worktree", "remove", "--unknown", "option"));
        var refusals = new ArrayList<>(JobRecordStore.ofProject(fixture.base, fixture.project).records());
        refusals.removeIf(entry -> entry.status() != Status.REFUSED);
        assertAll(
                () -> assertEquals(TREE_OCCUPIED, second, "a second job in the tree is refused"),
                () -> assertEquals(TREE_OCCUPIED, removal, "a removal from the checkout is refused"),
                () -> assertEquals(TREE_OCCUPIED, fromInside, "a job sent into the tree by -C is refused"),
                () -> assertEquals(TREE_OCCUPIED, byOption, "a job sent there by an option is refused"),
                () -> assertEquals(TREE_OCCUPIED, byRepository, "a named repository hides the tree"),
                () -> assertEquals(TREE_OCCUPIED, move, "a move of the tree is refused"),
                () -> assertEquals(TREE_OCCUPIED, unplaced, "a removal nobody can place is refused"),
                () -> assertEquals(7, refusals.size(), "every refused job has its record"),
                () -> assertTrue(refusals.stream().allMatch(entry -> TREE_OCCUPIED.equals(entry.refusalReason())),
                        "every record names the occupied tree"));
    }

    @Test
    @DisplayName("a question about a tree on a mount that does not answer stops no start in another tree")
    void silentMount() throws Exception {
        runner = runner(survivingGroup(() -> {
        }));
        var asked = new CountDownLatch(1);
        var answers = new CountDownLatch(1);
        Path silent = createMock(Path.class);
        makeThreadSafe(silent, false);
        expect(silent.toAbsolutePath()).andReturn(silent).anyTimes();
        expect(silent.normalize()).andReturn(silent).anyTimes();
        expect(silent.toRealPath()).andAnswer(() -> {
            asked.countDown();
            answers.await(SETTLE_TIMEOUT.toSeconds(), TimeUnit.SECONDS);
            return fixture.worktree;
        }).anyTimes();
        replay(silent);

        var question = CompletableFuture.supplyAsync(() -> runner.occupied(silent));
        assertTrue(asked.await(SETTLE_TIMEOUT.toSeconds(), TimeUnit.SECONDS), "the path of the tree is asked for");
        var elsewhere = settled(started(git(fixture.root, 60, "ok")));
        var stillAsked = !question.isDone();
        answers.countDown();

        assertAll(
                () -> assertEquals(Fate.SUCCEEDED, elsewhere.fate(), "the job in the checkout ran"),
                () -> assertTrue(stillAsked, "it ran while the mount did not answer"),
                () -> assertFalse(question.join(), "the tree is free once its path is known"));
    }

    @Test
    @DisplayName("a job elsewhere runs beside an occupied tree, and once the group is gone the tree is free again")
    void treeIsFreed() {
        runner = runner(survivingGroup(() -> {
        }));
        cancelledIn(fixture.worktree);

        var occupied = runner.occupied(fixture.worktree);
        var elsewhere = settled(started(git(fixture.root, 60, "ok")));
        groupGone.set(true);
        var freed = runner.occupied(fixture.worktree);
        var again = settled(started(git(fixture.worktree, 60, "ok")));
        var removed = settled(started(git(fixture.root, 60, "worktree", "remove", fixture.worktree.toString())));

        assertAll(
                () -> assertTrue(occupied, "the runner answers a removal in the same process"),
                () -> assertEquals(Fate.SUCCEEDED, elsewhere.fate(), "a job of the checkout runs all the same"),
                () -> assertFalse(freed, "the tree is free once the group is gone"),
                () -> assertEquals(Fate.SUCCEEDED, again.fate(), "a job in the freed tree runs again"),
                () -> assertEquals(Fate.SUCCEEDED, removed.fate(), "the freed tree can be removed"));
    }

    @Test
    @DisplayName("a tree in which a job runs is occupied, by its real path and by a link, and no other tree is")
    void treeOfARunningJob() throws Exception {
        runner = runner(survivingGroup(() -> {
        }));
        var link = Files.createSymbolicLink(fixture.base.resolve("another-path"), fixture.worktree);
        var before = runner.occupied(fixture.worktree);
        var jobId = started(git(fixture.worktree, 600, "release"));

        var during = runner.occupied(fixture.worktree);
        var linked = runner.occupied(link);
        var elsewhere = runner.occupied(fixture.root);
        endTheProcess();
        settled(jobId);

        assertAll(
                () -> assertFalse(before, "a tree nobody works in is free"),
                () -> assertTrue(during, "the running job occupies its tree"),
                () -> assertTrue(linked, "another path of the tree names it too"),
                () -> assertFalse(elsewhere, "the checkout around the tree is free"),
                () -> assertFalse(runner.occupied(fixture.worktree), "the tree is free after the job"));
    }

    @Test
    @DisplayName("a probe of the occupied checkout is refused without a record")
    void probeOfOccupiedTree() {
        runner = runner(survivingGroup(() -> {
        }));
        cancelledIn(fixture.worktree);
        var program = fixture.tools.get(HostToolName.GIT);
        var entry = new Scope(Scope.Type.ENTRY, "entry-" + Generators.longs(100, 100_000).next());

        var refused = refused(runner.startProbe(new JobRunner.ProbeRequest<>(
                new ProbeCandidate(ProbeCandidate.Kind.SCRIPT,
                        new ProbeCandidate.DigestedFile(program, JobEnrolmentFixture.sha256(program)), null,
                        List.of("ok"), Set.of(0), entry, new ProbeCandidate.CheckoutRoot(fixture.worktree)),
                true)));

        assertAll(
                () -> assertEquals(TREE_OCCUPIED, refused, "the probe is refused for the occupied tree"),
                () -> assertTrue(JobRecordStore.ofEntry(fixture.base, entry.id()).records().isEmpty(),
                        "the refused probe leaves no record"));
    }

    @Test
    @DisplayName("a leader that ends and leaves a descendant leaves its tree occupied, with its exit recorded")
    void onlyADescendantIsLeft() {
        runner = runner(survivingGroup(() -> {
            try {
                endTheProcess();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }));

        var settled = cancelledIn(fixture.worktree);
        var whileTheDescendantLives = refused(git(fixture.worktree, 60, "ok"));
        groupGone.set(true);
        var afterwards = settled(started(git(fixture.worktree, 60, "ok")));

        assertAll(
                () -> assertEquals(Fate.CANCELLED, settled.fate(), "the termination decides the fate"),
                () -> assertEquals(0L, settled.exitCode(), "the exit of the leader was observed"),
                () -> assertEquals(1, events.stream().filter(entry -> "process_survived".equals(entry.event())).count(),
                        "the group is audited though its leader is gone"),
                () -> assertEquals(TREE_OCCUPIED, whileTheDescendantLives, "the descendant occupies the tree"),
                () -> assertEquals(Fate.SUCCEEDED, afterwards.fate(), "the tree is free without the descendant"));
    }

    @Test
    @DisplayName("an audit sink that fails keeps the job neither from its settlement nor the tree from its occupation")
    void failingSink() {
        AuditSink sink = createMock(AuditSink.class);
        sink.append(anyObject());
        expectLastCall().andThrow(new IllegalStateException(Generators.letterStrings(8, 16).next())).once();
        replay(sink);
        runner = runner(survivingGroup(() -> {
        }), sink);

        var settled = cancelledIn(fixture.worktree);

        assertAll(
                () -> assertEquals(Fate.CANCELLED, settled.fate(), "the job is settled by its termination"),
                () -> assertTrue(runner.occupied(fixture.worktree), "the tree is occupied all the same"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.JOB_DESCENDANT_AUDIT_FAILED.resolveIdentifierString()));
    }

    @Test
    @DisplayName("matched control: a process that ends in time leaves neither a note nor an occupied tree")
    void endedInTime() {
        runner = runner(new TerminationProtocol(ProcessGroupSignals.system()));

        var settled = cancelledIn(fixture.worktree);
        var next = settled(started(git(fixture.worktree, 60, "worktree", "list")));

        assertAll(
                () -> assertEquals("SIGTERM", settled.signal(), "the process ended by the first signal"),
                () -> assertTrue(events.isEmpty(), "nothing is audited for a process that ended"),
                () -> assertFalse(runner.occupied(fixture.worktree), "the tree is not occupied"),
                () -> assertEquals(Fate.SUCCEEDED, next.fate(), "the next job of the tree runs"),
                () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN,
                        WARN.JOB_PROCESS_SURVIVED.resolveIdentifierString()));
    }

    @Test
    @DisplayName("a job that was examined before the group was noted does not start beside it")
    void occupiedWhileStarting() {
        runner = runner(survivingGroup(() -> {
        }));
        var first = started(git(fixture.worktree, 600, "release"));
        // the start reads the disk after it looked at the tree
        onDiskRead.set(() -> {
            runner.cancel(first, CancelCause.ENGINE_CANCEL);
            settled(first);
        });

        var second = runner.start(new JobRunner.StartRequest<>(JobId.Kind.BUILD, WORKSPACE, "maven:verify", 60,
                new BudgetDerivation(BudgetDerivation.Kind.FLOOR_DEFAULT, null), fixture.request(
                        fixture.worktree.toString(), new JobRequest.HostToolCall(HostToolName.GIT, List.of("ok"))),
                null));

        assertEquals(TREE_OCCUPIED, refused(second), "the build is refused for the occupied tree");
    }
}
