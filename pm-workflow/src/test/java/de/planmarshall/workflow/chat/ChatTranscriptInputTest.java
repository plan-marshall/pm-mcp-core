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
import de.planmarshall.workflow.input.PathRules;

/**
 * No transcript is readable through a task input (PM-WF-24; State Catalogue § Transcript): the transcript of every
 * subject lies in the machine store, outside the checkout, so the path a task input would need to name it leaves the
 * checkout or is absolute, and the path rules of an input refuse both.
 */
@EnableGeneratorController
@DisplayName("A transcript as a task input")
class ChatTranscriptInputTest {

    @TempDir
    Path machine;

    @ParameterizedTest
    @EnumSource(ChatRecord.SubjectKind.class)
    @DisplayName("the path from a checkout to the transcript, relative or absolute, is refused as an input path")
    void transcriptIsNoInputPath(ChatRecord.SubjectKind kind) {
        var subject = subject(kind);
        var store = machine.resolve("projects").resolve("project-" + Generators.integers(1_000, 999_999).next());
        var checkout = machine.resolve("checkout");
        var transcript = ChatTranscriptLocation.of(subject.recordSubject(), subject.recordScope())
                .transcriptPath(store, CoreGenerators.chatIds().next());
        var relative = checkout.relativize(transcript).toString().replace('\\', '/');

        assertAll(
                () -> assertTrue(PathRules.check(relative).isPresent(), "a path leaving the checkout is refused"),
                () -> assertTrue(PathRules.check(transcript.toString().replace('\\', '/')).isPresent(),
                        "an absolute path is refused as an input"));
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
