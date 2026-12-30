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
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.planmarshall.core.queue.QueueStore;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.MetricsCodec;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.MetricsStore;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.start.SweepStep.Selection;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The residue steps of the stores (Store Schemas § Evidence-Based Removal Sweeps; Timeouts &amp; Budgets § Retention):
 * the workspace scope's technical rows and the ended task and job records are removed only on positive end evidence
 * plus a recorded instant older than the window, each removal with one audit record. An open row, a row without a
 * recorded instant, a row of a plan and a row whose evidence cannot be read are kept, the last counted as
 * {@code skipped_no_evidence}; an empty population is the explicit state {@code none}. The store formats are the
 * schema's contract and are written literally; ids, instants and texts are generated.
 */
@EnableGeneratorController
@DisplayName("Store residue sweep")
class StoreResidueSweepTest {

    private static final Instant NOW = Instant.parse("2026-12-14T12:00:00Z");
    private static final int WINDOW_DAYS = 90;

    @TempDir
    Path base;

    private final List<AuditEvent> events = new ArrayList<>();
    private String projectId;
    private JournalScope workspace;
    private FileLockManager locks;
    private SweepRetention retention;

    @BeforeEach
    void create() throws IOException {
        projectId = CoreGenerators.lowerCaseWords(3, 12).next();
        workspace = JournalScope.workspace(base, projectId);
        Files.createDirectories(workspace.pathBase().resolve("workspace").resolve("mcp"));
        Files.createDirectories(workspace.pathBase().resolve("workspace").resolve("decision-facts"));
        Files.createDirectories(workspace.pathBase().resolve("pending"));
        Files.createDirectories(workspace.pathBase().resolve("queue"));
        locks = new FileLockManager(events::add);
        retention = new SweepRetention(WINDOW_DAYS, 5, 0, 90);
    }

    private StoreResidueSweep sweep(SweepStep.Name name) {
        return new StoreResidueSweep(name, base, locks, events::add, Clock.fixed(NOW, ZoneOffset.UTC), retention);
    }

    private static JobId jobId() {
        return new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next());
    }

    private static String planId() {
        return RuntimeGenerators.planIds().next();
    }

    private Path store(String name) {
        return workspace.resolve("workspace/" + name);
    }

    private void writeLines(Path file, String... lines) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
    }

    private static String finding(String id, String resolution, String updatedAt) {
        return """
                {"format_version":1,"finding_id":"%s","source":"self_review","severity":"minor","blocking":false,\
                "status":"resolved","resolution":"%s","summary":"s","created_at":"2026-01-01T00:00:00Z",\
                "updated_at":%s}""".formatted(id, resolution, updatedAt == null ? "null" : "\"" + updatedAt + "\"");
    }

    private static String question(String id, String event, String at) {
        return """
                {"format_version":1,"question_id":"%s","event":"%s","at":"%s"}"""
                .formatted(id, event, at);
    }

    private static String verdict(String sha, String screenedAt) {
        return """
                {"format_version":1,"sha256":"%s","verdict":"clean","spans":[],"batch_id":"BT-1",\
                "queue_task_id":"qt-0123456789abcdef","screened_at":"%s"}""".formatted(sha, screenedAt);
    }

    private static String decision(String id, String digest, String at) {
        return """
                {"format_version":1,"event":"decided","decision_id":"%s","at":"%s","evidence":{"facts_digest":%s,\
                "uris":[]}}""".formatted(id, at, digest == null ? "null" : "\"" + digest + "\"");
    }

    private static String old() {
        return NOW.minus(WINDOW_DAYS + 1, ChronoUnit.DAYS).toString();
    }

    private static String young() {
        return NOW.minus(1, ChronoUnit.DAYS).toString();
    }

    private static String digest() {
        return Generators.strings("0123456789abcdef", 64, 64).next();
    }

    private static String otherDigest(String digest) {
        var other = digest();
        while (other.equals(digest)) {
            other = digest();
        }
        return other;
    }

    /** Writes a facts snapshot at the layout's location, workspace/decision-facts/&lt;digest&gt;.toon. */
    private Path snapshot(String digest, Instant modified) throws IOException {
        var file = workspace.pathBase().resolve("workspace").resolve("decision-facts").resolve(digest + ".toon");
        Files.writeString(file, Generators.letterStrings(3, 40).next());
        Files.setLastModifiedTime(file, FileTime.from(modified));
        return file;
    }

    private RecoveryStep.Outcome runWorkspace() {
        return sweep(SweepStep.Name.WORKSPACE_ROWS).run(projectId, NOW);
    }

    @Nested
    @DisplayName("the workspace scope's technical rows")
    class WorkspaceRows {

        @Test
        @DisplayName("removes a closed finding older than the window and keeps a young one and an open one")
        void findings() throws Exception {
            var file = store("findings.jsonl");
            writeLines(file, finding("F-1", "pending", old()), finding("F-1", "fixed", old()),
                    finding("F-2", "fixed", young()), finding("F-3", "pending", old()));

            var outcome = runWorkspace();

            var done = assertInstanceOf(RecoveryStep.Outcome.Done.class, outcome, "the step should be done");
            var kept = Files.readString(file);
            assertAll(
                    () -> assertFalse(kept.contains("\"F-1\""), "the old closed finding is gone with its history"),
                    () -> assertTrue(kept.contains("\"F-2\""), "the young closed finding is kept"),
                    () -> assertTrue(kept.contains("\"F-3\""), "the open finding is kept"),
                    () -> assertTrue(events.stream().anyMatch(event -> AuditEvent.TECHNICAL_RESIDUE_REMOVED
                                    .equals(event.event()) && "F-1".equals(event.details().get(AuditEvent.DETAIL_ID))),
                            "one removal record names the finding"),
                    () -> assertTrue(done.report().contains("removed 1"), "the step reports its count"));
        }

        @Test
        @DisplayName("keeps a row without readable evidence: an unknown resolution and a missing id")
        void unreadableEvidence() throws Exception {
            var file = store("findings.jsonl");
            writeLines(file, finding("F-1", "garbage", old()),
                    "{\"format_version\":1,\"source\":\"self_review\",\"resolution\":\"fixed\","
                            + "\"summary\":\"s\",\"created_at\":\"2026-01-01T00:00:00Z\","
                            + "\"updated_at\":\"" + old() + "\"}");

            var outcome = runWorkspace();

            assertInstanceOf(RecoveryStep.Outcome.Done.class, outcome, "the step should be done");
            assertAll(
                    () -> assertTrue(Files.readString(file).contains("\"F-1\""),
                            "an unknown resolution is no end evidence"),
                    () -> assertTrue(Files.readString(file).contains("\"resolution\":\"fixed\""),
                            "a row without an identifier is no end evidence"),
                    () -> assertTrue(((RecoveryStep.Outcome.Done) outcome).report().contains("skipped no evidence"),
                            "the unknown resolution is reported as skipped"));
        }

        @Test
        @DisplayName("keeps a decision whose facts digest is not a SHA-256")
        void invalidFactsDigest() throws Exception {
            var file = store("decision-log.jsonl");
            writeLines(file, decision("D-0001", "../victim", old()));

            runWorkspace();

            assertTrue(Files.readString(file).contains("D-0001"), "a malformed digest is no end evidence");
        }

        @Test
        @DisplayName("a closed row without a recorded instant is not selected")
        void noRecordedInstant() throws Exception {
            var file = store("findings.jsonl");
            writeLines(file, finding("F-1", "fixed", null));

            runWorkspace();

            assertTrue(Files.readString(file).contains("\"F-1\""), "a row without an instant is kept");
        }

        @Test
        @DisplayName("removes an answered question older than the window and keeps an asked one")
        void questions() throws Exception {
            var file = store("questions.jsonl");
            writeLines(file, question("Q-1", "asked", old()), question("Q-1", "answered", old()),
                    question("Q-2", "asked", old()));

            runWorkspace();

            var kept = Files.readString(file);
            assertAll(
                    () -> assertFalse(kept.contains("\"Q-1\""), "the answered question is gone with its log"),
                    () -> assertTrue(kept.contains("\"Q-2\""), "the asked question is kept"));
        }

        @Test
        @DisplayName("removes a closed decision and its unreferenced facts snapshot, keeping a referenced one")
        void decisions() throws Exception {
            var unreferenced = "b".repeat(64);
            var referenced = "c".repeat(64);
            var unreferencedFile = store("decision-facts/" + unreferenced + ".toon");
            var referencedFile = store("decision-facts/" + referenced + ".toon");
            Files.writeString(unreferencedFile, "facts");
            Files.writeString(referencedFile, "facts");
            var file = store("decision-log.jsonl");
            writeLines(file, decision("D-0001", unreferenced, old()), decision("D-0002", referenced, old()),
                    decision("D-0003", referenced, young()));

            runWorkspace();

            var kept = Files.readString(file);
            assertAll(
                    () -> assertFalse(kept.contains("D-0001"), "the unreferenced decision is gone"),
                    () -> assertTrue(kept.contains("D-0002"), "the referenced decision is kept"),
                    () -> assertFalse(Files.exists(unreferencedFile), "its facts snapshot is gone"),
                    () -> assertTrue(Files.exists(referencedFile), "a referenced facts snapshot stays"));
        }

        @Test
        @DisplayName("removes an old screen verdict and keeps a young one")
        void screenVerdicts() throws Exception {
            var file = store("screen-verdicts.jsonl");
            writeLines(file, verdict("d".repeat(64), old()), verdict("e".repeat(64), young()));

            runWorkspace();

            var kept = Files.readString(file);
            assertAll(
                    () -> assertFalse(kept.contains("d".repeat(64)), "the old verdict is gone"),
                    () -> assertTrue(kept.contains("e".repeat(64)), "the young verdict is kept"));
        }

        @Test
        @DisplayName("removes an old task row of the workspace metrics and keeps its idle row")
        void metrics() {
            var metrics = new MetricsStore(workspace);
            var oldRow = MetricsRow.refused("qt-0123456789abcdef", "implementer", null, MetricsRow.Outcome.SUBMITTED,
                    MetricsRow.SpendClass.SUBMITTED, MetricsRow.Population.MODEL_TASK,
                    Instant.parse(old()));
            var youngRow = MetricsRow.refused("qt-fedcba9876543210", "implementer", null,
                    MetricsRow.Outcome.SUBMITTED, MetricsRow.SpendClass.SUBMITTED,
                    MetricsRow.Population.MODEL_TASK, Instant.parse(young()));
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(workspace.lockKey());
                var scope = ScopeTransaction.open(transaction, workspace, events::add,
                        Clock.fixed(NOW, ZoneOffset.UTC));
                scope.replace("workspace/metrics.json", MetricsCodec.write(new MetricsCodec.Document(
                        List.of(oldRow, youngRow), List.of(), List.of(), List.of())));
                scope.commit();
            }

            runWorkspace();

            var document = metrics.snapshot();
            assertAll(
                    () -> assertEquals(List.of(youngRow), document.taskRows(), "only the young row is kept"),
                    () -> assertTrue(document.idleRows().isEmpty(), "the idle rows are untouched"));
        }

        @Test
        @DisplayName("a row whose evidence cannot be read is skipped and counted, never removed")
        void unreadableRow() throws Exception {
            var file = store("findings.jsonl");
            writeLines(file, finding("F-1", "fixed", old()), "{not json");

            var outcome = runWorkspace();

            var done = assertInstanceOf(RecoveryStep.Outcome.Done.class, outcome, "the step should be done");
            assertAll(
                    () -> assertTrue(Files.readString(file).contains("\"F-1\""), "the whole store is kept"),
                    () -> assertTrue(done.report().contains("skipped no evidence"), "the store is counted as skipped"));
        }

        @Test
        @DisplayName("a decision log with an id-less line keeps it and removes the removable decision")
        void decisionLogWithoutId() throws Exception {
            var file = store("decision-log.jsonl");
            var idless = "{\"format_version\":1,\"event\":\"decided\",\"at\":\"" + old()
                    + "\",\"evidence\":{\"facts_digest\":null,\"uris\":[]}}";
            writeLines(file, idless, decision("D-0001", null, old()));

            var listed = sweep(SweepStep.Name.WORKSPACE_ROWS).list(projectId, NOW);
            var outcome = runWorkspace();

            var done = assertInstanceOf(RecoveryStep.Outcome.Done.class, outcome, "the step should be done");
            assertAll("the id-less decision line",
                    () -> assertTrue(listed.stream().anyMatch(candidate -> "D-0001".equals(candidate.id())),
                            "the removable decision is listed"),
                    () -> assertTrue(listed.stream().noneMatch(candidate -> candidate.id() == null),
                            "the id-less line is never listed"),
                    () -> assertTrue(Files.readString(file).contains("evidence"),
                            "the id-less decision line is kept"),
                    () -> assertFalse(Files.readString(file).contains("D-0001"),
                            "the removable decision is removed"),
                    () -> assertTrue(done.report().contains("skipped no evidence"),
                            "the id-less line is reported as skipped"));
        }

        @Test
        @DisplayName("an id-less decision line keeps a facts snapshot it references when an identified decision expires")
        void idlessLineKeepsItsFactsDigest() throws Exception {
            var file = store("decision-log.jsonl");
            var digest = Generators.strings("0123456789abcdef", 64, 64).next();
            var facts = Files.createDirectories(store("decision-facts")).resolve(digest + ".toon");
            Files.writeString(facts, Generators.letterStrings(3, 40).next());
            var idless = "{\"format_version\":1,\"event\":\"decided\",\"at\":\"" + old()
                    + "\",\"evidence\":{\"facts_digest\":\"" + digest + "\",\"uris\":[]}}";
            writeLines(file, idless, decision("D-0001", digest, old()));

            var listed = sweep(SweepStep.Name.WORKSPACE_ROWS).list(projectId, NOW);
            var outcome = runWorkspace();

            assertAll("the id-less decision digest",
                    () -> assertInstanceOf(RecoveryStep.Outcome.Done.class, outcome, "the step should be done"),
                    () -> assertTrue(listed.stream().noneMatch(candidate -> "D-0001".equals(candidate.id())),
                            "the identified decision sharing the digest is not listed"),
                    () -> assertEquals(2, Files.readAllLines(file).size(),
                            "the id-less line and the identified decision are both kept"),
                    () -> assertTrue(Files.exists(facts), "the facts snapshot referenced by the id-less line is kept"));
        }

        @Test
        @DisplayName("retaining a decision through an id-less digest preserves its other referenced snapshot too")
        void retainedDecisionDigestsReachFixedPoint() throws Exception {
            var file = store("decision-log.jsonl");
            var firstDigest = Generators.strings("0123456789abcdef", 64, 64).next();
            var secondDigest = Generators.strings("0123456789abcdef", 64, 64).next();
            while (secondDigest.equals(firstDigest)) {
                secondDigest = Generators.strings("0123456789abcdef", 64, 64).next();
            }
            final var x = firstDigest;
            final var y = secondDigest;
            var facts = Files.createDirectories(store("decision-facts"));
            Files.writeString(facts.resolve(x + ".toon"), Generators.letterStrings(3, 40).next());
            Files.writeString(facts.resolve(y + ".toon"), Generators.letterStrings(3, 40).next());
            var idless = "{\"format_version\":1,\"event\":\"decided\",\"at\":\"" + old()
                    + "\",\"evidence\":{\"facts_digest\":\"" + x + "\",\"uris\":[]}}";
            var corrected = decision("D-A", y, old()).replace("\"event\":\"decided\"", "\"event\":\"corrected\"");
            writeLines(file, idless, decision("D-A", x, old()), corrected, decision("D-B", y, old()));

            var listed = sweep(SweepStep.Name.WORKSPACE_ROWS).list(projectId, NOW);
            var outcome = runWorkspace();

            assertAll("the retained decision digests",
                    () -> assertInstanceOf(RecoveryStep.Outcome.Done.class, outcome, "the step should be done"),
                    () -> assertTrue(listed.stream().noneMatch(candidate -> "D-A".equals(candidate.id())
                            || "D-B".equals(candidate.id())), "the retained decisions are not listed"),
                    () -> assertEquals(4, Files.readAllLines(file).size(), "all four decision lines are kept"),
                    () -> assertTrue(Files.exists(facts.resolve(x + ".toon")), "the first snapshot is kept"),
                    () -> assertTrue(Files.exists(facts.resolve(y + ".toon")), "the second snapshot is kept"));
        }

        @Test
        @DisplayName("a facts snapshot referenced by a pending entry's live decision log is kept")
        void pendingEntryFactsSnapshotKept() throws Exception {
            var file = store("decision-log.jsonl");
            var digest = Generators.strings("0123456789abcdef", 64, 64).next();
            var facts = Files.createDirectories(store("decision-facts")).resolve(digest + ".toon");
            Files.writeString(facts, Generators.letterStrings(3, 40).next());
            writeLines(file, decision("D-0001", digest, old()));
            var entry = "ent-%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next());
            var entryLog = workspace.pathBase().resolve("pending").resolve(entry)
                    .resolve("decision-log.jsonl");
            writeLines(entryLog, decision("D-0002", digest, old()));

            var outcome = runWorkspace();

            assertAll("the pending entry retention",
                    () -> assertInstanceOf(RecoveryStep.Outcome.Done.class, outcome, "the step should be done"),
                    () -> assertTrue(Files.exists(facts), "the snapshot referenced by the entry is kept"),
                    () -> assertFalse(Files.readString(file).contains("D-0001"),
                            "the expired workspace decision is removed"),
                    () -> assertTrue(Files.exists(entryLog), "the pending entry log is untouched"));
        }

        @Test
        @DisplayName("an empty pending entry log, as an entry is created with, names no snapshot and is no unknown")
        void emptyPendingEntryLogIsNoUnknown() throws Exception {
            var file = store("decision-log.jsonl");
            var digest = digest();
            var facts = snapshot(digest, Instant.parse(old()));
            writeLines(file, decision("D-0001", digest, old()));
            var entry = "ent-%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next());
            var entryLog = workspace.pathBase().resolve("pending").resolve(entry).resolve("decision-log.jsonl");
            Files.createDirectories(entryLog.getParent());
            Files.write(entryLog, new byte[0]);

            var outcome = runWorkspace();

            var done = assertInstanceOf(RecoveryStep.Outcome.Done.class, outcome, "the step should be done");
            assertAll("the retention beside an empty entry log",
                    () -> assertFalse(Files.readString(file).contains("D-0001"),
                            "the expired decision should be removed"),
                    () -> assertFalse(Files.exists(facts), "its facts snapshot should be removed with it"),
                    () -> assertFalse(done.report().contains("unreadable"),
                            "the empty entry log is not reported unreadable"));
        }

        @Test
        @DisplayName("an unreadable pending entry log keeps every facts snapshot and the decision that names it")
        void unreadablePendingEntryLogKeepsFacts() throws Exception {
            var file = store("decision-log.jsonl");
            var digest = digest();
            var facts = snapshot(digest, Instant.parse(old()));
            var orphan = snapshot(otherDigest(digest), Instant.parse(old()));
            writeLines(file, decision("D-0001", digest, old()), decision("D-0002", null, old()));
            var entry = "ent-%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next());
            writeLines(workspace.pathBase().resolve("pending").resolve(entry).resolve("decision-log.jsonl"),
                    "{not json");

            var listed = sweep(SweepStep.Name.WORKSPACE_ROWS).list(projectId, NOW);
            var outcome = runWorkspace();

            var done = assertInstanceOf(RecoveryStep.Outcome.Done.class, outcome, "the step should be done");
            var kept = Files.readString(file);
            assertAll("the unreadable entry retention",
                    () -> assertTrue(Files.exists(facts), "the named facts snapshot should be kept"),
                    () -> assertTrue(kept.contains("D-0001"), "the decision naming the snapshot should stay"),
                    () -> assertTrue(listed.stream().noneMatch(candidate -> "D-0001".equals(candidate.id())),
                            "the decision naming it should not be listed"),
                    () -> assertTrue(Files.exists(orphan), "an unreferenced snapshot should be kept too"),
                    () -> assertFalse(kept.contains("D-0002"),
                            "a decision naming no snapshot should be removed"),
                    () -> assertTrue(done.report().contains("skipped no evidence"),
                            "the unreadable pending entry log is reported skipped"));
        }

        @Test
        @DisplayName("removes an old facts snapshot no decision and no pending entry log references, keeping a young one")
        void orphanFactsSnapshotRemoved() throws Exception {
            var orphanDigest = digest();
            var youngDigest = otherDigest(orphanDigest);
            var orphan = snapshot(orphanDigest, Instant.parse(old()));
            var young = snapshot(youngDigest, Instant.parse(young()));
            var file = store("decision-log.jsonl");
            writeLines(file, decision("D-0001", null, young()));

            var listed = sweep(SweepStep.Name.WORKSPACE_ROWS).list(projectId, NOW);
            var outcome = runWorkspace();

            var done = assertInstanceOf(RecoveryStep.Outcome.Done.class, outcome, "the step should be done");
            assertAll("the unreferenced facts snapshot",
                    () -> assertFalse(Files.exists(orphan), "the old unreferenced snapshot should be gone"),
                    () -> assertTrue(Files.exists(young), "the young unreferenced snapshot should be kept"),
                    () -> assertTrue(listed.stream().anyMatch(candidate -> orphanDigest.equals(candidate.id())),
                            "the old unreferenced snapshot should be listed"),
                    () -> assertTrue(listed.stream().noneMatch(candidate -> youngDigest.equals(candidate.id())),
                            "the young snapshot should not be listed"),
                    () -> assertEquals(1, events.stream().filter(event -> AuditEvent.TECHNICAL_RESIDUE_REMOVED
                                    .equals(event.event())
                                    && orphanDigest.equals(event.details().get(AuditEvent.DETAIL_ID))).count(),
                            "one removal record should name the snapshot"),
                    () -> assertTrue(Files.readString(file).contains("D-0001"),
                            "the young decision should be untouched"),
                    () -> assertTrue(done.report().contains("removed 1"), "the step should report its count"));
        }

        @Test
        @DisplayName("removes an old unreferenced facts snapshot of a workspace that holds no decision log")
        void orphanFactsSnapshotRemovedWithoutDecisionLog() throws Exception {
            var orphan = snapshot(digest(), Instant.parse(old()));

            var outcome = runWorkspace();

            assertAll("the snapshot left by a promoted entry",
                    () -> assertInstanceOf(RecoveryStep.Outcome.Done.class, outcome, "the step should be done"),
                    () -> assertFalse(Files.exists(orphan), "the old unreferenced snapshot should be gone"));
        }

        @Test
        @DisplayName("removes an old unreferenced facts snapshot of a workspace whose decision log holds no line")
        void orphanFactsSnapshotRemovedWithEmptyDecisionLog() throws Exception {
            var orphan = snapshot(digest(), Instant.parse(old()));
            var log = store("decision-log.jsonl");
            Files.createDirectories(log.getParent());
            Files.write(log, new byte[0]);

            var outcome = runWorkspace();

            assertAll("the snapshot left beside an emptied decision log",
                    () -> assertInstanceOf(RecoveryStep.Outcome.Done.class, outcome, "the step should be done"),
                    () -> assertFalse(Files.exists(orphan), "the old unreferenced snapshot should be gone"));
        }

        @Test
        @DisplayName("keeps an old facts snapshot that only a pending entry's live decision log references")
        void entryReferencedFactsSnapshotKept() throws Exception {
            var referencedDigest = digest();
            var referenced = snapshot(referencedDigest, Instant.parse(old()));
            var orphan = snapshot(otherDigest(referencedDigest), Instant.parse(old()));
            var entry = "ent-%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next());
            writeLines(workspace.pathBase().resolve("pending").resolve(entry).resolve("decision-log.jsonl"),
                    decision("D-0001", referencedDigest, old()));

            var outcome = runWorkspace();

            assertAll("the entry's facts snapshot",
                    () -> assertInstanceOf(RecoveryStep.Outcome.Done.class, outcome, "the step should be done"),
                    () -> assertTrue(Files.exists(referenced), "the snapshot the entry names should be kept"),
                    () -> assertFalse(Files.exists(orphan), "the snapshot nothing names should be gone"));
        }

        @Test
        @DisplayName("keeps an old facts snapshot that a kept decision of the workspace log references")
        void rowReferencedFactsSnapshotKept() throws Exception {
            var referencedDigest = digest();
            var referenced = snapshot(referencedDigest, Instant.parse(old()));
            var orphan = snapshot(otherDigest(referencedDigest), Instant.parse(old()));
            writeLines(store("decision-log.jsonl"), decision("D-0001", referencedDigest, young()));

            runWorkspace();

            assertAll("the kept decision's facts snapshot",
                    () -> assertTrue(Files.exists(referenced), "the snapshot a decision names should be kept"),
                    () -> assertFalse(Files.exists(orphan), "the snapshot nothing names should be gone"));
        }

        @Test
        @DisplayName("an empty population is the explicit state none")
        void emptyPopulation() {
            var outcome = assertInstanceOf(RecoveryStep.Outcome.Done.class, runWorkspace(),
                    "the step should be done");

            assertEquals("workspace rows: none", outcome.report(), "an empty population says none");
        }

        @Test
        @DisplayName("a plan's metrics are never selected: its store is untouched")
        void planMetricsKept() throws Exception {
            var planDirectory = workspace.pathBase().resolve("plans").resolve("a-plan");
            Files.createDirectories(planDirectory);
            var planMetrics = planDirectory.resolve("metrics.json");
            Files.writeString(planMetrics, "{}");

            runWorkspace();

            assertTrue(Files.exists(planMetrics), "a plan's metrics store is untouched");
        }

        @Test
        @DisplayName("reports its kind as the retention kind")
        void retentionKind() {
            assertAll(
                    () -> assertEquals(Selection.RETENTION, sweep(SweepStep.Name.WORKSPACE_ROWS).selection(),
                            "workspace rows are the retention kind"),
                    () -> assertEquals(Selection.RETENTION,
                            sweep(SweepStep.Name.ENDED_TASK_AND_JOB_RECORDS).selection(),
                            "ended records are the retention kind"));
        }

        @Test
        @DisplayName("lists what the pass would remove and removes nothing")
        void listsCandidates() throws Exception {
            writeLines(store("findings.jsonl"), finding("F-1", "fixed", old()), finding("F-2", "fixed", young()));
            writeLines(store("questions.jsonl"), question("Q-1", "answered", old()));
            writeLines(store("decision-log.jsonl"), decision("D-0001", null, old()));
            writeLines(store("screen-verdicts.jsonl"), verdict("f".repeat(64), old()));
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(workspace.lockKey());
                var scope = ScopeTransaction.open(transaction, workspace, events::add,
                        Clock.fixed(NOW, ZoneOffset.UTC));
                scope.replace("workspace/metrics.json", MetricsCodec.write(new MetricsCodec.Document(
                        List.of(MetricsRow.refused("qt-0123456789abcdef", "implementer", null,
                                MetricsRow.Outcome.SUBMITTED, MetricsRow.SpendClass.SUBMITTED,
                                MetricsRow.Population.MODEL_TASK, Instant.parse(old()))),
                        List.of(), List.of(), List.of())));
                scope.commit();
            }

            var candidates = sweep(SweepStep.Name.WORKSPACE_ROWS).list(projectId, NOW);

            assertAll(
                    () -> assertTrue(candidates.stream().anyMatch(candidate -> "F-1".equals(candidate.id())),
                            "the closed finding is listed"),
                    () -> assertTrue(candidates.stream().anyMatch(candidate -> "Q-1".equals(candidate.id())),
                            "the answered question is listed"),
                    () -> assertTrue(candidates.stream().anyMatch(candidate -> "D-0001".equals(candidate.id())),
                            "the closed decision is listed"),
                    () -> assertTrue(candidates.stream().anyMatch(candidate -> candidate.id().equals("f".repeat(64))),
                            "the screen verdict is listed"),
                    () -> assertTrue(candidates.stream().anyMatch(candidate -> candidate.kind().contains("metrics")),
                            "the task row is listed"),
                    () -> assertTrue(Files.readString(store("findings.jsonl")).contains("\"F-1\""),
                            "a listing removes nothing"));
        }
    }

    @Nested
    @DisplayName("the ended task and job records")
    class EndedRecords {

        private QueueTaskRecord queueTask(String id, Instant closedAt) {
            return queueTask(id, new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.WORKSPACE, null), closedAt);
        }

        private QueueTaskRecord queueTask(String id, QueueTaskRecord.Scope scope, Instant closedAt) {
            return QueueTaskRecord.builder().queueTaskId(id).kind(QueueTaskRecord.Kind.WORK).role("implementer")
                    .taskClass(QueueTaskRecord.TaskClass.WRITER)
                    .scope(scope)
                    .entity("a-task").stateId("execute.implement").formDowngraded(false)
                    .status(QueueTaskRecord.Status.CLOSED).attempts(List.of()).signals(List.of())
                    .consultations(List.of()).outcome(QueueTaskRecord.Outcome.SUBMITTED)
                    .createdAt(closedAt.minusSeconds(60)).closedAt(closedAt).build();
        }

        private JobRecord job(JobId jobId, JobRecord.Scope scope, Instant endedAt) {
            return JobRecord.builder().jobId(jobId).execution(JobRecord.Execution.IN_PROCESS).scope(scope)
                    .status(JobRecord.Status.ENDED).fate(JobRecord.Fate.SUCCEEDED)
                    .confinement(JobRecord.Confinement.NOT_APPLICABLE).egress(JobRecord.Egress.UNENFORCED)
                    .budgetKey("build:maven").budgetSeconds(60)
                    .budgetDerivation(new JobRecord.BudgetDerivation(
                            JobRecord.BudgetDerivation.Kind.FLOOR_DEFAULT, null))
                    .createdAt(endedAt.minusSeconds(60)).endedAt(endedAt).outcomeRow(1).clampedValues(List.of())
                    .build();
        }

        private void writeJob(JobRecordStore store, JobRecord job) {
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(store.lockKey(job.scope()));
                store.writeFate(transaction, job);
            }
        }

        private void writePlanStatus(String planId, String queueTaskId) throws IOException {
            writeStatus(JournalScope.plan(base, projectId, planId), JournalScopeType.PLAN, planId, queueTaskId);
        }

        private void writeEpicStatus(String epicId, String queueTaskId) throws IOException {
            writeStatus(JournalScope.epic(base, projectId, epicId), JournalScopeType.EPIC, epicId, queueTaskId);
        }

        private void writeStatus(JournalScope scope, JournalScopeType type, String scopeId, String queueTaskId)
                throws IOException {
            var at = NOW.minusSeconds(60);
            var status = WorkflowStatus.builder().scopeType(type).scopeId(scopeId)
                    .phase("phase-5-execute").state("execute.implement").callStack(List.of()).policyCounters(Map.of())
                    .waiverRequests(List.of()).retryCounters(RetryCounters.empty()).activeJobs(Map.of())
                    .activeTasks(Map.of("a-task", WorkflowStatus.TaskEntry.builder().queueTaskId(queueTaskId)
                            .role("implementer").state("ended").outcome("submitted").build()))
                    .createdAt(at).phaseEnteredAt(at).updatedAt(at).retained(Map.of()).build();
            var file = new WorkflowStatusStore(scope).store();
            Files.createDirectories(file.getParent());
            Files.write(file, WorkflowStatusCodec.write(status));
        }

        @Test
        @DisplayName("removes an ended queue task record past the window and keeps a young one")
        void queueTasks() {
            var queue = QueueStore.ofProject(base, projectId, locks);
            try {
                Files.createDirectories(queue.directory());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            var oldId = "qt-" + "%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next());
            var youngId = "qt-" + "%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next());
            queue.create(queueTask(oldId, Instant.parse(old())));
            queue.create(queueTask(youngId, Instant.parse(young())));

            var outcome = sweep(SweepStep.Name.ENDED_TASK_AND_JOB_RECORDS).run(projectId, NOW);

            var done = assertInstanceOf(RecoveryStep.Outcome.Done.class, outcome, "the step should be done");
            assertAll(
                    () -> assertTrue(queue.read(oldId).isEmpty(), "the old task record is removed"),
                    () -> assertTrue(queue.read(youngId).isPresent(), "the young task record is kept"),
                    () -> assertTrue(done.report().contains("removed 1"), "the step reports its count"),
                    () -> assertEquals(1, events.stream()
                            .filter(event -> AuditEvent.TECHNICAL_RESIDUE_REMOVED.equals(event.event())
                                    && oldId.equals(event.details().get(AuditEvent.DETAIL_ID)))
                            .count(), "exactly one removal record names the task"));
        }

        @Test
        @DisplayName("an empty population is the explicit state none")
        void emptyPopulation() {
            var outcome = assertInstanceOf(RecoveryStep.Outcome.Done.class,
                    sweep(SweepStep.Name.ENDED_TASK_AND_JOB_RECORDS).run(projectId, NOW),
                    "the step should be done");

            assertEquals("ended records: none", outcome.report(), "an empty population says none");
        }

        @Test
        @DisplayName("an old closed queue task that still holds a delivered answer is kept until the answer is gone")
        void aTaskHoldingADeliveredAnswerIsKept() throws Exception {
            var queue = QueueStore.ofProject(base, projectId, locks);
            Files.createDirectories(queue.directory());
            var holdingId = "qt-" + "%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next());
            queue.create(queueTask(holdingId, Instant.parse(old())));
            var answer = queue.deliveredAnswerPath(holdingId);
            Files.createDirectories(answer.getParent());
            Files.createFile(answer);

            var kept = sweep(SweepStep.Name.ENDED_TASK_AND_JOB_RECORDS).run(projectId, NOW);
            var presentWithItsAnswer = queue.read(holdingId).isPresent();
            Files.delete(answer);
            var removed = sweep(SweepStep.Name.ENDED_TASK_AND_JOB_RECORDS).run(projectId, NOW);

            assertAll("the task whose answer waits for the next task",
                    () -> assertInstanceOf(RecoveryStep.Outcome.Done.class, kept, "the first pass is done"),
                    () -> assertTrue(presentWithItsAnswer, "the task is kept beside its answer record"),
                    () -> assertInstanceOf(RecoveryStep.Outcome.Done.class, removed, "the second pass is done"),
                    () -> assertTrue(queue.read(holdingId).isEmpty(), "the task goes once the answer is gone"));
        }

        @Test
        @DisplayName("lists the ended task records without removing them")
        void listsCandidates() {
            var queue = QueueStore.ofProject(base, projectId, locks);
            try {
                Files.createDirectories(queue.directory());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            var id = "qt-" + "%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next());
            queue.create(queueTask(id, Instant.parse(old())));

            var candidates = sweep(SweepStep.Name.ENDED_TASK_AND_JOB_RECORDS).list(projectId, NOW);

            assertAll(
                    () -> assertTrue(candidates.stream().anyMatch(candidate -> candidate.id().equals(id)),
                            "the ended task record is listed"),
                    () -> assertTrue(queue.read(id).isPresent(), "a listing removes nothing"));
        }

        @Test
        @DisplayName("a settled job record of a plan or epic is never listed or removed")
        void planAndEpicJobsKept() {
            var store = JobRecordStore.ofProject(base, projectId);
            var planJob = job(jobId(),
                    new JobRecord.Scope(JobRecord.Scope.Type.PLAN, planId()), Instant.parse(old()));
            var epicJob = job(jobId(),
                    new JobRecord.Scope(JobRecord.Scope.Type.EPIC, planId()), Instant.parse(old()));
            writeJob(store, planJob);
            writeJob(store, epicJob);

            var candidates = sweep(SweepStep.Name.ENDED_TASK_AND_JOB_RECORDS).list(projectId, NOW);
            sweep(SweepStep.Name.ENDED_TASK_AND_JOB_RECORDS).run(projectId, NOW);

            assertAll("the plan and epic job records",
                    () -> assertTrue(candidates.stream().noneMatch(candidate -> candidate.id().equals(planJob.jobId().value())),
                            "the plan's job record is never listed"),
                    () -> assertTrue(candidates.stream().noneMatch(candidate -> candidate.id().equals(epicJob.jobId().value())),
                            "the epic's job record is never listed"),
                    () -> assertTrue(Files.exists(store.recordPath(planJob.jobId())),
                            "the plan's job record is never removed"),
                    () -> assertTrue(Files.exists(store.recordPath(epicJob.jobId())),
                            "the epic's job record is never removed"));
        }

        @Test
        @DisplayName("a closed queue task still listed by its plan is kept while an unlisted one is removed")
        void queueTaskStillListedByPlanKept() throws Exception {
            var queue = QueueStore.ofProject(base, projectId, locks);
            Files.createDirectories(queue.directory());
            var listed = RuntimeGenerators.queueTaskIds().next();
            var unlisted = RuntimeGenerators.queueTaskIds().next();
            var plan = planId();
            writePlanStatus(plan, listed);
            var scope = new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan);
            queue.create(queueTask(listed, scope, Instant.parse(old())));
            queue.create(queueTask(unlisted, scope, Instant.parse(old())));

            var candidates = sweep(SweepStep.Name.ENDED_TASK_AND_JOB_RECORDS).list(projectId, NOW);
            sweep(SweepStep.Name.ENDED_TASK_AND_JOB_RECORDS).run(projectId, NOW);

            assertAll("the still-listed queue task",
                    () -> assertTrue(candidates.stream().noneMatch(candidate -> candidate.id().equals(listed)),
                            "the still-listed task is never listed"),
                    () -> assertTrue(queue.read(listed).isPresent(), "the still-listed task is never removed"),
                    () -> assertTrue(queue.read(unlisted).isEmpty(), "the unlisted closed task is removed"));
        }

        @Test
        @DisplayName("a closed queue task still listed by its epic is kept while an unlisted one is removed")
        void queueTaskStillListedByEpicKept() throws Exception {
            var queue = QueueStore.ofProject(base, projectId, locks);
            Files.createDirectories(queue.directory());
            var listed = RuntimeGenerators.queueTaskIds().next();
            var unlisted = RuntimeGenerators.queueTaskIds().next();
            var epic = planId();
            writeEpicStatus(epic, listed);
            var scope = new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.EPIC, epic);
            queue.create(queueTask(listed, scope, Instant.parse(old())));
            queue.create(queueTask(unlisted, scope, Instant.parse(old())));

            var candidates = sweep(SweepStep.Name.ENDED_TASK_AND_JOB_RECORDS).list(projectId, NOW);
            sweep(SweepStep.Name.ENDED_TASK_AND_JOB_RECORDS).run(projectId, NOW);

            assertAll("the epic-listed queue task",
                    () -> assertTrue(candidates.stream().noneMatch(candidate -> candidate.id().equals(listed)),
                            "the epic-listed task is never listed"),
                    () -> assertTrue(queue.read(listed).isPresent(), "the epic-listed task is never removed"),
                    () -> assertTrue(queue.read(unlisted).isEmpty(), "the unlisted closed task is removed"));
        }

        @Test
        @DisplayName("the ended records of the machine scope are removed with one audit record each")
        void machineScopeRecordsRemoved() throws Exception {
            var queue = QueueStore.ofMachine(base, locks);
            Files.createDirectories(queue.directory());
            var taskId = "qt-" + "%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next());
            queue.create(queueTask(taskId, new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.MACHINE, null),
                    Instant.parse(old())));
            var store = JobRecordStore.ofMachine(base);
            var job = job(jobId(),
                    new JobRecord.Scope(JobRecord.Scope.Type.MACHINE, null), Instant.parse(old()));
            writeJob(store, job);

            sweep(SweepStep.Name.ENDED_TASK_AND_JOB_RECORDS).run(projectId, NOW);

            assertAll("the machine records",
                    () -> assertTrue(queue.read(taskId).isEmpty(), "the machine queue task is removed"),
                    () -> assertTrue(Files.notExists(store.recordPath(job.jobId())), "the machine job record is removed"),
                    () -> assertEquals(1, events.stream()
                            .filter(event -> AuditEvent.TECHNICAL_RESIDUE_REMOVED.equals(event.event())
                                    && taskId.equals(event.details().get(AuditEvent.DETAIL_ID)))
                            .count(), "exactly one removal record names the queue task"),
                    () -> assertEquals(1, events.stream()
                            .filter(event -> AuditEvent.TECHNICAL_RESIDUE_REMOVED.equals(event.event())
                                    && job.jobId().value().equals(event.details().get(AuditEvent.DETAIL_ID)))
                            .count(), "exactly one removal record names the job"));
        }

        @Test
        @DisplayName("a candidate whose evidence changed between listing and run is kept and counted")
        void changedEvidenceKeptAndCounted() throws Exception {
            var queue = QueueStore.ofProject(base, projectId, locks);
            Files.createDirectories(queue.directory());
            var firstId = RuntimeGenerators.queueTaskIds().next();
            var secondId = RuntimeGenerators.queueTaskIds().next();
            while (secondId.equals(firstId)) {
                secondId = RuntimeGenerators.queueTaskIds().next();
            }
            var sentinelId = firstId.compareTo(secondId) < 0 ? firstId : secondId;
            var targetId = sentinelId.equals(firstId) ? secondId : firstId;
            queue.create(queueTask(sentinelId, Instant.parse(old())));
            queue.create(queueTask(targetId, Instant.parse(old())));
            var store = JobRecordStore.ofProject(base, projectId);
            var job = job(jobId(), new JobRecord.Scope(JobRecord.Scope.Type.WORKSPACE, null), Instant.parse(old()));
            writeJob(store, job);
            var jobDirectory = base.resolve("run/jobs").resolve(job.jobId().value());
            var changed = new boolean[1];
            AuditSink sink = createMock(AuditSink.class);
            sink.append(anyObject(AuditEvent.class));
            expectLastCall().andAnswer(() -> {
                var event = (AuditEvent) getCurrentArguments()[0];
                events.add(event);
                if (!changed[0] && AuditEvent.TECHNICAL_RESIDUE_REMOVED.equals(event.event())
                        && sentinelId.equals(event.details().get(AuditEvent.DETAIL_ID))) {
                    changed[0] = true;
                    queue.updateAll(records -> records.stream().map(task -> task.queueTaskId().equals(targetId)
                            ? task.toBuilder().status(QueueTaskRecord.Status.QUEUED).outcome(null)
                            .closedAt(null).build()
                            : task).toList());
                    try {
                        Files.createDirectories(jobDirectory);
                    } catch (IOException e) {
                        throw new UncheckedIOException("the job-private directory cannot be created", e);
                    }
                }
                return null;
            }).anyTimes();
            replay(sink);
            var step = new StoreResidueSweep(SweepStep.Name.ENDED_TASK_AND_JOB_RECORDS, base, locks, sink,
                    Clock.fixed(NOW, ZoneOffset.UTC), retention);

            var listed = step.list(projectId, NOW);
            var outcome = assertInstanceOf(RecoveryStep.Outcome.Done.class, step.run(projectId, NOW),
                    "the step should be done");

            assertAll("the changed evidence",
                    () -> assertTrue(listed.stream().anyMatch(candidate -> targetId.equals(candidate.id())),
                            "the queue task is listed before the change"),
                    () -> assertTrue(listed.stream().anyMatch(candidate -> job.jobId().value().equals(candidate.id())),
                            "the job record is listed before the change"),
                    () -> assertTrue(queue.read(sentinelId).isEmpty(), "the unchanged sentinel is removed"),
                    () -> assertTrue(queue.read(targetId).isPresent(), "the reopened queue task survives"),
                    () -> assertTrue(Files.exists(store.recordPath(job.jobId())), "the job record survives its directory"),
                    () -> assertTrue(Files.exists(jobDirectory), "the job-private directory remains"),
                    () -> assertTrue(outcome.report().contains(targetId + " (kept: evidence changed)"),
                            "the report counts the reopened queue task as kept"),
                    () -> assertTrue(outcome.report().contains(job.jobId().value() + " (kept: evidence changed)"),
                            "the report counts the job record as kept"));
        }

        @Test
        @DisplayName("a failing audit sink leaves the queue task and job record files present")
        void failingAuditSinkLeavesRecordsPresent() throws Exception {
            var queue = QueueStore.ofProject(base, projectId, locks);
            Files.createDirectories(queue.directory());
            var taskId = "qt-" + "%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next());
            queue.create(queueTask(taskId, Instant.parse(old())));
            var store = JobRecordStore.ofProject(base, projectId);
            var job = job(jobId(),
                    new JobRecord.Scope(JobRecord.Scope.Type.WORKSPACE, null), Instant.parse(old()));
            writeJob(store, job);
            AuditSink failing = createMock(AuditSink.class);
            failing.append(anyObject(AuditEvent.class));
            expectLastCall().andThrow(new IllegalStateException("audit sink down"));
            replay(failing);
            var sweep = new StoreResidueSweep(SweepStep.Name.ENDED_TASK_AND_JOB_RECORDS, base, locks, failing,
                    Clock.fixed(NOW, ZoneOffset.UTC), retention);

            var outcome = sweep.run(projectId, NOW);

            assertAll("the failing audit sink",
                    () -> assertInstanceOf(RecoveryStep.Outcome.Failed.class, outcome,
                            "a failing audit sink fails the step"),
                    () -> assertTrue(queue.read(taskId).isPresent(),
                            "the queue task record stays after the failed audit record"),
                    () -> assertTrue(Files.exists(store.recordPath(job.jobId())),
                            "the job record stays after the failed audit record"));
        }

        @Test
        @DisplayName("a workspace job record past the window is removed with exactly one audit record")
        void workspaceJobRecordRemovedWithOneAuditRecord() {
            var store = JobRecordStore.ofProject(base, projectId);
            var job = job(jobId(),
                    new JobRecord.Scope(JobRecord.Scope.Type.WORKSPACE, null), Instant.parse(old()));
            writeJob(store, job);

            var outcome = sweep(SweepStep.Name.ENDED_TASK_AND_JOB_RECORDS).run(projectId, NOW);

            assertAll("the workspace job record",
                    () -> assertInstanceOf(RecoveryStep.Outcome.Done.class, outcome, "the step should be done"),
                    () -> assertTrue(Files.notExists(store.recordPath(job.jobId())),
                            "the workspace job record is removed"),
                    () -> assertEquals(1, events.stream()
                            .filter(event -> AuditEvent.TECHNICAL_RESIDUE_REMOVED.equals(event.event())
                                    && job.jobId().value().equals(
                                    event.details().get(AuditEvent.DETAIL_ID)))
                            .count(), "exactly one removal record names the job"));
        }

        @ParameterizedTest(name = "{0}, there: {1}, being renewed: {2}, kept: {3}")
        @CsvSource({".marshall/local/worktrees/plan, true, false, true",
                ".marshall/local/worktrees/plan, false, false, false",
                ".marshall/local/worktrees/plan, false, true, true",
                ".marshall/local/worktrees/_epics, true, false, false", "hotfix, true, false, false"})
        @DisplayName("the record of a job in a worktree of the product stays until its directory is gone")
        void recordOfWorktree(String place, boolean there, boolean renewed, boolean kept) throws IOException {
            var tree = base.resolve("checkout").resolve(place);
            if (there) {
                Files.createDirectories(tree);
            }
            if (renewed) {
                Files.createDirectories(base.resolve("checkout/.marshall/local/renewals"));
                Files.createFile(base.resolve("checkout/.marshall/local/renewals/plan"));
            }
            var store = JobRecordStore.ofProject(base, projectId);
            var job = job(jobId(), new JobRecord.Scope(JobRecord.Scope.Type.WORKSPACE, null), Instant.parse(old()))
                    .toBuilder().tree(tree.toString()).build();
            writeJob(store, job);

            sweep(SweepStep.Name.ENDED_TASK_AND_JOB_RECORDS).run(projectId, NOW);

            assertEquals(kept, Files.exists(store.recordPath(job.jobId())), "the record is as old as its worktree");
        }

        @Test
        @DisplayName("a failing audit sink on the job path leaves the job record file present")
        void failingAuditSinkLeavesJobRecordPresent() {
            var store = JobRecordStore.ofProject(base, projectId);
            var job = job(jobId(),
                    new JobRecord.Scope(JobRecord.Scope.Type.WORKSPACE, null), Instant.parse(old()));
            writeJob(store, job);
            AuditSink failing = createMock(AuditSink.class);
            failing.append(anyObject(AuditEvent.class));
            expectLastCall().andThrow(new IllegalStateException("audit sink down"));
            replay(failing);
            var sweep = new StoreResidueSweep(SweepStep.Name.ENDED_TASK_AND_JOB_RECORDS, base, locks, failing,
                    Clock.fixed(NOW, ZoneOffset.UTC), retention);

            var outcome = sweep.run(projectId, NOW);

            assertAll("the failing audit sink on the job path",
                    () -> assertInstanceOf(RecoveryStep.Outcome.Failed.class, outcome,
                            "a failing audit sink fails the step"),
                    () -> assertTrue(Files.exists(store.recordPath(job.jobId())),
                            "the job record stays after the failed audit record"));
        }
    }
}
