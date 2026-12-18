/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.decision;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.QuestionRecord.Reversibility;
import de.planmarshall.workflow.decision.DecisionConfirmation.Act;
import de.planmarshall.workflow.decision.DecisionConfirmation.AnsweredPart;

/**
 * The confirmation before a decision is recorded (State Catalogue § {@code decision.confirm}). The state ids, the act
 * names and the reversibility values are the contract of the catalogue; the other values are generated.
 */
@EnableGeneratorController
@DisplayName("Decision confirmation")
class DecisionConfirmationTest {

    @ParameterizedTest(name = "[{index}] {0} with {1} parts requires confirmation: {2}")
    @CsvSource({"REVERSIBLE,1,false", "REVERSIBLE,2,true", "COSTLY,1,true", "IRREVERSIBLE,2,true"})
    @DisplayName("confirmation is required for several parts or a non-reversible decision")
    void requiresConfirmationWhen(Reversibility reversibility, int partCount, boolean required) {
        assertEquals(required, DecisionConfirmation.requiresConfirmation(reversibility, partCount),
                "the confirmation rule matches the decision shape");
    }

    @Test
    @DisplayName("a single reversible part is recorded without confirmation")
    void singleReversibleRecordsDirectly() {
        var single = DecisionConfirmation.stateAfterAnswer(Reversibility.REVERSIBLE, 1);
        var costly = DecisionConfirmation.stateAfterAnswer(Reversibility.COSTLY, 1);
        var multi = DecisionConfirmation.stateAfterAnswer(Reversibility.REVERSIBLE, 2);

        assertAll("Only a single reversible part skips confirmation",
                () -> assertEquals("decision.record", single, "a single reversible part records directly"),
                () -> assertEquals("decision.confirm", costly, "a costly decision is confirmed"),
                () -> assertEquals("decision.confirm", multi, "several parts need confirmation"));
    }

    @Test
    @DisplayName("the confirmation shows the whole answer part by part with its consequences")
    void showsTheComposedAnswer() {
        var first = new AnsweredPart(Generators.letterStrings(10, 30).next(),
                Generators.letterStrings(3, 10).next(),
                List.of(Generators.letterStrings(5, 20).next()));
        var second = new AnsweredPart(Generators.letterStrings(10, 30).next(),
                Generators.letterStrings(3, 10).next(),
                List.of(Generators.letterStrings(5, 20).next(), Generators.letterStrings(5, 20).next()));

        var confirmation = DecisionConfirmation.show(List.of(first, second));

        assertAll("The confirmation composes every part",
                () -> assertEquals(2, confirmation.parts().size(), "both parts are shown"),
                () -> assertEquals(first, confirmation.parts().getFirst(), "the first part stays in order"),
                () -> assertEquals(second, confirmation.parts().get(1), "the second part stays in order"));
    }

    @Test
    @DisplayName("a confirmation with no part is refused")
    void refusesEmptyParts() {
        assertThrows(IllegalArgumentException.class, () -> DecisionConfirmation.show(List.of()),
                "a confirmation without parts is refused");
    }

    @Test
    @DisplayName("confirm records the answer and back returns to it unrecorded")
    void confirmAndBack() {
        var confirm = DecisionConfirmation.act(Act.CONFIRM);
        var back = DecisionConfirmation.act(Act.BACK);

        assertAll("Confirm records and back leaves the answer unrecorded",
                () -> assertEquals("decision.record", confirm.stateId(), "confirm enters the record state"),
                () -> assertTrue(confirm.answerRecorded(), "confirm records the answer"),
                () -> assertEquals("decision.answer", back.stateId(), "back returns to the answer"),
                () -> assertFalse(back.answerRecorded(), "back leaves the answer unrecorded"));
    }
}
