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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.PlanHistoryLine;
import de.planmarshall.core.store.PlanHistoryLine.Event;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.engine.CompositionEvent;
import de.planmarshall.workflow.engine.InstancePosition;

/**
 * The plan layout's edges, back loops and not-taken branches (Runtime &amp; Interaction Model § The Plan's Process as a
 * Structure, Layout; Workflow DSL § Positioned Layout): a plan that looped twice carries the loop's run count from its
 * history and a branch it skipped is marked not taken.
 */
@DisplayName("Plan process layout")
class PlanProcessLayoutTest {

    private static final Instant T0 = Instant.parse("2026-10-29T08:00:00Z");

    private static PlanInstance start() {
        var request = PlanFixtures.perLaneRequest(CompositionEvent.START, PlanFixtures.facts().build(), null,
                InstancePosition.at("init.ready"));
        return assertInstanceOf(CompositionResult.Composed.class,
                PlanFixtures.perLaneComposer().compose(request), "the fixture composes a version").instance();
    }

    private static List<PlanHistoryLine> loopedTwiceAndSkippedBranch() {
        var lines = new ArrayList<PlanHistoryLine>();
        long[] seq = {1};
        lines.add(line(seq, Event.ENTERED, "init.ready", null));
        lines.add(line(seq, Event.LEFT, "init.ready", "deep"));
        lines.add(line(seq, Event.ENTERED, "outline.deep", null));
        lines.add(line(seq, Event.LEFT, "outline.deep", "approved"));
        lines.add(line(seq, Event.ENTERED, "outline.gate", null));
        lines.add(line(seq, Event.LEFT, "outline.gate", "done"));
        lines.add(line(seq, Event.ENTERED, "phases.plan", null));
        lines.add(line(seq, Event.LEFT, "phases.plan", "ready"));
        lines.add(line(seq, Event.ENTERED, "phases.execute", null));
        lines.add(line(seq, Event.LEFT, "phases.execute", "fix_requested"));
        lines.add(line(seq, Event.ENTERED, "outline.deep", null));
        lines.add(line(seq, Event.LEFT, "outline.deep", "approved"));
        lines.add(line(seq, Event.ENTERED, "phases.execute", null));
        lines.add(line(seq, Event.LEFT, "phases.execute", "fix_requested"));
        return List.copyOf(lines);
    }

    private static PlanHistoryLine line(long[] seq, Event event, String node, String outcome) {
        return PlanHistoryLine.of(seq[0]++, event, node, List.of(), "phase-1-init", outcome, 1, T0.plusSeconds(seq[0]));
    }

    private static PlanProcessLayout.Edge edge(PlanProcessLayout layout, String from, String to, String outcome) {
        return layout.edges().stream()
                .filter(edge -> edge.from().equals(from) && edge.to().equals(to)
                        && edge.kind().equals(outcome))
                .findFirst().orElseThrow(() -> new AssertionError(
                "no edge %s -> %s (%s)".formatted(from, to, outcome)));
    }

    @Test
    @DisplayName("a plan that looped twice marks the loop back with its run count and a skipped branch as not taken")
    void loopedTwiceAndSkippedOneBranch() {
        var layout = PlanProcessLayout.of(start(), loopedTwiceAndSkippedBranch(), null);
        var loop = edge(layout, "phases.execute", "outline.deep", "fix_requested");
        var taken = edge(layout, "init.ready", "refine.analyze", "deep");
        var skipped = edge(layout, "init.ready", "outline.light", "light");

        assertAll(
                () -> assertEquals("plan", layout.unit(), "the plan unit is laid out"),
                () -> assertEquals(1, layout.instanceVersion(), "the version laid out is named"),
                () -> assertTrue(loop.back(), "the loop edge is marked back"),
                () -> assertEquals(2, loop.runCount(), "the loop's run count comes from the history"),
                () -> assertEquals("fix_requested", loop.kind(), "the edge carries its outcome as kind"),
                () -> assertEquals("fix_requested", loop.label(), "the edge carries its outcome as label"),
                () -> assertFalse(loop.notTaken(), "a traversed loop is taken"),
                () -> assertFalse(taken.back(), "a forward edge is not marked back"),
                () -> assertEquals(1, taken.runCount(), "a taken forward edge counts its traversal"),
                () -> assertFalse(taken.notTaken(), "a traversed branch is taken"),
                () -> assertTrue(skipped.notTaken(), "a branch the plan did not take is marked not taken"),
                () -> assertEquals(0, skipped.runCount(), "a branch not taken has no traversal"),
                () -> assertFalse(skipped.back(), "a skipped forward branch is not a loop"));
    }

    @Test
    @DisplayName("an unknown or non-call node id is refused and blank selects the plan unit")
    void unknownAndBlankNodeIds() {
        var instance = start();

        var unknown = assertThrows(IllegalArgumentException.class,
                () -> PlanProcessLayout.of(instance, List.of(), "missing"), "an unknown node is refused");
        var nonCall = assertThrows(IllegalArgumentException.class,
                () -> PlanProcessLayout.of(instance, List.of(), "init.ready"), "a non-call node is refused");
        var blank = PlanProcessLayout.of(instance, List.of(), " ");

        assertAll(
                () -> assertTrue(unknown.getMessage().contains("missing"), "the refusal names the node"),
                () -> assertTrue(nonCall.getMessage().contains("init.ready"), "the refusal names the state"),
                () -> assertEquals("plan", blank.unit(), "a blank node selects the plan unit"),
                () -> assertNull(blank.nodeId(), "a blank node carries no node id"));
    }

    @Test
    @DisplayName("a phase sub-workflow is laid out under its node_id with namespaced edges")
    void phaseSubWorkflowLayout() {
        var instance = start();

        var layout = PlanProcessLayout.of(instance, List.of(), "phases.plan");

        assertAll(
                () -> assertEquals("phases.plan", layout.nodeId(), "the requested node is named"),
                () -> assertEquals("phase-plan", layout.unit(), "the called unit is laid out"),
                () -> assertTrue(layout.edges().stream().allMatch(edge -> edge.from().startsWith("phases.plan/")
                                && edge.to().startsWith("phases.plan/")),
                        "the called unit's edges are prefixed by the call site path"),
                () -> assertTrue(layout.edges().stream().anyMatch(edge -> "phases.plan/phase-plan.begin".equals(edge.from())),
                        "the called unit's states are named by the tree path"));
    }

    @Test
    @DisplayName("a pruned state of another unit with the same id does not remove the selected unit's state")
    void pruneScopedToSelectedUnit() {
        var base = start();
        var header = base.header();
        var pruned = new ArrayList<>(header.pruned());
        pruned.add(PrunedElement.builder()
                .element(PrunedElement.Kind.STATE)
                .id("phase-plan.begin")
                .reason(PruneReason.OTHER_LANE)
                .sourceFact("lane")
                .build());
        var changed = PlanInstanceHeader.builder()
                .planId(header.planId())
                .version(header.version())
                .event(header.event())
                .composedAt(header.composedAt())
                .inputs(header.inputs())
                .lane(header.lane())
                .posture(header.posture())
                .steps(header.steps())
                .pruned(List.copyOf(pruned))
                .policyCalls(header.policyCalls())
                .waivedGates(header.waivedGates())
                .build();
        var instance = new PlanInstance(base.version(), changed, base.unit(), base.text(), base.units(),
                base.verified());

        var layout = PlanProcessLayout.of(instance, List.of(), "phases.plan");

        assertTrue(layout.edges().stream().anyMatch(edge -> "phases.plan/phase-plan.begin".equals(edge.from())),
                "the selected unit keeps its own state with that id");
    }

    @Test
    @DisplayName("two transitions with one outcome count only the target the history selected")
    void duplicateOutcomeCountsSelectedTarget() {
        var base = start();
        var unit = PlanFixtures.parse("same-outcome.pmwf", SAME_OUTCOME_PLAN, UnitOrigin.DEFAULT);
        var instance = new PlanInstance(base.version(), base.header(), unit, base.text(), base.units(),
                base.verified());
        var history = List.of(
                PlanHistoryLine.of(1, Event.ENTERED, "branch.source", List.of(), "phase-1-init", null, 1, T0),
                PlanHistoryLine.of(2, Event.LEFT, "branch.source", List.of(), "phase-1-init", "done", 1,
                        T0.plusSeconds(1)),
                PlanHistoryLine.of(3, Event.ENTERED, "branch.taken", List.of(), "phase-1-init", null, 1,
                        T0.plusSeconds(2)));

        var layout = PlanProcessLayout.of(instance, history, null);
        var taken = edge(layout, "branch.source", "branch.taken", "done");
        var skipped = edge(layout, "branch.source", "branch.skipped", "done");

        assertAll(
                () -> assertEquals(1, taken.runCount(), "the selected target counts the traversal"),
                () -> assertFalse(taken.notTaken(), "the selected target is taken"),
                () -> assertEquals(0, skipped.runCount(), "the other target with the same outcome counts nothing"),
                () -> assertTrue(skipped.notTaken(), "the unselected target is not taken"));
    }

    private static final String SAME_OUTCOME_PLAN = """
            ---
            name: same-outcome
            description: A plan unit with two guarded transitions of one outcome, written for the layout test.
            type: workflow
            icon: unit.plan
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            ---
            workflow same-outcome version 1 format 1
            scope plan
            start branch.source

            state branch.source
                call branch.callee
                    done -> branch.taken
                        guard result.ok
                    done -> branch.skipped
                        guard not result.ok

            state branch.taken terminal done success

            state branch.skipped terminal done success
            """;


    @Test
    @DisplayName("the layout of a unit called from two steps counts the runs of the selected step alone")
    void runCountsOfTheSelectedCallSite() {
        var instance = CallSiteFixtures.instance();
        var history = CallSiteFixtures.history(true);
        var first = PlanProcessLayout.of(instance, history, CallSiteFixtures.FIRST_SITE,
                CallSiteFixtures.resolved());
        var second = PlanProcessLayout.of(instance, history, CallSiteFixtures.SECOND_SITE,
                CallSiteFixtures.resolved());

        assertAll(
                () -> assertEquals(1, edge(first, CallSiteFixtures.below(CallSiteFixtures.FIRST_SITE,
                        CallSiteFixtures.BEGIN), CallSiteFixtures.below(CallSiteFixtures.FIRST_SITE,
                        CallSiteFixtures.READY), "pass").runCount(), "the first call took the pass branch"),
                () -> assertEquals(0, edge(first, CallSiteFixtures.below(CallSiteFixtures.FIRST_SITE,
                        CallSiteFixtures.BEGIN), CallSiteFixtures.below(CallSiteFixtures.FIRST_SITE,
                        CallSiteFixtures.DELIVER), "deep").runCount(), "the first call never took deep"),
                () -> assertEquals(1, edge(second, CallSiteFixtures.below(CallSiteFixtures.SECOND_SITE,
                        CallSiteFixtures.BEGIN), CallSiteFixtures.below(CallSiteFixtures.SECOND_SITE,
                        CallSiteFixtures.DELIVER), "deep").runCount(), "the second call took the deep branch"),
                () -> assertEquals(0, edge(second, CallSiteFixtures.below(CallSiteFixtures.SECOND_SITE,
                        CallSiteFixtures.BEGIN), CallSiteFixtures.below(CallSiteFixtures.SECOND_SITE,
                        CallSiteFixtures.READY), "pass").runCount(), "the second call never took pass"));
    }
}
