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

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.QuestionRecord.Answer;
import de.planmarshall.core.store.QuestionRecord.AnswerKind;
import de.planmarshall.core.store.QuestionRecord.ChatReference;

/**
 * The record leaves room for the choice Chat (Model Work Specification, Answers &amp; Amendments; Store Schemas
 * Specification, Leases, Integrity &amp; Testing: the transcript is display data of the chat store): an answer says
 * whether it followed a chat and names the chat and the turn it took, and a decision closed as withdrawn keeps the
 * reason of its closure. The written members are the contract of the schema.
 */
@EnableGeneratorController
@DisplayName("Question answer chat")
class QuestionAnswerChatTest {

    private static final Path FILE = Path.of("questions.jsonl");
    private static final Instant AT = Instant.parse("2026-10-19T09:00:00Z");

    private static Answer answer(boolean afterChat, ChatReference chat) {
        return new Answer(AnswerKind.CHOSEN, List.of("deep"), null, null, null, null, afterChat, chat);
    }

    private static QuestionRecord answered(Answer answer) {
        return QuestionRecord.builder().event(QuestionEvent.ANSWERED).questionId("Q-001").revision(1)
                .decisionId("D-0001").answer(answer).channel(QuestionChannel.CLI).at(AT).build();
    }

    @Test
    @DisplayName("an answer that followed a chat names the chat and the turn it took")
    void chatRoundTrips() {
        var written = answered(answer(true, new ChatReference("chat-0123456789abcdef", "t-0001")));

        var read = QuestionRecordCodec.read(FILE, QuestionRecordCodec.write(written));

        assertAll("The chat survives the record",
                () -> assertEquals(written, read, "the record should read back unchanged"),
                () -> assertTrue(read.answer().afterChat(), "the answer should say it followed a chat"),
                () -> assertEquals("chat-0123456789abcdef", read.answer().chat().chatId(),
                        "the answer should name its chat"),
                () -> assertEquals("t-0001", read.answer().chat().turnId(),
                        "the answer should name the turn it took"));
    }

    @Test
    @DisplayName("a chat without an answer that followed one is refused")
    void chatWithoutAfterChatIsRefused() {
        var chat = new ChatReference("chat-0123456789abcdef", null);

        assertThrows(IllegalArgumentException.class, () -> answer(false, chat),
                "a chat needs an answer that followed one");
    }

    @Test
    @DisplayName("a chat id outside its registry form is refused")
    void chatIdOutsideItsForm() {
        assertThrows(IllegalArgumentException.class, () -> new ChatReference("chat 7", "t-0001"),
                "a chat id with a space should be refused");
    }

    @Test
    @DisplayName("a withdrawn decision keeps the reason of its closure")
    void withdrawnKeepsItsReason() {
        var written = QuestionRecord.builder().event(QuestionEvent.WITHDRAWN).questionId("Q-001")
                .reason("removed_by_revision").at(AT).build();

        var read = QuestionRecordCodec.read(FILE, QuestionRecordCodec.write(written));

        assertAll("The closure keeps its reason",
                () -> assertEquals(written, read, "the withdrawn line should read back unchanged"),
                () -> assertEquals("removed_by_revision", read.reason(), "the reason should name the closure"));
    }
}
