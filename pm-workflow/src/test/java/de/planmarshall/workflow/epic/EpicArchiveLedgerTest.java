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
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.id.CommandId;
import de.planmarshall.core.id.CorrelationId;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.spi.EpicArchiveLandingPort.ArchiveLanding;
import de.planmarshall.core.spi.EpicLedgerResolverPort;
import de.planmarshall.core.store.ArchiveTombstone;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeader.Lifecycle;
import de.planmarshall.core.store.EpicHeader.TerminalReason;
import de.planmarshall.core.store.EpicHeaderCodec;
import de.planmarshall.core.store.EpicHeaderStore;
import de.planmarshall.core.store.EpicLedgerResolver;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportJournal;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.epic.EpicArchiveLedger.Step;
import de.planmarshall.workflow.testing.LockDoubles;
import de.planmarshall.workflow.testing.ScopeQuestions;

/**
 * {@link EpicArchiveLedger} is {@code epic.archive-ledger}: it takes both directories from the resolver port, writes the
 * header terminal, moves the ledger as one resumable protocol, and hands the archive outcomes to next work (Model Work
 * § Epic Workflow, PM-WATCH-DISP-50).
 */
@EnableGeneratorController
@DisplayName("Epic archive ledger")
class EpicArchiveLedgerTest {

    private static final Instant AT = Instant.parse("2026-12-15T10:00:00Z");

    @TempDir
    Path base;

    private String projectId;
    private String epicId;
    private LockManager locks;
    private AuditSink audit;
    private Path active;
    private Path archived;

    @BeforeEach
    void setUp() throws IOException {
        epicId = "epic-" + Generators.integers(1_000, 999_999).next();
        projectId = "project-" + Generators.integers(1_000, 999_999).next();
        locks = createMock(LockManager.class);
        expect(locks.openTransaction()).andReturn(LockDoubles.holdingEverything()).anyTimes();
        replay(locks);
        audit = createMock(AuditSink.class);
        replay(audit);
        active = base.resolve("custom-epics").resolve(epicId);
        archived = base.resolve("custom-archive").resolve(epicId + "-2026-12-15");
        Files.createDirectories(active);
        var store = new EpicHeaderStore(active, LockKey.epic(base, projectId, epicId), locks);
        store.create(header(Lifecycle.ACTIVE, null));
    }

    private EpicHeader header(Lifecycle lifecycle, @Nullable TerminalReason reason) {
        return EpicHeader.builder()
                .formatVersion(EpicHeader.FORMAT_VERSION)
                .epicId(epicId)
                .title("Epic " + epicId)
                .createdAt(AT)
                .sources(List.of())
                .workstreams(List.of())
                .parallelizationScope(Generators.integers(1, 10).next())
                .autoStart(Generators.booleans().next())
                .overlapMaxFiles(Generators.integers(0, 20).next())
                .lifecycle(lifecycle)
                .terminalReason(reason)
                .archivedAt(lifecycle == Lifecycle.TERMINAL ? AT : null)
                .build();
    }

    private EpicLedgerResolverPort resolver(int ledgerCalls, int archivedCalls, int existingCalls) {
        EpicLedgerResolverPort resolver = createMock(EpicLedgerResolverPort.class);
        if (ledgerCalls > 0) {
            expect(resolver.ledgerDirectory(epicId)).andReturn(active).times(ledgerCalls);
        }
        if (archivedCalls > 0) {
            expect(resolver.archivedDirectory(eq(epicId), anyObject(Instant.class))).andReturn(archived)
                    .times(archivedCalls);
        }
        if (existingCalls > 0) {
            expect(resolver.existingArchivedDirectory(epicId)).andReturn(Optional.of(archived)).times(existingCalls);
        }
        replay(resolver);
        return resolver;
    }

    private EpicArchiveLedger ledger(EpicLedgerResolverPort resolver) {
        return new EpicArchiveLedger(base, projectId, epicId, locks, resolver, audit, Clock.fixed(AT, ZoneOffset.UTC));
    }

    private static byte[] read(Path file) {
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Nested
    @DisplayName("The two resumable steps")
    class ArchiveProtocol {

        @Test
        @DisplayName("the move and the header write take both directories from the resolver port and move the ledger")
        void movesLedgerFromResolverDirectories() throws Exception {
            Files.writeString(active.resolve("inbox.jsonl"), "{\"event\":\"message\"}\n");
            var resolver = resolver(1, 1, 0);

            var result = ledger(resolver).archive(TerminalReason.COMPLETED, AT);

            var done = assertInstanceOf(EpicArchiveLedger.Archived.class, result,
                    "the archive moves the ledger and completes");
            var header = EpicHeaderCodec.read(archived.resolve("epic.json"), read(archived.resolve("epic.json")));
            assertAll("the archived ledger",
                    () -> assertEquals(archived, done.archivedDirectory(),
                            "the archived directory is the resolver's"),
                    () -> assertFalse(Files.exists(active), "the active directory was moved away"),
                    () -> assertTrue(Files.exists(archived.resolve("epic.json")),
                            "the header moved with the ledger"),
                    () -> assertTrue(Files.exists(archived.resolve("inbox.jsonl")),
                            "the ledger's other files moved too"),
                    () -> assertEquals(Lifecycle.TERMINAL, header.lifecycle(), "the header is terminal"),
                    () -> assertEquals(TerminalReason.COMPLETED, header.terminalReason(),
                            "the terminal reason is completed"),
                    () -> assertEquals(AT, header.archivedAt(), "the archive flag is set"));
            verify(resolver);
        }

        @Test
        @DisplayName("a crash between the header write and the move completes on the next run")
        void crashBetweenHeaderAndMoveResumes() {
            EpicLedgerResolverPort resolver = createMock(EpicLedgerResolverPort.class);
            expect(resolver.ledgerDirectory(epicId)).andReturn(active).times(2);
            expect(resolver.archivedDirectory(epicId, AT)).andReturn(archived).times(2);
            replay(resolver);
            var ledger = ledger(resolver);

            assertThrows(IllegalStateException.class,
                    () -> ledger.archive(TerminalReason.COMPLETED, AT, step -> {
                        if (step == Step.AFTER_HEADER_WRITE) {
                            throw new IllegalStateException("crash between write and move");
                        }
                    }),
                    "the crash interrupts the first run");
            var headerMid = EpicHeaderCodec.read(active.resolve("epic.json"), read(active.resolve("epic.json")));
            var midBytes = read(active.resolve("epic.json"));
            assertAll("after the crash between the steps",
                    () -> assertTrue(Files.exists(active), "the ledger is still active"),
                    () -> assertFalse(Files.exists(archived), "the ledger is not yet archived"),
                    () -> assertEquals(Lifecycle.TERMINAL, headerMid.lifecycle(),
                            "the header write committed before the crash"),
                    () -> assertEquals(AT, headerMid.archivedAt(), "the archive flag is durable"));
            var resumed = ledger.archive(TerminalReason.COMPLETED, AT.plusSeconds(86_400));

            assertAll("the resumed run",
                    () -> assertInstanceOf(EpicArchiveLedger.Archived.class, resumed,
                            "the next run resumes with the persisted date"),
                    () -> assertFalse(Files.exists(active), "the active directory is gone"),
                    () -> assertTrue(Files.exists(archived.resolve("epic.json")),
                            "the archived ledger holds the header"),
                    () -> assertArrayEquals(midBytes, read(archived.resolve("epic.json")),
                            "the resumed run does not rewrite the terminal header"));
            verify(resolver);
        }

        @Test
        @DisplayName("a crash after the move completes on the next run without changing anything")
        void crashAfterMoveResumesWithoutChanges() {
            EpicLedgerResolverPort resolver = createMock(EpicLedgerResolverPort.class);
            expect(resolver.ledgerDirectory(epicId)).andReturn(active).times(2);
            expect(resolver.archivedDirectory(epicId, AT)).andReturn(archived).times(1);
            expect(resolver.existingArchivedDirectory(epicId)).andReturn(Optional.of(archived)).times(1);
            replay(resolver);
            var ledger = ledger(resolver);

            assertThrows(IllegalStateException.class,
                    () -> ledger.archive(TerminalReason.COMPLETED, AT, step -> {
                        if (step == Step.AFTER_MOVE) {
                            throw new IllegalStateException("crash after move");
                        }
                    }),
                    "the crash interrupts after the move");
            var before = read(archived.resolve("epic.json"));
            var resumed = ledger.archive(TerminalReason.COMPLETED, AT.plusSeconds(86_400));

            assertAll("the resumed run",
                    () -> assertInstanceOf(EpicArchiveLedger.AlreadyArchived.class, resumed,
                            "a later run finds the archived ledger by identity"),
                    () -> assertArrayEquals(before, read(archived.resolve("epic.json")),
                            "the header is unchanged after the second run"));
            verify(resolver);
        }

        @Test
        @DisplayName("a crash after the move resumes already archived with the real resolver and creates no active directory")
        void crashAfterMoveResumesWithRealResolver() throws Exception {
            var worktree = base.resolve(".marshall/local/worktrees/_epics");
            Files.createDirectories(worktree);
            var resolver = new EpicLedgerResolver(worktree);
            var activeDirectory = resolver.ensureLedgerDirectory(epicId);
            new EpicHeaderStore(activeDirectory, LockKey.epic(base, projectId, epicId), locks)
                    .create(header(Lifecycle.ACTIVE, null));
            var realLedger = ledger(resolver);

            assertThrows(IllegalStateException.class,
                    () -> realLedger.archive(TerminalReason.COMPLETED, AT, step -> {
                        if (step == Step.AFTER_MOVE) {
                            throw new IllegalStateException("crash after move");
                        }
                    }),
                    "the crash interrupts after the move");
            var resumed = realLedger.archive(TerminalReason.COMPLETED, AT.plusSeconds(86_400));

            assertAll("the resumed real resolver",
                    () -> assertInstanceOf(EpicArchiveLedger.AlreadyArchived.class, resumed,
                            "the next run finds the archived ledger"),
                    () -> assertEquals(resolver.archivedDirectory(epicId, AT),
                            ((EpicArchiveLedger.AlreadyArchived) resumed).archivedDirectory(),
                            "the archive directory is the resolver's"),
                    () -> assertFalse(Files.exists(activeDirectory),
                            "no empty active ledger directory is recreated"));
        }

        @Test
        @DisplayName("a second run changes nothing")
        void secondRunChangesNothing() {
            var resolver = resolver(2, 1, 1);
            var ledger = ledger(resolver);
            assertInstanceOf(EpicArchiveLedger.Archived.class,
                    ledger.archive(TerminalReason.CANCELLED, AT), "the first run archives the ledger");
            var before = read(archived.resolve("epic.json"));

            var second = ledger.archive(TerminalReason.CANCELLED, AT.plusSeconds(86_400));

            assertAll("the idempotent second run",
                    () -> assertInstanceOf(EpicArchiveLedger.AlreadyArchived.class, second,
                            "the second run answers already archived"),
                    () -> assertArrayEquals(before, read(archived.resolve("epic.json")),
                            "the second run rewrites nothing"));
            verify(resolver);
        }

        @Test
        @DisplayName("a pre-populated archive target refuses the archive and leaves both trees")
        void prePopulatedTargetRefuses() throws Exception {
            Files.createDirectories(archived);
            Files.writeString(archived.resolve("marker.txt"), "existing archive");
            var resolver = resolver(1, 1, 0);

            var result = ledger(resolver).archive(TerminalReason.COMPLETED, AT);

            var refused = assertInstanceOf(EpicArchiveLedger.Refused.class, result,
                    "a pre-populated target refuses the archive");
            assertAll("the refused archive",
                    () -> assertEquals(EpicArchiveLedger.ARCHIVE_TARGET_EXISTS, refused.refusal(),
                            "the refusal names the existing target"),
                    () -> assertTrue(Files.exists(active.resolve("epic.json")),
                            "the active ledger stays unchanged"),
                    () -> assertTrue(Files.exists(archived.resolve("marker.txt")),
                            "the existing archived target stays untouched"));
            verify(resolver);
        }
    }

    @Nested
    @DisplayName("The archive outcomes")
    class Outcomes {

        @Test
        @DisplayName("the predicates follow the commit and landing facts and the terminal reason")
        void archivePredicates() {
            var completed = header(Lifecycle.TERMINAL, TerminalReason.COMPLETED);
            var cancelled = header(Lifecycle.TERMINAL, TerminalReason.CANCELLED);

            var steppedOut = EpicArchiveLedger.archivePredicates(completed, new ArchiveLanding(true, false));
            var unlanded = EpicArchiveLedger.archivePredicates(completed, new ArchiveLanding(false, false));
            var landedCompleted = EpicArchiveLedger.archivePredicates(completed, new ArchiveLanding(false, true));
            var landedCancelled = EpicArchiveLedger.archivePredicates(cancelled, new ArchiveLanding(false, true));
            var wrongReason = EpicArchiveLedger.archivePredicates(
                    header(Lifecycle.TERMINAL, TerminalReason.CANCELLED), new ArchiveLanding(false, true));

            assertAll("the archive predicates",
                    () -> assertTrue(holds(steppedOut, EpicNextWork.Outcome.ARCHIVE_UNCOMMITTED),
                            "a commit that stepped out is archive_uncommitted"),
                    () -> assertFalse(holds(steppedOut, EpicNextWork.Outcome.LEDGER_UNLANDED),
                            "a stepped-out commit is not ledger_unlanded"),
                    () -> assertTrue(holds(unlanded, EpicNextWork.Outcome.LEDGER_UNLANDED),
                            "a committed but unlanded ledger is ledger_unlanded"),
                    () -> assertTrue(holds(landedCompleted, EpicNextWork.Outcome.ARCHIVE_LANDED),
                            "a landed completed archive is archive_landed"),
                    () -> assertFalse(holds(landedCompleted, EpicNextWork.Outcome.CANCEL_LANDED),
                            "a completed archive is not cancel_landed"),
                    () -> assertTrue(holds(landedCancelled, EpicNextWork.Outcome.CANCEL_LANDED),
                            "a landed cancelled archive is cancel_landed"),
                    () -> assertFalse(holds(landedCancelled, EpicNextWork.Outcome.ARCHIVE_LANDED),
                            "a cancelled archive is not archive_landed"),
                    () -> assertFalse(holds(wrongReason, EpicNextWork.Outcome.ARCHIVE_LANDED),
                            "the wrong terminal reason never selects archive_landed"));
        }

        private static boolean holds(Map<EpicNextWork.Outcome, BooleanSupplier> predicates,
                EpicNextWork.Outcome outcome) {
            return predicates.get(outcome).getAsBoolean();
        }
    }

    @Nested
    @DisplayName("The terminal epic-scope status")
    class TerminalStatus {

        private WorkflowStatus status() {
            return WorkflowStatus.builder()
                    .scopeType(JournalScopeType.EPIC)
                    .scopeId(epicId)
                    .phase("epic")
                    .state("epic.next-work")
                    .callStack(List.of(WorkflowStatus.CallFrame.builder()
                            .callerWorkflowId("epic")
                            .callerStateId("epic.next-work")
                            .subworkflowId("epic.work")
                            .entry("entry")
                            .boundArgs(Map.of())
                            .argSources(Map.of())
                            .commandId(new CommandId("cmd-0000000000000001"))
                            .correlationId(new CorrelationId("cor-0000000000000001"))
                            .pushedAt(AT)
                            .build()))
                    .policyCounters(Map.of())
                    .waiverRequests(List.of())
                    .retryCounters(RetryCounters.empty())
                    .activeJob(new WorkflowStatus.ActiveJob("epic.next-work", "epic.next-work"))
                    .activeJobs(Map.of("build", new WorkflowStatus.JobEntry("b-0000000000000001", "build",
                            "running", AT)))
                    .activeTasks(Map.of("envelope", new WorkflowStatus.TaskEntry("qt-0000000000000001",
                            "coordinator", "leased", null, null)))
                    .pendingCondition(new WorkflowStatus.PendingCondition("job_incomplete", 0, List.of(), "{}", AT))
                    .createdAt(AT)
                    .phaseEnteredAt(AT)
                    .updatedAt(AT)
                    .retained(Map.of())
                    .build();
        }

        private void writeStatus(WorkflowStatus status) {
            var store = new WorkflowStatusStore(JournalScope.epic(base, projectId, epicId));
            try {
                Files.createDirectories(store.store().getParent());
                Files.write(store.store(), WorkflowStatusCodec.write(status));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        private WorkflowStatus readStatus() {
            return new WorkflowStatusStore(JournalScope.epic(base, projectId, epicId)).read().orElseThrow();
        }

        @Test
        @DisplayName("archive_landed writes epic.archived with the completed terminal reason")
        void archiveLandedWritesArchived() {
            writeStatus(status());
            var reports = reportsOneEnd("completed");
            var resolver = resolver(0, 0, 0);
            var header = header(Lifecycle.TERMINAL, TerminalReason.COMPLETED);

            var updated = ledger(resolver).settleTerminal(EpicNextWork.Outcome.ARCHIVE_LANDED, header, AT,
                    reports);

            var read = readStatus();
            assertAll("the archived status",
                    () -> assertTrue(updated.isPresent(), "the landed archive writes the epic status"),
                    () -> assertEquals("epic.archived", read.state(), "the state is epic.archived"),
                    () -> assertEquals("completed", read.terminalReason(), "the terminal reason is completed"),
                    () -> assertEquals("completed", read.phase(), "the phase is completed"),
                    () -> assertTrue(read.callStack().isEmpty(), "the terminal status clears the call stack"),
                    () -> assertNull(read.activeJob(), "the terminal status clears the active job"),
                    () -> assertTrue(read.activeJobs().isEmpty(), "the terminal status clears the active jobs"),
                    () -> assertTrue(read.activeTasks().isEmpty(), "the terminal status clears the active tasks"),
                    () -> assertNull(read.pause(), "the terminal status clears the pause"),
                    () -> assertNull(read.pendingCondition(), "the terminal status clears the condition"),
                    () -> assertEquals("epic.archived", updated.orElseThrow().state(),
                            "the returned status is the written one"));
            verify(resolver, reports);
        }

        @Test
        @DisplayName("cancel_landed writes epic.aborted with the cancelled terminal reason and nothing else does")
        void cancelLandedWritesAborted() throws Exception {
            writeStatus(status());
            var scope = JournalScope.epic(base, projectId, epicId);
            ScopeQuestions.write(scope, AT);
            var reports = reportsOneEnd("cancelled");
            var resolver = resolver(0, 0, 0);
            var cancelled = header(Lifecycle.TERMINAL, TerminalReason.CANCELLED);
            var ledger = ledger(resolver);

            var notLanded = ledger.settleTerminal(EpicNextWork.Outcome.LEDGER_UNLANDED, cancelled, AT, reports);
            var wrongReason = ledger.settleTerminal(EpicNextWork.Outcome.ARCHIVE_LANDED, cancelled, AT, reports);
            var afterUnlanded = readStatus();
            var closedBefore = ScopeQuestions.closings(scope.pathBase());
            var landed = ledger.settleTerminal(EpicNextWork.Outcome.CANCEL_LANDED, cancelled, AT, reports);

            var read = readStatus();
            assertAll("the aborted status",
                    () -> assertTrue(notLanded.isEmpty(), "an unlanded archive writes no terminal status"),
                    () -> assertTrue(wrongReason.isEmpty(), "a wrong outcome writes no terminal status"),
                    () -> assertEquals("epic.next-work", afterUnlanded.state(),
                            "the status stays live until the landed outcome"),
                    () -> assertNull(afterUnlanded.terminalReason(),
                            "the terminal reason follows only the landed archive"),
                    () -> assertTrue(landed.isPresent(), "the landed cancel writes the epic status"),
                    () -> assertEquals("epic.aborted", read.state(), "the state is epic.aborted"),
                    () -> assertEquals("cancelled", read.terminalReason(), "the terminal reason is cancelled"),
                    () -> assertEquals("aborted", read.phase(), "the phase is aborted"),
                    () -> assertEquals(List.of("Q-001 answered null"), closedBefore,
                            "a decision stays open until the epic ends"),
                    () -> assertEquals(ScopeQuestions.CLOSED_BY_THE_END, ScopeQuestions.closings(scope.pathBase()),
                            "each open decision is cancelled with the epic"));
            verify(resolver, reports);
        }

        @Test
        @DisplayName("a settle that finds no status reports nothing, and the settle after it reports the end once")
        void failingSettleReportsNothing() {
            var header = header(Lifecycle.TERMINAL, TerminalReason.COMPLETED);
            var ledger = ledger(resolver(0, 0, 0));
            ReportSink untouched = createMock(ReportSink.class);
            replay(untouched);

            assertThrows(IllegalStateException.class,
                    () -> ledger.settleTerminal(EpicNextWork.Outcome.ARCHIVE_LANDED, header, AT, untouched),
                    "a settle without a status fails");
            verify(untouched);
            writeStatus(status());
            var reports = reportsOneEnd("completed");
            var resumed = ledger.settleTerminal(EpicNextWork.Outcome.ARCHIVE_LANDED, header, AT, reports);
            var repeated = ledger.settleTerminal(EpicNextWork.Outcome.ARCHIVE_LANDED, header, AT.plusSeconds(9),
                    reports);

            assertAll("the resumed settle",
                    () -> assertEquals("epic.archived", resumed.orElseThrow().state(), "the epic ends in the resume"),
                    () -> assertEquals(resumed, repeated, "a repeated settle leaves the status as it is"));
            verify(reports);
        }

        @ParameterizedTest(name = "status left beside the tombstone: {0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("a settle repeated behind the tombstone of the machine store answers empty and reports nothing")
        void behindTheTombstoneNothingIsSettled(boolean statusLeft) throws Exception {
            var directory = JournalScope.epic(base, projectId, epicId).pathBase();
            var live = status();
            if (statusLeft) {
                writeStatus(live);
            }
            Files.createDirectories(directory);
            var tombstone = ArchiveTombstone.write(
                    ArchiveTombstone.epic(epicId, null, "completed", AT, AT, "cln-0001"));
            Files.write(directory.resolve("deleted.json"), tombstone);
            ReportSink untouched = createMock(ReportSink.class);
            replay(untouched);

            var settled = ledger(resolver(0, 0, 0)).settleTerminal(EpicNextWork.Outcome.ARCHIVE_LANDED,
                    header(Lifecycle.TERMINAL, TerminalReason.COMPLETED), AT, untouched);

            assertAll("the settle behind the tombstone",
                    () -> assertTrue(settled.isEmpty(), "nothing is settled behind the tombstone"),
                    () -> assertEquals(statusLeft, Files.exists(directory.resolve("status.json")),
                            "no status is written or removed"),
                    () -> assertArrayEquals(tombstone, Files.readAllBytes(directory.resolve("deleted.json")),
                            "the tombstone stays as it was"));
            verify(untouched);
        }

        @Test
        @DisplayName("the end is reported after its write committed")
        void reportFollowsTheCommit() {
            writeStatus(status());
            var states = new ArrayList<String>();
            ReportSink reports = createMock(ReportSink.class);
            expect(reports.report(anyObject(), anyObject(), anyObject(), anyObject(), anyObject()))
                    .andAnswer(() -> {
                        states.add(readStatus().state());
                        return null;
                    });
            replay(reports);

            ledger(resolver(0, 0, 0)).settleTerminal(EpicNextWork.Outcome.ARCHIVE_LANDED,
                    header(Lifecycle.TERMINAL, TerminalReason.COMPLETED), AT, reports);

            assertEquals(List.of("epic.archived"), states, "the report finds the epic ended");
        }

        @Test
        @DisplayName("an epic the release ended keeps its end when an archive lands afterwards")
        void leavesAReleasedEpic() {
            var released = status().toBuilder().state("epic.aborted").phase("aborted").terminalReason("released")
                    .callStack(List.of()).activeJob(null).activeJobs(Map.of()).activeTasks(Map.of())
                    .pendingCondition(null).build();
            writeStatus(released);
            ReportSink reports = createMock(ReportSink.class);
            replay(reports);

            var settled = ledger(resolver(0, 0, 0)).settleTerminal(EpicNextWork.Outcome.ARCHIVE_LANDED,
                    header(Lifecycle.TERMINAL, TerminalReason.COMPLETED), AT, reports);

            assertEquals(Optional.of(released), settled, "the first end stays the epic's end");
            verify(reports);
        }

        @Test
        @DisplayName("a report that failed is made up by the next settle, once, and the end stays as it was written")
        void lostReportIsMadeUp() {
            writeStatus(status());
            var header = header(Lifecycle.TERMINAL, TerminalReason.CANCELLED);
            var ledger = ledger(resolver(0, 0, 0));
            ReportSink failing = createMock(ReportSink.class);
            expect(failing.report(anyObject(), anyObject(), anyObject(), anyObject(), anyObject()))
                    .andThrow(new IllegalStateException("the report store is not writable"));
            replay(failing);
            assertThrows(IllegalStateException.class,
                    () -> ledger.settleTerminal(EpicNextWork.Outcome.CANCEL_LANDED, header, AT, failing),
                    "the failure of the report is the caller's");
            var ended = readStatus();
            var reports = reportsOneEnd("cancelled");

            var second = ledger.settleTerminal(EpicNextWork.Outcome.CANCEL_LANDED, header, AT.plusSeconds(9), reports);
            var third = ledger.settleTerminal(EpicNextWork.Outcome.CANCEL_LANDED, header, AT.plusSeconds(18), reports);

            assertAll("the settle made again",
                    () -> assertEquals(Optional.of(ended), second, "the second settle keeps the end"),
                    () -> assertEquals(Optional.of(ended), third, "the third settle keeps the end"));
            verify(reports);
        }

        /** A sink that expects the end of the epic once, with its terminal reason, and writes it to the journal. */
        private ReportSink reportsOneEnd(String terminalReason) {
            ReportSink reports = createMock(ReportSink.class);
            expect(reports.report(ReportKind.EPIC_ENDED, ReportFrom.epic(projectId, epicId),
                    Map.of("epic_id", epicId), Map.of("terminal_reason", terminalReason),
                    "/api/v1/epics/" + epicId)).andAnswer(() -> {
                var journal = new ReportJournal(base, Clock.fixed(AT, ZoneOffset.UTC));
                try (var transaction = locks.openTransaction()) {
                    transaction.acquire(journal.lockKey());
                    journal.append(transaction, audit, ReportKind.EPIC_ENDED, ReportFrom.epic(projectId, epicId),
                            Map.of("epic_id", epicId), Map.of("terminal_reason", terminalReason),
                            "/api/v1/epics/" + epicId);
                }
                return null;
            }).once();
            replay(reports);
            return reports;
        }

        @Test
        @DisplayName("the landed outcome selected by next work settles the terminal status")
        void nextWorkOutcomeSettlesTerminalStatus() {
            writeStatus(status());
            var resolver = resolver(0, 0, 0);
            var header = header(Lifecycle.TERMINAL, TerminalReason.COMPLETED);
            var reports = reportsOneEnd("completed");
            ReportSink ofTheDecision = createMock(ReportSink.class);
            replay(ofTheDecision);
            var next = new EpicNextWork(projectId, epicId, ofTheDecision,
                    EpicArchiveLedger.archivePredicates(header, new ArchiveLanding(false, true)));
            var decision = next.run(EpicNextWork.RunRequest.builder()
                    .header(header)
                    .settings(new EpicSettings(2, true, 0))
                    .rows(List.of())
                    .duplicatePositions(List.of())
                    .launchFacts(new EpicLaunchability.Facts(Map.of(), Map.of(), Set.of(), Set.of()))
                    .declaredSurfaces(Map.of())
                    .footprints(Map.of())
                    .at(AT)
                    .channel("cli")
                    .deviceId(null)
                    .build());

            var settled = ledger(resolver).settleTerminal(decision.outcome(), header, AT, reports);

            assertAll("the end-to-end settle",
                    () -> assertEquals(EpicNextWork.Outcome.ARCHIVE_LANDED, decision.outcome(),
                            "next work selects the landed archive outcome"),
                    () -> assertTrue(settled.isPresent(), "the settled status is written"),
                    () -> assertEquals("epic.archived", readStatus().state(), "the state is epic.archived"));
            verify(reports, ofTheDecision);
        }
    }
}
