/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.finalize.ThreatModelFacts.Facts;
import de.planmarshall.workflow.finalize.ThreatModelFacts.Kind;
import de.planmarshall.workflow.finalize.ThreatModelFacts.ThreatModel;

/**
 * The threat-model facts of the security audit task (Phase Workflows § Security Audit Calibration, item 4): a present
 * content is handed over as given, an absent file states {@code threat_model: absent}, an unreadable file is named
 * unreadable and an oversized content is refused, never rendered as absent.
 */
// The fact name, state words and size bound are contract literals of these tests.
@EnableGeneratorController
@DisplayName("Threat model facts")
class ThreatModelFactsTest {

    @Nested
    @DisplayName("Present, absent and unreadable")
    class States {

        @Test
        @DisplayName("a present content is handed to the task as given")
        void presentContentIsHandedAsGiven() {
            var content = "= Threat model\n\n" + Generators.strings(5, 40).next();

            var facts = ThreatModelFacts.from(new ThreatModel.Present(content));

            assertAll(
                    () -> assertEquals(Kind.PRESENT, facts.kind(), "a present file has the present state"),
                    () -> assertEquals(content, facts.content(), "the content is handed over verbatim"),
                    () -> assertNull(facts.reason(), "a present content carries no reason"),
                    () -> assertEquals(content, facts.asFacts().get(ThreatModelFacts.FACT_NAME),
                            "the fact value is the content as given"),
                    () -> assertEquals(Kind.PRESENT.wireName(),
                            facts.asFacts().get(ThreatModelFacts.STATE_FACT_NAME),
                            "the state fact names the present state"));
        }

        @Test
        @DisplayName("the state fact distinguishes a present content that spells a state word")
        void presentContentMatchingStateWordKeepsItsState() {
            var facts = ThreatModelFacts.from(new ThreatModel.Present("absent"));

            assertAll(
                    () -> assertEquals("absent", facts.asFacts().get(ThreatModelFacts.FACT_NAME),
                            "the content is handed over verbatim"),
                    () -> assertEquals("present", facts.asFacts().get(ThreatModelFacts.STATE_FACT_NAME),
                            "the state fact still names present"));
        }

        @Test
        @DisplayName("an absent file states threat_model: absent")
        void absentFileStatesAbsent() {
            var facts = ThreatModelFacts.from(new ThreatModel.Absent());

            assertAll(
                    () -> assertEquals(Kind.ABSENT, facts.kind(), "an absent file has the absent state"),
                    () -> assertEquals("absent", facts.asFacts().get(ThreatModelFacts.FACT_NAME),
                            "the fact states threat_model: absent"),
                    () -> assertEquals(Kind.ABSENT.wireName(),
                            facts.asFacts().get(ThreatModelFacts.STATE_FACT_NAME),
                            "the state fact names absent"),
                    () -> assertNull(facts.content(), "an absent file carries no content"),
                    () -> assertNull(facts.reason(), "an absent file carries no reason"));
        }

        @Test
        @DisplayName("an unreadable file is named unreadable and never rendered as absent")
        void unreadableFileIsNamedUnreadable() {
            var reason = Generators.strings(5, 30).next();

            var facts = ThreatModelFacts.from(new ThreatModel.Unreadable(reason));

            assertAll(
                    () -> assertEquals(Kind.UNREADABLE, facts.kind(), "an unreadable file has the unreadable state"),
                    () -> assertTrue(facts.value().startsWith("unreadable"),
                            "the fact value is named unreadable"),
                    () -> assertTrue(facts.value().contains(reason), "the fact names the read failure"),
                    () -> assertNotEquals("absent", facts.value(), "an unreadable file is never absent"),
                    () -> assertNull(facts.content(), "an unreadable file hands over no content"),
                    () -> assertEquals(facts.value(), facts.asFacts().get(ThreatModelFacts.FACT_NAME),
                            "the fact carries the unreadable value"),
                    () -> assertEquals(Kind.UNREADABLE.wireName(),
                            facts.asFacts().get(ThreatModelFacts.STATE_FACT_NAME),
                            "the state fact names unreadable"));
        }
    }

    @Nested
    @DisplayName("The size bound")
    class SizeBound {

        @Test
        @DisplayName("a content at the byte bound is still present")
        void contentAtTheBoundIsPresent() {
            var content = "a".repeat(ThreatModelFacts.MAX_CONTENT_BYTES);

            var facts = ThreatModelFacts.from(new ThreatModel.Present(content));

            assertAll(
                    () -> assertEquals(Kind.PRESENT, facts.kind(), "the bound itself is admitted"),
                    () -> assertEquals(content, facts.content(), "the content at the bound is given unchanged"));
        }

        @Test
        @DisplayName("a content above the byte bound is oversized and not handed over")
        void contentAboveTheBoundIsOversized() {
            var content = "a".repeat(ThreatModelFacts.MAX_CONTENT_BYTES + 1);

            var facts = ThreatModelFacts.from(new ThreatModel.Present(content));

            assertAll(
                    () -> assertEquals(Kind.OVERSIZED, facts.kind(), "one byte above the bound is oversized"),
                    () -> assertNull(facts.content(), "an oversized content is not handed over"),
                    () -> assertTrue(facts.value().startsWith("oversized"),
                            "the fact value is named oversized"),
                    () -> assertTrue(facts.reason().contains(Integer.toString(content.length())),
                            "the fact names the measured size"),
                    () -> assertFalse(facts.value().startsWith("absent"), "oversized is never rendered absent"),
                    () -> assertEquals(Kind.OVERSIZED.wireName(),
                            facts.asFacts().get(ThreatModelFacts.STATE_FACT_NAME),
                            "the state fact names oversized"));
        }

        @Test
        @DisplayName("the bound counts UTF-8 bytes rather than characters")
        void boundCountsUtf8Bytes() {
            var half = ThreatModelFacts.MAX_CONTENT_BYTES / 2;
            var content = "ä".repeat(half + 1);
            assertEquals(ThreatModelFacts.MAX_CONTENT_BYTES + 2, content.getBytes(StandardCharsets.UTF_8).length,
                    "the boundary text carries two bytes per character");

            var facts = ThreatModelFacts.from(new ThreatModel.Present(content));

            assertEquals(Kind.OVERSIZED, facts.kind(), "a multi-byte content above the bytes is oversized");
        }
    }

    @Nested
    @DisplayName("Input validation")
    class Validation {

        @Test
        @DisplayName("a null threat model and a present file without content are refused")
        void nullInputsAreRefused() {
            assertAll(
                    () -> assertThrows(NullPointerException.class, () -> ThreatModelFacts.from(null),
                            "a null threat model is refused"),
                    () -> assertThrows(NullPointerException.class, () -> new ThreatModel.Present(null),
                            "a present model without content is refused"),
                    () -> assertThrows(NullPointerException.class, () -> new ThreatModel.Unreadable(null),
                            "an unreadable model without a reason is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new ThreatModel.Unreadable(" "), "a blank unreadable reason is refused"));
        }

        @Test
        @DisplayName("the facts record refuses states that contradict their kind")
        void factsRefuseContradictingStates() {
            assertAll(
                    () -> assertThrows(NullPointerException.class, () -> new Facts(null, null, null),
                            "facts without a kind are refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Facts(Kind.PRESENT, null, null),
                            "a present fact without content is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Facts(Kind.PRESENT, "content", "reason"),
                            "a present fact with a reason is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Facts(Kind.UNREADABLE, null, null),
                            "an unreadable fact without a reason is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Facts(Kind.OVERSIZED, "content", "reason"),
                            "an oversized fact with content is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Facts(Kind.ABSENT, "content", null),
                            "an absent fact with content is refused"));
        }

        @Test
        @DisplayName("a directly constructed present fact enforces the content byte bound")
        void presentFactEnforcesTheByteBound() {
            var oversized = "a".repeat(ThreatModelFacts.MAX_CONTENT_BYTES + 1);
            var atBound = "a".repeat(ThreatModelFacts.MAX_CONTENT_BYTES);

            assertThrows(IllegalArgumentException.class, () -> new Facts(Kind.PRESENT, oversized, null),
                    "a present fact above the byte bound is refused");
            assertEquals(atBound, new Facts(Kind.PRESENT, atBound, null).content(),
                    "a present fact at the byte bound is admitted");
        }
    }
}
