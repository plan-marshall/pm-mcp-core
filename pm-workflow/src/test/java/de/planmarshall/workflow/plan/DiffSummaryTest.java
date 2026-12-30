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

import static de.planmarshall.workflow.plan.PlanFixtures.REMEDIATION_SITE;
import static de.planmarshall.workflow.plan.PlanFixtures.composer;
import static de.planmarshall.workflow.plan.PlanFixtures.facts;
import static de.planmarshall.workflow.plan.PlanFixtures.request;
import static de.planmarshall.workflow.plan.PlanFixtures.start;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.ast.CallValue;
import de.planmarshall.workflow.engine.CompositionEvent;
import de.planmarshall.workflow.engine.InstancePosition;
import de.planmarshall.workflow.plan.DiffSummary.CeilingChange;
import de.planmarshall.workflow.plan.PrunedElement.Kind;

/**
 * The {@code diff_summary} of the composition log (PM-IMPL-5, PM-WF-1): the five flat arrays of a composed version
 * against the version before it, computed from two headers the composer composed over the fixtures of
 * {@link PlanFixtures}, and their canonical JSON.
 */
@EnableGeneratorController
@DisplayName("DiffSummary")
class DiffSummaryTest {

    private static final InstancePosition AT_START = InstancePosition.at("finalize.push-barrier");

    /** The steps the shipped rule {@code local-only} prunes from the fixture's step list. */
    private static final List<String> REMOTE_STEPS = List.of("default:push", "default:create-pr",
            "default:ci-verify", "default:automatic-review", "default:analysis-roundtrip");

    private static PlanInstance composed(CompositionResult result) {
        return assertInstanceOf(CompositionResult.Composed.class, result, "the composition yields an instance")
                .instance();
    }

    private static PlanInstance version1() {
        return composed(composer().compose(start(facts().build())));
    }

    private static PlanInstance waiverVersion(List<Waiver> waivers) {
        return composed(composer().compose(request(CompositionEvent.WAIVER, facts().build(), version1(), waivers,
                AT_START)));
    }

    private static PlanInstance localOnlyVersion() {
        return composed(composer().compose(request(CompositionEvent.CONFIG_ADOPTED,
                facts().configuration("derived.push_remote", "").build(), version1(), List.of(), AT_START)));
    }

    private static PrunedElement localOnly(String step) {
        return new PrunedElement(Kind.STEP, step, PruneReason.LOCAL_ONLY, "derived.push_remote");
    }

    @Nested
    @DisplayName("Arrays")
    class Arrays {

        @Test
        @DisplayName("the prunes a version adds are pruned_added, and pruned_removed when the order is turned")
        void prunes() {
            var before = version1().header();
            var after = localOnlyVersion().header();
            var expected = REMOTE_STEPS.stream().map(DiffSummaryTest::localOnly).toList();

            var added = DiffSummary.between(before, after);
            var removed = DiffSummary.between(after, before);

            assertAll(
                    () -> assertEquals(expected, added.prunedAdded(), "the added prunes are the local-only steps"),
                    () -> assertEquals(List.of(), added.prunedRemoved(), "the added version removes no prune"),
                    () -> assertEquals(List.of(), removed.prunedAdded(), "the turned version adds no prune"),
                    () -> assertEquals(expected, removed.prunedRemoved(),
                            "the turned version removes the local-only steps"),
                    () -> assertEquals(List.of(), added.ceilingsChanged(), "a prune changes no ceiling"),
                    () -> assertEquals(List.of(), added.gatesWaived(), "a prune waives no gate"));
        }

        @Test
        @DisplayName("a raise changes the ceiling of its policy call from the previous value to the raised one")
        void raise() {
            var raised = Generators.integers(4, 5).next();
            var before = version1().header();
            var after = waiverVersion(List.of(Waiver.raise("W-1", "fix_budget:ci-failure", raised))).header();

            var summary = DiffSummary.between(before, after);

            assertAll(
                    () -> assertEquals(List.of(new CeilingChange(REMEDIATION_SITE, "fix_budget",
                                    new CallValue.IntValue(3), new CallValue.IntValue(raised), null)),
                            summary.ceilingsChanged(), "the raise changes the fix budget ceiling"),
                    () -> assertEquals(List.of(), summary.prunedAdded(), "a raise prunes no step"),
                    () -> assertEquals(List.of(), summary.gatesWaived(), "a raise waives no gate"));
        }

        @Test
        @DisplayName("a met waiver waives its gate, and unwaives it when the order is turned")
        void gates() {
            var before = version1().header();
            var after = waiverVersion(List.of(Waiver.met("W-2", "ci_check:build"))).header();
            var gate = new WaivedGate("ci_check:build", "W-2");

            var waived = DiffSummary.between(before, after);
            var unwaived = DiffSummary.between(after, before);

            assertAll(
                    () -> assertEquals(List.of(gate), waived.gatesWaived(), "a met waiver waives its gate"),
                    () -> assertEquals(List.of(), waived.gatesUnwaived(), "a met waiver unwaives nothing"),
                    () -> assertEquals(List.of(), unwaived.gatesWaived(), "the turned version waives no gate"),
                    () -> assertEquals(List.of(gate), unwaived.gatesUnwaived(), "the turned version unwaives the gate"));
        }

        @Test
        @DisplayName("two versions that differ in none of the arrays give five empty arrays")
        void identical() {
            var header = version1().header();

            var summary = DiffSummary.between(header, waiverVersion(List.of()).header());

            assertEquals(new DiffSummary(List.of(), List.of(), List.of(), List.of(), List.of()), summary,
                    "two unchanged versions give five empty arrays");
        }

        @Test
        @DisplayName("a pruned element whose reason changed is removed and added")
        void changedReason() {
            var before = version1().header();
            var step = new PrunedElement(Kind.STEP, "default:push", PruneReason.LOCAL_ONLY, "derived.push_remote");
            var otherReason = new PrunedElement(Kind.STEP, "default:push", PruneReason.RETURNED, "post_run");
            var withStep = header(before, List.of(step));
            var withOtherReason = header(before, List.of(otherReason));

            var summary = DiffSummary.between(withStep, withOtherReason);

            assertAll(
                    () -> assertEquals(List.of(otherReason), summary.prunedAdded(), "a changed reason adds the element"),
                    () -> assertEquals(List.of(step), summary.prunedRemoved(),
                            "a changed reason removes the element"));
        }

        @Test
        @DisplayName("a policy call present in one version only changes every argument it binds, the absent side "
                + "empty")
        void policyCallInOneVersionOnly() {
            var with = version1().header();
            var without = new PlanInstanceHeader(with.planId(), with.version(), with.event(), with.composedAt(),
                    with.inputs(), with.lane(), with.posture(), with.steps(), with.pruned(), List.of(),
                    with.waivedGates());
            var expectedAdded = with.policyCalls().stream()
                    .flatMap(call -> call.args().entrySet().stream()
                            .map(argument -> new CeilingChange(call.callSite(), argument.getKey(), null,
                                    argument.getValue().value(), null)))
                    .toList();
            var expectedRemoved = with.policyCalls().stream()
                    .flatMap(call -> call.args().entrySet().stream()
                            .map(argument -> new CeilingChange(call.callSite(), argument.getKey(),
                                    argument.getValue().value(), null, null)))
                    .toList();

            var added = DiffSummary.between(without, with);
            var removed = DiffSummary.between(with, without);

            assertAll(
                    () -> assertTrue(with.policyCalls().stream().anyMatch(call -> REMEDIATION_SITE.equals(call.callSite())),
                            "the fixture binds the remediation policy call"),
                    () -> assertFalse(expectedAdded.isEmpty(), "the fixture policy calls bind arguments"),
                    () -> assertEquals(expectedAdded, added.ceilingsChanged(), "the added call binds every argument"),
                    () -> assertEquals(expectedRemoved, removed.ceilingsChanged(),
                            "the removed call unbinds every argument"),
                    () -> assertEquals(List.of(), added.prunedAdded(), "the added call prunes no step"),
                    () -> assertEquals(List.of(), removed.gatesWaived(), "the removed call waives no gate"));
        }

        @Test
        @DisplayName("a raised ceiling of a nested policy call is reported with the unit that holds the call")
        void nestedCeiling() {
            var before = withCalls(List.of(nested("phase-5-execute", 3)));
            var after = withCalls(List.of(nested("phase-5-execute", 5)));

            var summary = DiffSummary.between(before, after);

            assertEquals(List.of(new CeilingChange("execute.remediate", "fix_budget",
                            new CallValue.IntValue(3), new CallValue.IntValue(5), "phase-5-execute")),
                    summary.ceilingsChanged(), "the nested raise names its unit");
        }

        @Test
        @DisplayName("two policy calls with the same state id in two units are kept apart")
        void sameStateInTwoUnits() {
            var before = withCalls(List.of());
            var after = withCalls(List.of(nested("phase-4-plan", "plan.remediate", 3),
                    nested("phase-5-execute", "plan.remediate", 4)));

            var changes = DiffSummary.between(before, after).ceilingsChanged();

            assertEquals(List.of(
                            new CeilingChange("plan.remediate", "fix_budget", null, new CallValue.IntValue(3),
                                    "phase-4-plan"),
                            new CeilingChange("plan.remediate", "fix_budget", null, new CallValue.IntValue(4),
                                    "phase-5-execute")),
                    changes, "each unit keeps its own ceiling value");
        }

        private static PolicyCall nested(String unit, int fixBudget) {
            return nested(unit, "execute.remediate", fixBudget);
        }

        private static PolicyCall nested(String unit, String callSite, int fixBudget) {
            return PolicyCall.of(callSite, "remediation.qgate-findings",
                    Map.of("fix_budget", BoundArgument.fromTemplate(new CallValue.IntValue(fixBudget),
                            "execute.pmwf"))).withInUnit(unit);
        }

        private static PlanInstanceHeader withCalls(List<PolicyCall> calls) {
            var template = version1().header();
            return new PlanInstanceHeader(template.planId(), template.version(), template.event(),
                    template.composedAt(), template.inputs(), template.lane(), template.posture(), template.steps(),
                    template.pruned(), calls, template.waivedGates());
        }

        private static PlanInstanceHeader header(PlanInstanceHeader template, List<PrunedElement> pruned) {
            return new PlanInstanceHeader(template.planId(), template.version(), template.event(),
                    template.composedAt(), template.inputs(), template.lane(), template.posture(), template.steps(),
                    pruned, template.policyCalls(), template.waivedGates());
        }
    }

    @Nested
    @DisplayName("JSON")
    class Json {

        @Test
        @DisplayName("the summary is written with its five arrays, a ceiling with its call site, argument and values")
        void canonical() {
            var summary = new DiffSummary(List.of(localOnly("default:push")), List.of(),
                    List.of(new CeilingChange(REMEDIATION_SITE, "fix_budget", new CallValue.IntValue(3), null, null)),
                    List.of(new WaivedGate("ci_check:build", "W-2")), List.of());

            var json = HeaderJson.canonical(summary.toNode());

            assertEquals("{\"ceilings_changed\":[{\"argument\":\"fix_budget\",\"call_site\":\"finalize.remediate\","
                    + "\"previous\":3,\"value\":null}],\"gates_unwaived\":[],\"gates_waived\":[{\"gate\":"
                    + "\"ci_check:build\",\"waiver_id\":\"W-2\"}],\"pruned_added\":[{\"element\":\"step\",\"id\":"
                    + "\"default:push\",\"reason\":\"local_only\",\"source_fact\":\"derived.push_remote\"}],"
                    + "\"pruned_removed\":[]}", json, "the absent value is written as null");
        }

        @Test
        @DisplayName("an argument the previous version did not bind is written with a null previous value")
        void absentPrevious() {
            var summary = new DiffSummary(List.of(), List.of(),
                    List.of(new CeilingChange(REMEDIATION_SITE, "fix_budget", null, new CallValue.IntValue(4), null)),
                    List.of(), List.of());

            var json = HeaderJson.canonical(summary.toNode());

            // the expected text is the wire format of the composition log
            assertEquals("{\"ceilings_changed\":[{\"argument\":\"fix_budget\",\"call_site\":\"finalize.remediate\","
                    + "\"previous\":null,\"value\":4}],\"gates_unwaived\":[],\"gates_waived\":[],\"pruned_added\":[],"
                    + "\"pruned_removed\":[]}", json, "the absent previous value is written as null");
        }

        @Test
        @DisplayName("a nested ceiling is written with its in_unit and a plan-unit ceiling without one")
        void nestedCeilingJson() {
            var nested = new DiffSummary(List.of(), List.of(),
                    List.of(new CeilingChange("execute.remediate", "fix_budget", new CallValue.IntValue(3),
                            new CallValue.IntValue(4), "phase-5-execute")),
                    List.of(), List.of());
            var planUnit = new DiffSummary(List.of(), List.of(),
                    List.of(new CeilingChange("finalize.remediate", "fix_budget", new CallValue.IntValue(3),
                            new CallValue.IntValue(4), null)),
                    List.of(), List.of());

            assertAll(
                    () -> assertTrue(HeaderJson.canonical(nested.toNode())
                                    .contains("\"call_site\":\"execute.remediate\","
                                            + "\"in_unit\":\"phase-5-execute\""),
                            "the nested ceiling item names its unit"),
                    () -> assertFalse(HeaderJson.canonical(planUnit.toNode()).contains("in_unit"),
                            "a plan-unit ceiling writes no in_unit"));
        }

        @Test
        @DisplayName("a ceiling that changes nothing is refused")
        void unchangedCeiling() {
            var three = new CallValue.IntValue(3);

            var refused = assertThrows(IllegalArgumentException.class,
                    () -> new CeilingChange(REMEDIATION_SITE, "fix_budget", three, three, null),
                    "a ceiling that changes nothing is refused");

            assertTrue(refused.getMessage().contains("fix_budget"), "the refusal names the fix_budget argument");
        }

        @Test
        @DisplayName("a nested ceiling that changes nothing names its unit in the refusal")
        void unchangedNestedCeilingNamesItsUnit() {
            var three = new CallValue.IntValue(3);

            var refused = assertThrows(IllegalArgumentException.class,
                    () -> new CeilingChange(REMEDIATION_SITE, "fix_budget", three, three, "phase-6-finalize"),
                    "a nested ceiling that changes nothing is refused");

            assertTrue(refused.getMessage().contains("in unit 'phase-6-finalize'"),
                    "the refusal names the unit that holds the call");
        }

        @Test
        @DisplayName("a ceiling that binds the argument in neither version is refused")
        void unboundOnBothSides() {
            var refused = assertThrows(IllegalArgumentException.class,
                    () -> new CeilingChange(REMEDIATION_SITE, "fix_budget", null, null, null),
                    "a ceiling unbound on both sides is refused");

            assertTrue(refused.getMessage().contains("did not change"), "the refusal says the ceiling did not change");
        }
    }
}
