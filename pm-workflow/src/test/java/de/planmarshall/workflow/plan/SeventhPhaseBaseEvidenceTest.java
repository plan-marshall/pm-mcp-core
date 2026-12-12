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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.findings.FindingPhase;
import de.planmarshall.core.spi.validation.ContentViolation;
import de.planmarshall.core.spi.validation.OutlineValidator;
import de.planmarshall.core.store.IntentRecord;
import de.planmarshall.core.store.IntentRecord.Criterion;
import de.planmarshall.core.store.IntentRecord.CriterionKind;
import de.planmarshall.core.store.IntentRecord.VerifiedBy;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.OutlineRecord;
import de.planmarshall.core.store.OutlineRecord.AffectedFile;
import de.planmarshall.core.store.OutlineRecord.Deliverable;
import de.planmarshall.core.store.OutlineRecord.ExecutionMode;
import de.planmarshall.core.store.OutlineRecord.FileIntent;
import de.planmarshall.core.store.OutlineRecord.Profile;
import de.planmarshall.core.store.OutlineRecord.Verification;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.workflow.ast.CallValue;
import de.planmarshall.workflow.ast.Phase;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.verify.InvariantFixtures;

/**
 * The evidence of the seventh phase at the base commit: the assertions use only the base API, so the test compiles and
 * runs there, and it fails on the gaps the phase closes — the phase value in the engine and the four stores, the plan
 * unit calling all seven phases, the land lane's `fix_budget` binding and phase pruning, and the read-only refusal of an
 * outline. At the head every assertion holds.
 *
 * @since 0.1
 */
// The datum of this class is the contract value phase-sanity-check and the gaps it closes, not drawn data.
@DisplayName("The seventh phase's base evidence")
class SeventhPhaseBaseEvidenceTest {

    private static final String SANITY_CHECK = "phase-sanity-check";

    private static final RuleEffects NOTHING = new RuleEffects(List.of(), List.of());

    @Test
    @DisplayName("the seventh phase value is in the engine and in every store that admits a phase")
    void seventhPhaseValue() {
        assertAll(
                () -> assertEquals(7, Phase.unitIds().size(), "the engine knows seven phases"),
                () -> assertTrue(Phase.unitIds().contains(SANITY_CHECK), "the engine knows the phase's value"),
                () -> assertEquals(Optional.of(Phase.valueOf("SANITY_CHECK")), Phase.ofUnit(SANITY_CHECK),
                        "the phase unit resolves to the phase"),
                () -> assertEquals(SANITY_CHECK, Phase.valueOf("SANITY_CHECK").wireName(),
                        "the wire name is the phase value"),
                () -> assertTrue(MetricsRow.Phase.fromWireName(SANITY_CHECK).isPresent(),
                        "the metrics store admits the value"),
                () -> assertTrue(FindingPhase.fromWireName(SANITY_CHECK).isPresent(),
                        "the findings store admits the value"),
                () -> assertTrue(WorkflowStatus.PHASES.contains(SANITY_CHECK),
                        "the status store admits the value"));
    }

    @Test
    @DisplayName("the references store admits the phase value in its unplanned-change enum")
    void referencesSchemaAdmitsThePhase() {
        var schema = SchemaResource.load("de/planmarshall/core/store/references.schema.json");
        var unplanned = SchemaResource.object(SchemaResource.object(schema.get("properties")).get("unplanned_changes"));
        var phase = SchemaResource.object(SchemaResource.object(unplanned.get("items")).get("properties"))
                .get("phase");
        var values = SchemaResource.array(SchemaResource.object(phase).get("enum"));

        assertTrue(values.contains(SANITY_CHECK), "the references store admits the phase value");
    }

    @Test
    @DisplayName("the plan unit calls all seven phases in order and the land lane prunes the three it skips")
    void planUnitCallsEveryPhase() {
        var plan = InvariantFixtures.passingUnits(UnitOrigin.DEFAULT).get("plan");
        var called = plan.states().values().stream().map(StateNode::behavior)
                .filter(StateBehavior.SubWorkflowCall.class::isInstance)
                .map(behavior -> ((StateBehavior.SubWorkflowCall) behavior).subWorkflowId()).distinct().toList();
        var pruned = InstancePruner.prune(plan, NOTHING, List.of(), List.of(), List.of(),
                InvariantFixtures.defaultRoster().stream()
                        .map(step -> new CompositionRequest.Step(step.name(), step.order())).toList(),
                PlanInstanceHeader.Lane.LAND).pruned().stream().map(PrunedElement::id).toList();

        assertAll(
                () -> assertEquals(Phase.unitIds(), called, "the plan unit calls every phase in order"),
                () -> assertTrue(pruned.contains("phases.refine"), "the land lane prunes the refine call"),
                () -> assertTrue(pruned.contains("phases.outline"), "the land lane prunes the outline call"),
                () -> assertTrue(pruned.contains("phases.plan"), "the land lane prunes the plan call"),
                () -> assertTrue(pruned.stream().allMatch(id -> !"phases.sanity-check".equals(id)),
                        "the land lane keeps the sanity-check call"));
    }

    @Test
    @DisplayName("the land lane binds fix_budget to zero at every call that declares it")
    void landLaneBindsTheZeroFixBudget() {
        var rules = ((CompositionRules.Loaded) CompositionRules.shipped()).rules().rules();
        var land = rules.stream().filter(rule -> "land-lane".equals(rule.id())).findFirst().orElseThrow();

        assertTrue(land.bindings().stream().anyMatch(binding -> "fix_budget".equals(binding.argument())
                        && new CallValue.IntValue(0).equals(binding.value())),
                "the land rule binds the fix budget to zero");
    }

    @Test
    @DisplayName("a read-only deliverable that writes a new file is refused")
    void readOnlyDeliverableRefused() {
        var deliverable = new Deliverable(1, "A verification", "Looks at the change",
                OutlineRecord.ChangeType.VERIFICATION, ExecutionMode.AUTOMATED, "core", "pm-core", List.of(), null,
                List.of(Profile.VERIFICATION),
                List.of(new AffectedFile("pm-core/src/main/java/A.java", FileIntent.WRITE_NEW, null)),
                "Verifies the change of the module", List.of(new Verification("mvn verify", "the build is green")),
                List.of("AC-1"));
        var outline = new OutlineRecord("A summary of the solution that is long enough", null, List.of(deliverable));
        var criterion = new Criterion("AC-1", "WHEN a plan is verified THE system SHALL record the result",
                CriterionKind.NEW, VerifiedBy.TEST);
        var intent = new IntentRecord("A reason that is long enough",
                "A goal that is long enough for the record", List.of(criterion), null, null,
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(new IntentRecord.SourceClaim("The operator asked for the verification", "goal", null)));

        var violations = new OutlineValidator().validate(outline, intent);

        assertTrue(violations.stream().map(ContentViolation::ruleKey)
                        .anyMatch("change_type_scope_disagreement"::equals),
                "the read-only deliverable that writes is refused");
    }
}
