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
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.store.ChatRecord.Scope;
import de.planmarshall.core.store.ChatRecord.ScopeType;
import de.planmarshall.core.store.ChatRecord.Subject;
import de.planmarshall.core.store.ChatRecord.SubjectKind;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The transcript location resolver: every chat subject maps to the one directory the chat record store keeps its
 * record in, through the one mapping and no second one.
 */
@EnableGeneratorController
@DisplayName("Chat transcript location")
class ChatTranscriptLocationTest {

    @TempDir
    Path root;

    @ParameterizedTest(name = "{0}")
    @MethodSource("locationRows")
    @DisplayName("each subject maps to the chat directory of the chat record store")
    void eachSubjectMapsToTheChatRecordDirectory(String description, Subject subject, Scope scope,
            String expected) {
        var chatId = CoreGenerators.chatIds().next();
        var location = ChatTranscriptLocation.of(subject, scope);
        var chatRecordDirectory = new ChatRecordStore(root).chatDirectory(subject, scope);
        var expectedFile = root.resolve(expected).resolve("turns-" + chatId.value() + ".jsonl").normalize();

        assertAll(
                () -> assertEquals(expected, location.relativeDirectory(),
                        "the relative directory should be the stated location"),
                () -> assertEquals(ChatRecordStore.relativeDirectory(subject, scope), location.relativeDirectory(),
                        "the resolver should reuse the chat record store mapping"),
                () -> assertEquals(chatRecordDirectory, location.directory(root),
                        "the transcript directory should be the chat record directory"),
                () -> assertEquals(expectedFile, location.transcriptPath(root, chatId),
                        "the transcript file should live in the chat directory"));
    }

    @Test
    @DisplayName("a subject and scope combination outside the mapping is refused")
    void invalidCombinationIsRefused() {
        var plan = new Subject(SubjectKind.PLAN, "plan-a");
        var workspace = new Scope(ScopeType.WORKSPACE, null);

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> ChatTranscriptLocation.of(plan, workspace),
                        "an invalid subject and scope pair should be refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> ChatTranscriptLocation.of(null, workspace),
                        "a null subject should be refused"),
                () -> assertThrows(NullPointerException.class, () -> ChatTranscriptLocation.of(plan, null),
                        "a null scope should be refused"));
    }

    static Stream<Arguments> locationRows() {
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
                Arguments.of("workspace decision", new Subject(SubjectKind.DECISION, decisionId),
                        new Scope(ScopeType.WORKSPACE, null), "workspace/chat"),
                Arguments.of("plan entry", new Subject(SubjectKind.START_PLAN, entryId),
                        new Scope(ScopeType.WORKSPACE, null), "pending/" + entryId + "/chat"),
                Arguments.of("ended plan", new Subject(SubjectKind.ENDED_PLAN, planId),
                        new Scope(ScopeType.WORKSPACE, null), "archive/" + planId + "/chat"),
                Arguments.of("ended epic", new Subject(SubjectKind.ENDED_EPIC, epicId),
                        new Scope(ScopeType.WORKSPACE, null), "epics/" + epicId + "/chat"));
    }
}
