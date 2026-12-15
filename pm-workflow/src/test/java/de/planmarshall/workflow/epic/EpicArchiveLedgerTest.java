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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.spi.EpicArchiveLandingPort;
import de.planmarshall.core.spi.EpicArchiveLandingPort.ArchiveLanding;
import de.planmarshall.core.spi.EpicLedgerResolverPort;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeader.Lifecycle;
import de.planmarshall.core.store.EpicHeader.TerminalReason;
import de.planmarshall.core.store.EpicHeaderCodec;
import de.planmarshall.core.store.EpicHeaderStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.epic.EpicArchiveLedger.Result;
import de.planmarshall.workflow.epic.EpicArchiveLedger.Step;
import de.planmarshall.workflow.testing.LockDoubles;

/**
 * {@link EpicArchiveLedger} is {@code epic.archive-ledger}: it takes both directories from the resolver port, writes the
 * header terminal, moves the ledger as one resumable protocol, and hands the archive outcomes to next work (Model Work
 * § Epic Workflow, PM-WATCH-DISP-50).
 */
@EnableGeneratorController
@DisplayName("Epic archive ledger")
class EpicArchiveLedgerTest {

    private static final Instant AT = Instant.parse("2026-12-15T10:00:00Z");
    private static final String PROJECT = "project-a";

    @TempDir
    Path base;

    private String epicId;
    private LockManager locks;
    private AuditSink audit;
    private Path active;
    private Path archived;

    @BeforeEach
    void setUp() throws IOException {
        epicId = "epic-" + Generators.integers(1_000, 999_999).next();
        locks = createMock(LockManager.class);
        expect(locks.openTransaction()).andReturn(LockDoubles.holdingEverything()).anyTimes();
        replay(locks);
        audit = event -> {
        };
        active = base.resolve("custom-epics").resolve(epicId);
        archived = base.resolve("custom-archive").resolve(epicId + "-2026-12-15");
        Files.createDirectories(active);
        var store = new EpicHeaderStore(active, LockKey.epic(base, PROJECT, epicId), locks);
        store.create(header(Lifecycle.ACTIVE, null));
    }

    private EpicHeader header(Lifecycle lifecycle, TerminalReason reason) {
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
                .lifecycle(lifecycle)
                .terminalReason(reason)
                .archivedAt(lifecycle == Lifecycle.TERMINAL ? AT : null)
                .build();
    }

    private EpicLedgerResolverPort resolver(int ledgerCalls, int archivedCalls) {
        EpicLedgerResolverPort resolver = createMock(EpicLedgerResolverPort.class);
        if (ledgerCalls > 0) {
            expect(resolver.ledgerDirectory(epicId)).andReturn(active).times(ledgerCalls);
        }
        if (archivedCalls > 0) {
            expect(resolver.archivedDirectory(eq(epicId), anyObject(Instant.class))).andReturn(archived)
                    .times(archivedCalls);
        }
        replay(resolver);
        return resolver;
    }

    private EpicArchiveLedger ledger(EpicLedgerResolverPort resolver) {
        return new EpicArchiveLedger(base, PROJECT, epicId, locks, resolver, audit, Clock.fixed(AT, ZoneOffset.UTC));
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
        void movesLedgerFromResolverDirectories() throws IOException {
            Files.writeString(active.resolve("inbox.jsonl"), "{\"event\":\"message\"}\n");
            var resolver = resolver(1, 1);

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
            var resolver = resolver(2, 2);
            var ledger = ledger(resolver);
            var between = new EpicArchiveLedger.Hook() {
                @Override
                public void after(Step step) {
                    if (step == Step.AFTER_HEADER_WRITE) {
                        throw new IllegalStateException("crash between write and move");
                    }
                }
            };

            assertThrows(IllegalStateException.class, () -> ledger.archive(TerminalReason.COMPLETED, AT, between),
                    "the crash interrupts the first run");
            var headerMid = EpicHeaderCodec.read(active.resolve("epic.json"), read(active.resolve("epic.json")));
            assertAll("after the crash between the steps",
                    () -> assertTrue(Files.exists(active), "the ledger is still active"),
                    () -> assertFalse(Files.exists(archived), "the ledger is not yet archived"),
                    () -> assertEquals(Lifecycle.TERMINAL, headerMid.lifecycle(),
                            "the header write committed before the crash"),
                    () -> assertEquals(AT, headerMid.archivedAt(), "the archive flag is durable"));
            var resumed = ledger.archive(TerminalReason.COMPLETED, AT);

            assertAll("the resumed run",
                    () -> assertInstanceOf(EpicArchiveLedger.Archived.class, resumed,
                            "the next run finishes the move"),
                    () -> assertFalse(Files.exists(active), "the active directory is gone"),
                    () -> assertTrue(Files.exists(archived.resolve("epic.json")),
                            "the archived ledger holds the header"));
            verify(resolver);
        }

        @Test
        @DisplayName("a crash after the move completes on the next run without changing anything")
        void crashAfterMoveResumesWithoutChanges() {
            var resolver = resolver(2, 2);
            var ledger = ledger(resolver);
            var after = new EpicArchiveLedger.Hook() {
                @Override
                public void after(Step step) {
                    if (step == Step.AFTER_MOVE) {
                        throw new IllegalStateException("crash after move");
                    }
                }
            };

            assertThrows(IllegalStateException.class, () -> ledger.archive(TerminalReason.COMPLETED, AT, after),
                    "the crash interrupts after the move");
            var before = read(archived.resolve("epic.json"));
            var resumed = ledger.archive(TerminalReason.COMPLETED, AT);

            assertAll("the resumed run",
                    () -> assertInstanceOf(EpicArchiveLedger.AlreadyArchived.class, resumed,
                            "the next run sees the move already done"),
                    () -> assertArrayEquals(before, read(archived.resolve("epic.json")),
                            "the header is unchanged after the second run"));
            verify(resolver);
        }

        @Test
        @DisplayName("a second run changes nothing")
        void secondRunChangesNothing() {
            var resolver = resolver(2, 2);
            var ledger = ledger(resolver);
            assertInstanceOf(EpicArchiveLedger.Archived.class,
                    ledger.archive(TerminalReason.CANCELLED, AT), "the first run archives the ledger");
            var before = read(archived.resolve("epic.json"));

            var second = ledger.archive(TerminalReason.CANCELLED, AT);

            assertAll("the idempotent second run",
                    () -> assertInstanceOf(EpicArchiveLedger.AlreadyArchived.class, second,
                            "the second run answers already archived"),
                    () -> assertArrayEquals(before, read(archived.resolve("epic.json")),
                            "the second run rewrites nothing"));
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

        private static boolean holds(Map<EpicNextWork.Outcome, java.util.function.BooleanSupplier> predicates,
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

        @Test
        @DisplayName("archive_landed writes epic.archived with the completed terminal reason")
        void archiveLandedWritesArchived() {
            writeStatus(status());
            var resolver = resolver(0, 0);
            var header = header(Lifecycle.TERMINAL, TerminalReason.COMPLETED);

            var updated = ledger(resolver).settleTerminal(EpicNextWork.Outcome.ARCHIVE_LANDED, header, AT);

            var read = readStatus();
            assertAll("the archived status",
                    () -> assertTrue(updated.isPresent(), "the landed archive writes the epic status"),
                    () -> assertEquals("epic.archived", read.state(), "the state is epic.archived"),
                    () -> assertEquals("completed", read.terminalReason(), "the terminal reason is completed"),
                    () -> assertEquals("completed", read.phase(), "the phase is completed"),
                    () -> assertEquals("epic.archived", updated.orElseThrow().state(),
                            "the returned status is the written one"));
            verify(resolver);
        }

        @Test
        @DisplayName("cancel_landed writes epic.aborted with the cancelled terminal reason and nothing else does")
        void cancelLandedWritesAborted() {
            writeStatus(status());
            var resolver = resolver(0, 0);
            var cancelled = header(Lifecycle.TERMINAL, TerminalReason.CANCELLED);
            var ledger = ledger(resolver);

            var notLanded = ledger.settleTerminal(EpicNextWork.Outcome.LEDGER_UNLANDED, cancelled, AT);
            var wrongReason = ledger.settleTerminal(EpicNextWork.Outcome.ARCHIVE_LANDED, cancelled, AT);
            var afterUnlanded = readStatus();
            var landed = ledger.settleTerminal(EpicNextWork.Outcome.CANCEL_LANDED, cancelled, AT);

            var read = readStatus();
            assertAll("the aborted status",
                    () -> assertTrue(notLanded.isEmpty(), "an unlanded archive writes no terminal status"),
                    () -> assertTrue(wrongReason.isEmpty(), "a wrong outcome writes no terminal status"),
                    () -> assertEquals("epic.next-work", afterUnlanded.state(),
                            "the status stays live until the landed outcome"),
                    () -> assertFalse(afterUnlanded.terminalReason() != null,
                            "the terminal reason follows only the landed archive"),
                    () -> assertTrue(landed.isPresent(), "the landed cancel writes the epic status"),
                    () -> assertEquals("epic.aborted", read.state(), "the state is epic.aborted"),
                    () -> assertEquals("cancelled", read.terminalReason(), "the terminal reason is cancelled"),
                    () -> assertEquals("aborted", read.phase(), "the phase is aborted"));
            verify(resolver);
        }
    }
}
