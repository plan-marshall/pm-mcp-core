/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.capture;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;


import org.easymock.Capture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.queue.QueueStore;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.queue.QueueTaskRecord.Scope;
import de.planmarshall.core.queue.QueueTaskRecord.ScopeType;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.spi.EpicLedgerResolverPort;
import de.planmarshall.core.spi.ScopeEnd;
import de.planmarshall.core.spi.WorkerEndPort;
import de.planmarshall.core.spi.WorkerEndPort.EndRequest;
import de.planmarshall.core.spi.WorkerEndPort.EndResult;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeader.Lifecycle;
import de.planmarshall.core.store.EpicHeader.TerminalReason;
import de.planmarshall.core.store.EpicHeaderCodec;
import de.planmarshall.core.store.EpicHeaderStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.epic.EpicCancel.PlanDisposition;
import de.planmarshall.workflow.epic.EpicCancel.Refused;
import de.planmarshall.workflow.epic.EpicCancel.Request;
import de.planmarshall.workflow.task.TaskProtocol;
import de.planmarshall.workflow.testing.LockDoubles;

/**
 * {@link EpicCancel} is the operator's cancel of an epic (Model Work § An Epic's Actions; PM-WF-23): its guard, the
 * choice for the plans, the epic-scope task withdrawal, the worker-end request of kind {@code cancel}, the archive with
 * the header's cancelled terminal reason, the integrity direct entry into {@code epic.aborted}, and the epic half of
 * {@link ScopeEnd}.
 */
@EnableGeneratorController
@DisplayName("Epic cancel")
class EpicCancelTest {

    private static final Instant AT = Instant.parse("2026-12-15T11:00:00Z");
    private static final String PROJECT = "project-a";
    private static final String REASON = "the operator closed the initiative";
    private static final String DEVICE = "dev-0123456789ab";

    @TempDir
    Path base;

    private String epicId;
    private Path active;
    private Path archived;
    private LockManager locks;
    private EpicLedgerResolverPort resolver;
    private List<AuditEvent> events;
    private WorkerEndPort workers;
    private ReportSink reports;
    private QueueStore queue;
    private TaskProtocol protocol;

    @BeforeEach
    void setUp() throws IOException {
        epicId = "epic-" + Generators.integers(1_000, 999_999).next();
        active = base.resolve("epics").resolve(epicId);
        archived = base.resolve("archived-epics").resolve(epicId + "-2026-12-15");
        Files.createDirectories(active);
        locks = createMock(LockManager.class);
        expect(locks.openTransaction()).andReturn(LockDoubles.holdingEverything()).anyTimes();
        replay(locks);
        resolver = createMock(EpicLedgerResolverPort.class);
        expect(resolver.ledgerDirectory(epicId)).andReturn(active).anyTimes();
        expect(resolver.archivedDirectory(eq(epicId), anyObject(Instant.class))).andReturn(archived).anyTimes();
        expect(resolver.existingArchivedDirectory(epicId)).andReturn(Optional.of(archived)).anyTimes();
        replay(resolver);
        var store = new EpicHeaderStore(active, LockKey.epic(base, PROJECT, epicId), locks);
        store.create(header());
        events = new ArrayList<>();
        workers = createMock(WorkerEndPort.class);
        reports = createMock(ReportSink.class);
        queue = QueueStore.ofProject(base, PROJECT, locks);
        queue.create(TaskFixturesBridge.epicTask(epicId));
        protocol = TaskProtocol.builder(queue, locks).build();
        writeStatus(status());
    }

    private EpicHeader header() {
        return EpicHeader.builder()
                .formatVersion(EpicHeader.FORMAT_VERSION)
                .epicId(epicId)
                .title("Epic " + epicId)
                .createdAt(AT)
                .sources(List.of())
                .workstreams(List.of())
                .parallelizationScope(2)
                .autoStart(true)
                .overlapMaxFiles(1)
                .lifecycle(Lifecycle.ACTIVE)
                .build();
    }

    private WorkflowStatus status() {
        return WorkflowStatus.builder()
                .scopeType(JournalScopeType.EPIC)
                .scopeId(epicId)
                .phase("epic")
                .state("epic.next-work")
                .callStack(List.of())
                .policyCounters(Map.of())
                .waiverRequests(List.of())
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .createdAt(AT)
                .phaseEnteredAt(AT)
                .updatedAt(AT)
                .retained(Map.of())
                .build();
    }

    private void writeStatus(WorkflowStatus status) {
        var store = new WorkflowStatusStore(JournalScope.epic(base, PROJECT, epicId));
        try {
            Files.createDirectories(store.store().getParent());
            Files.write(store.store(), WorkflowStatusCodec.write(status));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private WorkflowStatus readStatus() {
        return new WorkflowStatusStore(JournalScope.epic(base, PROJECT, epicId)).read().orElseThrow();
    }

    private EpicCancel cancel(ScopeEnd planEnds, String machineTerminalReason) {
        return new EpicCancel(base, PROJECT, epicId, locks, resolver, events::add,
                Clock.fixed(AT, ZoneOffset.UTC), protocol, workers, planEnds, reports, machineTerminalReason);
    }

    private ScopeEnd idlePlanEnds() {
        ScopeEnd planEnds = createMock(ScopeEnd.class);
        replay(planEnds);
        return planEnds;
    }

    private Request request(PlanDisposition disposition, List<String> planIds) {
        return Request.builder()
                .reason(REASON)
                .plans(disposition)
                .planIds(planIds)
                .channel(ScopeEnd.Channel.CLI)
                .deviceId(null)
                .at(AT)
                .build();
    }

    private static void expectWorkerCancel(WorkerEndPort workers, Capture<EndRequest> captured) {
        expect(workers.end(capture(captured))).andReturn(new EndResult.Ended(0));
    }

    @Nested
    @DisplayName("The operator's cancel")
    class OperatorCancel {

        @Test
        @DisplayName("cancelling the plans ends each cancelled and archives the ledger with the cancelled header")
        void cancelPlansEndsEachAndArchives() {
            ScopeEnd planEnds = createMock(ScopeEnd.class);
            var planRequests = new ArrayList<ScopeEnd.PlanEnd>();
            expect(planEnds.endPlan(anyObject(ScopeEnd.PlanEnd.class))).andAnswer(() -> {
                planRequests.add((ScopeEnd.PlanEnd) getCurrentArguments()[0]);
                return ScopeEnd.Result.ended();
            }).times(2);
            replay(planEnds);
            Capture<EndRequest> workerRequest = newCapture();
            expectWorkerCancel(workers, workerRequest);
            replay(workers);
            replay(reports);

            var result = cancel(planEnds, null).cancel(request(PlanDisposition.CANCEL_PLANS,
                    List.of("plan-a", "plan-b")));

            var done = assertInstanceOf(EpicCancel.Cancelled.class, result, "the cancel archives the epic");
            var archivedHeader = EpicHeaderCodec.read(archived.resolve("epic.json"),
                    read(archived.resolve("epic.json")));
            var rawHeader = new String(read(archived.resolve("epic.json")), StandardCharsets.UTF_8);
            assertAll("the cancelled epic",
                    () -> assertEquals(Lifecycle.TERMINAL, archivedHeader.lifecycle(), "the header is terminal"),
                    () -> assertEquals(TerminalReason.CANCELLED, archivedHeader.terminalReason(),
                            "the header's terminal reason is cancelled"),
                    () -> assertEquals(AT, archivedHeader.archivedAt(), "the archive flag is set"),
                    () -> assertFalse(rawHeader.contains(REASON), "the reason never enters the header"),
                    () -> assertFalse(Files.exists(active), "the active ledger moved"),
                    () -> assertTrue(Files.exists(archived.resolve("epic.json")), "the archived ledger exists"),
                    () -> assertEquals(List.of("plan-a", "plan-b"), done.cancelledPlans(),
                            "both plans are cancelled"),
                    () -> assertEquals(2, planRequests.size(), "each plan end is called once"),
                    () -> assertTrue(planRequests.stream().allMatch(p -> p.outcome() == ScopeEnd.Outcome.CANCELLED),
                            "each plan ends with the outcome cancelled"),
                    () -> assertTrue(planRequests.stream().allMatch(p -> REASON.equals(p.reason())),
                            "each plan end carries the operator's reason"),
                    () -> assertEquals(1, done.withdrawnTasks(), "the epic's open task is withdrawn"),
                    () -> assertEquals(1, events.size(), "one audit record is appended"),
                    () -> assertEquals(REASON, events.getFirst().details().get("reason"),
                            "the reason goes to the audit record"));
            assertAll("the worker end request",
                    () -> assertEquals(epicId, workerRequest.getValue().planId(),
                            "the request names the epic"),
                    () -> assertEquals(EndRequest.Scope.EPIC, workerRequest.getValue().scope(),
                            "the request names the epic scope"),
                    () -> assertEquals(WorkerEndPort.CANCEL, workerRequest.getValue().kind(),
                            "the request kind is cancel"));
            var afterCancel = readStatus();
            assertAll("the status before the landed archive",
                    () -> assertEquals("epic.next-work", afterCancel.state(),
                            "the epic status stays live until the landed archive"),
                    () -> assertNull(afterCancel.terminalReason(),
                            "the status terminal reason follows only the landed archive"));
            verify(planEnds, workers);
        }

        @Test
        @DisplayName("detached plans run on untouched while the epic archives cancelled")
        void detachedPlansRunOnUntouched() {
            ScopeEnd planEnds = idlePlanEnds();
            Capture<EndRequest> workerRequest = newCapture();
            expectWorkerCancel(workers, workerRequest);
            replay(workers);
            replay(reports);

            var result = cancel(planEnds, null).cancel(request(PlanDisposition.DETACH_PLANS,
                    List.of("plan-a", "plan-b")));

            var done = assertInstanceOf(EpicCancel.Cancelled.class, result, "the epic still archives cancelled");
            assertAll("the detached plans",
                    () -> assertTrue(done.cancelledPlans().isEmpty(), "no plan is cancelled"),
                    () -> assertTrue(Files.exists(archived.resolve("epic.json")),
                            "the epic ledger is archived"),
                    () -> assertEquals(WorkerEndPort.CANCEL, workerRequest.getValue().kind(),
                            "the epic's workers are still asked to end"));
            verify(planEnds, workers);
        }

        @Test
        @DisplayName("a refused worker end still withdraws the tasks and commits the archive")
        void refusedWorkerEndStillWithdrawsAndArchives() {
            ScopeEnd planEnds = idlePlanEnds();
            expect(workers.end(anyObject(EndRequest.class))).andReturn(new EndResult.Refused("kind_unmapped"));
            replay(workers);
            replay(reports);

            var result = cancel(planEnds, null).cancel(request(PlanDisposition.DETACH_PLANS, List.of()));

            var done = assertInstanceOf(EpicCancel.Cancelled.class, result,
                    "the cancel commits despite the worker refusal");
            assertAll("the refused worker end",
                    () -> assertFalse(done.workers().ended(), "the worker end is reported as not ended"),
                    () -> assertEquals("kind_unmapped", done.workers().refusalReason(),
                            "the refusal reason is carried"),
                    () -> assertEquals(1, done.withdrawnTasks(), "the withdrawal still commits"),
                    () -> assertTrue(Files.exists(archived.resolve("epic.json")),
                            "the ledger archive still commits"));
            verify(planEnds, workers);
        }

        @Test
        @DisplayName("a refused plan end refuses the cancel before the epic side effects")
        void refusedPlanEndRefusesCancel() {
            ScopeEnd planEnds = createMock(ScopeEnd.class);
            expect(planEnds.endPlan(anyObject(ScopeEnd.PlanEnd.class)))
                    .andReturn(ScopeEnd.Result.refused(ScopeEnd.Cause.UNKNOWN_SCOPE));
            replay(planEnds);
            replay(workers, reports);
            var headerBefore = read(active.resolve("epic.json"));

            var result = cancel(planEnds, null).cancel(request(PlanDisposition.CANCEL_PLANS,
                    List.of("plan-a")));

            var refused = assertInstanceOf(Refused.class, result, "a refused plan end refuses the cancel");
            var task = queue.read("qt-0000000000000001").orElseThrow();
            assertAll("the refused plan end",
                    () -> assertEquals(EpicCancel.PLAN_END_REFUSED, refused.refusal(),
                            "the refusal names the refused plan end"),
                    () -> assertTrue(Files.exists(active.resolve("epic.json")),
                            "the ledger stays active"),
                    () -> assertArrayEquals(headerBefore, read(active.resolve("epic.json")),
                            "the ledger header bytes stay unchanged"),
                    () -> assertFalse(Files.exists(archived), "no archive directory appears"),
                    () -> assertEquals(QueueTaskRecord.Status.QUEUED, task.status(),
                            "the epic task is not withdrawn after the refusal"));
            verify(planEnds, workers);
        }

        @Test
        @DisplayName("a pre-populated archive target refuses the cancel before the epic side effects")
        void prePopulatedArchiveRefusesCancel() throws IOException {
            Files.createDirectories(archived);
            Files.writeString(archived.resolve("marker.txt"), "existing archive");
            ScopeEnd planEnds = idlePlanEnds();
            replay(workers, reports);
            var headerBefore = read(active.resolve("epic.json"));

            var result = cancel(planEnds, null).cancel(request(PlanDisposition.DETACH_PLANS, List.of()));

            var refused = assertInstanceOf(Refused.class, result, "the precheck refuses the cancel");
            var task = queue.read("qt-0000000000000001").orElseThrow();
            assertAll("the precheck refusal",
                    () -> assertEquals(EpicArchiveLedger.ARCHIVE_TARGET_EXISTS, refused.refusal(),
                            "the refusal names the existing archive target"),
                    () -> assertArrayEquals(headerBefore, read(active.resolve("epic.json")),
                            "the ledger header bytes stay unchanged"),
                    () -> assertEquals(QueueTaskRecord.Status.QUEUED, task.status(),
                            "the epic task is not withdrawn before the refusal"),
                    () -> assertTrue(events.isEmpty(), "no audit record is appended on a refusal"));
            verify(planEnds, workers);
        }

        @Test
        @DisplayName("the archive ledger settles the epic-scope status only on the landed cancel outcome")
        void statusFollowsLandedArchive() {
            ScopeEnd planEnds = idlePlanEnds();
            expect(workers.end(anyObject(EndRequest.class))).andReturn(new EndResult.Ended(0));
            replay(workers);
            replay(reports);
            var result = assertInstanceOf(EpicCancel.Cancelled.class,
                    cancel(planEnds, null).cancel(request(PlanDisposition.DETACH_PLANS, List.of())),
                    "the cancel archives the epic");
            var ledger = new EpicArchiveLedger(base, PROJECT, epicId, locks, resolver, events::add,
                    Clock.fixed(AT, ZoneOffset.UTC));

            var settled = ledger.settleTerminal(EpicNextWork.Outcome.CANCEL_LANDED, result.header(),
                    AT.plusSeconds(3));

            var status = readStatus();
            assertAll("the landed terminal status",
                    () -> assertTrue(settled.isPresent(), "the landed cancel writes the epic status"),
                    () -> assertEquals("epic.aborted", status.state(), "the state is epic.aborted"),
                    () -> assertEquals("cancelled", status.terminalReason(),
                            "the terminal reason is cancelled"),
                    () -> assertEquals("aborted", status.phase(), "the phase is aborted"));
            verify(planEnds, workers);
        }

        @Test
        @DisplayName("refuses a terminal and a released epic and writes nothing")
        void refusesEndedEpic() throws Exception {
            ScopeEnd planEnds = idlePlanEnds();
            replay(workers, reports);
            var cancelled = cancel(planEnds, null);
            var store = new EpicHeaderStore(active, LockKey.epic(base, PROJECT, epicId), locks);
            store.replace(header().terminated(TerminalReason.COMPLETED, AT));

            var terminal = assertInstanceOf(Refused.class,
                    cancelled.cancel(request(PlanDisposition.DETACH_PLANS, List.of())),
                    "a terminal epic refuses the cancel");
            store.replace(header());
            var released = assertInstanceOf(Refused.class,
                    cancel(planEnds, "released").cancel(request(PlanDisposition.DETACH_PLANS, List.of())),
                    "a released epic refuses the cancel");

            assertAll("the ended epic refusal",
                    () -> assertEquals(EpicActGuard.ACT_NOT_AVAILABLE, terminal.refusal(),
                            "a terminal epic refuses act_not_available"),
                    () -> assertEquals(EpicActGuard.ACT_NOT_AVAILABLE, released.refusal(),
                            "a released epic refuses act_not_available"),
                    () -> assertTrue(Files.exists(active.resolve("epic.json")),
                            "the ledger stays active"),
                    () -> assertFalse(Files.exists(archived), "no archive directory appears"));
            verify(planEnds, workers);
        }
    }

    @Nested
    @DisplayName("The integrity cancel and the ScopeEnd port")
    class IntegrityAndPort {

        @Test
        @DisplayName("the integrity cancel enters epic.aborted directly with the ledger bytes unchanged")
        void integrityAbortTouchesNoLedger() throws Exception {
            var before = Files.readAllBytes(active.resolve("epic.json"));
            EpicLedgerResolverPort untouched = createMock(EpicLedgerResolverPort.class);
            replay(untouched);
            Capture<EndRequest> workerRequest = newCapture();
            expectWorkerCancel(workers, workerRequest);
            replay(workers);
            expect(reports.report(eq(ReportKind.EPIC_ENDED), anyObject(), anyObject(),
                    anyObject(), anyObject())).andReturn(null).times(1);
            replay(reports);
            ScopeEnd planEnds = idlePlanEnds();
            var cancel = new EpicCancel(base, PROJECT, epicId, locks, untouched, events::add,
                    Clock.fixed(AT, ZoneOffset.UTC), protocol, workers, planEnds, reports, null);

            var result = cancel.integrityAbort("integrity hold resolved");

            var ended = assertInstanceOf(EpicCancel.IntegrityEnded.class, result,
                    "the integrity cancel ends the epic directly");
            var status = readStatus();
            assertAll("the integrity end",
                    () -> assertEquals("epic.aborted", status.state(), "the state is epic.aborted"),
                    () -> assertEquals("cancelled", status.terminalReason(),
                            "the terminal reason is cancelled"),
                    () -> assertEquals("aborted", status.phase(), "the phase is aborted"),
                    () -> assertEquals(1, ended.withdrawnTasks(), "the epic's open task is withdrawn"),
                    () -> assertFalse(Files.exists(archived), "no archive directory is created"),
                    () -> assertTrue(Files.exists(active.resolve("epic.json")),
                            "the active ledger stays untouched"),
                    () -> assertEquals(new String(before, StandardCharsets.UTF_8),
                            new String(Files.readAllBytes(active.resolve("epic.json")),
                                    StandardCharsets.UTF_8),
                            "the ledger bytes are unchanged"),
                    () -> assertEquals("integrity hold resolved", events.getFirst().details().get("reason"),
                            "the reason goes to the audit record"),
                    () -> assertEquals(EndRequest.Scope.EPIC, workerRequest.getValue().scope(),
                            "the workers are asked to end for the epic"),
                    () -> assertEquals(WorkerEndPort.CANCEL, workerRequest.getValue().kind(),
                            "the worker end kind is cancel"));
            verify(untouched, workers, reports);
        }

        @Test
        @DisplayName("the epic half of ScopeEnd answers the cancelled request type")
        void scopeEndAnswersCancelled() {
            ScopeEnd planEnds = idlePlanEnds();
            expect(workers.end(anyObject(EndRequest.class))).andReturn(new EndResult.Ended(0));
            replay(workers);
            replay(reports);
            var scopeEnd = new EpicScopeEnd(cancel(planEnds, null));

            var result = scopeEnd.endEpic(new ScopeEnd.EpicEnd(epicId, ScopeEnd.TerminalReason.CANCELLED, REASON));

            assertAll("the port's cancelled answer",
                    () -> assertInstanceOf(ScopeEnd.Ended.class, result,
                            "the epic half answers ended for the cancel"),
                    () -> assertTrue(Files.exists(archived.resolve("epic.json")),
                            "the cancel archives the ledger"));
            verify(planEnds, workers);
        }

        @Test
        @DisplayName("the epic half of ScopeEnd answers the aborted request type and refuses a plan end")
        void scopeEndAnswersAbortedAndRefusesPlanEnd() {
            ScopeEnd planEnds = idlePlanEnds();
            expect(workers.end(anyObject(EndRequest.class))).andReturn(new EndResult.Ended(0));
            replay(workers);
            expect(reports.report(eq(ReportKind.EPIC_ENDED), anyObject(), anyObject(),
                    anyObject(), anyObject())).andReturn(null).times(1);
            replay(reports);
            var scopeEnd = new EpicScopeEnd(cancel(planEnds, null));

            var aborted = scopeEnd.endEpic(new ScopeEnd.EpicEnd(epicId, ScopeEnd.TerminalReason.ABORTED, ""));
            var planEnd = scopeEnd.endPlan(new ScopeEnd.PlanEnd("plan-a", ScopeEnd.Outcome.CANCELLED, REASON,
                    ScopeEnd.Channel.CLI, null));

            var refused = assertInstanceOf(ScopeEnd.Refused.class, planEnd, "the epic half refuses a plan end");
            assertAll("the port's aborted answer",
                    () -> assertInstanceOf(ScopeEnd.Ended.class, aborted,
                            "the epic half answers ended for the abort"),
                    () -> assertEquals(ScopeEnd.Cause.NOT_OFFERED, refused.cause(),
                            "the plan end is refused not_offered"),
                    () -> assertEquals("epic.aborted", readStatus().state(),
                            "the abort enters epic.aborted directly"));
            verify(planEnds, workers, reports);
        }

        @Test
        @DisplayName("the epic half refuses a cancel on an ended epic with already_ended")
        void scopeEndRefusesEndedEpic() throws Exception {
            ScopeEnd planEnds = idlePlanEnds();
            replay(workers, reports);
            var store = new EpicHeaderStore(active, LockKey.epic(base, PROJECT, epicId), locks);
            store.replace(header().terminated(TerminalReason.COMPLETED, AT));
            var scopeEnd = new EpicScopeEnd(cancel(planEnds, null));

            var result = scopeEnd.endEpic(new ScopeEnd.EpicEnd(epicId, ScopeEnd.TerminalReason.CANCELLED, REASON));

            var refused = assertInstanceOf(ScopeEnd.Refused.class, result, "the ended epic refuses the port end");
            assertEquals(ScopeEnd.Cause.ALREADY_ENDED, refused.cause(), "the refusal cause is already_ended");
            verify(planEnds, workers);
        }

        @Test
        @DisplayName("the epic half refuses a cancel after the ledger moved with already_ended")
        void scopeEndRefusesArchivedEpic() {
            ScopeEnd planEnds = idlePlanEnds();
            replay(workers, reports);
            var archiveLedger = new EpicArchiveLedger(base, PROJECT, epicId, locks, resolver, events::add,
                    Clock.fixed(AT, ZoneOffset.UTC));
            assertInstanceOf(EpicArchiveLedger.Archived.class,
                    archiveLedger.archive(TerminalReason.COMPLETED, AT), "the ledger is moved to the archive");
            var scopeEnd = new EpicScopeEnd(cancel(planEnds, null));

            var result = scopeEnd.endEpic(new ScopeEnd.EpicEnd(epicId, ScopeEnd.TerminalReason.CANCELLED, REASON));

            var refused = assertInstanceOf(ScopeEnd.Refused.class, result,
                    "an archived epic refuses the port end");
            assertEquals(ScopeEnd.Cause.ALREADY_ENDED, refused.cause(),
                    "the archived epic refusal cause is already_ended");
            verify(planEnds, workers);
        }
    }

    private static byte[] read(Path file) {
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Builds a queued epic-scope task for the cancel tests, in the task record's contract shape. */
    private static final class TaskFixturesBridge {

        private TaskFixturesBridge() {
        }

        static QueueTaskRecord epicTask(String epicId) {
            var role = "writer-" + CoreGenerators.lowerCaseWords(3, 8).next();
            return QueueTaskRecord.builder()
                    .queueTaskId("qt-0000000000000001")
                    .kind(QueueTaskRecord.Kind.WORK)
                    .role(role)
                    .taskClass(QueueTaskRecord.TaskClass.WRITER)
                    .scope(new Scope(ScopeType.EPIC, epicId))
                    .entity("envelope-" + Generators.integers(1, 999).next())
                    .stateId("state." + CoreGenerators.lowerCaseWords(3, 8).next())
                    .formDowngraded(false)
                    .status(QueueTaskRecord.Status.QUEUED)
                    .continuation(null)
                    .lease(null)
                    .attempts(List.of())
                    .signals(List.of())
                    .consultations(List.of())
                    .consultationOf(null)
                    .outcome(null)
                    .reason(null)
                    .questionId(null)
                    .createdAt(AT)
                    .closedAt(null)
                    .build();
        }
    }
}
