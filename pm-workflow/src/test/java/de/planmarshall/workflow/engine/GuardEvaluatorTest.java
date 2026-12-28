/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.engine;

import static de.planmarshall.workflow.engine.EngineFixtures.planStatus;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.ast.ConfigCondition;
import de.planmarshall.workflow.ast.GuardExpr;
import de.planmarshall.workflow.ast.GuardResult;
import de.planmarshall.workflow.ast.GuardSpec;
import de.planmarshall.workflow.ast.LinkAction;
import de.planmarshall.workflow.ast.LinkForm;
import de.planmarshall.workflow.ast.LinkRelation;
import de.planmarshall.workflow.ast.LinkSpec;
import de.planmarshall.workflow.ast.ResultGuard;
import de.planmarshall.workflow.ast.SourceLocation;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * Guards (PM-IMPL-5, PM-WF-3, PM-WF-16): a guard has three values, {@code and}, {@code or} and {@code not} propagate
 * the third unless the other operand decides, a guard that could not be evaluated raises {@code guard_indeterminate}
 * naming the guard, the link and the reason, and a result guard always decides.
 * <p>
 * The guard is proven by making it fire: the undecided {@code in_worktree} raises the condition, and the matched
 * controls, the same link with a decided {@code in_worktree}, held or not held, raise nothing. The clause
 * {@code depends_on_config} takes part in the decision like an operand of {@code and} (ADR {@code workflow-verify/056}).
 */
@EnableGeneratorController
@DisplayName("GuardEvaluator")
class GuardEvaluatorTest {

    private static final GuardResult HELD = new GuardResult.Held();
    private static final GuardResult NOT_HELD = new GuardResult.NotHeld();
    private static final GuardResult UNDECIDED = new GuardResult.CouldNotEvaluate("worktree unreadable");

    private static final GuardExpr WORKTREE = new GuardExpr.InWorktree();
    private static final GuardExpr FINDINGS = new GuardExpr.HasOpenFindings();

    private final EngineFixtures fixtures = new EngineFixtures();

    /** The values the atoms read, fixed per test. */
    private record Facts(GuardResult worktree, GuardResult findings, GuardResult tasks,
    Map<String, GuardResult> predicates, Map<String, GuardResult> configuration) implements GuardEvaluator.GuardFacts {

        Facts(GuardResult worktree, GuardResult findings, GuardResult tasks, Map<String, GuardResult> predicates) {
            this(worktree, findings, tasks, predicates, Map.of());
        }

        Facts(GuardResult worktree, GuardResult findings) {
            this(worktree, findings, HELD, Map.of());
        }

        @Override
        public GuardResult inWorktree() {
            return worktree;
        }

        @Override
        public GuardResult hasOpenFindings() {
            return findings;
        }

        @Override
        public GuardResult allTasksCompleted() {
            return tasks;
        }

        @Override
        public GuardResult predicate(String primitiveId) {
            return predicates.get(primitiveId);
        }

        @Override
        public GuardResult configured(ConfigCondition condition) {
            return configuration.get(condition.sourceText());
        }
    }

    static Stream<Arguments> combinations() {
        return Stream.of(
                Arguments.of(HELD, HELD, HELD, HELD),
                Arguments.of(HELD, NOT_HELD, NOT_HELD, HELD),
                Arguments.of(NOT_HELD, NOT_HELD, NOT_HELD, NOT_HELD),
                Arguments.of(UNDECIDED, NOT_HELD, NOT_HELD, UNDECIDED),
                Arguments.of(NOT_HELD, UNDECIDED, NOT_HELD, UNDECIDED),
                Arguments.of(UNDECIDED, HELD, UNDECIDED, HELD),
                Arguments.of(HELD, UNDECIDED, UNDECIDED, HELD),
                Arguments.of(UNDECIDED, UNDECIDED, UNDECIDED, UNDECIDED));
    }

    @Nested
    @DisplayName("Three values")
    class ThreeValues {

        @ParameterizedTest(name = "{0} and/or {1} -> {2} / {3}")
        @MethodSource("de.planmarshall.workflow.engine.GuardEvaluatorTest#combinations")
        @DisplayName("Should propagate could-not-evaluate through and and or unless the other operand decides")
        void shouldCombineThreeValues(GuardResult left, GuardResult right, GuardResult and, GuardResult or) {
            var facts = new Facts(left, right);

            assertAll(
                    () -> assertEquals(and, GuardEvaluator.evaluate(new GuardExpr.And(WORKTREE, FINDINGS), facts),
                            "and follows the deciding operand"),
                    () -> assertEquals(or, GuardEvaluator.evaluate(new GuardExpr.Or(WORKTREE, FINDINGS), facts),
                            "or follows the deciding operand"));
        }

        @Test
        @DisplayName("Should negate held and not held and keep could-not-evaluate")
        void shouldNegate() {
            assertAll(
                    () -> assertEquals(NOT_HELD, GuardEvaluator.evaluate(new GuardExpr.Not(WORKTREE),
                            new Facts(HELD, HELD)), "not inverts a held guard"),
                    () -> assertEquals(HELD, GuardEvaluator.evaluate(new GuardExpr.Not(WORKTREE),
                            new Facts(NOT_HELD, HELD)), "not inverts a not-held guard"),
                    () -> assertEquals(UNDECIDED, GuardEvaluator.evaluate(new GuardExpr.Not(WORKTREE),
                            new Facts(UNDECIDED, HELD)), "not keeps the undecided value"));
        }

        @Test
        @DisplayName("Should read each atom from its own fact")
        void shouldReadEachAtom() {
            var facts = new Facts(HELD, NOT_HELD, UNDECIDED, Map.of("test.ready", NOT_HELD));
            var unknownPredicate = new GuardExpr.CustomPredicate("test.unknown");

            assertAll(
                    () -> assertEquals(HELD, GuardEvaluator.evaluate(WORKTREE, facts), "the atom reads its own fact"),
                    () -> assertEquals(NOT_HELD, GuardEvaluator.evaluate(FINDINGS, facts),
                            "the findings atom reads its own fact"),
                    () -> assertEquals(UNDECIDED, GuardEvaluator.evaluate(new GuardExpr.AllTasksCompleted(), facts),
                            "an undecided task fact stays undecided"),
                    () -> assertEquals(NOT_HELD, GuardEvaluator.evaluate(new GuardExpr.CustomPredicate("test.ready"),
                            facts), "a predicate reads its registered fact"),
                    () -> assertThrows(NullPointerException.class,
                            () -> GuardEvaluator.evaluate(unknownPredicate, facts),
                            "an unregistered predicate faults"));
        }
    }

    static Stream<Arguments> clauses() {
        return Stream.of(
                Arguments.of(HELD, HELD, HELD, HELD),
                Arguments.of(HELD, HELD, NOT_HELD, NOT_HELD),
                Arguments.of(HELD, UNDECIDED, HELD, UNDECIDED),
                Arguments.of(HELD, UNDECIDED, NOT_HELD, NOT_HELD),
                Arguments.of(NOT_HELD, HELD, HELD, NOT_HELD),
                Arguments.of(NOT_HELD, UNDECIDED, HELD, NOT_HELD),
                Arguments.of(UNDECIDED, HELD, HELD, UNDECIDED),
                Arguments.of(UNDECIDED, NOT_HELD, HELD, NOT_HELD));
    }

    /** The clause {@code depends_on_config} of a guard; its keys and values are the form of the configuration. */
    @Nested
    @DisplayName("Configuration clause")
    class ConfigurationClause {

        private static final ConfigCondition STRICT = new ConfigCondition("project.review.mode", "strict");
        private static final ConfigCondition WRITES = new ConfigCondition("project.issues.write_back", "true");

        private final GuardSpec guard = new GuardSpec(WORKTREE, List.of(STRICT, WRITES));

        private Facts facts(GuardResult worktree, GuardResult strict, GuardResult writes) {
            return new Facts(worktree, NOT_HELD, HELD, Map.of(),
                    Map.of(STRICT.sourceText(), strict, WRITES.sourceText(), writes));
        }

        @ParameterizedTest(name = "expression {0}, keys {1} and {2} -> {3}")
        @MethodSource("de.planmarshall.workflow.engine.GuardEvaluatorTest#clauses")
        @DisplayName("Should hold only where the expression holds and every key has the named value")
        void shouldNeedTheExpressionAndEveryKey(GuardResult worktree, GuardResult strict, GuardResult writes,
                GuardResult expected) {
            assertEquals(expected, GuardEvaluator.evaluate(guard, facts(worktree, strict, writes)),
                    "the clause and the expression decide together");
        }

        @Test
        @DisplayName("Should read no configuration for a guard without the clause, as a matched control")
        void shouldReadNothingWithoutTheClause() {
            var plain = new GuardSpec(WORKTREE, List.of());

            assertEquals(HELD, GuardEvaluator.evaluate(plain, new Facts(HELD, NOT_HELD)),
                    "a guard without the clause is its expression");
        }

        @Test
        @DisplayName("Should raise guard_indeterminate with the clause for a configuration that cannot be read")
        void shouldRaiseForAnUnreadableConfiguration() {
            var link = LinkSpec.builder().rel(LinkRelation.NEXT).idPattern("strict_way").form(LinkForm.NOOP)
                    .freeParams(List.of()).guard(guard).action(new LinkAction.ExecutePrimitive("test.proceed"))
                    .transitions(List.of()).location(new SourceLocation("session.pmwf", 1, 1)).build();
            var status = planStatus(EngineFixtures.EXECUTE, "session.choose");
            var evaluator = new GuardEvaluator(fixtures.clock);

            var raised = evaluator.raiseUndecided(status, List.of(link), facts(HELD, UNDECIDED, HELD)).orElseThrow();

            assertAll(
                    () -> assertEquals("{\"guard\":\"in_worktree depends_on_config [project.review.mode=strict, "
                            + "project.issues.write_back=true]\",\"link\":\"strict_way\","
                            + "\"reason\":\"worktree unreadable\"}", raised.facts(),
                            "the condition names the guard with its clause"),
                    () -> assertTrue(evaluator.raiseUndecided(status, List.of(link), facts(HELD, UNDECIDED, NOT_HELD))
                            .isEmpty(), "a key with another value decides the guard"));
        }
    }

    @Nested
    @DisplayName("Condition")
    class Condition {

        private final List<LinkSpec> links = links();

        private static List<LinkSpec> links() {
            var unit = EngineFixtures.parse("session.pmwf", """
                    ---
                    name: session.guards
                    description: A unit written for the tests of pm-workflow.
                    type: subworkflow
                    icon: workflow.default
                    exit: done
                    modification_date: 2026-01-15
                    version: 0.1.0
                    author: plan-marshall
                    ---
                    workflow session.guards version 1 format 1
                    scope subworkflow
                    start session.choose

                    state session.choose
                        skill pm/test/choose
                        link next free ()
                            do test.proceed
                                done -> session.done
                                failed -> session.done
                        link next guarded ()
                            guard (in_worktree or has_open_findings) and not predicate:test.ready
                            do test.proceed
                                done -> session.done
                                failed -> session.done

                    state session.done terminal done success
                    """);
            return ((StateBehavior.InteractiveLinks) unit.states().get("session.choose").behavior()).links();
        }

        @Test
        @DisplayName("Should raise guard_indeterminate naming the guard, the link and the reason")
        void shouldRaiseGuardIndeterminate() {
            var raisedAt = fixtures.clock.tick(Duration.ofSeconds(Generators.integers(1, 60).next()));
            var status = planStatus(EngineFixtures.EXECUTE, "session.choose");
            var facts = new Facts(UNDECIDED, NOT_HELD, HELD, Map.of("test.ready", NOT_HELD));

            var raised = new GuardEvaluator(fixtures.clock).raiseUndecided(status, links, facts).orElseThrow();

            assertAll(
                    () -> assertEquals(EngineStep.GUARD_INDETERMINATE, raised.kind(), "the raise is indeterminate"),
                    () -> assertEquals("{\"guard\":\"(in_worktree or has_open_findings) and not predicate:test.ready\","
                            + "\"link\":\"guarded\",\"reason\":\"worktree unreadable\"}", raised.facts(),
                            "the condition names the guard, link and reason"),
                    () -> assertEquals(raisedAt, raised.status().condition().orElseThrow().raisedAt(),
                            "the condition carries the raise instant"),
                    () -> assertEquals(status.state(), raised.status().state(), "the raise keeps the state"),
                    () -> assertEquals(status.callStack(), raised.status().callStack(),
                            "the raise keeps the call stack"));
        }

        @ParameterizedTest(name = "in_worktree {0}")
        @MethodSource("de.planmarshall.workflow.engine.GuardEvaluatorTest#decided")
        @DisplayName("Should raise nothing when every guard decided, held or not held")
        void shouldRaiseNothingWhenDecided(GuardResult worktree) {
            var status = planStatus(EngineFixtures.EXECUTE, "session.choose");
            var facts = new Facts(worktree, NOT_HELD, HELD, Map.of("test.ready", NOT_HELD));

            assertTrue(new GuardEvaluator(fixtures.clock).raiseUndecided(status, links, facts).isEmpty(),
                    "a decided guard raises no condition");
        }
    }

    static Stream<GuardResult> decided() {
        return Stream.of(HELD, NOT_HELD);
    }

    @Nested
    @DisplayName("Result guards")
    class ResultGuards {

        @Test
        @DisplayName("Should hold a boolean field when true, any other field when present, and invert for not")
        void shouldDecideResultGuard() {
            var pushed = new ResultGuard("pushed", false);
            var notPushed = new ResultGuard("pushed", true);

            assertAll(
                    () -> assertTrue(GuardEvaluator.holds(pushed, Map.of("pushed", true)), "true holds the guard"),
                    () -> assertFalse(GuardEvaluator.holds(pushed, Map.of("pushed", false)), "false does not hold it"),
                    () -> assertTrue(GuardEvaluator.holds(pushed,
                                    Map.of("pushed", WorkflowGenerators.identifiers(1, 8).next())),
                            "any present value holds the guard"),
                    () -> assertFalse(GuardEvaluator.holds(pushed, Map.of()), "an absent field does not hold it"),
                    () -> assertTrue(GuardEvaluator.holds(notPushed, Map.of()), "not holds an absent field"),
                    () -> assertFalse(GuardEvaluator.holds(notPushed, Map.of("pushed", true)),
                            "not rejects a present field"));
        }
    }
}
