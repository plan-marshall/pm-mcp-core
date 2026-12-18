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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.dsl.ParseResult;
import de.planmarshall.workflow.dsl.WorkflowParser;

/**
 * The verifier refuses a plan's general workflow that routes into a recipe, and the shipped default plan unit passes
 * as the matched control.
 */
@DisplayName("No route into a recipe")
class RecipeRouteRefusalTest {

    // Contract fixtures: the recipe workflow text, unit headers and the verifier rule context are the DSL contract.
    private static final String RECIPE = """
            ---
            name: Recipe sample
            description: A recipe written for the verifier tests.
            type: recipe
            icon: workflow.default
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            ---
            workflow recipe-sample version 1 format 1
            scope plan
            start recipe.done

            state recipe.done terminal done success
            """;

    private static final String CALLER = """
            ---
            name: Recipe caller
            description: A general workflow calling a recipe, written for the verifier tests.
            type: workflow
            icon: workflow.default
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            ---
            workflow recipe-caller version 1 format 1
            scope plan
            start caller.invoke

            state caller.invoke
                call recipe-sample entry start
                    done -> caller.done
                    stepped_out -> caller.done

            state caller.done terminal done success
            """;

    private static WorkflowDefinition parse(String file, String text) {
        var result = WorkflowParser.parse(file, text, UnitOrigin.DEFAULT);
        if (result instanceof ParseResult.Refused refused) {
            throw new AssertionError("parse refused at line " + refused.diagnostic().line() + ": "
                    + refused.diagnostic().rule() + " " + refused.diagnostic().message());
        }
        return ((ParseResult.Parsed) result).definition();
    }

    @Test
    @DisplayName("a default unit calling a recipe is refused naming the recipe")
    void recipeCallRefused() {
        var recipe = parse("recipe-sample.pmwf", RECIPE);
        var caller = parse("caller.pmwf", CALLER);
        var validator = new WorkflowValidator(InvariantFixtures.registry(), List.of(), InvariantFixtures.entityKinds(),
                QuestionClassRegistry.defaults(), SchemaRegistry.defaults(),
                new WorkflowCatalog(List.of(InvariantFixtures.entityUnit(), recipe)), ConfigKeyRegistry.empty(),
                FactKindRegistry.empty());

        var result = validator.verify(caller);

        assertAll(
                () -> assertFalse(result.passed(), "the calling unit is refused by the verifier"),
                () -> assertTrue(result.violations().stream().anyMatch(violation -> violation.message()
                                .contains("routes into no recipe") && violation.message().contains("recipe-sample")),
                        "the refusal names the recipe unit and the no-route rule"));
    }

    @Test
    @DisplayName("the shipped default plan unit passes the verifier")
    void shippedDefaultsPass() {
        var plan = InvariantFixtures.defaultUnits().get(InvariantFixtures.PLAN_UNIT);

        var result = InvariantFixtures.validator().verify(plan);

        assertEquals(List.of(), result.violations(), "the shipped default plan unit passes the verifier");
    }
}
