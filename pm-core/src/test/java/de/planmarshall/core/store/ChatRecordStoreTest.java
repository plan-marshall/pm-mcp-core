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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
    private String entryId;
    private String decisionId;
    private String role;
    private ChatRecordStore store;

    @BeforeEach
    void createIds() {
        planId = "plan-" + CoreGenerators.lowerCaseWords(2, 8).next();
        epicId = "epic-" + CoreGenerators.lowerCaseWords(2, 8).next();
        entryId = "ent-" + "%08x".formatted(Generators.integers(0, Integer.MAX_VALUE).next());
        decisionId = "D-%04d".formatted(Generators.integers(1, 9999).next());
        role = CoreGenerators.lowerCaseWords(2, 8).next();
        store = new ChatRecordStore(root);
    }

    @Test
    @DisplayName("each subject maps to its stated chat directory")
    void eachSubjectMapsToItsStatedDirectory() {
        var rows = List.of(
                new DirectoryRow(new Subject(SubjectKind.PLAN, planId), new Scope(ScopeType.PLAN, planId),
                        "plans/" + planId + "/chat"),
                new DirectoryRow(new Subject(SubjectKind.EPIC, epicId), new Scope(ScopeType.EPIC, epicId),
                        "epics/" + epicId + "/chat"),
                new DirectoryRow(new Subject(SubjectKind.DECOMPOSITION_DRAFT, epicId),
                        new Scope(ScopeType.EPIC, epicId), "epics/" + epicId + "/chat"),
                new DirectoryRow(new Subject(SubjectKind.REGISTER, epicId), new Scope(ScopeType.EPIC, epicId),
                        "epics/" + epicId + "/chat"),
                new DirectoryRow(new Subject(SubjectKind.REGISTER_ITEM, "EI-1"), new Scope(ScopeType.EPIC, epicId),
                        "epics/" + epicId + "/chat"),
                new DirectoryRow(new Subject(SubjectKind.DECISION, decisionId), new Scope(ScopeType.PLAN, planId),
                        "plans/" + planId + "/chat"),
                new DirectoryRow(new Subject(SubjectKind.DECISION, decisionId), new Scope(ScopeType.EPIC, epicId),
                        "epics/" + epicId + "/chat"),
                new DirectoryRow(new Subject(SubjectKind.DECISION, decisionId), new Scope(ScopeType.WORKSPACE, null),
                        "workspace/chat"),
                new DirectoryRow(new Subject(SubjectKind.START_PLAN, entryId), new Scope(ScopeType.WORKSPACE, null),
                        "pending/" + entryId + "/chat"),
                new DirectoryRow(new Subject(SubjectKind.START_EPIC, entryId), new Scope(ScopeType.WORKSPACE, null),
                        "pending/" + entryId + "/chat"),
                new DirectoryRow(new Subject(SubjectKind.ENDED_PLAN, planId), new Scope(ScopeType.WORKSPACE, null),
                        "archive/" + planId + "/chat"),
                new DirectoryRow(new Subject(SubjectKind.ENDED_EPIC, epicId), new Scope(ScopeType.WORKSPACE, null),
                        "epics/" + epicId + "/chat"));

        assertAll("Every subject resolves to its stated location", rows.stream().map(row -> () -> {
            var relative = ChatRecordStore.relativeDirectory(row.subject(), row.scope());
            assertEquals(row.expected(), relative, "the location should be the stated chat directory");
            assertEquals(root.resolve(row.expected()).normalize(), store.chatDirectory(row.subject(), row.scope()),
                    "the store should resolve the chat directory under its root");
        }));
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
        List<String> members;
        try (var entries = Files.list(expectedPath.getParent())) {
            members = entries.map(path -> path.getFileName().toString()).toList();
        }

        assertAll(
                () -> assertTrue(Files.isRegularFile(expectedPath), "the record should be at the stated location"),
                () -> assertEquals(List.of("chat-plan-" + planId + ".json"), members,
                        "the subject should hold exactly one chat record"),
                () -> assertEquals(opened, read, "the record should round-trip through its codec"),
                () -> assertEquals(State.OPEN, read.state(), "the record should keep its open state"));
    }

    @Test
    @DisplayName("two subjects sharing one chat directory keep one record each")
    void coLocatedSubjectsKeepTheirOwnRecords() {
        var planRole = "replan";
        var plan = new Subject(SubjectKind.PLAN, planId);
        var planScope = new Scope(ScopeType.PLAN, planId);
        var decision = new Subject(SubjectKind.DECISION, decisionId);
        var epic = new Subject(SubjectKind.EPIC, epicId);
        var draft = new Subject(SubjectKind.DECOMPOSITION_DRAFT, epicId);
        var epicScope = new Scope(ScopeType.EPIC, epicId);

        var planChat = store.open(plan, planScope, planRole);
        var decisionChat = store.open(decision, planScope, planRole);
        var epicChat = store.open(epic, epicScope, planRole);
        var draftChat = store.open(draft, epicScope, planRole);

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
        var chatRecord = ChatRecord.builder().chatId(ChatId.random()).subject(new Subject(SubjectKind.PLAN, planId))
                .role(role).scope(new Scope(ScopeType.PLAN, planId)).state(State.OPEN).build();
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
        var chatId = ChatId.random();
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

    private record DirectoryRow(Subject subject, Scope scope, String expected) {
    }
}
