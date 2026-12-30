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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.ProjectStoreIdentity;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.engine.CompositionEvent;
import de.planmarshall.workflow.engine.InstancePosition;

/**
 * The workflow unit and level of every process-tree node (Runtime &amp; Interaction Model § The Plan's Process as a
 * Structure): a node names the unit whose state it is and the level that unit came from in the instance header, so a
 * project-level override of a unit names the project level and the same unit without the override names the compiled
 * level.
 */
@DisplayName("Process node unit and level")
class PlanProcessStatesUnitLevelTest {

    private static final Instant T0 = Instant.parse("2026-10-29T08:00:00Z");

    private static PlanInstance start(CompositionRequest request) {
        return assertInstanceOf(CompositionResult.Composed.class,
                PlanFixtures.perLaneComposer().compose(request), "the fixture composes a version").instance();
    }

    private static PlanInstance withOverrideOfPhaseExecute(PlanInstance base, UnitOrigin origin) {
        var request = PlanFixtures.perLaneRequest(CompositionEvent.OUTLINE, PlanFixtures.facts().build(), base,
                InstancePosition.at("outline.deep"));
        var subUnits = new ArrayList<CompositionRequest.SubUnit>();
        for (var subUnit : request.subUnits()) {
            var reference = subUnit.reference();
            if ("phase-execute".equals(subUnit.definition().id())) {
                reference = new UnitReference(reference.unit(), reference.file(), reference.digest(), origin);
            }
            subUnits.add(new CompositionRequest.SubUnit(reference, subUnit.definition()));
        }
        var overridden = new CompositionRequest(request.planId(), request.event(), request.template(),
                request.templates(), List.copyOf(subUnits), request.facts(), request.configHash(),
                request.providersDigest(), request.waivers(), request.position(), request.previous(),
                request.verificationSteps(), request.finalizeSteps());
        return assertInstanceOf(CompositionResult.Composed.class,
                PlanFixtures.perLaneComposer().compose(overridden), "the project override composes").instance();
    }

    private static WorkflowStatus status() {
        return WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN)
                .scopeId(PlanFixtures.PLAN_ID)
                .phase("phase-1-init")
                .state("init.ready")
                .callStack(List.of())
                .instanceVersion(1)
                .policyCounters(Map.of())
                .waiverRequests(List.of())
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .createdAt(T0)
                .phaseEnteredAt(T0)
                .updatedAt(T0)
                .retained(Map.of())
                .build();
    }

    private static PlanProcessTree build(PlanInstance instance) {
        var project = ProjectStoreIdentity.builder()
                .projectId("project-fixture")
                .projectRoot("/project-fixture")
                .displayName("Fixture Project")
                .createdAt(T0)
                .build();
        var records = PlanProcessTree.Records.builder()
                .status(status())
                .jobs(List.of())
                .queueTasks(List.of())
                .metricsRows(List.of())
                .build();
        return PlanProcessTree.build(instance, List.of(), records, project, null,
                taskId -> "pm://task/" + taskId);
    }

    private static List<ProcessNode> flatten(PlanProcessTree tree) {
        var all = new ArrayList<ProcessNode>();
        tree.nodes().forEach(node -> add(all, node));
        return List.copyOf(all);
    }

    private static void add(List<ProcessNode> all, ProcessNode node) {
        all.add(node);
        node.children().forEach(child -> add(all, child));
    }

    private static ProcessNode find(PlanProcessTree tree, String nodeId) {
        return flatten(tree).stream().filter(node -> node.nodeId().equals(nodeId)).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("a project or machine override names its level and the same unit without it names compiled")
    void projectOverrideAndCompiledLevel() {
        var base = start(PlanFixtures.perLaneRequest(CompositionEvent.START, PlanFixtures.facts().build(), null,
                InstancePosition.at("init.ready")));
        var overridden = withOverrideOfPhaseExecute(base, UnitOrigin.PROJECT);
        var machine = withOverrideOfPhaseExecute(base, UnitOrigin.MACHINE);
        var compiledTree = build(base);
        var overriddenTree = build(overridden);
        var machineTree = build(machine);
        var planNode = find(compiledTree, "phases.execute");
        var compiledNode = find(compiledTree, "phases.execute/phase-execute.begin");
        var overriddenNode = find(overriddenTree, "phases.execute/phase-execute.begin");
        var machineNode = find(machineTree, "phases.execute/phase-execute.begin");

        assertAll(
                () -> assertEquals("plan", planNode.unit(), "the root state names the plan unit"),
                () -> assertEquals(ProcessNode.UnitLevel.PROJECT, planNode.unitLevel(),
                        "the project plan template names the project level"),
                () -> assertEquals("phase-execute", compiledNode.unit(), "the nested state names its unit"),
                () -> assertEquals(ProcessNode.UnitLevel.COMPILED, compiledNode.unitLevel(),
                        "without an override the unit is compiled"),
                () -> assertEquals("phase-execute", overriddenNode.unit(),
                        "the overridden nested state names the same unit"),
                () -> assertEquals(ProcessNode.UnitLevel.PROJECT, overriddenNode.unitLevel(),
                        "a project override names the project level"),
                () -> assertEquals(ProcessNode.UnitLevel.MACHINE, machineNode.unitLevel(),
                        "a machine override names the machine level"),
                () -> assertTrue(flatten(compiledTree).stream()
                                .allMatch(node -> !node.unit().isBlank() && node.unitLevel() != null),
                        "every node names a unit and a level"),
                () -> assertEquals(List.of("project", "machine", "compiled"),
                        Arrays.stream(ProcessNode.UnitLevel.values()).map(ProcessNode.UnitLevel::wireName)
                                .toList(), "the level wire names are the closed set"));
    }
}
