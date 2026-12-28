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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.ast.SourceLocation;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The values of the static verifier (PM-IMPL-5): the rule vocabulary with the specification rule of every check, a
 * violation that refuses a missing component, and a result that keeps an immutable copy of its violations, its only
 * component, and passes when it holds none.
 */
@EnableGeneratorController
@DisplayName("VerificationResult, Violation and VerificationRule")
class VerificationResultTest {

    private SourceLocation location;

    @BeforeEach
    void drawLocation() {
        location = WorkflowGenerators.sourceLocations().next();
    }

    @Test
    @DisplayName("Should name the specification rule of every check")
    void shouldNameSpecificationRules() {
        var byRule = EnumSet.allOf(VerificationRule.class).stream()
                .collect(Collectors.toMap(rule -> rule, VerificationRule::specificationRule));

        assertEquals(Map.ofEntries(
                        Map.entry(VerificationRule.PRIMITIVE_BINDING, 1),
                        Map.entry(VerificationRule.PARAMETER_EQUIVALENCE, 1),
                        Map.entry(VerificationRule.ENTITY_KIND_BINDING, 1),
                        Map.entry(VerificationRule.ROLE_NAME_GRAMMAR, 1),
                        Map.entry(VerificationRule.SCHEMA_BINDING, 1),
                        Map.entry(VerificationRule.QUESTION_CLASS_BINDING, 1),
                        Map.entry(VerificationRule.CONFIG_KEY_BINDING, 1),
                        Map.entry(VerificationRule.FACT_KIND_BINDING, 1),
                        Map.entry(VerificationRule.INPUT_DECLARATION, 1),
                        Map.entry(VerificationRule.JOB_STARTING_OUTCOME, 1),
                        Map.entry(VerificationRule.OUTCOME_COVERAGE, 2),
                        Map.entry(VerificationRule.MODEL_JOB_OUTCOMES, 2),
                        Map.entry(VerificationRule.QUESTION_OUTCOMES, 2),
                        Map.entry(VerificationRule.STATE_ID_UNIQUE, 3),
                        Map.entry(VerificationRule.STATE_EXISTS, 3),
                        Map.entry(VerificationRule.REACHABILITY, 3),
                        Map.entry(VerificationRule.ABORT_TERMINAL_TARGETING, 3),
                        Map.entry(VerificationRule.TARGET_NOT_RESERVED, 3),
                        Map.entry(VerificationRule.EXIT_PATH, 3),
                        Map.entry(VerificationRule.LINK_ID_UNIQUE, 3),
                        Map.entry(VerificationRule.INTERFACE_START_OR_ENTRIES, 3),
                        Map.entry(VerificationRule.INTERFACE_STOP_POINTS_OR_EXITS, 3),
                        Map.entry(VerificationRule.INTERFACE_EXIT_REACHED, 3),
                        Map.entry(VerificationRule.LEAF_TASK_CONSTRAINT, 4),
                        Map.entry(VerificationRule.RELEASED_STATE, 5),
                        Map.entry(VerificationRule.SUBWORKFLOW_CALL_CONTRACT, 6),
                        Map.entry(VerificationRule.INTERFACE_CALLED_UNIT, 6),
                        Map.entry(VerificationRule.INTERFACE_CALL_ENTRY, 6),
                        Map.entry(VerificationRule.TYPE_FITS, 6),
                        Map.entry(VerificationRule.CALL_GRAPH_DAG, 7),
                        Map.entry(VerificationRule.GATE_PRODUCER_COVERAGE, 8),
                        Map.entry(VerificationRule.STEP_COMPLETION, 9),
                        Map.entry(VerificationRule.OPERATOR_LINKS_APART, 10),
                        Map.entry(VerificationRule.CYCLE_AWAITED_EVENT, 11),
                        Map.entry(VerificationRule.LINK_COMPATIBILITY, 12)), byRule,
                "every rule names its specification rule number");
    }

    @Test
    @DisplayName("Should keep an immutable copy of the violations and pass only without one")
    void shouldCopyViolations() {
        var stateId = WorkflowGenerators.identifiers(1, 8).next();
        var message = WorkflowGenerators.identifiers(1, 8).next();
        var violation = new Violation(VerificationRule.REACHABILITY, stateId, location, message);
        var source = new ArrayList<>(List.of(violation));

        var result = new VerificationResult(source);
        source.clear();
        var violations = result.violations();

        assertAll(() -> assertEquals(List.of(violation), violations,
                        "the result keeps a copy of the violation"),
                () -> assertFalse(result.passed(), "a result with a violation does not pass"),
                () -> assertTrue(new VerificationResult(List.of()).passed(),
                        "a result without a violation passes"),
                () -> assertThrows(UnsupportedOperationException.class, violations::clear,
                        "the copy of the violations is unmodifiable"));
    }

    @Test
    @DisplayName("Should carry the violations and the advisories, which never decide whether it passes")
    void shouldCarryViolationsAndAdvisories() {
        var components = Arrays.stream(VerificationResult.class.getRecordComponents())
                .map(RecordComponent::getName).toList();

        var advisory = new Violation(VerificationRule.REACHABILITY, WorkflowGenerators.identifiers(1, 8).next(),
                location, WorkflowGenerators.identifiers(1, 8).next());
        var advisories = new ArrayList<>(List.of(advisory));
        List<Violation> none = List.of();
        var result = new VerificationResult(none, advisories);
        advisories.clear();

        assertAll(() -> assertEquals(List.of("violations", "advisories"), components,
                        "the result has exactly two components"),
                () -> assertEquals(List.of(advisory), result.advisories(), "the result copies its advisories"),
                () -> assertTrue(result.passed(), "an advisory alone refuses no unit"),
                () -> assertEquals(List.of(), new VerificationResult(List.of()).advisories(),
                        "the short form carries no advisory"),
                () -> assertThrows(NullPointerException.class, () -> new VerificationResult(none, null),
                        "a result without advisories list is refused"));
    }

    @Test
    @DisplayName("Should refuse a missing list or a missing element")
    void shouldRefuseIncompleteResult() {
        var withNull = new ArrayList<Violation>();
        withNull.add(null);
        assertAll(
                () -> assertThrows(NullPointerException.class, () -> new VerificationResult(null),
                        "a result without a list is refused"),
                () -> assertThrows(NullPointerException.class, () -> new VerificationResult(withNull),
                        "a result with a null element is refused"));
    }

    @Test
    @DisplayName("Should refuse a violation with a missing component")
    void shouldRefuseIncompleteViolation() {
        var rule = VerificationRule.EXIT_PATH;
        var stateId = WorkflowGenerators.identifiers(1, 8).next();
        var message = WorkflowGenerators.identifiers(1, 8).next();
        assertAll(
                () -> assertThrows(NullPointerException.class, () -> new Violation(null, stateId, location, message),
                        "a violation with no rule is refused"),
                () -> assertThrows(NullPointerException.class, () -> new Violation(rule, null, location, message),
                        "a violation with no state id is refused"),
                () -> assertThrows(NullPointerException.class, () -> new Violation(rule, stateId, null, message),
                        "a violation with no location is refused"),
                () -> assertThrows(NullPointerException.class, () -> new Violation(rule, stateId, location, null),
                        "a violation with no message is refused"));
    }

    @Test
    @DisplayName("Should order violations by state declaration order then rule ordinal")
    void shouldOrderViolationsByStateThenRule() {
        var validator = new WorkflowValidator(TestPrimitives.registry(), List.of(),
                TestPrimitives.entityKinds(), QuestionClassRegistry.defaults(), SchemaRegistry.defaults(),
                TestPrimitives.catalog());

        var byState = VerifyFixtures.parseSource("ordering-state.pmwf", """
                ---
                name: verify.ordering-state
                description: A unit written for the tests of pm-workflow.
                type: subworkflow
                icon: workflow.default
                entry: main
                exit: done
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow verify.ordering-state version 1 format 1
                scope subworkflow
                result schema[unregistered-schema]
                entry main -> verify.begin

                state verify.a
                    skill pm/verify/start
                    facts test.missing
                    link next proceed ()
                        do test.proceed
                            done -> verify.b

                state verify.b
                    skill pm/verify/start
                    link next proceed ()
                        do test.proceed
                            done -> verify.t

                state verify.begin
                    skill pm/verify/start
                    link next proceed ()
                        do test.proceed
                            done -> verify.a

                state verify.t terminal done success
                """);
        var byStateFound = validator.verify(byState).violations();
        assertEquals(
                List.of(
                        Map.entry(VerificationRule.PRIMITIVE_BINDING, "verify.a"),
                        Map.entry(VerificationRule.SCHEMA_BINDING, "verify.begin")),
                byStateFound.stream().map(v -> Map.entry(v.rule(), v.stateId())).toList(),
                "the violations follow the declaration order");

        var byRule = VerifyFixtures.parseSource("ordering-rule.pmwf", """
                ---
                name: verify.ordering-rule
                description: A unit written for the tests of pm-workflow.
                type: system
                icon: workflow.default
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow verify.ordering-rule version 1 format 1
                scope workspace
                start verify.entry

                state verify.entry
                    skill pm/verify/start
                    facts test.missing
                    link next proceed ()
                        do test.proceed
                            done -> verify.ghost
                """);
        var byRuleFound = validator.verify(byRule).violations();
        assertEquals(
                List.of(
                        Map.entry(VerificationRule.PRIMITIVE_BINDING, "verify.entry"),
                        Map.entry(VerificationRule.STATE_EXISTS, "verify.entry")),
                byRuleFound.stream().map(v -> Map.entry(v.rule(), v.stateId())).toList(),
                "the violations of one state follow the rule order");
    }
}
