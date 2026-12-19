/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.unit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.unit.DesignableUnits.Verdict;

/**
 * The closed registry of the designable units, pinned to Workflow DSL § Designable Workflow Units, item 1: the phase
 * sub-workflows, the land lane, the sub-workflow units, the remediation units, the closed plan behaviour axis variants
 * and the workflows of the machine's and the project's own recipes are designable; every other name (the plan unit,
 * chat, an axis variant outside its list, the compiled-only units) is compiled only.
 */
@EnableGeneratorController
@DisplayName("Designable units")
class DesignableUnitsTest {

    // Contract fixtures: the unit names and axis variant names below are the specification's closed set.
    private static final Set<String> SPECIFICATION_DESIGNABLE = Set.of("phase-1-init", "phase-2-refine",
            "phase-3-outline", "phase-4-plan", "phase-5-execute", "phase-sanity-check", "phase-6-finalize", "land",
            "sanity-check", "git.commit_and_push", "replan", "adjudicate.decisions", "landing.pull-request",
            "landing.main", "landing.files", "method.test-first", "method.tests-after", "ask.every-phase",
            "ask.key-points", "ask.questions-only");

    @Test
    @DisplayName("the registry equals the specification's item 1 in unit ids and file names")
    void pinsTheClosedSetToTheSpecification() {
        var itemOneFiles = Set.of("phase-1-init.pmwf", "phase-2-refine.pmwf", "phase-3-outline.pmwf",
                "phase-4-plan.pmwf", "phase-5-execute.pmwf", "phase-sanity-check.pmwf", "phase-6-finalize.pmwf",
                "land.pmwf", "sanity-check.pmwf", "git-commit-and-push.pmwf", "remediation-qgate-findings.pmwf",
                "replan.pmwf", "adjudicate-decisions.pmwf", "landing-pull-request.pmwf", "landing-main.pmwf",
                "landing-files.pmwf", "method-test-first.pmwf", "method-tests-after.pmwf", "ask-every-phase.pmwf",
                "ask-key-points.pmwf", "ask-questions-only.pmwf");
        var expectedOrder = List.of("phase-1-init", "phase-2-refine", "phase-3-outline", "phase-4-plan",
                "phase-5-execute", "phase-sanity-check", "phase-6-finalize", "land", "sanity-check",
                "git.commit_and_push", "replan", "adjudicate.decisions", "landing.pull-request", "landing.main",
                "landing.files", "method.test-first", "method.tests-after", "ask.every-phase", "ask.key-points",
                "ask.questions-only");

        assertAll(
                () -> assertEquals(SPECIFICATION_DESIGNABLE, DesignableUnits.designable(),
                        "the designable set is the closed specification item 1"),
                () -> assertEquals(expectedOrder, List.copyOf(DesignableUnits.designable()),
                        "the designable set keeps phase order"),
                () -> SPECIFICATION_DESIGNABLE.forEach(name -> assertEquals(Verdict.DESIGNABLE,
                        DesignableUnits.verdict(name), "a listed unit is designable: " + name)),
                () -> itemOneFiles.forEach(name -> assertEquals(Verdict.DESIGNABLE,
                        DesignableUnits.verdict(name), "a listed file name is designable: " + name)),
                () -> assertTrue(DesignableUnits.isDesignable("remediation.qgate-findings"),
                        "a remediation unit is designable"),
                () -> assertTrue(DesignableUnits.isDesignable("remediation-ci.pmwf"),
                        "a remediation file name is designable"),
                () -> assertEquals("git-commit-and-push.pmwf", DesignableUnits.fileName("git.commit_and_push"),
                        "a dotted unit id maps to its hyphenated file name"),
                () -> assertEquals("landing-pull-request.pmwf", DesignableUnits.fileName("landing.pull-request"),
                        "an axis variant id maps to its hyphenated file name"));
    }

    static Stream<String> compiledOnly() {
        return Stream.of("plan", "plan.pmwf", "chat", "chat.pmwf", "landing.draft", "landing-draft", "method.other",
                "ask.other", "worker-task", "worker-task.pmwf", "decision", "onboarding", "onboarding.pmwf",
                "project-setup", "epic", "decomposition", "review", "git.land-unit", "git.land-setup", "source-issue",
                "remediation.", "remediation-");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("compiledOnly")
    @DisplayName("every other name is compiled only")
    void otherNamesAreCompiledOnly(String name) {
        assertAll(
                () -> assertEquals(Verdict.COMPILED_ONLY, DesignableUnits.verdict(name),
                        "the name is compiled only: " + name),
                () -> assertFalse(DesignableUnits.isDesignable(name), "the name is not designable: " + name));
    }

    @Test
    @DisplayName("a recipe workflow is designable unless its key is a compiled recipe key")
    void recipeVerdictBelongsToCompiledKeys() {
        var compiledKeys = Set.of("simplify-codebase", "lesson-cleanup");

        assertAll(
                () -> assertEquals(Verdict.COMPILED_ONLY,
                        DesignableUnits.recipeVerdict("simplify-codebase", compiledKeys),
                        "a compiled recipe workflow is compiled only"),
                () -> assertEquals(Verdict.COMPILED_ONLY,
                        DesignableUnits.recipeVerdict("lesson-cleanup", compiledKeys),
                        "a second compiled recipe workflow is compiled only"),
                () -> assertEquals(Verdict.DESIGNABLE,
                        DesignableUnits.recipeVerdict("project-recipe", compiledKeys),
                        "a project or machine recipe workflow is designable"));
    }
}
