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

import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;

/**
 * A decision is addressed by the {@code question_id} of its first question, qualified by its scope (Model Work
 * Specification, The Decision Structure): {@code <scope_id>/<question_id>}. The address is no new identifier kind, and
 * its one text form is the contract.
 */
@EnableGeneratorController
@DisplayName("Decision address")
class DecisionAddressTest {

    @Test
    @DisplayName("the address is written and read as <scope_id>/<question_id>")
    void textForm() {
        var address = new DecisionAddress("fix-relay", "Q-007");

        assertAll("The address keeps its one text form",
                () -> assertEquals("fix-relay/Q-007", address.toString(),
                        "the address should be written scope and question"),
                () -> assertEquals(address, DecisionAddress.parse(address.toString()),
                        "the address should read back from its text"));
    }

    @Test
    @DisplayName("a part of a decision resolves the decision its set names")
    void ofPart() {
        assertEquals(Optional.of(new DecisionAddress("workspace", "Q-001")),
                DecisionAddress.ofPart("workspace", Optional.of("Q-001")),
                "the part should resolve the decision of its set");
    }

    @Test
    @DisplayName("a part without a set resolves no decision")
    void ofPartWithoutSet() {
        assertTrue(DecisionAddress.ofPart("workspace", Optional.empty()).isEmpty(),
                "a part without a set should resolve no decision");
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {"fix-relay", "fix-relay/", "/Q-007", "fix relay/Q-007", "fix-relay/Q-7",
            "fix-relay/question-7"})
    @DisplayName("a text that is no decision address is refused")
    void refusedText(String text) {
        assertThrows(IllegalArgumentException.class, () -> DecisionAddress.parse(text),
                "a text that is no address should be refused");
    }

    @Test
    @DisplayName("an empty scope id is refused at construction")
    void emptyScopeId() {
        assertThrows(IllegalArgumentException.class, () -> new DecisionAddress("", "Q-007"),
                "an empty scope id should be refused");
    }
}
