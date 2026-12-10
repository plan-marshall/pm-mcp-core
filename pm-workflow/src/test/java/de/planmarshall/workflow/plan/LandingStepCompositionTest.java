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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;

/**
 * The landing axis composed into the finalize phase (Workflow DSL § Plan Behaviour Axes, item 1): the bound variant's
 * step states are composed into the phase's file, the phase's own states stay, the variants not bound are pruned states
 * with the reason {@code plan_default} and the level that bound the variant as source fact, and a state two owners
 * declare is refused rather than silently overridden.
 */
@DisplayName("Landing step composition")
class LandingStepCompositionTest {

    private static WorkflowDefinition phase(String... extraStates) {
        var body = new StringBuilder("""
                ---
                name: phase-6-finalize
                description: The finalize phase written for the landing composition test.
                type: subworkflow
                icon: phase.finalize
                entry: start
                exit: completed
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow phase-6-finalize version 1 format 1
                scope subworkflow
                entry start -> finalize.merge-gate

                state finalize.merge-gate
                    auto test.proceed
                        done -> completed

                state completed terminal completed success
                """);
        for (var state : extraStates) {
            body.append("\nstate ").append(state).append("""
                    
                        auto test.proceed
                            done -> completed
                    """);
        }
        return PlanFixtures.parse("phase-6-finalize.pmwf", body.toString(), UnitOrigin.DEFAULT);
    }

    private static WorkflowDefinition landing(String id, String... states) {
        var prefix = id.replace('.', '-');
        var body = new StringBuilder("""
                ---
                name: %1$s
                description: A landing variant written for the landing composition test.
                type: subworkflow
                icon: workflow.default
                entry: start
                exit: continue
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow %1$s version 1 format 1
                scope subworkflow
                entry start -> %2$s.begin

                state %2$s.begin
                    auto test.proceed
                        done -> %2$s.done

                state %2$s.done terminal continue success
                """.formatted(id, prefix));
        for (var state : states) {
            body.append("\nstate ").append(state).append("""
                    
                        auto test.proceed
                            done -> finalize.merge-gate
                    """);
        }
        return PlanFixtures.parse(id.replace('.', '-') + ".pmwf", body.toString(), UnitOrigin.DEFAULT);
    }

    private static PlanFacts.BoundVariant bound(String variant, PlanFacts.Level level) {
        return new PlanFacts.BoundVariant(PlanFacts.Axis.LANDING, variant, level);
    }

    /** @return a sub-workflow of another axis, to prove the merge refuses it */
    private static WorkflowDefinition askVariant() {
        return PlanFixtures.parse("ask.questions-only.pmwf", """
                ---
                name: ask.questions-only
                description: A variant of another axis.
                type: subworkflow
                icon: workflow.default
                entry: start
                exit: continue
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow ask.questions-only version 1 format 1
                scope subworkflow
                entry start -> ask.begin

                state ask.begin
                    auto test.proceed
                        done -> ask.done

                state ask.done terminal continue success
                """, UnitOrigin.DEFAULT);
    }

    @Test
    @DisplayName("the bound variant's states compose into the phase and the others are pruned plan_default")
    void mergesBoundAndPrunesOthers() {
        var merged = LandingStepComposition.merge(phase(), bound("landing.main", PlanFacts.Level.PROJECT),
                List.of(landing("landing.pull-request", "finalize.push-barrier", "finalize.create-pr"),
                        landing("landing.main", "finalize.land-main"),
                        landing("landing.files", "finalize.land-files")));

        assertAll(
                () -> assertTrue(merged.phase().states().containsKey("finalize.land-main"),
                        "The bound variant's state is composed into the phase"),
                () -> assertTrue(merged.phase().states().containsKey("finalize.merge-gate"),
                        "The phase's own states stay"),
                () -> assertFalse(merged.phase().states().containsKey("finalize.push-barrier"),
                        "A variant not bound contributes no state"),
                () -> assertFalse(merged.phase().states().containsKey("finalize.land-files"),
                        "The other variant contributes no state either"),
                () -> assertEquals(List.of("finalize.push-barrier", "finalize.create-pr", "finalize.land-files"),
                        merged.pruned().stream().map(PrunedElement::id).toList(),
                        "Every state of the variants not bound is listed"),
                () -> assertTrue(merged.pruned().stream()
                                .allMatch(prune -> prune.reason() == PruneReason.PLAN_DEFAULT),
                        "The prunes carry the plan_default reason"),
                () -> assertTrue(merged.pruned().stream()
                                .allMatch(prune -> "project.axes.landing".equals(prune.sourceFact())),
                        "The prunes carry the binding level as source fact"));
    }

    @Test
    @DisplayName("the phase's identity and its step-facing declarations stay as they are")
    void keepsPhaseIdentity() {
        var phase = phase();
        var merged = LandingStepComposition.merge(phase, bound("landing.files", PlanFacts.Level.PLAN),
                List.of(landing("landing.files", "finalize.land-files")));

        assertAll(
                () -> assertEquals(phase.id(), merged.phase().id(), "The composed file keeps the phase's id"),
                () -> assertEquals(phase.scope(), merged.phase().scope(), "The composed file keeps the scope"),
                () -> assertEquals(phase.startState(), merged.phase().startState(), "The start state stays"),
                () -> assertEquals(phase.entryBindings(), merged.phase().entryBindings(), "The phase's entries stay"),
                () -> assertTrue(merged.pruned().isEmpty(), "A single bound variant prunes nothing"));
    }

    @Test
    @DisplayName("a state the phase declares itself is refused, never silently overridden")
    void refusesCollision() {
        var thePhase = phase();
        var theBound = bound("landing.main", PlanFacts.Level.MACHINE);
        var theVariants = List.of(landing("landing.main", "finalize.merge-gate"));

        var collision = assertThrows(IllegalArgumentException.class,
                () -> LandingStepComposition.merge(thePhase, theBound, theVariants),
                "A step state has exactly one owner");

        assertTrue(collision.getMessage().contains("finalize.merge-gate"),
                "The refusal names the state declared twice");
    }

    @Test
    @DisplayName("a bound variant whose tree is not supplied is refused")
    void refusesMissingTree() {
        var thePhase = phase();
        var theBound = bound("landing.main", PlanFacts.Level.MACHINE);
        var theVariants = List.of(landing("landing.files", "finalize.land-files"));

        var missing = assertThrows(IllegalArgumentException.class,
                () -> LandingStepComposition.merge(thePhase, theBound, theVariants),
                "The bound variant's tree must be supplied");

        assertTrue(missing.getMessage().contains("landing.main"), "The refusal names the variant");
    }

    @Test
    @DisplayName("a tree that is no landing variant, and another axis, are refused")
    void refusesWrongAxis() {
        var thePhase = phase();
        var asking = new PlanFacts.BoundVariant(PlanFacts.Axis.ASKING, PlanFacts.Axis.ASKING.shipped(),
                PlanFacts.Level.PLAN);
        var others = List.of(landing("landing.main", "finalize.land-main"));
        var theBound = bound("landing.main", PlanFacts.Level.PLAN);
        var mixed = List.of(askVariant(), landing("landing.main", "finalize.land-main"));

        var wrongAxis = assertThrows(IllegalArgumentException.class,
                () -> LandingStepComposition.merge(thePhase, asking, others),
                "The merge composes the landing axis only");
        var wrongTree = assertThrows(IllegalArgumentException.class,
                () -> LandingStepComposition.merge(thePhase, theBound, mixed),
                "A tree of another axis is no landing variant");

        assertAll(
                () -> assertTrue(wrongAxis.getMessage().contains("asking"), "The refusal names the axis"),
                () -> assertTrue(wrongTree.getMessage().contains("ask.questions-only"),
                        "The refusal names the unit"));
    }

    @Test
    @DisplayName("a state a second landing variant declares is refused, and a variant supplied twice too")
    void refusesDuplicateStates() {
        var thePhase = phase();
        var theBound = bound("landing.main", PlanFacts.Level.PLAN);
        var twiceDeclared = List.of(landing("landing.main", "finalize.land-main"),
                landing("landing.files", "finalize.land-main"));
        var twiceSupplied = List.of(landing("landing.main", "finalize.land-main"),
                landing("landing.main", "finalize.land-main"));
        var unboundCollides = List.of(landing("landing.main", "finalize.land-main"),
                landing("landing.files", "finalize.merge-gate"));

        var collision = assertThrows(IllegalArgumentException.class,
                () -> LandingStepComposition.merge(thePhase, theBound, twiceDeclared),
                "A state two variants declare is refused");
        var twice = assertThrows(IllegalArgumentException.class,
                () -> LandingStepComposition.merge(thePhase, theBound, twiceSupplied),
                "A variant supplied twice is refused");
        var unboundCollision = assertThrows(IllegalArgumentException.class,
                () -> LandingStepComposition.merge(thePhase, theBound, unboundCollides),
                "An unbound variant's state the phase declares is refused too");

        assertAll(
                () -> assertTrue(collision.getMessage().contains("finalize.land-main"),
                        "The refusal names the state declared twice"),
                () -> assertTrue(twice.getMessage().contains("supplied twice"),
                        "The refusal names the duplicated variant"),
                () -> assertTrue(unboundCollision.getMessage().contains("finalize.merge-gate"),
                        "The refusal names the unbound state the phase declares"));
    }

    @Test
    @DisplayName("a bound variant that declares no step state is refused")
    void refusesVariantWithoutStepState() {
        var thePhase = phase();
        var theBound = bound("landing.main", PlanFacts.Level.MACHINE);
        var bare = List.of(landing("landing.main"));

        var refused = assertThrows(IllegalArgumentException.class,
                () -> LandingStepComposition.merge(thePhase, theBound, bare),
                "A landing variant owes at least one step state");

        assertTrue(refused.getMessage().contains("no step state"), "The refusal names the missing step state");
    }

    @Test
    @DisplayName("only the finalize phase holds the landing step states")
    void holdsLandingSteps() {
        assertAll(
                () -> assertTrue(LandingStepComposition.holdsLandingSteps(phase()), "The phase is the landing's home"),
                () -> assertFalse(LandingStepComposition.holdsLandingSteps(landing("landing.main")),
                        "A landing variant is not the phase"));
    }

    /**
     * The tripwire of PLAN-V2-288 (the landing of PLAN-V2-286, finding L3-1). The pin reads the landing variant from a
     * call of the plan unit, a call of a composed file, or a variant merged into the finalize phase, and skips the
     * shipped variant because the specification declares its step state the phase's own. A plan bound to the shipped
     * default {@code landing.pull-request} with no landing call is therefore unpinned, and an immune event whose facts
     * carry {@code landing.main} rebinds the landing axis mid-plan. That gap is inert only while nothing wires the merge
     * anywhere: it composes a non-shipped bound variant's step states and writes the axis's prunes, but records no bound
     * variant id, and it refuses the shipped variant's steps. This test fails as soon as a production class of this
     * module calls the merge, whether or not the pin is adapted, and the change that wires it must replace this test
     * with the positive test of the recorded signal. The assembly that owns the wiring is outside this module's reach,
     * so its own plan owes the pin's signal.
     * <p>
     * The scan reads the module's {@code src/main/java} from the surefire working directory, the idiom of
     * {@code HandWrittenDoubleScanTest}, and matches over the source with every run of whitespace removed, so a call
     * split between the type and its member cannot slip through. The shapes are the qualified call
     * {@code LandingStepComposition.merge(}, the method reference {@code LandingStepComposition::merge} and the static
     * import, single-member ({@code LandingStepComposition.merge;}) or wildcard ({@code LandingStepComposition.*;});
     * those are every legal form, because a static method of another class is not in scope by package membership, so a
     * bare {@code merge(...)} in this package does not compile. A comment that spells the call with its parenthesis does
     * fail the guard by design: stripping comments with a pattern can hide a real call behind a {@code //} inside a
     * string literal, and a false failure costs a rephrase while a false pass costs the gap. Prose names the method as
     * {@code {@link LandingStepComposition#merge}}, which carries no call shape.
     */
    @Test
    @DisplayName("no production caller wires the merge yet, the tripwire of PLAN-V2-288")
    void noProductionCallerWiresTheMergeYet() {
        var callers = productionCallersOfTheMerge();

        assertEquals(List.of(), callers, "PLAN-V2-288: a production caller of merge appeared");
    }

    /** @return every production source that calls the merge, the module's own class excepted */
    private static List<String> productionCallersOfTheMerge() {
        var sources = Path.of("src/main/java");
        var callers = new ArrayList<String>();
        try (var files = Files.walk(sources)) {
            files.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> !"LandingStepComposition.java".equals(path.getFileName().toString()))
                    .filter(path -> callsTheMerge(source(path)))
                    .sorted()
                    .forEach(path -> callers.add(sources.relativize(path).toString().replace('\\', '/')));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return callers;
    }

    /** @return whether the source calls, imports or references the merge under any of its legal shapes */
    private static boolean callsTheMerge(String source) {
        var compact = source.replaceAll("\\s+", "");
        return compact.contains("LandingStepComposition.merge(") || compact.contains("LandingStepComposition::merge")
                || compact.contains("LandingStepComposition.merge;") || compact.contains("LandingStepComposition.*;");
    }

    /** @return the text of the file, an unreadable file failing the scan instead of reading as no caller */
    private static String source(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
