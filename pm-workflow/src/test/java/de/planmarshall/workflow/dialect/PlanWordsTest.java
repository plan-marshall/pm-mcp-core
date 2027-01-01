/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.dialect;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.workflow.dsl.ParseRules;
import de.cuioss.workflow.model.Form;
import de.cuioss.workflow.spi.Keywords;
import de.cuioss.workflow.spi.Options;
import de.cuioss.workflow.spi.Scope;
import de.planmarshall.workflow.ast.ReservedKeywords;
import de.planmarshall.workflow.ast.WorkflowScope;

// The words are the contract: each literal is a word of the workflow language of the product.
@DisplayName("The words and options of the plan dialect")
class PlanWordsTest {

    @ParameterizedTest
    @EnumSource(WorkflowScope.class)
    @DisplayName("every scope of the product is a scope word, and only a sub-workflow is called")
    void everyScopeIsAWord(WorkflowScope scope) {
        var word = scope.name().toLowerCase(Locale.ROOT);

        assertEquals(Optional.of(new Scope(word, Scope.Terminal.OPTIONAL, "subworkflow".equals(word))),
                PlanWords.words().scope(word), "the scope with its two traits");
    }

    @Test
    @DisplayName("names the unit types, relations, outcome class, input types and placeholders of the product")
    void namesTheWordsOfTheLanguage() {
        var words = PlanWords.words();

        // The words and identifiers are the contract of the workflow language of the product.
        assertAll(
                () -> assertEquals(Set.of("workflow", "recipe", "subworkflow", "system", "task", "instance"),
                        words.unitTypes(), "the six unit types of the product"),
                () -> assertEquals(Set.of("next", "alt", "retry", "fix", "loop_back", "submit", "escalate",
                        "consult", "abort"), words.relations(), "the link relations of the product"),
                () -> assertEquals(Form.SUBMIT, words.forms().get("submit"), "a submit link submits"),
                () -> assertEquals(Form.NOOP, words.forms().get("next"), "a next link sends nothing"),
                () -> assertEquals(Set.of("stepped_out"), words.outcomeClasses(), "the outcome class of the dialect"),
                () -> assertEquals(Set.of("commit_message", "path", "list<path>", "text"), words.inputTypes(),
                        "the registered input types"),
                () -> assertEquals(Set.of("secret", "schema"), words.parameterTypes(), "the parameter types of the dialect"),
                () -> assertTrue(words.placeholders().test("entity"), "the entity placeholder is named"),
                () -> assertTrue(words.placeholders().test("other"), "any identifier is a placeholder"),
                () -> assertTrue(words.placeholders().test("state"), "a reserved word is an identifier"),
                () -> assertFalse(words.placeholders().test("Other"), "an uppercase word is no identifier"),
                () -> assertFalse(words.placeholders().test("other.x"), "a dotted word is no identifier"),
                () -> assertTrue(words.frontmatterKeys().containsAll(List.of("name", "icon", "reads_config",
                        "input_default", "slot_type", "signature")), "the frontmatter keys of the product"));
    }

    @Test
    @DisplayName("reserves the keywords of the product the core does not reserve itself, consult included")
    void reservesTheKeywordsOfTheProduct() {
        var reserved = PlanWords.words().reserved();

        assertAll(
                () -> assertTrue(reserved.contains("job"), "a keyword of the product is reserved"),
                () -> assertTrue(reserved.contains("consult"), "consult is reserved like every other keyword"),
                () -> assertFalse(reserved.contains("state"), "a keyword of the core is not repeated"),
                () -> assertTrue(ReservedKeywords.ALL.containsAll(reserved), "nothing else is reserved"),
                () -> assertTrue(ReservedKeywords.ALL.stream()
                                .allMatch(word -> reserved.contains(word) || Keywords.ALL.contains(word)),
                        "every keyword is reserved by one of the two"));
    }

    @Test
    @DisplayName("bounds calls, chains and sizes as the product does, and switches step_out on")
    void optionsOfTheProduct() {
        // The literals are the contract: the limits the specification of the workflow language names.
        assertEquals(new Options(5, 1_000, new Options.SizeBounds(1_048_576, 200, 80), true), PlanWords.options(),
                "the options of the plan dialect");
    }

    @Test
    @DisplayName("gives every rule id of the parser of the core a refusal rule of the product")
    void everyRuleOfTheCoreParserIsMapped() throws Exception {
        var rules = new ArrayList<String>();
        for (var field : ParseRules.class.getFields()) {
            if (field.getType() == String.class && Modifier.isStatic(field.getModifiers())) {
                rules.add((String) field.get(null));
            }
        }

        // The literal is the contract: a rule id of the core, which shows that the constants are read.
        assertTrue(rules.contains("dsl.structure"), "the rule ids of the core are read");
        assertEquals(List.of(), rules.stream().filter(rule -> PlanRules.refusalRule(rule).isEmpty()).toList(),
                "every rule id of the core is mapped");
    }

    @Test
    @DisplayName("names a rule of the dialect by the refusal rule of the product, and back")
    void rulesMapBothWays() {
        var expected = Map.of("plan.duplicate-id", "DUPLICATE_ID", "dsl.clause-place", "STRUCTURE",
                "dsl.reserved-word", "RESERVED_KEYWORD", "dsl.size", "FRONTMATTER", "dsl.missing-scope",
                "MISSING_SCOPE", "verify.graph", "none");

        expected.forEach((rule, refusal) -> assertEquals(refusal,
                PlanRules.refusalRule(rule).map(Enum::name).orElse("none"), "the refusal rule of " + rule));
    }
}
