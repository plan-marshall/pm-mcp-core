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

import static de.planmarshall.core.store.QuestionRecordCodecTest.asked;
import static de.planmarshall.core.store.QuestionRecordCodecTest.delivered;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.newCapture;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.PendingEntryRecord.Bootstrap;
import de.planmarshall.core.store.PendingEntryRecord.Kind;
import de.planmarshall.core.store.SourceManifest.Source;
import de.planmarshall.core.store.SourceManifest.SourceFile;
import de.planmarshall.core.store.SourceManifest.Trust;
import de.planmarshall.core.store.SourceManifest.Verdict;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The creation of a scope from a pending entry (Store Schemas § Pending Entry, Creation): the source directory, the
 * transcript, the question log and the decision store move into the new scope in its transaction and the workspace's,
 * the request document is composed from the sources, every stored file is verified against its manifest entry, and the
 * entry's directory is deleted last. The project, the ids, the content and the instants are generated; the store paths,
 * the member names and the request headings are contracts.
 */
@EnableGeneratorController
@DisplayName("Pending entry creation")
class PendingEntryCreationTest {

    private static final String PROJECT = "pm-mcp-core";

    @TempDir
    Path base;

    private Instant at;
    private Clock clock;
    private String planId;
    private String description;
    private String chat;
    private String decision;
    private String reference;
    private String descriptionSourceId;
    private String issueSourceId;
    private String origin;

    private JournalScope workspace;
    private JournalScope plan;
    private PendingEntryStore store;
    private PendingEntryCreation creation;
    private RecordingLockManager locks;
    private AuditSink audit;
    private EntryId entryId;

    @BeforeEach
    void createScopes() throws IOException {
        QuestionRecordCodecTest.reseed();
        at = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 2_000_000_000L).next());
        clock = Clock.fixed(at, ZoneOffset.UTC);
        planId = "plan-" + CoreGenerators.lowerCaseWords(3, 12).next();
        description = Generators.letterStrings(10, 40).next() + " " + Generators.letterStrings(5, 20).next();
        chat = Generators.letterStrings(10, 40).next();
        decision = Generators.letterStrings(10, 40).next();
        reference = "https://github.com/example/repo/issues/" + Generators.integers(1, 100_000).next();
        descriptionSourceId = "source_" + CoreGenerators.lowerCaseWords(3, 12).next();
        issueSourceId = "source_" + CoreGenerators.lowerCaseWords(3, 12).next();
        origin = "from-" + CoreGenerators.lowerCaseWords(3, 12).next();
        entryId = new EntryId("ent-%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next()));
        workspace = JournalScope.workspace(base, PROJECT);
        plan = JournalScope.plan(base, PROJECT, planId);
        Files.createDirectories(workspace.journalFile().getParent());
        Files.createDirectories(workspace.resolve(PendingEntryStore.DIRECTORY));
        Files.createDirectories(plan.journalFile().getParent());
        store = new PendingEntryStore(workspace);
        creation = new PendingEntryCreation(workspace);
        locks = new RecordingLockManager();
        audit = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
    }

    private PendingEntryRecord entry() {
        return PendingEntryRecord.builder().entryId(entryId).kind(Kind.PLAN).createdAt(at).updatedAt(at)
                .bootstrap(Bootstrap.builder().state("start.ready").callStack(List.of()).facts("{}").options("{}")
                        .build())
                .build();
    }

    private SourceFile stored(byte[] content) {
        return new SourceFile("description-1.md", content.length,
                StoreDigest.of(content).sha256());
    }

    /** Creates the entry with a description, an issue, a transcript, a question and a decision. */
    private SourceManifest prepareEntry() throws IOException {
        var descriptionFile = description.getBytes(UTF_8);
        var manifest = new SourceManifest(2, List.of(
                new Source(descriptionSourceId, SourceManifest.Kind.DESCRIPTION, "the operator", origin,
                        Trust.TRUSTED, List.of(stored(descriptionFile)), at, null, null, null),
                new Source(issueSourceId, SourceManifest.Kind.ISSUE, reference, origin, Trust.UNTRUSTED,
                        List.of(new SourceFile("issue.md", 2, StoreDigest.of("{}".getBytes(UTF_8)).sha256())), at,
                        Verdict.CLEAN, null, null)));
        Files.createDirectories(plan.pathBase().resolve("sources"));
        Files.createDirectories(plan.pathBase().resolve("chat"));
        inWorkspace(transaction -> store.create(transaction, entry()));
        inWorkspace(transaction -> store.replaceSources(transaction, entryId, manifest));
        Files.createDirectories(store.chatDirectory(entryId));
        Files.writeString(store.chatDirectory(entryId).resolve("session.md"), chat, UTF_8);
        Files.writeString(store.sourcesDirectory(entryId).resolve("description-1.md"), description, UTF_8);
        Files.writeString(store.sourcesDirectory(entryId).resolve("issue.md"), "{}", UTF_8);
        inWorkspace(transaction -> QuestionLog.ofEntry(workspace, entryId)
                .append(transaction, List.of(asked("Q-001", "Q-001"), delivered("Q-001", 1))));
        Files.writeString(workspace.resolve(PendingEntryStore.directoryPath(entryId) + "/"
                + PendingEntryStore.DECISION_LOG), decision, UTF_8);
        return manifest;
    }

    private void inWorkspace(Consumer<ScopeTransaction> work) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(workspace.lockKey());
            var write = ScopeTransaction.open(transaction, workspace, audit, clock);
            work.accept(write);
            write.commit();
        }
    }

    private byte[] writeWorkspaceSnapshot(String digest) throws IOException {
        var content = Generators.letterStrings(10, 40).next();
        var directory = Files.createDirectories(workspace.resolve("workspace/" + DecisionFacts.DIRECTORY));
        Files.writeString(directory.resolve(digest + DecisionFacts.SUFFIX), content, UTF_8);
        return content.getBytes(UTF_8);
    }

    /** Runs the move in one lock session of the two keys and returns what it carried. */
    private PendingEntryCreation.Moved move() {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(workspace.lockKey());
            transaction.acquire(plan.lockKey());
            var workspaceWrite = ScopeTransaction.open(transaction, workspace, audit, clock);
            var target = ScopeTransaction.open(transaction, plan, audit, clock);
            var moved = creation.move(workspaceWrite, target, entryId);
            target.commit();
            workspaceWrite.commit();
            return moved;
        }
    }

    @Test
    @DisplayName("the entry copy keeps the decision lines and ids, sets the plan counter and continues after it")
    void copiesDecisionCounterAndContinues() throws Exception {
        prepareEntry();
        var entryFile = workspace.resolve(PendingEntryStore.entryPath(entryId, PendingEntryStore.DECISION_LOG));
        var twoLines = new String(DecisionRecordCodec.write(DecisionLogTest.decided("D-0004", null)), UTF_8) + "\n"
                + new String(DecisionRecordCodec.write(DecisionLogTest.decided("D-0005", "D-0004")), UTF_8) + "\n";
        Files.writeString(entryFile, twoLines, UTF_8);
        var digest = DecisionLogTest.decided("D-0004", null).evidence().factsDigest();
        var facts = writeWorkspaceSnapshot(digest);
        var planStatus = WorkflowStatusCodecTest.read(WorkflowStatusCodecTest.WORKSPACE).toBuilder()
                .scopeType(JournalScopeType.PLAN).scopeId(planId).build();

        try (var transaction = locks.openTransaction()) {
            transaction.acquire(workspace.lockKey());
            transaction.acquire(plan.lockKey());
            var workspaceWrite = ScopeTransaction.open(transaction, workspace, audit, clock);
            var target = ScopeTransaction.open(transaction, plan, audit, clock);
            new WorkflowStatusStore(plan).write(target, planStatus);
            creation.move(workspaceWrite, target, entryId);
            target.commit();
            workspaceWrite.commit();
        }

        var planLog = new DecisionLog(plan);
        var afterMove = new WorkflowStatusStore(plan).read().orElseThrow();
        String next;
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(plan.lockKey());
            var write = ScopeTransaction.open(transaction, plan, audit, clock);
            next = planLog.allocateDecisionId(write);
            assertEquals(Optional.empty(), planLog.append(write, DecisionLogTest.decided(next, null)),
                    "the first append after the copy should be accepted");
            write.commit();
        }

        assertAll(
                () -> assertEquals(5, afterMove.counters().counter(IdentifierCounters.Kind.DECISION_ID),
                        "plan counter should equal the highest copied id"),
                () -> assertEquals(List.of(DecisionLogTest.decided("D-0004", null),
                                DecisionLogTest.decided("D-0005", "D-0004"), DecisionLogTest.decided("D-0006", null)),
                        planLog.read().records(), "the copied decision lines should keep their ids"),
                () -> assertEquals("D-0006", next, "the first append after a copy should take the id after it"),
                () -> assertEquals(6, new WorkflowStatusStore(plan).read().orElseThrow().counters()
                        .counter(IdentifierCounters.Kind.DECISION_ID), "the plan counter should count D-0006"),
                () -> assertArrayEquals(facts,
                        Files.readAllBytes(plan.resolve(DecisionFacts.DIRECTORY + '/' + digest
                                + DecisionFacts.SUFFIX)),
                        "the referenced facts snapshot should be copied into the plan"));
    }

    @Test
    @DisplayName("the entry copy keeps a plan counter that is already higher than the highest copied id")
    void copyKeepsAHigherPlanCounter() throws Exception {
        prepareEntry();
        var entryFile = workspace.resolve(PendingEntryStore.entryPath(entryId, PendingEntryStore.DECISION_LOG));
        var copied = DecisionLogTest.decided("D-0004", null);
        Files.writeString(entryFile, new String(DecisionRecordCodec.write(copied), UTF_8) + "\n", UTF_8);
        writeWorkspaceSnapshot(copied.evidence().factsDigest());
        var higher = 4L + Generators.integers(1, 1_000).next();
        var planStatus = WorkflowStatusCodecTest.read(WorkflowStatusCodecTest.WORKSPACE).toBuilder()
                .scopeType(JournalScopeType.PLAN).scopeId(planId)
                .counters(IdentifierCounters.empty().with(IdentifierCounters.Kind.DECISION_ID, higher)).build();

        String next;
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(workspace.lockKey());
            transaction.acquire(plan.lockKey());
            var workspaceWrite = ScopeTransaction.open(transaction, workspace, audit, clock);
            var target = ScopeTransaction.open(transaction, plan, audit, clock);
            new WorkflowStatusStore(plan).write(target, planStatus);
            creation.move(workspaceWrite, target, entryId);
            next = new DecisionLog(plan).allocateDecisionId(target);
            target.commit();
            workspaceWrite.commit();
        }

        assertAll(
                () -> assertEquals("D-%04d".formatted(higher + 1), next,
                        "the next id should follow the higher counter"),
                () -> assertEquals(higher + 1, new WorkflowStatusStore(plan).read().orElseThrow().counters()
                        .counter(IdentifierCounters.Kind.DECISION_ID), "the plan counter should not fall"),
                () -> assertEquals(List.of(copied), new DecisionLog(plan).read().records(),
                        "the copied line should keep its id"));
    }

    @Test
    @DisplayName("the entry copy refuses the move when a referenced facts snapshot is absent, naming its digest")
    void copyRefusesAnAbsentSnapshot() throws Exception {
        prepareEntry();
        var entryFile = workspace.resolve(PendingEntryStore.entryPath(entryId, PendingEntryStore.DECISION_LOG));
        var copied = DecisionLogTest.decided("D-0004", null);
        Files.writeString(entryFile, new String(DecisionRecordCodec.write(copied), UTF_8) + "\n", UTF_8);
        var digest = copied.evidence().factsDigest();

        var refusal = assertThrows(IllegalStateException.class, this::move,
                "the move should refuse an absent snapshot");

        assertAll(
                () -> assertTrue(refusal.getMessage().contains(digest), "the refusal should name the digest"),
                () -> assertTrue(Files.exists(entryFile), "the entry should keep its decision log"),
                () -> assertFalse(Files.exists(plan.resolve(PendingEntryStore.DECISION_LOG)),
                        "the plan should receive no decision log"));
    }

    @Test
    @DisplayName("the first append after a copy continues after the highest copied id when the status follows")
    void firstAppendAfterCopyWhenStatusWrittenAfterMove() throws Exception {
        prepareEntry();
        var entryFile = workspace.resolve(PendingEntryStore.entryPath(entryId, PendingEntryStore.DECISION_LOG));
        Files.writeString(entryFile, new String(DecisionRecordCodec.write(DecisionLogTest.decided("D-0007", null)),
                UTF_8) + "\n", UTF_8);
        writeWorkspaceSnapshot(DecisionLogTest.decided("D-0007", null).evidence().factsDigest());
        var planStatus = WorkflowStatusCodecTest.read(WorkflowStatusCodecTest.WORKSPACE).toBuilder()
                .scopeType(JournalScopeType.PLAN).scopeId(planId).build();

        try (var transaction = locks.openTransaction()) {
            transaction.acquire(workspace.lockKey());
            transaction.acquire(plan.lockKey());
            var workspaceWrite = ScopeTransaction.open(transaction, workspace, audit, clock);
            var target = ScopeTransaction.open(transaction, plan, audit, clock);
            creation.move(workspaceWrite, target, entryId);
            new WorkflowStatusStore(plan).write(target, planStatus);
            target.commit();
            workspaceWrite.commit();
        }

        var planLog = new DecisionLog(plan);
        String next;
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(plan.lockKey());
            var write = ScopeTransaction.open(transaction, plan, audit, clock);
            next = planLog.allocateDecisionId(write);
            assertEquals(Optional.empty(), planLog.append(write, DecisionLogTest.decided(next, null)),
                    "the first append after the copy should be accepted");
            write.commit();
        }

        assertAll(
                () -> assertEquals("D-0008", next, "the first append should continue after the copied D-0007"),
                () -> assertEquals(8, new WorkflowStatusStore(plan).read().orElseThrow().counters()
                        .counter(IdentifierCounters.Kind.DECISION_ID), "the plan counter should count D-0008"),
                () -> assertEquals(List.of(DecisionLogTest.decided("D-0007", null),
                                DecisionLogTest.decided("D-0008", null)), planLog.read().records(),
                        "the copied and appended decision lines should both be held"));
    }

    @Test
    @DisplayName("an allocation before the move commits reads the staged copied log and continues after it")
    void allocationBeforeMoveCommitSeesCopiedLog() throws Exception {
        prepareEntry();
        var entryFile = workspace.resolve(PendingEntryStore.entryPath(entryId, PendingEntryStore.DECISION_LOG));
        var recorded = DecisionLogTest.decided("D-0007", null);
        Files.writeString(entryFile, new String(DecisionRecordCodec.write(recorded), UTF_8) + "\n", UTF_8);
        var digest = recorded.evidence().factsDigest();
        writeWorkspaceSnapshot(digest);
        var planStatus = WorkflowStatusCodecTest.read(WorkflowStatusCodecTest.WORKSPACE).toBuilder()
                .scopeType(JournalScopeType.PLAN).scopeId(planId).build();
        String allocated;
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(workspace.lockKey());
            transaction.acquire(plan.lockKey());
            var workspaceWrite = ScopeTransaction.open(transaction, workspace, audit, clock);
            var target = ScopeTransaction.open(transaction, plan, audit, clock);
            creation.move(workspaceWrite, target, entryId);
            new WorkflowStatusStore(plan).write(target, planStatus);
            allocated = new DecisionLog(plan).allocateDecisionId(target);
            target.commit();
            workspaceWrite.commit();
        }

        assertAll(
                () -> assertEquals("D-0008", allocated, "the allocation should see the staged copied D-0007"),
                () -> assertEquals(8, new WorkflowStatusStore(plan).read().orElseThrow().counters()
                        .counter(IdentifierCounters.Kind.DECISION_ID), "the plan counter should count D-0008"),
                () -> assertTrue(Files.exists(plan.resolve(DecisionFacts.DIRECTORY + '/' + digest
                        + DecisionFacts.SUFFIX)), "the facts snapshot should be copied into the plan"));
    }

    @Test
    @DisplayName("the sources, transcript, questions and decisions move into the new scope, the directory last")
    void movesIntoTheNewScope() throws Exception {
        var manifest = prepareEntry();

        var moved = move();
        var discarded = creation.finish(entryId);

        assertAll(
                () -> assertEquals(new PendingEntryCreation.Moved(2, 2, 1, 2, 1, 0, List.of()), moved,
                        "the move should carry every member of the entry"),
                () -> assertArrayEquals(SourceManifestCodec.write(manifest),
                        Files.readAllBytes(plan.pathBase().resolve("sources/sources.json")),
                        "the manifest should be copied into the new scope"),
                () -> assertEquals(description, Files.readString(plan.pathBase().resolve("sources/description-1.md")),
                        "the stored description should be copied with its content"),
                () -> assertEquals(chat, Files.readString(plan.pathBase().resolve("chat/session.md")),
                        "the transcript should be copied with its content"),
                () -> assertEquals(decision, Files.readString(plan.pathBase().resolve("decision-log.jsonl")),
                        "the decision store should be copied with its content"),
                () -> assertTrue(Files.readString(plan.pathBase().resolve("questions.jsonl")).contains("Q-001"),
                        "the question records should be moved into the new scope"),
                () -> assertTrue(Files.readString(plan.pathBase().resolve("request.md"))
                                .startsWith("# Request\n\n" + description),
                        "the composed request should open with the description"),
                () -> assertTrue(discarded, "the entry directory should exist until the last act"),
                () -> assertFalse(Files.exists(store.entryDirectory(entryId)), "the directory should be gone last"),
                () -> assertEquals(Optional.empty(), store.read(entryId), "the record should be gone"));
    }

    @Test
    @DisplayName("a chat opened over a decision's record that moved with its start leaves the plan's digests intact")
    void chatOverAMovedRecordKeepsThePlanConsistent() throws Exception {
        prepareEntry();
        var records = new ChatRecordStore(workspace.pathBase());
        // The decision id is the contract's form, D- and a number; the role names are the planning roles.
        var decisionChat = new ChatRecord.Subject(ChatRecord.SubjectKind.DECISION,
                "D-%04d".formatted(Generators.integers(1, 9999).next()));
        var entryScope = new ChatRecord.Scope(ChatRecord.ScopeType.ENTRY, entryId.value());
        var planScope = new ChatRecord.Scope(ChatRecord.ScopeType.PLAN, planId);
        var ofEntry = records.closeChat(records.open(decisionChat, entryScope, "refine"), ChatRecord.State.ENDED)
                .orElseThrow();
        move();
        creation.finish(entryId);

        var before = records.current(decisionChat, planScope);
        var opened = records.open(decisionChat, planScope, "replan");
        var verified = verifyPlan();

        assertAll(
                () -> assertEquals(Optional.empty(), before, "the plan should have had no chat of the decision"),
                () -> assertEquals(planScope, opened.scope(), "the new chat should be the plan's"),
                () -> assertNotEquals(ofEntry.chatId(), opened.chatId(), "the new chat should have its own id"),
                () -> assertEquals(List.of(ofEntry), records.movedWithEntry(planScope),
                        "the entry's closed chat should stay readable"),
                () -> assertFalse(verified.isEmpty(), "the plan's stores should be verified"),
                () -> assertEquals(List.of(), verified.stream()
                                .filter(answer -> !(answer instanceof ScopeIntegrity.Verified)).toList(),
                        "no store of the plan should differ from its digest"));
    }

    private List<ScopeIntegrity.Verification> verifyPlan() {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(plan.lockKey());
            return ScopeIntegrity.verifyAll(transaction, plan, audit);
        }
    }

    @Test
    @DisplayName("the entry's grant lines move into the plan's store as the record of the start, the file with its directory")
    void movesTheGrantsOfTheStart() throws Exception {
        prepareEntry();
        var first = CoreGenerators.grantRecords().next().toBuilder().at(at.minusSeconds(2)).build();
        var second = CoreGenerators.grantRecords().next().toBuilder().at(at.minusSeconds(1)).build();
        var ofEntry = GrantLog.ofEntry(workspace, entryId);
        inWorkspace(transaction -> ofEntry.append(transaction, first));
        inWorkspace(transaction -> ofEntry.append(transaction, second));
        var entryStore = Files.readAllBytes(ofEntry.store());

        var moved = moveCreatedAt(at);
        var afterTheMove = Files.exists(ofEntry.store());
        creation.finish(entryId);

        var ofPlan = GrantLog.ofPlan(plan);
        assertAll(
                () -> assertEquals(2, moved.grantLines(), "the move should count both grant lines"),
                () -> assertArrayEquals(entryStore, Files.readAllBytes(ofPlan.store()),
                        "the plan's store should hold the lines unchanged"),
                () -> assertEquals(List.of(first, second), ofPlan.readVerified().records(),
                        "the plan's sidecar should cover the moved lines"),
                () -> assertFalse(afterTheMove, "the workspace transaction should delete the file"),
                () -> assertEquals(Optional.empty(),
                        DigestSidecar.load(workspace.sidecarFile()).digest(ofEntry.storePath()),
                        "the workspace sidecar should drop the store"),
                () -> assertFalse(Files.exists(store.entryDirectory(entryId)), "the directory should be gone last"),
                () -> assertEquals(List.of(), ofPlan.read().grantedSince(at),
                        "the moved lines should grant the plan nothing"));
    }

    @Test
    @DisplayName("the move without a creation instant refuses a plan whose start holds grants, and moves nothing")
    void theUntimedMoveRefusesAStartWithGrants() throws Exception {
        prepareEntry();
        var ofEntry = GrantLog.ofEntry(workspace, entryId);
        inWorkspace(transaction -> ofEntry.append(transaction,
                CoreGenerators.grantRecords().next().toBuilder().at(at.minusSeconds(1)).build()));
        var entryStore = Files.readAllBytes(ofEntry.store());

        assertThrows(IllegalStateException.class, this::move, "the untimed move of grants is refused");

        assertAll(
                () -> assertFalse(Files.exists(GrantLog.ofPlan(plan).store()), "the plan should get no grant store"),
                () -> assertArrayEquals(entryStore, Files.readAllBytes(ofEntry.store()),
                        "the entry's store should stay as it was"));
    }

    /** Runs the move of a plan created at the given instant, in one lock session of the two keys. */
    private PendingEntryCreation.Moved moveCreatedAt(Instant createdAt) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(workspace.lockKey());
            transaction.acquire(plan.lockKey());
            var workspaceWrite = ScopeTransaction.open(transaction, workspace, audit, clock);
            var target = ScopeTransaction.open(transaction, plan, audit, clock);
            var moved = creation.move(workspaceWrite, target, entryId, createdAt);
            target.commit();
            workspaceWrite.commit();
            return moved;
        }
    }

    @ParameterizedTest(name = "a grant given {0} ms after the creation instant")
    @ValueSource(longs = {0, 1, 60_000})
    @DisplayName("the move is refused when a grant of the start is not older than the plan, and nothing is moved")
    void refusesAGrantThatIsNotOlderThanThePlan(long later) throws Exception {
        prepareEntry();
        var ofEntry = GrantLog.ofEntry(workspace, entryId);
        var older = CoreGenerators.grantRecords().next().toBuilder().at(at.minusSeconds(1)).build();
        var notOlder = CoreGenerators.grantRecords().next().toBuilder().at(at.plusMillis(later)).build();
        inWorkspace(transaction -> ofEntry.append(transaction, older));
        inWorkspace(transaction -> ofEntry.append(transaction, notOlder));
        var entryStore = Files.readAllBytes(ofEntry.store());

        assertThrows(IllegalStateException.class, () -> moveCreatedAt(at),
                "a grant not older than the plan is refused");

        assertAll(
                () -> assertFalse(Files.exists(GrantLog.ofPlan(plan).store()), "the plan should get no grant store"),
                () -> assertArrayEquals(entryStore, Files.readAllBytes(ofEntry.store()),
                        "the entry's store should stay as it was"),
                () -> assertTrue(store.read(entryId).isPresent(), "the entry should still exist"));
    }

    @Test
    @DisplayName("the move with the creation instant carries the grants that are older than the plan (matched control)")
    void movesGrantsOlderThanThePlan() throws Exception {
        prepareEntry();
        var older = CoreGenerators.grantRecords().next().toBuilder().at(at.minusMillis(1)).build();
        inWorkspace(transaction -> GrantLog.ofEntry(workspace, entryId).append(transaction, older));

        var moved = moveCreatedAt(at);

        assertAll(
                () -> assertEquals(1, moved.grantLines(), "the older grant line should be moved"),
                () -> assertEquals(List.of(older), GrantLog.ofPlan(plan).readVerified().records(),
                        "the plan's store should record the line"),
                () -> assertEquals(List.of(), GrantLog.ofPlan(plan).read().grantedSince(at),
                        "the moved line should grant the plan nothing"));
    }

    @Test
    @DisplayName("a torn tail of the entry's grant store is not moved: the plan gets the complete lines alone")
    void movesNoTornTail() throws Exception {
        prepareEntry();
        var complete = CoreGenerators.grantRecords().next().toBuilder().at(at.minusSeconds(1)).build();
        var ofEntry = GrantLog.ofEntry(workspace, entryId);
        inWorkspace(transaction -> ofEntry.append(transaction, complete));
        var completeBytes = Files.readAllBytes(ofEntry.store());
        // Wire contract: a line without its terminating line feed is a torn tail.
        Files.writeString(ofEntry.store(), "{\"format_version\":1,\"org\":", StandardOpenOption.APPEND);

        var moved = moveCreatedAt(at);

        assertAll(
                () -> assertEquals(1, moved.grantLines(), "only the complete line should be counted"),
                () -> assertArrayEquals(completeBytes, Files.readAllBytes(GrantLog.ofPlan(plan).store()),
                        "the plan's store should hold the complete line alone"));
    }

    @Test
    @DisplayName("an entry without a grant store moves none, and the plan gets no grant store")
    void movesNoGrantsWithoutAStore() throws Exception {
        prepareEntry();

        var moved = move();

        assertAll(
                () -> assertEquals(0, moved.grantLines(), "no grant line should be counted"),
                () -> assertFalse(Files.exists(GrantLog.ofPlan(plan).store()), "the plan should get no store"));
    }

    @Test
    @DisplayName("the request document is composed from the descriptions and references every other source")
    void composesTheRequest() throws Exception {
        var manifest = prepareEntry();

        var document = PendingEntryCreation.composeRequest(store.sourcesDirectory(entryId), manifest);

        assertAll(
                () -> assertTrue(document.startsWith("# Request\n\n" + description + "\n\n"),
                        "the description should open the document as written"),
                () -> assertTrue(document.contains("## Sources"), "the sources should be listed"),
                () -> assertTrue(document.contains("`" + issueSourceId + "` (issue) — " + reference),
                        "an issue should be referenced by its URL"),
                () -> assertTrue(document.contains("`" + descriptionSourceId + "` (description)"),
                        "a description should be referenced too"));
    }

    @Test
    @DisplayName("a description a chat led to is referenced with its chat and its turn")
    void referencesTheChatOfADescription() throws Exception {
        var content = Generators.letterStrings(5, 20).next().getBytes(UTF_8);
        // Fixture path: the stored file name the manifest names
        var stored = new SourceFile("description-1.md", content.length, StoreDigest.of(content).sha256());
        var chatOrigin = CoreGenerators.chatOrigins().next();
        var manifest = new SourceManifest(1, List.of(new Source(sourceIdFor("chat"), SourceManifest.Kind.DESCRIPTION,
                stored.path(), ChatOrigin.KIND, Trust.TRUSTED, List.of(stored), at, null, null, chatOrigin)));
        var sources = Files.createDirectories(base.resolve("chat-sources"));
        Files.write(sources.resolve(stored.path()), content);

        var document = PendingEntryCreation.composeRequest(sources, manifest);

        // The reference line is the document's format.
        var fromChat = ", from chat " + chatOrigin.chatId().value() + ", turn " + chatOrigin.turnId().value() + "\n";
        assertTrue(document.contains(fromChat), "the reference should name the chat and the turn");
    }

    @Test
    @DisplayName("a source directory that is not normalized still composes the request of every valid file")
    void composesFromANonNormalizedDirectory() throws Exception {
        var manifest = prepareEntry();
        var notNormalized = store.sourcesDirectory(entryId).resolve("..").resolve("sources");

        var document = PendingEntryCreation.composeRequest(notNormalized, manifest);

        assertTrue(document.startsWith("# Request\n\n" + description),
                "an unnormalized source directory still composes");
    }

    @Test
    @DisplayName("a stored file that differs from its manifest entry refuses the move")
    void refusesADifferingSource() throws Exception {
        prepareEntry();
        Files.writeString(store.sourcesDirectory(entryId).resolve("description-1.md"), "changed", UTF_8);

        assertThrows(StoreRefusal.class, this::move, "a differing source file should refuse the move");
        assertFalse(Files.exists(plan.pathBase().resolve("sources/sources.json")),
                "nothing should be written into the new scope");
    }

    @Test
    @DisplayName("a creation built without the ledger resolver refuses an epic target with its reason")
    void refusesAnEpicTarget() throws Exception {
        prepareEntry();
        var epic = JournalScope.epic(base, PROJECT, "epic-" + CoreGenerators.lowerCaseWords(3, 12).next());
        Files.createDirectories(epic.journalFile().getParent());
        var probe = CoreGenerators.lowerCaseWords(3, 12).next() + ".json";

        IllegalArgumentException refusal;
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(workspace.lockKey());
            transaction.acquire(epic.lockKey());
            var workspaceWrite = ScopeTransaction.open(transaction, workspace, audit, clock);
            var epicWrite = ScopeTransaction.open(transaction, epic, audit, clock);
            workspaceWrite.create(PendingEntryStore.entryPath(entryId, probe), new byte[0]);
            epicWrite.create(probe, new byte[0]);
            refusal = assertThrows(IllegalArgumentException.class,
                    () -> creation.move(workspaceWrite, epicWrite, entryId),
                    "an epic's machine store takes no source");
            epicWrite.commit();
            workspaceWrite.commit();
        }

        assertAll(
                () -> assertTrue(refusal.getMessage().contains("ledger"),
                        "the reason should name the epic's ledger"),
                () -> assertTrue(refusal.getMessage().contains("built without the resolver"),
                        "the reason should name the missing ledger resolver"),
                () -> assertFalse(refusal.getMessage().contains("PLAN-V2-133"),
                        "the reason should name the capability, not a plan id"),
                () -> assertTrue(Files.exists(epic.pathBase().resolve(probe)),
                        "the epic's own store commits, so no move wrote"),
                () -> assertFalse(Files.exists(epic.pathBase().resolve("sources")),
                        "no source directory should be written into the epic"),
                () -> assertFalse(Files.exists(epic.pathBase().resolve("sources/sources.json")),
                        "no manifest should be written into the epic"),
                () -> assertFalse(Files.exists(epic.pathBase().resolve("chat")),
                        "no transcript should be written into the epic"),
                () -> assertFalse(Files.exists(new QuestionLog(epic).store()),
                        "no question log should be written into the epic"),
                () -> assertFalse(Files.exists(epic.pathBase().resolve("request.md")),
                        "no request should be written into the epic"));
    }

    @Test
    @DisplayName("a file of the source directory with no manifest entry refuses the move, naming it")
    void refusesAFileWithoutManifestEntry() throws Exception {
        prepareEntry();
        Files.writeString(store.sourcesDirectory(entryId).resolve("hand-written.md"),
                Generators.letterStrings(10, 40).next(), UTF_8);

        var refusal = assertThrows(StoreRefusal.class, this::move,
                "a file no manifest entry names should refuse the move");

        assertAll(
                () -> assertTrue(refusal.getMessage().contains("hand-written.md"),
                        "the refusal should name the file"),
                () -> assertFalse(Files.exists(plan.pathBase().resolve("sources/sources.json")),
                        "nothing should be written into the new scope"));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a source that is a symbolic link refuses the move, so the read never leaves the entry")
    void refusesASymbolicLink() throws Exception {
        prepareEntry();
        var outside = Files.writeString(base.resolve("outside.md"), description, UTF_8);
        var stored = store.sourcesDirectory(entryId).resolve("description-1.md");
        Files.delete(stored);
        Files.createSymbolicLink(stored, outside);

        var refusal = assertThrows(StoreRefusal.class, this::move, "a linked source should refuse the move");

        assertAll(
                () -> assertTrue(refusal.getMessage().contains("symbolic link"),
                        "the refusal should name the link"),
                () -> assertFalse(Files.exists(plan.pathBase().resolve("sources/sources.json")),
                        "nothing should be written into the new scope"));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a source directory that is a link refuses the move before a file of it is read")
    void refusesASourceDirectoryThatIsNoDirectory() throws Exception {
        prepareEntry();
        var sources = store.sourcesDirectory(entryId);
        var elsewhere = Files.createDirectory(base.resolve("elsewhere"));
        Files.write(elsewhere.resolve(SourceManifestCodec.FILE_NAME),
                SourceManifestCodec.write(SourceManifest.empty()));
        Files.delete(sources.resolve("description-1.md"));
        Files.delete(sources.resolve("issue.md"));
        Files.delete(sources.resolve(SourceManifestCodec.FILE_NAME));
        Files.delete(sources);
        Files.createSymbolicLink(sources, elsewhere);

        var refusal = assertThrows(StoreRefusal.class, this::move,
                "a linked source directory should refuse the move");

        assertAll(
                () -> assertTrue(refusal.getMessage().contains("no directory"),
                        "the refusal should name the source directory"),
                () -> assertFalse(Files.exists(plan.pathBase().resolve("sources/sources.json")),
                        "nothing should be written into the new scope"));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a transcript that is a symbolic link refuses the move, never dropped with the directory")
    void refusesALinkedTranscript() throws Exception {
        prepareEntry();
        var transcript = store.chatDirectory(entryId);
        var elsewhere = Files.createDirectory(base.resolve("elsewhere-chat"));
        Files.delete(transcript.resolve("session.md"));
        Files.delete(transcript);
        Files.createSymbolicLink(transcript, elsewhere);

        var refusal = assertThrows(StoreRefusal.class, this::move,
                "a linked transcript should refuse the move");

        assertAll(
                () -> assertTrue(refusal.getMessage().contains("transcript"),
                        "the refusal should name the transcript"),
                () -> assertTrue(refusal.getMessage().contains("symbolic link"),
                        "the refusal should name the link it found"),
                () -> assertFalse(Files.exists(plan.pathBase().resolve("sources/sources.json")),
                        "nothing should be written into the new scope"));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a link inside the transcript refuses the move, where it would be dropped and deleted")
    void refusesALinkInsideTheTranscript() throws Exception {
        prepareEntry();
        var outside = Files.writeString(base.resolve("outside-chat.md"), chat, UTF_8);
        Files.createSymbolicLink(store.chatDirectory(entryId).resolve("linked.md"), outside);

        var refusal = assertThrows(StoreRefusal.class, this::move,
                "a link inside the transcript should refuse the move");

        assertAll(
                () -> assertTrue(refusal.getMessage().contains("linked.md"),
                        "the refusal should name the linked transcript file"),
                () -> assertFalse(Files.exists(plan.pathBase().resolve("sources/sources.json")),
                        "nothing should be written into the new scope"));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("the walk refuses an unnamed link below the source directory before a stored file is read")
    void refusesAPathBelowALinkedParent() throws Exception {
        var parent = CoreGenerators.lowerCaseWords(3, 12).next();
        var stored = new SourceFile(parent + "/" + SourceManifestCodec.FILE_NAME + ".md", 2,
                StoreDigest.of("{}".getBytes(UTF_8)).sha256());
        var manifest = new SourceManifest(1, List.of(new Source(sourceIdFor("parent"), SourceManifest.Kind.DESCRIPTION,
                "ref", "operator", Trust.TRUSTED, List.of(stored), at, null, null, null)));
        Files.createDirectories(plan.pathBase().resolve("sources"));
        inWorkspace(transaction -> store.create(transaction, entry()));
        inWorkspace(transaction -> store.replaceSources(transaction, entryId, manifest));
        var elsewhere = Files.createDirectory(base.resolve("elsewhere-sources"));
        Files.writeString(elsewhere.resolve(SourceManifestCodec.FILE_NAME + ".md"), "{}", UTF_8);
        Files.createSymbolicLink(store.sourcesDirectory(entryId).resolve(parent), elsewhere);

        var refusal = assertThrows(StoreRefusal.class, this::move,
                "an unnamed link below sources should refuse the move");

        assertAll(
                () -> assertTrue(refusal.getMessage().contains(parent),
                        "the refusal should name the linked directory"),
                () -> assertTrue(refusal.getMessage().contains("symbolic link"),
                        "the refusal should name the link it found"),
                () -> assertFalse(Files.exists(plan.pathBase().resolve("sources/sources.json")),
                        "nothing should be written into the new scope"));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a stored path below a linked parent refuses the composition through the read guard")
    void refusesAPathBelowALinkedParentInTheComposition() throws Exception {
        var parent = CoreGenerators.lowerCaseWords(3, 12).next();
        var content = Generators.letterStrings(5, 20).next().getBytes(UTF_8);
        // Fixture path: the stored file name the manifest names below the linked directory
        var stored = new SourceFile(parent + "/description.md", content.length, StoreDigest.of(content).sha256());
        var manifest = new SourceManifest(1, List.of(new Source(sourceIdFor("parent"), SourceManifest.Kind.DESCRIPTION,
                "ref", "operator", Trust.TRUSTED, List.of(stored), at, null, null, null)));
        var sources = Files.createDirectories(base.resolve("composition-sources"));
        var elsewhere = Files.createDirectory(base.resolve("elsewhere-composition"));
        Files.write(elsewhere.resolve("description.md"), content);
        Files.createSymbolicLink(sources.resolve(parent), elsewhere);

        var refusal = assertThrows(StoreRefusal.class,
                () -> PendingEntryCreation.composeRequest(sources, manifest),
                "a linked parent should refuse the composition");

        assertAll(
                () -> assertTrue(refusal.getMessage().contains("description.md"),
                        "the refusal should name the stored file"),
                () -> assertTrue(refusal.getMessage().contains("symbolic link"),
                        "the refusal should name the link it found"));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a FIFO the manifest names is refused before it is opened, so the read never blocks under the lock")
    void refusesASpecialFileTheManifestNames() throws Exception {
        var content = Generators.letterStrings(5, 20).next().getBytes(UTF_8);
        // Fixture path: one short name in the base, which is both the stored file's name and the FIFO's
        var fifo = base.resolve("f.md");
        assumeTrue(createFifo(fifo), "the platform must offer mkfifo for the fixture");
        var stored = new SourceFile("f.md", content.length, StoreDigest.of(content).sha256());
        var manifest = new SourceManifest(1, List.of(new Source(sourceIdFor("special"), SourceManifest.Kind.DESCRIPTION,
                "ref", "operator", Trust.TRUSTED, List.of(stored), at, null, null, null)));

        // A guard that regressed would block in open(2); the pre-empted thread stays blocked for the JVM, which is the
        // cost of proving that the file is never opened
        var refusal = assertTimeoutPreemptively(Duration.ofSeconds(5),
                () -> assertThrows(StoreRefusal.class,
                        () -> PendingEntryCreation.composeRequest(base, manifest),
                        "a special file the manifest names should refuse the read"),
                "the read must refuse the FIFO without opening it");

        assertAll(
                () -> assertTrue(refusal.getMessage().contains("f.md"),
                        "the refusal should name the special file"),
                () -> assertTrue(refusal.getMessage().contains("no regular file"),
                        "the refusal should say the file is no regular file"));
    }

    /**
     * Makes a FIFO with the platform's {@code mkfifo}. Plain Java has no API that creates one, and the FIFO is the
     * special file whose open blocks: a socket, which {@code open(2)} refuses at once, cannot show that the file is
     * never opened.
     *
     * @return whether the command made the FIFO; false when it is absent or fails, so the caller skips the test
     */
    private static boolean createFifo(Path fifo) throws InterruptedException {
        try {
            var process = new ProcessBuilder("mkfifo", fifo.toString()).redirectErrorStream(true).start();
            return process.waitFor() == 0 && Files.exists(fifo, LinkOption.NOFOLLOW_LINKS);
        } catch (IOException _) {
            return false;
        }
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a transcript that is no directory refuses the move with its own reason")
    void refusesATranscriptThatIsNoDirectory() throws Exception {
        prepareEntry();
        var transcript = store.chatDirectory(entryId);
        Files.delete(transcript.resolve("session.md"));
        Files.delete(transcript);
        Files.writeString(transcript, chat, UTF_8);

        var refusal = assertThrows(StoreRefusal.class, this::move,
                "a transcript that is a file should refuse the move");

        assertAll(
                () -> assertTrue(refusal.getMessage().contains("no directory"),
                        "the refusal should say the transcript is no directory"),
                () -> assertFalse(Files.exists(plan.pathBase().resolve("sources/sources.json")),
                        "nothing should be written into the new scope"));
    }

    private String sourceIdFor(String prefix) {
        return prefix + "_" + CoreGenerators.lowerCaseWords(3, 12).next();
    }

    @Test
    @DisplayName("finish reports a directory another end removed first, never an error")
    void finishToleratesARemovedDirectory() throws Exception {
        prepareEntry();
        move();
        creation.finish(entryId);

        assertFalse(creation.finish(entryId), "a removed directory should be reported as absent");
    }

    /** Runs the move and commits the new scope only: the crash window between the two commits. */
    private void moveTargetOnly() {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(workspace.lockKey());
            transaction.acquire(plan.lockKey());
            var workspaceWrite = ScopeTransaction.open(transaction, workspace, audit, clock);
            var target = ScopeTransaction.open(transaction, plan, audit, clock);
            creation.move(workspaceWrite, target, entryId);
            target.commit();
        }
    }

    @Test
    @DisplayName("a creation cut after the new scope's commit is refused on a retry, never carried twice")
    void refusesARetryAfterTheTargetCommitted() throws Exception {
        prepareEntry();
        moveTargetOnly();

        assertThrows(IllegalStateException.class, this::move,
                "the target stores refuse a repeated move");
    }

    @Test
    @DisplayName("an entry that does not exist is refused, never moved as an empty one")
    void refusesAnAbsentEntry() {
        assertThrows(IllegalArgumentException.class, this::move,
                "a missing entry cannot be moved");
    }

    @Test
    @DisplayName("a second move of the consumed entry is refused, so its stores are never carried twice")
    void refusesARepeatedMove() throws Exception {
        prepareEntry();
        move();

        assertThrows(IllegalArgumentException.class, this::move,
                "the consumed entry cannot be moved again");
    }
}
