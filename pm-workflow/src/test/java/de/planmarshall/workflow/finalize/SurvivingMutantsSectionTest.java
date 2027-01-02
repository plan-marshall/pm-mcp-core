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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.finalize.MutationStep.NotMutated;
import de.planmarshall.workflow.finalize.MutationStep.NotMutatedKind;
import de.planmarshall.workflow.finalize.MutationStep.Result;
import de.planmarshall.workflow.finalize.MutationStep.RunStatus;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The pure renderer of {@code ## Surviving Mutants} (Phase Workflows § Pull-Request Body Sections): every surviving
 * mutant with its file, line, mutator and reason, the not-mutated entries with their markers, omitted when there is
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

    private static String path() {
        return "src/main/java/" + word() + "/" + word() + ".java";
    }

    private static Result result(List<SurvivingMutant> survivors, List<NotMutated> notMutated,
            String notDerivedReason) {
        return result(RunStatus.COMPLETED, survivors, notMutated, notDerivedReason);
    }

    private static Result result(RunStatus status, List<SurvivingMutant> survivors, List<NotMutated> notMutated,
            String notDerivedReason) {
        return Result.builder()
                .status(status)
                .survivingMutants(survivors)
                .notMutated(notMutated)
                .killedMutants(0)
                .notDerivedReason(notDerivedReason)
                .findings(List.of())
                .build();
    }

    @Test
    @DisplayName("renders the heading and two surviving mutants with file, line, mutator, class and reason")
    void rendersTwoMutants() {
        var className = word() + "." + word();
        var filePath = path();
        var first = new SurvivingMutant(filePath, line(), word(), className, SurvivingMutant.Reason.SURVIVED);
        var second = new SurvivingMutant(path(), line(), word(), null, SurvivingMutant.Reason.NO_COVERAGE);

        var section = SurvivingMutantsSection.render(result(List.of(first, second), List.of(), null)).orElseThrow();

        assertAll(
                () -> assertTrue(section.startsWith(SurvivingMutantsSection.HEADING),
                        "the section starts with its heading"),
                () -> assertTrue(section.contains(first.filePath() + ":" + first.line())
                        && section.contains(first.mutator())
                        && section.contains("survived")
                        && section.contains(first.className()),
                        "the first mutant names file, line, mutator, reason and class"),
                () -> assertTrue(section.contains(second.filePath() + ":" + second.line())
                        && section.contains(second.mutator())
                        && section.contains("no_coverage"),
                        "the second mutant names file, line, mutator and reason"),
                () -> assertFalse(section.contains("class `null`"),
                        "a mutant without a class renders no class marker"),
                () -> assertEquals(3, section.split("\n").length, "the section has the heading and two lines"));
    }

    @Test
    @DisplayName("omits the section when a completed run has no surviving mutant and no not-mutated entry")
    void omittedWhenNone() {
        assertTrue(SurvivingMutantsSection.render(result(List.of(), List.of(), null)).isEmpty(),
                "the section is omitted when there is nothing to state");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = RunStatus.class, names = {"FAILED", "INDETERMINATE"})
    @DisplayName("a failed or indeterminate run renders its status and never a clean empty section")
    void failedOrIndeterminateRendersStatus(RunStatus status) {
        var section = SurvivingMutantsSection.render(result(status, List.of(), List.of(), null));

        assertAll(
                () -> assertTrue(section.isPresent(), "a failed or indeterminate run is rendered"),
                () -> assertTrue(section.orElseThrow().startsWith(SurvivingMutantsSection.HEADING),
                        "the section starts with its heading"),
                () -> assertTrue(section.orElseThrow().contains("- status: " + status.wireName()),
                        "the section names the run's status"),
                () -> assertFalse(section.orElseThrow().contains("- surviving:"),
                        "a failed run is never shown as surviving mutants"));
    }

    @Test
    @DisplayName("renders the not-mutated kinds with their markers, range forms and exclusion clauses")
    void rendersNotMutatedKinds() {
        var className = word() + "." + word();
        var filePath = path();
        var setting = word() + "." + word();
        var comment = word() + " " + word();
        var mutant = new TimedOutMutant(filePath, line(), word(), className);
        var entries = List.of(
                NotMutated.builder().kind(NotMutatedKind.NO_MUTANT).filePath(filePath).className(className)
                        .methodName(word()).line(11).build(),
                NotMutated.builder().kind(NotMutatedKind.NO_VIABLE_MUTANT).filePath(filePath)
                        .line(30).endLine(40).build(),
                NotMutated.builder().kind(NotMutatedKind.TIMED_OUT).filePath(filePath).className(className)
                        .line(mutant.line()).mutator(mutant.mutator()).build(),
                NotMutated.builder().kind(NotMutatedKind.EXCLUDED).filePath(filePath).className(className)
                        .methodName(word()).setting(setting).build(),
                NotMutated.builder().kind(NotMutatedKind.EXCLUDED).filePath(filePath).className(className)
                        .methodName(word()).comment(comment).build(),
                NotMutated.builder().kind(NotMutatedKind.EXCLUDED).filePath(filePath).className(className)
                        .methodName(word()).build());
        var reason = "no document symbols for " + word();

        var section = SurvivingMutantsSection.render(result(List.of(), entries, reason)).orElseThrow();

        assertAll(
                () -> assertTrue(section.contains("not_mutated: no_mutant")
                        && section.contains(filePath + " " + className),
                        "the no_mutant marker names the file and method"),
                () -> assertTrue(section.contains("not_mutated: no_viable_mutant")
                        && section.contains(filePath + ":30-40"),
                        "the range not_mutated marker renders file:start-end"),
                () -> assertTrue(section.contains("not_mutated: timed_out")
                        && section.contains(mutant.mutator()) && section.contains(className),
                        "the timed_out marker names its mutator and class"),
                () -> assertTrue(section.contains("not_mutated: excluded")
                        && section.contains("(setting `" + setting + "`)"),
                        "the excluded marker names its setting in parentheses"),
                () -> assertTrue(section.contains("(comment `" + comment + "`)"),
                        "the comment-named exclusion renders its comment"),
                () -> assertTrue(section.lines().anyMatch(line -> line.startsWith("- not_mutated: excluded:")
                                && !line.contains("(setting") && !line.contains("(comment")),
                        "the status-alone exclusion renders no parenthetical"),
                () -> assertTrue(section.contains("not_mutated: not_derived") && section.contains(reason),
                        "the not_derived marker carries its reason"));
    }
}
