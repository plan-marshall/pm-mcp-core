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

import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.api.MachinePaths;
import de.planmarshall.api.system.PostStopAction;
import de.planmarshall.api.system.StopAction;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.log.RuntimeLogMessages.INFO;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;
import de.planmarshall.runtime.test.TestBases;

/**
 * The drain of the runtime (doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc, Drain, Stop &amp; Upgrade)
 * with fake participants on a fixed clock, after a real start of steps 1 to 5 on a test base. The phase names, the
 * failure formats and the log texts are the specified contract; the participant names, the jobs, the instant, the
 * drain timeout and the failure messages are generated.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Runtime drain")
class RuntimeDrainTest {

    private Instant now;
    private Clock clock;
    private Duration timeout;
    private String jobs;
    /** The web name sorts before the jobs name, so a drain that sorted its participants is detected. */
    private String web;
    private String lsp;
    private String workers;
    private String job1;
    private String job2;
    private String failure;

    private final List<String> calls = new CopyOnWriteArrayList<>();

    private MachinePaths paths;
    private RuntimeLock lock;

    @BeforeEach
    void start() throws IOException {
        now = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 2_000_000_000L).next());
        clock = Clock.fixed(now, ZoneOffset.UTC);
        timeout = Duration.ofSeconds(Generators.longs(1, DrainTimeout.DEFAULT_SECONDS * 10).next());
        jobs = "jobs-" + CoreGenerators.lowerCaseWords(3, 12).next();
        web = "aweb-" + CoreGenerators.lowerCaseWords(3, 12).next();
        lsp = "lsp-" + CoreGenerators.lowerCaseWords(3, 12).next();
        workers = "workers-" + CoreGenerators.lowerCaseWords(3, 12).next();
        job1 = "job-" + CoreGenerators.lowerCaseWords(3, 12).next();
        job2 = "job2-" + CoreGenerators.lowerCaseWords(3, 12).next();
        failure = Generators.letterStrings(3, 30).next();
        // Fixture path: the prefix of the test base
        paths = new MachinePaths(TestBases.create("pmd"), MachinePaths.Os.current());
        var ready = (StartupSequence.Outcome.Ready) new StartupSequence(paths, System.getProperty("user.name"),
                AuditChainVerification.NONE, _ -> {
                }).run(new SecureRandom());
        lock = ready.lock();
        Files.writeString(paths.runtimeRecord(), "{}");
        Files.createFile(paths.socket(), PosixModes.fileAttribute());
    }

    @AfterEach
    void deleteBase() throws IOException {
        lock.close();
        TestBases.delete(paths.base());
    }

    private RuntimeDrain drain(Duration drainTimeout, DrainParticipant... participants) {
        return new RuntimeDrain(paths, lock, List.of(participants), drainTimeout, clock);
    }

    private void assertFilesRemovedAndLockReleased() {
        assertAll(
                () -> assertFalse(Files.exists(paths.runtimeRecord()), "the runtime record must be removed"),
                () -> assertFalse(Files.exists(paths.runtimeToken()), "the runtime token must be removed"),
                () -> assertFalse(Files.exists(paths.socket(), LinkOption.NOFOLLOW_LINKS),
                        "the runtime socket must be removed"),
                () -> assertFalse(lock.isHeld(), "the singleton lock must be released"));
    }

    private void assertParticipantFailureLogged(String participant, String phase, String message) {
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                WARN.DRAIN_PARTICIPANT_FAILED.resolveIdentifierString());
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                "Drain participant '" + participant + "' failed in " + phase + ": " + message);
    }

    @Test
    @DisplayName("calls the participants in the order of the specification")
    void shouldCallParticipantsInOrder() {
        var first = new FakeParticipant(jobs, true);
        var last = new FakeParticipant(web, true);

        var outcome = drain(timeout, first, last).drain();

        var deadline = now.plus(timeout);
        assertAll(
                () -> assertEquals(List.of(jobs + " stopAdmitting", jobs + " endIdle", web + " stopAdmitting",
                        web + " endIdle", jobs + " awaitQuiet " + deadline, web + " awaitQuiet " + deadline,
                        jobs + " close", web + " close"), calls, "the phases must run in the specified order"),
                () -> assertEquals(new RuntimeDrain.Outcome(0, List.of(jobs, web), List.of(), List.of()), outcome,
                        "both participants must have ended within time"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                        INFO.RUNTIME_DRAIN_STARTED.resolveIdentifierString()),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                        "Runtime drain started, drain timeout " + timeout.toSeconds() + " seconds"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                        INFO.RUNTIME_DRAINED.resolveIdentifierString()),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                        "Runtime drained: [" + jobs + ", " + web + "] ended, [] terminated, exit code 0"),
                () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, RuntimeDrain.class));
    }

    @Test
    @DisplayName("a participant quiet before the deadline is not terminated")
    void shouldNotTerminateQuietParticipant() {
        var participant = new FakeParticipant(jobs, true, job1);

        var outcome = drain(timeout, participant).drain();

        assertAll(
                () -> assertFalse(calls.contains(jobs + " terminateRemaining"),
                        "a quiet participant must not be terminated"),
                () -> assertEquals(List.of(), outcome.terminated(), "nothing must be terminated after a quiet drain"),
                () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN,
                        WARN.DRAIN_TIMEOUT_EXPIRED.resolveIdentifierString()));
    }

    @Test
    @DisplayName("on expiry only the participants that are not quiet are terminated")
    void shouldTerminateOnExpiry() {
        var busy = new FakeParticipant(jobs, false, job1, job2);
        var quiet = new FakeParticipant(lsp, true);

        var outcome = drain(timeout, busy, quiet).drain();

        assertAll(
                () -> assertTrue(calls.contains(jobs + " terminateRemaining"),
                        "the busy participant must be terminated"),
                () -> assertFalse(calls.contains(lsp + " terminateRemaining"),
                        "the quiet participant must not be terminated"),
                () -> assertTrue(calls.indexOf(jobs + " terminateRemaining") < calls.indexOf(jobs + " close"),
                        "the termination must come before the close"),
                () -> assertEquals(List.of(lsp), outcome.ended(), "only the quiet participant has ended"),
                () -> assertEquals(List.of(job1, job2), outcome.terminated(), "both jobs must be terminated"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.DRAIN_TIMEOUT_EXPIRED.resolveIdentifierString()),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        "Drain timeout of " + timeout.toSeconds() + " seconds expired, terminating what still runs"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                        "Runtime drained: [" + lsp + "] ended, [" + job1 + ", " + job2 + "] terminated, exit code 0"));
    }

    @Test
    @DisplayName("a participant that terminated a part names it as terminated and the rest as a failure")
    void shouldReportAnIncompleteTermination() throws Exception {
        DrainParticipant partial = createNiceMock(DrainParticipant.class);
        expect(partial.name()).andReturn(jobs).anyTimes();
        expect(partial.running()).andReturn(Optional.of(List.of())).anyTimes();
        expect(partial.terminateRemaining())
                .andThrow(new IncompleteTerminationException(List.of(job1), List.of(job2)));
        replay(partial);
        var ended = List.of(job1);
        List<String> nothing = List.of();

        var outcome = drain(timeout, partial).drain();

        assertAll(
                () -> assertEquals(List.of(job1), outcome.terminated(), "only what was terminated is named so"),
                () -> assertEquals(List.of(jobs + " terminateRemaining: not terminated: " + job2), outcome.failures(),
                        "what was not terminated is a failure"),
                () -> assertParticipantFailureLogged(jobs, "terminateRemaining", "not terminated: " + job2),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new IncompleteTerminationException(ended, nothing),
                        "a termination without a failure is refused"));
        assertFilesRemovedAndLockReleased();
    }

    @Test
    @DisplayName("a timeout of 0 terminates at once without waiting")
    void shouldTerminateAtOnceForZeroTimeout() {
        var first = new FakeParticipant(jobs, true, job1);
        var second = new FakeParticipant(lsp, true);

        var outcome = drain(Duration.ZERO, first, second).drain();

        assertAll(
                () -> assertTrue(calls.stream().noneMatch(call -> call.contains("awaitQuiet")),
                        "a timeout of 0 must not wait for quiet"),
                () -> assertTrue(calls.containsAll(List.of(jobs + " terminateRemaining", lsp + " terminateRemaining")),
                        "every participant must be terminated at once"),
                () -> assertEquals(List.of(job1), outcome.terminated(), "the running job must be terminated"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                        "Runtime drain started, drain timeout 0 seconds"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        "Drain timeout of 0 seconds expired"));
    }

    @Test
    @DisplayName("removes the runtime record, the token and the socket and releases the singleton lock")
    void shouldRemoveFilesAndReleaseLock() throws Exception {
        drain(timeout, new FakeParticipant(jobs, true)).drain();

        assertFilesRemovedAndLockReleased();
        try (var next = RuntimeLock.tryAcquire(paths.runtimeLock()).orElseThrow()) {
            assertTrue(next.isHeld(), "the next runtime must acquire the singleton lock");
        }
    }

    @Test
    @DisplayName("a second drain waits for the first and returns its outcome without calling a participant again")
    void shouldDrainOnce() {
        var participant = new FakeParticipant(jobs, true);
        var drain = drain(timeout, participant);
        assertFalse(drain.isDraining(), "the runtime must not drain before the drain");

        var first = drain.drain();
        var callsAfterFirst = List.copyOf(calls);
        var second = drain.drain();

        assertAll(
                () -> assertSame(first, second, "the second drain must return the first outcome"),
                () -> assertEquals(callsAfterFirst, calls, "the second drain must not call a participant"),
                () -> assertTrue(drain.isDraining(), "the runtime must count as draining afterwards"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                        INFO.RUNTIME_DRAIN_STARTED.resolveIdentifierString()));
    }

    @Test
    @DisplayName("a failing participant is recorded, and the drain still removes the files and releases the lock")
    void shouldCompleteDespiteFailingParticipant() {
        var failing = new FakeParticipant(workers, true) {
            @Override
            public void stopAdmitting() throws IOException {
                super.stopAdmitting();
                throw new IOException(failure);
            }
        };

        var outcome = drain(timeout, failing, new FakeParticipant(web, true)).drain();

        assertAll(
                () -> assertEquals(List.of(workers + " stopAdmitting: " + failure), outcome.failures(),
                        "the failure of the participant must be recorded"),
                () -> assertEquals(RuntimeDrain.EXIT_DRAINED, outcome.exitCode(), "the drain must exit with code 0"),
                () -> assertTrue(calls.contains(web + " close"), "the other participant must still be closed"),
                () -> assertParticipantFailureLogged(workers, "stopAdmitting", failure));
        assertFilesRemovedAndLockReleased();
    }

    @ParameterizedTest(name = "unchecked failure in {0}")
    @ValueSource(strings = {"stopAdmitting", "endIdle", "awaitQuiet", "terminateRemaining", "close"})
    @DisplayName("an unchecked failure of a participant is recorded, and the drain still removes the files and releases "
            + "the lock (the specified phases are the cases)")
    void shouldCompleteDespiteUncheckedFailure(String phase) {
        var failing = new ThrowingParticipant(workers, phase);

        var outcome = drain(timeout, failing, new FakeParticipant(web, true)).drain();

        assertAll(
                () -> assertEquals(List.of(workers + " " + phase + ": " + failure + " " + phase), outcome.failures(),
                        "the unchecked failure must be recorded"),
                () -> assertEquals(RuntimeDrain.EXIT_DRAINED, outcome.exitCode(), "the drain must exit with code 0"),
                () -> assertTrue(calls.contains(web + " close"), "the other participant must still be closed"),
                () -> assertParticipantFailureLogged(workers, phase, failure + " " + phase));
        assertFilesRemovedAndLockReleased();
    }

    @Test
    @DisplayName("a drain that ends exceptionally still removes the files and releases the lock, and every caller gets "
            + "the cause")
    void shouldTellEveryCallerTheCauseOfAnExceptionalEnd() {
        var broken = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                throw new IllegalStateException(failure);
            }
        };
        var drain = new RuntimeDrain(paths, lock, List.of(new FakeParticipant(jobs, true)), timeout, broken);

        var first = assertThrows(CompletionException.class, drain::drain, "the first caller must get the failure");
        var second = assertThrows(CompletionException.class, drain::drain, "the second caller must get the failure");

        assertAll(
                () -> assertInstanceOf(IllegalStateException.class, first.getCause(),
                        "the cause must be the failure of the clock"),
                () -> assertSame(first.getCause(), second.getCause(), "both callers must get the same cause"));
        assertFilesRemovedAndLockReleased();
    }

    @Test
    @DisplayName("a concurrent drain waits for the running drain and gets its outcome, an unchecked failure included")
    void shouldNotLeaveConcurrentCallerWaiting() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var waiting = new FakeParticipant(jobs, true) {
            @Override
            public boolean awaitQuiet(Instant deadline) {
                entered.countDown();
                awaitUninterruptibly(release);
                return true;
            }
        };
        var broken = new FakeParticipant(lsp, true) {
            @Override
            public void close() {
                throw new IllegalStateException(failure);
            }
        };
        var drain = drain(timeout, waiting, broken);
        var firstOutcome = new AtomicReference<RuntimeDrain.Outcome>();
        var first = Thread.ofPlatform().start(() -> firstOutcome.set(drain.drain()));
        assertTrue(entered.await(10, TimeUnit.SECONDS), "the first drain must reach the wait for quiet");

        var second = CompletableFuture.supplyAsync(drain::drain);
        release.countDown();
        first.join(Duration.ofSeconds(10));

        var secondOutcome = second.get(10, TimeUnit.SECONDS);
        assertAll(
                () -> assertSame(firstOutcome.get(), secondOutcome, "both callers must get the same outcome"),
                () -> assertEquals(List.of(lsp + " close: " + failure), secondOutcome.failures(),
                        "the unchecked close failure must be recorded"),
                () -> assertFalse(lock.isHeld(), "the singleton lock must be released"),
                () -> assertParticipantFailureLogged(lsp, "close", failure));
    }

    private static void awaitUninterruptibly(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    @DisplayName("leaves the merge-queue and review-bot lease stores byte-identical (PM-WATCH-RUN-6)")
    void shouldLeaveProviderLeasesInPlace() throws Exception {
        var seeded = ProviderLeaseStores.seed(paths.base());

        drain(Duration.ZERO, new FakeParticipant(jobs, false, job1)).drain();

        ProviderLeaseStores.assertUnchanged(seeded);
    }

    @Test
    @DisplayName("a deadline beyond the last representable instant waits until that instant instead of failing")
    void shouldSaturateDeadlineOfFarFutureClock() {
        var farFuture = Clock.fixed(Instant.MAX.minusSeconds(Generators.longs(1, 3600).next()), ZoneOffset.UTC);
        var participant = new FakeParticipant(jobs, true);
        var drain = new RuntimeDrain(paths, lock, List.of(participant), Duration.ofSeconds(DrainTimeout.MAX_SECONDS),
                farFuture);

        var outcome = drain.drain();

        assertAll(
                () -> assertTrue(calls.contains(jobs + " awaitQuiet " + Instant.MAX),
                        "the deadline must saturate at Instant.MAX"),
                () -> assertEquals(List.of(), outcome.failures(), "the far deadline must not fail the drain"),
                () -> assertFalse(lock.isHeld(), "the singleton lock must be released"));
    }

    @Test
    @DisplayName("refuses a negative drain timeout")
    void shouldRefuseNegativeTimeout() {
        var participants = List.<DrainParticipant>of();
        var negative = Duration.ofSeconds(-Generators.longs(1, DrainTimeout.MAX_SECONDS).next());

        assertThrows(IllegalArgumentException.class,
                () -> new RuntimeDrain(paths, lock, participants, negative, clock),
                "a negative drain timeout must be refused");
    }

    @Test
    @DisplayName("a stop with now skips the wait and terminates what runs at once")
    void stopNowSkipsTheWait() {
        var participant = new FakeParticipant(jobs, true, job1);
        var drain = new RuntimeDrain(paths, lock, List.of(participant), timeout, clock,
                RuntimeDrain.Ask.operator(StopAction.NOW, PostStopAction.EXIT));

        var outcome = drain.drain();

        assertAll(
                () -> assertTrue(calls.stream().noneMatch(call -> call.contains("awaitQuiet")),
                        "a stop with now must not wait for quiet"),
                () -> assertEquals(List.of(job1), outcome.terminated(), "the running job must be terminated"),
                () -> assertEquals(List.of(), outcome.ended(), "no participant ends within the wait"),
                () -> assertFalse(outcome.withdrawn(), "a completed stop now is not withdrawn"));
        assertFilesRemovedAndLockReleased();
    }

    @Test
    @DisplayName("a withdrawable drain returns to running, readmits work and records one withdrawal")
    void withdrawReadmitsWork() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var participant = new FakeParticipant(jobs, true) {
            @Override
            public boolean awaitQuiet(Instant deadline) throws InterruptedException {
                calls.add(name + " awaitQuiet");
                entered.countDown();
                release.await(10, TimeUnit.SECONDS);
                return true;
            }
        };
        var drain = new RuntimeDrain(paths, lock, List.of(participant), timeout, clock,
                RuntimeDrain.Ask.operator(StopAction.DRAIN, PostStopAction.EXIT));
        var outcome = new AtomicReference<RuntimeDrain.Outcome>();
        var thread = Thread.ofVirtual().start(() -> outcome.set(drain.drain()));
        assertTrue(entered.await(10, TimeUnit.SECONDS), "the drain must reach the wait for quiet");

        var withdrawal = drain.withdraw();
        thread.join(TimeUnit.SECONDS.toMillis(10));

        assertAll(
                () -> assertTrue(withdrawal.withdrawn(), "the operator drain must be withdrawable"),
                () -> assertEquals(1, drain.withdrawals(), "one withdrawal must be recorded"),
                () -> assertFalse(drain.isDraining(), "the runtime must return to running"),
                () -> assertTrue(outcome.get().withdrawn(), "the drain outcome must name the withdrawal"),
                () -> assertEquals(1, calls.stream().filter(call -> call.equals(jobs + " readmit")).count(),
                        "every participant must readmit once"),
                () -> assertFalse(calls.contains(jobs + " close"), "a withdrawn drain must not close participants"),
                () -> assertTrue(Files.exists(paths.runtimeRecord()), "the runtime record must stay in place"),
                () -> assertTrue(lock.isHeld(), "the singleton lock must stay held"),
                () -> assertEquals(RuntimeDrain.NOT_WITHDRAWABLE, drain.withdraw().reason(),
                        "a second withdrawal must be refused"));
        release.countDown();
    }

    @Test
    @DisplayName("a withdrawal whose readmit fails returns to running and names the failed participant")
    void withdrawWithFailedReadmitReturnsToRunning() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var participant = new FakeParticipant(jobs, true) {
            @Override
            public boolean awaitQuiet(Instant deadline) throws InterruptedException {
                calls.add(name + " awaitQuiet");
                entered.countDown();
                release.await(10, TimeUnit.SECONDS);
                return true;
            }

            @Override
            public void readmit() throws IOException {
                calls.add(name + " readmit");
                throw new IOException(failure);
            }
        };
        var drain = new RuntimeDrain(paths, lock, List.of(participant), timeout, clock,
                RuntimeDrain.Ask.operator(StopAction.DRAIN, PostStopAction.EXIT));
        var outcome = new AtomicReference<RuntimeDrain.Outcome>();
        var thread = Thread.ofVirtual().start(() -> outcome.set(drain.drain()));
        assertTrue(entered.await(10, TimeUnit.SECONDS), "the drain must reach the wait for quiet");

        var withdrawal = drain.withdraw();
        release.countDown();
        thread.join(TimeUnit.SECONDS.toMillis(10));

        assertAll("the failed readmit",
                () -> assertTrue(withdrawal.withdrawn(), "the runtime must return to running"),
                () -> assertEquals(RuntimeDrain.READMIT_FAILED, withdrawal.reason(),
                        "the withdrawal names the failed readmit"),
                () -> assertEquals(List.of(jobs), withdrawal.failedReadmit(),
                        "the withdrawal names the failed participant"),
                () -> assertFalse(drain.isDraining(), "the runtime must return to running"),
                () -> assertTrue(outcome.get().withdrawn(), "the drain outcome names the withdrawal"),
                () -> assertTrue(Files.exists(paths.runtimeRecord()), "the runtime record must stay in place"),
                () -> assertTrue(lock.isHeld(), "the singleton lock must stay held"));
    }

    @Test
    @DisplayName("a drain asked by signal or service manager refuses withdrawal as not_withdrawable")
    void signalDrainIsNotWithdrawable() throws Exception {
        var signal = blockedDrain(RuntimeDrain.Ask.signal());
        var service = blockedDrain(RuntimeDrain.Ask.serviceManager());

        var signalWithdrawal = signal.drain.withdraw();
        var serviceWithdrawal = service.drain.withdraw();
        signal.drain.cutNow();
        service.drain.cutNow();
        signal.thread.join(TimeUnit.SECONDS.toMillis(10));
        service.thread.join(TimeUnit.SECONDS.toMillis(10));

        assertAll(
                () -> assertFalse(signalWithdrawal.withdrawn(), "a signal drain cannot be withdrawn"),
                () -> assertEquals(RuntimeDrain.NOT_WITHDRAWABLE, signalWithdrawal.reason(),
                        "the signal refusal names not_withdrawable"),
                () -> assertFalse(serviceWithdrawal.withdrawn(), "a service drain cannot be withdrawn"),
                () -> assertEquals(RuntimeDrain.NOT_WITHDRAWABLE, serviceWithdrawal.reason(),
                        "the service refusal names not_withdrawable"),
                () -> assertEquals(0, signal.drain.withdrawals(), "a refused withdrawal records none"),
                () -> assertEquals(0, service.drain.withdrawals(), "a refused withdrawal records none"));
    }

    @Test
    @DisplayName("a drain whose stop has already begun refuses withdrawal as not_withdrawable")
    void stoppingDrainIsNotWithdrawable() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var participant = new FakeParticipant(jobs, false, job1) {
            @Override
            public List<String> terminateRemaining() {
                calls.add(name + " terminateRemaining");
                entered.countDown();
                awaitUninterruptibly(release);
                return List.of(job1);
            }
        };
        var drain = new RuntimeDrain(paths, lock, List.of(participant), Duration.ZERO, clock,
                RuntimeDrain.Ask.operator(StopAction.DRAIN, PostStopAction.EXIT));
        var thread = Thread.ofVirtual().start(drain::drain);
        assertTrue(entered.await(10, TimeUnit.SECONDS), "the drain must reach the termination");
        var withdrawal = drain.withdraw();
        release.countDown();
        thread.join(TimeUnit.SECONDS.toMillis(10));

        assertAll(
                () -> assertFalse(withdrawal.withdrawn(), "a stopping drain cannot be withdrawn"),
                () -> assertEquals(RuntimeDrain.NOT_WITHDRAWABLE, withdrawal.reason(),
                        "the refusal names not_withdrawable"),
                () -> assertEquals(0, drain.withdrawals(), "a refused withdrawal records none"));
    }

    @Test
    @DisplayName("a stop with now during a drain cuts that drain's wait")
    void cutNowDuringDrainCutsTheWait() throws Exception {
        var entered = new CountDownLatch(1);
        var participant = new FakeParticipant(jobs, true, job1) {
            @Override
            public boolean awaitQuiet(Instant deadline) throws InterruptedException {
                calls.add(name + " awaitQuiet");
                entered.countDown();
                new CountDownLatch(1).await(10, TimeUnit.SECONDS);
                return true;
            }
        };
        var drain = new RuntimeDrain(paths, lock, List.of(participant), timeout, clock,
                RuntimeDrain.Ask.operator(StopAction.DRAIN, PostStopAction.EXIT));
        var outcome = new AtomicReference<RuntimeDrain.Outcome>();
        var thread = Thread.ofVirtual().start(() -> outcome.set(drain.drain()));
        assertTrue(entered.await(10, TimeUnit.SECONDS), "the drain must reach the wait for quiet");

        var cut = drain.cutNow();
        thread.join(TimeUnit.SECONDS.toMillis(10));

        assertAll(
                () -> assertTrue(cut, "the cut must reach the running drain"),
                () -> assertEquals(List.of(job1), outcome.get().terminated(), "the running job must be terminated"),
                () -> assertEquals(0, outcome.get().ended().size(), "no participant ends within the cut wait"),
                () -> assertFalse(drain.withdraw().withdrawn(), "a cut drain is no longer withdrawable"));
        assertFilesRemovedAndLockReleased();
    }

    @Test
    @DisplayName("an unreadable participant makes the running list incomplete and holds no drain up")
    void unreadableParticipantMakesTheListIncompleteAndHoldsNoDrainUp() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var item = new DrainParticipant.Running(DrainParticipant.Kind.JOB, job1, "plan:fix-relay");
        var readable = new FakeParticipant(jobs, true) {
            @Override
            public Optional<List<Running>> running() {
                return Optional.of(List.of(item));
            }

            @Override
            public boolean awaitQuiet(Instant deadline) throws InterruptedException {
                calls.add(jobs + " awaitQuiet " + deadline);
                entered.countDown();
                release.await(10, TimeUnit.SECONDS);
                return true;
            }
        };
        var unreadable = new FakeParticipant(lsp, true) {
            @Override
            public Optional<List<Running>> running() {
                return Optional.empty();
            }
        };
        var drain = new RuntimeDrain(paths, lock, List.of(readable, unreadable), timeout, clock,
                RuntimeDrain.Ask.operator(StopAction.DRAIN, PostStopAction.EXIT));
        var outcome = new AtomicReference<RuntimeDrain.Outcome>();
        var thread = Thread.ofVirtual().start(() -> outcome.set(drain.drain()));
        assertTrue(entered.await(10, TimeUnit.SECONDS), "the drain must reach the wait for quiet");
        var during = drain.lifecycle("1.0.0").draining();
        release.countDown();
        thread.join(TimeUnit.SECONDS.toMillis(10));

        assertAll(
                () -> assertEquals(List.of(item), during.running(), "the readable participant's work is listed"),
                () -> assertEquals(1, during.runningTotal(), "the total counts the readable work"),
                () -> assertTrue(during.runningIncomplete(), "the list is marked incomplete"),
                () -> assertEquals(List.of(jobs, lsp), outcome.get().ended(),
                        "the unreadable participant holds no drain up"));
    }

    @Test
    @DisplayName("a participant whose running throws counts as unreadable, logs once, and every phase still runs")
    void throwingRunningCountsAsUnreadable() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var item = new DrainParticipant.Running(DrainParticipant.Kind.JOB, job1, "plan:fix-relay");
        var readable = new FakeParticipant(jobs, true) {
            @Override
            public Optional<List<Running>> running() {
                return Optional.of(List.of(item));
            }

            @Override
            public boolean awaitQuiet(Instant deadline) throws InterruptedException {
                calls.add(jobs + " awaitQuiet " + deadline);
                entered.countDown();
                release.await(10, TimeUnit.SECONDS);
                return true;
            }
        };
        var unreadable = new FakeParticipant(lsp, true) {
            @Override
            public Optional<List<Running>> running() {
                throw new IllegalStateException(failure);
            }
        };
        var drain = new RuntimeDrain(paths, lock, List.of(readable, unreadable), timeout, clock,
                RuntimeDrain.Ask.operator(StopAction.DRAIN, PostStopAction.EXIT));
        var outcome = new AtomicReference<RuntimeDrain.Outcome>();
        var thread = Thread.ofVirtual().start(() -> outcome.set(drain.drain()));
        assertTrue(entered.await(10, TimeUnit.SECONDS), "the drain must reach the wait for quiet");
        var during = drain.lifecycle("1.0.0").draining();
        release.countDown();
        thread.join(TimeUnit.SECONDS.toMillis(10));

        assertAll("a participant whose running throws",
                () -> assertEquals(List.of(item), during.running(), "the readable work is listed"),
                () -> assertTrue(during.runningIncomplete(), "the list is marked incomplete"),
                () -> assertEquals(List.of(jobs, lsp), outcome.get().ended(), "every participant ends"),
                () -> assertTrue(called(jobs, "stopAdmitting") && called(jobs, "endIdle")
                        && called(jobs, "awaitQuiet") && called(jobs, "close"),
                        "every phase runs for the other participant"),
                () -> assertTrue(called(lsp, "stopAdmitting") && called(lsp, "endIdle")
                        && called(lsp, "awaitQuiet") && called(lsp, "close"),
                        "every phase runs for the participant whose running threw"),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.DRAIN_PARTICIPANT_UNREADABLE.format(lsp, failure)));
    }

    @Test
    @DisplayName("a listener that never returns leaves the drain to end and the state readable")
    void blockingListenerLeavesDrainEndAndStateReadable() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var listenerEntered = new CountDownLatch(1);
        var releaseListener = new CountDownLatch(1);
        var item = new DrainParticipant.Running(DrainParticipant.Kind.JOB, job1, "plan:fix-relay");
        var items = new AtomicReference<List<DrainParticipant.Running>>(List.of());
        var participant = new FakeParticipant(jobs, true) {
            @Override
            public Optional<List<Running>> running() {
                return Optional.of(items.get());
            }

            @Override
            public boolean awaitQuiet(Instant deadline) throws InterruptedException {
                entered.countDown();
                release.await(10, TimeUnit.SECONDS);
                return true;
            }
        };
        var nanos = new AtomicLong();
        var drain = new RuntimeDrain(paths, lock, List.of(participant), timeout, clock,
                RuntimeDrain.Ask.operator(StopAction.DRAIN, PostStopAction.EXIT), nanos::get);
        drain.setListener(_ -> {
            listenerEntered.countDown();
            try {
                releaseListener.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException _) {
                Thread.currentThread().interrupt();
            }
        });
        var outcome = new AtomicReference<RuntimeDrain.Outcome>();
        var drainThread = Thread.ofVirtual().start(() -> outcome.set(drain.drain()));
        assertTrue(entered.await(10, TimeUnit.SECONDS), "the drain must reach the wait for quiet");
        items.set(List.of(item));
        nanos.set(1_000_000_000L);
        var pollThread = Thread.ofVirtual().start(drain::pollRunning);
        assertTrue(listenerEntered.await(10, TimeUnit.SECONDS), "the listener must be called");

        release.countDown();
        drainThread.join(TimeUnit.SECONDS.toMillis(10));
        var state = assertTimeoutPreemptively(Duration.ofSeconds(2), () -> drain.lifecycle("1.0.0"),
                "the state is readable while the listener blocks");
        releaseListener.countDown();
        pollThread.join(TimeUnit.SECONDS.toMillis(10));

        assertAll("a blocking listener at the drain end",
                () -> assertFalse(drainThread.isAlive(), "the drain ends while the listener blocks"),
                () -> assertTrue(outcome.get() != null && outcome.get().ended().contains(jobs),
                        "the drain records its outcome while the listener blocks"),
                () -> assertTrue(calls.contains(jobs + " close"), "the participant closed while the listener blocks"),
                () -> assertEquals(RuntimeLifecycle.State.STOPPING, state.state(),
                        "the state is readable while the listener blocks"));
    }

    @Test
    @DisplayName("a listener that blocks holds up neither a withdrawal nor a read of the state")
    void blockingListenerHoldsUpNeitherWithdrawalNorState() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var listenerEntered = new CountDownLatch(1);
        var releaseListener = new CountDownLatch(1);
        var item = new DrainParticipant.Running(DrainParticipant.Kind.JOB, job1, "plan:fix-relay");
        var items = new AtomicReference<List<DrainParticipant.Running>>(List.of());
        var participant = new FakeParticipant(jobs, true) {
            @Override
            public Optional<List<Running>> running() {
                return Optional.of(items.get());
            }

            @Override
            public boolean awaitQuiet(Instant deadline) throws InterruptedException {
                entered.countDown();
                release.await(10, TimeUnit.SECONDS);
                return true;
            }
        };
        var nanos = new AtomicLong();
        var drain = new RuntimeDrain(paths, lock, List.of(participant), timeout, clock,
                RuntimeDrain.Ask.operator(StopAction.DRAIN, PostStopAction.EXIT), nanos::get);
        drain.setListener(_ -> {
            listenerEntered.countDown();
            try {
                releaseListener.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException _) {
                Thread.currentThread().interrupt();
            }
        });
        var drainThread = Thread.ofVirtual().start(drain::drain);
        assertTrue(entered.await(10, TimeUnit.SECONDS), "the drain must reach the wait for quiet");
        items.set(List.of(item));
        nanos.set(1_000_000_000L);
        var pollThread = Thread.ofVirtual().start(drain::pollRunning);
        assertTrue(listenerEntered.await(10, TimeUnit.SECONDS), "the listener must be called");

        var state = assertTimeoutPreemptively(Duration.ofSeconds(2), () -> drain.lifecycle("1.0.0"),
                "the state is readable while the listener blocks");
        var withdrawal = assertTimeoutPreemptively(Duration.ofSeconds(2), drain::withdraw,
                "the withdrawal succeeds while the listener blocks");
        release.countDown();
        releaseListener.countDown();
        drainThread.join(TimeUnit.SECONDS.toMillis(10));
        pollThread.join(TimeUnit.SECONDS.toMillis(10));

        assertAll("a blocking listener at a withdrawal",
                () -> assertEquals(RuntimeLifecycle.State.DRAINING, state.state(),
                        "the state is readable while the listener blocks"),
                () -> assertTrue(withdrawal.withdrawn(), "the withdrawal succeeds while the listener blocks"),
                () -> assertTrue(calls.contains(jobs + " readmit"), "the participant readmits on the withdrawal"));
    }

    @Test
    @DisplayName("the interval between announcements is measured on a clock that does not go backwards")
    void announcementIntervalUsesMonotonicClock() throws Exception {
        var instant = new AtomicReference<>(now);
        var moving = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return instant.get();
            }
        };
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var item = new DrainParticipant.Running(DrainParticipant.Kind.JOB, job1, "plan:fix-relay");
        var items = new AtomicReference<List<DrainParticipant.Running>>(List.of());
        var participant = new FakeParticipant(jobs, true) {
            @Override
            public Optional<List<Running>> running() {
                return Optional.of(items.get());
            }

            @Override
            public boolean awaitQuiet(Instant deadline) throws InterruptedException {
                entered.countDown();
                release.await(10, TimeUnit.SECONDS);
                return true;
            }
        };
        var changes = new CopyOnWriteArrayList<RuntimeLifecycle.Draining>();
        var nanos = new AtomicLong();
        var drain = new RuntimeDrain(paths, lock, List.of(participant), timeout, moving,
                RuntimeDrain.Ask.operator(StopAction.DRAIN, PostStopAction.EXIT), nanos::get);
        drain.setListener(changes::add);
        var thread = Thread.ofVirtual().start(drain::drain);
        assertTrue(entered.await(10, TimeUnit.SECONDS), "the drain must reach the wait for quiet");

        items.set(List.of(item));
        instant.set(now.plusSeconds(3_600));
        nanos.set(500_000_000L);
        drain.pollRunning();
        var afterHalfSecond = changes.size();
        instant.set(now.minusSeconds(3_600));
        nanos.set(1_000_000_000L);
        drain.pollRunning();
        var afterSecond = changes.size();
        release.countDown();
        thread.join(TimeUnit.SECONDS.toMillis(10));

        assertAll("the monotonic announcement interval",
                () -> assertEquals(0, afterHalfSecond, "half a second is held back whatever the wall clock says"),
                () -> assertEquals(1, afterSecond, "a full monotonic second announces despite the wall clock"));
    }

    @Test
    @DisplayName("the listener is told of a changed running list at most once a second and never after the end")
    void listenerIsToldOfChangesAtMostOnceASecond() throws Exception {
        var instant = new AtomicReference<>(now);
        var mutable = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return instant.get();
            }
        };
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var first = new DrainParticipant.Running(DrainParticipant.Kind.JOB, job1, "plan:fix-relay");
        var second = new DrainParticipant.Running(DrainParticipant.Kind.TASK, job2, null);
        var items = new AtomicReference<List<DrainParticipant.Running>>(List.of(first));
        var participant = new FakeParticipant(jobs, true) {
            @Override
            public Optional<List<Running>> running() {
                return Optional.of(items.get());
            }

            @Override
            public boolean awaitQuiet(Instant deadline) throws InterruptedException {
                entered.countDown();
                release.await(10, TimeUnit.SECONDS);
                return true;
            }
        };
        var changes = new CopyOnWriteArrayList<RuntimeLifecycle.Draining>();
        var nanos = new AtomicLong();
        var drain = new RuntimeDrain(paths, lock, List.of(participant), timeout, mutable,
                RuntimeDrain.Ask.operator(StopAction.DRAIN, PostStopAction.EXIT), nanos::get);
        drain.setListener(changes::add);
        var thread = Thread.ofVirtual().start(drain::drain);
        assertTrue(entered.await(10, TimeUnit.SECONDS), "the drain must reach the wait for quiet");

        items.set(List.of(first, second));
        instant.set(now.plusSeconds(1));
        nanos.set(1_000_000_000L);
        drain.pollRunning();
        instant.set(now.plusMillis(1_500));
        nanos.set(1_500_000_000L);
        items.set(List.of());
        drain.pollRunning();
        var afterThrottle = changes.size();
        instant.set(now.plusSeconds(2));
        nanos.set(2_000_000_000L);
        drain.pollRunning();
        var afterSecondChange = changes.size();
        release.countDown();
        thread.join(TimeUnit.SECONDS.toMillis(10));
        items.set(List.of(first));
        instant.set(now.plusSeconds(30));
        nanos.set(30_000_000_000L);
        drain.pollRunning();

        assertAll("the list listener",
                () -> assertEquals(1, afterThrottle, "the changed list is announced once"),
                () -> assertEquals(2, changes.getFirst().running().size(), "the first change lists both items"),
                () -> assertTrue(changes.getFirst().running().contains(second), "the new item is listed"),
                () -> assertEquals(2, afterSecondChange, "a change within a second is held back"),
                () -> assertEquals(2, changes.size(), "no announcement follows the end of the drain"));
    }

    @Test
    @DisplayName("a failed announcement is logged, retried, and does not end the drain")
    void failedAnnouncementIsLoggedAndRetried() throws Exception {
        var instant = new AtomicReference<>(now);
        var testClock = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return instant.get();
            }
        };
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var first = new DrainParticipant.Running(DrainParticipant.Kind.JOB, job1, "plan:fix-relay");
        var second = new DrainParticipant.Running(DrainParticipant.Kind.TASK, job2, null);
        var items = new AtomicReference<List<DrainParticipant.Running>>(List.of(first));
        var participant = new FakeParticipant(jobs, true) {
            @Override
            public Optional<List<Running>> running() {
                return Optional.of(items.get());
            }

            @Override
            public boolean awaitQuiet(Instant deadline) throws InterruptedException {
                entered.countDown();
                release.await(10, TimeUnit.SECONDS);
                return true;
            }
        };
        var announced = new CopyOnWriteArrayList<RuntimeLifecycle.Draining>();
        var listenerCalls = new AtomicInteger();
        var announcedOnce = new CountDownLatch(1);
        var nanos = new AtomicLong();
        var drain = new RuntimeDrain(paths, lock, List.of(participant), timeout, testClock,
                RuntimeDrain.Ask.operator(StopAction.DRAIN, PostStopAction.EXIT), nanos::get);
        drain.setListener(changed -> {
            if (listenerCalls.incrementAndGet() == 1) {
                throw new IllegalStateException(failure);
            }
            announced.add(changed);
            announcedOnce.countDown();
        });
        var thread = Thread.ofVirtual().start(drain::drain);
        assertTrue(entered.await(10, TimeUnit.SECONDS), "the drain must reach the wait for quiet");

        items.set(List.of(first, second));
        instant.set(now.plusSeconds(1));
        nanos.set(1_000_000_000L);
        assertTrue(announcedOnce.await(10, TimeUnit.SECONDS), "the watcher retries the failed announcement");
        release.countDown();
        thread.join(TimeUnit.SECONDS.toMillis(10));

        assertAll("a failed running-list announcement",
                () -> assertEquals(2, listenerCalls.get(), "the listener is called twice"),
                () -> assertEquals(1, announced.size(), "the retry announces the changed list"),
                () -> assertEquals(2, announced.getFirst().running().size(), "the retried list holds both items"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.RUNNING_LIST_ANNOUNCEMENT_FAILED.format(failure)));
    }

    @Test
    @DisplayName("a snapshot read during an earlier drain cannot replace the next drain's baseline")
    void staleSnapshotDoesNotReplaceTheNextBaseline() throws Exception {
        var instant = new AtomicReference<>(now);
        var testClock = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return instant.get();
            }
        };
        var first = new DrainParticipant.Running(DrainParticipant.Kind.JOB, job1, "plan:fix-relay");
        var second = new DrainParticipant.Running(DrainParticipant.Kind.JOB, job2, "plan:fix-relay");
        var items = new AtomicReference<List<DrainParticipant.Running>>(List.of(first));
        var staleThread = new AtomicReference<Thread>();
        var runningEntered = new CountDownLatch(1);
        var runningRelease = new CountDownLatch(1);
        var awaitEntered = new AtomicReference<>(new CountDownLatch(1));
        var awaitRelease = new AtomicReference<>(new CountDownLatch(1));
        var participant = new FakeParticipant(jobs, true) {
            @Override
            public Optional<List<Running>> running() {
                var snapshot = items.get();
                if (Thread.currentThread() == staleThread.get()) {
                    runningEntered.countDown();
                    try {
                        if (!runningRelease.await(10, TimeUnit.SECONDS)) {
                            return Optional.empty();
                        }
                    } catch (InterruptedException _) {
                        Thread.currentThread().interrupt();
                        return Optional.empty();
                    }
                }
                return Optional.of(snapshot);
            }

            @Override
            public boolean awaitQuiet(Instant deadline) throws InterruptedException {
                awaitEntered.get().countDown();
                return awaitRelease.get().await(10, TimeUnit.SECONDS);
            }
        };
        var changes = new CopyOnWriteArrayList<RuntimeLifecycle.Draining>();
        var nanos = new AtomicLong();
        var drain = new RuntimeDrain(paths, lock, List.of(participant), timeout, testClock,
                RuntimeDrain.Ask.operator(StopAction.DRAIN, PostStopAction.EXIT), nanos::get);
        drain.setListener(changes::add);
        var threadA = Thread.ofVirtual().start(drain::drain);
        assertTrue(awaitEntered.get().await(10, TimeUnit.SECONDS), "the first drain must reach its wait");

        var stale = Thread.ofVirtual().start(() -> {
            staleThread.set(Thread.currentThread());
            drain.pollRunning();
        });
        assertTrue(runningEntered.await(10, TimeUnit.SECONDS), "the stale poll must read the running list");
        assertTrue(drain.withdraw().withdrawn(), "the first drain is withdrawn");
        threadA.join(TimeUnit.SECONDS.toMillis(10));

        awaitEntered.set(new CountDownLatch(1));
        awaitRelease.set(new CountDownLatch(1));
        items.set(List.of(first, second));
        var threadB = Thread.ofVirtual().start(drain::drain);
        assertTrue(awaitEntered.get().await(10, TimeUnit.SECONDS), "the second drain must reach its wait");
        instant.set(now.plusSeconds(1));
        nanos.set(1_000_000_000L);
        runningRelease.countDown();
        stale.join(TimeUnit.SECONDS.toMillis(10));
        var afterStale = changes.size();
        items.set(List.of(first));
        instant.set(now.plusSeconds(2));
        nanos.set(2_000_000_000L);
        drain.pollRunning();
        var afterActual = changes.size();
        awaitRelease.get().countDown();
        threadB.join(TimeUnit.SECONDS.toMillis(10));

        assertAll("the stale snapshot of the withdrawn drain",
                () -> assertEquals(0, afterStale, "the stale snapshot changes nothing"),
                () -> assertEquals(1, afterActual, "the real change is announced"),
                () -> assertEquals(List.of(first), changes.getFirst().running(),
                        "the announcement carries the shorter list"));
    }

    @Test
    @DisplayName("two running jobs and a task are listed, the list gets shorter as they end and the listener is told")
    void runningListShowsTwoJobsAndATaskAndGetsShorter() throws Exception {
        var instant = new AtomicReference<>(now);
        var mutable = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return instant.get();
            }
        };
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var task = new DrainParticipant.Running(DrainParticipant.Kind.TASK, lsp, null);
        var first = new DrainParticipant.Running(DrainParticipant.Kind.JOB, job1, "plan-" + web);
        var second = new DrainParticipant.Running(DrainParticipant.Kind.JOB, job2, "plan-" + lsp);
        var jobItems = new AtomicReference<List<DrainParticipant.Running>>(List.of(first, second));
        var taskItems = new AtomicReference<List<DrainParticipant.Running>>(List.of(task));
        var jobParticipant = new FakeParticipant(jobs, true) {
            @Override
            public Optional<List<Running>> running() {
                return Optional.of(jobItems.get());
            }

            @Override
            public boolean awaitQuiet(Instant deadline) throws InterruptedException {
                entered.countDown();
                release.await(10, TimeUnit.SECONDS);
                return true;
            }
        };
        var taskParticipant = new FakeParticipant(workers, true) {
            @Override
            public Optional<List<Running>> running() {
                return Optional.of(taskItems.get());
            }
        };
        var changes = new CopyOnWriteArrayList<RuntimeLifecycle.Draining>();
        var nanos = new AtomicLong();
        var drain = new RuntimeDrain(paths, lock, List.of(jobParticipant, taskParticipant), timeout, mutable,
                RuntimeDrain.Ask.operator(StopAction.DRAIN, PostStopAction.EXIT), nanos::get);
        drain.setListener(changes::add);
        var thread = Thread.ofVirtual().start(drain::drain);
        assertTrue(entered.await(10, TimeUnit.SECONDS), "the drain must reach the wait for quiet");
        var before = drain.lifecycle("1.0.0").draining();

        jobItems.set(List.of(second));
        instant.set(now.plusSeconds(1));
        nanos.set(1_000_000_000L);
        drain.pollRunning();
        var after = drain.lifecycle("1.0.0").draining();
        release.countDown();
        thread.join(TimeUnit.SECONDS.toMillis(10));

        assertAll("the running list",
                () -> assertEquals(3, before.running().size(), "two jobs and a task are listed"),
                () -> assertEquals(3, before.runningTotal(), "the full count is three"),
                () -> assertFalse(before.runningIncomplete(), "no participant is unreadable"),
                () -> assertEquals(List.of(DrainParticipant.Kind.JOB, DrainParticipant.Kind.JOB,
                                DrainParticipant.Kind.TASK), before.running().stream()
                                .map(DrainParticipant.Running::kind).toList(),
                        "the list sorts jobs before tasks"),
                () -> assertEquals(2, after.running().size(), "the list gets shorter as a job ends"),
                () -> assertTrue(after.running().containsAll(List.of(second, task)),
                        "the ended job is gone and the rest stays"),
                () -> assertEquals(1, changes.size(), "the listener is told of the shorter list"),
                () -> assertEquals(after.running(), changes.getFirst().running(),
                        "the listener receives the shorter list"));
    }

    private record Blocked(RuntimeDrain drain, Thread thread) {
    }

    private Blocked blockedDrain(RuntimeDrain.Ask ask) throws InterruptedException {
        var entered = new CountDownLatch(1);
        var participant = new FakeParticipant(jobs, true) {
            @Override
            public boolean awaitQuiet(Instant deadline) throws InterruptedException {
                entered.countDown();
                new CountDownLatch(1).await(10, TimeUnit.SECONDS);
                return true;
            }
        };
        var drain = new RuntimeDrain(paths, lock, List.of(participant), timeout, clock, ask);
        var thread = Thread.ofVirtual().start(drain::drain);
        assertTrue(entered.await(10, TimeUnit.SECONDS), "the drain must reach the wait for quiet");
        return new Blocked(drain, thread);
    }

    /** A participant that notes every call in {@link #calls}. */
    private boolean called(String name, String phase) {
        return calls.stream().anyMatch(call -> call.startsWith(name + " " + phase));
    }

    private class FakeParticipant implements DrainParticipant {

        final String name;
        private final boolean quiet;
        private final List<String> running;

        FakeParticipant(String name, boolean quiet, String... running) {
            this.name = name;
            this.quiet = quiet;
            this.running = List.of(running);
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public Optional<List<Running>> running() {
            return Optional.of(List.of());
        }

        @Override
        public void stopAdmitting() throws IOException {
            calls.add(name + " stopAdmitting");
        }

        @Override
        public void endIdle() {
            calls.add(name + " endIdle");
        }

        @Override
        public void readmit() throws IOException {
            calls.add(name + " readmit");
        }

        @Override
        public boolean awaitQuiet(Instant deadline) throws InterruptedException {
            calls.add(name + " awaitQuiet " + deadline);
            return quiet;
        }

        @Override
        public List<String> terminateRemaining() {
            calls.add(name + " terminateRemaining");
            return running;
        }

        @Override
        public void close() {
            calls.add(name + " close");
        }
    }

    /** A participant that is never quiet and throws an unchecked exception in one phase. */
    private class ThrowingParticipant extends FakeParticipant {

        private final String failingPhase;

        ThrowingParticipant(String name, String failingPhase) {
            super(name, false, job1);
            this.failingPhase = failingPhase;
        }

        private void failIn(String phase) {
            if (failingPhase.equals(phase)) {
                throw new IllegalStateException(failure + " " + phase);
            }
        }

        @Override
        public void stopAdmitting() throws IOException {
            super.stopAdmitting();
            failIn("stopAdmitting");
        }

        @Override
        public void endIdle() {
            super.endIdle();
            failIn("endIdle");
        }

        @Override
        public boolean awaitQuiet(Instant deadline) throws InterruptedException {
            var quiet = super.awaitQuiet(deadline);
            failIn("awaitQuiet");
            return quiet;
        }

        @Override
        public List<String> terminateRemaining() {
            var running = super.terminateRemaining();
            failIn("terminateRemaining");
            return running;
        }

        @Override
        public void close() {
            super.close();
            failIn("close");
        }
    }
}
