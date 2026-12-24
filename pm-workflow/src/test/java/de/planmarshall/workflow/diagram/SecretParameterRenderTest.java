/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.diagram;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.dsl.ParseResult;
import de.planmarshall.workflow.dsl.WorkflowParser;

/**
 * The {@code free} column of the rendered link table for a {@code secret} parameter (Hypermedia Format, Free Parameter
 * Descriptor Grammar): the type is rendered by its name with its range, so a client knows what it must not repeat.
 */
// Every literal here is the contract: the DSL text of a unit and the descriptor the free column shows.
@DisplayName("The free column of a secret parameter")
class SecretParameterRenderTest {

    private static final String UNIT = """
            ---
            name: Secret unit
            description: A unit with secret parameters, written for the renderer tests.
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
                link submit enter [submit] (name: text[1..80], token: secret[8..64], pin: secret?)
                    do demo.enter
                        done -> demo.begin
            """;

    @Test
    @DisplayName("a secret parameter is rendered as secret with its range, beside a text")
    void rendersTheSecretType() {
        var parsed = assertInstanceOf(ParseResult.Parsed.class,
                WorkflowParser.parse("secret.pmwf", UNIT, UnitOrigin.DEFAULT), "the unit follows the grammar");

        var rendered = AsciiDocTableRenderer.render(parsed.definition());

        assertAll(
                () -> assertTrue(rendered.contains("token: secret[8..64]"), "the range of the secret is rendered"),
                () -> assertTrue(rendered.contains("pin: secret?"), "an optional secret is rendered"),
                () -> assertTrue(rendered.contains("name: text[1..80]"), "the text beside it stays a text"));
    }
}
