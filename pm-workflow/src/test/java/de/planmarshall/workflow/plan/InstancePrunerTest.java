/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.workflow.ast.CallValue;
import de.planmarshall.workflow.ast.LinkSpec;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.dsl.ParseResult;
import de.planmarshall.workflow.dsl.WorkflowParser;
import de.planmarshall.workflow.verify.InvariantFixtures;
import de.planmarshall.workflow.verify.LaneEntryIds;

/**
 * The pruner arms the composer tests leave open (PM-IMPL-5): it calls {@link InstancePruner#prune} directly with the
 * passing units of {@link InvariantFixtures} and explicit {@link RuleEffects}, so each test asserts what the pruner
 * leaves out and why, not only that a state is absent. The returned {@link InstancePruner.Pruned#steps()} record is the
 * one the instance header carries as {@code header().steps()}.
 */
// Every datum in this class is a contract: the DSL source, its state and link ids and the fixture step ids are the subject.
@DisplayName("InstancePruner")
class InstancePrunerTest {

    private static final RuleEffects NOTHING = new RuleEffects(List.of(), List.of());

    /** The text of a resting link state with two links, written for these tests and parsed as a workspace unit. */
    private static final String LINK_UNIT = """
            ---
            name: Pruner link fixture
            description: A question state with a link, written for the pruner tests.
            type: system
            icon: workflow.default
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            ---
            workflow pruner.fixture version 1 format 1
            scope workspace
            start setup.wait

            state setup.wait
                link next skip_wait ()
                    do setup.skip
                        done -> setup.left
                link next keep_going ()
                    do setup.skip
                        done -> setup.left

            state setup.left terminal left indeterminate
            """;

    private static final String FILLS_UNIT = """
            ---
            name: pruner-fills
            description: A unit written for the pruner tests.
            type: workflow
            icon: workflow.default
            slot: message
            slot_type: commit_message[1..2000]
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            ---
            workflow pruner.slots version 1 format 1
            scope plan
            start setup.answer

            state setup.answer
                fills slot.message from note
                link submit keep (note: text[1..80])
                    do setup.skip
                        done -> setup.left

            state setup.left terminal left indeterminate
            """;

    private static WorkflowDefinition planTemplate() {
        return InvariantFixtures.passingUnits(UnitOrigin.DEFAULT).get("plan");
    }

    private static WorkflowDefinition fillsTemplate() {
        var result = WorkflowParser.parse("pruner-fills.pmwf", FILLS_UNIT, UnitOrigin.DEFAULT);
        return assertInstanceOf(ParseResult.Parsed.class, result, "the fills unit follows the grammar").definition();
    }

    @Test
    @DisplayName("a kept state keeps its fills clause")
    void keptStateKeepsFills() {
        var template = fillsTemplate();

        var pruned = prune(template, new RuleEffects(List.of(), List.of()), null);

        assertEquals(template.states().get("setup.answer").fills(),
                pruned.states().get("setup.answer").fills(), "the pruner keeps the fills clause");
    }

    private static WorkflowDefinition linkTemplate() {
        var result = WorkflowParser.parse("pruner-link.pmwf", LINK_UNIT, UnitOrigin.DEFAULT);
        return assertInstanceOf(ParseResult.Parsed.class, result, "the link unit follows the grammar").definition();
    }

    private static List<CompositionRequest.Step> finalizeSteps() {
        return InvariantFixtures.defaultRoster().stream()
                .map(step -> new CompositionRequest.Step(step.name(), step.order())).toList();
    }

    private static InstancePruner.Pruned prune(WorkflowDefinition template, RuleEffects effects,
            PlanInstanceHeader.@Nullable Lane lane) {
        return InstancePruner.prune(template, effects, List.of(), List.of(), PlanFixtures.VERIFICATION_STEPS,
                finalizeSteps(), lane);
    }

    @Test
    @DisplayName("the adopt rule's create-pr prune reaches the pruner and leaves the step out of the kept list")
    void adoptPruneReachesThePruner() {
        var adopt = new PrunedElement(PrunedElement.Kind.STEP, "default:create-pr", PruneReason.ADOPT, "lane");

        var pruned = prune(planTemplate(), new RuleEffects(List.of(adopt), List.of()), PlanInstanceHeader.Lane.ADOPT);

        assertAll(
                () -> assertEquals(List.of(adopt), pruned.pruned().stream()
                                .filter(element -> element.reason() == PruneReason.ADOPT).toList(),
                        "the adopt prune is listed with its reason"),
                () -> assertFalse(pruned.steps().phase6().contains("default:create-pr"),
                        "create-pr is left out of the kept steps"),
                () -> assertTrue(pruned.steps().phase6().contains("default:branch-cleanup"),
                        "branch-cleanup stays in the kept steps"));
    }

    @Test
    @DisplayName("a link selector leaves the link out of the kept state and is listed once")
    void linkSelectorPrunesTheLink() {
        var link = new PrunedElement(PrunedElement.Kind.LINK, "setup.wait/skip_wait", PruneReason.OTHER_LANE, "lane");

        var pruned = prune(linkTemplate(), new RuleEffects(List.of(link), List.of()), null);

        var kept = assertInstanceOf(StateBehavior.InteractiveLinks.class,
                pruned.states().get("setup.wait").behavior(), "the kept state holds interactive links");
        assertAll(
                () -> assertEquals(List.of(link), pruned.pruned(), "the link is listed once"),
                () -> assertEquals(List.of("keep_going"),
                        kept.links().stream().map(LinkSpec::idPattern).toList(), "only the unpruned link is kept"));
    }

    private static WorkflowDefinition perLaneTemplate() {
        return PlanFixtures.parse(PlanFixtures.PER_LANE_FILE, PlanFixtures.read(PlanFixtures.PER_LANE_FILE),
                UnitOrigin.DEFAULT);
    }

    @Test
    @DisplayName("a deep version prunes the light route from outline.light on, outline.light-gate among it, with"
            + " other_lane")
    void deepPrunesTheLightRoute() {
        var template = perLaneTemplate();

        var pruned = prune(template, NOTHING, PlanInstanceHeader.Lane.DEEP);

        assertAll(
                () -> assertEquals(List.of(LaneEntryIds.LIGHT_ENTRY, LaneEntryIds.LIGHT_GATE, "outline.light-approve",
                                "phases.plan-light", "phases.execute-light"),
                        pruned.pruned().stream().map(PrunedElement::id).toList(),
                        "the light route is pruned in declaration order"),
                () -> assertTrue(pruned.pruned().stream().allMatch(element -> element.reason()
                                == PruneReason.OTHER_LANE && "lane".equals(element.sourceFact())),
                        "every light state is pruned by the lane"),
                () -> assertTrue(pruned.states().containsKey(LaneEntryIds.DEEP_ENTRY),
                        "the deep entry refine.analyze is kept"));
    }

    @Test
    @DisplayName("a light version reaches the deep route through its escalation and prunes nothing by lane")
    void lightPrunesNothingByLane() {
        var template = perLaneTemplate();

        var pruned = prune(template, NOTHING, PlanInstanceHeader.Lane.LIGHT);

        assertAll(
                () -> assertEquals(List.of(), pruned.pruned(), "the light version lists no prune by lane"),
                () -> assertEquals(template.states().keySet(), pruned.states().keySet(),
                        "the light version keeps every state"));
    }

    @Test
    @DisplayName("an absent lane prunes no state")
    void absentLanePrunesNothing() {
        var template = planTemplate();

        var pruned = prune(template, NOTHING, null);

        assertAll(
                () -> assertEquals(template.states().keySet(), pruned.states().keySet(),
                        "an absent lane drops no state of the template"),
                () -> assertEquals(List.of(), pruned.pruned(), "an absent lane lists no prune"));
    }

    @Test
    @DisplayName("the deep and light lanes call all seven phases and prune none of them")
    void deepAndLightPruneNoPhase() {
        var template = planTemplate();

        assertAll(Stream.of(PlanInstanceHeader.Lane.DEEP, PlanInstanceHeader.Lane.LIGHT).map(lane -> () -> assertAll(
                () -> assertEquals(7, LanePhases.called(lane).size(), "the lane calls all seven phases"),
                () -> assertEquals(List.of(), LanePhases.pruned(lane), "the lane prunes no phase"),
                () -> assertEquals(List.of(), prune(template, NOTHING, lane).pruned(),
                        "the lane's instance lists no prune"))));
    }

    @Test
    @DisplayName("the land lane prunes the call states of refine, outline and plan, and keeps execute and"
            + " sanity-check")
    void landLanePrunesThePlanningPhases() {
        var pruned = prune(planTemplate(), NOTHING, PlanInstanceHeader.Lane.LAND);

        assertAll(
                () -> assertEquals(List.of("phases.refine", "phases.outline", "phases.outline.light",
                                "phases.outline.rework", "phases.plan"), prunedIds(pruned),
                        "the land lane prunes the planning phases' call states"),
                () -> assertTrue(pruned.pruned().stream().allMatch(element -> element.reason()
                                == PruneReason.OTHER_LANE && "lane".equals(element.sourceFact())),
                        "every pruned phase call names the lane as its source"),
                () -> assertTrue(pruned.states().keySet().containsAll(List.of("phases.execute",
                                "phases.execute.land", "phases.sanity-check", "phases.finalize")),
                        "the land lane keeps execute, sanity-check and finalize"));
    }

    @Test
    @DisplayName("the adopt lane prunes the call states of every phase but init and finalize")
    void adoptLanePrunesExecuteAndSanityCheck() {
        var pruned = prune(planTemplate(), NOTHING, PlanInstanceHeader.Lane.ADOPT);

        assertAll(
                () -> assertEquals(List.of("phases.refine", "phases.outline", "phases.outline.light",
                                "phases.outline.rework", "phases.plan", "phases.execute", "phases.execute.land",
                                "phases.execute.reentry", "phases.sanity-check"), prunedIds(pruned),
                        "the adopt lane prunes every phase but init and finalize"),
                () -> assertTrue(pruned.states().keySet().containsAll(List.of("phases.init", "phases.finalize",
                                "phases.finalize.adopt")),
                        "the adopt lane keeps init and the finalize calls"));
    }

    @Test
    @DisplayName("a rule's binding reaches a call that is no policy call and declares the argument")
    void bindingReachesANonPolicyCall() {
        var template = PlanFixtures.parse("pruner-sanity.pmwf", """
                ---
                name: pruner-sanity
                description: A unit written for the pruner tests.
                type: workflow
                icon: workflow.default
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow pruner.sanity version 1 format 1
                scope plan
                start phases.sanity-check

                state phases.sanity-check
                    call phase-sanity-check entry start (fix_budget = 3)
                        passed -> completed
                        hand_back -> handed_back
                        stepped_out -> plan.return

                state plan.return
                    auto test.mark
                        done -> handed_back

                state completed terminal merged success

                state handed_back terminal handed_back failure
                """, UnitOrigin.DEFAULT);
        var binding = new CompositionRule.Binding("*", "fix_budget", new CallValue.IntValue(0));

        var rebound = callOf(prune(template, new RuleEffects(List.of(), List.of(binding)), null));
        var kept = callOf(prune(template, NOTHING, null));

        assertAll(
                () -> assertEquals(new CallValue.IntValue(0), rebound.paramBindings().get("fix_budget"),
                        "the rule's zero reaches the non-policy call"),
                () -> assertEquals(new CallValue.IntValue(3), kept.paramBindings().get("fix_budget"),
                        "a plan without the rule keeps the declared value"));
    }

    private static StateBehavior.SubWorkflowCall callOf(InstancePruner.Pruned pruned) {
        return assertInstanceOf(StateBehavior.SubWorkflowCall.class,
                pruned.states().get("phases.sanity-check").behavior(), "the sanity-check call is kept");
    }

    private static List<String> prunedIds(InstancePruner.Pruned pruned) {
        return pruned.pruned().stream().map(PrunedElement::id).toList();
    }
}
