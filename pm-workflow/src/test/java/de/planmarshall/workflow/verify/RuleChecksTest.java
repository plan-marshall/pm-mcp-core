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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.workflow.verify.check.CheckPart;
import de.planmarshall.workflow.verify.check.RuleCheck;

/**
 * The list of checks the verifier runs, held against {@link VerificationRule} (PM-IMPL-5, PM-TEST-3): every rule is
 * implemented by a check of the list, every check is a class of its own with its rule number, and the rules that mix
 * what holds for every workflow with what holds for a plan have a check for each part.
 */
@DisplayName("Checks of the verifier")
class RuleChecksTest {

    private final WorkflowValidator validator = new WorkflowValidator(TestPrimitives.registry(),
            List.of("verify.entry"), TestPrimitives.entityKinds(), QuestionClassRegistry.defaults(),
            SchemaRegistry.defaults(), TestPrimitives.catalog(),
            new WorkflowValidator.Reads(WorkflowValidatorTest.CONFIG, FactKindRegistry.empty()));

    /** The rules no fixture file violates: the tests of these rules write their units in the test. */
    private static final EnumSet<VerificationRule> INLINE_ONLY = EnumSet.of(VerificationRule.QUESTION_CLASS_BINDING,
            VerificationRule.FACT_KIND_BINDING, VerificationRule.INPUT_DECLARATION);

    // The three sets of numbers are the contract of the part tests, from the table in cui-workflow's design,
    // Verification: the rules with a plan part, the rules that are the plan's as a whole, the general ones.
    private static final Set<Integer> MIXED = Set.of(1, 2, 3, 6, 9, 11, 12);

    private static final Set<Integer> PLAN_AS_A_WHOLE = Set.of(4, 8, 10);

    private static final Set<Integer> GENERAL_AS_A_WHOLE = Set.of(5, 7);

    private static Stream<Integer> numbersOfTheEnumeration() {
        return EnumSet.allOf(VerificationRule.class).stream().map(VerificationRule::specificationRule).distinct();
    }

    static Stream<Integer> mixedRules() {
        return numbersOfTheEnumeration().filter(MIXED::contains);
    }

    static Stream<Integer> wholeRules() {
        return numbersOfTheEnumeration().filter(number -> !MIXED.contains(number));
    }

    private List<RuleCheck> checksOf(int specificationRule) {
        return validator.checks().stream().filter(check -> check.specificationRule() == specificationRule).toList();
    }

    @ParameterizedTest
    @EnumSource(VerificationRule.class)
    @DisplayName("Should implement every rule of the enumeration in a check of the list")
    void shouldImplementEveryRule(VerificationRule rule) {
        var implementing = validator.checks().stream().filter(check -> check.rules().contains(rule)).toList();

        assertFalse(implementing.isEmpty(), "a check of the list reports the rule");
        assertTrue(implementing.stream().anyMatch(check -> check.specificationRule() == rule.specificationRule()),
                "a check of the rule's own number reports it");
    }

    @Test
    @DisplayName("Should hold each check as a class of its own")
    void shouldHoldEachCheckAsAClassOfItsOwn() {
        var classes = validator.checks().stream().map(Object::getClass).collect(Collectors.toSet());

        assertEquals(validator.checks().size(), classes.size(), "no class is in the list twice");
    }

    // The one exception is ConfigReachability, which joined the list as it is and refuses a clause it cannot
    // enumerate under the binding rule CONFIG_KEY_BINDING.
    @Test
    @DisplayName("Should report under the rules of its own number, the configuration check excepted")
    void shouldReportUnderTheRulesOfItsNumber() {
        var foreign = validator.checks().stream()
                .flatMap(check -> check.rules().stream()
                        .filter(rule -> rule.specificationRule() != check.specificationRule())
                        .map(rule -> check.getClass().getSimpleName() + ":" + rule))
                .toList();

        assertEquals(List.of("ConfigReachabilityCheck:CONFIG_KEY_BINDING"), foreign,
                "only the configuration check crosses rules");
    }

    // The part tests take their numbers from the enumeration: a rule with a new number fails here, and in the test
    // of the whole rules, until it is put into the set of its kind.
    @ParameterizedTest
    @EnumSource(VerificationRule.class)
    @DisplayName("Should hold the number of every rule in exactly one set of the part tests")
    void shouldClassifyTheNumberOfEveryRule(VerificationRule rule) {
        var sets = Stream.of(MIXED, PLAN_AS_A_WHOLE, GENERAL_AS_A_WHOLE)
                .filter(numbers -> numbers.contains(rule.specificationRule())).count();

        assertEquals(1, sets, "the number is in one set of the part tests");
    }

    @ParameterizedTest
    @MethodSource("mixedRules")
    @DisplayName("Should split a mixed rule into a general and a plan check")
    void shouldSplitAMixedRule(int specificationRule) {
        var parts = checksOf(specificationRule).stream().map(RuleCheck::part).toList();

        assertTrue(parts.contains(CheckPart.GENERAL), "the rule has a general check");
        assertTrue(parts.contains(CheckPart.PLAN), "the rule has a plan check");
        assertEquals(CheckPart.GENERAL, parts.getFirst(), "the general check runs first");
    }

    @ParameterizedTest
    @MethodSource("wholeRules")
    @DisplayName("Should keep a rule of one part whole")
    void shouldKeepARuleOfOnePartWhole(int specificationRule) {
        var whole = checksOf(specificationRule);

        assertEquals(1, whole.size(), "the rule is one check");
        assertEquals(GENERAL_AS_A_WHOLE.contains(specificationRule) ? CheckPart.GENERAL : CheckPart.PLAN,
                whole.getFirst().part(), "the check is of the part of its rule");
    }

    @Test
    @DisplayName("Should cover the rule numbers of the enumeration and no other")
    void shouldCoverTheRuleNumbers() {
        var numbers = validator.checks().stream().map(RuleCheck::specificationRule).collect(Collectors.toSet());
        var expected = EnumSet.allOf(VerificationRule.class).stream().map(VerificationRule::specificationRule)
                .collect(Collectors.toSet());

        assertEquals(expected, numbers, "the checks carry the rule numbers of the enum");
    }

    // The fixture paths are the contract: every refused and passing unit of the verifier tests.
    @Test
    @DisplayName("Should let a check report only under the rules it declares")
    void shouldReportOnlyDeclaredRules() {
        var units = Stream.concat(VerifyFixtures.list(VerifyFixtures.REFUSED).stream(),
                VerifyFixtures.list(VerifyFixtures.PASSING).stream()).map(VerifyFixtures::parse).toList();
        var reported = EnumSet.noneOf(VerificationRule.class);
        var undeclared = new ArrayList<String>();

        for (var check : validator.checks()) {
            for (var unit : units) {
                var result = WorkflowValidator.run(List.of(check), unit, Map.of());
                Stream.concat(result.violations().stream(), result.advisories().stream()).map(Violation::rule)
                        .forEach(rule -> {
                            reported.add(rule);
                            if (!check.rules().contains(rule)) {
                                undeclared.add("%s reports %s for %s".formatted(check.getClass().getSimpleName(),
                                        rule, unit.id()));
                            }
                        });
            }
        }

        assertEquals(List.of(), undeclared, "a check keeps to its declared rules");
        assertEquals(EnumSet.complementOf(INLINE_ONLY), reported, "every other rule is reported by a fixture");
    }
}
