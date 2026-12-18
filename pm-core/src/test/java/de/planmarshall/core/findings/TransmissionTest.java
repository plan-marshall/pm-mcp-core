/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.findings;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The provider-neutral transmission outcome a responder answers with (PM-IMPL-1).
 */
@EnableGeneratorController
@DisplayName("Transmission")
class TransmissionTest {

    private static TransmitReason generatedReason() {
        return Generators.enumValues(TransmitReason.class).next();
    }

    @Nested
    @DisplayName("invariant")
    class Invariant {

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = TransmitOutcome.class, names = {"SENT", "PENDING"})
        @DisplayName("a pending or sent transmission with a reason is refused")
        void reasonOnSentOrPendingOutcomeIsRefused(TransmitOutcome outcome) {
            var reason = generatedReason();

            var refusal = assertThrows(IllegalArgumentException.class, () -> new Transmission(outcome, reason),
                    "a reason on a sent or pending outcome is refused");

            assertEquals("transmit_reason must be null when transmit_outcome is pending or sent", refusal.getMessage(),
                    "the refusal names the rule");
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = TransmitOutcome.class, names = {"NOT_SENT", "SENT_UNRESOLVED", "SKIPPED_NO_ADDRESS",
                "PARTIAL"})
        @DisplayName("a transmission that did not fully succeed without a reason is refused")
        void reasonMissingOnUnsuccessfulOutcomeIsRefused(TransmitOutcome outcome) {
            var refusal = assertThrows(IllegalArgumentException.class, () -> new Transmission(outcome, null),
                    "a refusal without a reason is refused");

            assertEquals("transmit_reason must be set when transmit_outcome is neither pending nor sent",
                    refusal.getMessage(), "the refusal names the rule");
        }

        @Test
        @DisplayName("a null outcome is refused with or without a reason")
        void nullOutcomeIsRefused() {
            var reason = generatedReason();

            assertAll("the null outcome",
                    () -> assertThrows(NullPointerException.class, () -> new Transmission(null, null),
                            "a null outcome without a reason is refused"),
                    () -> assertThrows(NullPointerException.class, () -> new Transmission(null, reason),
                            "a null outcome with a reason is refused"));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(TransmitOutcome.class)
        @DisplayName("every outcome with its legal reason is accepted")
        void legalReasonPerOutcomeIsAccepted(TransmitOutcome outcome) {
            var reason = outcome == TransmitOutcome.SENT || outcome == TransmitOutcome.PENDING ? null
                    : generatedReason();

            var transmission = new Transmission(outcome, reason);

            assertAll("the accepted transmission",
                    () -> assertEquals(outcome, transmission.outcome(), "the transmission keeps its outcome"),
                    () -> assertEquals(reason, transmission.reason(), "the transmission keeps its reason"));
        }
    }
}
