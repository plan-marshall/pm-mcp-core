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
import static org.easymock.EasyMock.newCapture;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.DecisionRecord.Decider;
import de.planmarshall.core.store.DecisionRecord.DecisionKind;
import de.planmarshall.core.store.DecisionRecord.Event;
import de.planmarshall.core.store.DecisionRecord.Evidence;
import de.planmarshall.core.store.DecisionRecord.Subject;
import de.planmarshall.core.store.DecisionRecord.SubjectKind;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.core.toon.ToonEncoder;
import de.planmarshall.core.toon.ToonValue.ToonObject;

/**
 * The facts snapshot of a judgment decision (Store Schemas § Decision Log, Facts Snapshot): written once per distinct
 * content to {@code decision-facts/<facts_digest>.toon}, where the digest is the SHA-256 of the canonical TOON text the
 * file holds; an existing file is never written again, a different content writes another file, and the record's
 * {@code evidence.facts_digest} names it.
 */
@EnableGeneratorController
@DisplayName("Decision facts snapshot")
class DecisionFactsTest {

    private static final String PROJECT = "project-" + CoreGenerators.lowerCaseWords(3, 20).next();
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);

    @TempDir
    Path base;

    private JournalScope scope;
    private RecordingLockManager locks;
    private AuditSink audit;

    @BeforeEach
    void createScope() throws IOException {
        scope = JournalScope.plan(base, PROJECT, "plan-" + CoreGenerators.lowerCaseWords(3, 20).next());
        Files.createDirectories(scope.journalFile().getParent());
        locks = new RecordingLockManager();
        audit = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
    }

    private static ToonObject facts() {
        return ToonObject.builder()
                .add("question", "Q-" + "%03d".formatted(Generators.integers(1, 999).next()))
                .add("option", Generators.letterStrings(5, 20).next())
                .build();
    }

    private DecisionFacts.Snapshot writeSnapshot(ToonObject facts, boolean commit) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, audit, CLOCK);
            var snapshot = DecisionFacts.write(write, facts);
            if (commit && snapshot.created()) {
                write.commit();
            }
            return snapshot;
        }
    }

    @Test
    @DisplayName("a snapshot is written once to decision-facts/<facts_digest>.toon with the canonical TOON text")
    void snapshotWrittenOnce() {
        var facts = facts();
        var canonical = ToonEncoder.encode(facts);
        var digest = StoreDigest.of(canonical.getBytes(UTF_8)).sha256();

        var snapshot = writeSnapshot(facts, true);

        assertAll(
                () -> assertTrue(snapshot.created(), "the first write should create the snapshot"),
                () -> assertEquals(digest, snapshot.digest(), "the digest should be the SHA-256 of the canonical TOON"),
                () -> assertEquals("decision-facts/" + digest + ".toon", snapshot.storePath(),
                        "the snapshot should lie below decision-facts by digest"),
                () -> assertEquals(canonical, Files.readString(snapshot.file(), UTF_8),
                        "the file should hold the canonical TOON text"),
                () -> assertEquals(canonical, snapshot.toon(), "the snapshot should carry the canonical TOON text"));
    }

    @Test
    @DisplayName("a second write of the same content writes nothing, and a different content writes another file")
    void secondWriteAndDifferentContent() {
        var facts = facts();
        var first = writeSnapshot(facts, true);

        var second = writeSnapshot(facts, true);
        var otherFacts = ToonObject.builder().add("question", "Q-999").add("option", "another")
                .add("extra", "value").build();
        var other = writeSnapshot(otherFacts, true);

        assertAll(
                () -> assertFalse(second.created(), "the second write of the same content should write nothing"),
                () -> assertEquals(first.digest(), second.digest(),
                        "the second write should return the same snapshot"),
                () -> assertEquals(first.file(), second.file(),
                        "the second write should name the same snapshot file"),
                () -> assertTrue(other.created(), "a different content should write another file"),
                () -> assertNotEquals(first.digest(), other.digest(), "the different content should have a different digest"),
                () -> assertTrue(Files.exists(first.file()), "the first snapshot should still exist"),
                () -> assertTrue(Files.exists(other.file()), "the second snapshot should exist beside the first"));
    }

    @Test
    @DisplayName("an existing snapshot file is never written again")
    void existingFileIsNeverWrittenAgain() throws Exception {
        var facts = facts();
        var canonical = ToonEncoder.encode(facts);
        var digest = StoreDigest.of(canonical.getBytes(UTF_8)).sha256();
        var file = scope.resolve("decision-facts").resolve(digest + ".toon");
        Files.createDirectories(file.getParent());
        // Fixture content: a pre-existing damaged file at the digest path must survive untouched.
        Files.writeString(file, "kept", UTF_8);

        var snapshot = writeSnapshot(facts, true);

        assertAll(
                () -> assertFalse(snapshot.created(), "an existing snapshot file should not be written again"),
                () -> assertEquals("kept", Files.readString(file, UTF_8),
                        "the existing file should stay untouched"));
    }

    @Test
    @DisplayName("the workspace scope writes its snapshot below workspace/decision-facts")
    void workspaceSnapshotLiesBelowWorkspace() throws Exception {
        var workspace = JournalScope.workspace(base, PROJECT);
        Files.createDirectories(workspace.journalFile().getParent());
        var facts = facts();
        var canonical = ToonEncoder.encode(facts);
        var digest = StoreDigest.of(canonical.getBytes(UTF_8)).sha256();

        DecisionFacts.Snapshot snapshot;
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(workspace.lockKey());
            var write = ScopeTransaction.open(transaction, workspace, audit, CLOCK);
            snapshot = DecisionFacts.write(write, facts);
            write.commit();
        }

        assertAll(
                () -> assertEquals("workspace/decision-facts/" + digest + ".toon", snapshot.storePath(),
                        "the workspace snapshot should lie below workspace"),
                () -> assertEquals(workspace.resolve("workspace/decision-facts").resolve(digest + ".toon"),
                        snapshot.file(), "the workspace snapshot file should be the workspace path"),
                () -> assertEquals(canonical, Files.readString(snapshot.file(), UTF_8),
                        "the workspace snapshot should hold the canonical TOON"));
    }

    @Test
    @DisplayName("the record's evidence.facts_digest names the snapshot file")
    void recordEvidenceNamesSnapshot() {
        var snapshot = writeSnapshot(facts(), true);
        var decisionRecord = DecisionRecord.builder()
                .event(Event.DECIDED)
                .decisionId("D-0001")
                .declarationDigest(null)
                .decisionPoint("outline.change-type")
                .stateId("phase-3-outline")
                .subject(new Subject(SubjectKind.QUESTION, "Q-001"))
                .decisionKind(DecisionKind.APPROACH)
                .decider(Decider.builder().kind(DeciderKind.ROLE).role("review").build())
                .evidence(new Evidence(snapshot.digest(), List.of("pm://plan/p/question/Q-001")))
                .options(List.of("keep"))
                .confidence(70)
                .measurements(List.of())
                .choice("keep")
                .reason("below_threshold")
                .rationale("the measured overlap stays below the threshold")
                .headSha("0123456789abcdef0123456789abcdef01234567")
                .follows(null)
                .cause(null)
                .ref(null)
                .at(Instant.parse("2026-12-01T10:00:00Z"))
                .build();
        var line = new String(DecisionRecordCodec.write(decisionRecord), UTF_8);
        var digest = snapshot.digest();

        assertAll(
                () -> assertTrue(line.contains("\"facts_digest\":\"" + digest + "\""),
                        "the record should name the snapshot digest"),
                () -> assertEquals("decision-facts/" + digest + ".toon",
                        scope.pathBase().relativize(snapshot.file()).toString().replace('\\', '/'),
                        "the snapshot should lie at its digest path"));
    }

    @Test
    @DisplayName("a snapshot not referenced by a decision is kept")
    void unreferencedSnapshotIsKept() {
        var first = writeSnapshot(facts(), true);
        var second = writeSnapshot(ToonObject.builder().add("question", "Q-777")
                .add("option", Generators.letterStrings(5, 20).next()).add("extra", "other").build(), true);

        assertAll(
                () -> assertTrue(Files.exists(first.file()), "an unreferenced snapshot should be kept"),
                () -> assertTrue(Files.exists(second.file()), "the second snapshot should be kept too"),
                () -> assertFalse(Files.exists(scope.resolve("decision-log.jsonl")),
                        "no decision log should exist to reference the snapshots"));
    }

    @Test
    @DisplayName("a machine or lesson scope is refused a decision facts snapshot")
    void machineScopeIsRefused() throws Exception {
        var machine = JournalScope.machine(base);
        Files.createDirectories(machine.journalFile().getParent());
        var lessons = JournalScope.lessons(base, PROJECT);
        Files.createDirectories(lessons.journalFile().getParent());

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> writeIn(machine), "machine scope refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> writeIn(lessons), "lessons scope refused"));
    }

    @Test
    @DisplayName("a committed transaction refuses a repeated write even when the snapshot exists")
    void committedTransactionRefusesReuse() {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, audit, CLOCK);
            var facts = facts();
            DecisionFacts.write(write, facts);
            write.commit();

            assertThrows(IllegalStateException.class, () -> DecisionFacts.write(write, facts),
                    "a committed transaction should refuse an existing snapshot");
        }
    }

    @Test
    @DisplayName("a blocked directory leaves no target and the same transaction retries cleanly")
    void blockedDirectoryLeavesNoTarget() throws Exception {
        var facts = facts();
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, audit, CLOCK);
            var blocker = scope.resolve(DecisionFacts.DIRECTORY);
            Files.writeString(blocker, "blocked", UTF_8);

            assertThrows(UncheckedIOException.class, () -> DecisionFacts.write(write, facts),
                    "a blocked snapshot directory should be refused");
            assertTrue(write.targetPaths().isEmpty(), "the failed write should leave no target");
            Files.delete(blocker);
            var snapshot = DecisionFacts.write(write, facts);
            write.commit();

            assertTrue(Files.exists(snapshot.file()), "the retried write should create the snapshot");
        }
    }

    private void writeIn(JournalScope other) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(other.lockKey());
            var write = ScopeTransaction.open(transaction, other, audit, CLOCK);
            DecisionFacts.write(write, facts());
        }
    }
}
