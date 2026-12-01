/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.role.qualification;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The closing reason of an item task (Model Work § Grading, An Item without an Answer; PM-WATCH-DISP-77): a reason of the
 * model scores the item {@code 0}, a reason of the runtime leaves it ungraded, and every reason round-trips through its
 * record name.
 */
@DisplayName("Closing reason")
class ClosingReasonTest {

    @ParameterizedTest
    @EnumSource(value = ClosingReason.class, names = {"ASKED", "INFEASIBLE", "ATTEMPTS_SPENT", "INPUT_TOO_LARGE"})
    @DisplayName("a reason of the model is the configuration's own failure")
    void modelReasons(ClosingReason reason) {
        assertTrue(reason.modelReason(), "a model reason scores the item");
    }

    @ParameterizedTest
    @EnumSource(value = ClosingReason.class, names = {"ROLE_UNAVAILABLE", "WITHDRAWN"})
    @DisplayName("a reason of the runtime measured nothing about the configuration")
    void runtimeReasons(ClosingReason reason) {
        assertFalse(reason.modelReason(), "a runtime reason leaves the item ungraded");
    }

    @ParameterizedTest
    @EnumSource(ClosingReason.class)
    @DisplayName("every reason round-trips through the name a record carries")
    void wireNames(ClosingReason reason) {
        assertAll(
                () -> assertEquals(reason, ClosingReason.fromWireName(reason.wireName()).orElseThrow(),
                        "the record name names its reason"),
                () -> assertTrue(ClosingReason.fromWireName("no-such-reason").isEmpty(),
                        "an unknown name names no reason"));
    }

    @Test
    @DisplayName("the record names are the wire names of the task protocol")
    void recordNames() {
        assertAll(
                () -> assertEquals("asked", ClosingReason.ASKED.wireName(), "the asked close keeps its name"),
                () -> assertEquals("infeasible", ClosingReason.INFEASIBLE.wireName(), "infeasible stays infeasible"),
                () -> assertEquals("attempts_spent", ClosingReason.ATTEMPTS_SPENT.wireName(),
                        "a spent re-offer keeps its name"),
                () -> assertEquals("input_too_large", ClosingReason.INPUT_TOO_LARGE.wireName(),
                        "an oversized input keeps its name"),
                () -> assertEquals("role_unavailable", ClosingReason.ROLE_UNAVAILABLE.wireName(),
                        "an unavailable role keeps its name"),
                () -> assertEquals("withdrawn", ClosingReason.WITHDRAWN.wireName(), "a withdrawal keeps its name"));
    }
}
