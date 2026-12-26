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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
import java.util.TreeMap;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.queue.QueueStore;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.spi.EpicLedgerResolverPort;
import de.planmarshall.core.spi.EpicReleasePort.ReleaseRequest;
import de.planmarshall.core.spi.ScopeEnd;
import de.planmarshall.core.spi.WorkerEndPort;
import de.planmarshall.core.spi.WorkerEndPort.EndRequest;
import de.planmarshall.core.spi.WorkerEndPort.EndResult;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeader.TerminalReason;
import de.planmarshall.core.store.EpicHeaderStore;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportJournal;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.task.TaskProtocol;
import de.planmarshall.workflow.testing.LockDoubles;
import de.planmarshall.workflow.testing.ScopeQuestions;

/**
 * The end of an epic by the release of its project (PM-MIG-5): {@code epic.aborted} with the terminal reason
 * {@code released} in the machine store, and nothing in the ledger, in the queue rows or anywhere else of the
 * repository. The archive of the ledger is the matched control: the same snapshot sees its write.
 * <p>
 * The state names, the terminal reason and the report's path are the contract; the ids, the reason and the instant are
 * generated.
 */
@EnableGeneratorController
@DisplayName("Epic release")
class EpicReleaseTest {

    @TempDir
    Path base;

    @TempDir
    Path repository;

    private Instant at;
    private String projectId;
    private String epicId;
    private String reason;
    private Path ledger;
    private LockManager locks;
    private List<AuditEvent> events;
    private WorkerEndPort workers;
    private ReportSink reports;
    private QueueStore queue;
    private EpicRelease release;

    @BeforeEach
    void setUp() throws IOException {
        epicId = "epic-" + Generators.integers(1_000, 999_999).next();
        projectId = "project-" + Generators.integers(1_000, 999_999).next();
        reason = CoreGenerators.punctuatedTexts(3, 40).next();
        at = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        ledger = Files.createDirectories(repository.resolve(".marshall/epics").resolve(epicId));
        locks = createMock(LockManager.class);
        expect(locks.openTransaction()).andReturn(LockDoubles.holdingEverything()).anyTimes();
        replay(locks);
        var epicLock = LockKey.epic(base, projectId, epicId);
        new EpicHeaderStore(ledger, epicLock, locks).create(EpicHeader.builder()
                .formatVersion(EpicHeader.FORMAT_VERSION).epicId(epicId).title("Epic " + epicId).createdAt(at)
                .sources(List.of()).workstreams(List.of()).parallelizationScope(2).autoStart(true).overlapMaxFiles(1)
                .lifecycle(EpicHeader.Lifecycle.ACTIVE).build());
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 12).next();
        new EpicQueueStore(ledger, epicLock, locks).create(position -> EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION).planId(planId).ordinal("PLAN-" + planId)
                .position(position).status(EpicQueueRow.Status.STAGED).prerequisites(List.of())
                .declaredSurface(new EpicQueueRow.DeclaredSurface(List.of(planId + ".java"), List.of()))
                .specSection("surface-check").doneWhen("the row reaches its launchable end").stagedAt(at)
                .updatedAt(at).build());
        events = new ArrayList<>();
        workers = createMock(WorkerEndPort.class);
        reports = createMock(ReportSink.class);
        queue = QueueStore.ofProject(base, projectId, locks);
        queue.create(EpicCancelTest.TaskFixturesBridge.epicTask(epicId, at));
        release = new EpicRelease(base, projectId, locks, events::add, Clock.fixed(at, ZoneOffset.UTC),
                TaskProtocol.builder(queue, locks).build(), workers, reports);
    }

    private ReleaseRequest request() {
        return new ReleaseRequest(epicId, reason, ScopeEnd.Channel.CLI, null);
    }

    private WorkflowStatus status(String state) {
        return WorkflowStatus.builder().scopeType(JournalScopeType.EPIC).scopeId(epicId).phase("epic").state(state)
                .callStack(List.of()).policyCounters(Map.of()).waiverRequests(List.of())
                .retryCounters(RetryCounters.empty()).activeJobs(Map.of())
                .activeTasks(Map.of("envelope", new WorkflowStatus.TaskEntry("qt-0000000000000001", "coordinator",
                        "leased", null, null)))
                .createdAt(at).phaseEnteredAt(at).updatedAt(at).retained(Map.of()).build();
    }

    private WorkflowStatusStore statusStore() {
        return new WorkflowStatusStore(JournalScope.epic(base, projectId, epicId));
    }

    private void writeStatus(WorkflowStatus status) throws IOException {
        Files.createDirectories(statusStore().store().getParent());
        Files.write(statusStore().store(), WorkflowStatusCodec.write(status));
    }

    private void expectTheEnds() {
        expect(workers.end(EndRequest.epic(epicId, WorkerEndPort.RELEASED, at))).andReturn(new EndResult.Ended(1))
                .once();
        expect(reports.report(ReportKind.EPIC_ENDED, ReportFrom.epic(projectId, epicId), Map.of("epic_id", epicId),
                Map.of("terminal_reason", "released"), "/api/v1/epics/" + epicId)).andAnswer(() -> {
            assertEquals("released", statusStore().read().orElseThrow().terminalReason(),
                    "the report should find the epic ended");
            return null;
        }).once();
        replay(workers, reports);
    }

    /** Every file of the repository with its content. */
    private Map<String, String> repositoryFiles() throws IOException {
        var files = new TreeMap<String, String>();
        try (var paths = Files.walk(repository)) {
            for (var path : paths.filter(Files::isRegularFile).toList()) {
                files.put(repository.relativize(path).toString(),
                        Files.readString(path, StandardCharsets.ISO_8859_1));
            }
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
        return files;
    }

    @ParameterizedTest(name = "from {0}")
    @ValueSource(strings = {"epic.decompose", "epic.active", "epic.next-work", "epic.archive"})
    @DisplayName("ends the epic released from every state, its tasks and workers with it, and reports it once")
    void endsTheEpic(String state) throws Exception {
        writeStatus(status(state));
        var scope = JournalScope.epic(base, projectId, epicId);
        ScopeQuestions.write(scope, at);
        expectTheEnds();

        var result = release.release(request());

        var ended = statusStore().read().orElseThrow();
        var event = events.getLast();
        assertAll("the released epic",
                () -> assertEquals(ScopeEnd.Result.ended(), result, "the port answers ended"),
                () -> assertEquals("epic.aborted", ended.state(), "the epic rests in epic.aborted"),
                () -> assertEquals("aborted", ended.phase(), "the phase is the aborted one"),
                () -> assertEquals("released", ended.terminalReason(), "the terminal reason is released"),
                () -> assertNull(ended.outcome(), "an epic carries no plan outcome"),
                () -> assertTrue(ended.activeTasks().isEmpty(), "no task is active any more"),
                () -> assertEquals(ScopeQuestions.CLOSED_BY_THE_END, ScopeQuestions.closings(scope.pathBase()),
                        "each open decision is cancelled with the epic"),
                () -> assertEquals(QueueTaskRecord.LostReason.WITHDRAWN,
                        queue.read("qt-0000000000000001").orElseThrow().reason(), "the open task is withdrawn"),
                () -> assertEquals(EpicRelease.AUDIT_EVENT, event.event(), "the end is audited as a release"),
                () -> assertEquals(reason, event.details().get("reason"), "the record has the reason"));
        verify(workers, reports);
    }

    @Test
    @DisplayName("leaves the ledger, the queue rows and the repository as they are; the archive is the control")
    void writesNothingIntoTheRepository() throws Exception {
        writeStatus(status("epic.active"));
        expectTheEnds();
        var before = repositoryFiles();

        release.release(request());
        var afterTheRelease = repositoryFiles();
        EpicLedgerResolverPort resolver = createMock(EpicLedgerResolverPort.class);
        expect(resolver.ledgerDirectory(epicId)).andReturn(ledger).anyTimes();
        expect(resolver.archivedDirectory(epicId, at)).andReturn(
                repository.resolve(".marshall/archived-epics").resolve(epicId + "-2026-12-26")).anyTimes();
        replay(resolver);
        new EpicArchiveLedger(base, projectId, epicId, locks, resolver, events::add, Clock.fixed(at, ZoneOffset.UTC))
                .archive(TerminalReason.CANCELLED, at);
        var afterTheArchive = repositoryFiles();

        assertAll("the repository",
                () -> assertEquals(2, before.size(), "the ledger holds a header and a row"),
                () -> assertEquals(before, afterTheRelease, "the release changes no file of it"),
                () -> assertNotEquals(before, afterTheArchive, "control: the archive moves the ledger"));
    }

    @Test
    @DisplayName("refuses an epic that ended or does not exist, and writes, ends and reports nothing")
    void refusesAnEndedOrUnknownEpic() throws Exception {
        replay(workers, reports);
        var unknown = release.release(request());
        var cancelled = status("epic.aborted").toBuilder().terminalReason("cancelled").build();
        writeStatus(cancelled);

        var ended = release.release(request());

        assertAll("the refusals",
                () -> assertEquals(ScopeEnd.Result.refused(ScopeEnd.Cause.UNKNOWN_SCOPE), unknown,
                        "an epic without a status is unknown"),
                () -> assertEquals(ScopeEnd.Result.refused(ScopeEnd.Cause.ALREADY_ENDED), ended,
                        "an ended epic is refused"),
                () -> assertEquals(cancelled, statusStore().read().orElseThrow(), "the first end of the epic stays"),
                () -> assertEquals(QueueTaskRecord.Status.QUEUED,
                        queue.read("qt-0000000000000001").orElseThrow().status(), "no task of the epic is withdrawn"),
                () -> assertTrue(events.isEmpty(), "no end of an epic is audited"));
        verify(workers, reports);
    }

    @Test
    @DisplayName("makes up what a stop behind the end cut off, and reports the end once")
    void madeUpBehindItsCommit() throws Exception {
        var released = status("epic.aborted").toBuilder().phase("aborted").terminalReason("released")
                .activeTasks(Map.of()).build();
        writeStatus(released);
        expect(workers.end(EndRequest.epic(epicId, WorkerEndPort.RELEASED, at))).andReturn(new EndResult.Ended(0))
                .times(2);
        expect(reports.report(ReportKind.EPIC_ENDED, ReportFrom.epic(projectId, epicId), Map.of("epic_id", epicId),
                Map.of("terminal_reason", "released"), "/api/v1/epics/" + epicId)).andReturn(null).once();
        replay(workers, reports);

        var resumed = release.release(request());
        var journal = new ReportJournal(base, Clock.fixed(at, ZoneOffset.UTC));
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journal.lockKey());
            journal.append(transaction, events::add, ReportKind.EPIC_ENDED, ReportFrom.epic(projectId, epicId),
                    Map.of("epic_id", epicId), Map.of("terminal_reason", "released"), "/api/v1/epics/" + epicId);
        }
        // where a write stopped behind its intent leaves the report; the name is the contract
        Files.move(journal.file(), journal.file().resolveSibling("reports.jsonl.report-intent"));
        var again = release.release(request());

        assertAll("the release made up",
                () -> assertEquals(ScopeEnd.Result.ended(), resumed, "the epic counts as ended"),
                () -> assertEquals(ScopeEnd.Result.ended(), again, "a further call answers the same"),
                () -> assertEquals(1, journal.fold().reports().size(), "the journal has the owed report"),
                () -> assertEquals(released, statusStore().read().orElseThrow(), "the status stays as it is"),
                () -> assertEquals(QueueTaskRecord.LostReason.WITHDRAWN,
                        queue.read("qt-0000000000000001").orElseThrow().reason(), "the open task is withdrawn"),
                () -> assertTrue(events.stream().noneMatch(event -> EpicRelease.AUDIT_EVENT.equals(event.event())),
                        "the end is not audited a second time"));
        verify(workers, reports);
    }

    @Test
    @DisplayName("a queue with an unreadable task keeps no worker of the epic; once it is repaired the end is reported")
    void endsTheWorkersBesideAnUnreadableTask() throws Exception {
        writeStatus(status("epic.active"));
        var damaged = Files.writeString(queue.directory().resolve("qt-00000000000000ff.json"), "{");
        expect(workers.end(EndRequest.epic(epicId, WorkerEndPort.RELEASED, at))).andReturn(new EndResult.Ended(1))
                .times(2);
        expect(reports.report(ReportKind.EPIC_ENDED, ReportFrom.epic(projectId, epicId), Map.of("epic_id", epicId),
                Map.of("terminal_reason", "released"), "/api/v1/epics/" + epicId)).andReturn(null).once();
        replay(workers, reports);
        var request = request();
        assertThrows(StoreRefusal.class, () -> release.release(request), "the withdrawal of the tasks fails");
        Files.delete(damaged);

        var again = release.release(request);

        assertAll("the release behind the repair",
                () -> assertEquals(ScopeEnd.Result.ended(), again, "the epic counts as ended"),
                () -> assertEquals(QueueTaskRecord.LostReason.WITHDRAWN,
                        queue.read("qt-0000000000000001").orElseThrow().reason(), "the open task is withdrawn"));
        verify(workers, reports);
    }

    @Test
    @DisplayName("does not end an epic whose journal cannot be rolled forward")
    void refusesBesideADamagedJournal() throws Exception {
        writeStatus(status("epic.active"));
        replay(workers, reports);
        Files.writeString(JournalScope.epic(base, projectId, epicId).journalFile(), "{");
        var request = request();

        assertThrows(StoreRefusal.class, () -> release.release(request), "the damaged journal is refused");

        assertNull(statusStore().read().orElseThrow().terminalReason(), "the epic has not ended");
        verify(workers, reports);
    }

    @Test
    @DisplayName("a request without an epic or a reason is none")
    void requestNeedsEpicAndReason() {
        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new ReleaseRequest(" ", reason, ScopeEnd.Channel.CLI, null), "a blank epic is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new ReleaseRequest(epicId, " ", ScopeEnd.Channel.CLI, null),
                        "a blank reason is refused"));
    }
}
