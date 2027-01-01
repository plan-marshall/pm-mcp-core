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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.cuioss.workflow.dsl.Parsed;
import de.cuioss.workflow.dsl.UnitParser;
import de.cuioss.workflow.model.Event;
import de.cuioss.workflow.model.Instance;
import de.cuioss.workflow.model.OutcomeClass;
import de.cuioss.workflow.model.ParameterDeclaration;
import de.cuioss.workflow.model.ParameterType;
import de.cuioss.workflow.model.StateBody;
import de.cuioss.workflow.model.UnitRef;
import de.cuioss.workflow.spi.Action;
import de.cuioss.workflow.spi.Arguments;
import de.cuioss.workflow.spi.ClauseSpec;
import de.cuioss.workflow.spi.Dialect;
import de.cuioss.workflow.spi.Finding;
import de.cuioss.workflow.spi.GuardAtom;
import de.cuioss.workflow.spi.StepKind;
import de.planmarshall.workflow.unit.VerificationContext;
import de.planmarshall.workflow.verify.InvariantFixtures;
import de.planmarshall.workflow.verify.QuestionClassRegistry;
import de.planmarshall.workflow.verify.SchemaRegistry;
import de.planmarshall.workflow.verify.TestPrimitives;

// Every keyword, id, outcome and event name of this class is a contract of the workflow language or of the
// fixture registry the default units of the test resources are written against.
@DisplayName("The plan dialect: step kinds, guard atoms and declared actions")
class PlanDialectTest {

    private static final String EXECUTE = "unit-fixtures/defaults/execute.pmwf";
    private static final String GATHER = "unit-fixtures/defaults/remediation-ci-failure.pmwf";
    private static final Instance INSTANCE = new Instance(new UnitRef("execute", 1), "execute.envelope", List.of());

    static VerificationContext context() {
        return new VerificationContext(InvariantFixtures.registry(), InvariantFixtures.entityKinds(),
                QuestionClassRegistry.defaults(), SchemaRegistry.defaults(), List.of(InvariantFixtures.entityUnit()));
    }

    private static StateBody.Step step(Dialect<Object, Object> dialect, String resource, String state) {
        var parsed = (Parsed.Ready) UnitParser.parse(resource, UnitFiles.read(resource), dialect);
        return (StateBody.Step) parsed.unit().states().stream().filter(candidate -> candidate.id().equals(state))
                .findFirst().orElseThrow().body();
    }

    private static List<String> findings(String resource, String line, String written) {
        var text = new Mutations.Mutation(resource, line, written).text();
        return UnitParser.parse(resource, text, PlanDialect.create()) instanceof Parsed.Refused(var findings)
                ? findings.stream().map(PlanDialectTest::row).toList()
                : List.of();
    }

    private static String row(Finding finding) {
        return "%s %d:%d".formatted(finding.rule(), finding.line(), finding.column());
    }

    @Nested
    @DisplayName("built without the registries of the product")
    class Reading {

        private final Dialect<Object, Object> dialect = PlanDialect.create();

        @Test
        @DisplayName("holds every clause, the four step kinds and the keyword atoms, and no action")
        void holdsThePartsThatRead() {
            assertAll(
                    () -> assertEquals(Set.of("derived_from", "instance", "result", "declare", "decide", "skill",
                                    "facts", "fills", "completes", "depends_on_config", "consult"),
                            Set.copyOf(dialect.clauses().stream().map(ClauseSpec::keyword).toList()),
                            "the clauses of the dialect"),
                    () -> assertEquals(Set.of("job", "job llm", "composite_job", "question"),
                            Set.copyOf(dialect.stepKinds().stream().map(StepKind::keyword).toList()),
                            "the step kinds of the dialect"),
                    () -> assertEquals(Set.of("in_worktree", "has_open_findings", "all_tasks_completed", "result"),
                            Set.copyOf(dialect.atoms().stream().map(GuardAtom::id).toList()),
                            "the keyword atoms of the dialect"),
                    () -> assertTrue(dialect.actions().isEmpty(), "a reading dialect declares no action"),
                    () -> assertEquals(PlanWords.options(), dialect.options(), "the options of the dialect"));
        }

        @Test
        @DisplayName("a step declares no outcome, because no registry names one")
        void stepWithoutRegistryHasNoOutcome() {
            var kind = dialect.stepKind("job").orElseThrow();

            assertEquals(Map.of(), kind.outcomes(step(dialect, EXECUTE, "execute.deliverable-build")),
                    "no registry, no declared outcome");
        }

        @ParameterizedTest(name = "{1} -> {2}")
        @CsvSource(delimiter = ';', textBlock = """
                dsl/valid/plan-unit.pmwf;       '    job build.compile';                   '    job build';             plan.structure 36:14
                dsl/valid/plan-unit.pmwf;       '    job build.compile';                   '    job build.compile extra'; plan.structure 36:23
                dsl/valid/plan-unit.pmwf;       '    composite_job build.compose-all';     '    composite_job';         plan.structure 41:18
                dsl/valid/adjudicate-unit.pmwf; '    job llm decision role each adjudicate.list-roles'; '    job llm decision'; plan.structure 22:21
                dsl/valid/session-unit.pmwf;    '    question clarification';              '    question Clarification'; plan.structure 53:14
                dsl/valid/plan-unit.pmwf;       '    skill pm/plan/init';                  '    skill plan/init';       plan.structure 24:11
                dsl/valid/plan-unit.pmwf;       '    facts plan.read-facts';               '    facts plan';            plan.structure 25:15
                dsl/valid/plan-unit.pmwf;       '    facts plan.read-facts';               '    fills branch from git.current-branch'; plan.structure 25:11
                dsl/valid/plan-unit.pmwf;       'declare floor = 0';                       'declare floor = [Chat, Chat]'; plan.duplicate-id 18:24
                dsl/valid/plan-unit.pmwf;       'declare floor = 0';                       'declare state = 1';         plan.reserved-keyword 18:9
                dsl/valid/plan-unit.pmwf;       '            completes init:prepare as done'; '            completes init:prepare as finished'; plan.structure 28:39
                dsl/valid/plan-unit.pmwf;       'workflow plan version 3 format 1';        'workflow plan version 3 format 1 derived_from 0'; plan.structure 13:47
                dsl/valid/adjudicate-unit.pmwf; 'decide interpretation -> ask';            'decide interpretation -> vote'; plan.structure 15:26
                dsl/valid/subworkflow-unit.pmwf; 'result schema[commit-result]';           'result schema[Commit]';     plan.structure 27:15
                dsl/valid/subworkflow-unit.pmwf; '    consult role reviewer';              '    consult reviewer';      plan.structure 32:13
                dsl/valid/session-unit.pmwf;    '        depends_on_config [project.review.currency=exact_sha, derived.push_remote=origin]'; '        depends_on_config []'; plan.structure 27:28
                dsl/valid/instance-unit.pmwf;   'instance {';                              'instance [';                 plan.instance-header 14:1
                dsl/valid/plan-unit.pmwf;       '    job build.compile';                   '    job build.compile\n    consult role reviewer'; plan.structure 37:5
                """)
        @DisplayName("a step or a clause written wrong is a finding of the dialect at its place")
        void wrongLineIsAFindingOfTheDialect(String resource, String line, String written, String finding) {
            assertEquals(List.of(finding), findings(resource, line, written), "the finding of the dialect");
        }

        @Test
        @DisplayName("a unit of another format gets the dialect's finding for a newer or an older format")
        void otherFormatGetsTheDialectFinding() {
            // The rules and the place are the contract: the format number of the header line.
            assertAll(
                    () -> assertEquals(List.of("plan.format-newer 13:32"),
                            findings(Mutations.PLAN, "workflow plan version 3 format 1",
                                    "workflow plan version 3 format 2"),
                            "a newer format is refused by its rule"),
                    () -> assertEquals(List.of("plan.format-outdated 13:32"),
                            findings(Mutations.PLAN, "workflow plan version 3 format 1",
                                    "workflow plan version 3 format 0"),
                            "an older format is refused by its rule"));
        }

        @Test
        @DisplayName("a step is never run: entering it and sending it an event are refused")
        void stepIsNotRun() {
            var kind = dialect.stepKind("job llm").orElseThrow();
            var step = step(dialect, EXECUTE, "execute.envelope");
            var event = new Event.OfStepKind("job llm", "job_settled", Map.of());
            var state = new Object();

            assertAll(
                    () -> assertThrows(UnsupportedOperationException.class,
                            () -> kind.enter(step, state, INSTANCE, Instant.EPOCH),
                            "entering a step is not offered"),
                    () -> assertThrows(UnsupportedOperationException.class,
                            () -> kind.on(step, event, state, INSTANCE, Instant.EPOCH), "an event is not handled"),
                    () -> assertEquals("job llm", kind.shape(step).label(), "the shape names the keyword"));
        }

        @Test
        @DisplayName("an atom is never evaluated")
        void atomIsNotEvaluated() {
            var atom = dialect.atom("in_worktree").orElseThrow();
            var none = Arguments.none();
            var state = new Object();

            assertThrows(UnsupportedOperationException.class, () -> atom.evaluate(state, none, INSTANCE),
                    "evaluating an atom is not offered");
        }
    }

    @Nested
    @DisplayName("built with the registries of the product")
    class Verifying {

        private final Dialect<Object, Object> dialect = PlanDialect.create(context());

        @Test
        @DisplayName("a job declares the outcomes of its primitive and awaits the settling of the job")
        void jobDeclaresTheOutcomesOfItsPrimitive() {
            var kind = dialect.stepKind("job").orElseThrow();
            var step = step(dialect, EXECUTE, "execute.deliverable-build");

            assertAll(
                    () -> assertEquals(Map.of("succeeded", OutcomeClass.Core.SUCCESS, "failed",
                                    OutcomeClass.Core.FAILURE, "cancelled", OutcomeClass.Core.INDETERMINATE),
                            kind.outcomes(step), "the outcomes of test.build"),
                    () -> assertEquals(Set.of("job_settled"), kind.awaitedEvents(step), "the event the step awaits"));
        }

        @Test
        @DisplayName("a model job declares the outcomes of its entity kind and the reserved outcome lost")
        void modelJobDeclaresTheOutcomesOfItsEntityKind() {
            var kind = dialect.stepKind("job llm").orElseThrow();
            var step = step(dialect, EXECUTE, "execute.envelope");

            assertAll(
                    () -> assertEquals(Map.of("approved", OutcomeClass.Core.SUCCESS, "lost",
                            OutcomeClass.Core.INDETERMINATE), kind.outcomes(step), "the outcomes of a change"),
                    () -> assertEquals(Set.of("task_settled"), kind.awaitedEvents(step), "the event the step awaits"));
        }

        @Test
        @DisplayName("a composite job awaits what its primitive awaits: test.gather awaits nothing")
        void compositeJobAwaitsItsTask() {
            var kind = dialect.stepKind("composite_job").orElseThrow();
            var step = step(dialect, GATHER, "remediation-ci.gather");

            assertAll(
                    () -> assertFalse(kind.outcomes(step).isEmpty(), "the outcomes of test.gather are declared"),
                    () -> assertEquals(Set.of(), kind.awaitedEvents(step), "the event the step awaits"));
        }

        @Test
        @DisplayName("a question declares the outcomes of its class and awaits its answer")
        void questionDeclaresTheOutcomesOfItsClass() {
            var kind = dialect.stepKind("question").orElseThrow();
            var step = step(dialect, "unit-fixtures/defaults/init.pmwf", "init.options");

            assertAll(
                    () -> assertEquals(Map.of("answered", OutcomeClass.Core.SUCCESS), kind.outcomes(step),
                            "the outcomes of a clarification"),
                    () -> assertEquals(Set.of("question_answer"), kind.awaitedEvents(step),
                            "the event the step awaits"));
        }

        @Test
        @DisplayName("every registered primitive is an action and a predicate atom, read once from the registry")
        void everyPrimitiveIsAnActionAndAnAtom() {
            var ids = InvariantFixtures.registry().ids();

            assertAll(
                    () -> assertEquals(Set.copyOf(ids),
                            Set.copyOf(dialect.actions().stream().map(Action::id).toList()),
                            "one action per registered primitive"),
                    () -> assertTrue(ids.stream().allMatch(id -> dialect.atom(id).isPresent()),
                            "one predicate atom per primitive"),
                    () -> assertEquals(Map.of("succeeded", OutcomeClass.Core.SUCCESS, "failed",
                                    OutcomeClass.Core.FAILURE, "cancelled", OutcomeClass.Core.INDETERMINATE),
                            dialect.action("test.build").orElseThrow().outcomes(), "the outcomes of an action"),
                    () -> assertTrue(dialect.action("test.capped").orElseThrow().boundsCycle(),
                            "a primitive with an attempt cap bounds a cycle"),
                    () -> assertFalse(dialect.action("test.build").orElseThrow().boundsCycle(),
                            "a primitive without a measure bounds none"),
                    () -> assertTrue(dialect.actions().stream().flatMap(action -> action.parameters().stream())
                                    .allMatch(ParameterDeclaration::optional),
                            "every action declares its parameters optional"));
        }

        @Test
        @DisplayName("declares every free parameter of an action optional, whatever its act requires")
        void actionParametersAreOptional() {
            var parameters = PlanDialect.create(new VerificationContext(TestPrimitives.registry(),
                    TestPrimitives.entityKinds(), QuestionClassRegistry.defaults(), SchemaRegistry.defaults(),
                    List.of(InvariantFixtures.entityUnit()))).action("test.choose").orElseThrow().parameters();

            assertAll(
                    () -> assertEquals(List.of("note", "comment"),
                            parameters.stream().map(ParameterDeclaration::name).toList(),
                            "the free parameters of test.choose"),
                    () -> assertTrue(parameters.stream().allMatch(ParameterDeclaration::optional),
                            "every free parameter is declared optional"));
        }

        @Test
        @DisplayName("the atom result is written by its keyword with a dotted field")
        void resultIsAnAliasWithADottedArgument() {
            var result = dialect.atomByAlias("result").orElseThrow();

            assertAll(
                    () -> assertEquals(Optional.of("field"), result.dottedArgument(), "the dotted argument of result"),
                    () -> assertEquals(List.of(new ParameterDeclaration("field", new ParameterType.TextType(null),
                            false)), result.arguments(), "the declared argument"),
                    () -> assertEquals(Optional.of("in_worktree"),
                            dialect.atomByAlias("in_worktree").flatMap(GuardAtom::alias),
                            "a keyword atom is its own alias"),
                    () -> assertEquals(Optional.empty(), dialect.atom("test.build").orElseThrow().alias(),
                            "a predicate has no alias"),
                    () -> assertEquals(Set.of(), result.reasonKeys(), "an atom of the dialect names no reason"));
        }
    }
}
