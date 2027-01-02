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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.store.QuestionChannel;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.QuestionRecord.Answer;
import de.planmarshall.core.store.QuestionRecord.AnswerKind;
import de.planmarshall.core.store.QuestionRecord.AnswerValue;
import de.planmarshall.core.store.QuestionRecordCodec;
import de.planmarshall.runtime.question.AnswerBodyReader.AnswerBody;
import de.planmarshall.runtime.question.AnswerBodyReader.AnswerBodyRefusal;

/**
 * The answer body of the local API (Hypermedia Format § question-answer; Model Work § Answers &amp; Amendments): the
 * member names are the contract; the operator's texts are generated.
 */
@EnableGeneratorController
@DisplayName("Answer body reader")
class AnswerBodyReaderTest {

    private static byte[] bytes(String body) {
        return body.getBytes(StandardCharsets.UTF_8);
    }

    private static AnswerBody read(String body) {
        return AnswerBodyReader.read(bytes(body));
    }

    private static AnswerBodyRefusal refusal(String body) {
        return assertThrows(AnswerBodyRefusal.class, () -> read(body), "the body is refused with a pointer");
    }

    @Test
    @DisplayName("the closed answer body schema is on the classpath")
    void schemaIsOnTheClasspath() {
        assertNotNull(AnswerBodyReaderTest.class.getResource(
                        "/de/planmarshall/runtime/question/question-answer.schema.json"),
                "the answer body schema is on the classpath");
    }

    @Test
    @DisplayName("a body with a part of each type gives the parts of the request in their order")
    void partsOfEveryType() {
        var text = Generators.letterStrings(4, 12).next();
        var words = Generators.letterStrings(4, 12).next();
        var note = Generators.letterStrings(4, 12).next();
        var body = """
                {"revision":2,"parts":[
                  {"question_id":"Q-001","branch_keys":["light"]},
                  {"question_id":"Q-002","branch_keys":["light","deep_lane"]},
                  {"question_id":"Q-003","value":"%s","own_words":"%s","note":"%s"},
                  {"question_id":"Q-004","value":7}
                ]}""".formatted(text, words, note);

        var parsed = assertInstanceOf(AnswerBody.Parts.class, read(body), "the body gives the parts");

        assertAll("the parts of one body",
                () -> assertEquals(2, parsed.revision(), "the revision is the body's"),
                () -> assertEquals(List.of("Q-001", "Q-002", "Q-003", "Q-004"), List.copyOf(parsed.parts().keySet()),
                        "the parts keep the order of the body"),
                () -> assertEquals(AnswerKind.CHOSEN, parsed.parts().get("Q-001").kind(),
                        "the kind of a chosen part is derived"),
                () -> assertEquals(List.of("light"), parsed.parts().get("Q-001").branchKeys(),
                        "a part of type one keeps its one-entry list"),
                () -> assertEquals(List.of("light", "deep_lane"), parsed.parts().get("Q-002").branchKeys(),
                        "a part of type several keeps its list"),
                () -> assertEquals(new AnswerValue.Text(text), parsed.parts().get("Q-003").value(),
                        "a text value is read"),
                () -> assertEquals(words, parsed.parts().get("Q-003").ownWords(), "the own words are kept"),
                () -> assertEquals(note, parsed.parts().get("Q-003").note(), "the note keeps its own text"),
                () -> assertEquals(new AnswerValue.Numeric(new BigDecimal(7)), parsed.parts().get("Q-004").value(),
                        "a number value is read"));
    }

    @Test
    @DisplayName("a body of chosen parts is stored with the names of the record and the derived kind")
    void storedWithTheNamesOfTheRecord() {
        var parts = assertInstanceOf(AnswerBody.Parts.class,
                read("{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\",\"branch_keys\":[\"light\"]}]}"),
                "the body gives one part").parts();
        var part = parts.get("Q-001");
        var answer = new Answer(part.kind(), part.branchKeys(), part.value(), part.ownWords(), part.note(),
                part.interpretation(), false, null);
        var storedRecord = QuestionRecord.builder().event(QuestionEvent.ANSWERED).questionId("Q-001").revision(1)
                .decisionId("D-0001").answer(answer).channel(QuestionChannel.CLI)
                .at(Instant.parse("2026-10-26T10:00:00Z")).build();

        var stored = new String(QuestionRecordCodec.write(storedRecord), StandardCharsets.UTF_8);

        assertAll("the stored answer",
                () -> assertTrue(stored.contains("\"branch_keys\":[\"light\"]"),
                        "the stored answer names branch_keys"),
                () -> assertTrue(stored.contains("\"value\":null"), "the stored answer names value"),
                () -> assertTrue(stored.contains("\"own_words\":null"), "the stored answer names own_words"),
                () -> assertTrue(stored.contains("\"note\":null"), "the stored answer names note"),
                () -> assertTrue(stored.contains("\"kind\":\"chosen\""), "the stored answer holds the derived kind"),
                () -> assertFalse(stored.contains("part_key"), "no part_key is written"));
    }

    @Test
    @DisplayName("a part that gives only own words carries them for the interpretation")
    void ownWordsOnly() {
        var words = Generators.letterStrings(4, 20).next();

        var part = assertInstanceOf(AnswerBody.Parts.class,
                read("{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\",\"own_words\":\"" + words + "\"}]}"),
                "the body gives one part").parts().get("Q-001");

        assertAll("a part of own words",
                () -> assertEquals(words, part.ownWords(), "the own words are kept"),
                () -> assertTrue(part.branchKeys().isEmpty(), "no option key is named"),
                () -> assertEquals(AnswerKind.CHOSEN, part.kind(), "the derived kind carries the words"));
    }

    @Test
    @DisplayName("a numeric value in the signed 64-bit range is accepted in either spelling")
    void numericValueRange() {
        var decimalMax = assertInstanceOf(AnswerBody.Parts.class,
                read("{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\","
                        + "\"value\":9223372036854775807.0}]}"),
                "the decimal maximum gives the part").parts().get("Q-001");
        var integerMin = assertInstanceOf(AnswerBody.Parts.class,
                read("{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\","
                        + "\"value\":-9223372036854775808}]}"),
                "the integer minimum gives the part").parts().get("Q-001");

        assertAll("the numeric value range",
                () -> assertEquals(new AnswerValue.Numeric(new BigDecimal("9223372036854775807.0")),
                        decimalMax.value(), "the decimal maximum is read as the same value"),
                () -> assertEquals(new AnswerValue.Numeric(new BigDecimal("-9223372036854775808")),
                        integerMin.value(), "the integer minimum is read"));
    }

    @Test
    @DisplayName("a whole-decision body answers none fits or later")
    void wholeDecisionAnswers() {
        assertAll(
                () -> assertEquals(new AnswerBody.NoneFits(1), read("{\"revision\":1,\"none_fits\":true}"),
                        "none_fits reads as the whole-decision answer"),
                () -> assertEquals(new AnswerBody.Later(3), read("{\"revision\":3,\"later\":true}"),
                        "later reads as the whole-decision answer"),
                () -> assertEquals(new AnswerBody.NoneFits(1), read("{\"revision\":1.0,\"none_fits\":true}"),
                        "an integral decimal revision reads as the integer"),
                () -> assertEquals(new AnswerBody.NoneFits(1), read("{\"revision\":1e0,\"none_fits\":true}"),
                        "an integral exponent revision reads as the integer"));
    }

    static List<Arguments> refusals() {
        return List.of(
                Arguments.of("{\"revision\":1,\"none_fits\":true,\"channel\":\"cli\"}", "",
                        "an unknown channel member"),
                Arguments.of("{\"revision\":1,\"none_fits\":true,\"device_id\":\"dev-0123456789ab\"}", "",
                        "an unknown device_id member"),
                Arguments.of("{\"revision\":1,\"unknown\":1,\"none_fits\":true}", "",
                        "an unknown top-level member"),
                Arguments.of("{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\",\"none_fits\":true}]}",
                        "/parts/0", "an unknown part member"),
                Arguments.of("{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\",\"kind\":\"chosen\","
                        + "\"branch_keys\":[\"light\"]}]}", "/parts/0", "a sent kind is refused"),
                Arguments.of("{\"parts\":[{\"question_id\":\"Q-001\",\"branch_keys\":[\"light\"]}]}", "/revision",
                        "a missing revision"),
                Arguments.of("{\"revision\":0,\"none_fits\":true}", "/revision", "a revision below one"),
                Arguments.of("{\"revision\":\"1\",\"none_fits\":true}", "/revision", "a revision that is no integer"),
                Arguments.of("{\"revision\":1.5,\"none_fits\":true}", "/revision", "a fractional revision"),
                Arguments.of("{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\",\"value\":1,\"value\":2}]}",
                        "", "a repeated member refuses the body without a pointer"),
                Arguments.of("{\"revision\":1}", "", "a body naming no answer"),
                Arguments.of("{\"revision\":1,\"none_fits\":true,\"later\":true}", "/later",
                        "two whole-decision answers together"),
                Arguments.of("{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\",\"branch_keys\":[\"light\"]}],"
                        + "\"later\":true}", "/later", "parts and later together"),
                Arguments.of("{\"revision\":1,\"none_fits\":false}", "/none_fits", "none_fits that is not true"),
                Arguments.of("{\"revision\":1,\"parts\":[]}", "/parts", "an empty parts array"),
                Arguments.of("{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\",\"branch_keys\":[\"light\"]},"
                        + "{\"question_id\":\"Q-002\",\"branch_keys\":[\"light\"]},"
                        + "{\"question_id\":\"Q-003\",\"branch_keys\":[\"light\"]},"
                        + "{\"question_id\":\"Q-004\",\"branch_keys\":[\"light\"]},"
                        + "{\"question_id\":\"Q-005\",\"branch_keys\":[\"light\"]},"
                        + "{\"question_id\":\"Q-006\",\"branch_keys\":[\"light\"]},"
                        + "{\"question_id\":\"Q-007\",\"branch_keys\":[\"light\"]}]}", "/parts",
                        "more than six parts"),
                Arguments.of("{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\",\"branch_keys\":[\"light\"]},"
                        + "{\"question_id\":\"Q-001\",\"branch_keys\":[\"light\"]}]}", "/parts/1/question_id",
                        "a question answered twice"),
                Arguments.of("{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\",\"branch_keys\":[\"light\"],"
                        + "\"value\":\"x\"}]}", "/parts/0/value", "options and a value together"),
                Arguments.of("{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\"}]}", "/parts/0",
                        "neither options nor value nor own words"),
                Arguments.of("{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\",\"branch_keys\":[\"Light\"]}]}",
                        "/parts/0/branch_keys/0", "a branch key outside its grammar"),
                Arguments.of("{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\","
                        + "\"branch_keys\":[\"light\",\"light\"]}]}", "/parts/0/branch_keys/1",
                        "a branch key named twice"),
                Arguments.of("{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\",\"value\":true}]}",
                        "/parts/0/value", "a boolean value"),
                Arguments.of("{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\","
                        + "\"value\":9223372036854775808.0}]}", "/parts/0/value",
                        "a decimal value outside the signed 64-bit range"),
                Arguments.of("{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\",\"own_words\":\"\"}]}",
                        "/parts/0/own_words", "empty own words"),
                Arguments.of("{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\",\"branch_keys\":[\"light\"],"
                        + "\"own_words\":\"" + "w".repeat(4001) + "\"}]}", "/parts/0/own_words",
                        "own words above the bound"),
                Arguments.of("{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\",\"branch_keys\":[\"light\"],"
                        + "\"note\":\"" + "n".repeat(2001) + "\"}]}", "/parts/0/note", "a note above the bound"),
                Arguments.of("{\"revision\":1,\"none_fits\":true}" + " ".repeat(AnswerBodyReader.MAX_BODY_BYTES),
                        "", "a body over the bound"));
    }

    @ParameterizedTest(name = "{2} -> {1}")
    @MethodSource("refusals")
    @DisplayName("a body that breaks a rule is refused with the pointer of the member")
    void refusalsNameThePointer(String body, String pointer, String because) {
        var refusal = refusal(body);

        assertEquals(pointer, refusal.pointer(), "the refusal names the pointer of the member");
    }

    @Test
    @DisplayName("a refusal repeats no text of the operator")
    void refusalRepeatsNoOperatorText() {
        var marker = "OPERATOR-" + Generators.letterStrings(8, 12).next();
        var bodies = List.of(
                "{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\",\"branch_keys\":[\"light\"],"
                        + "\"own_words\":\"" + marker + "\",\"unknown\":1}]}",
                "{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\",\"own_words\":\"" + marker
                        + "\",\"value\":true}]}",
                "{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\",\"branch_keys\":[\"light\"],"
                        + "\"note\":\"" + marker + marker + "n".repeat(2000) + "\"}]}",
                "{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\",\"value\":\"" + marker
                        + "\"}],\"later\":true}",
                "{\"revision\":1,\"" + marker + "\":true,\"none_fits\":true}",
                "{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\",\"branch_keys\":[\"light\"],\""
                        + marker + "\":1}]}",
                "{\"revision\":1,\"" + marker + "\":1,\"" + marker + "\":2}",
                "{\"revision\":1,\"" + marker + "\":");

        for (var body : bodies) {
            var refusal = refusal(body);
            assertAll("the refusal of an answer body",
                    () -> assertFalse(refusal.detail().contains(marker), "the detail repeats no operator text"),
                    () -> assertFalse(refusal.getMessage().contains(marker), "the message repeats no operator text"));
        }
    }
}
