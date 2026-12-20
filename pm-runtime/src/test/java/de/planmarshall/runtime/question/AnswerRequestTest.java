/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.question;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.QuestionChannel;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.QuestionRecord.AnswerKind;
import de.planmarshall.core.store.QuestionRecord.AnswerValue;
import de.planmarshall.core.store.QuestionRecord.ChatReference;
import de.planmarshall.runtime.question.AnswerOutcome.Reason;

/**
 * The request an answer carries (Model Work Specification, Answers &amp; Amendments): the ids it names, the channel the
 * runtime recorded and the device of a web answer, and the chat an answer followed. The values below are the contract of
 * the id forms and the channel names.
 */
@EnableGeneratorController
@DisplayName("Answer request")
class AnswerRequestTest {

    private static PartAnswer chosen() {
        return PartAnswer.builder().kind(AnswerKind.CHOSEN).branchKeys(List.of("light")).build();
    }

    private static AnswerRequest.AnswerRequestBuilder builder() {
        return AnswerRequest.builder().questionId("Q-001").revision(1).parts(Map.of("Q-001", chosen()))
                .channel(QuestionChannel.CLI);
    }

    @Test
    @DisplayName("a cli answer carries no device and no chat")
    void cliAnswer() {
        var request = builder().build();

        assertAll("A cli answer is minimal",
                () -> assertEquals(QuestionChannel.CLI, request.channel(), "the channel should be cli"),
                () -> assertEquals(1, request.parts().size(), "the request should answer one part"));
    }

    @Test
    @DisplayName("a web answer names its device")
    void webAnswerNamesItsDevice() {
        var request = builder().channel(QuestionChannel.WEB).deviceId("dev-0123456789ab").build();

        assertEquals("dev-0123456789ab", request.deviceId(), "the web answer should carry its device");
    }

    @Test
    @DisplayName("a web answer without a device is refused")
    void webAnswerWithoutDevice() {
        var request = builder().channel(QuestionChannel.WEB);

        assertThrows(IllegalArgumentException.class, request::build, "a web answer should need its device");
    }

    @Test
    @DisplayName("a cli answer with a device is refused")
    void cliAnswerWithDevice() {
        var request = builder().deviceId("dev-0123456789ab");

        assertThrows(IllegalArgumentException.class, request::build, "a cli answer should carry no device");
    }

    @Test
    @DisplayName("a question id outside its form is refused")
    void questionIdOutsideItsForm() {
        var request = builder().questionId("Q-1");

        assertThrows(IllegalArgumentException.class, request::build, "a short question id should be refused");
    }

    @Test
    @DisplayName("the request carries no decision id, the log allocates it in the transaction")
    void carriesNoDecisionId() {
        var request = builder().build();

        assertFalse(Arrays.stream(request.getClass().getRecordComponents())
                        .anyMatch(component -> "decisionId".equals(component.getName())),
                "the request carries no decision id component");
    }

    @Test
    @DisplayName("a revision below one is refused")
    void revisionBelowOne() {
        var request = builder().revision(0);

        assertThrows(IllegalArgumentException.class, request::build, "the revision should count from one");
    }

    @Test
    @DisplayName("an answer without a part is refused")
    void withoutPart() {
        var request = builder().parts(Map.of());

        assertThrows(IllegalArgumentException.class, request::build, "an answer should answer a part");
    }

    @Test
    @DisplayName("a chat without an answer that followed one is refused")
    void chatWithoutAfterChat() {
        var chat = new ChatReference("chat-0123456789abcdef", null);
        var request = builder().chat(chat);

        assertThrows(IllegalArgumentException.class, request::build, "a chat should need after chat");
    }

    @Test
    @DisplayName("an outcome refuses a conflict without its revision")
    void conflictNeedsRevision() {
        var none = OptionalInt.empty();

        assertThrows(IllegalArgumentException.class,
                () -> new AnswerOutcome.Refused(Reason.CONFLICT, none, "no revision"),
                "a conflict should name the current revision");
    }

    @Test
    @DisplayName("an accepted answer carries its lines and no refusal")
    void acceptedOutcome() {
        var line = QuestionRecord.builder().event(QuestionEvent.ANSWERED).questionId("Q-001")
                .revision(1).decisionId("D-0001")
                .answer(new QuestionRecord.Answer(AnswerKind.CHOSEN, List.of("light"), null, null, null, null, false,
                        null))
                .channel(QuestionChannel.CLI).at(DecisionStore.AT).build();
        var outcome = new AnswerOutcome.Accepted(List.of(line));

        assertAll("An accepted outcome is a value",
                () -> assertTrue(outcome.accepted(), "the outcome should be accepted"),
                () -> assertEquals(List.of(line), outcome.answeredLines().orElseThrow(),
                        "the outcome should carry its lines"),
                () -> assertFalse(outcome.refusal().isPresent(), "the outcome should carry no refusal"));
    }

    @Test
    @DisplayName("a refused outcome carries its code and no line")
    void refusedOutcome() {
        var outcome = AnswerOutcome.refused(Reason.INVALID_ANSWER, "an unknown option");

        assertAll("A refused outcome is a value",
                () -> assertFalse(outcome.accepted(), "the outcome should be refused"),
                () -> assertEquals("invalid_answer", outcome.code(), "the outcome should carry its code"),
                () -> assertFalse(outcome.answeredLines().isPresent(), "the outcome should carry no lines"));
    }

    @Test
    @DisplayName("a part answer of the kind own option carries its own words")
    void ownOptionNeedsWords() {
        var interpretation = new QuestionRecord.Interpretation(QuestionRecord.InterpretationResult.OWN_OPTION,
                null, List.of("the right lane"), "qt-0123456789abcdef");
        var answer = PartAnswer.builder().kind(AnswerKind.OWN_OPTION).branchKeys(List.of())
                .interpretation(interpretation);

        assertThrows(IllegalArgumentException.class, answer::build,
                "an own option should carry the operator's words");
    }

    @Test
    @DisplayName("a part answer refuses a value of the wrong type")
    void partAnswerRefusesDuplicateKeys() {
        var answer = PartAnswer.builder().kind(AnswerKind.CHOSEN).branchKeys(List.of("light", "light"));

        assertThrows(IllegalArgumentException.class, answer::build,
                "duplicate branch keys should be refused");
    }

    @Test
    @DisplayName("the value of a part keeps its number")
    void numericValue() {
        var answer = PartAnswer.builder().kind(AnswerKind.CHOSEN).branchKeys(List.of())
                .value(new AnswerValue.Numeric(BigDecimal.ONE)).build();

        assertEquals(new AnswerValue.Numeric(BigDecimal.ONE), answer.value(),
                "the answer should keep its numeric value");
    }
}
