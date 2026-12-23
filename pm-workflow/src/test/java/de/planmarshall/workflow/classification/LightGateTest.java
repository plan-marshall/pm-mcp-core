/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.classification;

import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.workflow.classification.LaneRoute.Lane;

/**
 * The light gate's budget trigger ({@link LightGate}): the cap of 25 and the band of 8 at their boundaries, the
 * precedence of the three triggers, the unresolved neighbour set that is never counted as empty, and the content of
 * the audit and decision records.
 */
@EnableGeneratorController
@DisplayName("Light gate budget check")
class LightGateTest {

    private static List<String> files(String prefix, int count) {
        var stem = Generators.letterStrings(3, 8).next();
        var files = new ArrayList<String>();
        for (var index = 0; index < count; index++) {
            files.add("%s/%s%02d.java".formatted(prefix, stem, index));
        }
        return files;
    }

    private static FileNeighbourSource resolving(Set<String> neighbours) {
        FileNeighbourSource source = createMock(FileNeighbourSource.class);
        expect(source.neighbours(anyString())).andReturn(new FileNeighbourSource.Resolved(neighbours)).anyTimes();
        replay(source);
        return source;
    }

    @Test
    @DisplayName("passes at eight files and seventeen neighbours, the boundary of the cap of 25")
    void passesAtTheBoundary() {
        var affected = files("src", 8);
        var neighbours = files("neighbour", 17);

        var result = LightGate.check(affected, resolving(new HashSet<>(neighbours)));

        assertAll("The pass at the boundary",
                () -> assertTrue(result.passed(), "Twenty-five files stay light"),
                () -> assertEquals(Lane.LIGHT, result.outcome(), "The outcome is the light lane"),
                () -> assertEquals(8, result.affectedCount(), "The affected count is eight"),
                () -> assertEquals(17, result.neighbourCount(), "The neighbour count is seventeen"),
                () -> assertTrue(result.ratchet().isEmpty(), "A pass locks no ratchet"),
                () -> assertEquals(affected, result.affectedFiles(), "The affected files are listed sorted"),
                () -> assertEquals(neighbours, result.neighbours(), "The neighbours are listed sorted"));
    }

    @Test
    @DisplayName("escalates with budget_cap at twenty-six files (the trigger value is the contract)")
    void escalatesAboveTheCap() {
        var result = LightGate.check(files("src", 8), resolving(new HashSet<>(files("neighbour", 18))));

        var ratchet = result.ratchet().orElseThrow();
        assertAll("The cap",
                () -> assertFalse(result.passed(), "Twenty-six files leave the light lane"),
                () -> assertEquals("budget_cap", result.escalationTrigger().wireName(),
                        "The trigger is budget_cap"),
                () -> assertEquals(Lane.DEEP, ratchet.planningLane(), "The ratchet locks the deep lane"),
                () -> assertEquals("complex", ratchet.track(), "The ratchet locks the complex track"),
                () -> assertTrue(ratchet.laneEscalated(), "The ratchet marks the escalation"),
                () -> assertEquals(LightGate.Trigger.BUDGET_CAP, ratchet.escalationTrigger(),
                        "The ratchet names the trigger"));
    }

    @Test
    @DisplayName("escalates with budget_band at nine files under the cap (the trigger value is the contract)")
    void escalatesAboveTheBand() {
        var result = LightGate.check(files("src", 9), resolving(Set.of()));

        assertAll("The band",
                () -> assertEquals(Lane.DEEP, result.outcome(), "Nine declared files go deep"),
                () -> assertEquals("budget_band", result.escalationTrigger().wireName(),
                        "The trigger is budget_band"),
                () -> assertEquals(0, result.neighbourCount(), "No neighbour is counted"));
    }

    @Test
    @DisplayName("records budget_cap when the cap and the band both hold")
    void capPrecedesBand() {
        var result = LightGate.check(files("src", 9), resolving(new HashSet<>(files("neighbour", 17))));

        assertEquals(LightGate.Trigger.BUDGET_CAP, result.escalationTrigger(),
                "The cap is recorded before the band");
    }

    @Test
    @DisplayName("records neighbours_indeterminate although the cap and the band hold too")
    void indeterminatePrecedesBothBudgets() {
        var affected = files("src", 9);
        FileNeighbourSource source = createMock(FileNeighbourSource.class);
        expect(source.neighbours(affected.getFirst()))
                .andReturn(new FileNeighbourSource.Resolved(new HashSet<>(files("neighbour", 17))));
        expect(source.neighbours(affected.get(1)))
                .andReturn(new FileNeighbourSource.Indeterminate(Generators.letterStrings(5, 20).next()));
        affected.subList(2, affected.size()).forEach(path -> expect(source.neighbours(path))
                .andReturn(new FileNeighbourSource.Resolved(Set.of())));
        replay(source);

        var result = LightGate.check(affected, source);

        assertAll("The competing triggers",
                () -> assertEquals(LightGate.Trigger.NEIGHBOURS_INDETERMINATE, result.escalationTrigger(),
                        "The unknown neighbours come first"),
                () -> assertEquals(17, result.neighbourCount(), "The resolved neighbours are still counted"));
    }

    @Test
    @DisplayName("escalates with neighbours_indeterminate before any count, never counting the set as empty")
    void escalatesOnUnresolvedNeighbours() {
        var affected = files("src", 2);
        var reason = Generators.letterStrings(5, 20).next();
        FileNeighbourSource source = createMock(FileNeighbourSource.class);
        expect(source.neighbours(affected.get(0))).andReturn(new FileNeighbourSource.Resolved(Set.of("pom.xml")));
        expect(source.neighbours(affected.get(1))).andReturn(new FileNeighbourSource.Indeterminate(reason));
        replay(source);

        var result = LightGate.check(affected, source);

        assertAll("The unresolved neighbours",
                () -> assertEquals(Lane.DEEP, result.outcome(), "An unresolved set goes deep"),
                () -> assertEquals("neighbours_indeterminate", result.escalationTrigger().wireName(),
                        "The trigger is neighbours_indeterminate"),
                () -> assertEquals(Map.of(affected.get(1), reason), result.unresolved(),
                        "The unresolved file is named with its reason"),
                () -> assertEquals(List.of("pom.xml"), result.neighbours(),
                        "The resolved neighbours are still listed"));
    }

    @Test
    @DisplayName("removes the affected files from the neighbours and counts a repeated path once")
    void neighboursExcludeTheAffectedFiles() {
        var affected = files("src", 3);
        var repeated = new ArrayList<>(affected);
        repeated.add(affected.getFirst());
        var answered = new HashSet<>(affected);
        answered.add("pom.xml");

        var result = LightGate.check(repeated, resolving(answered));

        assertAll("The neighbour set",
                () -> assertEquals(3, result.affectedCount(), "A repeated path counts once"),
                () -> assertEquals(List.of("pom.xml"), result.neighbours(), "The affected files are no neighbours"),
                () -> assertTrue(result.passed(), "Four files stay light"));
    }

    @Test
    @DisplayName("counts the neighbours of a file of any language: the paths are fixture paths of a Python module")
    void countsLanguageNeutralNeighbours() {
        var script = "tools/" + Generators.letterStrings(3, 8).next() + ".py";
        FileNeighbourSource source = createMock(FileNeighbourSource.class);
        expect(source.neighbours(script)).andReturn(new FileNeighbourSource.Resolved(
                Set.of("tools/test_tool.py", "tools/pyproject.toml", "pyproject.toml")));
        replay(source);

        var result = LightGate.check(List.of(script), source);

        assertAll("The language-neutral neighbours",
                () -> assertEquals(List.of("pyproject.toml", "tools/pyproject.toml", "tools/test_tool.py"),
                        result.neighbours(), "The paired test and the descriptors are counted"),
                () -> assertEquals(3, result.neighbourCount(), "Three neighbours are counted"),
                () -> assertTrue(result.passed(), "Four files stay in the light lane"));
    }

    @Test
    @DisplayName("offers the lane_budget audit record and the lane.budget decision (the names are the contract)")
    void offersBothRecords() {
        var affected = files("src", 9);
        var result = LightGate.check(affected, resolving(Set.of("pom.xml")));

        var audit = result.auditEvent();
        var decision = result.decision();
        assertAll("The records",
                () -> assertEquals("lane_budget", audit.event(), "The audit record is lane_budget"),
                () -> assertEquals(AuditEvent.CATEGORY_TRANSITION, audit.category(),
                        "The audit record is a transition record"),
                () -> assertEquals(affected, audit.details().get(LightGate.DETAIL_AFFECTED_FILES),
                        "The audit record lists the affected files"),
                () -> assertEquals(List.of("pom.xml"), audit.details().get(LightGate.DETAIL_NEIGHBOURS),
                        "The audit record lists the neighbours"),
                () -> assertEquals(9, audit.details().get(LightGate.DETAIL_AFFECTED_COUNT),
                        "The audit record carries the affected count"),
                () -> assertEquals(1, audit.details().get(LightGate.DETAIL_NEIGHBOUR_COUNT),
                        "The audit record carries the neighbour count"),
                () -> assertEquals("deep", audit.details().get(LightGate.DETAIL_OUTCOME),
                        "The audit record carries the outcome"),
                () -> assertEquals("budget_band", audit.details().get(LightGate.DETAIL_ESCALATION_TRIGGER),
                        "The audit record carries the trigger"),
                () -> assertEquals("lane.budget", LightGate.DECISION_POINT, "The decision point is lane.budget"),
                () -> assertEquals("lane.budget-check", LightGate.SERVER_RULE,
                        "The decider is the rule lane.budget-check"),
                () -> assertEquals(new LightGate.BudgetDecision(Lane.DEEP, 9, 1, 25, 8), decision,
                        "The decision carries the counts, cap and band"));
    }

    @Test
    @DisplayName("offers an audit record without trigger and unresolved files on a pass")
    void passRecordHasNoTrigger() {
        var audit = LightGate.check(files("src", 1), resolving(Set.of())).auditEvent();

        assertAll("The record of a pass",
                () -> assertEquals("light", audit.details().get(LightGate.DETAIL_OUTCOME),
                        "The pass records the light lane"),
                () -> assertFalse(audit.details().containsKey(LightGate.DETAIL_ESCALATION_TRIGGER),
                        "A pass records no trigger"),
                () -> assertFalse(audit.details().containsKey(LightGate.DETAIL_UNRESOLVED),
                        "A pass records no unresolved file"));
    }

    @Test
    @DisplayName("refuses an indeterminate answer with a blank reason")
    void refusesBlankReason() {
        assertThrows(IllegalArgumentException.class, () -> new FileNeighbourSource.Indeterminate(" "),
                "A blank reason of the port is refused");
    }
}
