/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.core.store.ChatTranscriptLocation;
import de.planmarshall.core.store.EpicRegisterItem;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * No transcript is readable through a task input (PM-WF-24; State Catalogue § Transcript): the location decides that
 * the transcript of every subject lies below the project's machine store, which is no part of a checkout. That a path
 * which leaves the checkout, or an absolute one, is refused as an input is the rule of the path rules and is held by
 * their own test.
 */
@EnableGeneratorController
@DisplayName("A transcript as a task input")
class ChatTranscriptInputTest {

    @TempDir
    Path machine;

    @ParameterizedTest
    @EnumSource(ChatRecord.SubjectKind.class)
    @DisplayName("the transcript of every subject lies below the project's store, in the subject's chat directory")
    void transcriptLiesBelowTheProjectStore(ChatRecord.SubjectKind kind) {
        var subject = subject(kind);
        var store = machine.resolve("projects").resolve("project-" + Generators.integers(1_000, 999_999).next());
        var chatId = CoreGenerators.chatIds().next();
        var location = ChatTranscriptLocation.of(subject.recordSubject(), subject.recordScope());

        var transcript = location.transcriptPath(store, chatId);

        assertAll(
                () -> assertTrue(transcript.startsWith(store), "the transcript should lie below the store"),
                () -> assertEquals(store.resolve(location.relativeDirectory()), transcript.getParent(),
                        "the transcript should lie in the chat directory"),
                () -> assertEquals(ChatTranscriptLocation.transcriptFileName(chatId),
                        transcript.getFileName().toString(), "the file should be the chat's transcript"));
    }

    private static ChatSubject subject(ChatRecord.SubjectKind kind) {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(2, 8).next();
        var epicId = "epic-" + CoreGenerators.lowerCaseWords(2, 8).next();
        var entryId = "ent-%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next());
        return switch (kind) {
            case PLAN -> new ChatSubject.Plan(planId);
            case EPIC -> new ChatSubject.Epic(epicId);
            case DECOMPOSITION_DRAFT -> new ChatSubject.DecompositionDraft(epicId);
            case REGISTER -> new ChatSubject.Register(epicId,
                    Generators.enumValues(EpicRegisterItem.Register.class).next());
            case REGISTER_ITEM -> new ChatSubject.RegisterItem(epicId,
                    CoreGenerators.epicRegisterItems().next().itemId());
            // The decision id is the contract's form: D- and a number.
            case DECISION -> new ChatSubject.Decision("D-%04d".formatted(Generators.integers(1, 9999).next()),
                    new ChatSubject.StartPlan(entryId), ChatSubject.Raiser.SERVER_RULE, null);
            case START_PLAN -> new ChatSubject.StartPlan(entryId);
            case START_EPIC -> new ChatSubject.StartEpic(entryId);
            case ENDED_PLAN -> new ChatSubject.EndedPlan(planId);
            case ENDED_EPIC -> new ChatSubject.EndedEpic(epicId);
        };
    }
}
