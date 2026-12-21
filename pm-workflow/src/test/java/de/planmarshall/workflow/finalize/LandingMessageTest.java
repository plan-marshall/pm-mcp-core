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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.finalize.LandingMessage.DiffSummary;
import de.planmarshall.workflow.finalize.LandingMessage.Refused;
import de.planmarshall.workflow.finalize.LandingMessage.Written;

/**
 * The landing message's facts and submission (State Catalogue § {@code finalize.land-message}): the diff summary from
 * the merge base and the recorded title kept verbatim, the refusal of a non-Conventional-Commit or
 * {@code Co-Authored-By:}-carrying message with {@code invalid_link_args}, and the slot filled only by a valid one.
 */
@EnableGeneratorController
@DisplayName("Landing message")
class LandingMessageTest {

    private static String word() {
        return Generators.letterStrings(3, 8).next();
    }

    private static DiffSummary summary() {
        return new DiffSummary(Generators.integers(0, 200).next(),
                Generators.booleans().next() ? word() : null, Set.of("feat", word() + "-" + word()));
    }

    @Nested
    @DisplayName("the task facts")
    class Facts {

        @Test
        @DisplayName("the facts carry the diff summary and the recorded title verbatim")
        void factsCarrySummaryAndTitleVerbatim() {
            var change = summary();
            var recordedTitle = word() + "  " + word();
            var facts = LandingMessage.facts(change, recordedTitle);

            assertAll("Task facts",
                    () -> assertSame(change, facts.diffSummary(), "the diff summary enters as the value handed over"),
                    () -> assertEquals(recordedTitle, facts.prTitle(),
                            "the recorded title is kept verbatim without trimming"));
        }

        @Test
        @DisplayName("an absent recorded title stays null and a negative count is refused")
        void absentTitleAndNegativeCount() {
            var facts = LandingMessage.facts(summary(), null);

            assertAll("Facts validation",
                    () -> assertNull(facts.prTitle(), "an absent recorded title stays null"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new DiffSummary(-1, null, Set.of()),
                            "a negative changed file count is refused"));
        }
    }

    @Nested
    @DisplayName("the submission and its slot")
    class SubmissionRules {

        @Test
        @DisplayName("a non-Conventional-Commit message is refused invalid_link_args with an empty slot")
        void nonConventionalCommitRefused() {
            var message = word() + " " + word();

            var result = LandingMessage.submit(message);

            var refused = assertInstanceOf(Refused.class, result, "a non-Conventional-Commit is refused");
            assertAll("Non-Conventional-Commit refusal",
                    () -> assertEquals("invalid_link_args", refused.code(),
                            "the refusal code is invalid_link_args"),
                    () -> assertEquals("input.commit-message", refused.detail(),
                            "the detail names the validator rule"),
                    () -> assertFalse(result instanceof Written, "a refused submission fills no slot"));
        }

        @Test
        @DisplayName("a message carrying Co-Authored-By is refused")
        void coAuthoredByRefused() {
            var subject = "feat(finalize): " + word();
            var message = subject + "\n\nCo-Authored-By: someone <someone@example.invalid>";

            var result = LandingMessage.submit(message);
            var positiveControl = LandingMessage.submit(subject);

            var refused = assertInstanceOf(Refused.class, result, "a Co-Authored-By line is refused");
            assertAll("Co-Authored-By refusal",
                    () -> assertEquals("invalid_link_args", refused.code(),
                            "the refusal code is invalid_link_args"),
                    () -> assertEquals("input.commit-message", refused.detail(),
                            "the Conventional Commit rule refused the trailer"),
                    () -> assertInstanceOf(Written.class, positiveControl,
                            "the same subject without the trailer is accepted"));
        }

        @Test
        @DisplayName("a valid message equal to the recorded title is kept verbatim and fills the slot")
        void validTitleKeptVerbatim() {
            var recordedTitle = "feat(finalize): " + word();
            var facts = LandingMessage.facts(summary(), recordedTitle);

            var result = LandingMessage.submit(facts.prTitle());

            var written = assertInstanceOf(Written.class, result, "the valid recorded title is accepted");
            assertAll("Verbatim title",
                    () -> assertEquals("landing_message", written.slot(), "the landing_message slot is filled"),
                    () -> assertEquals(recordedTitle, written.message(),
                            "the message is kept verbatim from the recorded title"),
                    () -> assertEquals(recordedTitle, facts.prTitle(), "the recorded title stays verbatim"));
        }

        @Test
        @DisplayName("a message whose length leaves the commit_message bound is refused")
        void lengthBoundsEnforced() {
            var tooLong = "feat: " + "a".repeat(LandingMessage.MAX_LENGTH - 5);
            var atBound = "feat: " + "a".repeat(LandingMessage.MAX_LENGTH - 6);

            var refused = LandingMessage.submit(tooLong);
            var accepted = LandingMessage.submit(atBound);

            assertAll("Length bounds",
                    () -> assertInstanceOf(Refused.class, refused, "a message above the bound is refused"),
                    () -> assertEquals("input.too-long", ((Refused) refused).detail(),
                            "the refusal names the too-long rule"),
                    () -> assertInstanceOf(Written.class, accepted, "a message at the bound is accepted"));
        }

        @Test
        @DisplayName("a null or blank message is refused")
        void nullAndBlankRefused() {
            var absent = LandingMessage.submit(null);
            var blank = LandingMessage.submit("   ");

            assertAll("Absent message",
                    () -> assertInstanceOf(Refused.class, absent, "a null message is refused"),
                    () -> assertEquals("input.missing", ((Refused) absent).detail(),
                            "a null message names the missing rule"),
                    () -> assertFalse(blank instanceof Written, "a blank message fills no slot"),
                    () -> assertEquals("invalid_link_args", ((Refused) blank).code(),
                            "a blank message refuses invalid_link_args"));
        }
    }
}
