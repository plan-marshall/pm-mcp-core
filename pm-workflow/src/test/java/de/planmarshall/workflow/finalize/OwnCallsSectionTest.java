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
import static de.planmarshall.workflow.finalize.SectionFixtures.completed;
import static de.planmarshall.workflow.finalize.SectionFixtures.design;
import static de.planmarshall.workflow.finalize.SectionFixtures.shortcut;
import static de.planmarshall.workflow.finalize.SectionFixtures.task;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.regex.Pattern;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.OwnCall;
import de.planmarshall.core.store.PlanTaskRecord.Status;
import de.planmarshall.core.testing.generators.OwnCallGenerator;
import de.planmarshall.core.text.HiddenCharacters;
import de.planmarshall.workflow.finalize.OwnCallsSection.Listed;

/**
 * The own calls of a plan are read in the pull-request body, the landing record and the completion report
 * (PM-WF-11, PM-WF-30). A section that listed a shortcut without its limit and ending condition, hid one behind the
 * design calls, or rendered a hidden character a writer submitted would mislead the operator who reads the plan
 * there. The heading, the item labels and the refusal code are the format the specification fixes.
 */
@EnableGeneratorController
@DisplayName("Section of the own calls")
class OwnCallsSectionTest {

    private static final String SITE = "src/main/java/App.java";

    @Test
    @DisplayName("lists the shortcuts first, each with its site, limit and ending condition (format literals)")
    void listsShortcutsFirst() {
        var designCall = design("D-0001");
        var shortcutCall = shortcut("D-0002", SITE);
        var calls = OwnCallsSection.of(List.of(completed("TASK-001", "D1", designCall, shortcutCall)));

        var section = assertInstanceOf(BodySection.Rendered.class, OwnCallsSection.render(calls),
                "A plan with own calls has the section");

        var text = section.text();
        assertAll("The section shows both calls",
                () -> assertTrue(text.startsWith("## Own Calls\n\n- **shortcut** `D-0002` (`TASK-001`): "),
                        "The shortcut is the first item"),
                () -> assertTrue(text.indexOf("`D-0002`") < text.indexOf("`D-0001`"),
                        "The shortcut stands before the design call"),
                () -> assertTrue(text.contains("\n  - site: `" + shortcutCall.call().site() + "`\n"),
                        "The shortcut names its site"),
                () -> assertTrue(text.contains("\n  - limit: " + shortcutCall.call().limit() + "\n"),
                        "The shortcut names its limit"),
                () -> assertTrue(text.contains("\n  - ends when: " + shortcutCall.call().endsWhen() + "\n"),
                        "The shortcut names its ending condition"),
                () -> assertTrue(text.contains("- **design** `D-0001` (`TASK-001`): " + designCall.call().call()),
                        "The design call is listed with its task"),
                () -> assertEquals(1, count(text, "  - limit: "), "Only the shortcut carries a limit"));
    }

    @Test
    @DisplayName("orders the own calls of several tasks by the number of their decision-log record")
    void ordersByDecisionId() {
        var tasks = List.of(completed("TASK-002", "D2", design("D-0010"), shortcut("D-10000", SITE)),
                completed("TASK-001", "D1", shortcut("D-9999", SITE), design("D-0002")),
                task("TASK-003", "D2", Status.PENDING).build());

        var ids = OwnCallsSection.of(tasks).stream().map(listed -> listed.recorded().decisionId()).toList();

        assertEquals(List.of("D-9999", "D-10000", "D-0002", "D-0010"), ids,
                "Shortcuts first, then by record number");
    }

    @Test
    @DisplayName("omits the section for a plan without an own call")
    void omitsWithoutAnOwnCall() {
        var calls = OwnCallsSection.of(List.of(completed("TASK-001", "D1"),
                task("TASK-002", "D1", Status.PENDING).build()));

        assertAll("Nothing is listed",
                () -> assertEquals(List.of(), calls, "The plan holds no own call"),
                () -> assertEquals(new BodySection.Omitted(), OwnCallsSection.render(calls),
                        "The section is left out of the body"),
                () -> assertEquals(List.of(), OwnCallsSection.asFacts(calls), "The data hold no own call"));
    }

    @Test
    @DisplayName("refuses a hidden character in a limit as hidden_characters, naming the field (contract code)")
    void refusesAHiddenCharacter() {
        var limit = "accepts" + HIDDEN + " everything";
        var hidden = new OwnCall.Recorded("D-0003", OwnCallGenerator.shortcut(SITE).limit(limit).build());
        var calls = List.of(new Listed("TASK-001", design("D-0001")), new Listed("TASK-001", hidden));

        var refused = assertInstanceOf(BodySection.Refused.class, OwnCallsSection.render(calls),
                "A hidden character refuses the section");

        assertAll("The refusal names the value",
                () -> assertEquals("hidden_characters", refused.code(), "The refusal carries its code"),
                () -> assertEquals("own_calls[D-0003].limit", refused.field(), "The refusal names the field"),
                () -> assertEquals(7, refused.position(), "The refusal names the position"),
                () -> assertEquals(HiddenCharacters.Kind.FORMAT, refused.kind(), "The refusal names the class"));
    }

    @Test
    @DisplayName("keeps a value on its own item line: a line break in a call opens no heading")
    void keepsAValueOnOneLine() {
        var call = "first part\n## Injected heading";
        var calls = List.of(new Listed("TASK-001",
                new OwnCall.Recorded("D-0001", OwnCallGenerator.design().call(call).build())));

        var section = assertInstanceOf(BodySection.Rendered.class, OwnCallsSection.render(calls),
                "A line break is no hidden character");

        assertAll("The value stays in its item",
                () -> assertTrue(section.text().contains("): first part ## Injected heading\n"),
                        "The line break becomes one space"),
                () -> assertFalse(section.text().contains("\n## Injected"), "No second heading is opened"));
    }

    @Test
    @DisplayName("prints the site of a shortcut as code, so a package path reads as written (format literals)")
    void printsTheSiteAsCode() {
        var calls = List.of(new Listed("TASK-001", shortcut("D-0001", "pkg/__init__.py")));

        var section = assertInstanceOf(BodySection.Rendered.class, OwnCallsSection.render(calls),
                "A shortcut is rendered");

        assertTrue(section.text().contains("\n  - site: `pkg/__init__.py:"), "The site stands in a code span");
    }

    @Test
    @DisplayName("carries the same own calls as data, a shortcut with site, limit and ends_when (wire names)")
    void carriesTheSameAsData() {
        var designCall = design("D-0001");
        var shortcutCall = shortcut("D-0002", SITE);
        var calls = OwnCallsSection.of(List.of(completed("TASK-004", "D1", designCall, shortcutCall)));

        var facts = OwnCallsSection.asFacts(calls);

        assertAll("The data name both calls",
                () -> assertEquals(List.of("D-0002", "D-0001"), facts.stream().map(fact -> fact.get("id")).toList(),
                        "The shortcut is the first item"),
                () -> assertEquals(List.of("id", "task_id", "kind", "call", "options", "reason", "touches", "site",
                                "limit", "ends_when"), List.copyOf(facts.getFirst().keySet()),
                        "A shortcut carries its three members"),
                () -> assertEquals(shortcutCall.call().endsWhen(), facts.getFirst().get("ends_when"),
                        "The ending condition is the recorded one"),
                () -> assertEquals(List.of("id", "task_id", "kind", "call", "options", "reason", "touches"),
                        List.copyOf(facts.getLast().keySet()), "A design call carries none of the three"),
                () -> assertEquals("TASK-004", facts.getLast().get("task_id"), "The data name the task"));
    }

    @Test
    @DisplayName("refuses a section text that does not start with its heading")
    void refusesATextWithoutItsHeading() {
        assertThrows(IllegalArgumentException.class, () -> new BodySection.Rendered("## Own Calls", "- item"),
                "A section starts with its heading");
    }

    private static int count(String text, String part) {
        return text.split(Pattern.quote(part), -1).length - 1;
    }
}
