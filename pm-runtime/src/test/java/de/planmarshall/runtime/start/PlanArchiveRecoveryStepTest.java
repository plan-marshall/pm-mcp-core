/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import static org.easymock.EasyMock.newCapture;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.easymock.Capture;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.PlanOutcome;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.start.RecoveryStep.Outcome;
import de.planmarshall.runtime.test.AuditSinkDoubles;

/**
 * The plan-archive step of the per-project recovery over a project store in a test base, on the lock manager of the
 * runtime: it archives an ended plan left under {@code plans/}, reports a plan present under both directories as a
 * fault naming its id, and is a seam that does nothing when the caller leaves it out (PM-WF-13; R14, R16).
 */
@EnableGeneratorController
@DisplayName("Plan archive recovery step")
class PlanArchiveRecoveryStepTest {

    @TempDir
    Path base;

    private final Capture<AuditEvent> auditEvents = newCapture(CaptureType.ALL);
    private final AuditSink auditSink = AuditSinkDoubles.capturing(auditEvents);

    private FileLockManager lockManager;
    private ProjectStore store;
    private String projectId;

    @BeforeEach
    void createStore() {
        projectId = "project-" + CoreGenerators.lowerCaseWords(3, 12).next();
        lockManager = new FileLockManager(auditSink);
        store = new ProjectStore(base, projectId);
    }

    private PlanArchiveRecoveryStep step() {
        return new PlanArchiveRecoveryStep(base, lockManager);
    }

    private String planId() {
        return "plan-" + CoreGenerators.lowerCaseWords(3, 12).next();
    }

    private Path archiveDirectory(String planId) {
        return store.directory(ProjectStore.Directory.ARCHIVE).resolve(planId);
    }

    /** Writes the ended status of a plan: the closed phase {@code completed} with its outcome set. */
    private void writeEndedPlan(String planId) throws IOException {
        var at = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        var status = WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN)
                .scopeId(planId)
                .phase("completed")
                .state("finalize.done")
                .callStack(List.of())
                .policyCounters(Map.of())
                .waiverRequests(List.of())
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .outcome(PlanOutcome.MERGED)
                .createdAt(at)
                .phaseEnteredAt(at)
                .updatedAt(at)
                .retained(Map.of())
                .build();
        var file = new WorkflowStatusStore(store.planScope(planId)).store();
        Files.createDirectories(file.getParent());
        Files.write(file, WorkflowStatusCodec.write(status));
    }

    @Test
    @DisplayName("is the plan-archive step")
    void shouldBePlanArchiveStep() {
        assertEquals(RecoveryStep.Name.PLAN_ARCHIVE, step().name(), "the step must carry its specified name");
    }

    @Test
    @DisplayName("an ended plan left under plans/ is archived and the report names it")
    void shouldArchiveEndedPlan() throws Exception {
        var planId = planId();
        writeEndedPlan(planId);

        var outcome = step().run(projectId);

        assertAll("the archived plan",
                () -> assertEquals(new Outcome.Done("archived [" + planId + "]"), outcome,
                        "the report must name the archived plan"),
                () -> assertTrue(Files.exists(archiveDirectory(planId).resolve("mcp/status.json")),
                        "the archive must hold the status"),
                () -> assertFalse(Files.exists(store.planScope(planId).pathBase()),
                        "the live directory must be gone"));
    }

    @Test
    @DisplayName("a plan present under both directories is a failure naming its id, never a decision")
    void shouldReportDoublePresence() throws Exception {
        var planId = planId();
        writeEndedPlan(planId);
        var archived = archiveDirectory(planId);
        Files.createDirectories(archived.resolve("mcp"));
        Files.writeString(archived.resolve("mcp/history.jsonl"), "archived", StandardCharsets.UTF_8);

        var outcome = step().run(projectId);

        var reason = assertInstanceOf(Outcome.Failed.class, outcome, "a double presence must fail the step").reason();
        assertAll("the fault",
                () -> assertTrue(reason.contains(planId), "the reason must name the plan id"),
                () -> assertTrue(reason.contains("present under plans/ and archive/"),
                        "the reason must state the double presence"),
                () -> assertTrue(Files.isDirectory(store.planScope(planId).pathBase()),
                        "the live directory must stay"));
    }

    @Test
    @DisplayName("a project without an ended plan reports that it archived nothing")
    void shouldReportNothingToArchive() throws Exception {
        var running = planId();
        var at = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        var status = WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN)
                .scopeId(running)
                .phase("phase-5-execute")
                .state("execute.work")
                .callStack(List.of())
                .policyCounters(Map.of())
                .waiverRequests(List.of())
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .createdAt(at)
                .phaseEnteredAt(at)
                .updatedAt(at)
                .retained(Map.of())
                .build();
        var file = new WorkflowStatusStore(store.planScope(running)).store();
        Files.createDirectories(file.getParent());
        Files.write(file, WorkflowStatusCodec.write(status));

        assertEquals(new Outcome.Done("no ended plan under plans/"), step().run(projectId),
                "a running plan must not be archived");
    }

    @Test
    @DisplayName("a caller that leaves the step out gets the seam of that name, the factory staying source-compatible")
    void shouldDefaultToTheSeam() {
        var withoutArchive = RecoveryStepFixtures.completeSteps().stream()
                .filter(step -> step.name() != RecoveryStep.Name.PLAN_ARCHIVE).toList();

        var recovery = new ProjectRecovery(() -> List.of(projectId), withoutArchive, Runnable::run);

        var outcome = recovery.awaitRecovered(projectId);

        var steps = assertInstanceOf(ProjectRecovery.Result.Recovered.class, outcome,
                "the recovery must finish").outcome().steps();
        var archive = steps.stream().filter(step -> step.name() == RecoveryStep.Name.PLAN_ARCHIVE).findFirst()
                .orElseThrow();
        assertEquals(new Outcome.Done(RecoveryStep.NOT_IMPLEMENTED), archive.outcome(),
                "the omitted step must be the seam that does nothing");
    }
}
