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


import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.PlanHistoryLine;
import de.planmarshall.core.store.PlanHistoryLine.Event;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.engine.CompositionEvent;
import de.planmarshall.workflow.engine.InstancePosition;
import de.planmarshall.workflow.verify.InvariantFixtures;

/**
 * A plan in which two states call the same unit, and the history of both calls: the fixture of the tests that place a
 * history line under the step that made the call.
 * <p>
 * The plan unit is the per-lane fixture with two call states after its landing step,
 * {@code finalize.remediate-ci} and {@code finalize.remediate-barrier-ci}, which both call
 * {@code remediation.ci-failure}. The unit they call is written for these tests. The first call takes the unit's
 * {@code pass} branch to its terminal and returns; the second takes the {@code deep} branch and rests in
 * {@code deliver}.
 */
// Every datum in this class is a contract: the state ids, the unit id and the DSL text are the fixed inputs the tests assert against.
@UtilityClass
class CallSiteFixtures {

    /** The first state that calls the unit. */
    static final String FIRST_SITE = "finalize.remediate-ci";

    /** The second state that calls the same unit. */
    static final String SECOND_SITE = "finalize.remediate-barrier-ci";

    /** The unit both states call. */
    static final String UNIT = "remediation.ci-failure";

    /** The entry state of the called unit. */
    static final String BEGIN = "remediation-ci-failure.begin";

    /** The terminal the first call ends in. */
    static final String READY = "remediation-ci-failure.ready";

    /** The state the second call rests in. */
    static final String DELIVER = "remediation-ci-failure.deliver";

    /** The position of the first line the second call wrote inside the unit. */
    static final long SECOND_CALL_FIRST_SEQ = 11;

    private static final Instant T0 = Instant.parse("2026-10-29T08:00:00Z");

    private static final String UNIT_FILE = "remediation.ci-failure.pmwf";

    private static final String LANDING = """
                    done -> finalize.archive-plan
                        completes default:emit-landing as done
            """;

    private static final String LANDING_WITH_CALLS = """
                    done -> finalize.remediate-ci
                        completes default:emit-landing as done

            state finalize.remediate-ci
                call remediation.ci-failure
                    ready -> finalize.remediate-barrier-ci
                    fix_requested -> finalize.hand-back
                    loop_back -> finalize.hand-back
                    returned -> finalize.hand-back
                    stepped_out -> finalize.hand-back

            state finalize.remediate-barrier-ci
                call remediation.ci-failure
                    ready -> finalize.archive-plan
                    fix_requested -> finalize.hand-back
                    loop_back -> finalize.hand-back
                    returned -> finalize.hand-back
                    stepped_out -> finalize.hand-back
            """;

    /**
     * @return version 2 of the plan whose two call states call the same unit
     */
    static PlanInstance instance() {
        var text = planText();
        var first = compose(text, CompositionEvent.START, null, "init.ready");
        return compose(text, CompositionEvent.OUTLINE, first, "outline.deep");
    }

    /**
     * @return the called unit by its id, as a caller resolves a unit the instance does not carry
     */
    static Map<String, WorkflowDefinition> resolved() {
        return Map.of(UNIT, PlanFixtures.parse(UNIT_FILE, PlanFixtures.phaseUnit(UNIT), UnitOrigin.DEFAULT));
    }

    /**
     * @param namesCallers whether the lines written inside a call name the calling state, as the engine writes them;
     *                     {@code false} gives the lines of a history written before the member existed
     * @return the history of both calls, in the order of the log
     */
    static List<PlanHistoryLine> history(boolean namesCallers) {
        var lines = new ArrayList<PlanHistoryLine>();
        lines.add(line(1, Event.ENTERED, FIRST_SITE, null, null));
        lines.add(line(2, Event.CALLED, UNIT, null, null));
        lines.add(line(3, Event.ENTERED, BEGIN, callerOf(FIRST_SITE, namesCallers), null));
        lines.add(line(4, Event.LEFT, BEGIN, callerOf(FIRST_SITE, namesCallers), "pass"));
        lines.add(line(5, Event.ENTERED, READY, callerOf(FIRST_SITE, namesCallers), null));
        lines.add(line(6, Event.LEFT, READY, callerOf(FIRST_SITE, namesCallers), "ready"));
        lines.add(line(7, Event.RETURNED, UNIT, null, "ready"));
        lines.add(line(8, Event.LEFT, FIRST_SITE, null, "ready"));
        lines.add(line(9, Event.ENTERED, SECOND_SITE, null, null));
        lines.add(line(10, Event.CALLED, UNIT, null, null));
        lines.add(line(SECOND_CALL_FIRST_SEQ, Event.ENTERED, BEGIN, callerOf(SECOND_SITE, namesCallers), null));
        lines.add(line(12, Event.LEFT, BEGIN, callerOf(SECOND_SITE, namesCallers), "deep"));
        lines.add(line(13, Event.ENTERED, DELIVER, callerOf(SECOND_SITE, namesCallers), null));
        return List.copyOf(lines);
    }

    /**
     * @param site    the calling state
     * @param stateId a state of the called unit
     * @return the node id of that state below that calling state
     */
    static String below(String site, String stateId) {
        return site + "/" + stateId;
    }

    private static List<String> callerOf(String site, boolean namesCallers) {
        return namesCallers ? List.of(site) : List.of();
    }

    private static PlanHistoryLine line(long seq, Event event, String node,
            @Nullable List<String> callerPath, @Nullable String outcome) {
        return PlanHistoryLine.builder()
                .formatVersion(PlanHistoryLine.FORMAT_VERSION)
                .seq(seq)
                .event(event)
                .node(node)
                .callPath(callerPath == null ? List.of() : List.of(UNIT))
                .callerPath(callerPath)
                // the phase id is the contract: the unit of the two call sites is the finalize phase
                .phase("phase-6-finalize")
                .outcome(outcome)
                .instanceVersion(2)
                .at(T0.plusSeconds(seq))
                .build();
    }

    private static String planText() {
        var text = PlanFixtures.read(PlanFixtures.PER_LANE_FILE);
        if (!text.contains(LANDING)) {
            throw new IllegalStateException("the per-lane fixture has no landing transition to extend");
        }
        return text.replace(LANDING, LANDING_WITH_CALLS);
    }

    private static List<CompositionRequest.SubUnit> subUnits() {
        var units = new ArrayList<>(PlanFixtures.phaseUnits());
        units.add(PlanFixtures.subUnit(UNIT_FILE, PlanFixtures.phaseUnit(UNIT)));
        return List.copyOf(units);
    }

    private static PlanInstance compose(String text, CompositionEvent event, @Nullable PlanInstance previous,
            String position) {
        var defaults = new ArrayList<WorkflowDefinition>();
        defaults.add(PlanFixtures.parse(PlanFixtures.PER_LANE_FILE, text, UnitOrigin.DEFAULT));
        subUnits().forEach(subUnit -> defaults.add(subUnit.definition()));
        var composer = new FixtureComposer(new PlanInstanceComposer(PlanFixtures.context(), defaults,
                InvariantFixtures.defaultRoster(), ((CompositionRules.Loaded) CompositionRules.shipped()).rules(),
                CompositionChecks.NONE, Clock.fixed(PlanFixtures.COMPOSED_AT, ZoneOffset.UTC)));
        var request = new CompositionRequest(PlanFixtures.PLAN_ID, event,
                PlanFixtures.parse(PlanFixtures.PER_LANE_FILE, text, UnitOrigin.PROJECT),
                List.of(new UnitReference("plan", PlanFixtures.PER_LANE_FILE, PlanFacts.sha256(text),
                        UnitOrigin.PROJECT)),
                subUnits(), PlanFixtures.facts().lane(PlanInstanceHeader.Lane.DEEP).build(),
                PlanFacts.sha256("effective configuration"), null, List.of(), InstancePosition.at(position),
                previous, PlanFixtures.VERIFICATION_STEPS, PlanFixtures.FINALIZE_STEPS);
        if (composer.compose(request) instanceof CompositionResult.Composed(var instance)) {
            return instance;
        }
        throw new IllegalStateException("the fixture plan with two call sites does not compose");
    }
}
