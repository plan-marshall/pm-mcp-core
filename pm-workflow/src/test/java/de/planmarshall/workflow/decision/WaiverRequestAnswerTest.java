/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.decision;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.WaiverRecord;
import de.planmarshall.core.store.WaiverRequest;
import de.planmarshall.core.store.WaiverRequestOutcome;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.decision.WaiverRequestAnswer.Answered;
import de.planmarshall.workflow.decision.WaiverRequestAnswer.Chat;
import de.planmarshall.workflow.decision.WaiverRequestAnswer.Decline;
import de.planmarshall.workflow.decision.WaiverRequestAnswer.OwnWords;
import de.planmarshall.workflow.decision.WaiverRequestAnswer.Refused;
import de.planmarshall.workflow.decision.WaiverRequestAnswer.Waive;

/**
 * The answer to a waiver request (Store Schemas § Waiver Request Record): {@code waive} or {@code decline} answer it,
 * both operator overrides, and no own words, chat or decision-log line exist on it. The outcome names, the id forms and
 * the outcome {@code declined} are the contract of the store schemas; the other values are generated.
 */
@EnableGeneratorController
@DisplayName("Waiver request answer")
class WaiverRequestAnswerTest {

    private static final Instant AT = Instant.parse("2026-12-18T10:00:00Z");

    private static WaiverRequest request() {
        return WaiverRequest.builder().requestId("WR-0001").gate(CoreGenerators.lowerCaseWords(3, 12).next())
                .rationale(Generators.letterStrings(10, 40).next()).requestedAt(AT).build();
    }

    private static WaiverRequest.Answered act() {
        return WaiverRequest.Answered.builder().channel(WaiverRecord.Channel.CLI)
                .reason(Generators.letterStrings(5, 30).next()).at(AT).build();
    }

    @Test
    @DisplayName("waive answers the request and sets the waiver outcome")
    void waiveAnswersTheRequest() {
        for (var outcome : List.of(WaiverRequestOutcome.WAIVED, WaiverRequestOutcome.RAISED)) {
            var request = request();
            var answered = act();

            var result = WaiverRequestAnswer.answer(request, new Waive("W-0001", outcome, answered));

            assertAll("Waive answers the request with its outcome",
                    () -> assertInstanceOf(Answered.class, result, "waive should answer the request"),
                    () -> assertEquals(outcome, ((Answered) result).outcome(),
                            "the result carries the waiver outcome"),
                    () -> assertEquals(outcome, ((Answered) result).request().outcome(),
                            "the request carries the waiver outcome"),
                    () -> assertEquals("W-0001", ((Answered) result).request().waiverId(),
                            "the request names its waiver"),
                    () -> assertEquals(outcome == WaiverRequestOutcome.RAISED,
                            ((Answered) result).remediationContinues(),
                            "only a raised budget returns to the budget check"));
        }
    }

    @Test
    @DisplayName("decline answers the request with the outcome declined and ends remediation")
    void declineAnswersTheRequest() {
        var request = request();
        var answered = act();

        var result = WaiverRequestAnswer.answer(request, new Decline(answered));

        assertAll("Decline records the declined outcome",
                () -> assertInstanceOf(Answered.class, result, "decline should answer the request"),
                () -> assertEquals("declined", ((Answered) result).outcome().wireName(),
                        "the outcome is declined"),
                () -> assertEquals(WaiverRequestOutcome.DECLINED, ((Answered) result).request().outcome(),
                        "the request records the declined outcome"),
                () -> assertFalse(((Answered) result).remediationContinues(),
                        "a decline ends the remediation unit exhausted"),
                () -> assertNull(((Answered) result).request().waiverId(),
                        "a declined request names no waiver"));
    }

    @Test
    @DisplayName("an own-words answer or a chat on a waiver request is refused")
    void ownWordsAndChatAreRefused() {
        var request = request();
        var words = Generators.letterStrings(10, 40).next();
        var text = Generators.letterStrings(10, 40).next();

        var refusal = WaiverRequestAnswer.answer(request, new OwnWords(words));
        var chat = WaiverRequestAnswer.answer(request, new Chat(text));

        assertAll("Own words and chat are refused",
                () -> assertInstanceOf(Refused.class, refusal, "own words are refused"),
                () -> assertEquals(WaiverRequestAnswer.OWN_WORDS_REFUSED, ((Refused) refusal).code(),
                        "the refusal names own words"),
                () -> assertInstanceOf(Refused.class, chat, "a chat on a waiver request is refused"),
                () -> assertEquals(WaiverRequestAnswer.CHAT_REFUSED, ((Refused) chat).code(),
                        "the refusal names a chat"),
                () -> assertNull(request.outcome(), "a refusal leaves the request pending"));
    }

    @Test
    @DisplayName("a waiver request is never a decision and its outcome produces no decision-log line")
    void outcomeProducesNoDecisionLogLine() {
        assertAll("No outcome of a waiver request produces a decision-log line",
                () -> assertFalse(producesDecisionLogLine(WaiverRequestAnswer.Outcome.class),
                        "the outcome has no decision-log line method"),
                () -> assertFalse(producesDecisionLogLine(Answered.class),
                        "an answered outcome has no decision-log line method"),
                () -> assertFalse(producesDecisionLogLine(Refused.class),
                        "a refused outcome has no decision-log line method"));
    }

    private static boolean producesDecisionLogLine(Class<?> type) {
        return Arrays.stream(type.getDeclaredMethods()).anyMatch(method -> method.getReturnType() == DecisionRecord.class
                || method.getGenericReturnType().toString().contains(DecisionRecord.class.getSimpleName()));
    }

    @Test
    @DisplayName("a waiver request offers only waive and decline, never preselect, interpret or chat")
    void noOverrideShortcuts() {
        var links = WaiverRequestAnswer.offeredLinks();

        assertAll("A waiver request offers only waive and decline",
                () -> assertEquals(Set.of("waive", "decline"), links,
                        "the offered links are waive and decline"),
                () -> assertFalse(links.contains("chat"), "a waiver request offers no chat"),
                () -> assertFalse(links.contains("preselect"), "a waiver request offers no preselection"),
                () -> assertFalse(links.contains("interpret"), "a waiver request offers no interpretation"));
    }

    @Test
    @DisplayName("an answered request and an invalid waiver answer are refused")
    void invalidAttemptsAreRefused() {
        var answered = request().toBuilder().outcome(WaiverRequestOutcome.DECLINED).answered(act()).build();

        var again = WaiverRequestAnswer.answer(answered, new Decline(act()));
        var badOutcome = WaiverRequestAnswer.answer(request(),
                new Waive("W-0001", WaiverRequestOutcome.DECLINED, act()));
        var badId = WaiverRequestAnswer.answer(request(), new Waive("W-x", WaiverRequestOutcome.WAIVED, act()));

        assertAll("Invalid waiver attempts are refused",
                () -> assertEquals(WaiverRequestAnswer.ALREADY_ANSWERED, ((Refused) again).code(),
                        "an answered request is refused"),
                () -> assertEquals(WaiverRequestAnswer.INVALID_WAIVE, ((Refused) badOutcome).code(),
                        "a non-grant outcome is refused"),
                () -> assertEquals(WaiverRequestAnswer.INVALID_WAIVE, ((Refused) badId).code(),
                        "a malformed waiver id is refused"));
    }
}
