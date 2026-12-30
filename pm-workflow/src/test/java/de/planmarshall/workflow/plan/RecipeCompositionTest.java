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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.engine.CompositionEvent;
import de.planmarshall.workflow.engine.InstancePosition;
import de.planmarshall.workflow.plan.PlanInstanceHeader.Posture;
import de.planmarshall.workflow.unit.UnitLoadResult;
import de.planmarshall.workflow.unit.UnitResolver;
import de.planmarshall.workflow.unit.VerificationContext;
import de.planmarshall.workflow.verify.InvariantFixtures;

/**
 * The recipe's composition: the recipe unit is composed in place of the plan unit, its own harvest and outline phases
 * first and the plan's shared phases after them; an empty harvest prunes every step below order 900 with
 * {@code empty_harvest}.
 */
@DisplayName("Recipe composition")
class RecipeCompositionTest {

    // Contract fixtures: the recipe workflow text, phase file names, scope metadata and fixture identifiers are the
    // workflow DSL contract in this test.
    private static final String RECIPE_FILE = "recipe-sample.pmwf";

    private static final String RECIPE_TEXT = """
            ---
            name: Recipe sample
            description: A recipe written for the composer tests.
            type: recipe
            icon: workflow.default
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            ---
            workflow recipe-sample version 1 format 1
            scope plan
            start recipe.harvest

            state recipe.harvest
                call recipe-harvest entry start
                    done -> recipe.outline
                    stepped_out -> plan.return

            state recipe.outline
                call recipe-outline entry start
                    done -> phases.plan
                    stepped_out -> plan.return

            state phases.plan
                call phase-4-plan entry start
                    done -> phases.execute
                    stepped_out -> plan.return

            state phases.execute
                call phase-5-execute entry start
                    done -> phases.sanity
                    stepped_out -> plan.return

            state phases.sanity
                call phase-sanity-check entry start
                    done -> phases.finalize
                    stepped_out -> plan.return

            state phases.finalize
                call phase-6-finalize entry start
                    done -> completed
                    stepped_out -> plan.return

            state plan.return terminal returned failure

            state completed terminal completed success
            """;

    private static String simplePhase(String id, String statePrefix) {
        return """
                ---
                name: %1$s
                description: A phase written for the recipe composition tests.
                type: subworkflow
                icon: workflow.default
                entry: start
                exit: done
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow %1$s version 1 format 1
                scope subworkflow
                entry start -> %2$s.pass

                state %2$s.pass
                    auto test.proceed
                        done -> %2$s.done

                state %2$s.done terminal done success
                """.formatted(id, statePrefix);
    }

    private static final String FINALIZE_TEXT = """
            ---
            name: phase-6-finalize
            description: The finalize phase written for the recipe composition tests.
            type: subworkflow
            icon: workflow.default
            entry: start
            exit: done
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            ---
            workflow phase-6-finalize version 1 format 1
            scope subworkflow
            entry start -> finalize.create-pr

            state finalize.create-pr
                auto test.proceed
                    done -> finalize.branch-cleanup
                        completes default:create-pr as done

            state finalize.branch-cleanup
                auto test.proceed
                    done -> finalize.emit-landing
                        completes default:branch-cleanup as done

            state finalize.emit-landing
                auto test.proceed
                    done -> finalize.archive-plan
                        completes default:emit-landing as done

            state finalize.archive-plan
                auto test.proceed
                    done -> finalize.done
                        completes default:archive-plan as done

            state finalize.done terminal done success
            """;

    private static Map<String, String> unitTexts() {
        var texts = new LinkedHashMap<String, String>();
        texts.put(RECIPE_FILE, RECIPE_TEXT);
        texts.put("recipe-harvest.pmwf", simplePhase("recipe-harvest", "harvest"));
        texts.put("recipe-outline.pmwf", simplePhase("recipe-outline", "outline"));
        texts.put("phase-4-plan.pmwf", simplePhase("phase-4-plan", "plan"));
        texts.put("phase-5-execute.pmwf", simplePhase("phase-5-execute", "execute"));
        texts.put("phase-sanity-check.pmwf", simplePhase("phase-sanity-check", "sanity"));
        texts.put("phase-6-finalize.pmwf", FINALIZE_TEXT);
        return texts;
    }

    private static WorkflowDefinition parse(String file, String text) {
        return PlanFixtures.parse(file, text, UnitOrigin.DEFAULT);
    }

    private static CompositionRequest request(CompositionEvent event, PlanFacts facts,
            PlanInstance previous) {
        return request(event, facts, previous, RECIPE_TEXT);
    }

    private static CompositionRequest request(CompositionEvent event, PlanFacts facts,
            PlanInstance previous, String recipeText) {
        var texts = unitTexts();
        texts.put(RECIPE_FILE, recipeText);
        return request(event, facts, previous, texts);
    }

    private static CompositionRequest request(CompositionEvent event, PlanFacts facts,
            PlanInstance previous, Map<String, String> texts) {
        var recipeText = texts.get(RECIPE_FILE);
        var template = parse(RECIPE_FILE, recipeText);
        var subUnits = new ArrayList<CompositionRequest.SubUnit>();
        texts.forEach((file, text) -> {
            if (!RECIPE_FILE.equals(file)) {
                var definition = parse(file, text);
                subUnits.add(new CompositionRequest.SubUnit(new UnitReference(definition.id(), file,
                        PlanFacts.sha256(text), UnitOrigin.DEFAULT), definition));
            }
        });
        return new CompositionRequest("recipe-test-plan", event, template,
                List.of(new UnitReference("plan", RECIPE_FILE, PlanFacts.sha256(recipeText), UnitOrigin.DEFAULT)),
                subUnits, facts, PlanFacts.sha256("effective configuration"), null, List.of(),
                InstancePosition.at("recipe.harvest"), previous, List.of(), PlanFixtures.FINALIZE_STEPS);
    }

    private static FixtureComposer composer() {
        return composer(unitTexts());
    }

    private static FixtureComposer composer(Map<String, String> texts) {
        var defaults = new ArrayList<WorkflowDefinition>();
        texts.values().forEach(text -> defaults.add(parse("fixture.pmwf", text)));
        VerificationContext context = PlanFixtures.context();
        return new FixtureComposer(new PlanInstanceComposer(context, defaults, InvariantFixtures.defaultRoster(),
                ((CompositionRules.Loaded) CompositionRules.shipped()).rules(), CompositionChecks.NONE,
                Clock.fixed(PlanFixtures.COMPOSED_AT, ZoneOffset.UTC)));
    }

    private static PlanFacts facts(CompositionEvent event) {
        var builder = PlanFacts.builder().lane(PlanInstanceHeader.Lane.DEEP).posture(Posture.FULL)
                .configuration("integrations.sonar", "sonarcloud")
                .configuration("derived.push_remote", "origin");
        if (event == CompositionEvent.EMPTY_HARVEST) {
            builder.postRun("empty_harvest");
        }
        return builder.build();
    }

    private static PlanInstance composed(CompositionResult result) {
        if (result instanceof CompositionResult.Refused refused) {
            throw new AssertionError("composition refused: " + String.join(" | ", refused.violations()));
        }
        return assertInstanceOf(CompositionResult.Composed.class, result, "the composition composes a version")
                .instance();
    }

    @Test
    @DisplayName("composes the recipe's harvest and outline phases first then the plan's shared phases")
    void composesRecipeRoot() {
        var instance = composed(composer().compose(request(CompositionEvent.START,
                facts(CompositionEvent.START), null)));

        var rootStates = new ArrayList<>(instance.unit().states().values());
        var callTargets = rootStates.stream()
                .filter(state -> state.behavior() instanceof StateBehavior.SubWorkflowCall)
                .map(state -> ((StateBehavior.SubWorkflowCall) state.behavior()).subWorkflowId())
                .toList();

        assertAll(
                () -> assertEquals("recipe.harvest", instance.unit().startState(),
                        "the recipe root starts at the recipe's harvest state"),
                () -> assertEquals(List.of("recipe-harvest", "recipe-outline", "phase-4-plan",
                                "phase-5-execute", "phase-sanity-check", "phase-6-finalize"), callTargets,
                        "the root calls recipe phases then plan shared phases"),
                () -> assertTrue(instance.units().stream().anyMatch(unit -> "recipe-harvest".equals(unit.unit())),
                        "the recipe harvest phase composes as its own file"),
                () -> assertTrue(instance.units().stream().anyMatch(unit -> "phase-6-finalize".equals(unit.unit())),
                        "the shared finalize phase composes as its own file"));
    }

    @Test
    @DisplayName("an empty harvest prunes every step below order 900 with empty_harvest")
    void emptyHarvestPrunesSteps() {
        var composer = composer();
        var start = composed(composer.compose(request(CompositionEvent.START, facts(CompositionEvent.START), null)));
        var empty = composed(composer.compose(request(CompositionEvent.EMPTY_HARVEST,
                facts(CompositionEvent.EMPTY_HARVEST), start)));

        var below900 = PlanFixtures.FINALIZE_STEPS.stream().filter(step -> step.order() < 900)
                .map(CompositionRequest.Step::id).toList();
        var prunes = empty.header().pruned().stream()
                .filter(prune -> prune.reason() == PruneReason.EMPTY_HARVEST).map(PrunedElement::id).toList();
        var postRunSteps = PlanFixtures.FINALIZE_STEPS.stream().filter(step -> step.order() >= 900)
                .map(CompositionRequest.Step::id).toList();

        assertAll(
                () -> assertEquals(CompositionEvent.EMPTY_HARVEST, empty.header().event(),
                        "the empty harvest composes event empty_harvest"),
                () -> assertEquals(below900, prunes,
                        "every step below order 900 is pruned with empty_harvest"),
                () -> assertEquals(postRunSteps, empty.header().steps().phase6(),
                        "the post-run band of steps is kept"));
    }

    private static UnitResolver resolver(Map<String, WorkflowDefinition> compiled,
            Map<String, WorkflowDefinition> machine, Map<String, WorkflowDefinition> project) {
        return assertInstanceOf(UnitResolver.Accepted.class, UnitResolver.of(compiled,
                UnitLoadResult.verified(machine), UnitLoadResult.verified(project)), "the recipe fixture levels verify")
                .resolver();
    }

    @Test
    @DisplayName("a resolved recipe template carries its level origin into the plan template reference")
    void recipeTemplateOriginFromResolver() {
        var texts = unitTexts();
        var compiled = new LinkedHashMap<String, WorkflowDefinition>();
        texts.forEach((file, text) -> {
            var definition = parse(file, text);
            compiled.put(definition.id(), definition);
        });
        var recipe = compiled.get("recipe-sample");
        var request = request(CompositionEvent.START, facts(CompositionEvent.START), null);
        var projectResolver = resolver(compiled, Map.of(), Map.of("recipe-sample", recipe));
        var machineResolver = resolver(compiled, Map.of("recipe-sample", recipe), Map.of());
        var compiledResolver = resolver(compiled, Map.of(), Map.of());
        var project = composed(composer().compose(request, projectResolver));
        var machine = composed(composer().compose(request, machineResolver));
        var compiledUnit = composed(composer().compose(request, compiledResolver));

        assertAll(
                () -> assertEquals(UnitOrigin.PROJECT, templateOrigin(project),
                        "the project recipe template origin is in the header"),
                () -> assertEquals(UnitOrigin.MACHINE, templateOrigin(machine),
                        "the machine recipe template origin is in the header"),
                () -> assertEquals(UnitOrigin.DEFAULT, templateOrigin(compiledUnit),
                        "the compiled recipe template origin is in the header"),
                () -> assertEquals(projectResolver.resolve("recipe-sample").orElseThrow().digest(),
                        project.header().inputs().templates().getFirst().digest(),
                        "the header records the project recipe copy's digest"),
                () -> assertEquals(machineResolver.resolve("recipe-sample").orElseThrow().digest(),
                        machine.header().inputs().templates().getFirst().digest(),
                        "the header records the machine recipe copy's digest"),
                () -> assertEquals(compiledResolver.resolve("recipe-sample").orElseThrow().digest(),
                        compiledUnit.header().inputs().templates().getFirst().digest(),
                        "the header records the compiled recipe copy's digest"),
                () -> assertEquals("plan", project.header().inputs().templates().getFirst().unit(),
                        "the template reference keeps the plan unit name"));
    }

    private static UnitOrigin templateOrigin(PlanInstance instance) {
        return instance.header().inputs().templates().getFirst().origin();
    }

    @Test
    @DisplayName("a recipe instance keeps the plan-wide execute invariant refusing a direct commit")
    void recipeKeepsPlanWideExecuteInvariant() {
        var mutated = RECIPE_TEXT.replace("""
                state recipe.harvest
                    call recipe-harvest entry start
                        done -> recipe.outline
                        stepped_out -> plan.return""", """
                state recipe.harvest
                    auto git.stage-and-commit
                        committed -> recipe.outline""");
        var result = composer().compose(request(CompositionEvent.START, facts(CompositionEvent.START), null,
                mutated));

        var refused = assertInstanceOf(CompositionResult.Refused.class, result,
                "the recipe's direct commit violates the execute invariant");
        assertTrue(refused.violations().stream().anyMatch(violation -> violation.contains("INV-EXEC-2")),
                "the refusal names INV-EXEC-2 of the shared execute phase");
    }

    @Test
    @DisplayName("a recipe that omits the shared execute phase is refused, not accepted through an early return")
    void recipeWithoutExecuteKeepsDirectCommitProhibition() {
        var withoutExecute = RECIPE_TEXT.replace("""
                state phases.plan
                    call phase-4-plan entry start
                        done -> phases.execute
                        stepped_out -> plan.return

                state phases.execute
                    call phase-5-execute entry start
                        done -> phases.sanity
                        stepped_out -> plan.return
                """, """
                state phases.plan
                    call phase-4-plan entry start
                        done -> phases.sanity
                        stepped_out -> plan.return
                """);
        var result = composer().compose(request(CompositionEvent.START, facts(CompositionEvent.START), null,
                withoutExecute));

        var refused = assertInstanceOf(CompositionResult.Refused.class,
                result, "a recipe without the shared execute phase is refused");
        assertTrue(refused.violations().stream().anyMatch(violation -> violation.contains("INV-EXEC-2")
                        && violation.contains("phase-5-execute")),
                "the refusal names INV-EXEC-2 and the missing execute phase");
    }

    @Test
    @DisplayName("a recipe composition binds its asking call site to the plan axes")
    void recipeBindsPlanAxes() {
        var recipe = RECIPE_TEXT.replace("""
                state recipe.outline
                    call recipe-outline entry start
                        done -> phases.plan
                        stepped_out -> plan.return""", """
                state recipe.outline
                    call recipe-outline entry start
                        done -> recipe.ask
                        stepped_out -> plan.return

                state recipe.ask
                    call ask.questions-only
                        continue -> phases.plan
                        stepped_out -> plan.return""");
        var texts = unitTexts();
        texts.put(RECIPE_FILE, recipe);
        PlanFixtures.subUnits().stream()
                .filter(subUnit -> subUnit.definition().id().startsWith("ask."))
                .forEach(subUnit -> texts.put(subUnit.definition().id().replace('.', '-') + ".pmwf",
                        PlanFixtures.subUnitText(subUnit.definition().id().replace('.', '-') + ".pmwf")));
        var facts = facts(CompositionEvent.START).withBoundVariant(PlanFacts.Axis.ASKING,
                PlanFixtures.KEY_POINTS);
        var instance = composed(composer(texts).compose(request(CompositionEvent.START, facts, null, texts)));
        var ask = assertInstanceOf(StateBehavior.SubWorkflowCall.class,
                instance.unit().states().get("recipe.ask").behavior(),
                "the recipe asking state composes as a call");
        var pruned = instance.header().pruned().stream()
                .filter(prune -> prune.reason() == PruneReason.PLAN_DEFAULT).toList();
        var expectedPruned = PlanFacts.Axis.ASKING.variants().stream()
                .filter(variant -> !PlanFixtures.KEY_POINTS.equals(variant))
                .map(variant -> new PrunedElement(PrunedElement.Kind.CALL, "recipe.ask/" + variant,
                        PruneReason.PLAN_DEFAULT, "plan.axes.asking"))
                .toList();

        assertAll(
                () -> assertEquals(PlanFixtures.KEY_POINTS, ask.subWorkflowId(),
                        "the plan level binds the recipe call's variant"),
                () -> assertEquals(expectedPruned, pruned,
                        "the other variants are pruned with the plan source fact"),
                () -> assertTrue(instance.header().inputs().templates().stream()
                                .anyMatch(reference -> PlanFixtures.KEY_POINTS.equals(reference.unit())),
                        "the bound variant is among the composed templates"));
    }

    @Test
    @DisplayName("a recipe that omits the shared finalize phase is refused, not accepted through an early return")
    void recipeWithoutFinalizeIsRefused() {
        var withoutFinalize = RECIPE_TEXT.replace("""
                state phases.finalize
                    call phase-6-finalize entry start
                        done -> completed
                        stepped_out -> plan.return\
                """, """
                state phases.finalize
                    auto test.proceed
                        done -> completed\
                """);
        var result = composer().compose(request(CompositionEvent.START, facts(CompositionEvent.START), null,
                withoutFinalize));

        var refused = assertInstanceOf(CompositionResult.Refused.class,
                result, "a recipe without the shared finalize phase is refused");
        assertTrue(refused.violations().stream().anyMatch(violation -> violation.contains("INV-FIN-4")
                        && violation.contains("phase-6-finalize")),
                "the refusal names INV-FIN-4 and the missing finalize phase");
    }
}
