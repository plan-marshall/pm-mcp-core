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

import static de.planmarshall.workflow.plan.PlanFixtures.request;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.engine.CompositionEvent;
import de.planmarshall.workflow.engine.InstancePosition;
import de.planmarshall.workflow.finalize.FinalizeStepDescriptor;
import de.planmarshall.workflow.finalize.FinalizeStepDescriptor.LaneClass;
import de.planmarshall.workflow.plan.PrunedElement.Kind;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;
import de.planmarshall.workflow.verify.InvariantFixtures;

/**
 * One order per kept step of a composed instance (PLAN-CL-52 deliverable 2): the default roster of the tests holds
 * both landing steps at order 70, {@code default:branch-cleanup} and {@code default:land-files}; the landing axis
 * keeps one and prunes the other with reason {@code plan_default}, so the composed version passes the finalize
 * pipeline validator over its kept steps alone; two kept steps at one order in one composed instance are refused with
 * the rule named (control).
 */
@EnableGeneratorController
@DisplayName("Finalize step order per composed instance")
class FinalizeStepOrderTest {

    private static final String BRANCH_CLEANUP = "default:branch-cleanup";

    private static final String LAND_FILES = "default:land-files";

    private static final InstancePosition AT_START = InstancePosition.at("finalize.push-barrier");

    private static List<FinalizeStepDescriptor> rosterWithBothLandingSteps() {
        var roster = new ArrayList<>(InvariantFixtures.defaultRoster());
        roster.add(InvariantFixtures.step(LAND_FILES, 70, LaneClass.CORE, false, List.of("worktree"),
                List.of("worktree")));
        return List.copyOf(roster);
    }

    private static FixtureComposer composerWithRoster(List<FinalizeStepDescriptor> roster) {
        var defaults = new ArrayList<WorkflowDefinition>();
        defaults.add(PlanFixtures.parse(PlanFixtures.TEMPLATE_FILE, PlanFixtures.read(PlanFixtures.TEMPLATE_FILE),
                UnitOrigin.DEFAULT));
        PlanFixtures.subUnits().forEach(subUnit -> defaults.add(subUnit.definition()));
        return new FixtureComposer(new PlanInstanceComposer(PlanFixtures.context(), defaults, roster,
                ((CompositionRules.Loaded) CompositionRules.shipped()).rules(), CompositionChecks.NONE,
                Clock.fixed(PlanFixtures.COMPOSED_AT, ZoneOffset.UTC)));
    }

    /** @return the fixture's Phase 6 steps with the landing step at order 70 beside branch-cleanup */
    private static List<CompositionRequest.Step> finalizeStepsWithBothLandingSteps() {
        var steps = new ArrayList<>(PlanFixtures.FINALIZE_STEPS);
        steps.add(new CompositionRequest.Step(LAND_FILES, 70));
        return steps;
    }

    /**
     * @return the plan template with one transition completing the mandatory landing.files step, so the default
     *         roster with both landing steps passes INV-FIN-1 before the one order check
     */
    private static String templateWithLandFilesCompletion() {
        return PlanFixtures.read(PlanFixtures.TEMPLATE_FILE).replace("""
                state finalize.merge-gate
                    auto test.proceed
                        done -> finalize.merge-barrier
                """, """
                state finalize.merge-gate
                    auto test.proceed
                        done -> finalize.merge-barrier
                            completes default:land-files as done
                """);
    }

    private static CompositionRequest landingRequest(PlanFacts.Builder facts,
            List<CompositionRequest.Step> finalizeSteps) {
        var base = request(CompositionEvent.START, facts.build(), null, List.of(), AT_START);
        var text = templateWithLandFilesCompletion();
        var template = PlanFixtures.parse(PlanFixtures.TEMPLATE_FILE, text, UnitOrigin.PROJECT);
        return new CompositionRequest(base.planId(), base.event(), template,
                List.of(new UnitReference("plan", PlanFixtures.TEMPLATE_FILE, PlanFacts.sha256(text),
                        UnitOrigin.PROJECT)),
                base.subUnits(), base.facts(), base.configHash(), base.providersDigest(), base.waivers(),
                base.position(), base.previous(), base.verificationSteps(), finalizeSteps);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"landing.pull-request, default:branch-cleanup, default:land-files",
            "landing.main, default:branch-cleanup, default:land-files",
            "landing.files, default:land-files, default:branch-cleanup"})
    @DisplayName("the two steps at order 70 compose under each landing variant, the unbound one pruned plan_default")
    void composesUnderEachLandingVariant(String variant, String kept, String pruned) {
        var composer = composerWithRoster(rosterWithBothLandingSteps());
        var facts = PlanFixtures.facts().axis(PlanFacts.Axis.LANDING, PlanFacts.Level.PLAN, variant);

        var result = composer.compose(landingRequest(facts, finalizeStepsWithBothLandingSteps()));
        var instance = assertInstanceOf(CompositionResult.Composed.class, result,
                "the composition passes under " + variant + (result instanceof CompositionResult.Refused refused
                        ? ": " + refused.violations() : "")).instance();
        var landingStepPrunes = instance.header().pruned().stream()
                .filter(prune -> prune.element() == Kind.STEP
                        && (BRANCH_CLEANUP.equals(prune.id()) || LAND_FILES.equals(prune.id())))
                .toList();

        assertAll(
                () -> assertTrue(instance.header().steps().phase6().contains(kept),
                        "the bound landing variant's step stays in the kept steps"),
                () -> assertFalse(instance.header().steps().phase6().contains(pruned),
                        "the unbound landing step leaves the kept steps"),
                () -> assertEquals(List.of(new PrunedElement(Kind.STEP, pruned, PruneReason.PLAN_DEFAULT,
                                "plan.axes.landing")), landingStepPrunes,
                        "the unbound landing step is pruned with its binding level"),
                () -> assertEquals(List.of(), HeaderSchemaCheck.check(instance.header()),
                        "the composed header passes its schema"));
    }

    @Test
    @DisplayName("under landing.files a roster holding only branch-cleanup keeps that step unpruned")
    void keepsUnpairedLandingStep() {
        var composer = composerWithRoster(InvariantFixtures.defaultRoster());
        var facts = PlanFixtures.facts().axis(PlanFacts.Axis.LANDING, PlanFacts.Level.PLAN, "landing.files");

        var result = composer.compose(request(CompositionEvent.START, facts.build(), null, List.of(), AT_START));
        var instance = assertInstanceOf(CompositionResult.Composed.class, result,
                "the unpaired roster composes").instance();

        assertAll(
                () -> assertTrue(instance.header().steps().phase6().contains(BRANCH_CLEANUP),
                        "the only landing step stays kept"),
                () -> assertTrue(instance.header().pruned().stream()
                                .noneMatch(prune -> Kind.STEP == prune.element()
                                        && BRANCH_CLEANUP.equals(prune.id())),
                        "no unpaired landing step is pruned"));
    }

    @Test
    @DisplayName("two kept steps at one order in one composed instance are refused with ORDER_UNIQUE named")
    void refusesTwoKeptStepsAtOneOrder() {
        var firstId = "default:first-" + WorkflowGenerators.identifiers(3, 12).next();
        var secondId = "default:second-" + WorkflowGenerators.identifiers(3, 12).next();
        var roster = new ArrayList<>(InvariantFixtures.defaultRoster());
        roster.add(InvariantFixtures.step(firstId, 85, LaneClass.CORE, false, List.of(), List.of()));
        roster.add(InvariantFixtures.step(secondId, 85, LaneClass.CORE, false, List.of(), List.of()));
        var finalizeSteps = new ArrayList<>(PlanFixtures.FINALIZE_STEPS);
        finalizeSteps.add(new CompositionRequest.Step(firstId, 85));
        finalizeSteps.add(new CompositionRequest.Step(secondId, 85));

        var composer = composerWithRoster(roster);
        var refused = assertInstanceOf(CompositionResult.Refused.class,
                composer.compose(landingRequest(PlanFixtures.facts(), finalizeSteps)),
                "the composition refuses two kept steps at one order");

        assertAll(
                () -> assertEquals(CompositionResult.Refusal.INVARIANT_FAILED, refused.refusal(),
                        "the refusal is the invariant refusal"),
                () -> assertTrue(refused.violations().stream().anyMatch(violation ->
                                violation.contains("ORDER_UNIQUE") && violation.contains(firstId)
                                        && violation.contains(secondId)),
                        "the violation names the rule and both kept steps"));
    }
}
