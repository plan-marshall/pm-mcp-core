/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.verify;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.planmarshall.core.spi.FreeParam;
import de.planmarshall.core.spi.PrimitiveRegistry;
import de.planmarshall.workflow.ast.WorkflowDefinition;

/**
 * The verifier's rules for a {@code secret} parameter (Workflow DSL, Verification Rules 1 and 12): the link declares
 * {@code secret} exactly where the parameter record marks the component a secret, a link a model follows carries
 * none, and a secret never fills a slot.
 */
// Every datum in this class is a contract: inline DSL sources, primitive ids, rule names and refusal messages.
@DisplayName("The verifier's rules for a secret parameter")
class SecretParameterRulesTest {

    private static final String ENTER = "test.enter";

    private static final String DONE_TERMINAL = """

            state verify.done terminal done success
            """;

    private final WorkflowValidator validator = new WorkflowValidator(
            new PrimitiveRegistry(List.of(
                    new TestPrimitives.Fixed<>(ENTER, EnterParams.class, TestPrimitives.ChooseOutcome.class),
                    new TestPrimitives.Fixed<>(TestPrimitives.CHOOSE, TestPrimitives.ChooseParams.class,
                            TestPrimitives.ChooseOutcome.class))),
            List.of("verify.entry"),
            TestPrimitives.entityKinds(),
            QuestionClassRegistry.defaults(),
            SchemaRegistry.defaults(),
            TestPrimitives.catalog());

    /**
     * The parameter record of {@code test.enter}.
     *
     * @param token the secret the operator enters
     */
    record EnterParams(@FreeParam(minLength = 8, maxLength = 64, secret = true) String token) {
    }

    private List<Violation> violations(WorkflowDefinition definition) {
        return validator.verify(definition).violations();
    }

    private static WorkflowDefinition enterUnit(String params) {
        return VerifyFixtures.parseSource("inline.pmwf", VerifyFixtures.inlineUnit("inline", "workspace", """
                state verify.entry
                    link submit enter [submit] (%s)
                        do test.enter
                            chosen -> verify.done
                            declined -> verify.entry
                """.formatted(params) + DONE_TERMINAL));
    }

    @Test
    @DisplayName("an operator link with the secret its parameter record marks verifies clean")
    void secretOnAnOperatorLinkIsClean() {
        assertEquals(List.of(), violations(enterUnit("token: secret[8..64]")),
                "a secret on an operator link is clean");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "token: text[8..64];as a text, but the parameter record declares a secret",
            "token: int[8..64];but the parameter record declares a secret",
            "token: secret[1..64];but the parameter record declares 8..64",
            "token: secret;but the parameter record declares 8..64"
    })
    @DisplayName("a link that does not declare the secret of its record as the record does breaks rule 1")
    void secretMustMatchTheRecord(String params, String fragment) {
        var found = violations(enterUnit(params));

        assertEquals(List.of(VerificationRule.PARAMETER_EQUIVALENCE), found.stream().map(Violation::rule).toList(),
                "the one violation is of parameter equivalence");
        assertTrue(found.getFirst().message().contains(fragment), "the violation names the difference");
    }

    @Test
    @DisplayName("a link that declares a secret where the record declares a text breaks rule 1")
    void textOfTheRecordIsNoSecret() {
        var definition = VerifyFixtures.parseSource("inline.pmwf", VerifyFixtures.inlineUnit("inline", "workspace", """
                state verify.entry
                    link submit choose [submit] (note: secret[1..80], comment: text)
                        do test.choose
                            chosen -> verify.done
                            declined -> verify.entry
                """ + DONE_TERMINAL));

        var found = violations(definition);

        assertEquals(List.of(VerificationRule.PARAMETER_EQUIVALENCE), found.stream().map(Violation::rule).toList(),
                "the one violation is of parameter equivalence");
        assertTrue(found.getFirst().message().contains("as a secret, but the parameter record declares a text"),
                "the violation names the two types");
    }

    @Test
    @DisplayName("a secret on a link of a worker unit, which a model follows, is refused under rule 12")
    void secretOnAModelsLinkIsRefused() {
        var worker = VerifyFixtures.parseSource("worker.pmwf", """
                ---
                name: worker-task
                description: The task protocol unit, written with a secret link for the verifier tests.
                type: task
                icon: workflow.default
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                exit: done
                ---
                workflow worker-task version 1 format 1
                scope entity
                start verify.entry

                state verify.entry
                    link submit enter [submit] (token: secret[8..64])
                        do test.enter
                            chosen -> verify.done
                            declined -> verify.entry

                state verify.done terminal done success
                """);

        var messages = violations(worker).stream()
                .filter(violation -> violation.rule() == VerificationRule.LINK_COMPATIBILITY)
                .map(Violation::message).toList();

        assertEquals(List.of("the link 'enter' declares the secret parameter 'token', but a model follows the links "
                        + "of the unit 'worker-task'; a secret is entered by the operator only"), messages,
                "the secret on a model's link is refused");
    }

    @Test
    @DisplayName("a fills clause that takes a secret parameter is refused under rule 12: no slot keeps a secret")
    void secretNeverFillsASlot() {
        var definition = VerifyFixtures.parseSource("plan.pmwf", """
                ---
                name: plan
                description: A unit that fills a slot from a secret, written for the verifier tests.
                type: workflow
                icon: workflow.default
                slot: commit_message
                slot_type: commit_message[1..2000]
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow plan version 1 format 1
                scope plan
                start verify.entry

                state verify.entry
                    fills slot.commit_message from token
                    link submit enter [submit] (token: secret[8..64])
                        do test.enter
                            chosen -> verify.done
                            declined -> verify.entry

                state verify.done terminal done success
                """);

        var messages = violations(definition).stream()
                .filter(violation -> violation.rule() == VerificationRule.LINK_COMPATIBILITY)
                .map(Violation::message).toList();

        assertEquals(List.of("the fills clause of 'verify.entry' takes the secret parameter 'token' of the link "
                + "'enter'; a secret is never kept in a slot"), messages, "the fill from a secret is refused");
    }
}
