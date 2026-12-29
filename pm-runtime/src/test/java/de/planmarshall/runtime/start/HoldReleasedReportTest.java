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
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.easymock.Capture;
import org.easymock.CaptureType;
import org.easymock.EasyMock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.spi.SleepSpans;
import de.planmarshall.core.store.AuditRecord;
import de.planmarshall.core.store.JournalReportSink;
import de.planmarshall.core.store.ReportEvent;
import de.planmarshall.core.store.ReportEventCodec;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportId;
import de.planmarshall.core.store.ReportJournal;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.ReportText;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.start.StalledScopeDetector.Cause;
import de.planmarshall.runtime.start.StalledScopeDetector.EndedStall;
import de.planmarshall.runtime.start.StalledScopeDetector.OperatorPort;
import de.planmarshall.runtime.start.StalledScopeDetector.StalledHold;

/**
 * The one source of the reports to the operator that exists at this head (PM-WF-21): a hold that ended by itself writes
 * exactly one {@code plan.hold_released} report, of the plan or of the epic the hold belongs to, with the project it
 * came from, the subject key of its kind, the sink-call instant and the detail its kind carries; a hold that never ends
 * writes none; and a report a stopped writer left owed in the journal's intent is written once by the next report-journal
 * act.
 * <p>
 * The report is read back from the journal, so the test proves the whole seam — the adapter, the port and the journal —
 * rather than a recorded call.
 */
@EnableGeneratorController
@DisplayName("Hold released report")
class HoldReleasedReportTest {

    @TempDir
    Path base;

    private String project;
    private HoldReleasedReport adapter;
    private ReportJournal journal;
    private OperatorPort opening;
    private Instant clockInstant;

    @BeforeEach
    void createAdapter() {
        project = "project-" + CoreGenerators.lowerCaseWords(4, 10).next();
        clockInstant = Instant.parse("2026-12-19T10:30:00Z");
        LockTransaction transaction = createNiceMock(LockTransaction.class);
        expect(transaction.holds(anyObject())).andReturn(true).anyTimes();
        replay(transaction);
        LockManager locks = createNiceMock(LockManager.class);
        expect(locks.openTransaction()).andReturn(transaction).anyTimes();
        replay(locks);
        AuditSink auditSink = createNiceMock(AuditSink.class);
        replay(auditSink);
        journal = new ReportJournal(base, Clock.fixed(clockInstant, ZoneOffset.UTC));
        opening = createNiceMock(OperatorPort.class);
        replay(opening);
        adapter = new HoldReleasedReport(project, new JournalReportSink(journal, locks, auditSink), opening,
                rows(locks, auditSink));
    }

    private StallWaitRows rows(LockManager locks, AuditSink auditSink) {
        return new StallWaitRows(base, project, locks, auditSink, Clock.fixed(clockInstant, ZoneOffset.UTC),
                SleepSpans.NONE);
    }

    private static EndedStall ended(Hold hold) {
        return new EndedStall(hold, hold.since().plusSeconds(600), hold.since().plusSeconds(3_600));
    }

    private Hold hold(AuditRecord.Scope scopeType) {
        return StalledHold.builder()
                .scopeType(scopeType)
                .scopeId(scopeType == AuditRecord.Scope.EPIC
                        ? "epic-" + CoreGenerators.lowerCaseWords(4, 8).next()
                        : "plan-" + CoreGenerators.lowerCaseWords(4, 8).next())
                .state("execute.review")
                .cause(Cause.NO_PROGRESS)
                .idleSince(Instant.parse("2026-12-12T08:00:00Z"))
                .idleSeconds(Generators.longs(600, 3_600).next())
                .callPath(List.of())
                .build()
                .toHold();
    }

    @Test
    @DisplayName("a released plan hold writes one report of its kind, from the project and the plan")
    void releasedPlanHoldWritesOneReport() {
        var hold = hold(AuditRecord.Scope.PLAN);

        adapter.holdReleased(ended(hold), StalledScopeDetector.HOLD_RELEASED);

        var fold = journal.fold();
        var report = fold.reports().getFirst();

        assertAll("the released plan hold",
                () -> assertEquals(1, fold.reports().size(), "a released hold writes one report"),
                () -> assertEquals(ReportKind.PLAN_HOLD_RELEASED, report.kind(), "the report is of the kind"),
                () -> assertEquals(ReportFrom.plan(project, hold.scopeId()), report.from(),
                        "the report comes from the project and the plan"),
                () -> assertEquals(ReportKind.PLAN_HOLD_RELEASED.subjectKey(), report.subject().key(),
                        "the subject carries the kind's key"),
                () -> assertEquals(Map.of("scope_id", hold.scopeId(), "state", hold.state()),
                        report.subject().args(), "the subject arguments are the scope id and the state"),
                () -> assertEquals(Map.of("idle_seconds", hold.facts().get("idle_seconds")),
                        report.body().args(), "the body argument is the idle seconds"),
                () -> assertEquals(clockInstant, report.createdAt(),
                        "created_at is the sink-call instant of the journal clock"),
                () -> assertEquals(clockInstant, report.sentAt(), "sent_at is the journal's append instant"),
                () -> assertNull(report.detail(), "the kind carries no detail"),
                () -> assertTrue(report.unread(), "a written report is unread"));
    }

    @Test
    @DisplayName("an epic's released hold writes the report from the project and the epic")
    void releasedEpicHoldWritesTheEpicsOrigin() {
        var hold = hold(AuditRecord.Scope.EPIC);

        adapter.holdReleased(ended(hold), StalledScopeDetector.HOLD_RELEASED);

        assertEquals(ReportFrom.epic(project, hold.scopeId()), journal.fold().reports().getFirst().from(),
                "the report comes from the project and the epic");
    }

    @Test
    @DisplayName("a hold that never ends writes no report")
    void neverEndingHoldWritesNone() {
        var hold = hold(AuditRecord.Scope.PLAN);
        Capture<Hold> opened = newCapture(CaptureType.ALL);
        OperatorPort port = createNiceMock(OperatorPort.class);
        port.holdOpened(EasyMock.capture(opened));
        expectLastCall().once();
        replay(port);
        var withOpening = new HoldReleasedReport(project, (kind, from, subject, body, detail) -> {
            throw new IllegalStateException("a hold that opens owes no report");
        }, port, rows(createNiceMock(LockManager.class), createNiceMock(AuditSink.class)));

        withOpening.holdOpened(hold);

        assertAll("the opening of a hold",
                () -> assertEquals(hold, opened.getValue(), "the opening reaches the wired port"),
                () -> assertTrue(journal.fold().reports().isEmpty(), "an open hold writes no report"));
        verify(port);
    }

    @Test
    @DisplayName("a hold the act surface already reported writes no second report")
    void actReportedHoldWritesNoSecondReport() {
        var hold = hold(AuditRecord.Scope.PLAN);
        HoldReleaseDedupe.markActReleased(project, hold);

        adapter.holdReleased(ended(hold), StalledScopeDetector.HOLD_RELEASED);

        assertTrue(journal.fold().reports().isEmpty(),
                "the hold the act surface reported gets no second report");
    }

    @Test
    @DisplayName("an abandoned act report reservation does not suppress the detector's report")
    void abandonedReservationDoesNotSuppress() {
        var hold = hold(AuditRecord.Scope.PLAN);
        HoldReleaseDedupe.reserveActReleased(project, hold);
        HoldReleaseDedupe.abandonActReleased(project, hold);

        adapter.holdReleased(ended(hold), StalledScopeDetector.HOLD_RELEASED);

        assertEquals(1, journal.fold().reports().size(),
                "the detector writes its report after a failed act hand-off");
    }

    @Test
    @DisplayName("a release that announces another report writes none")
    void anotherReportWritesNone() {
        adapter.holdReleased(ended(hold(AuditRecord.Scope.PLAN)), "plan.started");

        assertTrue(journal.fold().reports().isEmpty(), "another report writes no hold report");
    }

    @Test
    @DisplayName("a report a stopped writer left owed is written once by the next report act")
    void owedReportIsWrittenOnceByTheNextReportAct() {
        var owed = owedReport();
        var intent = journal.file().resolveSibling(journal.file().getFileName() + ".report-intent");
        writeIntent(intent, owed);

        adapter.holdReleased(ended(hold(AuditRecord.Scope.PLAN)), StalledScopeDetector.HOLD_RELEASED);

        var fold = journal.fold();
        var recovered = fold.reports().getFirst();

        assertAll("the owed report",
                () -> assertEquals(2, fold.reports().size(), "the owed report and the new one are written"),
                () -> assertEquals(owed.reportId(), recovered.reportId(),
                        "the owed report keeps the identity its intent carries"),
                () -> assertEquals(owed.createdAt(), recovered.createdAt(),
                        "the owed report keeps the instant it happened"),
                () -> assertTrue(recovered.sentAt().isAfter(recovered.createdAt()),
                        "the report written by the next act carries a later sent_at"),
                () -> assertTrue(Files.notExists(intent), "the intent is removed once the report is written"));
    }

    private ReportEvent owedReport() {
        var createdAt = Instant.parse("2026-12-12T07:00:00Z");
        var plan = "plan-" + CoreGenerators.lowerCaseWords(4, 8).next();
        return ReportEvent.builder().formatVersion(ReportEvent.FORMAT_VERSION)
                .event(ReportEvent.Event.REPORT).at(createdAt).reportId(ReportId.of(9))
                .kind(ReportKind.PLAN_HOLD_RELEASED)
                .from(ReportFrom.plan(project, plan))
                .subject(new ReportText(ReportKind.PLAN_HOLD_RELEASED.subjectKey(), Map.of("plan_id", plan)))
                .body(new ReportText(ReportKind.PLAN_HOLD_RELEASED.bodyKey(), Map.of()))
                .createdAt(createdAt).sentAt(createdAt).detail(null).build();
    }

    private static void writeIntent(Path intent, ReportEvent owed) {
        var out = new ByteArrayOutputStream();
        out.writeBytes(ReportEventCodec.write(owed));
        out.write('\n');
        try {
            Files.write(intent, out.toByteArray());
        } catch (IOException e) {
            throw new UncheckedIOException("the intent cannot be written", e);
        }
    }
}
