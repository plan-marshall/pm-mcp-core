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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.IntStream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.id.CommandId;
import de.planmarshall.core.id.CorrelationId;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.queue.QueueTaskRecord.Attempt;
import de.planmarshall.core.queue.QueueTaskRecord.AttemptEnd;
import de.planmarshall.core.queue.QueueTaskRecord.Kind;
import de.planmarshall.core.queue.QueueTaskRecord.LostReason;
import de.planmarshall.core.queue.QueueTaskRecord.Outcome;
import de.planmarshall.core.queue.QueueTaskRecord.Status;
import de.planmarshall.core.queue.QueueTaskRecord.TaskClass;
import de.planmarshall.core.store.CiWaitRecord;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.ReplanRecord.DecidedBy;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.ast.CallValue;
import de.planmarshall.workflow.engine.CompositionEvent;
import de.planmarshall.workflow.engine.InstancePosition;
import de.planmarshall.workflow.plan.PlanCounters.Counter;
import de.planmarshall.workflow.task.WaitRequest;

/**
 * The plan's counters with their caps and the progress of running work (Runtime &amp; Interaction Model § Local API,
 * State Catalogue § Running Work, Timeouts &amp; Budgets § CI Wait).
 */
@EnableGeneratorController
@DisplayName("Plan counters and job progress")
class PlanCountersTest {

    private static final Instant T0 = Instant.parse("2026-10-29T08:00:00Z");
    private static final String PLAN_ID = PlanFixtures.PLAN_ID;
    private static final String DIGEST = "0123456789abcdef".repeat(4);
    private static final String GENERATION = "l-0000000000000001";
    private static final String TASK_ID = "qt-0000000000000001";

    private static PlanInstance outline() {
        var start = PlanFixtures.perLaneComposer().compose(PlanFixtures.perLaneRequest(CompositionEvent.START,
                PlanFixtures.facts().lane(PlanInstanceHeader.Lane.DEEP).build(), null,
                InstancePosition.at("init.ready")));
        var first = ((CompositionResult.Composed) start).instance();
        var outline = PlanFixtures.perLaneComposer().compose(PlanFixtures.perLaneRequest(CompositionEvent.OUTLINE,
                PlanFixtures.facts().lane(PlanInstanceHeader.Lane.DEEP).build(), first,
                InstancePosition.at("outline.deep")));
        return ((CompositionResult.Composed) outline).instance();
    }

    private static PlanInstance withPolicyCall(PlanInstance instance, String unit, int retryBudget, int fixBudget) {
        return withPolicyCalls(instance, List.of(policyCall("finalize.remediate", unit, retryBudget, fixBudget)));
    }

    private static PolicyCall policyCall(String callSite, String unit, int retryBudget, int fixBudget) {
        return PolicyCall.builder()
                .callSite(callSite)
                .unit(unit)
                .args(new TreeMap<>(Map.of(
                        "retry_budget", BoundArgument.fromTemplate(new CallValue.IntValue(retryBudget), "unit.pmwf"),
                        "fix_budget", BoundArgument.fromTemplate(new CallValue.IntValue(fixBudget), "unit.pmwf"))))
                .build();
    }

    private static PlanInstance withPolicyCalls(PlanInstance instance, List<PolicyCall> calls) {
        var h = instance.header();
        var header = PlanInstanceHeader.builder()
                .planId(h.planId())
                .version(h.version())
                .event(h.event())
                .composedAt(h.composedAt())
                .inputs(h.inputs())
                .lane(h.lane())
                .posture(h.posture())
                .steps(h.steps())
                .pruned(h.pruned())
                .policyCalls(calls)
                .waivedGates(h.waivedGates())
                .build();
        return new PlanInstance(instance.version(), header, instance.unit(), instance.text(), instance.units(),
                instance.verified());
    }

    private static QueueTaskRecord lostTask() {
        var attempt = new Attempt(1, GENERATION, GENERATION, DIGEST, T0.plusSeconds(1), null,
                T0.plusSeconds(2), AttemptEnd.WORKER_LOST, true);
        return QueueTaskRecord.builder()
                .queueTaskId(TASK_ID)
                .kind(Kind.WORK)
                .role("writer")
                .taskClass(TaskClass.WRITER)
                .scope(new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, PLAN_ID))
                .entity("envelope-1")
                .stateId("execute.task")
                .formDowngraded(false)
                .status(Status.CLOSED)
                .attempts(List.of(attempt))
                .signals(List.of())
                .consultations(List.of())
                .outcome(Outcome.LOST)
                .reason(LostReason.ATTEMPTS_SPENT)
                .createdAt(T0)
                .closedAt(T0.plusSeconds(3))
                .build();
    }

    private static WorkflowStatus status() {
        return WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN)
                .scopeId(PLAN_ID)
                .phase("phase-5-execute")
                .state("execute.task")
                .callStack(List.of())
                .instanceVersion(2)
                .retryCounters(RetryCounters.empty()
                        .attempt(RetryCounters.RetryRule.SYNC_FAILED, "s")
                        .attempt(RetryCounters.RetryRule.SYNC_FAILED, "s")
                        .attempt(RetryCounters.RetryRule.CONDITION_BUDGET, "c"))
                .policyCounters(Map.of(
                        "ci-failure", WorkflowStatus.PolicyCounter.builder().retryUsed(1).fixUsed(2).rounds(List.of())
                                .build(),
                        "analysis", WorkflowStatus.PolicyCounter.builder().retryUsed(0).fixUsed(0).rounds(List.of())
                                .build()))
                .outlineLoopBacks(1)
                .watchRestarts(2)
                .waiverRequests(List.of())
                .activeJobs(Map.of())
                .activeTasks(Map.of("envelope-1", new WorkflowStatus.TaskEntry(TASK_ID, "writer", "queued", null,
                        null)))
                .createdAt(T0)
                .phaseEnteredAt(T0)
                .updatedAt(T0)
                .retained(Map.of())
                .replans(List.of(
                        CoreGenerators.replanRecords().next(DecidedBy.TASK).toBuilder().replanId("RP-1").build(),
                        CoreGenerators.replanRecords().next(DecidedBy.FALLBACK).toBuilder().replanId("RP-2").build(),
                        CoreGenerators.replanRecords().next(DecidedBy.FALLBACK).toBuilder().replanId("RP-3")
                                .queueTaskId(TASK_ID).build(),
                        CoreGenerators.replanRecords().next(DecidedBy.OPERATOR).toBuilder().replanId("RP-4").build()))
                .build();
    }

    private static Counter counter(PlanCounters counters, String name) {
        return counters.counter(name).orElseThrow(() -> new AssertionError("missing counter " + name));
    }

    @Test
    @DisplayName("each counter of the closed list shows its value and its cap or its uncapped reason")
    void everyCounterWithCapOrUncappedReason() {
        var instance = withPolicyCall(outline(), "remediation.ci-failure", 4, 2);
        var counters = PlanCounters.of(instance, status(), List.of(lostTask()), 3);

        assertAll(
                () -> assertEquals(2L, counter(counters, "retry.sync_failed").value(),
                        "the retry counter shows its value"),
                () -> assertEquals(2L, counter(counters, "retry.sync_failed").cap(),
                        "the retry counter shows its compiled cap"),
                () -> assertNotNull(counter(counters, "retry.sync_failed").capSource(),
                        "the capped counter names its source"),
                () -> assertEquals(1L, counter(counters, "retry.condition_budget").value(),
                        "the condition budget counter shows its value"),
                () -> assertEquals(3L, counter(counters, "retry.condition_budget").cap(),
                        "the condition budget counter shows its compiled cap"),
                () -> assertEquals(1L, counter(counters, "policy.ci-failure.retry_used").value(),
                        "the policy retry counter shows its value"),
                () -> assertEquals(4L, counter(counters, "policy.ci-failure.retry_used").cap(),
                        "the policy retry cap comes from the instance call"),
                () -> assertEquals(2L, counter(counters, "policy.ci-failure.fix_used").value(),
                        "the policy fix counter shows its value"),
                () -> assertEquals(2L, counter(counters, "policy.ci-failure.fix_used").cap(),
                        "the policy fix cap comes from the instance call"),
                () -> assertNull(counter(counters, "policy.analysis.fix_used").cap(),
                        "a policy with no call has no cap in the store"),
                () -> assertNotNull(counter(counters, "policy.analysis.fix_used").uncappedReason(),
                        "a policy with no cap names its uncapped reason"),
                () -> assertEquals(2L, counter(counters, "watch_restarts").value(),
                        "the watch restarts show their value"),
                () -> assertEquals(2L, counter(counters, "watch_restarts").cap(),
                        "the watch restarts show the compiled cap"),
                () -> assertEquals(1L, counter(counters, "outline_loop_backs").value(),
                        "the outline loop-backs show their value"),
                () -> assertEquals(1L, counter(counters, "outline_loop_backs").cap(),
                        "the outline loop-backs show the compiled cap"),
                () -> assertEquals(1L, counter(counters, "re_offers." + TASK_ID).value(),
                        "the running task re-offers show their value"),
                () -> assertEquals(3L, counter(counters, "re_offers." + TASK_ID).cap(),
                        "the re-offers carry the fixed cap of every task"),
                () -> assertNotNull(counter(counters, "re_offers." + TASK_ID).capSource(),
                        "the capped re-offers name their source"),
                () -> assertNull(counter(counters, "re_offers." + TASK_ID).uncappedReason(),
                        "the re-offers name no reason for a missing cap"),
                () -> assertEquals(2L, counter(counters, "replan_budget").value(),
                        "the re-planning budget counts its charged records"),
                () -> assertEquals(3L, counter(counters, "replan_budget").cap(),
                        "the re-planning budget shows the declaration value"));
    }

    @Test
    @DisplayName("the compiled re-offer budget is the value Timeouts 04 fixes for every task")
    void reOfferBudgetIsTheValueOfTheSpecification() throws Exception {
        // the row "Re-offer budget" of the specification is the contract: "`3` re-offers per task", "fixed"
        var lines = Files.readAllLines(Path.of("../doc/specification/timeouts/04-supervision-and-remediation.adoc"),
                StandardCharsets.UTF_8);
        var anchor = IntStream.range(0, lines.size())
                .filter(index -> lines.get(index).contains("[[task-reoffer-budget]]")).findFirst().orElseThrow();
        var value = Pattern.compile("^\\|`(\\d+)` re-offers per task").matcher(lines.get(anchor + 1));

        assertAll(
                () -> assertTrue(value.find(), "the specification states the re-offers per task"),
                () -> assertEquals(Integer.toString(WaitRequest.RE_OFFER_BUDGET), value.group(1),
                        "the constant is the value of the specification"),
                () -> assertEquals("|fixed", lines.get(anchor + 2), "the specification makes the budget fixed"));
    }

    @Test
    @DisplayName("a policy cap with differing call bindings reports the active call's binding or stays uncapped")
    void conflictingPolicyBindingsUseActiveCall() {
        var instance = withPolicyCalls(outline(), List.of(
                policyCall("finalize.remediate", "remediation.ci-failure", 4, 2),
                policyCall("phase.remediate", "remediation.ci-failure", 6, 5)));
        var frame = WorkflowStatus.CallFrame.builder()
                .callerWorkflowId("plan")
                .callerStateId("phase.remediate")
                .subworkflowId("remediation.ci-failure")
                .entry("begin")
                .boundArgs(Map.of())
                .argSources(Map.of())
                .commandId(new CommandId("cmd-0000000000000001"))
                .correlationId(new CorrelationId("cor-0000000000000001"))
                .pushedAt(T0)
                .build();
        var inner = WorkflowStatus.CallFrame.builder()
                .callerWorkflowId("remediation.ci-failure")
                .callerStateId("remediate.commit")
                .subworkflowId("git.commit_and_push")
                .entry("start")
                .boundArgs(Map.of())
                .argSources(Map.of())
                .commandId(new CommandId("cmd-0000000000000002"))
                .correlationId(new CorrelationId("cor-0000000000000002"))
                .pushedAt(T0)
                .build();
        var activeStatus = status().toBuilder().callStack(List.of(frame, inner)).build();

        var active = PlanCounters.of(instance, activeStatus, List.of(), null);
        var inactive = PlanCounters.of(instance, status(), List.of(), null);

        assertAll(
                () -> assertEquals(5L, counter(active, "policy.ci-failure.fix_used").cap(),
                        "the active call's fix budget is the reported cap"),
                () -> assertEquals(6L, counter(active, "policy.ci-failure.retry_used").cap(),
                        "the active call's retry budget is the reported cap"),
                () -> assertNull(counter(inactive, "policy.ci-failure.fix_used").cap(),
                        "conflicting bindings with no active call report no cap"),
                () -> assertNotNull(counter(inactive, "policy.ci-failure.fix_used").uncappedReason(),
                        "no active call leaves the cap uncapped"));
    }

    @Test
    @DisplayName("policy and active task counters keep a stable order regardless of map insertion order")
    void stableCounterOrder() {
        var instance = withPolicyCall(outline(), "remediation.ci-failure", 4, 2);
        var base = status();
        var policyA = new LinkedHashMap<String, WorkflowStatus.PolicyCounter>();
        policyA.put("ci-failure", base.policyCounters().get("ci-failure"));
        policyA.put("analysis", base.policyCounters().get("analysis"));
        var policyB = new LinkedHashMap<String, WorkflowStatus.PolicyCounter>();
        policyB.put("analysis", base.policyCounters().get("analysis"));
        policyB.put("ci-failure", base.policyCounters().get("ci-failure"));
        var secondTask = new WorkflowStatus.TaskEntry("qt-0000000000000002", "writer", "queued", null, null);
        var tasksA = new LinkedHashMap<String, WorkflowStatus.TaskEntry>();
        tasksA.put("z-entity", secondTask);
        tasksA.put("envelope-1", base.activeTasks().get("envelope-1"));
        var tasksB = new LinkedHashMap<String, WorkflowStatus.TaskEntry>();
        tasksB.put("envelope-1", base.activeTasks().get("envelope-1"));
        tasksB.put("z-entity", secondTask);
        var statusA = base.toBuilder().policyCounters(policyA).activeTasks(tasksA).build();
        var statusB = base.toBuilder().policyCounters(policyB).activeTasks(tasksB).build();

        var countersA = PlanCounters.of(instance, statusA, List.of(), null).counters();
        var countersB = PlanCounters.of(instance, statusB, List.of(), null).counters();

        assertEquals(countersA, countersB, "counters keep a stable order");
    }

    @Test
    @DisplayName("a counter whose cap is not supplied is reported uncapped and never as a zero cap")
    void missingCapIsUncapped() {
        var counters = PlanCounters.of(outline(), status(), List.of(lostTask()), null);
        var replan = counter(counters, "replan_budget");
        assertAll(
                () -> assertNull(replan.cap(), "an unsupplied re-planning budget has no cap"),
                () -> assertNotNull(replan.uncappedReason(), "an unsupplied cap names its reason"),
                () -> assertFalse(replan.uncappedReason().isBlank(), "the uncapped reason states why"));
    }

    private static JobRecord job(boolean ended) {
        var builder = JobRecord.builder()
                .jobId(new JobId("g-0000000000000001"))
                .execution(JobRecord.Execution.IN_PROCESS)
                .scope(new JobRecord.Scope(JobRecord.Scope.Type.PLAN, PLAN_ID))
                .budgetKey("git:commit")
                .budgetSeconds(60L)
                .budgetDerivation(new JobRecord.BudgetDerivation(JobRecord.BudgetDerivation.Kind.LEARNED, 1L))
                .confinement(JobRecord.Confinement.NOT_APPLICABLE)
                .createdAt(T0.plusSeconds(5))
                .egressHosts(List.of())
                .clampedValues(List.of());
        if (ended) {
            builder.status(JobRecord.Status.ENDED).fate(JobRecord.Fate.SUCCEEDED).endedAt(T0.plusSeconds(10))
                    .outcomeRow(13);
        } else {
            builder.status(JobRecord.Status.RUNNING);
        }
        return builder.build();
    }

    @Test
    @DisplayName("a running job shows elapsed against budget and an ended job its final elapsed time")
    void jobElapsedAgainstBudget() {
        var running = JobProgress.of(job(false), T0.plusSeconds(35));
        var ended = JobProgress.of(job(true), T0.plusSeconds(100));

        assertAll(
                () -> assertEquals(30_000L, running.elapsedMs(), "a running job measures to the read instant"),
                () -> assertEquals(60L, running.budgetSeconds(), "a running job carries its budget"),
                () -> assertEquals(60_000L, running.budgetMs(), "the budget is available in milliseconds"),
                () -> assertEquals(30_000L, running.remainingMs(), "the remaining budget is derived"),
                () -> assertFalse(running.finished(), "a running job is not finished"),
                () -> assertEquals(5_000L, ended.elapsedMs(), "an ended job carries its final elapsed time"),
                () -> assertTrue(ended.finished(), "an ended job is finished"),
                () -> assertEquals(T0.plusSeconds(10), ended.endedAt(), "an ended job carries its end instant"));
    }

    @Test
    @DisplayName("an open CI wait shows elapsed against its expected duration")
    void openCiWaitElapsed() {
        var ciWait = CiWaitRecord.builder()
                .expectedDuration(Duration.ofSeconds(120))
                .since(T0)
                .lastObservedChange(T0)
                .observedAt(T0)
                .build();
        var overdue = JobProgress.ciWait("finalize.ci-wait", ciWait, T0.plusSeconds(130));
        var within = JobProgress.ciWait("finalize.ci-wait", ciWait, T0.plusSeconds(60));

        assertAll(
                () -> assertEquals(130_000L, overdue.elapsedMs(), "the open CI wait carries its elapsed time"),
                () -> assertEquals(120_000L, overdue.expectedMs(), "the expected duration is carried"),
                () -> assertTrue(overdue.overdue(), "an elapsed time past the expected duration is overdue"),
                () -> assertEquals("finalize.ci-wait", overdue.stateId(), "the CI wait names its state"),
                () -> assertFalse(within.overdue(), "an elapsed time within the expected duration is not overdue"));
    }
}
