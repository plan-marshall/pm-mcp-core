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
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.ChatTranscriptLocation;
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

    static Stream<Arguments> subjects() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(2, 8).next();
        var epicId = "epic-" + CoreGenerators.lowerCaseWords(2, 8).next();
        var entryId = "ent-%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next());
        var start = new ChatSubject.StartPlan(entryId);
        // The decision id is the contract's form: D- and a number.
        var decisionId = "D-%04d".formatted(Generators.integers(1, 9999).next());
        return Stream.of(
                Arguments.of("a plan", new ChatSubject.Plan(planId)),
                Arguments.of("an epic", new ChatSubject.Epic(epicId)),
                Arguments.of("a plan's start", start),
                Arguments.of("an epic's start", new ChatSubject.StartEpic(entryId)),
                Arguments.of("a decision of an entry",
                        new ChatSubject.Decision(decisionId, start, ChatSubject.Raiser.SERVER_RULE, null)),
                Arguments.of("an ended plan", new ChatSubject.EndedPlan(planId)),
                Arguments.of("an ended epic", new ChatSubject.EndedEpic(epicId)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("subjects")
    @DisplayName("the path from a checkout to the transcript, relative or absolute, is refused as an input path")
    void transcriptIsNoInputPath(String description, ChatSubject subject) {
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
}
