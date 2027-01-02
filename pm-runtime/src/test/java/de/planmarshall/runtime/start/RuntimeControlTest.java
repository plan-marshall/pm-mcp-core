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
import static org.easymock.EasyMock.capture;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.makeThreadSafe;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.easymock.Capture;
import org.easymock.CaptureType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.api.MachinePaths;
import de.planmarshall.api.event.EventName;
import de.planmarshall.api.system.PostStopAction;
import de.planmarshall.api.system.StopAction;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.runtime.test.TestBases;

/**
 * The operator's acts stop, withdraw and restart (doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc,
 * Drain, Stop &amp; Upgrade; Store Schemas § Machine State Records): each act checks the operator-channel privilege,
 * appends its operator audit record with the channel, and announces its runtime-wide event once; an unprivileged act is
 * refused with no record, no announcement and no state change. The generated channel details and clock instant are the
 * test's draws; the event names and detail keys are the contract.
 */
@EnableGeneratorController
@DisplayName("Runtime control")
class RuntimeControlTest {

    private static final String CLI = "cli";
    private static final String RUNTIME_STOP_REQUESTED = "runtime_stop_requested";
    private static final String RUNTIME_STOP_WITHDRAWN = "runtime_stop_withdrawn";

    private Instant now;
    private Clock clock;
    private Duration timeout;
    private String device;
    private MachinePaths paths;
    private RuntimeLock lock;

    @BeforeEach
    void start() throws IOException {
        now = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 2_000_000_000L).next());
        clock = Clock.fixed(now, ZoneOffset.UTC);
        timeout = Duration.ofSeconds(Generators.longs(1, 600).next());
        device = Generators.letterStrings(4, 12).next();
        // Fixture path: the prefix of the test base
        paths = new MachinePaths(TestBases.create("pmd"), MachinePaths.Os.current());
        var ready = (StartupSequence.Outcome.Ready) new StartupSequence(paths, System.getProperty("user.name"),
                AuditChainVerification.NONE, _ -> {
                }).run(new SecureRandom());
        lock = ready.lock();
    }

    @AfterEach
    void deleteBase() throws IOException {
        lock.close();
        TestBases.delete(paths.base());
    }

    @Test
    @DisplayName("a privileged stop appends the stop record with its channel and announces draining once")
    void stopRecordsAndAnnounces() throws Exception {
        var closed = new CountDownLatch(1);
        var participant = quietParticipant(closed);
        AuditSink audit = createMock(AuditSink.class);
        Capture<AuditEvent> captured = newCapture(CaptureType.ALL);
        audit.append(capture(captured));
        expectLastCall();
        RuntimeControl.EventAnnouncer events = createMock(RuntimeControl.EventAnnouncer.class);
        events.announce(EventName.RUNTIME_DRAINING);
        expectLastCall();
        RuntimeControl.OperatorChannelCheck privilege = createMock(RuntimeControl.OperatorChannelCheck.class);
        expect(privilege.permitted(new RuntimeControl.Caller(CLI, null))).andReturn(true);
        replay(audit, events, privilege);
        var drain = new RuntimeDrain(paths, lock, List.of(participant), timeout, clock);
        var control = new RuntimeControl(drain, audit, events, privilege);

        var result = control.stop(new RuntimeControl.Caller(CLI, null), StopAction.DRAIN, PostStopAction.EXIT);
        awaitClosed(closed);

        var event = captured.getValue();
        assertAll(
                () -> assertTrue(result.accepted(), "the privileged stop must be accepted"),
                () -> assertNull(result.refusal(), "an accepted act carries no refusal"),
                () -> assertEquals(RUNTIME_STOP_REQUESTED, event.event(), "the event is runtime_stop_requested"),
                () -> assertEquals(AuditEvent.CATEGORY_OPERATOR, event.category(), "the record is operator"),
                () -> assertEquals(CLI, event.details().get(AuditEvent.DETAIL_CHANNEL),
                        "the record carries the channel"),
                () -> assertEquals("drain", event.details().get("when"), "the record carries when"),
                () -> assertEquals("exit", event.details().get("then"), "the record carries then"));
        verify(audit, events, privilege, participant);
    }

    @Test
    @DisplayName("a privileged stop with now announces stopping once and carries the web device")
    void stopNowAnnouncesStopping() throws Exception {
        var closed = new CountDownLatch(1);
        var participant = quietParticipant(closed);
        AuditSink audit = createMock(AuditSink.class);
        Capture<AuditEvent> captured = newCapture(CaptureType.ALL);
        audit.append(capture(captured));
        expectLastCall();
        RuntimeControl.EventAnnouncer events = createMock(RuntimeControl.EventAnnouncer.class);
        events.announce(EventName.RUNTIME_STOPPING);
        expectLastCall();
        RuntimeControl.OperatorChannelCheck privilege = createMock(RuntimeControl.OperatorChannelCheck.class);
        // Contract literal: the operator channel wire name.
        expect(privilege.permitted(new RuntimeControl.Caller("web", device))).andReturn(true);
        replay(audit, events, privilege);
        var drain = new RuntimeDrain(paths, lock, List.of(participant), timeout, clock);
        var control = new RuntimeControl(drain, audit, events, privilege);

        var result = control.stop(new RuntimeControl.Caller("web", device), StopAction.NOW, PostStopAction.EXIT);
        awaitClosed(closed);

        var event = captured.getValue();
        assertAll(
                () -> assertTrue(result.accepted(), "the privileged stop must be accepted"),
                () -> assertEquals("web", event.details().get(AuditEvent.DETAIL_CHANNEL),
                        "the record carries the web channel"),
                () -> assertEquals(device, event.details().get(AuditEvent.DETAIL_DEVICE_ID),
                        "the record carries the paired device"),
                () -> assertEquals("now", event.details().get("when"), "the record carries when now"));
        verify(audit, events, privilege, participant);
    }

    @Test
    @DisplayName("an unprivileged stop is refused with no record, no event and no state change")
    void unprivilegedStopIsRefused() {
        AuditSink audit = createMock(AuditSink.class);
        RuntimeControl.EventAnnouncer events = createMock(RuntimeControl.EventAnnouncer.class);
        RuntimeControl.OperatorChannelCheck privilege = createMock(RuntimeControl.OperatorChannelCheck.class);
        expect(privilege.permitted(new RuntimeControl.Caller(CLI, null))).andReturn(false);
        DrainParticipant participant = createMock(DrainParticipant.class);
        replay(audit, events, privilege, participant);
        var drain = new RuntimeDrain(paths, lock, List.of(participant), timeout, clock);
        var control = new RuntimeControl(drain, audit, events, privilege);

        var result = control.stop(new RuntimeControl.Caller(CLI, null), StopAction.NOW, PostStopAction.EXIT);

        assertAll(
                () -> assertFalse(result.accepted(), "the unprivileged stop must be refused"),
                () -> assertEquals(RuntimeControl.NOT_PRIVILEGED, result.refusal(),
                        "the refusal names not_privileged"),
                () -> assertFalse(drain.isDraining(), "the drain must not change state"));
        verify(audit, events, privilege, participant);
    }

    @Test
    @DisplayName("a privileged restart records the ask with then restart and announces draining once")
    void restartRecordsAndAnnounces() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var closed = new CountDownLatch(1);
        DrainParticipant participant = createMock(DrainParticipant.class);
        makeThreadSafe(participant, false);
        expect(participant.name()).andReturn("jobs").anyTimes();
        expect(participant.running()).andReturn(Optional.of(List.of())).anyTimes();
        participant.stopAdmitting();
        expectLastCall();
        participant.endIdle();
        expectLastCall();
        expect(participant.awaitQuiet(anyObject(Instant.class))).andAnswer(() -> {
            entered.countDown();
            release.await(10, TimeUnit.SECONDS);
            return true;
        });
        participant.close();
        expectLastCall().andAnswer(() -> {
            closed.countDown();
            return null;
        });
        AuditSink audit = createMock(AuditSink.class);
        Capture<AuditEvent> captured = newCapture(CaptureType.ALL);
        audit.append(capture(captured));
        expectLastCall();
        RuntimeControl.EventAnnouncer events = createMock(RuntimeControl.EventAnnouncer.class);
        events.announce(EventName.RUNTIME_DRAINING);
        expectLastCall();
        RuntimeControl.OperatorChannelCheck privilege = createMock(RuntimeControl.OperatorChannelCheck.class);
        expect(privilege.permitted(new RuntimeControl.Caller(CLI, null))).andReturn(true);
        replay(audit, events, privilege, participant);
        var drain = new RuntimeDrain(paths, lock, List.of(participant), timeout, clock);
        var control = new RuntimeControl(drain, audit, events, privilege);

        var result = control.restart(new RuntimeControl.Caller(CLI, null), StopAction.DRAIN);
        assertTrue(entered.await(10, TimeUnit.SECONDS), "the restart must start its drain");
        var during = drain.lifecycle("1.0.0");
        release.countDown();
        awaitClosed(closed);

        var event = captured.getValue();
        assertAll(
                () -> assertTrue(result.accepted(), "the privileged restart must be accepted"),
                () -> assertEquals(RUNTIME_STOP_REQUESTED, event.event(), "the event is runtime_stop_requested"),
                () -> assertEquals("drain", event.details().get("when"), "the record carries when"),
                () -> assertEquals("restart", event.details().get("then"), "the record carries then restart"),
                () -> assertEquals(PostStopAction.RESTART, during.draining().then(),
                        "the lifecycle names restart as what follows"));
        verify(audit, events, privilege, participant);
    }

    @Test
    @DisplayName("a privileged withdraw records the withdrawal with its channel and announces it once")
    void withdrawRecordsAndAnnounces() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        DrainParticipant participant = createMock(DrainParticipant.class);
        expect(participant.name()).andReturn("jobs").anyTimes();
        expect(participant.running()).andReturn(Optional.of(List.of())).anyTimes();
        participant.stopAdmitting();
        expectLastCall();
        participant.endIdle();
        expectLastCall();
        expect(participant.awaitQuiet(anyObject(Instant.class))).andAnswer(() -> {
            entered.countDown();
            release.await(10, TimeUnit.SECONDS);
            return true;
        });
        participant.readmit();
        expectLastCall();
        AuditSink audit = createMock(AuditSink.class);
        Capture<AuditEvent> captured = newCapture(CaptureType.ALL);
        audit.append(capture(captured));
        expectLastCall();
        RuntimeControl.EventAnnouncer events = createMock(RuntimeControl.EventAnnouncer.class);
        events.announce(EventName.RUNTIME_DRAIN_WITHDRAWN);
        expectLastCall();
        RuntimeControl.OperatorChannelCheck privilege = createMock(RuntimeControl.OperatorChannelCheck.class);
        var caller = new RuntimeControl.Caller(CLI, null);
        expect(privilege.permitted(caller)).andReturn(true);
        replay(audit, events, privilege, participant);
        var drain = new RuntimeDrain(paths, lock, List.of(participant), timeout, clock,
                RuntimeDrain.Ask.operator(StopAction.DRAIN, PostStopAction.EXIT));
        var control = new RuntimeControl(drain, audit, events, privilege);
        var thread = Thread.ofVirtual().start(drain::drain);
        assertTrue(entered.await(10, TimeUnit.SECONDS), "the drain must reach the wait for quiet");

        var result = control.withdraw(caller);
        release.countDown();
        thread.join(TimeUnit.SECONDS.toMillis(10));

        var event = captured.getValue();
        assertAll(
                () -> assertTrue(result.accepted(), "the privileged withdrawal must be accepted"),
                () -> assertEquals(RUNTIME_STOP_WITHDRAWN, event.event(), "the record is runtime_stop_withdrawn"),
                () -> assertEquals(CLI, event.details().get(AuditEvent.DETAIL_CHANNEL),
                        "the record carries the channel"),
                () -> assertFalse(drain.isDraining(), "the withdrawn runtime is running again"));
        verify(audit, events, privilege, participant);
    }

    @Test
    @DisplayName("a withdrawal whose readmit fails records and announces the failed participant")
    void withdrawWithFailedReadmitRecordsAndAnnounces() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var participantName = Generators.letterStrings(3, 12).next();
        var readmitFailure = Generators.letterStrings(5, 20).next();
        DrainParticipant participant = createMock(DrainParticipant.class);
        expect(participant.name()).andReturn(participantName).anyTimes();
        expect(participant.running()).andReturn(Optional.of(List.of())).anyTimes();
        participant.stopAdmitting();
        expectLastCall();
        participant.endIdle();
        expectLastCall();
        expect(participant.awaitQuiet(anyObject(Instant.class))).andAnswer(() -> {
            entered.countDown();
            release.await(10, TimeUnit.SECONDS);
            return true;
        });
        participant.readmit();
        expectLastCall().andThrow(new IOException(readmitFailure));
        AuditSink audit = createMock(AuditSink.class);
        Capture<AuditEvent> captured = newCapture(CaptureType.ALL);
        audit.append(capture(captured));
        expectLastCall();
        RuntimeControl.EventAnnouncer events = createMock(RuntimeControl.EventAnnouncer.class);
        events.announce(EventName.RUNTIME_DRAIN_WITHDRAWN,
                Map.of(RuntimeControl.FAILED_PARTICIPANTS, List.of(participantName)));
        expectLastCall();
        RuntimeControl.OperatorChannelCheck privilege = createMock(RuntimeControl.OperatorChannelCheck.class);
        var caller = new RuntimeControl.Caller(CLI, null);
        expect(privilege.permitted(caller)).andReturn(true);
        replay(audit, events, privilege, participant);
        var drain = new RuntimeDrain(paths, lock, List.of(participant), timeout, clock,
                RuntimeDrain.Ask.operator(StopAction.DRAIN, PostStopAction.EXIT));
        var control = new RuntimeControl(drain, audit, events, privilege);
        var thread = Thread.ofVirtual().start(drain::drain);
        assertTrue(entered.await(10, TimeUnit.SECONDS), "the drain must reach the wait for quiet");

        var result = control.withdraw(caller);
        release.countDown();
        thread.join(TimeUnit.SECONDS.toMillis(10));

        var event = captured.getValue();
        assertAll("the failed readmit withdrawal",
                () -> assertTrue(result.accepted(), "the withdrawal must be accepted"),
                () -> assertEquals(RUNTIME_STOP_WITHDRAWN, event.event(), "the record is runtime_stop_withdrawn"),
                () -> assertEquals(List.of(participantName),
                        event.details().get(RuntimeControl.FAILED_PARTICIPANTS),
                        "the record names the failed participant"),
                () -> assertFalse(drain.isDraining(), "the withdrawn runtime is running again"));
        verify(audit, events, privilege, participant);
    }

    @Test
    @DisplayName("an unprivileged withdraw is refused with no record and no event")
    void unprivilegedWithdrawIsRefused() {
        AuditSink audit = createMock(AuditSink.class);
        RuntimeControl.EventAnnouncer events = createMock(RuntimeControl.EventAnnouncer.class);
        RuntimeControl.OperatorChannelCheck privilege = createMock(RuntimeControl.OperatorChannelCheck.class);
        expect(privilege.permitted(new RuntimeControl.Caller(CLI, null))).andReturn(false);
        DrainParticipant participant = createMock(DrainParticipant.class);
        replay(audit, events, privilege, participant);
        var drain = new RuntimeDrain(paths, lock, List.of(participant), timeout, clock);
        var control = new RuntimeControl(drain, audit, events, privilege);

        var result = control.withdraw(new RuntimeControl.Caller(CLI, null));

        assertAll(
                () -> assertFalse(result.accepted(), "the unprivileged withdraw must be refused"),
                () -> assertEquals(RuntimeControl.NOT_PRIVILEGED, result.refusal(),
                        "the refusal names not_privileged"));
        verify(audit, events, privilege, participant);
    }

    @Test
    @DisplayName("a changed running list during the drain announces runtime.draining again")
    void changedRunningListAnnouncesDrainingAgain() throws Exception {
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
        var closed = new CountDownLatch(1);
        var announcedAgain = new CountDownLatch(1);
        var announcements = new AtomicInteger();
        var jobId = Generators.letterStrings(4, 8).next();
        var plan = Generators.letterStrings(4, 8).next();
        var taskId = Generators.letterStrings(4, 8).next();
        var items = new AtomicReference<List<DrainParticipant.Running>>(
                List.of(new DrainParticipant.Running(DrainParticipant.Kind.JOB, jobId, plan)));
        DrainParticipant participant = createMock(DrainParticipant.class);
        // The watcher reads running() while awaitQuiet waits inside its answer, so the mock must not hold its lock there.
        makeThreadSafe(participant, false);
        expect(participant.name()).andReturn("jobs").anyTimes();
        expect(participant.running()).andAnswer(() -> Optional.of(items.get())).anyTimes();
        participant.stopAdmitting();
        expectLastCall();
        participant.endIdle();
        expectLastCall();
        expect(participant.awaitQuiet(anyObject(Instant.class))).andAnswer(() -> {
            entered.countDown();
            release.await(10, TimeUnit.SECONDS);
            return true;
        });
        participant.close();
        expectLastCall().andAnswer(() -> {
            closed.countDown();
            return null;
        });
        AuditSink audit = createMock(AuditSink.class);
        audit.append(anyObject(AuditEvent.class));
        expectLastCall().anyTimes();
        RuntimeControl.EventAnnouncer events = createMock(RuntimeControl.EventAnnouncer.class);
        events.announce(EventName.RUNTIME_DRAINING);
        expectLastCall().andAnswer(() -> {
            if (announcements.incrementAndGet() == 2) {
                announcedAgain.countDown();
            }
            return null;
        }).times(2);
        RuntimeControl.OperatorChannelCheck privilege = createMock(RuntimeControl.OperatorChannelCheck.class);
        expect(privilege.permitted(new RuntimeControl.Caller(CLI, null))).andReturn(true);
        replay(audit, events, privilege, participant);
        var drain = new RuntimeDrain(paths, lock, List.of(participant), timeout, mutable,
                RuntimeDrain.Ask.operator(StopAction.DRAIN, PostStopAction.EXIT));
        var control = new RuntimeControl(drain, audit, events, privilege);

        var result = control.stop(new RuntimeControl.Caller(CLI, null), StopAction.DRAIN, PostStopAction.EXIT);
        assertTrue(entered.await(10, TimeUnit.SECONDS), "the drain must reach the wait for quiet");
        instant.set(now.plusSeconds(2));
        items.set(List.of(new DrainParticipant.Running(DrainParticipant.Kind.TASK, taskId, null)));
        assertTrue(announcedAgain.await(10, TimeUnit.SECONDS), "the watcher announces the changed running list");
        release.countDown();
        awaitClosed(closed);

        assertTrue(result.accepted(), "the privileged stop is accepted");
        verify(audit, events, privilege, participant);
    }

    private static DrainParticipant quietParticipant(CountDownLatch closed) throws IOException, InterruptedException {
        DrainParticipant participant = createMock(DrainParticipant.class);
        expect(participant.name()).andReturn("jobs").anyTimes();
        expect(participant.running()).andReturn(Optional.of(List.of())).anyTimes();
        participant.stopAdmitting();
        expectLastCall();
        participant.endIdle();
        expectLastCall();
        expect(participant.awaitQuiet(anyObject(Instant.class))).andReturn(true).anyTimes();
        expect(participant.terminateRemaining()).andReturn(List.of()).anyTimes();
        participant.close();
        expectLastCall().andAnswer(() -> {
            closed.countDown();
            return null;
        });
        replay(participant);
        return participant;
    }

    private static void awaitClosed(CountDownLatch closed) {
        try {
            assertTrue(closed.await(10, TimeUnit.SECONDS), "the drain must finish its close");
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        }
    }
}
