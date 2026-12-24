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
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.QuestionRecord.Reversibility;
import de.planmarshall.workflow.finalize.ChangeMap.Reach;
import de.planmarshall.workflow.finalize.ChangeMap.State;
import de.planmarshall.workflow.finalize.ChangeMapDelta.Coordinate;
import de.planmarshall.workflow.finalize.ChangeMapDelta.ThirdParty;

/**
 * The change map is read in the pull-request body as the section {@code ## Change Map} (PM-WF-30). The section must
 * be the one rendering of the map, not a second one that could differ from what the self-review was given; an empty
 * map must leave no section; and a hidden character of a coordinate or a decision title, which the renderer would
 * turn into a space, must refuse the section. The heading and the refusal code are the format.
 */
@EnableGeneratorController
@DisplayName("Section of the change map")
class ChangeMapSectionTest {

    private static final Reach NO_REACH = Reach.builder().touchedTotal(0).touched(List.of()).dependentsTotal(0)
            .dependents(List.of()).build();

    private static ChangeMap map(ThirdParty thirdParty, List<HardToUndo.Entry> hardToUndo) {
        return new ChangeMap(State.COMPLETE, ChangeMapDelta.withoutTrees(thirdParty), NO_REACH, hardToUndo, null,
                null);
    }

    private static ThirdParty added(String artifact) {
        return new ThirdParty(List.of(new Coordinate("app", "org.example", artifact, "1.0", "compile")), List.of(),
                null, null);
    }

    @Test
    @DisplayName("wraps the one rendering of the map in a fenced block below its heading (format literals)")
    void wrapsTheRendering() {
        var map = map(added("library"), List.of());

        var section = assertInstanceOf(BodySection.Rendered.class, ChangeMapSection.render(map),
                "A map with a change has the section");

        assertEquals("## Change Map\n\n```text\n" + ChangeMapRenderer.render(map) + "```", section.text(),
                "The section is the rendering in a fence");
    }

    @Test
    @DisplayName("omits the section for an empty map")
    void omitsAnEmptyMap() {
        var map = map(ThirdParty.unchanged(), List.of());

        assertAll("An empty map leaves nothing",
                () -> assertTrue(map.isEmpty(), "The map states nothing"),
                () -> assertEquals(new BodySection.Omitted(), ChangeMapSection.render(map),
                        "The section is left out of the body"));
    }

    @Test
    @DisplayName("refuses a hidden character in a coordinate as hidden_characters, naming the field (contract code)")
    void refusesAHiddenCoordinate() {
        var refused = assertInstanceOf(BodySection.Refused.class,
                ChangeMapSection.render(map(added("lib" + HIDDEN + "rary"), List.of())),
                "A hidden character refuses the section");

        assertAll("The refusal names the value",
                () -> assertEquals("hidden_characters", refused.code(), "The refusal carries its code"),
                () -> assertEquals("change_map.third_party_added[0].coordinate", refused.field(),
                        "The refusal names the field"));
    }

    @Test
    @DisplayName("refuses a hidden character in the title of a hard-to-undo decision, naming the field")
    void refusesAHiddenDecisionTitle() {
        var entry = new HardToUndo.Entry(Reversibility.IRREVERSIBLE, "Drop" + HIDDEN + " the module", "drop",
                DeciderKind.OPERATOR, "pm://plan/fixture-plan/questions#Q-002");

        var refused = assertInstanceOf(BodySection.Refused.class,
                ChangeMapSection.render(map(ThirdParty.unchanged(), List.of(entry))),
                "A hidden character refuses the section");

        assertEquals("change_map.hard_to_undo[0].title", refused.field(), "The refusal names the field");
    }

    @Test
    @DisplayName("closes the block with a fence longer than every run of backticks in a value")
    void fencesBeyondTheBackticksOfAValue() {
        var entry = new HardToUndo.Entry(Reversibility.COSTLY, "Use ```` in the title", "use", DeciderKind.QUORUM,
                "pm://plan/fixture-plan/questions#Q-001");
        var map = map(ThirdParty.unchanged(), List.of(entry));

        var section = assertInstanceOf(BodySection.Rendered.class, ChangeMapSection.render(map),
                "Backticks are no hidden characters");

        assertAll("No value closes the block",
                () -> assertTrue(section.text().startsWith("## Change Map\n\n`````text\n"),
                        "The fence is one backtick longer"),
                () -> assertTrue(section.text().endsWith("\n`````"), "The block is closed by the same fence"));
    }
}
