/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.id.CommandId;
import de.planmarshall.core.id.CorrelationId;
import de.planmarshall.core.store.WorkflowStatus.BoundArg;
import de.planmarshall.core.store.WorkflowStatus.CallFrame;
import de.planmarshall.core.store.WorkflowStatus.Integrity;
import de.planmarshall.core.store.WorkflowStatus.JobEntry;
import de.planmarshall.core.store.WorkflowStatus.PendingCondition;
import de.planmarshall.core.store.WorkflowStatus.PolicyCounter;
import de.planmarshall.core.store.WorkflowStatus.TaskEntry;

@DisplayName("Workflow status builder contract")
class WorkflowStatusBuilderContractTest {

    private static final String SHA_256 =
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
    private static final Instant AT = Instant.parse("2026-10-22T10:00:00Z");

    @Test
    @DisplayName("the builder builds the constructor's workflow status")
    void builderBuildsWorkflowStatus() {
        var canonical = new WorkflowStatus(JournalScopeType.PLAN, "plan-core", "A status title", "phase-5-execute",
                "execute.step", List.of(), 3, 0, 0, 0, Map.of(), List.of(), RetryCounters.empty(), null, null, Map.of(),
                Map.of(), Map.of(), null, Map.of(), null, null, null, AT, AT, null, AT, Map.of(),
                IdentifierCounters.empty(), List.of(), Map.of(), 0, null, List.of(), List.of(), List.of(), null, false,
                null, null, false);

        var built = WorkflowStatus.builder().scopeType(canonical.scopeType()).scopeId(canonical.scopeId())
                .title(canonical.title())
                .phase(canonical.phase()).state(canonical.state()).callStack(canonical.callStack())
                .instanceVersion(canonical.instanceVersion())
                .loopBackIteration(canonical.loopBackIteration())
                .outlineLoopBacks(canonical.outlineLoopBacks())
                .outlineReviewRevisions(canonical.outlineReviewRevisions())
                .policyCounters(canonical.policyCounters())
                .waiverRequests(canonical.waiverRequests()).retryCounters(canonical.retryCounters())
                .commitAttemptCaps(canonical.commitAttemptCaps())
                .activeJob(canonical.activeJob()).activeJobs(canonical.activeJobs())
                .activeTasks(canonical.activeTasks()).ciWaits(canonical.ciWaits())
                .pendingCondition(canonical.pendingCondition())
                .slots(canonical.slots())
                .outcome(canonical.outcome())
                .terminalReason(canonical.terminalReason()).setupAspect(canonical.setupAspect())
                .createdAt(canonical.createdAt()).phaseEnteredAt(canonical.phaseEnteredAt())
                .pause(canonical.pause())
                .updatedAt(canonical.updatedAt()).retained(canonical.retained())
                .counters(canonical.counters()).amendments(canonical.amendments()).steps(canonical.steps())
                .watchRestarts(canonical.watchRestarts()).replanPending(canonical.replanPending())
                .replans(canonical.replans()).followUps(canonical.followUps()).gaps(canonical.gaps())
                .queuedRevision(canonical.queuedRevision()).outlineGatePassed(canonical.outlineGatePassed())
                .worktreePath(canonical.worktreePath()).remediationCause(canonical.remediationCause())
                .postRunOnly(canonical.postRunOnly()).build();

        var fromConstructor = assertThrows(NullPointerException.class,
                () -> new WorkflowStatus(null, canonical.scopeId(), canonical.title(), canonical.phase(),
                        canonical.state(),
                        canonical.callStack(), canonical.instanceVersion(), canonical.loopBackIteration(),
                        canonical.outlineLoopBacks(), canonical.outlineReviewRevisions(), canonical.policyCounters(),
                        canonical.waiverRequests(), canonical.retryCounters(), canonical.commitAttemptCaps(),
                        canonical.activeJob(),
                        canonical.activeJobs(), canonical.activeTasks(), canonical.ciWaits(),
                        canonical.pendingCondition(),
                        canonical.slots(), canonical.outcome(), canonical.terminalReason(), canonical.setupAspect(),
                        canonical.createdAt(),
                        canonical.phaseEnteredAt(), canonical.pause(), canonical.updatedAt(), canonical.retained(),
                        canonical.counters(), canonical.amendments(), canonical.steps(), canonical.watchRestarts(),
                        canonical.replanPending(), canonical.replans(), canonical.followUps(), canonical.gaps(),
                        canonical.queuedRevision(), canonical.outlineGatePassed(), canonical.worktreePath(),
                        canonical.remediationCause(), canonical.postRunOnly()),
                "the constructor refuses an absent scope type");
        var incomplete = WorkflowStatus.builder().scopeId(canonical.scopeId()).phase(canonical.phase())
                .state(canonical.state()).callStack(canonical.callStack())
                .loopBackIteration(canonical.loopBackIteration())
                .outlineLoopBacks(canonical.outlineLoopBacks())
                .outlineReviewRevisions(canonical.outlineReviewRevisions())
                .policyCounters(canonical.policyCounters())
                .waiverRequests(canonical.waiverRequests())
                .retryCounters(canonical.retryCounters()).activeJob(canonical.activeJob())
                .activeJobs(canonical.activeJobs()).activeTasks(canonical.activeTasks())
                .pendingCondition(canonical.pendingCondition()).slots(canonical.slots())
                .createdAt(canonical.createdAt()).phaseEnteredAt(canonical.phaseEnteredAt())
                .updatedAt(canonical.updatedAt())
                .retained(canonical.retained());
        var fromBuilder = assertThrows(NullPointerException.class, incomplete::build,
                "the builder refuses an absent scope type");

        assertAll(
                () -> assertEquals(canonical, built, "the builder builds the constructor's value"),
                () -> assertEquals(fromConstructor.getMessage(), fromBuilder.getMessage(),
                        "both refuse an absent scope type alike"));
    }

    @Test
    @DisplayName("the builder builds the constructor's call frame")
    void builderBuildsCallFrame() {
        var canonical = new CallFrame("finalize", "finalize.settle", "git.commit_and_push", "commit",
                Map.<String, BoundArg>of("message_mode", new BoundArg.StringArg("step_or_fallback")), Map.of(),
                CommandId.random(), CorrelationId.random(), AT);

        var built = CallFrame.builder().callerWorkflowId(canonical.callerWorkflowId())
                .callerStateId(canonical.callerStateId()).subworkflowId(canonical.subworkflowId())
                .entry(canonical.entry()).boundArgs(canonical.boundArgs())
                .argSources(canonical.argSources()).commandId(canonical.commandId())
                .correlationId(canonical.correlationId()).pushedAt(canonical.pushedAt())
                .build();

        var fromConstructor = assertThrows(NullPointerException.class,
                () -> new CallFrame(null, canonical.callerStateId(), canonical.subworkflowId(),
                        canonical.entry(), canonical.boundArgs(), canonical.argSources(),
                        canonical.commandId(), canonical.correlationId(), canonical.pushedAt()),
                "the constructor refuses an absent caller workflow");
        var incomplete = CallFrame.builder().callerStateId(canonical.callerStateId())
                .subworkflowId(canonical.subworkflowId()).entry(canonical.entry())
                .boundArgs(canonical.boundArgs()).argSources(canonical.argSources())
                .commandId(canonical.commandId()).correlationId(canonical.correlationId())
                .pushedAt(canonical.pushedAt());
        var fromBuilder = assertThrows(NullPointerException.class, incomplete::build,
                "the builder refuses an absent caller workflow");

        assertAll(
                () -> assertEquals(canonical, built, "the builder builds the constructor's value"),
                () -> assertEquals(fromConstructor.getMessage(), fromBuilder.getMessage(),
                        "both refuse an absent workflow alike"));
    }

    @Test
    @DisplayName("the builder builds the constructor's job entry")
    void builderBuildsJobEntry() {
        var canonical = new JobEntry("g-0123456789abcdef", "git", "running", AT);

        var built = JobEntry.builder().jobId(canonical.jobId()).kind(canonical.kind())
                .status(canonical.status()).startedAt(canonical.startedAt()).build();

        var fromConstructor = assertThrows(NullPointerException.class,
                () -> new JobEntry(null, canonical.kind(), canonical.status(), canonical.startedAt()),
                "the constructor refuses an absent job id");
        var incomplete = JobEntry.builder().kind(canonical.kind()).status(canonical.status())
                .startedAt(canonical.startedAt());
        var fromBuilder = assertThrows(NullPointerException.class, incomplete::build,
                "the builder refuses an absent job id");

        assertAll(
                () -> assertEquals(canonical, built, "the builder builds the constructor's value"),
                () -> assertEquals(fromConstructor.getMessage(), fromBuilder.getMessage(),
                        "both refuse an absent job id alike"));
    }

    @Test
    @DisplayName("the builder builds the constructor's task entry")
    void builderBuildsTaskEntry() {
        var canonical = new TaskEntry("qt-0123456789abcdef", "implement", "queued", null, null);

        var built = TaskEntry.builder().queueTaskId(canonical.queueTaskId()).role(canonical.role())
                .state(canonical.state()).outcome(canonical.outcome()).reason(canonical.reason()).build();

        var fromConstructor = assertThrows(NullPointerException.class,
                () -> new TaskEntry(null, canonical.role(), canonical.state(), canonical.outcome(),
                        canonical.reason()),
                "the constructor refuses an absent queue task id");
        var incomplete = TaskEntry.builder().role(canonical.role()).state(canonical.state())
                .outcome(canonical.outcome()).reason(canonical.reason());
        var fromBuilder = assertThrows(NullPointerException.class, incomplete::build,
                "the builder refuses an absent queue task id");

        assertAll(
                () -> assertEquals(canonical, built, "the builder builds the constructor's value"),
                () -> assertEquals(fromConstructor.getMessage(), fromBuilder.getMessage(),
                        "both refuse an absent task id alike"));
    }

    @Test
    @DisplayName("the builder builds the constructor's pending condition")
    void builderBuildsPendingCondition() {
        var canonical = new PendingCondition("guard_indeterminate", 1, List.of(), "{}", AT);

        var built = PendingCondition.builder().kind(canonical.kind())
                .remedyAttempts(canonical.remedyAttempts()).integrities(canonical.integrities())
                .facts(canonical.facts()).raisedAt(canonical.raisedAt()).build();

        var fromConstructor = assertThrows(NullPointerException.class,
                () -> new PendingCondition(null, canonical.remedyAttempts(), canonical.integrities(),
                        canonical.facts(), canonical.raisedAt()),
                "the constructor refuses an absent condition kind");
        var incomplete = PendingCondition.builder().remedyAttempts(canonical.remedyAttempts())
                .integrities(canonical.integrities()).facts(canonical.facts())
                .raisedAt(canonical.raisedAt());
        var fromBuilder = assertThrows(NullPointerException.class, incomplete::build,
                "the builder refuses an absent condition kind");

        assertAll(
                () -> assertEquals(canonical, built, "the builder builds the constructor's value"),
                () -> assertEquals(fromConstructor.getMessage(), fromBuilder.getMessage(),
                        "both refuse an absent condition alike"));
    }

    @Test
    @DisplayName("the builder builds the constructor's integrity")
    void builderBuildsIntegrity() {
        var canonical = new Integrity("store_tampered", "mcp/status.json", SHA_256, null);

        var built = Integrity.builder().kind(canonical.kind()).store(canonical.store())
                .parts(canonical.parts())
                .recordedDigest(canonical.recordedDigest()).currentDigest(canonical.currentDigest()).build();

        var fromConstructor = assertThrows(NullPointerException.class,
                () -> new Integrity(null, canonical.store(), canonical.recordedDigest(),
                        canonical.currentDigest()),
                "the constructor refuses an absent integrity kind");
        var incomplete = Integrity.builder().store(canonical.store()).parts(canonical.parts())
                .recordedDigest(canonical.recordedDigest())
                .currentDigest(canonical.currentDigest());
        var fromBuilder = assertThrows(NullPointerException.class, incomplete::build,
                "the builder refuses an absent integrity kind");

        assertAll(
                () -> assertEquals(canonical, built, "the builder builds the constructor's value"),
                () -> assertEquals(fromConstructor.getMessage(), fromBuilder.getMessage(),
                        "both refuse an absent kind alike"));
    }

    @Test
    @DisplayName("a git metadata cause refuses file sizes and a file cause refuses parts")
    void integrityRefusesForeignFacts() {
        var gitWithSize = Integrity.builder()
                .kind("git_metadata_changed")
                .recordedSize(1L)
                .parts(List.of(new Integrity.GitPart("config", SHA_256, null, null)));

        var fileWithParts = Integrity.builder()
                .kind("store_tampered")
                .store("mcp/status.json")
                .recordedDigest(SHA_256)
                .parts(List.of(new Integrity.GitPart("config", SHA_256, null, null)));

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, gitWithSize::build,
                        "a git cause refuses a file size"),
                () -> assertThrows(IllegalArgumentException.class, fileWithParts::build,
                        "a file cause refuses parts"));
    }

    @Test
    @DisplayName("the builder builds the constructor's policy counter")
    void builderBuildsPolicyCounter() {
        var canonical = new PolicyCounter(1, 2, null, null, List.of());

        var built = PolicyCounter.builder().retryUsed(canonical.retryUsed()).fixUsed(canonical.fixUsed())
                .rounds(canonical.rounds())
                .renewedFrom(canonical.renewedFrom()).lastRetry(canonical.lastRetry()).build();

        assertEquals(canonical, built, "the builder builds the constructor's value");
    }
}
