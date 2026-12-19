/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.question;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.DecisionPart;
import de.planmarshall.core.store.QuestionRecord.Reversibility;
import de.planmarshall.workflow.question.DecisionEnvelopeReader.EnvelopeRead;

/**
 * The worker's decision envelope is read and a payload that carries a server-owned field is refused (Model Work
 * Specification, The Decision Structure: the server owns the ids, the class, the origin, the revision — and what the
 * decision blocks, which is derived and never supplied). The refusal code is {@code invalid_link_args}, the code of the
 * worker's submit. The JSON texts below are the contract of the {@code decision-envelope-v1} schema.
 */
@EnableGeneratorController
@DisplayName("Decision envelope reader")
class DecisionEnvelopeReaderTest {

    private static final String PART = """
            {"part_key":"lane","question_text":"Which planning lane does this work take?","decision_kind":"approach",
             "answer_type":"one",
             "options":[{"branch_key":"light","label":"Light","description":"The light lane","consequences":"A short outline"},
             {"branch_key":"deep","label":"Deep","description":"The deep lane","consequences":"A narrowed domain set"}],
             "recommendation":{"branch_key":"light","confidence":80,"rationale":"few files are touched"},
             "own_words":true,"note":false,"delegation":false}""";

    private static String envelope(String extra) {
        return """
                {"title":"Which lane","header":"The lane of the plan","description":"The work is bounded",
                 "evidence":["pm://plan/fix-relay/request"],"reversibility":"costly","parts":[%s]%s}"""
                .formatted(PART, extra);
    }

    @Test
    @DisplayName("a worker envelope is read with its parts")
    void readsTheEnvelope() {
        EnvelopeRead read = DecisionEnvelopeReader.read(envelope(""));

        assertAll("The envelope keeps what the worker supplied",
                () -> assertTrue(read.envelope().isPresent(), "the envelope should be read"),
                () -> assertEquals("Which lane", read.envelope().orElseThrow().title(),
                        "the envelope should carry its title"),
                () -> assertEquals(Reversibility.COSTLY, read.envelope().orElseThrow().reversibility(),
                        "the envelope should carry its reversibility"),
                () -> assertEquals(List.of("lane"), read.envelope().orElseThrow().parts().stream()
                                .map(DecisionPart::partKey).toList(),
                        "the envelope should carry its part key"));
    }

    @ParameterizedTest(name = "the server-owned field {0} is refused")
    @CsvSource({"blocks, \"blocks\":\"plan\"", "question_id, \"question_id\":\"Q-001\"",
            "class, \"class\":\"clarification\"", "origin, \"origin\":\"model\"",
            "source_entity, \"source_entity\":\"refine\"", "asking_role, \"asking_role\":\"implement\"",
            "phase, \"phase\":\"outline\"", "question_set, \"question_set\":\"Q-001\"",
            "plan_task_id, \"plan_task_id\":\"TASK-001\"", "revision, \"revision\":1",
            "decision_id, \"decision_id\":\"D-0001\"", "at, \"at\":\"2026-10-19T09:00:00Z\""})
    @DisplayName("a payload that carries a server-owned field is refused")
    void refusesServerOwnedFields(String field, String member) {
        EnvelopeRead read = DecisionEnvelopeReader.read(envelope("," + member));

        assertAll("The server-owned field refuses the payload",
                () -> assertTrue(read.envelope().isEmpty(), "the payload should be refused"),
                () -> assertEquals(DecisionEnvelopeReader.INVALID_LINK_ARGS, read.code().orElseThrow(),
                        "the payload should be refused invalid_link_args"),
                () -> assertTrue(read.detail().orElseThrow().contains(field),
                        "the refusal should name the field"));
    }

    @Test
    @DisplayName("a payload without a required member is refused")
    void refusesMissingMember() {
        var read = DecisionEnvelopeReader.read("""
                {"title":"Which lane","header":"The lane of the plan","description":"The work is bounded",
                 "evidence":[],"parts":[]}""");

        assertAll("A missing member refuses the payload",
                () -> assertTrue(read.envelope().isEmpty(), "the payload should be refused"),
                () -> assertEquals(DecisionEnvelopeReader.INVALID_LINK_ARGS, read.code().orElseThrow(),
                        "the payload should be refused invalid_link_args"));
    }

    @Test
    @DisplayName("a payload that repeats a member is refused")
    void refusesARepeatedMember() {
        var read = DecisionEnvelopeReader.read(envelope(",\"title\":\"Which lane again\""));

        assertTrue(read.envelope().isEmpty(), "a repeated member should refuse the payload");
    }

    @Test
    @DisplayName("evidence that is no pm:// URI is refused")
    void refusesEvidenceOutsideTheScope() {
        var read = DecisionEnvelopeReader.read("""
                {"title":"Which lane","header":"The lane of the plan","description":"The work is bounded",
                 "evidence":["https://example.org"],"reversibility":"reversible","parts":[%s]}"""
                .formatted(PART));

        assertTrue(read.envelope().isEmpty(), "evidence outside pm:// should refuse the payload");
    }

    @Test
    @DisplayName("content after the object is refused")
    void refusesTrailingContent() {
        var read = DecisionEnvelopeReader.read(envelope("") + "{\"blocks\":\"plan\"}");

        assertTrue(read.envelope().isEmpty(), "content after the object should refuse the payload");
    }

    @Test
    @DisplayName("a revisits that is no decision id is refused")
    void refusesARevisitsOutsideItsForm() {
        var read = DecisionEnvelopeReader.read(envelope(",\"revisits\":\"D-1\""));

        assertTrue(read.envelope().isEmpty(), "a revisits outside its form should refuse the payload");
    }

    @Test
    @DisplayName("a part carrying a server-owned member is refused")
    void refusesServerOwnedPartMember() {
        var read = DecisionEnvelopeReader.read("""
                {"title":"Which lane","header":"The lane of the plan","description":"The work is bounded",
                 "evidence":[],"reversibility":"reversible","parts":[
                 {"part_key":"lane","question_text":"Which planning lane does this take?","decision_kind":"approach",
                  "answer_type":"one",
                  "options":[{"branch_key":"light","label":"Light"}],"own_words":false,"note":false,
                  "delegation":false,"blocks":"plan"}]}""");

        assertAll("A server-owned member of a part refuses the payload",
                () -> assertTrue(read.envelope().isEmpty(), "the payload should be refused"),
                () -> assertEquals(DecisionEnvelopeReader.INVALID_LINK_ARGS, read.code().orElseThrow(),
                        "the payload should be refused invalid_link_args"));
    }

    @Test
    @DisplayName("a title of the wrong type or length is refused")
    void refusesATitleOutsideItsShape() {
        var shortTitle = DecisionEnvelopeReader.read("""
                {"title":"ab","header":"The lane of the plan","description":"The work is bounded",
                 "evidence":[],"reversibility":"reversible","parts":[
                 {"part_key":"lane","question_text":"Which planning lane does this take?","decision_kind":"approach",
                  "answer_type":"one",
                  "options":[{"branch_key":"light","label":"Light"}],"own_words":false,"note":false,
                  "delegation":false}]}""");
        var objectTitle = DecisionEnvelopeReader.read("""
                {"title":{"x":1},"header":"The lane of the plan","description":"The work is bounded",
                 "evidence":[],"reversibility":"reversible","parts":[
                 {"part_key":"lane","question_text":"Which planning lane does this take?","decision_kind":"approach",
                  "answer_type":"one",
                  "options":[{"branch_key":"light","label":"Light"}],"own_words":false,"note":false,
                  "delegation":false}]}""");

        assertAll("A title outside its shape refuses the payload",
                () -> assertTrue(shortTitle.envelope().isEmpty(), "a short title should be refused"),
                () -> assertTrue(objectTitle.envelope().isEmpty(), "an object title should be refused"));
    }

    @Test
    @DisplayName("a seventh part is refused before the whole array is parsed")
    void refusesMoreThanSixPartsBeforeReadingTheSeventh() {
        var read = DecisionEnvelopeReader.read("""
                {"title":"Which lane","header":"The lane of the plan","description":"The work is bounded",
                 "evidence":[],"reversibility":"reversible",
                 "parts":[%s,%s,%s,%s,%s,%s,{"unterminated":
                """.formatted(PART, PART, PART, PART, PART, PART));

        assertAll("The parts bound stops the read at the seventh part",
                () -> assertTrue(read.envelope().isEmpty(), "the envelope should be refused"),
                () -> assertEquals(DecisionEnvelopeReader.INVALID_LINK_ARGS, read.code().orElseThrow(),
                        "the envelope should be refused invalid_link_args"),
                () -> assertTrue(read.detail().orElseThrow().contains("at most 6 parts"),
                        "the refusal names the parts bound"));
    }

    @Test
    @DisplayName("a part that is no question envelope is refused")
    void refusesABadPart() {
        var read = DecisionEnvelopeReader.read("""
                {"title":"Which lane","header":"The lane of the plan","description":"The work is bounded",
                 "evidence":[],"reversibility":"reversible",
                 "parts":[{"question_text":"A question here","answer_type":"one","options":[],
                 "own_words":false,"note":false,"delegation":false}]}""");

        assertTrue(read.envelope().isEmpty(), "a part outside the schema should refuse the envelope");
    }
}
