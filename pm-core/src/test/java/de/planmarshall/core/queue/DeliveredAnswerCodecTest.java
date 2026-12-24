/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.queue;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.queue.DeliveredAnswerRecord.Item;
import de.planmarshall.core.store.QuestionRecord.AnswerKind;
import de.planmarshall.core.store.StoreRefusal;

/**
 * The strict codec of the delivered-answer record: the round trip, the refusal of a malformed document, of an unknown
 * member, of a duplicated member and of an absent required member, and the record's format version 1.
 */
@EnableGeneratorController
@DisplayName("Delivered answer record codec")
@SuppressWarnings("java:S5778") // the lambdas name the refused call; hoisting its argument hides the case
class DeliveredAnswerCodecTest {

    private static final Path FILE = Path.of("queue/qt-0000000000000001.answer.json");
    private static final Instant AT = Instant.parse("2026-12-20T10:15:30Z");

    // The ids and the kind are the wire format; the texts are generated.
    private static DeliveredAnswerRecord deliveredAnswer() {
        return DeliveredAnswerRecord.builder()
                .queueTaskId("qt-0000000000000001")
                .questionId("Q-001")
                .generationId("l-0000000000000001")
                .deliveredAt(AT)
                .answers(List.of(Item.builder()
                        .questionId("Q-001")
                        .planTaskId("TASK-001")
                        .questionText(Generators.letterStrings(5, 30).next())
                        .branchKey("option_a")
                        .label(Generators.letterStrings(3, 12).next())
                        .text(Generators.letterStrings(8, 30).next())
                        .kind(AnswerKind.CHOSEN)
                        .build()))
                .build();
    }

    @Test
    @DisplayName("the queue store refuses a delivered-answer record naming another task")
    void queueStoreRefusesAnotherTaskId(@TempDir Path base) throws Exception {
        var queue = QueueStore.ofProject(base, "project-a", new TestLocks());
        Files.createDirectories(queue.directory());
        var expected = deliveredAnswer();
        Files.write(queue.deliveredAnswerPath("qt-0000000000000001"),
                DeliveredAnswerCodec.write(expected));
        Files.copy(queue.deliveredAnswerPath("qt-0000000000000001"),
                queue.deliveredAnswerPath("qt-0000000000000002"));

        assertAll("The delivered-answer record identity",
                () -> assertEquals(expected, queue.readDeliveredAnswer("qt-0000000000000001").orElseThrow(),
                        "The matching file name reads the record"),
                () -> assertThrows(StoreRefusal.class, () -> queue.readDeliveredAnswer("qt-0000000000000002"),
                        "A record naming another task is refused"));
    }

    @Test
    @DisplayName("round-trips the record with its answer, generation and delivery instant")
    void roundTrips() {
        var expected = deliveredAnswer();

        var document = DeliveredAnswerCodec.write(expected);
        var read = DeliveredAnswerCodec.read(FILE, document);

        assertAll("The round trip",
                () -> assertEquals(expected, read, "The record round-trips through the codec"),
                () -> assertEquals(1, DeliveredAnswerRecord.FORMAT_VERSION, "The format version stays 1"));
    }

    @Test
    @DisplayName("round-trips a record bound to the task its answer was handed to, in the member bound_to")
    void roundTripsABoundRecord() {
        // the second task id and the member name are the wire format
        var expected = deliveredAnswer().withBoundTo("qt-0000000000000002");

        var document = DeliveredAnswerCodec.write(expected);
        var read = DeliveredAnswerCodec.read(FILE, document);

        assertAll("The round trip of a bound record",
                () -> assertEquals(expected, read, "The bound record round-trips"),
                () -> assertEquals("qt-0000000000000002", read.boundTo(), "The binding names the task"),
                () -> assertTrue(new String(document, StandardCharsets.UTF_8)
                        .endsWith(",\"bound_to\":\"qt-0000000000000002\"}"), "The binding is the last member"));
    }

    @Test
    @DisplayName("a record without bound_to, as written before the member existed, is read as unbound")
    void readsARecordWithoutTheBindingAsUnbound() {
        var unbound = deliveredAnswer();

        var document = new String(DeliveredAnswerCodec.write(unbound), StandardCharsets.UTF_8);
        var read = DeliveredAnswerCodec.read(FILE, document.getBytes(StandardCharsets.UTF_8));

        assertAll("The record of the earlier shape",
                () -> assertFalse(document.contains("bound_to"), "An unbound record writes no binding"),
                () -> assertNull(read.boundTo(), "The record is read as bound to no task"));
    }

    @Test
    @DisplayName("refuses a binding that is no queue task id, is null, or names the record's own task")
    void refusesAMalformedBinding() {
        var document = new String(DeliveredAnswerCodec.write(deliveredAnswer()), StandardCharsets.UTF_8);
        var prefix = document.substring(0, document.length() - 1);
        var noId = (prefix + ",\"bound_to\":\"task-2\"}").getBytes(StandardCharsets.UTF_8);
        var nullBinding = (prefix + ",\"bound_to\":null}").getBytes(StandardCharsets.UTF_8);
        var ownTask = (prefix + ",\"bound_to\":\"qt-0000000000000001\"}").getBytes(StandardCharsets.UTF_8);

        assertAll("The refused bindings",
                () -> assertThrows(StoreRefusal.class, () -> DeliveredAnswerCodec.read(FILE, noId),
                        "A binding that is no task id is refused"),
                () -> assertThrows(StoreRefusal.class, () -> DeliveredAnswerCodec.read(FILE, nullBinding),
                        "A null binding is refused"),
                () -> assertThrows(StoreRefusal.class, () -> DeliveredAnswerCodec.read(FILE, ownTask),
                        "A binding to the own task is refused"));
    }

    @Test
    @DisplayName("validates the answer items against the consumer's constraints")
    void validatesAnswerItems() {
        var expected = deliveredAnswer();
        var document = new String(DeliveredAnswerCodec.write(expected), StandardCharsets.UTF_8);
        var questionText = expected.answers().getFirst().questionText();
        var label = expected.answers().getFirst().label();
        var text = expected.answers().getFirst().text();
        var badBranch = document.replace("\"branch_key\":\"option_a\"", "\"branch_key\":\"Option A\"");
        var longQuestion = document.replace("\"question_text\":\"" + questionText + "\"",
                "\"question_text\":\"" + "a".repeat(501) + "\"");
        var longLabel = document.replace("\"label\":\"" + label + "\"",
                "\"label\":\"" + "a".repeat(2001) + "\"");
        var longText = document.replace("\"text\":\"" + text + "\"",
                "\"text\":\"" + "a".repeat(6001) + "\"");
        var multiKey = document.replace("\"branch_key\":\"option_a\"",
                "\"branch_key\":\"option_a+option_b\"");

        assertAll("The answer item constraints",
                () -> assertThrows(StoreRefusal.class,
                        () -> DeliveredAnswerCodec.read(FILE, badBranch.getBytes(StandardCharsets.UTF_8)),
                        "An invalid branch key is refused"),
                () -> assertThrows(StoreRefusal.class,
                        () -> DeliveredAnswerCodec.read(FILE, longQuestion.getBytes(StandardCharsets.UTF_8)),
                        "An over-long question text is refused"),
                () -> assertThrows(StoreRefusal.class,
                        () -> DeliveredAnswerCodec.read(FILE, longLabel.getBytes(StandardCharsets.UTF_8)),
                        "An over-long label is refused"),
                () -> assertThrows(StoreRefusal.class,
                        () -> DeliveredAnswerCodec.read(FILE, longText.getBytes(StandardCharsets.UTF_8)),
                        "An over-long text is refused"),
                () -> assertEquals("option_a+option_b",
                        DeliveredAnswerCodec.read(FILE, multiKey.getBytes(StandardCharsets.UTF_8))
                                .answers().getFirst().branchKey(),
                        "A multi-key branch is accepted"));
    }

    @Nested
    @DisplayName("the strict refusals")
    class Refusals {

        @Test
        @DisplayName("refuses a malformed document")
        void refusesMalformed() {
            assertThrows(StoreRefusal.class,
                    () -> DeliveredAnswerCodec.read(FILE, "{not-json".getBytes(StandardCharsets.UTF_8)),
                    "Malformed JSON is refused");
        }

        @Test
        @DisplayName("refuses an unknown member")
        void refusesUnknownMember() {
            var document = new String(DeliveredAnswerCodec.write(deliveredAnswer()), StandardCharsets.UTF_8);
            var withUnknown = document.replaceFirst("\\{", "{\"unexpected\":1,");

            var refusal = assertThrows(StoreRefusal.class,
                    () -> DeliveredAnswerCodec.read(FILE, withUnknown.getBytes(StandardCharsets.UTF_8)),
                    "An unknown member is refused");

            assertTrue(refusal.getMessage().contains("undeclared field 'unexpected'"),
                    "The refusal names the unknown member");
        }

        @Test
        @DisplayName("refuses a duplicated member")
        void refusesDuplicatedMember() {
            var document = new String(DeliveredAnswerCodec.write(deliveredAnswer()), StandardCharsets.UTF_8);
            var duplicated = document.replaceFirst("\"question_id\":\"Q-001\",",
                    "\"question_id\":\"Q-001\",\"question_id\":\"Q-001\",");

            var refusal = assertThrows(StoreRefusal.class,
                    () -> DeliveredAnswerCodec.read(FILE, duplicated.getBytes(StandardCharsets.UTF_8)),
                    "A duplicated member is refused");

            assertTrue(refusal.getMessage().contains("twice"), "The refusal names the duplicate member");
        }

        @Test
        @DisplayName("refuses an absent required member")
        void refusesMissingMember() {
            var document = new String(DeliveredAnswerCodec.write(deliveredAnswer()), StandardCharsets.UTF_8);
            var withoutQuestion = document.replaceFirst("\"question_id\":\"Q-001\",", "");

            var refusal = assertThrows(StoreRefusal.class,
                    () -> DeliveredAnswerCodec.read(FILE, withoutQuestion.getBytes(StandardCharsets.UTF_8)),
                    "An absent required member is refused");

            assertTrue(refusal.getMessage().contains("question_id"),
                    "The refusal names the missing member");
        }

        @Test
        @DisplayName("refuses an unknown answer kind and another format version")
        void refusesUnknownKindAndVersion() {
            var document = new String(DeliveredAnswerCodec.write(deliveredAnswer()), StandardCharsets.UTF_8);
            var unknownKind = document.replace("\"kind\":\"chosen\"", "\"kind\":\"guessed\"");
            var otherVersion = document.replace("\"format_version\":1", "\"format_version\":2");

            assertAll("The closed values",
                    () -> assertThrows(StoreRefusal.class,
                            () -> DeliveredAnswerCodec.read(FILE, unknownKind.getBytes(StandardCharsets.UTF_8)),
                            "An unknown answer kind is refused"),
                    () -> assertThrows(StoreRefusal.class,
                            () -> DeliveredAnswerCodec.read(FILE, otherVersion.getBytes(StandardCharsets.UTF_8)),
                            "Another format version is refused"));
        }
    }
}
