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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.store.DecisionPart.AnswerType;
import de.planmarshall.core.store.DecisionPart.ValueSchema;
import de.planmarshall.core.store.DecisionPartReader.PartRead;

/**
 * A part of a decision is read from the envelope text the question record keeps verbatim (Model Work Specification, The
 * Decision Structure). The JSON texts below are the contract of the {@code question-envelope-v1} schema; a text that is no
 * part is a refusal value, never an exception.
 */
@EnableGeneratorController
@DisplayName("Decision part reader")
class DecisionPartReaderTest {

    private static final String ONE_PART = """
            {"part_key":"lane","question_text":"Which planning lane does this work take?","decision_kind":"approach",
             "answer_type":"one",
             "options":[{"branch_key":"light","label":"Light","description":"The light lane","consequences":"A short outline"},
             {"branch_key":"deep","label":"Deep","description":"The deep lane","consequences":"A narrowed domain set"}],
             "recommendation":{"branch_key":"light","confidence":80,"rationale":"few files are touched"},
             "own_words":true,"note":false,"delegation":false}""";

    private static final String VALUE_PART = """
            {"part_key":"cap","question_text":"Which retry cap does the plan carry?","decision_kind":"assurance",
             "answer_type":"value",
             "value_schema":{"type":"integer","minimum":1,"maximum":5},
             "options":[],"recommendation":null,"own_words":false,"note":true,"delegation":true}""";

    private static final String DEPENDENT_PART = """
            {"part_key":"depth","question_text":"How deep does the deep lane narrow?","decision_kind":"scope",
             "answer_type":"one",
             "options":[{"branch_key":"wide","label":"Wide","description":"The wide set","consequences":"Every domain"},
             {"branch_key":"narrow","label":"Narrow","description":"The narrow set","consequences":"The touched domains"}],
             "depends_on":{"part_key":"lane","options":["deep"]},
             "recommendation":{"branch_key":"narrow","confidence":60,"rationale":"only two domains are touched"},
             "own_words":false,"note":false,"delegation":false}""";

    private static final String CLOSED_PART = """
            {"part_key":"posture","question_text":"Which posture does the project run?","decision_kind":"assurance",
             "answer_type":"value","value_schema":{"type":"key","keys":["minimal","standard"]},
             "options":[],"recommendation":null,"own_words":false,"note":false,"delegation":false}""";

    private static DecisionPart read(String questionId, String text) {
        PartRead read = DecisionPartReader.read(questionId, text);
        assertTrue(read.part().isPresent(), "the part should be read: " + read.reason().orElse(""));
        return read.part().orElseThrow();
    }

    @Test
    @DisplayName("a persisted part is identified by its question id")
    void persistedPart() {
        var part = read("Q-007", ONE_PART);

        assertAll("The part keeps what the envelope declares",
                () -> assertEquals("Q-007", part.questionId(), "the part should carry its question id"),
                () -> assertEquals(AnswerType.ONE, part.answerType(), "the part should be of the type one"),
                () -> assertEquals(List.of("light", "deep"), part.optionKeys(),
                        "the part should offer both options"),
                () -> assertEquals("The light lane", part.options().getFirst().description(),
                        "the option should carry its description"),
                () -> assertEquals("A short outline", part.options().getFirst().consequences(),
                        "the option should carry its consequences"),
                () -> assertTrue(part.ownWords(), "the part should allow own words"),
                () -> assertFalse(part.note(), "the part should allow no note"));
    }

    @Test
    @DisplayName("a model-supplied part is identified by its part key")
    void modelSuppliedPart() {
        var part = read(null, DEPENDENT_PART);

        assertAll("The part keeps its model identity",
                () -> assertEquals("depth", part.partKey(), "the part should carry its part key"),
                () -> assertEquals("lane", part.dependsOn().part(), "the part should depend on lane"),
                () -> assertEquals(List.of("deep"), part.dependsOn().options(),
                        "the dependency should name its option"));
    }

    @Test
    @DisplayName("a value part reads its value schema")
    void valueSchema() {
        var integer = read("Q-008", VALUE_PART);
        var closed = read("Q-009", CLOSED_PART);

        assertAll("A value part carries its schema",
                () -> assertEquals(AnswerType.VALUE, integer.answerType(), "the part should be of the type value"),
                () -> assertEquals(new ValueSchema.IntegerRange(1, 5), integer.valueSchema(),
                        "the part should carry its integer bounds"),
                () -> assertEquals(new ValueSchema.ClosedKeys(List.of("minimal", "standard")), closed.valueSchema(),
                        "the part should carry its closed keys"));
    }

    @Test
    @DisplayName("a text that is no part object is refused, not thrown")
    void notAnObject() {
        var read = DecisionPartReader.read("Q-007", "[]");

        assertAll("A non-object is a refusal value",
                () -> assertTrue(read.part().isEmpty(), "a non-object should read no part"),
                () -> assertTrue(read.reason().isPresent(), "the refusal should carry its reason"));
    }

    @Test
    @DisplayName("a part outside the schema bounds is refused while reading")
    void refusesSchemaBoundsWhileReading() {
        var noRecommendation = """
                {"part_key":"lane","question_text":"Which planning lane does this work take?",
                 "decision_kind":"approach","answer_type":"one",
                 "options":[{"branch_key":"light","label":"Light","description":"The light lane","consequences":"A short outline"},
                 {"branch_key":"deep","label":"Deep","description":"The deep lane","consequences":"A narrowed domain set"}],
                 "own_words":false,"note":false,"delegation":false}""";
        var oneOption = """
                {"part_key":"lane","question_text":"Which planning lane does this work take?",
                 "decision_kind":"approach","answer_type":"one",
                 "options":[{"branch_key":"light","label":"Light","description":"The light lane","consequences":"A short outline"}],
                 "recommendation":{"branch_key":"light","confidence":80,"rationale":"few files are touched"},
                 "own_words":false,"note":false,"delegation":false}""";
        var nullRecommendation = """
                {"part_key":"lane","question_text":"Which planning lane does this work take?",
                 "decision_kind":"approach","answer_type":"one",
                 "options":[{"branch_key":"light","label":"Light","description":"The light lane","consequences":"A short outline"},
                 {"branch_key":"deep","label":"Deep","description":"The deep lane","consequences":"A narrowed domain set"}],
                 "recommendation":null,
                 "own_words":false,"note":false,"delegation":false}""";
        var sixOptions = """
                {"part_key":"lane","question_text":"Which planning lane does this work take?",
                 "decision_kind":"approach","answer_type":"one",
                 "options":[{"branch_key":"one","label":"One","description":"Option one","consequences":"Takes one"},
                 {"branch_key":"two","label":"Two","description":"Option two","consequences":"Takes two"},
                 {"branch_key":"three","label":"Three","description":"Option three","consequences":"Takes three"},
                 {"branch_key":"four","label":"Four","description":"Option four","consequences":"Takes four"},
                 {"branch_key":"five","label":"Five","description":"Option five","consequences":"Takes five"},
                 {"branch_key":"six","label":"Six","description":"Option six","consequences":"Takes six"}],
                 "recommendation":{"branch_key":"one","confidence":80,"rationale":"few files are touched"},
                 "own_words":false,"note":false,"delegation":false}""";
        var valueWithRecommendation = """
                {"part_key":"cap","question_text":"Which retry cap does the plan carry?",
                 "decision_kind":"assurance","answer_type":"value",
                 "value_schema":{"type":"integer","minimum":1,"maximum":5},
                 "options":[],"recommendation":{"branch_key":"cap","confidence":50,"rationale":"one retry is enough"},
                 "own_words":false,"note":false,"delegation":false}""";

        assertAll("The schema bounds are enforced while reading",
                () -> assertTrue(DecisionPartReader.read("Q-007", noRecommendation).part().isEmpty(),
                        "the part should be refused without its recommendation"),
                () -> assertTrue(DecisionPartReader.read("Q-007", oneOption).part().isEmpty(),
                        "the part should be refused with only one option"),
                () -> assertTrue(DecisionPartReader.read("Q-007", nullRecommendation).part().isEmpty(),
                        "the part should be refused with a null recommendation"),
                () -> assertTrue(DecisionPartReader.read("Q-007", sixOptions).part().isEmpty(),
                        "the part should be refused with six options"),
                () -> assertTrue(DecisionPartReader.read("Q-007", valueWithRecommendation).part().isEmpty(),
                        "the value part should be refused with a recommendation"));
    }

    @Test
    @DisplayName("the option bound is checked before the rest of the options array is parsed")
    void optionBoundIsCheckedWhileReading() {
        var sixWithBrokenTail = """
                {"part_key":"lane","question_text":"Which planning lane does this work take?",
                 "decision_kind":"approach","answer_type":"one",
                 "options":[{"branch_key":"one","label":"One","description":"Option one","consequences":"Takes one"},
                 {"branch_key":"two","label":"Two","description":"Option two","consequences":"Takes two"},
                 {"branch_key":"three","label":"Three","description":"Option three","consequences":"Takes three"},
                 {"branch_key":"four","label":"Four","description":"Option four","consequences":"Takes four"},
                 {"branch_key":"five","label":"Five","description":"Option five","consequences":"Takes five"},
                 "not-an-option-object"],
                 "recommendation":{"branch_key":"one","confidence":80,"rationale":"few files are touched"},
                 "own_words":false,"note":false,"delegation":false}""";

        var read = DecisionPartReader.read("Q-007", sixWithBrokenTail);

        assertAll("The option bound stops the read before the malformed sixth element",
                () -> assertTrue(read.part().isEmpty(), "the part is refused as outside the bound"),
                () -> assertTrue(read.reason().orElse("").contains("2 to 5 options"),
                        "the refusal names the option bound, not the sixth element"));
    }

    @Test
    @DisplayName("a part with the lower and upper option bounds is accepted")
    void acceptsOptionBounds() {
        var two = read("Q-007", ONE_PART);
        var fiveOptions = """
                {"part_key":"lane","question_text":"Which planning lane does this work take?",
                 "decision_kind":"approach","answer_type":"several",
                 "options":[{"branch_key":"one","label":"One","description":"Option one","consequences":"Takes one"},
                 {"branch_key":"two","label":"Two","description":"Option two","consequences":"Takes two"},
                 {"branch_key":"three","label":"Three","description":"Option three","consequences":"Takes three"},
                 {"branch_key":"four","label":"Four","description":"Option four","consequences":"Takes four"},
                 {"branch_key":"five","label":"Five","description":"Option five","consequences":"Takes five"}],
                 "recommendation":{"branch_key":"one","confidence":80,"rationale":"few files are touched"},
                 "own_words":false,"note":false,"delegation":false}""";
        var five = read("Q-008", fiveOptions);

        assertAll("Two to five options are read",
                () -> assertEquals(2, two.options().size(), "the two-option part is accepted"),
                () -> assertEquals(5, five.options().size(), "the five-option part is accepted"));
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {"{\"part_key\":\"lane\",\"question_text\":\"A question here\",\"decision_kind\":\"pair\","
            + "\"answer_type\":\"one\",\"options\":[],\"own_words\":false,\"note\":false,\"delegation\":false}",
            "{\"part_key\":\"lane\",\"question_text\":\"A question here\",\"decision_kind\":\"approach\","
                    + "\"answer_type\":\"pair\",\"options\":[],\"own_words\":false,\"note\":false,\"delegation\":false}",
            "{\"part_key\":\"lane\",\"decision_kind\":\"approach\",\"answer_type\":\"one\","
                    + "\"options\":[{\"branch_key\":\"light\",\"label\":\"L\"}],\"own_words\":false,\"note\":false,"
                    + "\"delegation\":false}",
            "{\"part_key\":\"lane\",\"question_text\":\"A question here\",\"decision_kind\":\"approach\","
                    + "\"answer_type\":\"value\",\"options\":[],\"own_words\":false,\"note\":false,"
                    + "\"delegation\":false}",
            "{\"part_key\":\"lane\",\"question_text\":\"A question here\",\"decision_kind\":\"approach\","
                    + "\"answer_type\":\"one\",\"options\":[],\"own_words\":false,\"note\":false,\"delegation\":false}",
            "{\"part_key\":\"lane\",\"question_text\":\"A question here\",\"decision_kind\":\"approach\","
                    + "\"answer_type\":\"one\",\"options\":[{\"branch_key\":\"light\",\"label\":\"L\"}],"
                    + "\"own_words\":false,\"note\":false,\"delegation\":false,\"blocks\":\"plan\"}"})
    @DisplayName("a part outside the schema is refused")
    void refusedPart(String text) {
        assertTrue(DecisionPartReader.read("Q-007", text).part().isEmpty(),
                "the text should read no part");
    }
}
