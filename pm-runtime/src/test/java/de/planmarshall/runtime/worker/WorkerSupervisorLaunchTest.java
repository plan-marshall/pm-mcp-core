/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.runtime.job.WorkerStart;
import de.planmarshall.runtime.launch.HeadlessBlock;
import de.planmarshall.runtime.launch.LaunchRequest;
import de.planmarshall.runtime.launch.SkillSource;
import de.planmarshall.runtime.worker.WorkerSupervisor.StartOutcome;

/**
 * The composed launch of one start (PM-WORK-3, Worker Launch): the landed {@link
 * de.planmarshall.runtime.launch.LaunchComposer} composes it from the role and the profile's block, the refusal path
 * records a failed composition, and the {@link WorkerStart} carries the project, the role's floor budget, the
 * harness's writable paths, the launch's role class and, for a plan-worktree start, the plan worktree.
 * <p>
 * Every datum of this test is a contract: the fixture profile's client id, executable, model and role name, the
 * composed prompt's heading, the refusal reason code and the role's floor budget. The project, plan, sha and
 * generation ids are the fixture's draws, not contracts.
 */
@DisplayName("Worker supervisor launch")
class WorkerSupervisorLaunchTest {

    private static final SupervisorEnvironment.StartGuard OPEN_GUARD = SupervisorEnvironment.StartGuard.open();

    private static final SupervisorEnvironment.EligibilityGate OPEN_GATE =
            SupervisorEnvironment.EligibilityGate.open();

    @TempDir
    Path base;

    private SupervisorTestFixture fixture;

    @BeforeEach
    void setUp() throws IOException {
        fixture = new SupervisorTestFixture(base);
    }

    @Test
    @DisplayName("the landed composer composes the launch from the role and the harness block")
    void composesThroughTheLandedComposer() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);

        var outcome = start(role).getFirst();
        var generation = assertInstanceOf(StartOutcome.Started.class, outcome,
                "the launch starts a fresh worker").generation();
        var launch = fixture.starts.getFirst().launch();

        assertAll(
                () -> assertEquals(generation.generationId(), launch.generationId(),
                        "the launch carries the generation id"),
                () -> assertEquals(base.resolve("bin").resolve("claude").toString(), launch.argv().getFirst(),
                        "the enrolled executable starts the vector"),
                () -> assertEquals(fixture.workdir, launch.workingDirectory(),
                        "the launch runs in the fixture workdir"),
                () -> assertEquals("claude-sonnet-4", launch.model(), "the launch names the profile's model"),
                () -> assertEquals("implementer", launch.role(), "the launch names the role"),
                () -> assertTrue(launch.prompt().text().contains("## Contract envelope"),
                        "a fresh worker's prompt carries its one task's envelope"),
                () -> assertTrue(launch.deliveredSkills().stream()
                                .anyMatch(skill -> SupervisorTestFixture.ROLE_SKILL.equals(skill.uri())),
                        "the role skill is delivered in-band"));
    }

    @Test
    @DisplayName("a failed composition is recorded as prompt_composition_failed through the refusal path")
    void compositionFailureIsRecorded() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var brokenSkills = (SkillSource) uri -> Optional.empty();
        var supervisor = new WorkerSupervisor(fixture.environment(OPEN_GUARD, OPEN_GATE, brokenSkills));

        var outcomes = supervisor.start(List.of(fixture.freshRequest(role)));

        assertAll(
                () -> assertEquals(WorkerStartRefusal.LAUNCH_REFUSED,
                        assertInstanceOf(StartOutcome.Declined.class, outcomes.getFirst(),
                                "a broken skill source refuses the launch").reason(),
                        "the refusal names the launch refusal"),
                () -> assertEquals(1, fixture.refusals.size(), "the failed launch is refused once"),
                () -> assertEquals("prompt_composition_failed", fixture.refusals.getFirst().reason().code(),
                        "the refusal names the prompt composition"),
                () -> assertTrue(fixture.starts.isEmpty(), "no worker is started for a refused launch"),
                () -> assertEquals(1, fixture.released.size(), "the refused launch returns its slot"));
    }

    @Test
    @DisplayName("the worker start carries the project, the role floor budget and the writable paths")
    void workerStartCarriesTheContracts() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);

        start(role);
        var start = fixture.starts.getFirst();
        var block = HeadlessBlock.of(fixture.profile);

        assertAll(
                () -> assertEquals(fixture.project, start.enrolment().projectId(),
                        "the start carries the fixture project"),
                () -> assertEquals(JobRecord.Scope.Type.PROJECT, start.scope().type(),
                        "the start scopes to the project"),
                () -> assertEquals("worker:implementer", start.budgetKey(), "the start keys its budget by worker role"),
                () -> assertEquals(60, start.budgetSeconds(), "the role's floor gives sixty seconds"),
                () -> assertEquals(JobRecord.BudgetDerivation.Kind.FLOOR_DEFAULT,
                        start.budgetDerivation().kind(), "the budget derivation is the role floor"),
                () -> assertEquals(block.writablePaths(base.resolve("home")), start.writablePaths(),
                        "the start carries the block's writable paths"),
                () -> assertNull(start.egressProxy(), "a fresh start opens no egress proxy"));
    }

    @Test
    @DisplayName("a plan-worktree start carries the launch's role class and its working directory as plan worktree")
    void planWorktreeStartCarriesRoleClassAndWorktree() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);

        start(role);
        var start = fixture.starts.getFirst();

        assertAll(
                () -> assertEquals(start.launch().roleClass(), start.roleClass(),
                        "the start carries the launch's role class"),
                () -> assertEquals(RoleClass.WRITER, start.roleClass(), "the start carries the writer class"),
                () -> assertEquals(start.launch().workingDirectory(), start.planWorktree(),
                        "the plan worktree is the launch's workdir"));
    }

    @Test
    @DisplayName("a project-checkout start carries no plan worktree")
    void projectCheckoutStartCarriesNoWorktree() {
        var role = fixture.role(RoleClass.READ_ONLY, RoleForm.FRESH, 1);
        var request = new WorkerStartRequest(role, LaunchRequest.WorkdirKind.PROJECT_CHECKOUT, null,
                fixture.workdir, fixture.envelope(), false, List.of(), List.of(), "", null);

        new WorkerSupervisor(fixture.environment(OPEN_GUARD, OPEN_GATE)).start(List.of(request));
        var start = fixture.starts.getFirst();

        assertAll(
                () -> assertEquals(RoleClass.READ_ONLY, start.roleClass(),
                        "the start carries the read-only class"),
                () -> assertNull(start.planWorktree(), "a project-checkout start has no plan worktree"));
    }

    @Test
    @DisplayName("the generation id is the job id")
    void generationIdIsTheJobId() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);

        var generation = assertInstanceOf(StartOutcome.Started.class, start(role).getFirst(),
                "the generation test starts a fresh worker").generation();

        assertAll(
                () -> assertEquals(generation.jobId().value(), generation.generationId(),
                        "the generation id is the job id"),
                () -> assertEquals(generation.generationId(),
                        fixture.starts.getFirst().launch().generationId(),
                        "the launch carries the same generation id"),
                () -> assertEquals(WorkerLifecycle.STARTING, generation.lifecycle(),
                        "a started generation begins starting"));
    }

    private List<StartOutcome> start(EffectiveRole role) {
        return new WorkerSupervisor(fixture.environment(OPEN_GUARD, OPEN_GATE))
                .start(List.of(fixture.freshRequest(role)));
    }
}
