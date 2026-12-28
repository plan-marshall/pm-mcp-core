/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.ast;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.OutcomeClass;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The node model of the immutable tree (PM-IMPL-5, PM-WF-16): records copy the collections they are given, maps keep
 * declaration order, and the sealed hierarchies are closed.
 */
@EnableGeneratorController
@DisplayName("Node model of the tree")
class AstNodeModelTest {

    // static: any location is accepted and the records only carry it, so no assertion reads it
    private static final SourceLocation LOCATION = WorkflowGenerators.sourceLocations().next();

    private static final AtomicInteger UNIQUE = new AtomicInteger();

    /** @return a generated text that is unique within this class, for values a map or a list must keep apart */
    private static String text() {
        return WorkflowGenerators.identifiers(3, 8).next() + "-" + UNIQUE.incrementAndGet();
    }

    /**
     * @param count how many texts to yield
     * @return {@code count} distinct texts in descending order, so a copy that sorts the keys ascending must fail an
     *         order assertion
     */
    private static List<String> descendingTexts(int count) {
        var values = new TreeSet<>(Comparator.<String>reverseOrder());
        while (values.size() < count) {
            values.add(text());
        }
        return List.copyOf(values);
    }

    @Nested
    @DisplayName("Defensive copies")
    class DefensiveCopies {

        @Test
        @DisplayName("a list passed to a record is copied and cannot be changed through the accessor")
        void listIsCopied() {
            var first = text();
            var second = text();
            var values = new ArrayList<>(List.of(first, second));
            var enumOf = new ParamType.EnumOf(values);

            var extra = text();
            values.add(extra);
            var copied = enumOf.values();

            assertAll(
                    () -> assertEquals(List.of(first, second), copied, "the record copies the list it was given"),
                    () -> assertThrows(UnsupportedOperationException.class, () -> copied.add(extra),
                            "the copied list refuses a change"));
        }

        @Test
        @DisplayName("every list component of the records is copied")
        void everyListIsCopied() {
            var value = WorkflowGenerators.identifiers(1, 8).next();
            var strings = new ArrayList<>(List.of(value));
            var transitions = new ArrayList<>(List.of(transition(
                    WorkflowGenerators.identifiers(1, 8).next(), WorkflowGenerators.identifiers(1, 8).next())));
            var links = new ArrayList<LinkSpec>();
            var completions = new ArrayList<>(List.of(new StepCompletion(
                    WorkflowGenerators.identifiers(1, 8).next(), StepCompletionStatus.DONE, LOCATION)));
            var params = new ArrayList<ParamSpec>();

            var enumList = new CallValue.EnumList(strings);
            var quorum = new DecisionDeclaration.Quorum(strings, Generators.integers(1, 100).next(), LOCATION);
            var conditions = new ArrayList<>(List.of(new ConfigCondition(value, value)));
            var guard = new GuardSpec(new GuardExpr.InWorktree(), conditions);
            var interactive = new StateBehavior.InteractiveLinks(links);
            var auto = new StateBehavior.AutoStep(WorkflowGenerators.identifiers(1, 8).next(), transitions);
            var job = new StateBehavior.JobStep(WorkflowGenerators.identifiers(1, 8).next(), true, transitions);
            var modelJob = new StateBehavior.ModelJob(WorkflowGenerators.identifiers(1, 8).next(),
                    WorkflowGenerators.identifiers(1, 8).next(), null, null,
                    StateBehavior.AskForm.NONE, strings, transitions);
            var question = new StateBehavior.QuestionWait(WorkflowGenerators.identifiers(1, 8).next(), transitions);
            var outcome = new OutcomeTransition(WorkflowGenerators.identifiers(1, 8).next(),
                    WorkflowGenerators.identifiers(1, 8).next(), null, completions, LOCATION);
            var link = new LinkSpec(LinkRelation.NEXT, WorkflowGenerators.identifiers(1, 8).next(), LinkForm.NOOP, params,
                    null, new LinkAction.ExecutePrimitive(WorkflowGenerators.identifiers(1, 8).next()),
                    transitions, LOCATION);

            strings.add(WorkflowGenerators.identifiers(1, 8).next());
            conditions.clear();
            transitions.add(transition(WorkflowGenerators.identifiers(1, 8).next(),
                    WorkflowGenerators.identifiers(1, 8).next()));
            links.add(link);
            completions.clear();
            params.add(new ParamSpec(WorkflowGenerators.identifiers(1, 8).next(),
                    new ParamType.Int(null, null), false, LOCATION));

            assertAll(
                    () -> assertEquals(List.of(value), enumList.values(), "the enum list keeps the copied value"),
                    () -> assertEquals(List.of(value), quorum.roles(), "the quorum copies its roles"),
                    () -> assertEquals(List.of(new ConfigCondition(value, value)), guard.dependsOnConfig(),
                            "the guard copies its config inputs"),
                    () -> assertEquals(List.of(), interactive.links(), "the interactive state has no links"),
                    () -> assertEquals(1, auto.transitions().size(), "the auto step keeps one transition"),
                    () -> assertEquals(1, job.transitions().size(), "the job step keeps one transition"),
                    () -> assertEquals(List.of(value), modelJob.consultRoles(), "the model job copies its roles"),
                    () -> assertEquals(1, modelJob.transitions().size(), "the model job keeps one transition"),
                    () -> assertEquals(1, question.transitions().size(), "the question wait keeps a transition"),
                    () -> assertEquals(1, outcome.completions().size(), "the outcome copies one completion"),
                    () -> assertEquals(List.of(), link.freeParams(), "the link copies no free parameters"),
                    () -> assertEquals(1, link.transitions().size(), "the link keeps one transition"));
        }

        @Test
        @DisplayName("the unit lists of the instance inputs are copied and cannot be changed through the accessor")
        void instanceInputsAreCopied() {
            var unit = new InstanceInputs.UnitRef(WorkflowGenerators.identifiers(1, 8).next(), null,
                    WorkflowGenerators.identifiers(1, 8).next(), "default");
            var templates = new ArrayList<>(List.of(unit));
            var subUnits = new ArrayList<InstanceInputs.UnitRef>();
            var inputs = new InstanceInputs(WorkflowGenerators.identifiers(1, 8).next(), templates, subUnits,
                    new InstanceInputs.CompositionRules(WorkflowGenerators.identifiers(1, 8).next(),
                            WorkflowGenerators.identifiers(1, 8).next()),
                    WorkflowGenerators.identifiers(1, 8).next(), null, null);
            // "default" is the origin wire name, "plan" the composition event and "{}" the header JSON document
            var header = new InstanceHeader(WorkflowGenerators.identifiers(1, 8).next(),
                    Generators.integers(1, 100_000).next(), "plan", inputs, "{}");

            templates.clear();
            subUnits.add(unit);
            var copiedTemplates = header.inputs().templates();

            assertAll(
                    () -> assertEquals(List.of(unit), copiedTemplates, "the header copies the given templates"),
                    () -> assertEquals(List.of(), header.inputs().subUnits(), "the header copies no sub-units"),
                    () -> assertThrows(UnsupportedOperationException.class, () -> copiedTemplates.add(unit),
                            "the copied templates refuse a change"));
        }

        @Test
        @DisplayName("the collections of the definition are copied")
        void definitionCollectionsAreCopied() {
            var stateId = WorkflowGenerators.identifiers(1, 8).next();
            var migrations = new ArrayList<StateMigration>();
            var states = new LinkedHashMap<String, StateNode>();
            states.put(stateId, terminalState(stateId));
            var definition = definition(migrations, states);

            migrations.add(new StateMigration(WorkflowGenerators.identifiers(1, 8).next(), stateId, LOCATION));
            var addedStateId = text();
            states.put(addedStateId, terminalState(addedStateId));
            var copiedStates = definition.states();
            var copiedMigrations = definition.migrations();

            assertAll(
                    () -> assertEquals(List.of(), copiedMigrations, "the definition copies no migration"),
                    () -> assertEquals(List.of(stateId), List.copyOf(copiedStates.keySet()),
                            "the copied states keep only the declared one"),
                    () -> assertThrows(UnsupportedOperationException.class, copiedStates::clear,
                            "the copied states refuse a change"),
                    () -> assertThrows(UnsupportedOperationException.class, copiedMigrations::clear,
                            "the copied migrations refuse a change"));
        }

        @Test
        @DisplayName("the entries and exits of the frontmatter are copied and keep their order")
        void frontmatterListsAreCopied() {
            var review = new UnitFrontmatter.InterfaceElement(WorkflowGenerators.identifiers(1, 8).next(),
                    WorkflowGenerators.identifiers(1, 40).next());
            var repair = new UnitFrontmatter.InterfaceElement(WorkflowGenerators.identifiers(1, 8).next(), null);
            var done = new UnitFrontmatter.InterfaceElement(WorkflowGenerators.identifiers(1, 8).next(), null);
            var entries = new ArrayList<>(List.of(review, repair));
            var exits = new ArrayList<>(List.of(done));
            var frontmatter = frontmatter(entries, exits);

            entries.clear();
            exits.add(repair);
            var copiedEntries = frontmatter.entries();
            var copiedExits = frontmatter.exits();

            assertAll(
                    () -> assertEquals(List.of(review, repair), copiedEntries,
                            "the frontmatter copies the given entries"),
                    () -> assertEquals(List.of(done), copiedExits, "the frontmatter copies the given exits"),
                    () -> assertThrows(UnsupportedOperationException.class, copiedEntries::clear,
                            "the copied entries refuse a change"),
                    () -> assertThrows(UnsupportedOperationException.class, () -> copiedExits.add(done),
                            "the copied exits refuse a change"));
        }

        @Test
        @DisplayName("the reads and the inputs of the frontmatter are copied and keep their order")
        void frontmatterReadsAndInputsAreCopied() {
            var readsConfig = new ArrayList<>(List.of("project.review.currency", "local-config.mode"));
            var readsFact = new ArrayList<>(List.of("push_remote"));
            var pushMode = new InputDecl("push_mode", new InputType.Enumeration(List.of("push", "no_push")), false,
                    null, null, null, LOCATION);
            var inputs = new ArrayList<>(List.of(pushMode));
            var frontmatter = new UnitFrontmatter(WorkflowGenerators.identifiers(3, 100).next(),
                    WorkflowGenerators.identifiers(1, 100).next(), UnitType.SUBWORKFLOW, "workflow.default", List.of(),
                    List.of(), readsConfig, readsFact, inputs, List.of(), LocalDate.of(2026, 1, 15), "0.1.0", "plan-marshall",
                    null, LOCATION);

            readsConfig.clear();
            readsFact.add("other");
            inputs.clear();
            var copiedReads = frontmatter.readsConfig();
            var copiedFacts = frontmatter.readsFact();
            var copiedInputs = frontmatter.inputs();

            assertAll(
                    () -> assertEquals(List.of("project.review.currency", "local-config.mode"), copiedReads,
                            "the frontmatter copies the reads_config values"),
                    () -> assertEquals(List.of("push_remote"), copiedFacts,
                            "the frontmatter copies the reads_fact value"),
                    () -> assertEquals(List.of(pushMode), copiedInputs,
                            "the frontmatter copies the declared inputs"),
                    () -> assertThrows(UnsupportedOperationException.class, copiedReads::clear,
                            "the copied reads refuse a change"),
                    () -> assertThrows(UnsupportedOperationException.class, () -> copiedFacts.add("other"),
                            "the copied facts refuse a change"),
                    () -> assertThrows(UnsupportedOperationException.class, copiedInputs::clear,
                            "the copied inputs refuse a change"));
        }

        @Test
        @DisplayName("the entry bindings of the definition are copied and keep their order")
        void entryBindingsAreCopied() {
            var reviewState = text();
            var repairState = text();
            var states = new LinkedHashMap<String, StateNode>();
            states.put(reviewState, terminalState(reviewState));
            states.put(repairState, terminalState(repairState));
            var bindings = new LinkedHashMap<String, WorkflowDefinition.EntryBinding>();
            var keys = descendingTexts(2);
            var second = keys.get(0);
            var first = keys.get(1);
            bindings.put(second, new WorkflowDefinition.EntryBinding(repairState, LOCATION));
            bindings.put(first, new WorkflowDefinition.EntryBinding(reviewState, LOCATION));
            var definition = definition(bindings, states);

            bindings.put(WorkflowGenerators.identifiers(1, 8).next(),
                    new WorkflowDefinition.EntryBinding(reviewState, LOCATION));
            var copied = definition.entryBindings();

            assertAll(
                    () -> assertEquals(List.of(second, first), List.copyOf(copied.keySet()),
                            "the entry bindings keep the declaration order"),
                    () -> assertNull(definition.startState(), "a unit with entries declares no start state"),
                    () -> assertThrows(UnsupportedOperationException.class, copied::clear,
                            "the copied bindings refuse a change"));
        }
    }

    @Nested
    @DisplayName("Starting states")
    class StartingStates {

        @Test
        @DisplayName("a unit with a start state starts at it alone")
        void startStateAlone() {
            var stateId = WorkflowGenerators.identifiers(1, 8).next();
            var states = new LinkedHashMap<String, StateNode>();
            states.put(stateId, terminalState(stateId));

            var definition = definition(List.of(), states);

            assertEquals(List.of(stateId), definition.startingStates(),
                    "a start state is the only starting state");
        }

        @Test
        @DisplayName("a unit with entries starts at every entry-bound state once, in binding order")
        void entryBoundStates() {
            var reviewState = text();
            var repairState = text();
            var states = new LinkedHashMap<String, StateNode>();
            states.put(reviewState, terminalState(reviewState));
            states.put(repairState, terminalState(repairState));
            var bindings = new LinkedHashMap<String, WorkflowDefinition.EntryBinding>();
            var keys = descendingTexts(3);
            bindings.put(keys.get(0), new WorkflowDefinition.EntryBinding(repairState, LOCATION));
            bindings.put(keys.get(1), new WorkflowDefinition.EntryBinding(repairState, LOCATION));
            bindings.put(keys.get(2), new WorkflowDefinition.EntryBinding(reviewState, LOCATION));

            var definition = definition(bindings, states);

            assertEquals(List.of(repairState, reviewState), definition.startingStates(),
                    "every entry-bound state starts once, in order");
        }
    }

    @Nested
    @DisplayName("Invariants")
    class Invariants {

        // static: the 0..100 range keeps LOW below HIGH's 101..200, so the pair is always valid
        private static final Integer LOW = Generators.integers(0, 100).next();
        // static: drawn at least 101, HIGH stays above LOW, and the records only carry both
        private static final Integer HIGH = Generators.integers(101, 200).next();
        private static final @Nullable Integer NONE = null;

        static Stream<Arguments> singleBounds() {
            return Stream.of(
                    Arguments.of("text with the low bound alone", (Executable) () -> new ParamType.Text(LOW, NONE)),
                    Arguments.of("text with the high bound alone", (Executable) () -> new ParamType.Text(NONE, HIGH)),
                    Arguments.of("int with the low bound alone", (Executable) () -> new ParamType.Int(LOW, NONE)),
                    Arguments.of("int with the high bound alone", (Executable) () -> new ParamType.Int(NONE, HIGH)));
        }

        @Test
        @DisplayName("a call-site list refuses a value that occurs twice and names it")
        void enumListRefusesDuplicate() {
            var duplicate = WorkflowGenerators.identifiers(1, 8).next();
            var other = WorkflowGenerators.identifiers(1, 8).next();
            var values = List.of(duplicate, other, duplicate);

            var thrown = assertThrows(IllegalArgumentException.class, () -> new CallValue.EnumList(values),
                    "a duplicate call value is refused");

            assertTrue(thrown.getMessage().contains("'" + duplicate + "'"), "the refusal names the duplicate value");
        }

        @Test
        @DisplayName("an enum type refuses a value that occurs twice and names it")
        void enumOfRefusesDuplicate() {
            var duplicate = WorkflowGenerators.identifiers(1, 8).next();
            var other = WorkflowGenerators.identifiers(1, 8).next();
            var values = List.of(duplicate, other, duplicate);

            var thrown = assertThrows(IllegalArgumentException.class, () -> new ParamType.EnumOf(values),
                    "a duplicate enum value is refused");

            assertTrue(thrown.getMessage().contains("'" + duplicate + "'"), "the refusal names the duplicate value");
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("singleBounds")
        @DisplayName("a text or int type refuses a single bound")
        void singleBoundRefused(String shape, Executable construction) {
            assertThrows(IllegalArgumentException.class, construction, "a type with a single bound is refused");
        }

        @Test
        @DisplayName("a text or int type takes both bounds or none")
        void pairedBoundsAccepted() {
            var boundedText = new ParamType.Text(LOW, HIGH);
            var freeText = new ParamType.Text(NONE, NONE);
            var boundedInt = new ParamType.Int(LOW, HIGH);
            var freeInt = new ParamType.Int(NONE, NONE);

            assertAll(
                    () -> assertEquals(LOW, boundedText.minLength(), "the bounded text keeps the low bound"),
                    () -> assertEquals(HIGH, boundedText.maxLength(), "the bounded text keeps the high bound"),
                    () -> assertNull(freeText.minLength(), "a free text keeps no least length"),
                    () -> assertNull(freeText.maxLength(), "a free text keeps no greatest length"),
                    () -> assertEquals(LOW, boundedInt.min(), "the bounded int keeps the low bound"),
                    () -> assertEquals(HIGH, boundedInt.max(), "the bounded int keeps the high bound"),
                    () -> assertNull(freeInt.min(), "a free int keeps no least value"),
                    () -> assertNull(freeInt.max(), "a free int keeps no greatest value"));
        }
    }

    @Nested
    @DisplayName("Absent components")
    class AbsentComponents {

        @Test
        @DisplayName("the instance inputs keep a null footprint digest, providers digest and unit file")
        void instanceInputsKeepNull() {
            var unit = new InstanceInputs.UnitRef(text(), null, text(), "default");
            var inputs = new InstanceInputs(text(), List.of(unit), List.of(),
                    new InstanceInputs.CompositionRules(text(), text()), text(), null, null);

            assertAll(
                    () -> assertNull(unit.file(), "a unit reference without a file keeps null"),
                    () -> assertNull(inputs.realizedFootprintDigest(), "an absent footprint digest stays null"),
                    () -> assertNull(inputs.providersDigest(), "an absent providers digest stays null"));
        }

        @Test
        @DisplayName("a link and a transition keep a null guard")
        void linkAndTransitionKeepNullGuard() {
            var transition = transition(text(), text());
            var link = new LinkSpec(LinkRelation.NEXT, text(), LinkForm.NOOP, List.of(), null,
                    new LinkAction.ExecutePrimitive(text()), List.of(transition), LOCATION);

            assertAll(
                    () -> assertNull(link.guard(), "a link without a guard keeps a null guard"),
                    () -> assertNull(transition.resultGuard(), "a transition without a guard keeps null"));
        }

        @Test
        @DisplayName("a task state and a call keep their null role, primitives and entry")
        void behavioursKeepNull() {
            var roleEach = new StateBehavior.ModelJob(text(), null, null, text(), StateBehavior.AskForm.NONE,
                    List.of(), List.of());
            var call = new StateBehavior.SubWorkflowCall(text(), null, Map.of(), List.of());

            assertAll(
                    () -> assertNull(roleEach.roleName(), "a role each state keeps a null role name"),
                    () -> assertNull(roleEach.fanOutPrimitiveId(), "a state without each keeps null fan-out"),
                    () -> assertNotNull(roleEach.rolesPrimitiveId(), "the role each primitive is kept present"),
                    () -> assertNull(call.entry(), "a call that names no entry keeps a null entry"));
        }

        @Test
        @DisplayName("a state keeps a null terminal outcome, skill and facts primitive")
        void stateKeepsNull() {
            var state = new StateNode(text(), null, null, null, null, new StateBehavior.InteractiveLinks(List.of()),
                    LOCATION);

            assertAll(
                    () -> assertNull(state.terminalOutcome(), "a non-terminal state keeps a null outcome"),
                    () -> assertNull(state.skillPath(), "a state without a skill keeps a null skill"),
                    () -> assertNull(state.factsPrimitiveId(), "a state without facts keeps null facts"));
        }

        @Test
        @DisplayName("a frontmatter keeps a null signature and a null element description")
        void frontmatterKeepsNull() {
            var element = new UnitFrontmatter.InterfaceElement(text(), null);
            var frontmatter = frontmatter(List.of(element), List.of());

            assertAll(
                    () -> assertNull(element.description(), "an element without description keeps null"),
                    () -> assertNull(frontmatter.signature(), "an unsigned frontmatter keeps a null signature"));
        }

        @Test
        @DisplayName("a definition keeps a null result schema, instance and start state and starts at no state")
        void definitionKeepsNull() {
            var stateId = text();
            var states = new LinkedHashMap<String, StateNode>();
            states.put(stateId, terminalState(stateId));

            var definition = definition(Map.of(), states);

            assertAll(
                    () -> assertNull(definition.resultSchema(), "a unit without result keeps a null schema"),
                    () -> assertNull(definition.instance(), "a unit without instance line keeps null"),
                    () -> assertNull(definition.startState(), "a unit without start keeps a null start state"),
                    () -> assertEquals(List.of(), definition.startingStates(),
                            "a null start state adds no starting state"));
        }
    }

    @Nested
    @DisplayName("Declaration order of maps")
    class MapOrder {

        @Test
        @DisplayName("the states of a definition keep the order in which they were declared")
        void statesKeepOrder() {
            var ids = descendingTexts(4);
            var states = new LinkedHashMap<String, StateNode>();
            for (var id : ids) {
                states.put(id, terminalState(id));
            }

            var definition = definition(List.of(), states);

            assertEquals(ids, List.copyOf(definition.states().keySet()),
                    "the states keep the declaration order");
        }

        @Test
        @DisplayName("the parameter bindings of a call and the bound arguments of a frame keep their order")
        void bindingsKeepOrder() {
            // fixed and deliberately unsorted: a sorted copy must fail the order assertion
            var z = "z";
            var a = "a";
            var m = "m";
            var entry = text();
            var bindings = new LinkedHashMap<String, CallValue>();
            bindings.put(z, new CallValue.IntValue(Generators.integers(0, 1_000).next()));
            bindings.put(a, new CallValue.EnumValue(text()));
            bindings.put(m, new CallValue.EnumList(List.of(text(), text())));

            var call = new StateBehavior.SubWorkflowCall(WorkflowGenerators.identifiers(1, 8).next(), null,
                    bindings, List.of());
            var frame = new CallFrame(WorkflowGenerators.identifiers(1, 8).next(), WorkflowGenerators.identifiers(1, 8).next(),
                    WorkflowGenerators.identifiers(1, 8).next(), entry, bindings, Map.of(), null, null,
                    "2026-01-01T00:00:00Z");
            var boundArgs = frame.boundArgs();

            assertAll(
                    () -> assertEquals(entry, frame.entry(), "the frame keeps its entry value"),
                    () -> assertEquals(List.of(z, a, m), List.copyOf(call.paramBindings().keySet()),
                            "the call keeps the binding order"),
                    () -> assertEquals(List.of(z, a, m), List.copyOf(boundArgs.keySet()),
                            "the frame keeps the binding order"),
                    () -> assertThrows(UnsupportedOperationException.class, boundArgs::clear,
                            "the bound arguments refuse a change"));
        }
    }

    @Nested
    @DisplayName("Closed hierarchies")
    class ClosedHierarchies {

        @Test
        @DisplayName("a switch over every behaviour of a state needs no default")
        void stateBehaviorIsClosed() {
            List<StateBehavior> behaviors = List.of(
                    new StateBehavior.InteractiveLinks(List.of()),
                    new StateBehavior.AutoStep(WorkflowGenerators.identifiers(1, 8).next(), List.of()),
                    new StateBehavior.JobStep(WorkflowGenerators.identifiers(1, 8).next(), false, List.of()),
                    new StateBehavior.ModelJob(WorkflowGenerators.identifiers(1, 8).next(), null,
                            null, WorkflowGenerators.identifiers(1, 8).next(),
                            StateBehavior.AskForm.NONE, List.of(), List.of()),
                    new StateBehavior.SubWorkflowCall(WorkflowGenerators.identifiers(1, 8).next(),
                            WorkflowGenerators.identifiers(1, 8).next(), Map.of(), List.of()),
                    new StateBehavior.QuestionWait(WorkflowGenerators.identifiers(1, 8).next(), List.of()),
                    new StateBehavior.TerminalState());

            var kinds = behaviors.stream().map(AstNodeModelTest::kind).toList();

            // the labels are this switch's own vocabulary, not product data
            assertEquals(List.of("links", "auto", "job", "llm", "call", "question", "terminal"), kinds,
                    "the behaviour labels equal the pinned list");
        }

        @Test
        @DisplayName("a switch over every guard expression needs no default")
        void guardExprIsClosed() {
            var predicate = WorkflowGenerators.identifiers(1, 8).next();
            var expr = new GuardExpr.Or(
                    new GuardExpr.And(new GuardExpr.InWorktree(), new GuardExpr.Not(new GuardExpr.HasOpenFindings())),
                    new GuardExpr.And(new GuardExpr.AllTasksCompleted(), new GuardExpr.CustomPredicate(predicate)));

            assertEquals("((in_worktree and not has_open_findings) or (all_tasks_completed and predicate:" + predicate
                    + "))",
                    render(expr), "the guard expression renders its operands");
        }

        @Test
        @DisplayName("a switch over every parameter type needs no default")
        void paramTypeIsClosed() {
            var schemaName = WorkflowGenerators.identifiers(1, 8).next();
            List<ParamType> types = List.of(
                    new ParamType.Text(Generators.integers(0, 10).next(), Generators.integers(11, 100).next()),
                    new ParamType.Int(Generators.integers(0, 10).next(), Generators.integers(11, 100).next()),
                    new ParamType.EnumOf(List.of(text(), text())),
                    new ParamType.SchemaRef(schemaName),
                    new ParamType.ListOf(new ParamType.EnumOf(List.of(WorkflowGenerators.identifiers(1, 8).next()))));

            var names = types.stream().map(AstNodeModelTest::name).toList();

            assertEquals(List.of("text", "int", "enum", "schema[" + schemaName + "]", "list<enum>"), names,
                    "the parameter type names equal the pinned list");
        }

        @Test
        @DisplayName("a switch over every call value needs no default")
        void callValueIsClosed() {
            var value = WorkflowGenerators.identifiers(1, 8).next();
            var number = Generators.integers(0, 1_000).next();
            var first = text();
            var second = text();
            List<CallValue> values = List.of(new CallValue.EnumValue(value), new CallValue.IntValue(number),
                    new CallValue.EnumList(List.of(first, second)));

            var rendered = values.stream().map(AstNodeModelTest::render).toList();

            assertEquals(List.of(value, Integer.toString(number), "[" + first + ", " + second + "]"), rendered,
                    "the rendered call values equal the pinned list");
        }

        @Test
        @DisplayName("a switch over every decision declaration needs no default")
        void decisionDeclarationIsClosed() {
            var firstRole = WorkflowGenerators.identifiers(1, 8).next();
            var secondRole = WorkflowGenerators.identifiers(1, 8).next();
            var score = Generators.integers(1, 100).next();
            List<DecisionDeclaration> declarations = List.of(new DecisionDeclaration.Ask(LOCATION),
                    new DecisionDeclaration.Quorum(List.of(firstRole, secondRole), score, LOCATION));

            var rendered = declarations.stream().map(AstNodeModelTest::render).toList();

            assertAll(
                    () -> assertEquals(
                            List.of("ask", "quorum(" + firstRole + ", " + secondRole + ", " + score + ")"), rendered,
                            "the rendered declarations equal the pinned list"),
                    () -> assertEquals(List.of(LOCATION, LOCATION),
                            declarations.stream().map(DecisionDeclaration::location).toList(),
                            "each declaration carries its location"));
        }

        @Test
        @DisplayName("a declaration carries its value and the line it was read at")
        void valueDeclarationCarriesLocation() {
            var value = Generators.integers(0, 100_000).next();
            var declaration = new ValueDeclaration(new CallValue.IntValue(value), LOCATION);

            assertAll(
                    () -> assertEquals(new CallValue.IntValue(value), declaration.value(),
                            "the declaration carries its value"),
                    () -> assertEquals(LOCATION, declaration.location(), "the declaration carries its location"));
        }

        @Test
        @DisplayName("a switch over every guard result needs no default and keeps the reason")
        void guardResultIsClosed() {
            var reason = WorkflowGenerators.identifiers(1, 40).next();
            List<GuardResult> results = List.of(new GuardResult.Held(), new GuardResult.NotHeld(),
                    new GuardResult.CouldNotEvaluate(reason));

            var rendered = results.stream().map(AstNodeModelTest::render).toList();

            assertEquals(List.of("held", "not_held", "could_not_evaluate(" + reason + ")"), rendered,
                    "the rendered guard results equal the pinned list");
        }

        @Test
        @DisplayName("the link action is a primitive run")
        void linkActionIsClosed() {
            var primitiveId = WorkflowGenerators.identifiers(1, 8).next();
            LinkAction action = new LinkAction.ExecutePrimitive(primitiveId);

            var primitive = switch (action) {
                case LinkAction.ExecutePrimitive execute -> execute.primitiveId();
            };

            assertEquals(primitiveId, primitive, "the primitive action carries its id");
        }
    }

    @Nested
    @DisplayName("Enumerations")
    class Enumerations {

        @Test
        @DisplayName("the origins of a unit are default, machine and project")
        void unitOrigins() {
            var names = Arrays.stream(UnitOrigin.values()).map(Enum::name).toList();

            assertEquals(List.of("DEFAULT", "MACHINE", "PROJECT"), names,
                    "the unit origin names equal the pinned list");
        }

        @Test
        @DisplayName("a step is completed as done, skipped, failed or waived")
        void stepCompletionStatuses() {
            var names = Arrays.stream(StepCompletionStatus.values()).map(Enum::name).toList();

            assertEquals(List.of("DONE", "SKIPPED", "FAILED", "WAIVED"), names,
                    "the completion statuses are the four states");
        }

        @Test
        @DisplayName("a terminal outcome carries the outcome class of pm-core")
        void terminalOutcomeCarriesClass() {
            var outcomeId = WorkflowGenerators.identifiers(1, 8).next();
            var outcome = new TerminalOutcome(outcomeId, OutcomeClass.STEPPED_OUT);

            assertAll(
                    () -> assertEquals(outcomeId, outcome.id(), "the terminal outcome keeps the id"),
                    () -> assertEquals(OutcomeClass.STEPPED_OUT, outcome.outcomeClass(),
                            "the terminal outcome keeps its class"));
        }
    }

    private static OutcomeTransition transition(String outcome, String target) {
        return new OutcomeTransition(outcome, target, null, List.of(), LOCATION);
    }

    private static StateNode terminalState(String id) {
        return new StateNode(id, new TerminalOutcome(id, OutcomeClass.SUCCESS), null, null, null,
                new StateBehavior.TerminalState(), LOCATION);
    }

    private static UnitFrontmatter frontmatter(List<UnitFrontmatter.InterfaceElement> entries,
            List<UnitFrontmatter.InterfaceElement> exits) {
        // "workflow.default" is a product icon id, "0.1.0" a release version, "plan-marshall" the compiled-in author
        return new UnitFrontmatter(WorkflowGenerators.identifiers(3, 100).next(),
                WorkflowGenerators.identifiers(1, 100).next(), UnitType.WORKFLOW, "workflow.default", entries, exits,
                LocalDate.of(Generators.integers(2000, 2030).next(), Generators.integers(1, 12).next(),
                        Generators.integers(1, 28).next()),
                "0.1.0", "plan-marshall", null, LOCATION);
    }

    private static WorkflowDefinition definition(List<StateMigration> migrations,
            Map<String, StateNode> states) {
        return new WorkflowDefinition(frontmatter(List.of(), List.of()),
                WorkflowGenerators.identifiers(1, 8).next(), Generators.integers(1, 100).next(), WorkflowScope.PLAN,
                null, null, Map.of(), Map.of(), 1, UnitOrigin.DEFAULT, Map.of(),
                states.keySet().iterator().next(), Map.of(), migrations, states, LOCATION);
    }

    private static WorkflowDefinition definition(Map<String, WorkflowDefinition.EntryBinding> entryBindings,
            Map<String, StateNode> states) {
        return new WorkflowDefinition(frontmatter(List.of(), List.of()),
                WorkflowGenerators.identifiers(1, 8).next(), Generators.integers(1, 100).next(), WorkflowScope.SUBWORKFLOW,
                null, null, Map.of(), Map.of(), 1, UnitOrigin.DEFAULT,
                Map.of(), null, entryBindings, List.of(), states, LOCATION);
    }

    private static String kind(StateBehavior behavior) {
        return switch (behavior) {
            case StateBehavior.InteractiveLinks _ -> "links";
            case StateBehavior.AutoStep _ -> "auto";
            case StateBehavior.JobStep _ -> "job";
            case StateBehavior.ModelJob _ -> "llm";
            case StateBehavior.SubWorkflowCall _ -> "call";
            case StateBehavior.QuestionWait _ -> "question";
            case StateBehavior.TerminalState _ -> "terminal";
        };
    }

    private static String render(GuardExpr expr) {
        return switch (expr) {
            case GuardExpr.InWorktree _ -> "in_worktree";
            case GuardExpr.HasOpenFindings _ -> "has_open_findings";
            case GuardExpr.AllTasksCompleted _ -> "all_tasks_completed";
            case GuardExpr.CustomPredicate predicate -> "predicate:" + predicate.primitiveId();
            case GuardExpr.And and -> "(" + render(and.left()) + " and " + render(and.right()) + ")";
            case GuardExpr.Or or -> "(" + render(or.left()) + " or " + render(or.right()) + ")";
            case GuardExpr.Not not -> "not " + render(not.operand());
        };
    }

    private static String name(ParamType type) {
        return switch (type) {
            case ParamType.Text _ -> "text";
            case ParamType.Secret _ -> "secret";
            case ParamType.Int _ -> "int";
            case ParamType.EnumOf _ -> "enum";
            case ParamType.SchemaRef schema -> "schema[" + schema.schemaName() + "]";
            case ParamType.ListOf list -> "list<" + name(list.elementType()) + ">";
        };
    }

    private static String render(CallValue value) {
        return switch (value) {
            case CallValue.EnumValue enumValue -> enumValue.value();
            case CallValue.IntValue intValue -> Integer.toString(intValue.value());
            case CallValue.EnumList list -> list.values().toString();
            case CallValue.SlotRef slotRef -> "slot." + slotRef.name();
        };
    }

    private static String render(DecisionDeclaration declaration) {
        return switch (declaration) {
            case DecisionDeclaration.Ask _ -> "ask";
            case DecisionDeclaration.Quorum quorum ->
                "quorum(" + String.join(", ", quorum.roles()) + ", " + quorum.score() + ")";
        };
    }

    private static String render(GuardResult result) {
        return switch (result) {
            case GuardResult.Held _ -> "held";
            case GuardResult.NotHeld _ -> "not_held";
            case GuardResult.CouldNotEvaluate couldNot -> "could_not_evaluate(" + couldNot.reason() + ")";
        };
    }
}
