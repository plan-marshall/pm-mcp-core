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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.QuestionRecord.Answer;
import de.planmarshall.core.store.QuestionRecord.AnswerKind;
import de.planmarshall.core.store.QuestionRecord.ChatTranscript;
import de.planmarshall.core.store.QuestionRecord.ChatTurn;
import de.planmarshall.core.store.QuestionRecord.Speaker;

/**
 * The record leaves room for the choice Chat (Model Work Specification, Answers &amp; Amendments; the chat itself is the
 * package {@code chat}): an answer says whether it followed a chat, keeps the chat's transcript with the decision, and a
 * decision closed as withdrawn keeps the reason of its closure. The written members are the contract of the schema.
 */
@EnableGeneratorController
@DisplayName("Question answer chat")
class QuestionAnswerChatTest {

    private static final Path FILE = Path.of("questions.jsonl");
    private static final Instant AT = Instant.parse("2026-10-19T09:00:00Z");

    private static ChatTranscript transcript() {
        return new ChatTranscript("chat-7", "turn-3", List.of(new ChatTurn(Speaker.OPERATOR, "Why the deep lane?"),
                new ChatTurn(Speaker.CHAT, "The domain set is wide, so the plan narrows it first.")));
    }

    private static Answer answer(boolean afterChat, ChatTranscript transcript) {
        return new Answer(AnswerKind.CHOSEN, List.of("deep"), null, null, null, null, afterChat, transcript);
    }

    private static QuestionRecord answered(Answer answer) {
        return QuestionRecord.builder().event(QuestionEvent.ANSWERED).questionId("Q-001").revision(1)
                .decisionId("D-0001").answer(answer).channel(QuestionChannel.CLI).at(AT).build();
    }

    @Test
    @DisplayName("an answer that followed a chat keeps the transcript with the decision")
    void transcriptRoundTrips() {
        var record = answered(answer(true, transcript()));

        var read = QuestionRecordCodec.read(FILE, QuestionRecordCodec.write(record));

        assertAll("The transcript survives the record",
                () -> assertEquals(record, read, "the record should read back unchanged"),
                () -> assertTrue(read.answer().afterChat(), "the answer should say it followed a chat"),
                () -> assertEquals(2, read.answer().transcript().turns().size(),
                        "the transcript should keep its turns"),
                () -> assertEquals("turn-3", read.answer().transcript().turnId(),
                        "the transcript should name the turn it took"));
    }

    @Test
    @DisplayName("a transcript without a chat is refused")
    void transcriptWithoutChatIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> answer(false, transcript()),
                "a transcript needs an answer that followed a chat");
    }

    @Test
    @DisplayName("a transcript without a turn is refused")
    void transcriptWithoutTurnIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new ChatTranscript("chat-7", null, List.of()),
                "a transcript needs at least one turn");
    }

    @Test
    @DisplayName("a withdrawn decision keeps the reason of its closure")
    void withdrawnKeepsItsReason() {
        var record = QuestionRecord.builder().event(QuestionEvent.WITHDRAWN).questionId("Q-001")
                .reason("removed_by_revision").at(AT).build();

        var read = QuestionRecordCodec.read(FILE, QuestionRecordCodec.write(record));

        assertAll("The closure keeps its reason",
                () -> assertEquals(record, read, "the withdrawn line should read back unchanged"),
                () -> assertEquals("removed_by_revision", read.reason(), "the reason should name the closure"));
    }
}
