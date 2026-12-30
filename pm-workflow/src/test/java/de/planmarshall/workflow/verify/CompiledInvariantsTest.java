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

import static de.planmarshall.workflow.verify.InvariantFixtures.ADJUDICATION_FILE;
import static de.planmarshall.workflow.verify.InvariantFixtures.GIT_FILE;
import static de.planmarshall.workflow.verify.InvariantFixtures.PLAN_UNIT;
import static de.planmarshall.workflow.verify.InvariantFixtures.REMEDIATION_FILE;
import static de.planmarshall.workflow.verify.InvariantFixtures.REPLAN_FILE;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.ast.InputDecl;
import de.planmarshall.workflow.ast.Phase;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.finalize.FinalizePipelineValidator;
import de.planmarshall.workflow.finalize.FinalizeStepDescriptor;
import de.planmarshall.workflow.finalize.FinalizeStepDescriptor.LaneClass;
import de.planmarshall.workflow.finalize.PipelineViolation;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;
import de.planmarshall.workflow.verify.InvariantFixtures.Mutation;

/**
 * The compiled invariants of the project-owned units (PM-IMPL-5, PM-WF-16), over the units of
 * {@code unit-fixtures/defaults/}, which are written for the tests and never copied from the shipped content.
 * <p>
 * Every passing unit passes the static verifier and every invariant against itself as default unit. Every invariant
 * has one refusing case: the passing source with one named mutation, refused with the invariant at the file and line
 * of the offending node. For the invariants with a named hook the refusing case breaks the tree-checkable part.
 */
@EnableGeneratorController
@DisplayName("CompiledInvariants")
class CompiledInvariantsTest {

    private static final String INIT_FILE = "init.pmwf";
    private static final String REFINE_FILE = "refine.pmwf";
    private static final String OUTLINE_FILE = "outline.pmwf";
    private static final String PLAN_FILE = "plan.pmwf";
    private static final String PHASE_FOUR_FILE = "phase-4-plan.pmwf";
    private static final String EXECUTE_FILE = "execute.pmwf";
    private static final String FINALIZE_FILE = "finalize.pmwf";
    private static final String LANDING_FILE = "landing-pull-request.pmwf";
    private static final String METHOD_FILE = "method-test-first.pmwf";
    private static final String ASKING_FILE = "ask-every-phase.pmwf";

    /** The completion of the branch cleanup as the finalize fixture writes it. */
    private static final String CLEANUP_COMPLETION = "            completes default:branch-cleanup as done";

    /** The header of the plan unit, where a violation of the unit as a whole is located. */
    private static final String PLAN_HEADER = "workflow plan version 1 format 1";

    /** The lane of a template, unknown, which {@code ProjectUnitLoader} checks a project unit with. */
    private static final @Nullable String UNKNOWN_LANE = null;

    private static final Map<InvariantId, RefusingCase> CASES = refusingCases();

    private static List<PipelineFinding> pipelineOf(WorkflowDefinition unit, List<FinalizeStepDescriptor> roster) {
        return PLAN_UNIT.equals(unit.id()) ? PipelineViolation.findings(FinalizePipelineValidator.validate(roster))
                : List.of();
    }

    private static List<InvariantViolation> violationsOf(Map<String, WorkflowDefinition> units) {
        var found = new ArrayList<InvariantViolation>();
        for (var unit : units.values()) {
            var rules = InvariantFixtures.validator().verify(unit);
            found.addAll(InvariantFixtures.invariants().check(unit, units.values(), rules,
                    pipelineOf(unit, InvariantFixtures.defaultRoster()), UNKNOWN_LANE));
        }
        return found;
    }

    @Nested
    @DisplayName("Passing units")
    class PassingUnits {

        static List<String> unitIds() {
            return List.copyOf(InvariantFixtures.defaultUnits().keySet());
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("unitIds")
        @DisplayName("every passing unit passes the static verifier, Rules 1-12")
        void passesVerifier(String unitId) {
            var unit = InvariantFixtures.defaultUnits().get(unitId);

            var result = InvariantFixtures.validator().verify(unit);

            assertEquals(List.of(), result.violations(), "the default unit has no violation");
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("unitIds")
        @DisplayName("every passing unit, read as a project unit, satisfies every invariant against its default unit")
        void passesInvariants(String unitId) {
            var unit = InvariantFixtures.units(InvariantFixtures.sources(), UnitOrigin.PROJECT).get(unitId);
            var rules = InvariantFixtures.validator().verify(unit);

            var found = InvariantFixtures.invariants().check(unit, rules,
                    pipelineOf(unit, InvariantFixtures.defaultRoster()), UNKNOWN_LANE);

            assertEquals(List.of(), found, "the passing unit violates no invariant");
        }

        @Test
        @DisplayName("the default roster of the tests passes the finalize pipeline validator")
        void defaultRosterPasses() {
            assertEquals(List.of(), FinalizePipelineValidator.validate(InvariantFixtures.defaultRoster()),
                    "the default roster passes the finalize pipeline");
        }

        @Test
        @DisplayName("the passing units are the plan unit, its seven phase units, the four project-ownable"
                + " sub-workflows and the three axis-variant defaults")
        void unitSet() {
            assertAll(
                    () -> assertEquals(InvariantFixtures.sources().keySet().stream()
                                    .map(InvariantFixtures::unitOf).toList(), unitIds(),
                            "the passing units are the fixture inventory in order"),
                    () -> assertEquals(PLAN_UNIT, unitIds().getFirst(), "the plan unit is the first unit"));
        }

        @Test
        @DisplayName("the plan unit calls the seven phase sub-workflows, in phase order, at the entry its call state"
                + " names")
        void planUnitCallsThePhases() {
            var plan = InvariantFixtures.defaultUnits().get(PLAN_UNIT);
            var phases = plan.states().values().stream()
                    .map(StateNode::behavior)
                    .filter(StateBehavior.SubWorkflowCall.class::isInstance)
                    .map(behavior -> ((StateBehavior.SubWorkflowCall) behavior).subWorkflowId())
                    .distinct()
                    .toList();

            assertAll(
                    () -> assertEquals(Phase.unitIds(), phases, "the plan unit calls every phase in order"),
                    () -> assertEquals("phases.init", plan.startState(), "the plan unit starts at phases.init"));
        }

        @Test
        @DisplayName("the plan unit declares no phase and no state declares one; the phase is the phase unit on the"
                + " call stack")
        void noStateDeclaresAPhase() {
            var entry = InvariantFixtures.defaultUnits().get("phase-4-plan");

            assertAll(
                    () -> assertEquals(Optional.of(Phase.PLAN), Phase.ofUnit(entry.id()),
                            "the plan phase unit is phase plan"),
                    () -> assertEquals(Optional.empty(), Phase.ofUnit(PLAN_UNIT),
                            "the plan unit itself declares no phase"),
                    () -> assertEquals(Optional.of(Phase.EXECUTE), Phase.ofCallState("phases.execute"),
                            "the execute call state names phase execute"),
                    () -> assertEquals(Optional.of(Phase.FINALIZE), Phase.ofCallState("phases.finalize"),
                            "the finalize call state names phase finalize"));
        }
    }

    @Nested
    @DisplayName("The cleanup on the merge outcomes")
    class CleanupOnTheMergeOutcomes {

        @Test
        @DisplayName("a merge transition on pr_merged that does not complete the cleanup is reported")
        void prMergedWithoutTheCleanupIsReported() {
            var mutation = new Mutation("the pr_merged outcome without the cleanup", FINALIZE_FILE,
                    "        pr_merged -> finalize.land\n" + CLEANUP_COMPLETION,
                    "        pr_merged -> finalize.land");
            var unit = InvariantFixtures.mutatedUnit(mutation);
            var rules = InvariantFixtures.validator().verify(unit);
            var expectedLine = InvariantFixtures.lineOf(mutation.applied(), "pr_merged -> finalize.land");

            var found = InvariantFixtures.invariants().check(unit, rules, List.of(), UNKNOWN_LANE);

            assertAll("the pr_merged outcome owes the cleanup",
                    () -> assertTrue(found.stream().anyMatch(violation -> violation.id() == InvariantId.INV_FIN_6
                                    && "finalize.merge".equals(violation.stateId())
                                    && violation.location().line() == expectedLine),
                            "INV-FIN-6 reports the pr_merged transition"));
        }

        @Test
        @DisplayName("a merge transition on merged that does not complete the cleanup is reported")
        void mergedWithoutTheCleanupIsReported() {
            var mutation = new Mutation("the merged outcome without the cleanup", FINALIZE_FILE,
                    "\n        merged -> finalize.land\n" + CLEANUP_COMPLETION,
                    "\n        merged -> finalize.land");
            var unit = InvariantFixtures.mutatedUnit(mutation);
            var rules = InvariantFixtures.validator().verify(unit);
            var expectedLine = InvariantFixtures.lineOf(mutation.applied(),
                    "        merged -> finalize.land\n        pr_merged");

            var found = InvariantFixtures.invariants().check(unit, rules, List.of(), UNKNOWN_LANE);

            assertAll("the merged outcome owes the cleanup",
                    () -> assertTrue(found.stream().anyMatch(violation -> violation.id() == InvariantId.INV_FIN_6
                                    && "finalize.merge".equals(violation.stateId())
                                    && violation.location().line() == expectedLine),
                            "INV-FIN-6 reports the merged transition"));
        }

        @Test
        @DisplayName("a merge transition on pr_merged that completes the cleanup passes beside the merged one")
        void prMergedWithTheCleanupPasses() {
            var unit = InvariantFixtures.defaultUnits().get("phase-6-finalize");
            var rules = InvariantFixtures.validator().verify(unit);

            var found = InvariantFixtures.invariants().check(unit, rules, List.of(), UNKNOWN_LANE);

            assertAll("the pr_merged edge completes the cleanup",
                    () -> assertTrue(InvariantFixtures.read(FINALIZE_FILE).contains("pr_merged -> finalize.land"),
                            "the fixture carries the pr_merged transition"),
                    () -> assertEquals(List.of(), found.stream()
                                    .filter(violation -> violation.id() == InvariantId.INV_FIN_6).toList(),
                            "INV-FIN-6 accepts the pr_merged transition"),
                    () -> assertTrue(InvariantFixtures.read(FINALIZE_FILE)
                                    .contains("\n        merged -> finalize.land\n" + CLEANUP_COMPLETION),
                            "the fixture keeps the merged transition's completion"));
        }

        @Test
        @DisplayName("an edge into a delivery terminal outside the archive plan is still reported")
        void deliveryTerminalOutsideTheArchivePlan() {
            var mutation = new Mutation("a delivery terminal entered without the archive plan", FINALIZE_FILE,
                    "done -> finalize.archive-plan\n            completes default:emit-landing as done",
                    "done -> completed\n            completes default:emit-landing as done");
            var unit = InvariantFixtures.mutatedUnit(mutation);
            var rules = InvariantFixtures.validator().verify(unit);
            var expectedLine = InvariantFixtures.lineOf(mutation.applied(), "done -> completed");

            var found = InvariantFixtures.invariants().check(unit, rules, List.of(), UNKNOWN_LANE);

            assertAll("the delivery terminal is reported",
                    () -> assertTrue(found.stream().anyMatch(violation -> violation.id() == InvariantId.INV_FIN_6
                                    && "finalize.land".equals(violation.stateId())
                                    && violation.location().line() == expectedLine),
                            "INV-FIN-6 reports the delivery-terminal edge"));
        }
    }

    @Nested
    @DisplayName("Budget parameters")
    class BudgetParameters {

        @Test
        @DisplayName("are the parameters of the remediation contract but its actions, the set INV-REM-5 caps")
        void contractParameters() {
            var unit = InvariantFixtures.defaultUnits().get("remediation.qgate-findings");
            var declared = unit.frontmatter().inputs().stream().map(InputDecl::name)
                    .filter(name -> !RemediationInvariants.ACTIONS.equals(name)).collect(Collectors.toSet());

            assertAll(
                    () -> assertEquals(Set.of("retry_budget", "fix_budget"),
                            CompiledInvariants.remediationBudgetParameters(),
                            "the two budget parameters of the contract"),
                    () -> assertEquals(declared, CompiledInvariants.remediationBudgetParameters(),
                            "the declared inputs are exactly those parameters"),
                    () -> assertEquals(RemediationInvariants.BUDGET_CAPS.keySet(),
                            CompiledInvariants.remediationBudgetParameters(),
                            "the caps of the remediation contract are the parameters"));
        }

        @Test
        @DisplayName("cannot be changed by a caller")
        void unmodifiable() {
            var parameters = CompiledInvariants.remediationBudgetParameters();
            var budget = WorkflowGenerators.identifiers(1, 8).next();

            assertThrows(UnsupportedOperationException.class, () -> parameters.add(budget),
                    "the budget parameters cannot be changed by a caller");
        }
    }

    @Nested
    @DisplayName("Refusing units")
    class RefusingUnits {

        @ParameterizedTest(name = "{0}")
        @EnumSource(InvariantId.class)
        @DisplayName("one refusing unit per invariant names the invariant, the file and the line")
        void refuses(InvariantId id) {
            var refusing = CASES.get(id);
            var units = refusing.units();
            var expectedLine = InvariantFixtures.lineOf(refusing.anchorText(), refusing.anchor());

            var found = new ArrayList<InvariantViolation>();
            for (var unit : units.values()) {
                var rules = InvariantFixtures.validator().verify(unit);
                found.addAll(InvariantFixtures.invariants().check(unit, units.values(), rules,
                        pipelineOf(unit, refusing.projectRoster()), UNKNOWN_LANE));
            }

            assertTrue(found.stream().anyMatch(violation -> violation.id() == id
                            && refusing.anchorFile().equals(violation.location().resourceName())
                            && violation.location().line() == expectedLine),
                    "the invariant is reported at its anchor line");
        }

        @Test
        @DisplayName("a budget input declared optional is refused by INV-REM-1")
        void optionalBudgetRefused() {
            var units = InvariantFixtures.mutatedUnits(UnitOrigin.PROJECT, List.of(new Mutation("an optional budget",
                    REMEDIATION_FILE, "input: retry_budget\ninput_type: int[0..5]",
                    "input: retry_budget\ninput_type: int[0..5]?")));

            var found = new ArrayList<InvariantViolation>();
            for (var unit : units.values()) {
                var rules = InvariantFixtures.validator().verify(unit);
                found.addAll(InvariantFixtures.invariants().check(unit, units.values(), rules,
                        pipelineOf(unit, InvariantFixtures.defaultRoster()), UNKNOWN_LANE));
            }

            assertTrue(found.stream().anyMatch(violation -> violation.id() == InvariantId.INV_REM_1
                            && violation.message().contains("retry_budget")),
                    "the optional budget is refused by INV-REM-1");
        }

        @Test
        @DisplayName("a unit without init.options is refused by INV-INIT-1")
        void missingOperatorWaitRefused() {
            var units = InvariantFixtures.mutatedUnits(UnitOrigin.PROJECT, List.of(new Mutation(
                    "without the operator wait of the init phase", INIT_FILE, """
                    state init.classify
                        auto test.classify
                            proceed -> init.stamp
                            unclear -> init.options
                    
                    state init.options
                        question clarification
                            answered -> init.classify
                    """, """
                    state init.classify
                        auto test.classify
                            proceed -> init.stamp
                            unclear -> init.stamp
                    """)));

            var found = violationsOf(units);

            assertTrue(found.stream().anyMatch(violation -> violation.id() == InvariantId.INV_INIT_1
                            && violation.message().contains("the state 'init.options' of the default unit is missing")),
                    "the missing operator wait is refused by INV-INIT-1");
        }

        @Test
        @DisplayName("an init.options outside a question state is refused by INV-INIT-1")
        void operatorWaitOutsideAQuestionStateRefused() {
            var units = InvariantFixtures.mutatedUnits(UnitOrigin.PROJECT, List.of(new Mutation(
                    "the operator wait as an operator link", INIT_FILE, """
                    state init.options
                        question clarification
                            answered -> init.classify
                    """, """
                    state init.options
                        link next proceed ()
                            do test.proceed
                                set -> init.stamp
                    """)));

            var found = violationsOf(units);

            assertTrue(found.stream().anyMatch(violation -> violation.id() == InvariantId.INV_INIT_1
                            && violation.message().contains("routes 'set' to 'init.stamp'")),
                    "the operator link's route is refused by INV-INIT-1");
        }

        @Test
        @DisplayName("a plan replacement that omits the shared execute phase is refused by INV-EXEC-2")
        void planWithoutExecuteRefused() {
            var mutations = List.of(
                    new Mutation("the start call of execute becomes an auto state", PLAN_FILE, """
                                call phase-5-execute entry start
                                    done -> phases.sanity-check
                                    rework -> phases.rework-gate
                                    returned -> plan.return
                                    stepped_out -> plan.return\
                            """, """
                                auto test.proceed
                                    done -> phases.sanity-check\
                            """),
                    new Mutation("the land call of execute becomes an auto state", PLAN_FILE, """
                                call phase-5-execute entry land
                                    done -> phases.sanity-check
                                    rework -> phases.rework-gate
                                    returned -> plan.return
                                    stepped_out -> plan.return\
                            """, """
                                auto test.proceed
                                    done -> phases.sanity-check\
                            """),
                    new Mutation("the reentry call of execute becomes an auto state", PLAN_FILE, """
                                call phase-5-execute entry reentry
                                    done -> phases.sanity-check
                                    rework -> phases.rework-gate
                                    returned -> plan.return
                                    stepped_out -> plan.return\
                            """, """
                                auto test.proceed
                                    done -> phases.sanity-check\
                            """));
            var found = violationsOf(InvariantFixtures.mutatedUnits(UnitOrigin.PROJECT, mutations));

            assertTrue(found.stream().anyMatch(violation -> violation.id() == InvariantId.INV_EXEC_2
                            && violation.message().contains("phase-5-execute")),
                    "the plan without the execute phase is refused by INV-EXEC-2");
        }

        @Test
        @DisplayName("a plan replacement that omits the shared finalize phase is refused by INV-FIN-4")
        void planWithoutFinalizeRefused() {
            var mutations = List.of(
                    new Mutation("the start call of finalize becomes an auto state", PLAN_FILE, """
                                call phase-6-finalize entry start
                                    completed -> completed
                                    handed_back -> handed_back
                                    returned -> returned
                                    reentry -> phases.reentry-gate
                                    stepped_out -> plan.return\
                            """, """
                                auto test.proceed
                                    done -> completed\
                            """),
                    new Mutation("the hand-back call of finalize becomes an auto state", PLAN_FILE, """
                                call phase-6-finalize entry hand_back
                                    completed -> completed
                                    handed_back -> handed_back
                                    returned -> returned
                                    reentry -> handed_back
                                    stepped_out -> plan.return\
                            """, """
                                auto test.proceed
                                    done -> completed\
                            """),
                    new Mutation("the adopt call of finalize becomes an auto state", PLAN_FILE, """
                                call phase-6-finalize entry adopt
                                    completed -> completed
                                    handed_back -> handed_back
                                    returned -> returned
                                    reentry -> handed_back
                                    stepped_out -> plan.return\
                            """, """
                                auto test.proceed
                                    done -> completed\
                            """));
            var found = violationsOf(InvariantFixtures.mutatedUnits(UnitOrigin.PROJECT, mutations));

            assertTrue(found.stream().anyMatch(violation -> violation.id() == InvariantId.INV_FIN_4
                            && violation.message().contains("phase-6-finalize")),
                    "the plan without the finalize phase is refused by INV-FIN-4");
        }

        @Test
        @DisplayName("every invariant has a refusing case")
        void everyInvariantHasRefusingCase() {
            assertEquals(EnumSet.allOf(InvariantId.class), EnumSet.copyOf(CASES.keySet()),
                    "every invariant has one refusing case");
        }

        @Test
        @DisplayName("every invariant has a check")
        void everyInvariantHasCheck() {
            assertEquals(EnumSet.allOf(InvariantId.class), CompiledInvariants.checkedIds(),
                    "every invariant has a compiled check");
        }

        @Test
        @DisplayName("a landing variant that lands without git.commit_and_push violates INV-AXIS-1")
        void landingWithoutGitCallViolatesAxisInvariant() {
            var mutation = new Mutation("a landing variant without git.commit_and_push", LANDING_FILE, """
                        call git.commit_and_push(message_mode = auto_deliverable, push_mode = push)
                            done -> finalize.push-ready
                            stepped_out -> finalize.hand-back\
                    """, """
                        auto test.proceed
                            done -> finalize.push-ready\
                    """);
            var found = violationsOf(InvariantFixtures.mutatedUnits(UnitOrigin.PROJECT, List.of(mutation)));

            assertTrue(found.stream().anyMatch(violation -> violation.id() == InvariantId.INV_AXIS_1
                            && violation.message().contains("git.commit_and_push")),
                    "a landing variant without git commit violates INV-AXIS-1");
        }

        @Test
        @DisplayName("a method variant that drops a task state violates INV-AXIS-1")
        void methodDroppingTaskViolatesAxisInvariant() {
            var dropTask = List.of(
                    new Mutation("a method variant drops its test task", METHOD_FILE, """
                            state method-test-first.test-task
                                auto test.proceed
                                    done -> method-test-first.implement-task

                            """, ""),
                    new Mutation("the order state bypasses the dropped test task", METHOD_FILE,
                            "        done -> method-test-first.test-task", "        done -> method-test-first.done"));
            var found = violationsOf(InvariantFixtures.mutatedUnits(UnitOrigin.PROJECT, dropTask));

            assertTrue(found.stream().anyMatch(violation -> violation.id() == InvariantId.INV_AXIS_1
                            && violation.message().contains("method-test-first.test-task")),
                    "the method variant dropping a task violates INV-AXIS-1");
        }

        @Test
        @DisplayName("an asking variant that removes its operator wait violates INV-AXIS-1")
        void askingRemovingWaitViolatesAxisInvariant() {
            var mutation = new Mutation("an asking variant without its operator wait", ASKING_FILE,
                    "    question clarification\n        answered -> ask-every-phase.done",
                    "    auto test.proceed\n        done -> ask-every-phase.done");
            var found = violationsOf(InvariantFixtures.mutatedUnits(UnitOrigin.PROJECT, List.of(mutation)));

            assertTrue(found.stream().anyMatch(violation -> violation.id() == InvariantId.INV_AXIS_1
                            && violation.message().contains("operator wait")),
                    "an asking variant without operator wait violates INV-AXIS-1");
        }

        @Test
        @DisplayName("a landing variant that adds a git call beyond its default violates INV-AXIS-1")
        void landingAddedGitCallViolatesAxisInvariant() {
            var mutation = new Mutation("a landing variant with an added git call", LANDING_FILE, """
                    state finalize.push-ready
                        auto test.proceed
                            done -> finalize.hand-back\
                    """, """
                    state finalize.push-ready
                        call git.commit_and_push(message_mode = auto_deliverable, push_mode = push)
                            done -> finalize.hand-back
                            stepped_out -> finalize.hand-back\
                    """);
            var found = violationsOf(InvariantFixtures.mutatedUnits(UnitOrigin.PROJECT, List.of(mutation)));

            assertTrue(found.stream().anyMatch(violation -> violation.id() == InvariantId.INV_AXIS_1
                            && "finalize.push-ready".equals(violation.stateId())
                            && violation.message().contains("adds a call of 'git.commit_and_push'")),
                    "an added landing git call violates INV-AXIS-1");
        }

        @Test
        @DisplayName("a landing variant whose link action runs a commit primitive violates INV-AXIS-1")
        void landingLinkActionCommitViolatesAxisInvariant() {
            var mutation = new Mutation("the landing operator link runs the commit primitive", LANDING_FILE,
                    "        do test.proceed\n            done -> finalize.hand-back",
                    "        do git.stage-and-commit\n            done -> finalize.hand-back");
            var found = violationsOf(InvariantFixtures.mutatedUnits(UnitOrigin.PROJECT, List.of(mutation)));

            assertTrue(found.stream().anyMatch(violation -> violation.id() == InvariantId.INV_AXIS_1
                            && "finalize.hand-back".equals(violation.stateId())
                            && violation.message().contains("git.stage-and-commit")),
                    "a landing link action commit violates INV-AXIS-1");
        }

        @Test
        @DisplayName("an asking variant that adds an interactive surface violates INV-AXIS-1")
        void askingAddedSurfaceViolatesAxisInvariant() {
            var mutation = new Mutation("an asking variant with an added surface state", ASKING_FILE, """
                    state ask-every-phase.confirm
                        question clarification
                            answered -> ask-every-phase.done\
                    """, """
                    state ask-every-phase.confirm
                        question clarification
                            answered -> ask-every-phase.surface

                    state ask-every-phase.surface
                        link next proceed ()
                            do test.proceed
                                done -> ask-every-phase.done\
                    """);
            var found = violationsOf(InvariantFixtures.mutatedUnits(UnitOrigin.PROJECT, List.of(mutation)));

            assertTrue(found.stream().anyMatch(violation -> violation.id() == InvariantId.INV_AXIS_1
                            && "ask-every-phase.surface".equals(violation.stateId())
                            && violation.message().contains("InteractiveLinks")),
                    "an asking variant surface violates INV-AXIS-1");
        }

        @Test
        @DisplayName("a root-owned refine.analyze state does not replace the refine phase's required deep entry")
        void rootOwnedRefineAnalyzeKeepsPhaseBarrier() {
            var units = InvariantFixtures.mutatedUnits(UnitOrigin.PROJECT, List.of(
                    new Mutation("a root state named refine.analyze before the refine phase", PLAN_FILE, """
                            state phases.refine
                                call phase-2-refine entry start\
                            """, """
                            state refine.analyze
                                auto test.proceed
                                    done -> phases.refine

                            state phases.refine
                                call phase-2-refine entry start\
                            """),
                    new Mutation("the deep outcome passes the root-owned refine.analyze", PLAN_FILE,
                            "        deep -> phases.refine", "        deep -> refine.analyze")));
            var found = violationsOf(units);

            assertEquals(List.of(), found.stream().filter(violation -> violation.id() == InvariantId.INV_REFINE_1)
                    .toList(), "phase refine.analyze resolves the deep entry");
        }

        @Test
        @DisplayName("a project unit without a default unit is refused at its header")
        void unitWithoutDefault() {
            var source = """
                    ---
                    name: test.unknown
                    description: A project unit written for the invariant tests.
                    type: subworkflow
                    icon: workflow.default
                    entry: main
                    exit: done
                    modification_date: 2026-01-15
                    version: 0.1.0
                    author: Erika Mustermann
                    ---
                    workflow test.unknown version 1 format 1
                    scope subworkflow
                    entry main -> unknown.done

                    state unknown.done terminal done success
                    """;
            var unit = InvariantFixtures.parse("unknown.pmwf", source, UnitOrigin.PROJECT);

            var found = InvariantFixtures.invariants().check(unit, InvariantFixtures.validator().verify(unit),
                    List.of(), UNKNOWN_LANE);

            assertEquals(List.of(new InvariantLocation(InvariantId.INV_GEN_1, "unknown.pmwf",
                            InvariantFixtures.lineOf(source, "workflow test.unknown"))),
                    found.stream().map(InvariantLocation::of).toList(),
                    "the unit without a default fails at its header");
        }

        @Test
        @DisplayName("the violations are ordered by the declaration order of their state")
        void orderedByDeclaration() {
            var unit = InvariantFixtures.mutatedUnit(new Mutation("two violations", REMEDIATION_FILE,
                    "composite_job test.waiver-wait", "job test.waiver-wait"));
            var found = InvariantFixtures.invariants().check(unit, InvariantFixtures.validator().verify(unit),
                    List.of(), UNKNOWN_LANE);
            var order = List.copyOf(unit.states().keySet());

            var positions = found.stream().map(violation -> order.indexOf(violation.stateId()))
                    .map(index -> index < 0 ? order.size() : index).toList();

            assertAll(
                    () -> assertFalse(found.isEmpty(), "the mutation produces at least one violation"),
                    () -> assertEquals(positions.stream().sorted().toList(), positions,
                            "the violations follow declaration order of states"));
        }
    }

    @Nested
    @DisplayName("INV-INIT-2 per lane")
    class LightLanePerLane {

        /** The location of a violation of the unit as a whole: the header of the plan unit under check. */
        private static final InvariantLocation AT_HEADER = new InvariantLocation(InvariantId.INV_INIT_2, PLAN_FILE,
                InvariantFixtures.lineOf(InvariantFixtures.read(PLAN_FILE), PLAN_HEADER));

        private static List<InvariantLocation> lightLane(Map<String, WorkflowDefinition> units,
                @Nullable String lane) {
            var unit = units.get(PLAN_UNIT);
            return InvariantFixtures.invariants()
                    .check(unit, units.values(), InvariantFixtures.validator().verify(unit),
                            pipelineOf(unit, InvariantFixtures.defaultRoster()), lane)
                    .stream().filter(violation -> violation.id() == InvariantId.INV_INIT_2)
                    .map(InvariantLocation::of).toList();
        }

        private static Map<String, WorkflowDefinition> withoutLightRoute() {
            return InvariantFixtures.mutatedUnits(UnitOrigin.PROJECT, InvariantFixtures.WITHOUT_LIGHT_ROUTE);
        }

        static Stream<String> lanesWithoutRatchet() {
            return Stream.of("deep", "land", "adopt");
        }

        static Stream<@Nullable String> lanesWithRatchet() {
            return Stream.of(InitInvariants.LANE_LIGHT, UNKNOWN_LANE);
        }

        static Stream<@Nullable String> everyLane() {
            return Stream.concat(lanesWithRatchet(), lanesWithoutRatchet());
        }

        @ParameterizedTest(name = "lane {0}")
        @MethodSource("everyLane")
        @DisplayName("a unit whose light path enters outline.gate past outline.light-gate fails at outline.gate")
        void skippedLightGateRefused(@Nullable String lane) {
            var mutation = InvariantFixtures.SKIPS_LIGHT_GATE;

            var found = lightLane(InvariantFixtures.mutatedUnits(UnitOrigin.PROJECT, List.of(mutation)), lane);

            assertTrue(found.contains(new InvariantLocation(InvariantId.INV_INIT_2, OUTLINE_FILE,
                            InvariantFixtures.lineOf(mutation.applied(), "state outline.gate"))),
                    "the skipped light gate is refused at the gate");
        }

        @Test
        @DisplayName("a unit that still routes the light exit through the removed init.light-gate is refused as an"
                + " unknown state")
        void removedLightEntryRefused() {
            var unit = InvariantFixtures.mutatedUnit(InvariantFixtures.KEEPS_REMOVED_ENTRY);
            var rules = InvariantFixtures.validator().verify(unit);

            var found = InvariantFixtures.invariants().check(unit, rules, List.of(), UNKNOWN_LANE);

            assertAll(
                    () -> assertTrue(rules.violations().stream().anyMatch(violation -> violation.rule()
                                    == VerificationRule.STATE_EXISTS && violation.message().contains("init.light-gate")),
                            "the removed entry is an unknown state"),
                    () -> assertTrue(found.stream().anyMatch(violation -> violation.id() == InvariantId.INV_GEN_1
                                    && INIT_FILE.equals(violation.location().resourceName())
                                    && violation.message().contains("init.light-gate")),
                            "the unknown state is reported as INV-GEN-1"));
        }

        @ParameterizedTest(name = "lane {0}")
        @MethodSource("lanesWithoutRatchet")
        @DisplayName("a unit without the light route passes for a lane that owes no ratchet")
        void withoutLightRoutePasses(String lane) {
            var units = withoutLightRoute();

            assertAll(
                    () -> InvariantFixtures.LIGHT_ROUTE.forEach(state -> assertFalse(units.values().stream()
                                    .anyMatch(unit -> unit.states().containsKey(state)),
                            "no unit declares a light-route state")),
                    () -> assertEquals(List.of(), lightLane(units, lane),
                            "a lane owing no ratchet needs no light route"));
        }

        @ParameterizedTest(name = "lane {0}")
        @MethodSource("lanesWithRatchet")
        @DisplayName("a unit without the light route fails for the lane light or an unknown lane, every transition"
                + " out of outline.light and outline.light-gate missing")
        void withoutLightRouteRefusedWhereRatchetOwed(@Nullable String lane) {
            var found = lightLane(withoutLightRoute(), lane);

            assertEquals(List.of(AT_HEADER, AT_HEADER, AT_HEADER, AT_HEADER), found,
                    "the envelope and the light gate owe two each");
        }

        @ParameterizedTest(name = "lane {0}")
        @MethodSource("lanesWithRatchet")
        @DisplayName("a unit whose light gate lacks the ratchet fails for the lane light or an unknown lane, at the"
                + " gate")
        void withoutRatchetRefused(@Nullable String lane) {
            var mutation = InvariantFixtures.WITHOUT_RATCHET;

            var found = lightLane(InvariantFixtures.mutatedUnits(UnitOrigin.PROJECT, List.of(mutation)), lane);

            assertEquals(List.of(new InvariantLocation(InvariantId.INV_INIT_2, OUTLINE_FILE,
                            InvariantFixtures.lineOf(mutation.applied(), "state outline.light-gate"))), found,
                    "the light gate without the ratchet is refused");
        }

        @ParameterizedTest(name = "lane {0}")
        @MethodSource("lanesWithoutRatchet")
        @DisplayName("a unit whose light gate lacks the ratchet passes for a lane that owes no ratchet")
        void withoutRatchetPassesWhereNoneOwed(String lane) {
            assertEquals(List.of(), lightLane(InvariantFixtures.mutatedUnits(UnitOrigin.PROJECT,
                    List.of(InvariantFixtures.WITHOUT_RATCHET)), lane),
                    "a lane owing no ratchet needs no light gate ratchet");
        }

        @Test
        @DisplayName("the light exit of init.ready a removed light route leaves is refused by Rule 2 for a caller"
                + " without prune records")
        void unsettledLightExitRefused() {
            var result = InvariantFixtures.validator().verify(withoutLightRoute().get("phase-1-init"));

            assertEquals(List.of("the state 'init.ready' does not route the outcome 'light' of the primitive"
                            + " 'test.lane'"), result.violations().stream()
                            .filter(violation -> violation.rule() == VerificationRule.OUTCOME_COVERAGE)
                            .map(Violation::message).toList(),
                    "the removed light route leaves the light exit unsettled");
        }

        @Test
        @DisplayName("the light exit of init.ready settled by a prune record passes Rule 2")
        void settledLightExitPasses() {
            var result = InvariantFixtures.validator().verify(withoutLightRoute().get("phase-1-init"),
                    Map.of(InitInvariants.READY, Set.of(InitInvariants.LANE_LIGHT)));

            assertEquals(List.of(), result.violations().stream()
                            .filter(violation -> violation.rule() == VerificationRule.OUTCOME_COVERAGE).toList(),
                    "a prune record settles the light exit of init.ready");
        }

        @ParameterizedTest(name = "lane {0}")
        @MethodSource("lanesWithoutRatchet")
        @DisplayName("the path clauses hold for every lane wherever outline.light is a state of the unit")
        void pathClausesForEveryLane(String lane) {
            var refusing = CASES.get(InvariantId.INV_INIT_2);

            var found = lightLane(refusing.units(), lane);

            assertEquals(List.of(new InvariantLocation(InvariantId.INV_INIT_2, refusing.anchorFile(),
                            InvariantFixtures.lineOf(refusing.anchorText(), refusing.anchor()))), found,
                    "the path clauses hold for every lane that owns no ratchet");
        }
    }

    /** The sub-workflow shape carries the {@code fills} clause of a state: a copy that drops it differs. */
    @Nested
    @DisplayName("The fills clause in the compared shape")
    class FillsShape {

        /** A minimal {@code replan} unit with one task state that fills a slot. */
        private static final String REPLAN = """
                ---
                name: replan
                description: A unit written for the verifier tests.
                type: subworkflow
                icon: workflow.default
                entry: main
                exit: done
                slot: message
                slot_type: commit_message[1..2000]
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow replan version 1 format 1
                scope subworkflow
                entry main -> replan.fill

                state replan.fill
                    fills slot.message from message
                    job llm change role reviewer
                        approved -> replan.done
                        lost -> replan.stepped-out

                state replan.done terminal done success

                state replan.stepped-out terminal stepped_out stepped_out
                """;

        @Test
        @DisplayName("a copy that drops the fills clause of a state fails INV-REPLAN-1")
        void differsInFills() {
            var reference = InvariantFixtures.parse("replan.pmwf", REPLAN, UnitOrigin.DEFAULT);
            var without = InvariantFixtures.parse("replan.pmwf",
                    REPLAN.replace("    fills slot.message from message\n", ""), UnitOrigin.PROJECT);
            var invariants = new CompiledInvariants(TestPrimitives.registry(), List.of(reference), List.of(),
                    CompiledInvariants.Subject.PROJECT_REPLACEMENT);

            var found = invariants.check(without, List.of(), new VerificationResult(List.of()), List.of(), null)
                    .stream().filter(violation -> violation.id() == InvariantId.INV_REPLAN_1).toList();

            assertTrue(found.stream().map(InvariantViolation::message)
                            .anyMatch("the state 'replan.fill' differs from the state of the default unit"::equals),
                    "the dropped fills clause changes the compared shape");
        }
    }

    @Nested
    @DisplayName("Interface comparison of INV-GEN-1")
    class InterfaceComparison {

        static Stream<Arguments> differences() {
            return Stream.of(
                    Arguments.of(InvariantFixtures.INTERFACE_TYPE,
                            "the type 'task' differs from the type 'subworkflow' of the default unit"),
                    Arguments.of(InvariantFixtures.INTERFACE_INSTANCE_TYPE,
                            "the type 'instance' differs from the type 'subworkflow' of the default unit"),
                    Arguments.of(InvariantFixtures.INTERFACE_ENTRY,
                            "the entries [begin] differ from the entries [main] of the default unit"),
                    Arguments.of(InvariantFixtures.INTERFACE_EXIT,
                            "the exits [replanned, refused] differ from the exits [replanned, declined] of the"
                                    + " default unit"),
                    Arguments.of(InvariantFixtures.INTERFACE_BINDING,
                            "the entry bindings {main=replan.apply} differ from the entry bindings"
                                    + " {main=replan.assess} of the default unit"),
                    Arguments.of(InvariantFixtures.INTERFACE_INPUT_WIDENED,
                            "the input 'push_mode' differs from the input of the default unit"),
                    Arguments.of(InvariantFixtures.INTERFACE_INPUT_RANGE,
                            "the input 'retry_budget' differs from the input of the default unit"),
                    Arguments.of(InvariantFixtures.INTERFACE_COMMIT_MESSAGE_WEAKENED,
                            "the input 'message' differs from the input of the default unit"),
                    Arguments.of(InvariantFixtures.INTERFACE_PATH_LIST_WEAKENED,
                            "the input 'files' differs from the input of the default unit"),
                    Arguments.of(InvariantFixtures.INTERFACE_INPUT_MISSING,
                            "the input 'push_mode' of the default unit is missing"),
                    Arguments.of(InvariantFixtures.INTERFACE_INPUT_OPTIONAL,
                            "the input 'push_mode' differs from the input of the default unit"),
                    Arguments.of(InvariantFixtures.INTERFACE_INPUT_DEFAULT,
                            "the input 'push_mode' differs from the input of the default unit"),
                    Arguments.of(InvariantFixtures.INTERFACE_INPUT_FALLBACK,
                            "the input 'push_mode' differs from the input of the default unit"),
                    Arguments.of(InvariantFixtures.INTERFACE_INPUT_ADDED,
                            "the input 'extra' is not part of the interface of the default unit"));
        }

        private static List<InvariantViolation> generalOne(WorkflowDefinition unit) {
            return InvariantFixtures.invariants()
                    .check(unit, InvariantFixtures.validator().verify(unit), List.of(), UNKNOWN_LANE)
                    .stream().filter(violation -> violation.id() == InvariantId.INV_GEN_1).toList();
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("differences")
        @DisplayName("a project unit differing from its default unit in its type, an entry, an exit, an entry binding"
                + " or an input fails INV-GEN-1 at its header, naming the differing element")
        void refusesDifference(Mutation mutation, String message) {
            var unit = InvariantFixtures.mutatedUnit(mutation);

            var found = generalOne(unit);

            var matching = found.stream().filter(violation -> message.equals(violation.message())).toList();
            assertAll(
                    () -> assertEquals(1, matching.size(), "exactly one finding carries the message"),
                    () -> assertEquals(new InvariantLocation(InvariantId.INV_GEN_1, mutation.file(),
                                    InvariantFixtures.lineOf(mutation.applied(), "workflow " + unit.id())),
                            InvariantLocation.of(matching.getFirst()),
                            "the type difference is located at the unit header"));
        }

        @Test
        @DisplayName("a project unit declaring its inputs in another order fails INV-GEN-1 naming the order")
        void refusesReorderedInputs() {
            var unit = InvariantFixtures.parse(InvariantFixtures.GIT_FILE,
                    swapDeclarations(InvariantFixtures.read(InvariantFixtures.GIT_FILE), "push_mode", "message_mode"),
                    UnitOrigin.PROJECT);

            var found = generalOne(unit);

            assertTrue(found.stream().anyMatch(violation -> violation.message()
                            .contains("are declared in another order")),
                    "the reordered inputs are refused in their order");
        }

        /**
         * @param source the text of the unit
         * @param first  the name of the input declared first
         * @param second the name of the input declared second
         * @return the text with the two declarations swapped, each block taken from the source itself
         */
        private static String swapDeclarations(String source, String first, String second) {
            var lines = new ArrayList<>(List.of(source.split("\n", -1)));
            var firstAt = declarationOf(lines, first);
            var secondAt = declarationOf(lines, second);
            var firstBlock = new ArrayList<>(lines.subList(firstAt, firstAt + 2));
            var secondBlock = new ArrayList<>(lines.subList(secondAt, secondAt + 2));
            lines.set(firstAt, secondBlock.get(0));
            lines.set(firstAt + 1, secondBlock.get(1));
            lines.set(secondAt, firstBlock.get(0));
            lines.set(secondAt + 1, firstBlock.get(1));
            return String.join("\n", lines);
        }

        /** @return the line of the {@code input: <name>} declaration of an input */
        private static int declarationOf(List<String> lines, String name) {
            for (var index = 0; index < lines.size(); index++) {
                if (lines.get(index).strip().equals("input: " + name)) {
                    return index;
                }
            }
            throw new IllegalArgumentException("the unit declares no input '" + name + "'");
        }

        @Test
        @DisplayName("a project unit with the interface of its default unit passes INV-GEN-1")
        void passesIdentical() {
            var unit = InvariantFixtures.units(InvariantFixtures.sources(), UnitOrigin.PROJECT).get("replan");

            assertEquals(List.of(), generalOne(unit),
                    "the interface of the default unit is matched");
        }

        @Test
        @DisplayName("a project unit that only rewords an input description passes INV-GEN-1")
        void passesRewordedDescription() {
            var unit = InvariantFixtures.mutatedUnit(InvariantFixtures.INTERFACE_INPUT_REWORDED);

            assertEquals(List.of(), generalOne(unit),
                    "a reworded input description is outside the interface");
        }

        /** @return the fixture sources with the plan unit's frontmatter declaring the given type */
        private static Map<String, String> sourcesWithPlanType(String type) {
            var sources = InvariantFixtures.sources();
            var mutation = new Mutation("the plan unit of the type " + type, PLAN_FILE, "type: workflow",
                    "type: " + type);
            sources.put(PLAN_FILE, mutation.apply(sources.get(PLAN_FILE)));
            return sources;
        }

        /**
         * Checks a plan unit of the type {@code instance} against a plan unit of the template type as its default unit.
         *
         * @return the INV-GEN-1 violations that compare the type
         */
        private static List<InvariantViolation> typeViolations(String templateType,
                CompiledInvariants.Subject subject) {
            var defaults = InvariantFixtures.units(sourcesWithPlanType(templateType), UnitOrigin.DEFAULT).values();
            var unit = InvariantFixtures.units(sourcesWithPlanType("instance"), UnitOrigin.PROJECT).get(PLAN_UNIT);

            return InvariantFixtures.invariants(defaults, subject)
                    .check(unit, InvariantFixtures.validator().verify(unit),
                            pipelineOf(unit, InvariantFixtures.defaultRoster()), UNKNOWN_LANE)
                    .stream()
                    .filter(violation -> violation.id() == InvariantId.INV_GEN_1
                            && violation.message().startsWith("the type "))
                    .toList();
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"workflow", "recipe"})
        @DisplayName("a project replacement of the type instance for a workflow or recipe default fails INV-GEN-1,"
                + " naming both types")
        void refusesInstanceReplacement(String templateType) {
            var found = typeViolations(templateType, CompiledInvariants.Subject.PROJECT_REPLACEMENT);

            assertAll(
                    () -> assertEquals(List.of("the type 'instance' differs from the type '%s' of the default unit"
                                    .formatted(templateType)),
                            found.stream().map(InvariantViolation::message).toList(),
                            "the replacement names both types"),
                    () -> assertEquals(List.of(new InvariantLocation(InvariantId.INV_GEN_1, PLAN_FILE,
                                    InvariantFixtures.lineOf(InvariantFixtures.read(PLAN_FILE), PLAN_HEADER))),
                            found.stream().map(InvariantLocation::of).toList(),
                            "the type difference is reported at the plan header"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"workflow", "recipe"})
        @DisplayName("a composed plan instance of a workflow or recipe template passes the type comparison of"
                + " INV-GEN-1")
        void passesComposedInstance(String templateType) {
            assertEquals(List.of(), typeViolations(templateType, CompiledInvariants.Subject.COMPOSED_INSTANCE),
                    "a composed instance passes the type comparison");
        }

        @Test
        @DisplayName("a composed plan instance still fails INV-GEN-1 for a type other than instance")
        void composedInstanceKeepsOtherTypeDifferences() {
            var unit = InvariantFixtures.mutatedUnit(InvariantFixtures.INTERFACE_TYPE);

            var found = InvariantFixtures
                    .invariants(InvariantFixtures.defaultUnits().values(),
                            CompiledInvariants.Subject.COMPOSED_INSTANCE)
                    .check(unit, InvariantFixtures.validator().verify(unit), List.of(), UNKNOWN_LANE);

            assertTrue(found.stream().anyMatch(violation -> violation.id() == InvariantId.INV_GEN_1
                    && "the type 'task' differs from the type 'subworkflow' of the default unit"
                    .equals(violation.message())), "INV-GEN-1 reports the changed type");
        }
    }

    /** {@code INV-FIN-5} holds for the merge the engine runs and for the merge it observes. */
    @Nested
    @DisplayName("The pre-merge barrier and an observed merge")
    class BarrierOfAnObservedMerge {

        private static final String MERGE_STATE = """
                state finalize.merge
                    auto test.merge
                        merged -> finalize.land
                            completes default:branch-cleanup as done
                        pr_merged -> finalize.land
                            completes default:branch-cleanup as done
                        not_merged -> finalize.hand-back
                """;

        /** A state in which the merge is only observed: it routes {@code pr_merged} and no {@code merged}. */
        private static final String OBSERVED_STATE = """

                state finalize.observe
                    auto test.merge
                        pr_merged -> finalize.land
                            completes default:branch-cleanup as done
                        not_merged -> finalize.hand-back
                """;

        private static List<InvariantViolation> barrier(Mutation mutation) {
            return barrier(InvariantFixtures.mutatedUnit(mutation));
        }

        private static List<InvariantViolation> barrier(WorkflowDefinition unit) {
            return InvariantFixtures.invariants().check(unit, InvariantFixtures.validator().verify(unit), List.of(),
                    UNKNOWN_LANE).stream().filter(violation -> violation.id() == InvariantId.INV_FIN_5).toList();
        }

        @Test
        @DisplayName("a pr_merged transition reached without the gate is reported at its line")
        void observedMergeWithoutTheGate() {
            var entries = """
                    entry adopt -> finalize.create-pr
                    entry hand_back -> finalize.hand-back
                    entry post_run -> finalize.archive-plan
                    """;
            var mutation = new Mutation("the merge observed before the gate", FINALIZE_FILE, entries,
                    entries.replace("finalize.create-pr", "finalize.observe") + OBSERVED_STATE);
            var expectedLine = InvariantFixtures.lineOf(mutation.applied(), """
                    pr_merged -> finalize.land
                                completes default:branch-cleanup as done
                            not_merged -> finalize.hand-back

                    state finalize.push-barrier""");

            var found = barrier(mutation);

            assertTrue(found.stream().anyMatch(violation -> "finalize.observe".equals(violation.stateId())
                            && violation.location().line() == expectedLine),
                    "INV-FIN-5 reports the pr_merged transition");
        }

        @Test
        @DisplayName("the same state behind the gate passes")
        void observedMergeBehindTheGate() {
            var mutation = new Mutation("the merge observed behind the gate", FINALIZE_FILE,
                    "        not_merged -> finalize.hand-back\n",
                    "        not_merged -> finalize.observe\n" + OBSERVED_STATE);

            assertEquals(List.of(), barrier(mutation), "a merge observed behind the gate is covered");
        }

        @Test
        @DisplayName("the observation of the gate itself and the shipped finalize unit pass")
        void theGateObservesTheMerge() {
            var gate = new Mutation("the gate observes the merge", FINALIZE_FILE, """
                    state finalize.merge-gate
                        auto test.proceed
                            done -> finalize.merge
                    """, """
                    state finalize.merge-gate
                        auto test.merge
                            merged -> finalize.merge
                                completes default:branch-cleanup as done
                            pr_merged -> finalize.land
                                completes default:branch-cleanup as done
                            not_merged -> finalize.hand-back
                    """);

            assertAll("the barrier holds",
                    () -> assertEquals(List.of(), barrier(gate), "the observation of the gate is exempt"),
                    () -> assertEquals(List.of(),
                            barrier(InvariantFixtures.defaultUnits().get("phase-6-finalize")),
                            "the unchanged finalize unit passes"),
                    () -> assertTrue(InvariantFixtures.read(FINALIZE_FILE).contains(MERGE_STATE),
                            "the unchanged unit routes both merge outcomes"));
        }
    }

    @Nested
    @DisplayName("Without the spend limit")
    class WithoutSpendLimit {

        private static List<InvariantViolation> checkMutatedPlanUnit(String file, String find, String replace) {
            var unit = InvariantFixtures.mutatedUnit(new Mutation("spend limit removal", file, find, replace));
            return InvariantFixtures.invariants().check(unit, InvariantFixtures.validator().verify(unit),
                    pipelineOf(unit, InvariantFixtures.defaultRoster()), UNKNOWN_LANE);
        }

        @Test
        @DisplayName("a merge gate that routes spend_overrun to the hand-back, calling no remediation unit, passes INV-FIN-5")
        void mergeGateOverrunNeedsNoRemediationCall() {
            var found = checkMutatedPlanUnit(FINALIZE_FILE, "        done -> finalize.merge\n",
                    "        done -> finalize.merge\n        spend_overrun -> finalize.hand-back\n");

            assertEquals(List.of(), found.stream().filter(violation -> violation.id() == InvariantId.INV_FIN_5)
                    .toList(), "the hand-back route needs no remediation call");
        }

        @Test
        @DisplayName("a call of remediation.spend may route exhausted to the re-planning call like any remediation call")
        void spendCallRoutesExhaustedToReplan() {
            var found = checkMutatedPlanUnit(EXECUTE_FILE,
                    "call remediation.qgate-findings(retry_budget = 3, fix_budget = 3,"
                            + " actions = [fix])",
                    "call remediation.spend(waiver_wait_seconds = 3600)");

            assertEquals(List.of(), found.stream().filter(violation -> violation.id() == InvariantId.INV_REM_5)
                    .map(InvariantViolation::message).filter(message -> message.contains("routes 'exhausted'"))
                    .toList(), "the spend call may route exhausted to re-planning");
        }

        @Test
        @DisplayName("a unit named remediation.spend gets no exemption from the remediation contract")
        void spendUnitHasNoExemption() {
            var source = """
                    ---
                    name: remediation.spend
                    description: A unit written for the tests of pm-workflow.
                    type: subworkflow
                    icon: workflow.default
                    exit: resolved
                    input: waiver_wait_seconds
                    input_type: int[0..86400]
                    modification_date: 2026-01-15
                    version: 0.1.0
                    author: plan-marshall
                    ---
                    workflow remediation.spend version 1 format 1
                    scope subworkflow
                    start remediation-spend.resolved

                    state remediation-spend.resolved terminal resolved success
                    """;
            var reference = InvariantFixtures.parse("remediation-spend.pmwf", source, UnitOrigin.DEFAULT);
            var unit = InvariantFixtures.parse("remediation-spend.pmwf", source, UnitOrigin.PROJECT);
            var defaults = new ArrayList<>(InvariantFixtures.defaultUnits().values());
            defaults.add(reference);
            var invariants = InvariantFixtures.invariants(defaults, CompiledInvariants.Subject.PROJECT_REPLACEMENT);

            var found = invariants.check(unit, InvariantFixtures.validator().verify(unit), List.of(), UNKNOWN_LANE);

            assertAll(
                    () -> assertEquals(Set.of("the unit does not declare the input 'retry_budget'",
                                    "the unit does not declare the input 'fix_budget'",
                                    "the unit does not declare the input 'actions'",
                                    "the unit 'remediation.spend' declares the input 'waiver_wait_seconds', which is"
                                            + " not part of the contract"),
                            found.stream().filter(violation -> violation.id() == InvariantId.INV_REM_1)
                                    .map(InvariantViolation::message).collect(Collectors.toSet()),
                            "the contract inputs and foreign input are reported"),
                    () -> assertFalse(found.stream().filter(violation -> violation.id() == InvariantId.INV_REM_7)
                            .toList().isEmpty(), "the unit is no longer exempt from the INV-REM-7 template"));
        }
    }

    @Nested
    @DisplayName("Named hooks")
    class NamedHooks {

        @Test
        @DisplayName("the runtime parts of INV-GEN-2, INV-GEN-4 and INV-REM-6 are the only named hooks")
        void enumerated() {
            var hooked = Arrays.stream(InvariantId.values()).filter(id -> id.namedHook().isPresent())
                    .collect(Collectors.toCollection(() -> EnumSet.noneOf(InvariantId.class)));

            assertAll(
                    () -> assertEquals(EnumSet.of(InvariantId.INV_GEN_2, InvariantId.INV_GEN_4, InvariantId.INV_REM_6),
                            hooked, "the three runtime hooks of the invariants"),
                    () -> hooked.forEach(id -> assertFalse(id.namedHook().orElseThrow().isBlank(),
                            "every hooked invariant names its hook")));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(InvariantId.class)
        @DisplayName("every invariant is found by its wire identifier")
        void wireIdentifier(InvariantId id) {
            assertEquals(Optional.of(id), InvariantId.ofWireId(id.wireId()),
                    "the wire identifier resolves to its invariant");
        }

        @Test
        @DisplayName("the list holds the thirty-one invariants of the specification")
        void thirtyInvariants() {
            assertAll(
                    () -> assertEquals(31, InvariantId.values().length, "the specification lists thirty-one invariants"),
                    () -> assertEquals(Optional.empty(), InvariantId.ofWireId("INV-GEN-6"),
                            "INV-GEN-6 is no wire identifier"));
        }

        @Test
        @DisplayName("a unit pattern matches a unit, every unit or a namespace")
        void unitPatterns() {
            assertAll(
                    () -> assertTrue(InvariantId.INV_GEN_1.appliesTo("replan"),
                            "a unit pattern matches the unit replan"),
                    () -> assertTrue(InvariantId.INV_REM_1.appliesTo("remediation.ci-failure"),
                            "a unit pattern matches a namespace"),
                    () -> assertFalse(InvariantId.INV_REM_1.appliesTo("replan"),
                            "the pattern of a namespace does not match a unit"),
                    () -> assertTrue(InvariantId.INV_EXEC_1.appliesTo(PLAN_UNIT),
                            "an execute invariant applies to the plan unit"),
                    () -> assertFalse(InvariantId.INV_EXEC_1.appliesTo("git.commit_and_push"),
                            "an execute invariant does not apply elsewhere"));
        }
    }

    /**
     * One refusing case: a changed fixture, the roster of the project's finalize steps, and the text whose line the
     * violation must name.
     *
     * @param id            the invariant the case breaks
     * @param description   what the change does
     * @param mutation      the change of one fixture file; empty when the unit stays the passing one
     * @param projectRoster the roster the finalize pipeline validator checks
     * @param anchorFile    the file the violation must be located in
     * @param anchor        a text that occurs once in that file, on the line the violation must name
     */
    record RefusingCase(InvariantId id, String description, Optional<Mutation> mutation,
    List<FinalizeStepDescriptor> projectRoster, String anchorFile, String anchor) {

        Map<String, WorkflowDefinition> units() {
            return mutation.map(change -> InvariantFixtures.mutatedUnits(UnitOrigin.PROJECT, List.of(change)))
                    .orElseGet(() -> InvariantFixtures.passingUnits(UnitOrigin.PROJECT));
        }

        WorkflowDefinition unit() {
            return units().get(PLAN_UNIT);
        }

        String anchorText() {
            return mutation.filter(change -> change.file().equals(anchorFile)).map(Mutation::applied)
                    .orElseGet(() -> InvariantFixtures.read(anchorFile));
        }

        @Override
        public String toString() {
            return id.wireId() + ": " + description;
        }
    }

    /**
     * A violation by its invariant and location alone.
     *
     * @param id   the invariant
     * @param file the file
     * @param line the line
     */
    record InvariantLocation(InvariantId id, String file, int line) {

        static InvariantLocation of(InvariantViolation violation) {
            return new InvariantLocation(violation.id(), violation.location().resourceName(),
                    violation.location().line());
        }
    }

    private static RefusingCase change(InvariantId id, String description, String file, String find, String replace,
            String anchor) {
        return changeAt(id, description, file, find, replace, file, anchor);
    }

    private static RefusingCase changeAt(InvariantId id, String description, String file, String find,
            String replace, String anchorFile, String anchor) {
        return new RefusingCase(id, description, Optional.of(new Mutation(description, file, find, replace)),
                InvariantFixtures.defaultRoster(), anchorFile, anchor);
    }

    private static Map<InvariantId, RefusingCase> refusingCases() {
        var collidingRoster = InvariantFixtures.defaultRoster().stream()
                .map(step -> "default:create-pr".equals(step.name())
                        ? InvariantFixtures.step(step.name(), 70, LaneClass.CORE, false, List.of(), List.of())
                        : step)
                .toList();
        var cases = List.of(
                change(InvariantId.INV_GEN_1, "a terminal reports another outcome class than the default",
                        FINALIZE_FILE, "state returned terminal returned failure",
                        "state returned terminal returned success", "state returned terminal"),
                change(InvariantId.INV_GEN_2, "a waived terminal outside a remediation unit", FINALIZE_FILE,
                        "state handed_back terminal handed_back failure", "state handed_back terminal waived success",
                        "state handed_back terminal"),
                change(InvariantId.INV_GEN_3, "a transition targets a reserved state", INIT_FILE,
                        "done -> init.ready", "done -> init.blocked", "done -> init.blocked"),
                changeAt(InvariantId.INV_GEN_4, "a path to the success terminal skips the main_sha stamp", INIT_FILE,
                        "proceed -> init.stamp", "proceed -> init.ready", PLAN_FILE, "state completed terminal"),
                change(InvariantId.INV_GEN_5, "the lost outcome of the vote ends in the decided terminal",
                        ADJUDICATION_FILE, "lost -> adjudicate.escalated", "lost -> adjudicate.decided",
                        "lost -> adjudicate.decided"),
                change(InvariantId.INV_INIT_1, "the operator wait returns elsewhere than init.classify", INIT_FILE,
                        "answered -> init.classify", "answered -> init.stamp", "answered -> init.stamp"),
                change(InvariantId.INV_INIT_2, "the light lane skips outline.light-gate", OUTLINE_FILE,
                        "approved -> outline.light-gate", "approved -> outline.gate", "state outline.gate"),
                change(InvariantId.INV_REFINE_1, "the deep path enters refine past refine.analyze", REFINE_FILE,
                        "entry start -> refine.analyze", "entry start -> refine.qgate", "pass -> refine.done-exit"),
                change(InvariantId.INV_OUTLINE_1, "a phase before outline enters Phase 4 past outline.gate",
                        PLAN_FILE, "        deep -> phases.refine", "        deep -> phases.plan",
                        "deep -> phases.plan"),
                change(InvariantId.INV_OUTLINE_2, "the deep lane skips outline.qgate", OUTLINE_FILE,
                        "approved -> outline.qgate", "approved -> outline.gate", "approved -> outline.gate"),
                change(InvariantId.INV_PLAN_1, "the blocking verdict of plan.qgate calls no remediation", PHASE_FOUR_FILE,
                        "blocking -> plan.remediate", "blocking -> plan.compose", "blocking -> plan.compose"),
                changeAt(InvariantId.INV_EXEC_1, "the envelope task runs before the worktree initialization",
                        EXECUTE_FILE, "entry start -> execute.worktree-init", "entry start -> execute.envelope",
                        EXECUTE_FILE, "state execute.envelope"),
                change(InvariantId.INV_EXEC_2, "the exit barrier is reached without the deliverable build",
                        EXECUTE_FILE, "done -> execute.deliverable-build", "done -> execute.verify-sweep",
                        "state execute.exit-barrier"),
                change(InvariantId.INV_EXEC_3, "the envelope task routes lost past the envelope evaluation",
                        EXECUTE_FILE, "lost -> execute.evaluate-envelope-return", "lost -> execute.hand-back-exit",
                        "lost -> execute.hand-back-exit"),
                changeAt(InvariantId.INV_FIN_1, "no transition completes the mandatory step default:create-pr",
                        FINALIZE_FILE, "\n            completes default:create-pr as done", "", PLAN_FILE,
                        PLAN_HEADER),
                new RefusingCase(InvariantId.INV_FIN_2, "the project roster orders default:create-pr at 70",
                        Optional.empty(), collidingRoster, FINALIZE_FILE, "state finalize.create-pr"),
                change(InvariantId.INV_FIN_3, "a step is completed as done on a failure", FINALIZE_FILE,
                        "not_merged -> finalize.hand-back",
                        "not_merged -> finalize.hand-back\n            completes default:audit as done",
                        "completes default:audit"),
                change(InvariantId.INV_FIN_4, "the deliverable commit pushes before the pull request", EXECUTE_FILE,
                        "push_mode = no_push", "push_mode = push", "state execute.commit"),
                change(InvariantId.INV_FIN_5, "the merge is reached without finalize.merge-gate", FINALIZE_FILE,
                        "done -> finalize.merge-gate", "done -> finalize.merge", "state finalize.merge\n"),
                change(InvariantId.INV_FIN_6, "the push barrier steps out into the merge", FINALIZE_FILE,
                        "stepped_out -> finalize.stepped-out-exit", "stepped_out -> finalize.merge",
                        "stepped_out -> finalize.merge"),
                change(InvariantId.INV_ADJ_1, "the vote wait lies below its bound", ADJUDICATION_FILE,
                        "declare vote_wait_seconds = 900", "declare vote_wait_seconds = 30",
                        "declare vote_wait_seconds = 30"),
                change(InvariantId.INV_REPLAN_1, "the re-planning task asks the user", REPLAN_FILE,
                        "job llm change role planner", "job llm change role planner ask", "state replan.assess"),
                change(InvariantId.INV_AXIS_1, "a landing variant lands without git.commit_and_push", LANDING_FILE, """
                            call git.commit_and_push(message_mode = auto_deliverable, push_mode = push)
                                done -> finalize.push-ready
                                stepped_out -> finalize.hand-back\
                        """, """
                            auto test.proceed
                                done -> finalize.push-ready\
                        """, "state finalize.push-barrier"),
                change(InvariantId.INV_GIT_1, "an unknown push state continues to the verification", GIT_FILE,
                        "        push_state_unknown -> git.stepped-out\n\nstate git.lease-push",
                        "        push_state_unknown -> git.verify\n\nstate git.lease-push",
                        "push_state_unknown -> git.verify"),
                change(InvariantId.INV_REM_1, "the fix budget exceeds its hard cap", REMEDIATION_FILE,
                        "input: fix_budget\ninput_type: int[0..5]",
                        "input: fix_budget\ninput_type: int[0..9]", "input: fix_budget"),
                change(InvariantId.INV_REM_2, "the lost decision task routes past the conservative remedy",
                        REMEDIATION_FILE,
                        "infeasible -> remediation-qgate.conservative\n        lost -> remediation-qgate.conservative",
                        "infeasible -> remediation-qgate.conservative\n        lost -> remediation-qgate.budget-check",
                        "lost -> remediation-qgate.budget-check"),
                change(InvariantId.INV_REM_3, "the waiver wait is no composite job", REMEDIATION_FILE,
                        "composite_job test.waiver-wait", "job test.waiver-wait",
                        "state remediation-qgate.waiver-wait"),
                change(InvariantId.INV_REM_4, "the nested commit steps out into the exhausted terminal",
                        REMEDIATION_FILE, "stepped_out -> remediation-qgate.budget-check",
                        "stepped_out -> remediation-qgate.exhausted", "stepped_out -> remediation-qgate.exhausted"),
                change(InvariantId.INV_REM_5, "an early remediation call routes exhausted past the fallback",
                        REFINE_FILE, "exhausted -> refine.return-exit", "exhausted -> refine.done-exit",
                        "exhausted -> refine.done-exit"),
                change(InvariantId.INV_REM_6, "the plan unit runs a remediation primitive", PHASE_FOUR_FILE,
                        "state plan.derive\n    auto test.proceed", "state plan.derive\n    auto remediation.offer-actions",
                        "state plan.derive"),
                change(InvariantId.INV_REM_7, "the decision offers its choice past the decision task",
                        REMEDIATION_FILE, "choice -> remediation-qgate.choose", "choice -> remediation-qgate.rerun",
                        "state remediation-qgate.decide"));
        var map = new EnumMap<InvariantId, RefusingCase>(InvariantId.class);
        cases.forEach(refusing -> {
            if (map.put(refusing.id(), refusing) != null) {
                throw new IllegalStateException("two refusing cases for " + refusing.id());
            }
        });
        return map;
    }

    @Test
    @DisplayName("refuses a null required argument; an absent lane is the unknown lane every passing unit is checked with")
    void nullArguments() {
        var invariants = InvariantFixtures.invariants();
        var unit = InvariantFixtures.defaultUnits().get(PLAN_UNIT);
        var rules = InvariantFixtures.validator().verify(unit);
        var registry = InvariantFixtures.registry();
        var noUnits = Set.<WorkflowDefinition>of();
        var roster = FinalizeStepDescriptor.rosterSteps(InvariantFixtures.defaultRoster());
        var subject = CompiledInvariants.Subject.PROJECT_REPLACEMENT;

        assertAll(
                () -> assertThrows(NullPointerException.class,
                        () -> invariants.check(null, rules, List.of(), UNKNOWN_LANE), "a null unit is refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> invariants.check(unit, null, List.of(), UNKNOWN_LANE),
                        "a null rule result is refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> invariants.check(unit, rules, null, UNKNOWN_LANE),
                        "a null pipeline result is refused"),
                () -> assertDoesNotThrow(() -> invariants.check(unit, rules, List.of(), null),
                        "a null lane is accepted as the unknown lane"),
                () -> assertThrows(NullPointerException.class,
                        () -> new CompiledInvariants(registry, noUnits, null, subject), "a null roster is refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> new CompiledInvariants(registry, noUnits, roster, null), "a null subject is refused"));
    }
}
