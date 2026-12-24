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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.easymock.EasyMock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.store.ChatRecord.Scope;
import de.planmarshall.core.store.ChatRecord.ScopeType;
import de.planmarshall.core.store.ChatRecord.State;
import de.planmarshall.core.store.ChatRecord.Subject;
import de.planmarshall.core.store.ChatRecord.SubjectKind;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The chat record store: one record per subject at the location state-catalogue.adoc § Transcript states, one open
 * chat per subject and a record that round-trips through its codec.
 */
@EnableGeneratorController
@DisplayName("Chat record store")
class ChatRecordStoreTest {

    @TempDir
    Path root;

    private String planId;
    private String epicId;
    private String decisionId;
    private String role;
    private ChatRecordStore store;

    @BeforeEach
    void createIds() throws Exception {
        planId = "plan-" + CoreGenerators.lowerCaseWords(2, 8).next();
        epicId = "epic-" + CoreGenerators.lowerCaseWords(2, 8).next();
        decisionId = "D-%04d".formatted(Generators.integers(1, 9999).next());
        role = CoreGenerators.lowerCaseWords(2, 8).next();
        Files.createDirectories(root.resolve("plans").resolve(planId));
        Files.createDirectories(root.resolve("epics").resolve(epicId));
        store = new ChatRecordStore(root);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("directoryRows")
    @DisplayName("each subject maps to its stated chat directory")
    void eachSubjectMapsToItsStatedDirectory(String description, Subject subject, Scope scope, String expected) {
        var relative = ChatRecordStore.relativeDirectory(subject, scope);

        assertAll(
                () -> assertEquals(expected, relative, "the location should be the stated chat directory"),
                () -> assertEquals(root.resolve(expected).normalize(), store.chatDirectory(subject, scope),
                        "the store should resolve the directory under its root"));
    }

    @Test
    @DisplayName("a second open on one subject answers the first open chat")
    void secondOpenAnswersTheFirst() {
        var subject = new Subject(SubjectKind.PLAN, planId);
        var scope = new Scope(ScopeType.PLAN, planId);

        var first = store.open(subject, scope, role);
        var second = store.open(subject, scope, role);

        assertAll(
                () -> assertEquals(first, second, "the second open should answer the open chat"),
                () -> assertEquals(State.OPEN, second.state(), "the answered chat should still be open"),
                () -> assertEquals(first.chatId(), second.chatId(), "the chat id should not change"));
    }

    @Test
    @DisplayName("two store instances open one chat for the same subject concurrently")
    void twoStoreInstancesOpenOneChatConcurrently() {
        var subject = new Subject(SubjectKind.PLAN, planId);
        var scope = new Scope(ScopeType.PLAN, planId);
        var secondStore = new ChatRecordStore(root);
        var executor = Executors.newFixedThreadPool(8);
        try {
            var opened = IntStream.range(0, 16)
                    .mapToObj(index -> executor.submit(() -> (index % 2 == 0 ? store : secondStore)
                            .open(subject, scope, role)))
                    .toList()
                    .stream()
                    .map(future -> {
                        try {
                            return future.get();
                        } catch (Exception e) {
                            throw new AssertionError("the concurrent open should complete", e);
                        }
                    })
                    .toList();

            assertTrue(opened.stream().allMatch(chatRecord -> chatRecord.chatId()
                            .equals(opened.getFirst().chatId())),
                    "every concurrent open should answer the same chat");
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("a closed chat lets the next open mint a new chat id")
    void closedChatLetsNextOpenMintNewId() {
        var subject = new Subject(SubjectKind.EPIC, epicId);
        var scope = new Scope(ScopeType.EPIC, epicId);
        var first = store.open(subject, scope, role);
        store.write(first.toBuilder().state(State.ENDED).build());

        var second = store.open(subject, scope, role);

        assertAll(
                () -> assertNotEquals(first.chatId(), second.chatId(), "the new chat should get a new id"),
                () -> assertEquals(State.OPEN, second.state(), "the new chat should be open"));
    }

    @Test
    @DisplayName("the store keeps one record per subject at its stated location and round-trips it")
    void oneRecordPerSubjectAtStatedLocation() throws Exception {
        var subject = new Subject(SubjectKind.PLAN, planId);
        var scope = new Scope(ScopeType.PLAN, planId);
        var opened = store.open(subject, scope, role);
        var expectedPath = root.resolve("plans").resolve(planId).resolve("chat")
                .resolve("chat-plan-" + planId + ".json");

        var document = Files.readAllBytes(expectedPath);
        var read = ChatRecordCodec.read(expectedPath, document);
        List<String> records;
        try (var entries = Files.list(expectedPath.getParent())) {
            records = entries.map(path -> path.getFileName().toString())
                    .filter(name -> name.endsWith(".json")).toList();
        }

        assertAll(
                () -> assertTrue(Files.isRegularFile(expectedPath), "the record should be at the stated location"),
                () -> assertEquals(List.of("chat-plan-" + planId + ".json"), records,
                        "the subject should hold exactly one chat record"),
                () -> assertEquals(opened, read, "the record should round-trip through its codec"),
                () -> assertEquals(State.OPEN, read.state(), "the record should keep its open state"));
    }

    @Test
    @DisplayName("two subjects sharing one chat directory keep one record each")
    void coLocatedSubjectsKeepTheirOwnRecords() {
        var plan = new Subject(SubjectKind.PLAN, planId);
        var planScope = new Scope(ScopeType.PLAN, planId);
        var decision = new Subject(SubjectKind.DECISION, decisionId);
        var epic = new Subject(SubjectKind.EPIC, epicId);
        var draft = new Subject(SubjectKind.DECOMPOSITION_DRAFT, epicId);
        var epicScope = new Scope(ScopeType.EPIC, epicId);

        var planChat = store.open(plan, planScope, role);
        var decisionChat = store.open(decision, planScope, role);
        var epicChat = store.open(epic, epicScope, role);
        var draftChat = store.open(draft, epicScope, role);

        assertAll(
                () -> assertNotEquals(planChat.chatId(), decisionChat.chatId(),
                        "a plan and its decision should have different chats"),
                () -> assertNotEquals(epicChat.chatId(), draftChat.chatId(),
                        "an epic and its draft should have different chats"),
                () -> assertEquals(plan, store.current(plan, planScope).orElseThrow().subject(),
                        "the plan record should keep its subject"),
                () -> assertEquals(decision, store.current(decision, planScope).orElseThrow().subject(),
                        "the decision record should keep its subject"),
                () -> assertEquals(epic, store.current(epic, epicScope).orElseThrow().subject(),
                        "the epic record should keep its subject"),
                () -> assertEquals(draft, store.current(draft, epicScope).orElseThrow().subject(),
                        "the draft record should keep its subject"));
    }

    @Test
    @DisplayName("the codec refuses another version, an unknown or duplicate field and a bad closed value")
    void codecRefusesMalformedDocuments() {
        var chatRecord = ChatRecord.builder().chatId(CoreGenerators.chatIds().next())
                .subject(new Subject(SubjectKind.PLAN, planId)).role(role)
                .scope(new Scope(ScopeType.PLAN, planId)).state(State.OPEN).build();
        var valid = new String(ChatRecordCodec.write(chatRecord), StandardCharsets.UTF_8);
        var path = root.resolve("bad-chat.json");
        var otherVersion = valid.replace("\"format_version\":1", "\"format_version\":2")
                .getBytes(StandardCharsets.UTF_8);
        var unknownField = valid.replace("\"role\":", "\"extra\":1,\"role\":").getBytes(StandardCharsets.UTF_8);
        var duplicateField = valid.replace("\"role\":\"", "\"role\":\"" + role + "\",\"role\":\"")
                .getBytes(StandardCharsets.UTF_8);
        var badState = valid.replace("\"open\"", "\"closed\"").getBytes(StandardCharsets.UTF_8);
        var traversal = "../escape";

        assertAll(
                () -> assertThrows(StoreRefusal.class, () -> ChatRecordCodec.read(path, otherVersion),
                        "another format version should be refused"),
                () -> assertThrows(StoreRefusal.class, () -> ChatRecordCodec.read(path, unknownField),
                        "an unknown field should be refused"),
                () -> assertThrows(StoreRefusal.class, () -> ChatRecordCodec.read(path, duplicateField),
                        "a duplicate field should be refused"),
                () -> assertThrows(StoreRefusal.class, () -> ChatRecordCodec.read(path, badState),
                        "a state outside the schema should be refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new Subject(SubjectKind.PLAN, traversal),
                        "a subject id with a path separator should be refused"));
    }

    @Test
    @DisplayName("a subject and scope combination outside the mapping is refused")
    void invalidMappingIsRefused() {
        var plan = new Subject(SubjectKind.PLAN, planId);
        var workspace = new Scope(ScopeType.WORKSPACE, null);
        var chatId = CoreGenerators.chatIds().next();
        var planScope = new Scope(ScopeType.PLAN, planId);
        var invalidRole = "Bad Role";

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> ChatRecordStore.relativeDirectory(plan, workspace),
                        "a plan subject with a workspace scope should be refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new ChatRecord(chatId, plan, invalidRole, planScope, State.OPEN),
                        "an invalid role should be refused by the record"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new Scope(ScopeType.PLAN, null),
                        "a plan scope without an id should be refused"));
    }

    @Test
    @DisplayName("a record naming another scope is refused and a dangling link is unreadable")
    void mismatchedScopeAndDanglingLink() throws Exception {
        var decision = new Subject(SubjectKind.DECISION, decisionId);
        var planScope = new Scope(ScopeType.PLAN, planId);
        var otherPlanId = "plan-" + CoreGenerators.lowerCaseWords(2, 8).next();
        while (otherPlanId.equals(planId)) {
            otherPlanId = "plan-" + CoreGenerators.lowerCaseWords(2, 8).next();
        }
        var otherPlanScope = new Scope(ScopeType.PLAN, otherPlanId);
        var path = store.recordPath(decision, planScope);
        var otherScopeRecord = ChatRecord.builder().chatId(CoreGenerators.chatIds().next())
                .subject(decision).role(role).scope(otherPlanScope).state(State.OPEN).build();
        Files.createDirectories(path.getParent());
        Files.write(path, ChatRecordCodec.write(otherScopeRecord));
        var linkSubject = new Subject(SubjectKind.EPIC, epicId);
        var linkScope = new Scope(ScopeType.EPIC, epicId);
        var linkPath = store.recordPath(linkSubject, linkScope);
        Files.createDirectories(linkPath.getParent());
        Files.createSymbolicLink(linkPath, root.resolve("missing-chat-target"));

        assertAll(
                () -> assertThrows(StoreRefusal.class, () -> store.current(decision, planScope),
                        "a record of another scope should be refused"),
                () -> assertThrows(UncheckedIOException.class, () -> store.current(linkSubject, linkScope),
                        "a dangling link should read as unreadable"));
    }

    @Test
    @DisplayName("closing refuses an absent chat and the open state, and a close retry is idempotent")
    void closeRefusesAbsentAndOpen() {
        var subject = new Subject(SubjectKind.PLAN, planId);
        var scope = new Scope(ScopeType.PLAN, planId);

        assertAll(
                () -> assertThrows(IllegalStateException.class, () -> store.close(subject, scope, State.ENDED),
                        "closing an unopened chat should be refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> store.close(subject, scope, State.OPEN),
                        "closing to the open state should be refused"));
        store.open(subject, scope, role);
        var closed = store.close(subject, scope, State.ENDED);
        var retried = store.close(subject, scope, State.ENDED);

        assertEquals(closed, retried, "a repeated close should answer the same terminal record");
    }

    @Test
    @DisplayName("opening a chat for an archived plan creates no live plan directory")
    void archivedPlanCreatesNoDirectory() {
        var archivedPlanId = "plan-" + CoreGenerators.lowerCaseWords(2, 8).next();
        var subject = new Subject(SubjectKind.PLAN, archivedPlanId);
        var scope = new Scope(ScopeType.PLAN, archivedPlanId);

        assertAll(
                () -> assertThrows(IllegalStateException.class, () -> store.open(subject, scope, role),
                        "an archived plan should have no chat scope to open"),
                () -> assertFalse(Files.exists(root.resolve("plans").resolve(archivedPlanId)),
                        "opening should not recreate an archived plan directory"));
    }

    @Test
    @DisplayName("an entry decision and a workspace decision of one id keep separate records")
    void entryAndWorkspaceDecisionKeepSeparateRecords() throws Exception {
        var entryId = "ent-" + "%08x".formatted(Generators.integers(0, Integer.MAX_VALUE).next());
        Files.createDirectories(root.resolve("pending").resolve(entryId));
        Files.createDirectories(root.resolve("workspace"));
        var subject = new Subject(SubjectKind.DECISION, decisionId);
        var entryScope = new Scope(ScopeType.ENTRY, entryId);
        var workspaceScope = new Scope(ScopeType.WORKSPACE, null);

        var inEntry = store.open(subject, entryScope, role);
        var inWorkspace = store.open(subject, workspaceScope, role);

        assertAll(
                () -> assertNotEquals(inEntry.chatId(), inWorkspace.chatId(),
                        "the two decisions should hold two chats"),
                () -> assertEquals(root.resolve("pending").resolve(entryId).resolve("chat")
                                .resolve("chat-decision-" + decisionId + ".json"), store.recordPath(subject, entryScope),
                        "the entry decision should lie in the entry"),
                () -> assertTrue(Files.isRegularFile(root.resolve("workspace").resolve("chat")
                                .resolve("chat-decision-" + decisionId + ".json")),
                        "the workspace decision should lie in the workspace"),
                () -> assertEquals(inEntry, store.current(subject, entryScope).orElseThrow(),
                        "the entry's record should be the entry's chat"));
    }

    @Test
    @DisplayName("the open chats of an entry are its start's and its decisions', and a closed one is left out")
    void openChatsOfAnEntryAreListed() throws Exception {
        var entryId = "ent-" + "%08x".formatted(Generators.integers(0, Integer.MAX_VALUE).next());
        Files.createDirectories(root.resolve("pending").resolve(entryId));
        var start = new Subject(SubjectKind.START_PLAN, entryId);
        var workspaceScope = new Scope(ScopeType.WORKSPACE, null);
        var decision = new Subject(SubjectKind.DECISION, decisionId);
        var entryScope = new Scope(ScopeType.ENTRY, entryId);
        var none = store.openOfEntry(entryId);
        var ofDecision = store.open(decision, entryScope, role);
        var ofStart = store.open(start, workspaceScope, role);

        var both = store.openOfEntry(entryId);
        store.close(start, workspaceScope, State.ENDED);
        var one = store.openOfEntry(entryId);

        assertAll(
                () -> assertEquals(List.of(), none, "an entry without a chat directory holds no chat"),
                () -> assertEquals(List.of(ofDecision, ofStart), both, "both open chats should be listed by name"),
                () -> assertEquals(List.of(ofDecision), one, "a closed chat should be left out"));
    }

    @Test
    @DisplayName("a closed chat that moved here with its entry is history: the decision opens a new chat in the plan")
    void closedChatMovedWithItsEntryIsHistory() throws Exception {
        var entryId = "ent-" + "%08x".formatted(Generators.integers(0, Integer.MAX_VALUE).next());
        Files.createDirectories(root.resolve("pending").resolve(entryId));
        Files.createDirectories(root.resolve("plans").resolve(planId));
        var decision = new Subject(SubjectKind.DECISION, decisionId);
        var entryScope = new Scope(ScopeType.ENTRY, entryId);
        var planScope = new Scope(ScopeType.PLAN, planId);
        var inEntry = store.open(decision, entryScope, role);
        store.close(decision, entryScope, State.ENDED);
        Files.createDirectories(store.chatDirectory(decision, planScope));
        Files.copy(store.recordPath(decision, entryScope), store.recordPath(decision, planScope));

        var moved = store.current(decision, planScope);
        var inPlan = store.open(decision, planScope, role);

        assertAll(
                () -> assertEquals(Optional.empty(), moved, "the moved record should be no chat of the plan"),
                () -> assertNotEquals(inEntry.chatId(), inPlan.chatId(), "the plan's chat should be a new chat"),
                () -> assertEquals(planScope, store.current(decision, planScope).orElseThrow().scope(),
                        "the plan's record should name the plan"));
    }

    @Test
    @DisplayName("an open chat of an entry found in a plan's directory is refused: the entry's chat is ended first")
    void openChatMovedWithItsEntryIsRefused() throws Exception {
        var entryId = "ent-" + "%08x".formatted(Generators.integers(0, Integer.MAX_VALUE).next());
        Files.createDirectories(root.resolve("pending").resolve(entryId));
        Files.createDirectories(root.resolve("plans").resolve(planId));
        var decision = new Subject(SubjectKind.DECISION, decisionId);
        var entryScope = new Scope(ScopeType.ENTRY, entryId);
        var planScope = new Scope(ScopeType.PLAN, planId);
        store.open(decision, entryScope, role);
        Files.createDirectories(store.chatDirectory(decision, planScope));
        Files.copy(store.recordPath(decision, entryScope), store.recordPath(decision, planScope));

        assertThrows(StoreRefusal.class, () -> store.current(decision, planScope),
                "an open record of another scope should be refused");
    }

    @Test
    @DisplayName("a store whose root lies in the git-tracked tree of the ledgers is refused")
    void rootInTheLedgerTreeIsRefused() {
        // The directory name is the contract: the git-tracked tree that holds the ledgers.
        var inLedgerTree = root.resolve(".marshall").resolve("epics");

        assertThrows(IllegalArgumentException.class, () -> new ChatRecordStore(inLedgerTree),
                "a chat record is never kept in a ledger");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("entryScopeRefusals")
    @DisplayName("only a decision lies in the scope of an entry")
    void onlyADecisionLiesInAnEntryScope(String description, Subject subject) {
        var entryId = "ent-" + "%08x".formatted(Generators.integers(0, Integer.MAX_VALUE).next());
        var scope = new Scope(ScopeType.ENTRY, entryId);

        assertThrows(IllegalArgumentException.class, () -> ChatRecordStore.relativeDirectory(subject, scope),
                "the subject should be refused in an entry's scope");
    }

    static Stream<Arguments> entryScopeRefusals() {
        var id = "ent-" + "%08x".formatted(Generators.integers(0, Integer.MAX_VALUE).next());
        return Stream.of(
                Arguments.of("plan", new Subject(SubjectKind.PLAN, id)),
                Arguments.of("epic", new Subject(SubjectKind.EPIC, id)),
                Arguments.of("register", new Subject(SubjectKind.REGISTER, id)),
                Arguments.of("plan entry", new Subject(SubjectKind.START_PLAN, id)),
                Arguments.of("ended plan", new Subject(SubjectKind.ENDED_PLAN, id)),
                Arguments.of("ended epic", new Subject(SubjectKind.ENDED_EPIC, id)));
    }

    @Test
    @DisplayName("a close after a failed directory force and a re-open closes the re-opened chat")
    void closeAfterAFailedForceAndAReopenClosesTheNewChat() throws Exception {
        var subject = new Subject(SubjectKind.PLAN, planId);
        var scope = new Scope(ScopeType.PLAN, planId);
        ChatRecordStore.DirectoryForce force = EasyMock.createMock(ChatRecordStore.DirectoryForce.class);
        force.force(EasyMock.anyObject());
        EasyMock.expectLastCall().once();
        force.force(EasyMock.anyObject());
        EasyMock.expectLastCall().andThrow(new IOException("the directory force is refused")).once();
        force.force(EasyMock.anyObject());
        EasyMock.expectLastCall().anyTimes();
        EasyMock.replay(force);
        var failing = new ChatRecordStore(root, force);
        var first = failing.open(subject, scope, role);
        assertThrows(UncheckedIOException.class, () -> failing.close(subject, scope, State.ENDED),
                "the close should report the failed directory force");

        var reopened = failing.open(subject, scope, role);
        var closed = failing.close(subject, scope, State.PROPOSED);

        assertAll(
                () -> assertNotEquals(first.chatId(), reopened.chatId(), "the re-open should mint a new chat"),
                () -> assertEquals(reopened.chatId(), closed.chatId(), "the close should answer the new chat"),
                () -> assertEquals(State.PROPOSED, closed.state(), "the new chat should be closed as asked"),
                () -> assertEquals(State.PROPOSED, failing.current(subject, scope).orElseThrow().state(),
                        "the stored record should be the closed new chat"));
    }

    @Test
    @DisplayName("the retry of a close whose directory force failed answers that close, whatever state it asks")
    void retryOfAnUnforcedCloseAnswersIt() throws Exception {
        var subject = new Subject(SubjectKind.PLAN, planId);
        var scope = new Scope(ScopeType.PLAN, planId);
        ChatRecordStore.DirectoryForce force = EasyMock.createMock(ChatRecordStore.DirectoryForce.class);
        force.force(EasyMock.anyObject());
        EasyMock.expectLastCall().once();
        force.force(EasyMock.anyObject());
        EasyMock.expectLastCall().andThrow(new IOException("the directory force is refused")).once();
        EasyMock.replay(force);
        var failing = new ChatRecordStore(root, force);
        var opened = failing.open(subject, scope, role);
        assertThrows(UncheckedIOException.class, () -> failing.close(subject, scope, State.ENDED),
                "the close should report the failed directory force");

        var retried = failing.close(subject, scope, State.PROPOSED);

        assertAll(
                () -> assertEquals(opened.chatId(), retried.chatId(), "the retry should answer the same chat"),
                () -> assertEquals(State.ENDED, retried.state(), "the retry should answer the ended record"),
                () -> assertThrows(IllegalStateException.class, () -> failing.close(subject, scope, State.PROPOSED),
                        "a second retry finds the chat closed"));
    }

    static Stream<Arguments> directoryRows() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(2, 8).next();
        var epicId = "epic-" + CoreGenerators.lowerCaseWords(2, 8).next();
        var entryId = "ent-" + "%08x".formatted(Generators.integers(0, Integer.MAX_VALUE).next());
        var decisionId = "D-%04d".formatted(Generators.integers(1, 9999).next());
        var itemId = CoreGenerators.epicRegisterItems().next().itemId();
        return Stream.of(
                Arguments.of("plan", new Subject(SubjectKind.PLAN, planId), new Scope(ScopeType.PLAN, planId),
                        "plans/" + planId + "/chat"),
                Arguments.of("epic", new Subject(SubjectKind.EPIC, epicId), new Scope(ScopeType.EPIC, epicId),
                        "epics/" + epicId + "/chat"),
                Arguments.of("decomposition draft", new Subject(SubjectKind.DECOMPOSITION_DRAFT, epicId),
                        new Scope(ScopeType.EPIC, epicId), "epics/" + epicId + "/chat"),
                Arguments.of("register", new Subject(SubjectKind.REGISTER, epicId),
                        new Scope(ScopeType.EPIC, epicId), "epics/" + epicId + "/chat"),
                Arguments.of("register item", new Subject(SubjectKind.REGISTER_ITEM, itemId),
                        new Scope(ScopeType.EPIC, epicId), "epics/" + epicId + "/chat"),
                Arguments.of("decision in a plan", new Subject(SubjectKind.DECISION, decisionId),
                        new Scope(ScopeType.PLAN, planId), "plans/" + planId + "/chat"),
                Arguments.of("decision in an epic", new Subject(SubjectKind.DECISION, decisionId),
                        new Scope(ScopeType.EPIC, epicId), "epics/" + epicId + "/chat"),
                Arguments.of("decision in an entry", new Subject(SubjectKind.DECISION, decisionId),
                        new Scope(ScopeType.ENTRY, entryId), "pending/" + entryId + "/chat"),
                Arguments.of("workspace decision", new Subject(SubjectKind.DECISION, decisionId),
                        new Scope(ScopeType.WORKSPACE, null), "workspace/chat"),
                Arguments.of("plan entry", new Subject(SubjectKind.START_PLAN, entryId),
                        new Scope(ScopeType.WORKSPACE, null), "pending/" + entryId + "/chat"),
                Arguments.of("epic entry", new Subject(SubjectKind.START_EPIC, entryId),
                        new Scope(ScopeType.WORKSPACE, null), "pending/" + entryId + "/chat"),
                Arguments.of("ended plan", new Subject(SubjectKind.ENDED_PLAN, planId),
                        new Scope(ScopeType.WORKSPACE, null), "archive/" + planId + "/chat"),
                Arguments.of("ended epic", new Subject(SubjectKind.ENDED_EPIC, epicId),
                        new Scope(ScopeType.WORKSPACE, null), "epics/" + epicId + "/chat"));
    }
}
