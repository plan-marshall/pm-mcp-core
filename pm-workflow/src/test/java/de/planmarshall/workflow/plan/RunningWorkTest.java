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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.service.NeedsOperator;
import de.planmarshall.core.service.NeedsOperatorSource.Entry;
import de.planmarshall.core.service.NeedsOperatorSource.Kind;
import de.planmarshall.core.spi.InFlightLandingStatePort.InFlightLanding;
import de.planmarshall.core.store.WorkflowStatus;

/**
 * Running work of the enrolled projects: the projects with running work in the stable order, their running plans,
 * epics and in-flight short landings of the three kinds; a project with nothing running is absent.
 */
@DisplayName("Running work overview")
class RunningWorkTest {

    private static final Instant T0 = Instant.parse("2026-10-29T08:00:00Z");
    private static final NeedsOperator.Summary EMPTY = new NeedsOperator.Summary(List.of(), true);
    private static final NeedsOperator.Summary WAITING = new NeedsOperator.Summary(
            List.of(new Entry(Kind.DECISION, 1, "/api/v1/plans/plan-1/decisions/Q-001")), true);

    private static RunningWork.PlanFacts plan(String planId, String phase, Instant createdAt,
            NeedsOperator.Summary needsOperator) {
        return RunningWork.PlanFacts.builder()
                .planId(planId)
                .title("Plan " + planId)
                .phase(phase)
                .state("execute.task")
                .activity(WorkflowStatus.Activity.RUNNING)
                .needsOperator(needsOperator)
                .tokens(PlanTokens.empty(planId))
                .createdAt(createdAt)
                .phaseEnteredAt(createdAt)
                .build();
    }

    private static RunningWork.EpicFacts epic(String epicId, Instant createdAt) {
        return RunningWork.EpicFacts.builder()
                .epicId(epicId)
                .title("Epic " + epicId)
                .createdAt(createdAt)
                .needsOperator(EMPTY)
                .runningPlans(1)
                .stagedPlans(2)
                .build();
    }

    private static RunningWork.ProjectFacts project(String projectId, List<RunningWork.PlanFacts> plans,
            List<RunningWork.EpicFacts> epics, List<InFlightLanding> landings, NeedsOperator.Summary summary) {
        return RunningWork.ProjectFacts.builder()
                .projectId(projectId)
                .displayName("Project " + projectId)
                .plans(plans)
                .epics(epics)
                .landings(landings)
                .needsOperator(summary)
                .build();
    }

    @Test
    @DisplayName("two enrolled projects with running work are listed in stable order with their plans and epics")
    void twoProjectsListedInStableOrder() {
        var older = project("project-a", List.of(plan("plan-a1", "phase-5-execute", T0, EMPTY)),
                List.of(epic("epic-a", T0)), List.of(), EMPTY);
        var newerWaiting = project("project-b", List.of(plan("plan-b1", "phase-5-execute", T0.plusSeconds(60), WAITING)),
                List.of(), List.of(), WAITING);

        var listed = RunningWork.list(List.of(newerWaiting, older));

        assertAll(
                () -> assertEquals(List.of("project-b", "project-a"),
                        listed.stream().map(RunningWork.ProjectEntry::projectId).toList(),
                        "the project that needs the operator is listed first"),
                () -> assertEquals(List.of("plan-b1"),
                        listed.getFirst().runningPlans().stream().map(RunningWork.PlanEntry::planId).toList(),
                        "the first project carries its running plan"),
                () -> assertEquals(List.of("epic-a"),
                        listed.get(1).runningEpics().stream().map(RunningWork.EpicEntry::epicId).toList(),
                        "the second project carries its running epic"),
                () -> assertEquals(List.of("project-b", "project-a"),
                        RunningWork.list(List.of(newerWaiting, older)).stream()
                                .map(RunningWork.ProjectEntry::projectId).toList(),
                        "the order is the same on every read"));
    }

    @Test
    @DisplayName("an in-flight short landing of each kind is listed and keeps its project present")
    void shortLandingsListedForAllThreeKinds() {
        var landings = List.of(
                InFlightLanding.builder().projectId("project-a").kind("git.land-removal")
                        .state("git.land-removal.prepare").startedAt(T0).build(),
                InFlightLanding.builder().projectId("project-a").kind("git.land-unit").state("git.land-unit.merge")
                        .pullRequest(12).startedAt(T0.plusSeconds(5)).build(),
                InFlightLanding.builder().projectId("project-a").kind("git.land-setup").state("git.land-setup.push")
                        .startedAt(T0.plusSeconds(10)).build());
        var onlyLanding = project("project-a", List.of(), List.of(), landings, EMPTY);

        var listed = RunningWork.list(List.of(onlyLanding));

        assertAll(
                () -> assertEquals(1, listed.size(), "the project with only a landing is present"),
                () -> assertEquals(3, listed.getFirst().inFlightLandings().size(),
                        "all three landing kinds are listed in flight"),
                () -> assertEquals(12, listed.getFirst().inFlightLandings().stream()
                        .filter(landing -> "git.land-unit".equals(landing.kind())).findFirst().orElseThrow()
                        .pullRequest(), "the landing keeps its open pull request number"));
    }

    @Test
    @DisplayName("a workspace-only needs operator item keeps its project in the overview")
    void workspaceOnlyNeedsOperatorKeepsProject() {
        var workspaceOnly = project("project-workspace", List.of(), List.of(), List.of(), WAITING);

        var listed = RunningWork.list(List.of(workspaceOnly));

        assertAll(
                () -> assertEquals(1, listed.size(), "the project with a workspace item is present"),
                () -> assertEquals(WAITING, listed.getFirst().needsOperator(),
                        "the overview carries the workspace needs operator summary"),
                () -> assertTrue(listed.getFirst().runningPlans().isEmpty(),
                        "the project has no running plan in the overview"));
    }

    @Test
    @DisplayName("a project whose plan ended disappears and its ended entry is not listed")
    void endedPlanDisappears() {
        var ended = project("project-a", List.of(plan("plan-a1", "completed", T0, EMPTY)), List.of(), List.of(),
                EMPTY);

        var listed = RunningWork.list(List.of(ended));

        assertTrue(listed.isEmpty(), "a project whose only plan ended is absent");
    }

    @Test
    @DisplayName("running plans are ordered with the ones needing the operator first")
    void runningPlansOrderedByNeed() {
        var facts = project("project-a",
                List.of(plan("plan-later", "phase-5-execute", T0.plusSeconds(30), EMPTY),
                        plan("plan-waiting", "phase-5-execute", T0, WAITING)),
                List.of(), List.of(), WAITING);

        var plans = RunningWork.list(List.of(facts)).getFirst().runningPlans();

        assertAll(
                () -> assertEquals("plan-waiting", plans.getFirst().planId(),
                        "the plan needing the operator comes first"),
                () -> assertEquals("plan-later", plans.getLast().planId(),
                        "the plan without an operator item comes last"),
                () -> assertFalse(plans.getFirst().needsOperator().empty(),
                        "the first plan carries its needs operator summary"));
    }

    @Test
    @DisplayName("the project detail lists its plans, epics, onboarding state and needs operator")
    void projectDetailCarriesTheProjectView() {
        var facts = project("project-a", List.of(plan("plan-a1", "phase-5-execute", T0, WAITING)),
                List.of(epic("epic-a", T0)), List.of(), WAITING);

        var detail = ProjectDetail.of(facts, "project.completed");

        assertAll(
                () -> assertEquals("project-a", detail.projectId(), "the detail names the project"),
                () -> assertEquals("project.completed", detail.onboardingState(), "the onboarding state is carried"),
                () -> assertEquals(1, detail.plans().size(), "the detail lists the project's active plan"),
                () -> assertEquals(1, detail.epics().size(), "the detail lists the project's active epic"),
                () -> assertEquals(WAITING, detail.needsOperator(), "the detail carries the project's summary"));
    }
}
