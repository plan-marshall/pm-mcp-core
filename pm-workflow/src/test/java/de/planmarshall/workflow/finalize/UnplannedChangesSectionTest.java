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

import static de.planmarshall.workflow.finalize.SectionFixtures.HIDDEN;
import static de.planmarshall.workflow.finalize.SectionFixtures.byFinalize;
import static de.planmarshall.workflow.finalize.SectionFixtures.byLoopBack;
import static de.planmarshall.workflow.finalize.SectionFixtures.byRemediation;
import static de.planmarshall.workflow.finalize.SectionFixtures.byTask;
import static de.planmarshall.workflow.finalize.SectionFixtures.completed;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.findings.RemediationClass;
import de.planmarshall.core.findings.RemediationRound;
import de.planmarshall.core.store.ReferencesRecord.UnplannedChange;
import de.planmarshall.workflow.testing.generators.RepoPathGenerator;

/**
 * The unplanned changes of a plan are read in the pull-request body and the landing record (PM-IMPL-7, PM-WF-30):
 * a path the plan changed outside its declared write intents, with the task and deliverable or the loop-back round
 * that changed it. A section that dropped the provenance, or one that claimed completeness over a footprint that
 * was not measured, would mislead the reader. The heading, the labels and the refusal code are the format.
 */
@EnableGeneratorController
@DisplayName("Section of the unplanned changes")
class UnplannedChangesSectionTest {

    private static final Map<String, String> DELIVERABLES = UnplannedChangesSection
            .deliverables(List.of(completed("TASK-001", "D2"), completed("TASK-002", "D3")));

    private static String path() {
        return new RepoPathGenerator().next();
    }

    @Test
    @DisplayName("lists each path with its task and deliverable, its round or the finalize commit (format literals)")
    void listsEachPathWithItsProvenance() {
        var first = path();
        var second = "b/" + path();
        var third = "c/" + path();
        var round = Generators.integers(1, 9).next();
        var changes = List.of(byTask(first, "TASK-001"), byLoopBack(second, round), byFinalize(third));

        var section = assertInstanceOf(BodySection.Rendered.class,
                UnplannedChangesSection.render(changes, DELIVERABLES, ChangeMapFixtures.measured(List.of(),
                        List.of())), "A plan with unplanned changes has the section");

        assertEquals("## Unplanned Changes\n\n- `" + first + "`: task `TASK-001`, deliverable `D2`\n- `" + second
                + "`: loop-back round " + round + "\n- `" + third + "`: finalize commit", section.text(),
                "Each path carries its provenance");
    }

    @Test
    @DisplayName("names the class and round of a remediation fix, in the text and in the data (format literals)")
    void namesTheRoundOfAFix() {
        var changed = path();
        var remediation = new RemediationRound(RemediationClass.REVIEW_FINDINGS, Generators.integers(1, 9).next());
        var changes = List.of(byRemediation(changed, remediation));

        var section = assertInstanceOf(BodySection.Rendered.class, UnplannedChangesSection.render(changes,
                DELIVERABLES, ChangeMapFixtures.measured(List.of(), List.of())), "The change of the fix is listed");

        assertAll("The change of a fix",
                () -> assertTrue(section.text().endsWith("- `" + changed + "`: remediation round "
                        + remediation.round() + " of `review-findings`"), "The text names class and round"),
                () -> assertEquals(List.of(Map.of("path", changed, "provenance", "loop_back", "remediation_class",
                                "review-findings", "round", remediation.round())),
                        UnplannedChangesSection.asFacts(changes, DELIVERABLES),
                        "The data name class and round"));
    }

    @Test
    @DisplayName("names a task whose record is not among the plan's tasks without inventing a deliverable")
    void namesATaskWithoutARecord() {
        var changes = List.of(byTask(path(), "TASK-009"));

        var section = assertInstanceOf(BodySection.Rendered.class,
                UnplannedChangesSection.render(changes, DELIVERABLES, ChangeMapFixtures.measured(List.of(),
                        List.of())), "The change is still listed");

        assertAll("The deliverable is not invented",
                () -> assertTrue(section.text().endsWith(": task `TASK-009`, deliverable not recorded"),
                        "The item says the deliverable is not recorded"),
                () -> assertFalse(UnplannedChangesSection.asFacts(changes, DELIVERABLES).getFirst()
                        .containsKey("deliverable_id"), "The data carry no deliverable"));
    }

    @Test
    @DisplayName("omits the section for a plan without an unplanned change")
    void omitsWithoutAChange() {
        var section = UnplannedChangesSection.render(List.of(), DELIVERABLES,
                ChangeMapFixtures.measured(List.of(), List.of()));

        assertEquals(new BodySection.Omitted(), section, "The section is left out of the body");
    }

    @Test
    @DisplayName("says that the footprint is not measured where no change is recorded either (format literals)")
    void saysAnUnmeasuredFootprintWithoutAChange() {
        var section = UnplannedChangesSection.render(List.of(), DELIVERABLES,
                ChangeMapFixtures.unresolved("the worktree is gone"));

        assertEquals(new BodySection.Rendered("## Unplanned Changes", """
                        ## Unplanned Changes
                        
                        No unplanned change is recorded.
                        
                        The realized footprint is not measured (the worktree is gone): \
                        the list holds what was recorded and may not be all."""), section,
                "An unmeasured footprint is not left out");
    }

    @ParameterizedTest
    @CsvSource({"pkg/__init__.py, `pkg/__init__.py`", "src/*a*_b_.txt, `src/*a*_b_.txt`",
            "a`b.txt, ``a`b.txt``", "`a, `` `a ``"})
    @DisplayName("prints a path as code, so nothing in it reads as markup (format literals)")
    void printsAPathAsCode(String path, String shown) {
        var section = assertInstanceOf(BodySection.Rendered.class,
                UnplannedChangesSection.render(List.of(byFinalize(path)), DELIVERABLES,
                        ChangeMapFixtures.measured(List.of(), List.of())), "The change is listed");

        assertTrue(section.text().endsWith("- " + shown + ": finalize commit"), "The path is shown as written");
    }

    @Test
    @DisplayName("says that the list may not be all where the realized footprint is not measured")
    void saysWhenTheFootprintIsNotMeasured() {
        var reason = "the worktree is gone";
        var changes = List.of(byTask(path(), "TASK-002"));

        var section = assertInstanceOf(BodySection.Rendered.class,
                UnplannedChangesSection.render(changes, DELIVERABLES, ChangeMapFixtures.unresolved(reason)),
                "The recorded changes are still listed");

        assertTrue(section.text().endsWith("\n\nThe realized footprint is not measured (" + reason
                        + "): the list holds what was recorded and may not be all."),
                "The section names the unmeasured footprint");
    }

    @Test
    @DisplayName("refuses a hidden character in a path as hidden_characters, naming the field (contract code)")
    void refusesAHiddenCharacter() {
        var changes = List.of(byTask(path(), "TASK-001"), byTask("src/a" + HIDDEN + "b.txt", "TASK-001"));

        var refused = assertInstanceOf(BodySection.Refused.class,
                UnplannedChangesSection.render(changes, DELIVERABLES, ChangeMapFixtures.measured(List.of(),
                        List.of())), "A hidden character refuses the section");

        assertAll("The refusal names the value",
                () -> assertEquals("hidden_characters", refused.code(), "The refusal carries its code"),
                () -> assertEquals("unplanned_changes[1].path", refused.field(), "The refusal names the field"),
                () -> assertEquals(5, refused.position(), "The refusal names the position"));
    }

    @Test
    @DisplayName("carries the same changes as data with the provenance of the record (wire names)")
    void carriesTheSameAsData() {
        var first = path();
        var second = "b/" + path();
        List<UnplannedChange> changes = List.of(byTask(first, "TASK-002"), byLoopBack(second, 2));

        var facts = UnplannedChangesSection.asFacts(changes, DELIVERABLES);

        assertEquals(List.of(
                        Map.of("path", first, "provenance", "task", "task_id", "TASK-002", "deliverable_id", "D3"),
                        Map.of("path", second, "provenance", "loop_back", "loop_back_iteration", 2)), facts,
                "The data name path and provenance");
    }
}
