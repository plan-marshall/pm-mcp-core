/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.finalize.MutationStep.NotMutated;
import de.planmarshall.workflow.finalize.MutationStep.NotMutatedKind;
import de.planmarshall.workflow.finalize.MutationStep.Result;
import de.planmarshall.workflow.finalize.MutationStep.RunStatus;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The pure renderer of {@code ## Surviving Mutants} (Phase Workflows § Pull-Request Body Sections): every surviving
 * mutant with its class, line and mutator and the not-mutated entries with their markers, omitted when there is
 * nothing to state.
 */
@EnableGeneratorController
@DisplayName("Surviving mutants section")
class SurvivingMutantsSectionTest {

    private static String word() {
        return WorkflowGenerators.identifiers(3, 10).next();
    }

    private static int line() {
        return Generators.integers(1, 500).next();
    }

    private static Result result(List<SurvivingMutant> survivors, List<NotMutated> notMutated,
            String notDerivedReason) {
        return Result.builder()
                .status(RunStatus.COMPLETED)
                .survivingMutants(survivors)
                .notMutated(notMutated)
                .killedMutants(0)
                .notDerivedReason(notDerivedReason)
                .findings(List.of())
                .build();
    }

    @Test
    @DisplayName("renders the heading and two surviving mutants with their class, line and mutator")
    void rendersTwoMutants() {
        var className = "com.example." + word();
        var first = new SurvivingMutant(className, line(), "mutator" + word());
        var second = new SurvivingMutant(className, line(), "mutator" + word());

        var section = SurvivingMutantsSection.render(result(List.of(first, second), List.of(), null)).orElseThrow();

        assertAll(
                () -> assertTrue(section.startsWith(SurvivingMutantsSection.HEADING),
                        "the section starts with its heading"),
                () -> assertTrue(section.contains(first.className() + ":" + first.line())
                                && section.contains(first.mutator()),
                        "the first mutant names its class, line and mutator"),
                () -> assertTrue(section.contains(second.className() + ":" + second.line())
                                && section.contains(second.mutator()),
                        "the second mutant names its class, line and mutator"),
                () -> assertEquals(3, section.split("\n").length, "the section has the heading and two lines"));
    }

    @Test
    @DisplayName("omits the section when there is no surviving mutant and no not-mutated entry")
    void omittedWhenNone() {
        assertTrue(SurvivingMutantsSection.render(result(List.of(), List.of(), null)).isEmpty(),
                "the section is omitted when there is nothing to state");
    }

    @Test
    @DisplayName("renders the not-mutated kinds with their markers and a not_derived reason")
    void rendersNotMutatedKinds() {
        var className = "com.example." + word();
        var setting = "mutations." + word();
        var mutant = new SurvivingMutant(className, line(), "mutator" + word());
        var entries = List.of(
                NotMutated.builder().kind(NotMutatedKind.NO_MUTANT).className(className).methodName("m" + word())
                        .build(),
                NotMutated.builder().kind(NotMutatedKind.NO_VIABLE_MUTANT).className(className)
                        .methodName("m" + word()).build(),
                NotMutated.builder().kind(NotMutatedKind.TIMED_OUT).className(className).line(mutant.line())
                        .mutator(mutant.mutator()).build(),
                NotMutated.builder().kind(NotMutatedKind.EXCLUDED).className(className).methodName("m" + word())
                        .setting(setting).build());
        var reason = "no document symbols for " + word();

        var section = SurvivingMutantsSection.render(result(List.of(), entries, reason)).orElseThrow();

        assertAll(
                () -> assertTrue(section.contains("not_mutated: no_mutant"),
                        "the no_mutant marker is rendered"),
                () -> assertTrue(section.contains("not_mutated: no_viable_mutant"),
                        "the no_viable_mutant marker is rendered"),
                () -> assertTrue(section.contains("not_mutated: timed_out"),
                        "the timed_out marker is rendered"),
                () -> assertTrue(section.contains("not_mutated: excluded") && section.contains(setting),
                        "the excluded marker names its setting"),
                () -> assertTrue(section.contains("not_mutated: not_derived") && section.contains(reason),
                        "the not_derived marker carries its reason"));
    }
}
