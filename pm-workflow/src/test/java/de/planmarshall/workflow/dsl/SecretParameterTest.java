/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.dsl;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.workflow.ast.UnitOrigin;

/**
 * The scalar type {@code secret} of a free parameter in the parser and the printer (Workflow DSL, Grammar,
 * {@code scalar_type}): with and without the length range of {@code text}, printed back as it was read, and never the
 * element of a list.
 */
// Every literal here is the contract: the DSL text of a unit and the type names of its grammar.
@DisplayName("The parameter type secret")
class SecretParameterTest {

    private static final String UNIT = """
            ---
            name: Secret unit
            description: A unit with secret parameters, written for the parser tests.
            type: system
            icon: workflow.default
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            ---
            workflow demo.secret version 1 format 1
            scope workspace
            start demo.begin

            state demo.begin
                link submit enter [submit] (%s)
                    do demo.enter
                        done -> demo.begin
            """;

    private static ParseResult parse(String params) {
        return WorkflowParser.parse("secret.pmwf", UNIT.formatted(params), UnitOrigin.DEFAULT);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"token: secret[8..64]", "token: secret", "token: secret[8..64]?",
            "name: text[1..80], token: secret[1..4096], pin: secret?"})
    @DisplayName("a unit with a secret parameter is parsed and printed back identically")
    void parsedAndPrintedBack(String params) {
        var source = UNIT.formatted(params);

        var parsed = assertInstanceOf(ParseResult.Parsed.class, parse(params), "the unit follows the grammar");

        var printed = WorkflowPrinter.print(parsed.definition());
        assertAll(
                () -> assertEquals(source, printed, "the unit is printed as it was read"),
                () -> assertTrue(printed.contains("(" + params + ")"), "the printed link keeps its parameters"));
    }

    @Test
    @DisplayName("list<secret> is refused, naming that a secret is never the element of a list")
    void listOfSecretsIsRefused() {
        var refused = assertInstanceOf(ParseResult.Refused.class, parse("tokens: list<secret>"),
                "a list of secrets follows no grammar");

        assertAll(
                () -> assertEquals(RefusalRule.STRUCTURE, refused.diagnostic().rule(),
                        "the refusal is one of the structure"),
                () -> assertTrue(refused.diagnostic().message().contains("list<secret>"),
                        "the refusal names the list of secrets"));
    }

    @Test
    @DisplayName("a secret with one bound, like a text with one, is refused")
    void singleBoundIsRefused() {
        assertInstanceOf(ParseResult.Refused.class, parse("token: secret[8..]"),
                "a secret range needs both bounds");
    }
}
