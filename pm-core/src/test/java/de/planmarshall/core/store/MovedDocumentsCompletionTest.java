/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import org.easymock.Capture;
import org.easymock.CaptureType;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.log.CoreLogMessages;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.spi.RemovalRequest;
import de.planmarshall.core.store.MovedDocumentsCompletion.Completed;
import de.planmarshall.core.store.MovedDocumentsCompletion.Held;
import de.planmarshall.core.store.MovedDocumentsCompletion.NothingMoved;
import de.planmarshall.core.store.MovedDocumentsCompletion.Outcome;
import de.planmarshall.core.store.PendingEntryRecord.Bootstrap;
import de.planmarshall.core.store.PendingEntryRecord.Kind;
import de.planmarshall.core.store.SourceManifest.Source;
import de.planmarshall.core.store.SourceManifest.SourceFile;
import de.planmarshall.core.store.SourceManifest.Trust;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The end of a document move (State Catalogue § Documents as a Source): the record of the entry moves with its sources
 * into the plan, nothing is deleted while the entry exists, and the completion deletes an untracked original only
 * while it holds what the plan holds, whose directories are on disk by then.
 * <p>
 * The file name {@code moved-documents.json}, the paths below {@code sources/} and the state names are the contract;
 * contents, ids and instants are generated.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("The completion of moved documents")
class MovedDocumentsCompletionTest {

    private static final String PROJECT = "pm-mcp-core";
    private static final CrossScopeReconciler.Reconciliation RECONCILIATION = new CrossScopeReconciler.Reconciliation(
            "create_scope.moved_documents", MovedDocuments.FILE_NAME);

    @TempDir
    Path temp;

    private Clock clock;
    private Instant at;
    private EntryId entryId;
    private JournalScope workspace;
    private JournalScope plan;
    private PendingEntryStore entries;
    private RecordingLockManager locks;
    private AuditSink audit;
    private Path originals;

    /** The documents of the entry by the path of their original. */
    private final List<MovedDocuments.Document> moved = new ArrayList<>();

    @BeforeEach
    void createEntry() throws IOException {
        var base = Files.createDirectory(temp.resolve("base"));
        originals = Files.createDirectory(temp.resolve("originals")).toRealPath();
        at = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 2_000_000_000L).next());
        clock = Clock.fixed(at, ZoneOffset.UTC);
        entryId = new EntryId("ent-%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next()));
        workspace = JournalScope.workspace(base, PROJECT);
        plan = JournalScope.plan(base, PROJECT, "plan-" + CoreGenerators.lowerCaseWords(3, 12).next());
        Files.createDirectories(workspace.journalFile().getParent());
        Files.createDirectories(workspace.resolve(PendingEntryStore.DIRECTORY));
        Files.createDirectories(plan.journalFile().getParent());
        entries = new PendingEntryStore(workspace);
        locks = new RecordingLockManager();
        audit = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
        in(workspace, write -> entries.create(write, PendingEntryRecord.builder().entryId(entryId).kind(Kind.PLAN)
                .createdAt(at).updatedAt(at).bootstrap(Bootstrap.builder().state("start.ready").callStack(List.of())
                .facts("{}").options("{}").build())
                .build()));
    }

    private void in(JournalScope scope, Consumer<ScopeTransaction> work) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, audit, clock);
            work.accept(write);
            write.commit();
        }
    }

    /** Stores one document of its own source by move, as the intake does, and leaves its original in place. */
    private Path document(int number, @Nullable String trackedPath) throws IOException {
        var content = Generators.letterStrings(5, 60).next().getBytes(UTF_8);
        var original = Files.write(originals.resolve(number + "-" + CoreGenerators.lowerCaseWords(3, 9).next()),
                content);
        store(number, original, content, trackedPath);
        return original;
    }

    private void store(int number, Path original, byte[] content, @Nullable String trackedPath) {
        var digest = StoreDigest.of(content);
        var stored = "documents/" + number + "/" + original.getFileName();
        var document = MovedDocuments.Document.builder().original(original.toString()).storedPath(stored)
                .sha256(digest.sha256()).trackedPath(trackedPath).build();
        in(workspace, write -> {
            entries.replaceSources(write, entryId, entries.readSources(entryId).orElseThrow()
                    .withSource(Source.builder().sourceId("documents_" + number).kind(SourceManifest.Kind.DOCUMENTS)
                            .reference("documents/" + number).origin("home").trust(Trust.TRUSTED)
                            .files(List.of(new SourceFile(stored, digest.size(), digest.sha256()))).addedAt(at)
                            .build()));
            entries.createSourceParent(entryId, stored);
            write.create(PendingEntryStore.entryPath(entryId, "sources/" + stored), content);
            entries.recordMovedDocuments(write, entryId, List.of(document), List.of());
        });
        moved.add(document);
    }

    /** Commits the new plan with the entry's sources, and the entry's deletion where it is asked for. */
    private void createPlan(boolean deleteEntry) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(workspace.lockKey());
            transaction.acquire(plan.lockKey());
            var workspaceWrite = ScopeTransaction.open(transaction, workspace, audit, clock);
            var target = ScopeTransaction.open(transaction, plan, audit, clock);
            new PendingEntryCreation(workspace).move(workspaceWrite, target, entryId);
            target.commit();
            if (deleteEntry) {
                workspaceWrite.commit();
            }
        }
    }

    private Outcome complete() {
        return complete(SyncedFiles::forceDirectory);
    }

    private Outcome complete(DirectoryForce force) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(workspace.lockKey());
            transaction.acquire(plan.lockKey());
            return new MovedDocumentsCompletion(workspace, audit, clock, force).complete(transaction, plan,
                    plan.resolve("sources"));
        }
    }

    private Completed completed() {
        return assertInstanceOf(Completed.class, complete(), "The moves should be completed");
    }

    private void assertKeptAndLogged(Path original, Completed outcome) {
        assertAll(
                () -> assertTrue(Files.exists(original, LinkOption.NOFOLLOW_LINKS),
                        "The original should be kept"),
                () -> assertEquals(List.of(original.toString()), outcome.kept(), "The outcome should name the kept one"),
                () -> assertEquals(Optional.empty(), MovedDocuments.of(plan),
                        "A later start should not try the kept one again"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                CoreLogMessages.WARN.MOVED_DOCUMENT_NOT_DELETED.resolveIdentifierString());
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, original.toString());
    }

    @Nested
    @DisplayName("while the entry exists")
    class EntryExists {

        @Test
        @DisplayName("a stored move deletes nothing and records original, digest and tracked path")
        void recorded() throws Exception {
            var untracked = document(1, null);
            var tracked = document(2, "docs/tracked.md");

            var recorded = entries.readMovedDocuments(entryId).orElseThrow();

            assertAll(
                    () -> assertEquals(new MovedDocuments(entryId, moved), recorded, "The entry should record both"),
                    () -> assertTrue(Files.exists(untracked), "The untracked original should still exist"),
                    () -> assertTrue(Files.exists(tracked), "The tracked original should still exist"));
        }

        @Test
        @DisplayName("an abandoned start leaves every original and takes the record with it")
        void abandoned() throws Exception {
            var original = document(1, null);

            in(workspace, write -> entries.remove(write, entryId));

            assertAll(
                    () -> assertTrue(Files.exists(original), "An abandoned start should delete no original"),
                    () -> assertEquals(Optional.empty(), entries.readMovedDocuments(entryId),
                            "The record should be gone with the entry"));
        }

        @Test
        @DisplayName("a removed source takes its original out of the record; the other one stays in it")
        void sourceRemoved() throws Exception {
            document(1, null);
            document(2, null);

            var held = entries.readSources(entryId).orElseThrow();

            in(workspace, write -> entries.replaceSources(write, entryId,
                    new SourceManifest(held.revision() + 1, List.of(held.source("documents_2").orElseThrow()))));

            assertEquals(List.of(moved.getLast()), entries.readMovedDocuments(entryId).orElseThrow().documents(),
                    "Only the held document should be recorded");
        }

        @Test
        @DisplayName("an original picked twice is recorded once, with its later copy")
        void pickedTwice() throws Exception {
            var original = document(1, null);
            var later = Files.write(original, Generators.letterStrings(61, 80).next().getBytes(UTF_8));
            store(2, later, Files.readAllBytes(later), null);

            assertEquals(List.of(moved.getLast()), entries.readMovedDocuments(entryId).orElseThrow().documents(),
                    "The later copy should stand for the original");
        }

        @Test
        @DisplayName("an original that stays at a later pick leaves the record; the other one stays in it")
        void keptAtALaterPick() throws Exception {
            var kept = document(1, null);
            var other = document(2, null);

            in(workspace, write -> entries.recordMovedDocuments(write, entryId, List.of(), List.of(kept)));

            assertEquals(List.of(other.toString()), entries.readMovedDocuments(entryId).orElseThrow().documents()
                    .stream().map(MovedDocuments.Document::original).toList(), "Only the other one should be recorded");
        }

        @Test
        @DisplayName("a record that names another entry is refused")
        void foreignRecord() throws Exception {
            document(1, null);
            var file = workspace.resolve(PendingEntryStore.entryPath(entryId, MovedDocuments.FILE_NAME));
            var other = "ent-" + (entryId.value().endsWith("0") ? "1" : "0").repeat(16);
            Files.writeString(file, Files.readString(file).replace(entryId.value(), other));

            assertThrows(StoreRefusal.class, () -> entries.readMovedDocuments(entryId),
                    "The record of another entry should be refused");
        }

        @Test
        @DisplayName("the plan's completion deletes nothing while a kept entry of the move exists")
        void entryKept() throws Exception {
            var original = document(1, null);
            createPlan(false);

            var outcome = complete();

            assertAll(
                    () -> assertEquals(new Held(Held.Cause.ENTRY_EXISTS), outcome, "The move should wait"),
                    () -> assertTrue(Files.exists(original), "No original goes while the entry exists"),
                    () -> assertTrue(MovedDocuments.of(plan).isPresent(), "The plan should keep the record"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    CoreLogMessages.WARN.MOVED_DOCUMENTS_HELD.resolveIdentifierString());
        }
    }

    @Nested
    @DisplayName("after the creation")
    class AfterTheCreation {

        @Test
        @DisplayName("deletes the untracked original, asks for the removal of the tracked one and keeps it")
        void untrackedAndTracked() throws Exception {
            var untracked = document(1, null);
            var tracked = document(2, "docs/tracked.md");
            var content = Files.readAllBytes(untracked);
            createPlan(true);

            var outcome = completed();

            var request = new RemovalRequest(List.of(new RemovalRequest.Document("docs/tracked.md",
                    moved.getLast().sha256())));
            assertAll(
                    () -> assertFalse(Files.exists(untracked), "The untracked original should be deleted"),
                    () -> assertTrue(Files.exists(tracked), "The tracked original is the landing's"),
                    () -> assertEquals(new Completed(request, List.of(untracked.toString()), List.of()), outcome,
                            "The removal names the tracked"),
                    () -> assertArrayEquals(content, Files.readAllBytes(plan.resolve("sources/"
                            + moved.getFirst().storedPath())), "The plan should hold the deleted document"),
                    () -> assertEquals(request, MovedDocuments.of(plan).orElseThrow().removal(),
                            "The tracked one stays recorded until it landed"));
            LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, MovedDocumentsCompletion.class);
        }

        @Test
        @DisplayName("a second run deletes no file that was put back, and an ended removal closes the record")
        void repeated() throws Exception {
            var untracked = document(1, null);
            document(2, "docs/tracked.md");
            var content = Files.readAllBytes(untracked);
            createPlan(true);
            completed();
            Files.write(untracked, content);

            completed();

            assertTrue(Files.exists(untracked), "A file put back later should never be deleted");
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(plan.lockKey());
                new MovedDocumentsCompletion(workspace, audit, clock).removalEnded(transaction, plan);
            }
            assertEquals(new NothingMoved(), complete(), "The ended removal should close the record");
        }

        @Test
        @DisplayName("matched control: a start that moved no document answers NothingMoved")
        void nothingMoved() {
            createPlan(true);

            assertEquals(new NothingMoved(), complete(), "A start without a move has nothing to do");
        }

        @Test
        @DisplayName("forces every directory of the copies and those above them before the first deletion")
        void forcedBeforeTheDeletion() throws Exception {
            var original = document(1, null);
            createPlan(true);
            var forced = new ArrayList<Path>();
            var gone = new ArrayList<Path>();

            complete(directory -> {
                forced.add(directory);
                if (!Files.exists(original)) {
                    gone.add(directory);
                }
            });

            var sources = plan.resolve("sources");
            assertAll(
                    () -> assertTrue(forced.containsAll(List.of(sources.resolve("documents/1"),
                                    sources.resolve("documents"), sources, plan.pathBase(), plan.pathBase().getParent())),
                            "The whole chain should be forced"),
                    () -> assertEquals(List.of(), gone, "No original goes before the chain is forced"),
                    () -> assertFalse(Files.exists(original), "The original should be deleted afterwards"));
        }

        @Test
        @DisplayName("copies that cannot be forced to disk leave every original and the record, logged")
        void notDurable() throws Exception {
            var original = document(1, null);
            createPlan(true);

            var outcome = complete(_ -> {
                throw new IOException("no sync");
            });

            assertAll(
                    () -> assertEquals(new Held(Held.Cause.NOT_DURABLE), outcome, "The move should be held"),
                    () -> assertTrue(Files.exists(original), "The original should be kept"),
                    () -> assertTrue(MovedDocuments.of(plan).isPresent(), "The next start should try again"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    CoreLogMessages.WARN.MOVED_DOCUMENTS_HELD.resolveIdentifierString());
        }

        @Test
        @DisplayName("a record edited outside a transaction deletes nothing and is logged")
        void editedRecord() throws Exception {
            var original = document(1, null);
            var foreign = Files.write(originals.resolve("foreign"), Files.readAllBytes(original));
            createPlan(true);
            var file = plan.resolve(MovedDocuments.FILE_NAME);
            Files.writeString(file, Files.readString(file).replace(original.toString(), foreign.toString()));

            var outcome = complete();

            assertAll(
                    () -> assertEquals(new Held(Held.Cause.RECORD_EDITED), outcome, "The move should be held"),
                    () -> assertTrue(Files.exists(foreign), "The file an edit named should be kept"),
                    () -> assertTrue(Files.exists(original), "The original should be kept as well"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    CoreLogMessages.WARN.MOVED_DOCUMENTS_HELD.resolveIdentifierString());
        }

        @Test
        @DisplayName("deletes nothing while the directory that holds sources/, or any one above it, is not on disk")
        void scopeDirectoryNotDurable() throws Exception {
            var original = document(1, null);
            createPlan(true);
            var planDirectory = plan.resolve("sources").getParent();

            var projectDirectory = planDirectory.getParent().getParent();
            for (var failing : List.of(planDirectory, planDirectory.getParent(), projectDirectory,
                    projectDirectory.getParent())) {
                var outcome = complete(directory -> {
                    if (directory.equals(failing)) {
                        throw new IOException("not forced");
                    }
                });

                assertEquals(new Held(Held.Cause.NOT_DURABLE), outcome, "The move should be held");
            }
            assertTrue(Files.exists(original), "The original should be kept while held");
        }

        @Test
        @DisplayName("a directory above that may be written to and not opened holds the move with its record")
        void directoryNotReadable() throws Exception {
            var original = document(1, null);
            createPlan(true);

            var outcome = complete(directory -> {
                if (directory.equals(temp)) {
                    throw new AccessDeniedException(directory.toString());
                }
            });

            assertAll(
                    () -> assertEquals(new Held(Held.Cause.NOT_DURABLE), outcome, "The move should be held"),
                    () -> assertTrue(Files.exists(original), "The original should be kept while held"),
                    () -> assertTrue(MovedDocuments.of(plan).isPresent(), "The record should stay for a retry"));
        }

        @ParameterizedTest(name = "not permitted: {0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("matched control: a directory above that may not be written to holds nothing, whatever the force says")
        void directoryOfSomebodyElse(boolean notPermitted) throws Exception {
            var original = document(1, null);
            createPlan(true);
            var root = temp.getRoot();
            assumeFalse(Files.isWritable(root), "a superuser writes to every directory");

            var outcome = complete(directory -> {
                if (directory.equals(root)) {
                    // A mount point such as /proc opens and answers the force with "Invalid argument"
                    throw notPermitted ? new AccessDeniedException(directory.toString())
                            : new IOException("Invalid argument");
                }
            });

            assertInstanceOf(Completed.class, outcome, "The move should be completed");
            assertFalse(Files.exists(original), "The original should be deleted");
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a record that became a link holds the move, logged, and fails no caller")
        void recordIsALink() throws Exception {
            var original = document(1, null);
            createPlan(true);
            var file = plan.resolve(MovedDocuments.FILE_NAME);
            Files.createSymbolicLink(file, Files.move(file, temp.resolve("elsewhere.json")));

            var outcome = complete();

            assertEquals(new Held(Held.Cause.FAILED), outcome, "The move should be held");
            assertTrue(Files.exists(original), "The original should be kept while held");
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    CoreLogMessages.WARN.MOVED_DOCUMENTS_HELD.resolveIdentifierString());
        }

        @Test
        @DisplayName("a write of the plan whose audit record is still owed holds the move before the first deletion")
        void journalNotClosed() throws Exception {
            var original = document(1, null);
            createPlan(true);
            var refusing = refusingAudit();
            var completion = new MovedDocumentsCompletion(workspace, refusing, clock);

            try (var transaction = locks.openTransaction()) {
                transaction.acquire(workspace.lockKey());
                transaction.acquire(plan.lockKey());
                writeOwed(transaction, refusing);

                assertEquals(new Held(Held.Cause.FAILED), completion.complete(transaction, plan,
                        plan.resolve("sources")), "The move should be held");
            }
            assertTrue(Files.exists(original), "The original should be kept while held");
            assertInstanceOf(Completed.class, complete(), "The next start should complete the move");
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    CoreLogMessages.WARN.MOVED_DOCUMENTS_HELD.resolveIdentifierString());
        }

        @Test
        @DisplayName("a reconciliation is owed by the completing transaction and handed over by its recovery")
        void reconciliationIsOwed() throws Exception {
            var original = document(1, null);
            createPlan(true);
            Capture<AuditEvent> audited = newCapture(CaptureType.ALL);
            var refusedOnce = AuditSinkDoubles.refusing(audited);

            try (var transaction = locks.openTransaction()) {
                transaction.acquire(workspace.lockKey());
                transaction.acquire(plan.lockKey());
                new MovedDocumentsCompletion(workspace, refusedOnce, clock).complete(transaction, plan,
                        plan.resolve("sources"), RECONCILIATION);
                assertTrue(Files.exists(plan.journalFile()), "A refused record should stay owed");
                JournalRecovery.recover(transaction, plan, refusedOnce);
            }

            assertFalse(Files.exists(original), "The original should be deleted");
            assertEquals(1, audited.getValues().stream()
                            .filter(event -> "cross_scope_reconciled".equals(event.event())).count(),
                    "The recovery should hand the record over once");
        }

        private AuditSink refusingAudit() {
            AuditSink refusing = createMock(AuditSink.class);
            refusing.append(anyObject(AuditEvent.class));
            expectLastCall().andThrow(new UncheckedIOException(new IOException("no audit log"))).anyTimes();
            replay(refusing);
            return refusing;
        }

        /** A write of the plan whose audit record the sink does not take. */
        private void writeOwed(LockTransaction transaction, AuditSink refusing) {
            var write = ScopeTransaction.open(transaction, plan, refusing, clock);
            write.replace("note.json", "{}".getBytes(UTF_8));
            OrderedWrite.oweReconciled(write, RECONCILIATION);
            write.commit();
        }

        @Test
        @DisplayName("an ended removal leaves the record alone while a write of the plan is still owed")
        void removalEndedOverAnOwedWrite() throws Exception {
            document(1, "docs/tracked.md");
            createPlan(true);
            var file = plan.resolve(MovedDocuments.FILE_NAME);
            var before = Files.readString(file);
            var refusing = refusingAudit();

            try (var transaction = locks.openTransaction()) {
                transaction.acquire(plan.lockKey());
                writeOwed(transaction, refusing);
                new MovedDocumentsCompletion(workspace, refusing, clock).removalEnded(transaction, plan);
            }

            assertEquals(before, Files.readString(file), "The record should keep the tracked original");
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    CoreLogMessages.WARN.MOVED_DOCUMENTS_HELD.resolveIdentifierString());
        }

        @ParameterizedTest(name = "still parses: {0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("an ended removal leaves a record alone that was edited outside a transaction")
        void removalEndedOverAnEdit(boolean parses) throws Exception {
            document(1, "docs/tracked.md");
            createPlan(true);
            var file = plan.resolve(MovedDocuments.FILE_NAME);
            Files.writeString(file, parses ? Files.readString(file).replace("docs/tracked.md", "docs/other.md") : "{");
            var edited = Files.readString(file);

            try (var transaction = locks.openTransaction()) {
                transaction.acquire(plan.lockKey());
                new MovedDocumentsCompletion(workspace, audit, clock).removalEnded(transaction, plan);
            }

            assertEquals(edited, Files.readString(file), "The edited record should not be signed");
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    CoreLogMessages.WARN.MOVED_DOCUMENTS_HELD.resolveIdentifierString());
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("an ended removal over a record that became a link is logged and fails no caller")
        void removalEndedOverALink() throws Exception {
            document(1, "docs/tracked.md");
            createPlan(true);
            var file = plan.resolve(MovedDocuments.FILE_NAME);
            var target = Files.move(file, temp.resolve("elsewhere.json"));
            var recorded = Files.readString(target);
            Files.createSymbolicLink(file, target);

            try (var transaction = locks.openTransaction()) {
                transaction.acquire(plan.lockKey());
                new MovedDocumentsCompletion(workspace, audit, clock).removalEnded(transaction, plan);
            }

            assertEquals(recorded, Files.readString(target), "The linked file should not be written");
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    CoreLogMessages.WARN.MOVED_DOCUMENTS_HELD.resolveIdentifierString());
        }

        @Test
        @DisplayName("an unreadable manifest holds the move, logged, and fails no caller")
        void unreadableManifest() throws Exception {
            var original = document(1, null);
            createPlan(true);
            Files.writeString(plan.resolve("sources/sources.json"), "{");

            var outcome = complete();

            assertAll(
                    () -> assertEquals(new Held(Held.Cause.FAILED), outcome, "The move should be held"),
                    () -> assertTrue(Files.exists(original), "The original should be kept while held"),
                    () -> assertTrue(MovedDocuments.of(plan).isPresent(), "The record should stay for a retry"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    CoreLogMessages.WARN.MOVED_DOCUMENTS_HELD.resolveIdentifierString());
        }
    }

    @Nested
    @DisplayName("an original that is not what was stored")
    class Kept {

        @ParameterizedTest(name = "changed to another length: {0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("is kept with its new content and logged")
        void changed(boolean longer) throws Exception {
            var original = document(1, null);
            createPlan(true);
            var content = Files.readAllBytes(original);
            var changed = longer ? (new String(content, UTF_8) + "x").getBytes(UTF_8) : content.clone();
            // Another first byte: the generated content is letters only
            changed[0] = '#';
            Files.write(original, changed);

            var outcome = completed();

            assertArrayEquals(changed, Files.readAllBytes(original), "The changed content should be kept");
            assertKeptAndLogged(original, outcome);
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("became a link: the link and its target are kept and logged")
        void link() throws Exception {
            var original = document(1, null);
            createPlan(true);
            var target = Files.write(originals.resolve("target"), Files.readAllBytes(original));
            Files.delete(original);
            Files.createSymbolicLink(original, target);

            var outcome = completed();

            assertTrue(Files.exists(target), "The target of the link should be kept");
            assertKeptAndLogged(original, outcome);
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("lies below a directory that became a link: the file there is kept and logged")
        void directoryAboveIsALink() throws Exception {
            var original = document(1, null);
            createPlan(true);
            var elsewhere = temp.resolve("elsewhere");
            Files.move(originals, elsewhere);
            Files.createSymbolicLink(originals, elsewhere);

            var outcome = completed();

            assertTrue(Files.exists(elsewhere.resolve(original.getFileName())), "The file behind the link should be kept");
            assertKeptAndLogged(original, outcome);
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("cannot be deleted: it stays and is logged")
        void notDeletable() throws Exception {
            var original = document(1, null);
            createPlan(true);
            var writable = Files.getPosixFilePermissions(originals);
            // Contract literal: the permissions of a directory nothing can be deleted from
            Files.setPosixFilePermissions(originals, PosixFilePermissions.fromString("r-xr-xr-x"));
            try {
                assumeFalse(Files.isWritable(originals), "a superuser deletes from every directory");

                assertKeptAndLogged(original, completed());
            } finally {
                Files.setPosixFilePermissions(originals, writable);
            }
        }

        @Test
        @DisplayName("leaves the record before the first deletion, so that no stop in between brings it back")
        void leavesTheRecordFirst() throws Exception {
            var changed = document(1, null);
            var deletable = document(2, null);
            createPlan(true);
            Files.writeString(changed, "+", StandardOpenOption.APPEND);
            // Every transaction reads the clock before it writes, so its reads show what was deleted by then
            var deletedAtTheWrites = new LinkedHashSet<Boolean>();
            Clock observed = createMock(Clock.class);
            expect(observed.instant()).andAnswer(() -> {
                deletedAtTheWrites.add(!Files.exists(deletable));
                return at;
            }).anyTimes();
            expect(observed.millis()).andAnswer(() -> observed.instant().toEpochMilli()).anyTimes();
            replay(observed);

            final Outcome outcome;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(workspace.lockKey());
                transaction.acquire(plan.lockKey());
                outcome = new MovedDocumentsCompletion(workspace, audit, observed).complete(transaction, plan,
                        plan.resolve("sources"));
            }

            assertEquals(List.of(false, true), List.copyOf(deletedAtTheWrites), "The kept one should be written out first");
            assertEquals(new Completed(new RemovalRequest(List.of()), List.of(deletable.toString()),
                    List.of(changed.toString())), outcome, "One should be gone and one kept");
            assertKeptAndLogged(changed, assertInstanceOf(Completed.class, outcome, "The move should be completed"));
        }

        @Test
        @DisplayName("has no copy in the plan any more: it is kept and logged")
        void copyGone() throws Exception {
            var original = document(1, null);
            createPlan(true);
            Files.delete(plan.resolve("sources/" + moved.getFirst().storedPath()));

            assertKeptAndLogged(original, completed());
        }

        @Test
        @DisplayName("matched control: one that someone deleted already is no kept original and logs nothing")
        void goneAlready() throws Exception {
            Files.delete(document(1, null));
            createPlan(true);

            var outcome = completed();

            assertEquals(List.of(), outcome.kept(), "An original that is gone was not kept");
            LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, MovedDocumentsCompletion.class);
        }
    }

    @Nested
    @DisplayName("with an epic as the target")
    class EpicTarget {

        private JournalScope epic;
        private EpicSources ledger;
        private PendingEntryCreation creation;

        @BeforeEach
        void createLedger() throws IOException {
            epic = JournalScope.epic(temp.resolve("base"), PROJECT, "epic-" + CoreGenerators.lowerCaseWords(3, 12).next());
            Files.createDirectories(epic.journalFile().getParent());
            // Layout contract: the shared epic worktree below the primary checkout
            var worktree = Files.createDirectories(
                    temp.toRealPath().resolve("primary/.marshall/local/worktrees/_epics"));
            var resolver = new EpicLedgerResolver(worktree);
            ledger = new EpicSources(resolver.ledgerDirectory(epic.scopeId()));
            creation = new PendingEntryCreation(workspace, resolver);
        }

        /** Commits the new epic with its ledger copy, and the entry's deletion where it is asked for. */
        private void createEpic(boolean deleteEntry) {
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(workspace.lockKey());
                transaction.acquire(epic.lockKey());
                var workspaceWrite = ScopeTransaction.open(transaction, workspace, audit, clock);
                var target = ScopeTransaction.open(transaction, epic, audit, clock);
                creation.move(workspaceWrite, target, entryId);
                target.commit();
                if (deleteEntry) {
                    workspaceWrite.commit();
                }
            }
        }

        private Outcome completeEpic(DirectoryForce force) {
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(workspace.lockKey());
                transaction.acquire(epic.lockKey());
                return new MovedDocumentsCompletion(workspace, audit, clock, force).complete(transaction, epic,
                        ledger.directory());
            }
        }

        @Test
        @DisplayName("deletes the untracked original once the ledger holds its copy, and names the tracked one")
        void untrackedAndTracked() throws Exception {
            var untracked = document(1, null);
            var tracked = document(2, "docs/tracked.md");
            var content = Files.readAllBytes(untracked);
            createEpic(true);
            var copies = new ArrayList<Boolean>();

            var outcome = completeEpic(directory -> copies.add(Files.exists(untracked)
                    && Files.exists(ledger.directory().resolve(moved.getFirst().storedPath()))));

            var request = new RemovalRequest(List.of(new RemovalRequest.Document("docs/tracked.md",
                    moved.getLast().sha256())));
            assertAll(
                    () -> assertEquals(new Completed(request, List.of(untracked.toString()), List.of()), outcome,
                            "The removal should name the tracked one"),
                    () -> assertFalse(copies.contains(false), "The ledger should be forced before a deletion"),
                    () -> assertFalse(copies.isEmpty(), "The directories of the ledger should be forced"),
                    () -> assertFalse(Files.exists(untracked), "The untracked original should be deleted"),
                    () -> assertTrue(Files.exists(tracked), "The tracked original is the landing's"),
                    () -> assertArrayEquals(content, ledger.content(ledger.read().orElseThrow()
                            .source("documents_1").orElseThrow().files().getFirst()), "The ledger should hold the document"),
                    () -> assertEquals(request, MovedDocuments.of(epic).orElseThrow().removal(),
                            "The tracked one stays recorded until it landed"));
            LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, MovedDocumentsCompletion.class);
        }

        @Test
        @DisplayName("deletes nothing while the entry of the move exists")
        void entryKept() throws Exception {
            var original = document(1, null);
            createEpic(false);

            var outcome = completeEpic(SyncedFiles::forceDirectory);

            assertAll(
                    () -> assertEquals(new Held(Held.Cause.ENTRY_EXISTS), outcome, "The move should wait"),
                    () -> assertTrue(Files.exists(original), "No original goes while the entry exists"),
                    () -> assertTrue(MovedDocuments.of(epic).isPresent(), "The epic should keep the record"));
        }

        @Test
        @DisplayName("keeps the original of a document whose copy left the ledger, logged")
        void copyGone() throws Exception {
            var original = document(1, null);
            var other = document(2, null);
            createEpic(true);
            Files.delete(ledger.directory().resolve(moved.getFirst().storedPath()));

            var outcome = completeEpic(SyncedFiles::forceDirectory);

            assertAll(
                    () -> assertEquals(new Completed(new RemovalRequest(List.of()), List.of(other.toString()),
                            List.of(original.toString())), outcome, "One should be gone and one kept"),
                    () -> assertTrue(Files.exists(original), "The original without a copy should be kept"),
                    () -> assertFalse(Files.exists(other), "The other original should be deleted"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    CoreLogMessages.WARN.MOVED_DOCUMENT_NOT_DELETED.resolveIdentifierString());
        }

        @Test
        @DisplayName("a ledger without the sources holds the move with its record, logged")
        void ledgerWithoutSources() throws Exception {
            var original = document(1, null);
            createEpic(true);
            Files.move(ledger.directory(), ledger.directory().resolveSibling("gone"));

            var outcome = completeEpic(SyncedFiles::forceDirectory);

            assertAll(
                    () -> assertEquals(new Held(Held.Cause.NOT_DURABLE), outcome, "The move should be held"),
                    () -> assertTrue(Files.exists(original), "The original should be kept"),
                    () -> assertTrue(MovedDocuments.of(epic).isPresent(), "The next start should try again"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    CoreLogMessages.WARN.MOVED_DOCUMENTS_HELD.resolveIdentifierString());
        }
    }

    @Nested
    @DisplayName("the record")
    class TheRecord {

        @Test
        @DisplayName("is read back as it was written")
        void roundTrip() throws Exception {
            document(1, null);
            document(2, "docs/tracked.md");
            var recorded = new MovedDocuments(entryId, moved);

            assertEquals(recorded, MovedDocuments.read(Path.of(MovedDocuments.FILE_NAME), recorded.write()),
                    "The record should be read back unchanged");
        }

        @Test
        @DisplayName("refuses a relative original, a leaving path, no digest and a tracked path no removal names")
        void refusesValues() {
            var sha = "0".repeat(64);
            Map<String, Function<MovedDocuments.Document.DocumentBuilder, MovedDocuments.Document.DocumentBuilder>>
                    broken = Map.of(
                            "a relative original", document -> document.original("a.md"),
                            "a stored path that leaves", document -> document.storedPath("../a.md"),
                            "a digest that is none", document -> document.sha256("abc"),
                            "a tracked path that leaves", document -> document.trackedPath("../a.md"));

            assertAll(broken.values().stream().map(breaks -> {
                var document = breaks.apply(MovedDocuments.Document.builder()
                        .original(originals.resolve("a").toString()).storedPath("documents/1/a").sha256(sha));
                return () -> assertThrows(IllegalArgumentException.class, document::build,
                        "A broken value should be refused");
            }));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "{\"format_version\":1,\"entry_id\":\"ent-00000000\"}",
                "{\"format_version\":1,\"entry_id\":\"ent-00000000\",\"documents\":[],\"more\":1}",
                "{\"format_version\":1,\"entry_id\":\"nobody\",\"documents\":[]}",
                "{\"format_version\":1,\"entry_id\":\"ent-00000000\",\"documents\":[{\"original\":\"/a\"}]}"})
        @DisplayName("refuses a document with a missing, an undeclared or a broken field")
        void refusesDocuments(String document) {
            var file = Path.of(MovedDocuments.FILE_NAME);
            var content = document.getBytes(UTF_8);

            assertThrows(StoreRefusal.class, () -> MovedDocuments.read(file, content),
                    "The broken record should be refused");
        }
    }

    @Test
    @DisplayName("the intake's directories are forced up to the workspace before the commit")
    void sourceParentForced() {
        var forced = new ArrayList<Path>();
        var observed = new PendingEntryStore(workspace, forced::add);

        observed.createSourceParent(entryId, "documents/1/d/a.md");

        var sources = entries.sourcesDirectory(entryId);
        assertEquals(List.of(sources.resolve("documents/1/d"), sources.resolve("documents/1"),
                        sources.resolve("documents"), sources, entries.entryDirectory(entryId),
                        entries.directoryPath(), workspace.pathBase()), forced,
                "The whole new chain should be forced");
    }

    @Test
    @DisplayName("a directory that cannot be forced refuses the source before anything is committed")
    void sourceParentNotForced() {
        var failing = new PendingEntryStore(workspace, _ -> {
            throw new IOException("no sync");
        });

        assertThrows(UncheckedIOException.class,
                () -> failing.createSourceParent(entryId, "documents/1/a.md"),
                "The caller should not commit over an unforced chain");
    }
}
