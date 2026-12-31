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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.easymock.EasyMock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.id.ChatId;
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
    @DisplayName("the open chat id is checked under the subject's lock and the action runs inside it")
    void withOpenChatChecksTheIdUnderTheSubjectLock() {
        var subject = new Subject(SubjectKind.PLAN, planId);
        var scope = new Scope(ScopeType.PLAN, planId);
        var other = ChatId.random();
        var called = new AtomicBoolean();
        var beforeOpen = store.withOpenChat(subject, scope, other, () -> danger(called));
        var opened = store.open(subject, scope, role);
        var matches = store.withOpenChat(subject, scope, opened.chatId(), () -> "recorded");
        var differs = store.withOpenChat(subject, scope, other, () -> danger(called));
        store.write(opened.toBuilder().state(State.ENDED).build());
        var closed = store.withOpenChat(subject, scope, opened.chatId(), () -> danger(called));

        assertAll("the open chat guarded action",
                () -> assertFalse(beforeOpen.isPresent(), "a subject without a chat runs nothing"),
                () -> assertEquals(Optional.of("recorded"), matches, "the open chat runs the action"),
                () -> assertFalse(differs.isPresent(), "another id runs nothing"),
                () -> assertFalse(closed.isPresent(), "a closed chat runs nothing"),
                () -> assertFalse(called.get(), "no action runs for a chat that is not open"));
    }

    @Test
    @DisplayName("the action holds the subject lock against a concurrent close")
    void withOpenChatHoldsTheSubjectLockAgainstClose() throws Exception {
        var subject = new Subject(SubjectKind.PLAN, planId);
        var scope = new Scope(ScopeType.PLAN, planId);
        var secondStore = new ChatRecordStore(root);
        var opened = store.open(subject, scope, role);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var action = executor.submit(() -> store.withOpenChat(subject, scope, opened.chatId(), () -> {
                entered.countDown();
                try {
                    if (!release.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("the action was not released in time");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("the action was interrupted", e);
                }
                return "recorded";
            }));
            assertTrue(entered.await(10, TimeUnit.SECONDS), "the action holds the subject lock");
            var closeStarted = new CountDownLatch(1);
            var closing = new AtomicReference<ChatRecord>();
            var closeFailure = new AtomicReference<Throwable>();
            var closer = Thread.ofPlatform().start(() -> {
                closeStarted.countDown();
                try {
                    closing.set(secondStore.close(subject, scope, State.ENDED));
                } catch (Throwable failure) {
                    closeFailure.set(failure);
                }
            });
            assertTrue(closeStarted.await(10, TimeUnit.SECONDS), "the close task has started");
            assertTrue(awaitWaiting(closer), "the close thread waits for the subject lock");
            release.countDown();
            closer.join(TimeUnit.SECONDS.toMillis(10));

            assertAll("the close waits for the guarded action",
                    () -> assertNull(closeFailure.get(), "the close completed without a failure"),
                    () -> assertEquals(State.ENDED, closing.get().state(), "the close completes after the action"),
                    () -> assertEquals("recorded", action.get(10, TimeUnit.SECONDS).orElseThrow(),
                            "the action answers inside the lock"));
        } finally {
            release.countDown();
            executor.shutdownNow();
        }
    }

    private static boolean awaitWaiting(Thread thread) {
        var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (thread.getState() != Thread.State.WAITING && System.nanoTime() < deadline) {
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(1));
        }
        return thread.getState() == Thread.State.WAITING;
    }

    private static String danger(AtomicBoolean called) {
        called.set(true);
        return "called";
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

    @EnabledOnOs({OS.LINUX, OS.MAC})
    @ParameterizedTest
    @EnumSource(Misplaced.class)
    @DisplayName("a record of an entry's directory that is not the entry's own regular file is refused, never opened")
    void misplacedRecordOfAnEntryIsRefused(Misplaced misplaced) throws Exception {
        var entryId = "ent-" + "%08x".formatted(Generators.integers(0, 1_000).next());
        var other = "ent-" + "%08x".formatted(Generators.integers(1_001, Integer.MAX_VALUE).next());
        Files.createDirectories(root.resolve("pending").resolve(entryId));
        Files.createDirectories(root.resolve("pending").resolve(other));
        var decision = new Subject(SubjectKind.DECISION, decisionId);
        store.open(decision, new Scope(ScopeType.ENTRY, other), role);
        var foreign = store.recordPath(decision, new Scope(ScopeType.ENTRY, other));
        var path = store.recordPath(decision, new Scope(ScopeType.ENTRY, entryId));
        switch (misplaced) {
            case ENTRY_IS_A_DANGLING_LINK -> {
                Files.delete(path.getParent().getParent());
                Files.createSymbolicLink(path.getParent().getParent(), root.resolve("missing"));
            }
            case CHAT_IS_A_FILE -> Files.createFile(path.getParent());
            case CHAT_IS_A_DANGLING_LINK -> Files.createSymbolicLink(path.getParent(), root.resolve("missing"));
            case RECORD_IS_A_DIRECTORY -> Files.createDirectories(path);
            case RECORD_IS_A_LINK -> {
                Files.createDirectories(path.getParent());
                Files.createSymbolicLink(path, foreign);
            }
            case RECORD_OF_ANOTHER_ENTRY -> {
                Files.createDirectories(path.getParent());
                Files.copy(foreign, path);
            }
            case RECORD_UNDER_ANOTHER_NAME -> {
                store.open(decision, new Scope(ScopeType.ENTRY, entryId), role);
                Files.move(path, path.resolveSibling("chat-start_plan-" + entryId + ".json"));
            }
            case SUBJECT_AND_SCOPE_ARE_NO_PAIR -> {
                store.open(decision, new Scope(ScopeType.ENTRY, entryId), role);
                var start = path.resolveSibling("chat-start_plan-" + entryId + ".json");
                Files.writeString(start, Files.readString(path).replace("\"" + decisionId + "\"", "\"" + entryId + "\"")
                        .replace("\"decision\"", "\"start_plan\""));
                Files.delete(path);
            }
        }

        assertThrows(StoreRefusal.class, () -> store.openOfEntry(entryId),
                "a record that is not the entry's own is refused");
    }

    @EnabledOnOs({OS.LINUX, OS.MAC})
    @Test
    @DisplayName("a chat directory that cannot be looked for is a failure, never an entry without a chat")
    void uninspectableChatDirectoryIsNoAbsence() throws Exception {
        var entryId = "ent-" + "%08x".formatted(Generators.integers(0, Integer.MAX_VALUE).next());
        var entry = Files.createDirectories(root.resolve("pending").resolve(entryId));
        var searchable = Files.getPosixFilePermissions(entry);
        Files.setPosixFilePermissions(entry, PosixFilePermissions.fromString("---------"));
        try {
            assertThrows(UncheckedIOException.class, () -> store.openOfEntry(entryId),
                    "a failed look should not read as no chat");
        } finally {
            Files.setPosixFilePermissions(entry, searchable);
        }
    }

    /** What a chat directory of an entry can hold in the place of the entry's own record. */
    enum Misplaced {
        ENTRY_IS_A_DANGLING_LINK, CHAT_IS_A_FILE, CHAT_IS_A_DANGLING_LINK, RECORD_IS_A_DIRECTORY, RECORD_IS_A_LINK,
        RECORD_OF_ANOTHER_ENTRY, RECORD_UNDER_ANOTHER_NAME, SUBJECT_AND_SCOPE_ARE_NO_PAIR
    }

    @EnabledOnOs({OS.LINUX, OS.MAC})
    @Test
    @DisplayName("a store whose root is a link into the git-tracked tree of the ledgers is refused")
    void rootLinkedIntoTheLedgerTreeIsRefused() throws Exception {
        // The directory name is the contract: the git-tracked tree that holds the ledgers.
        var ledgerTree = Files.createDirectories(root.resolve(".marshall").resolve("epics"));
        var linked = Files.createSymbolicLink(root.resolve("machine"), ledgerTree).resolve("project");

        assertThrows(IllegalArgumentException.class, () -> new ChatRecordStore(linked),
                "a link does not lead a chat record into a ledger");
    }

    @ParameterizedTest
    @EnumSource(State.class)
    @DisplayName("a record of an entry found under a chat's own name in a plan is refused, open or closed")
    void entryRecordUnderAChatsNameIsRefused(State state) throws Exception {
        var entryId = "ent-" + "%08x".formatted(Generators.integers(0, Integer.MAX_VALUE).next());
        Files.createDirectories(root.resolve("pending").resolve(entryId));
        Files.createDirectories(root.resolve("plans").resolve(planId));
        var decision = new Subject(SubjectKind.DECISION, decisionId);
        var entryScope = new Scope(ScopeType.ENTRY, entryId);
        var planScope = new Scope(ScopeType.PLAN, planId);
        store.open(decision, entryScope, role);
        if (state != State.OPEN) {
            store.close(decision, entryScope, state);
        }
        Files.createDirectories(store.chatDirectory(decision, planScope));
        Files.copy(store.recordPath(decision, entryScope), store.recordPath(decision, planScope));

        assertThrows(StoreRefusal.class, () -> store.current(decision, planScope),
                "a record of another scope should be refused");
    }

    @Test
    @DisplayName("a chat directory that is no directory is refused, and only a missing one is an empty history")
    void chatDirectoryThatIsNoDirectoryIsRefused() throws Exception {
        var planScope = new Scope(ScopeType.PLAN, planId);
        var directory = store.chatDirectory(new Subject(SubjectKind.PLAN, planId), planScope);
        Files.delete(directory.getParent());
        var withoutScope = store.movedWithEntry(planScope);
        Files.createDirectories(directory.getParent());
        var missing = store.movedWithEntry(planScope);
        Files.writeString(directory, "");

        assertAll(
                () -> assertEquals(List.of(), withoutScope, "a scope without a directory holds no history"),
                () -> assertEquals(List.of(), missing, "a missing chat directory should hold no history"),
                () -> assertThrows(StoreRefusal.class, () -> store.movedWithEntry(planScope),
                        "a file in the directory's place is refused"));
    }

    @Test
    @DisplayName("the records laid aside in a plan are read as the entry's history, and no chat of the plan is one")
    void recordsLaidAsideAreTheEntrysHistory() throws Exception {
        var entryId = "ent-" + "%08x".formatted(Generators.integers(0, Integer.MAX_VALUE).next());
        Files.createDirectories(root.resolve("pending").resolve(entryId));
        Files.createDirectories(root.resolve("plans").resolve(planId));
        var decision = new Subject(SubjectKind.DECISION, decisionId);
        var entryScope = new Scope(ScopeType.ENTRY, entryId);
        var planScope = new Scope(ScopeType.PLAN, planId);
        store.open(decision, entryScope, role);
        var ofEntry = store.close(decision, entryScope, State.ENDED);
        var none = store.movedWithEntry(planScope);
        var chatDirectory = Files.createDirectories(store.chatDirectory(decision, planScope));
        var recordName = ChatRecordStore.recordFileName(decision);
        Files.copy(store.recordPath(decision, entryScope),
                chatDirectory.resolve(ChatRecordStore.nameInCreatedScope(recordName)));
        var transcriptName = ChatTranscriptLocation.transcriptFileName(ofEntry.chatId());

        var inPlan = store.open(decision, planScope, role);

        assertAll(
                () -> assertEquals(List.of(), none, "a plan without a moved record should hold no history"),
                // The name is the contract of the layout: the entry's record under the prefix entry-.
                () -> assertEquals("entry-chat-decision-" + decisionId + ".json",
                        ChatRecordStore.nameInCreatedScope(recordName), "a record should be laid aside by name"),
                () -> assertEquals(transcriptName, ChatRecordStore.nameInCreatedScope(transcriptName),
                        "a transcript should keep its name"),
                () -> assertEquals(List.of(ofEntry), store.movedWithEntry(planScope),
                        "the entry's closed chat should be readable"),
                () -> assertEquals(inPlan, store.current(decision, planScope).orElseThrow(),
                        "the plan's chat should be the plan's record"),
                () -> assertThrows(IllegalArgumentException.class, () -> store.movedWithEntry(entryScope),
                        "an entry's scope should hold no moved record"));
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
        return Stream.of(SubjectKind.values()).filter(kind -> kind != SubjectKind.DECISION)
                .map(kind -> Arguments.of(kind.wireName(), new Subject(kind, id)));
    }

    @Test
    @DisplayName("a closed decision record of another entry is refused in an entry's scope, never replaced")
    void closedRecordOfAnotherEntryIsRefused() throws Exception {
        var decision = new Subject(SubjectKind.DECISION, "D-0001");
        var entryId = "ent-" + "%08x".formatted(Generators.integers(0, 0x3fffffff).next());
        var otherId = "ent-" + "%08x".formatted(Generators.integers(0x40000000, Integer.MAX_VALUE).next());
        var scope = new Scope(ScopeType.ENTRY, entryId);
        var otherScope = new Scope(ScopeType.ENTRY, otherId);
        Files.createDirectories(root.resolve("pending").resolve(entryId));
        Files.createDirectories(root.resolve("pending").resolve(otherId));
        store.open(decision, otherScope, role);
        store.close(decision, otherScope, State.ENDED);
        var path = store.recordPath(decision, scope);
        Files.createDirectories(path.getParent());
        var foreign = Files.readString(Files.copy(store.recordPath(decision, otherScope), path));

        assertAll(
                () -> assertThrows(StoreRefusal.class, () -> store.current(decision, scope),
                        "a foreign record should be no history here"),
                () -> assertThrows(StoreRefusal.class, () -> store.open(decision, scope, role),
                        "an open should not replace a foreign record"),
                () -> assertEquals(foreign, Files.readString(path), "the foreign record should stay as it is"));
    }

    @Test
    @DisplayName("closing a chat as it was read leaves a chat that was opened after it untouched")
    void closeOfAReadChatLeavesItsSuccessor() {
        var subject = new Subject(SubjectKind.PLAN, planId);
        var scope = new Scope(ScopeType.PLAN, planId);
        var read = store.open(subject, scope, role);
        var closed = store.closeChat(read, State.PROPOSED);
        var again = store.closeChat(read, State.PROPOSED);
        var successor = store.open(subject, scope, role);

        var late = store.closeChat(read, State.ENDED);

        assertAll(
                () -> assertEquals(State.PROPOSED, closed.orElseThrow().state(), "the read chat should be closed"),
                () -> assertEquals(closed, again, "the repeated close should answer the closed chat"),
                () -> assertEquals(Optional.empty(), late, "a chat that is gone should close nothing"),
                () -> assertEquals(successor, store.current(subject, scope).orElseThrow(),
                        "the chat opened after it should stay open"),
                () -> assertThrows(IllegalArgumentException.class, () -> store.closeChat(successor, State.OPEN),
                        "a chat does not close as open"));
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

    @EnabledOnOs({OS.LINUX, OS.MAC})
    @Test
    @DisplayName("a re-open that cannot be written keeps the close whose directory force failed")
    void failedReopenKeepsTheUnforcedClose() throws Exception {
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
        var directory = failing.chatDirectory(subject, scope);
        var writable = Files.getPosixFilePermissions(directory);
        Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("r-xr-xr-x"));
        try {
            assertThrows(UncheckedIOException.class, () -> failing.open(subject, scope, role),
                    "the re-open should report the failed write");
        } finally {
            Files.setPosixFilePermissions(directory, writable);
        }

        var retried = failing.close(subject, scope, State.PROPOSED);

        assertAll(
                () -> assertEquals(opened.chatId(), retried.chatId(), "the retry should answer the same chat"),
                () -> assertEquals(State.ENDED, retried.state(), "the retry should answer the ended record"));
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
