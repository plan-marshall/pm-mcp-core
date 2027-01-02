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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Locale;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.NeedsOperator;
import de.planmarshall.core.service.NeedsOperatorSource.Entry;
import de.planmarshall.core.service.NeedsOperatorSource.Kind;
import de.planmarshall.core.spi.InFlightLandingStatePort;
import de.planmarshall.core.spi.InFlightLandingStatePort.InFlightLanding;
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * Running work of the enrolled projects: the projects with running work in the stable order, their running plans,
 * epics and in-flight short landings of the three kinds; a project with nothing running is absent.
 */
@EnableGeneratorController
@DisplayName("Running work overview")
class RunningWorkTest {

    private static final Instant T0 = Instant.parse("2026-10-29T08:00:00Z");
    private static final NeedsOperator.Summary EMPTY = new NeedsOperator.Summary(List.of(), List.of());
    private static final NeedsOperator.Summary WAITING = new NeedsOperator.Summary(
            List.of(new Entry(Kind.DECISION, 1, "/api/v1/plans/plan-1/decisions/Q-001", T0)), List.of());

    private static String newPlanId() {
        return "plan-" + WorkflowGenerators.identifiers(4, 12).next().toLowerCase(Locale.ROOT);
    }

    private static String newProjectId() {
        return "project-" + WorkflowGenerators.identifiers(4, 12).next().toLowerCase(Locale.ROOT);
    }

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
            List<RunningWork.EpicFacts> epics, NeedsOperator.Summary summary) {
        return RunningWork.ProjectFacts.builder()
                .projectId(projectId)
                .displayName("Project " + projectId)
                .plans(plans)
                .epics(epics)
                .needsOperator(summary)
                .build();
    }

    private static InFlightLandingStatePort port(List<InFlightLanding> landings) {
        InFlightLandingStatePort port = createMock(InFlightLandingStatePort.class);
        expect(port.inFlight()).andReturn(landings).anyTimes();
        replay(port);
        return port;
    }

    @Test
    @DisplayName("two enrolled projects with running work are listed in stable order with their plans and epics")
    void twoProjectsListedInStableOrder() {
        var older = project("project-a", List.of(plan("plan-a1", "phase-5-execute", T0, EMPTY)),
                List.of(epic("epic-a", T0)), EMPTY);
        var newerWaiting = project("project-b", List.of(plan("plan-b1", "phase-5-execute", T0.plusSeconds(60), WAITING)),
                List.of(), WAITING);
        InFlightLandingStatePort port = createMock(InFlightLandingStatePort.class);
        expect(port.inFlight()).andReturn(List.of());
        replay(port);

        var listed = RunningWork.list(List.of(newerWaiting, older), port);

        verify(port);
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
                        RunningWork.list(List.of(newerWaiting, older), port(List.of())).stream()
                                .map(RunningWork.ProjectEntry::projectId).toList(),
                        "the order is the same on every read"));
    }

    @Test
    @DisplayName("an in-flight short landing of each kind is listed and keeps its project present")
    void shortLandingsListedForAllThreeKinds() {
        var landings = List.of(
                InFlightLanding.builder().landingId("landing-1").projectId("project-a").kind("git.land-removal")
                        .state("git.land-removal.prepare").startedAt(T0).build(),
                InFlightLanding.builder().landingId("landing-2").projectId("project-a").kind("git.land-unit")
                        .state("git.land-unit.merge").pullRequest(12).startedAt(T0.plusSeconds(5)).build(),
                InFlightLanding.builder().landingId("landing-3").projectId("project-a").kind("git.land-setup")
                        .state("git.land-setup.push").startedAt(T0.plusSeconds(10)).build());
        var onlyLanding = project("project-a", List.of(), List.of(), EMPTY);

        var listed = RunningWork.list(List.of(onlyLanding), port(landings));

        assertAll(
                () -> assertEquals(1, listed.size(), "the project with only a landing is present"),
                () -> assertEquals(3, listed.getFirst().inFlightLandings().size(),
                        "all three landing kinds are listed in flight"),
                () -> assertEquals("git.land-setup", listed.getFirst().inFlightLandings().getFirst().kind(),
                        "the landings are ordered by start instant, newest first"),
                () -> assertEquals(12, listed.getFirst().inFlightLandings().stream()
                        .filter(landing -> "git.land-unit".equals(landing.kind())).findFirst().orElseThrow()
                        .pullRequest(), "the landing keeps its open pull request number"));
    }

    @Test
    @DisplayName("a project with only a workspace needs-operator item is absent from the list")
    void workspaceOnlyNeedsOperatorProjectIsAbsent() {
        var workspaceOnly = project(newProjectId(), List.of(), List.of(), WAITING);

        var listed = RunningWork.list(List.of(workspaceOnly), port(List.of()));

        assertTrue(listed.isEmpty(), "workspace-only project stays absent");
    }

    @Test
    @DisplayName("a port failure is a named refusal")
    void portFailureIsNamedRefusal() {
        InFlightLandingStatePort port = createMock(InFlightLandingStatePort.class);
        expect(port.inFlight()).andThrow(new IllegalStateException("port unavailable"));
        replay(port);
        var facts = project("project-a", List.of(), List.of(), EMPTY);

        var refused = assertThrows(RunningWork.PortRefused.class,
                () -> RunningWork.list(List.of(facts), port), "the port failure is a refusal");

        assertAll("a port failure is a named refusal",
                () -> assertEquals(RunningWork.PORT_UNREADABLE, refused.reasonCode(),
                        "the refusal names the unreadable in-flight port"),
                () -> assertInstanceOf(IllegalStateException.class, refused.getCause(), "the port failure is the cause"));
    }

    @Test
    @DisplayName("two unit landings of one project started at the same moment are listed side by side")
    void twoLandingsOfOneKindStandSideBySide() {
        var project = newProjectId();
        var first = InFlightLanding.builder().landingId("a-" + newProjectId()).projectId(project)
                .kind("git.land-unit").state("git.land-unit.prepare").startedAt(T0).build();
        var second = InFlightLanding.builder().landingId("b-" + newProjectId()).projectId(project)
                .kind("git.land-unit").state("git.land-unit.prepare").startedAt(T0).build();

        var listed = RunningWork.list(List.of(project(project, List.of(), List.of(), EMPTY)),
                port(List.of(second, first)));

        assertEquals(List.of(first, second), listed.getFirst().inFlightLandings(),
                "both landings are listed, ordered by their identity");
    }

    @Test
    @DisplayName("an in-flight landing kind outside the closed set is refused")
    void unknownLandingKindIsRefused() {
        var builder = InFlightLanding.builder().landingId(newProjectId()).projectId(newProjectId())
                .kind("git.land-unknown")
                .state("git.land-unknown.state").startedAt(T0);
        var refusal = assertThrows(IllegalArgumentException.class, builder::build,
                "a landing kind outside KINDS is refused");
        assertEquals("Not a short-landing kind", refusal.getMessage().substring(0, 24),
                "the refusal names the landing kind grammar");
    }

    @Test
    @DisplayName("a running plan's row names since when its state stands and its first open wait")
    void rowNamesItsStateAndFirstWait() {
        var enteredAt = T0.plusSeconds(90);
        var subject = new PlanTime.Subject(PlanTime.Subject.Kind.STATE, null, null);
        var wait = PlanTime.OpenWait.builder().group(TimeGroup.EXTERNAL).reason(WaitReason.CI.wireName())
                .since(enteredAt).subject(subject).build();
        var second = PlanTime.OpenWait.builder().group(TimeGroup.BUILD).reason(WaitReason.BUILD.wireName())
                .since(enteredAt).subject(subject).build();
        var waiting = withNow(plan("plan-a", "phase-6-finalize", T0, EMPTY),
                new PlanTime.Now("finalize.concurrent-wait", enteredAt, false, List.of(wait, second)));
        var stepping = withNow(plan("plan-b", "phase-5-execute", T0, EMPTY),
                new PlanTime.Now("execute.next", null, false, List.of()));
        var facts = project("project-a", List.of(waiting, stepping), List.of(), EMPTY);

        var plans = RunningWork.list(List.of(facts), port(List.of())).getFirst().runningPlans();

        assertAll("the rows",
                () -> assertEquals(enteredAt, plans.getFirst().stateEnteredAt(),
                        "the row names the entry of the plan's state"),
                () -> assertEquals(wait, plans.getFirst().firstWait(), "the row names the first open wait"),
                () -> assertNull(plans.getLast().stateEnteredAt(), "an unknown entry stays unknown"),
                () -> assertNull(plans.getLast().firstWait(), "a plan that waits for nothing has no wait"),
                () -> assertEquals(plans, ProjectDetail.of(facts, "project.completed").plans(),
                        "the project's page has the same rows"));
    }

    @Test
    @DisplayName("a plan that waits for something nobody recorded is told apart from one that works")
    void rowTellsAnUnrecordedWaitFromWork() {
        var waiting = withNow(plan("plan-a", "phase-5-execute", T0.plusSeconds(1), EMPTY),
                new PlanTime.Now("execute.verify-sweep", T0, true, List.of()));
        var working = withNow(plan("plan-b", "phase-5-execute", T0, EMPTY),
                new PlanTime.Now("execute.next", T0, false, List.of()));
        var unread = plan("plan-c", "phase-5-execute", T0.minusSeconds(1), EMPTY);

        var plans = RunningWork.list(List.of(project("project-a", List.of(waiting, working, unread), List.of(), EMPTY)),
                port(List.of())).getFirst().runningPlans();

        assertEquals(List.of(true, false, false), plans.stream().map(RunningWork.PlanEntry::unmeasured).toList(),
                "the waiting plan alone is marked");
    }

    private static RunningWork.PlanFacts withNow(RunningWork.PlanFacts plan, PlanTime.Now now) {
        return RunningWork.PlanFacts.builder().planId(plan.planId()).title(plan.title()).phase(plan.phase())
                .state(plan.state()).activity(plan.activity()).needsOperator(plan.needsOperator())
                .tokens(plan.tokens()).createdAt(plan.createdAt()).phaseEnteredAt(plan.phaseEnteredAt()).now(now)
                .build();
    }

    @Test
    @DisplayName("a plan fact with a null activity is refused, never defaulted to running")
    void nullActivityIsRefused() {
        var planId = newPlanId();
        var builder = RunningWork.PlanFacts.builder().planId(planId)
                .title("Plan " + planId).phase("phase-5-execute").state("execute.task").activity(null)
                .needsOperator(EMPTY).tokens(PlanTokens.empty(planId)).createdAt(T0).phaseEnteredAt(T0);
        var refusal = assertThrows(NullPointerException.class, builder::build,
                "a null plan activity is refused");
        assertEquals("activity", refusal.getMessage(), "the refusal names the null activity");
    }

    @Test
    @DisplayName("a project whose plan ended disappears and its ended entry is not listed")
    void endedPlanDisappears() {
        var ended = project("project-a", List.of(plan("plan-a1", "completed", T0, EMPTY)), List.of(), EMPTY);

        var listed = RunningWork.list(List.of(ended), port(List.of()));

        assertTrue(listed.isEmpty(), "a project whose only plan ended is absent");
    }

    @Test
    @DisplayName("running plans are ordered with the ones needing the operator first")
    void runningPlansOrderedByNeed() {
        var facts = project("project-a",
                List.of(plan("plan-later", "phase-5-execute", T0.plusSeconds(30), EMPTY),
                        plan("plan-waiting", "phase-5-execute", T0, WAITING)),
                List.of(), WAITING);

        var plans = RunningWork.list(List.of(facts), port(List.of())).getFirst().runningPlans();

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
                List.of(epic("epic-a", T0)), WAITING);

        var detail = ProjectDetail.of(facts, "project.completed");

        assertAll(
                () -> assertEquals("project-a", detail.projectId(), "the detail names the project"),
                () -> assertEquals("project.completed", detail.onboardingState(), "the onboarding state is carried"),
                () -> assertEquals(1, detail.plans().size(), "the detail lists the project's active plan"),
                () -> assertEquals(1, detail.epics().size(), "the detail lists the project's active epic"),
                () -> assertEquals(WAITING, detail.needsOperator(), "the detail carries the project's summary"));
    }
}
