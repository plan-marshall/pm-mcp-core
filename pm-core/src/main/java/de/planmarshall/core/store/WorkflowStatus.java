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

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonToken;
import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.SequencedSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.id.CommandId;
import de.planmarshall.core.id.CorrelationId;
import de.planmarshall.core.id.RoleName;
import de.planmarshall.core.profile.JsonDocument;

/**
 * The status document {@code mcp/status.json} of one plan, epic, workspace or machine scope (PM-ARCH-6: the persisted
 * state machine position; PM-WF-16: the persisted call stack; PM-ARCH-4: every run state lives in the store).
 * <p>
 * The members the workflow engine owns are typed, and so are the scope members whose writers other plans own: the
 * position ({@code scope_type}, {@code scope_id}, {@code title},
 * {@code phase}, {@code state}, {@code call_stack}), the scope's creation and phase instants ({@code created_at},
 * {@code phase_entered_at}), the operator's pause ({@code pause}), the epic's end ({@code terminal_reason}), the
 * workspace's setup aspect
 * ({@code setup_aspect}), the loop-back accounting ({@code loop_back_iteration}, {@code outline_loop_backs},
 * {@code outline_review_revisions}, {@code policy_counters}), the waiver requests ({@code waiver_requests}), the retry
 * counts ({@code retry_counters}), the CI-wait records ({@code ci_waits}), the bindings of the current state
 * ({@code active_job}, {@code active_jobs}, {@code active_tasks}), the condition overlay ({@code pending_condition}),
 * the scope's identifier counters ({@code counters}, see {@link IdentifierCounters}), the intent amendments
 * ({@code amendments}, see {@link Amendment}) and {@code updated_at}. Every other member of the closed schema that the
 * codec carries is kept as the raw JSON text it was read with ({@link #retained()}) and written back unchanged, so the
 * engine never rewrites what another component owns; a later component types a member by moving it from the retained
 * set to the typed set, without a format change.
 * <p>
 * The record is immutable; the engine updates it through its {@code with…} copies. Its closed values (the phase, the
 * job kinds and states, the task states and outcomes, the condition kinds, the policy classes, the terminal reasons)
 * and the title's bounds and the setup aspect's grammar are checked when it is
 * built, so a copy with a value outside the schema cannot be written.
 *
 * @param scopeType          the type of the scope: plan, epic, workspace or machine
 * @param scopeId            the plan or epic id; {@code null} for the workspace and the machine scope
 * @param title              the plan's title — one line of at most 200 code points, refused when blank; {@code null} for
 *                           every other scope, as the schema's description declares, and refused there: an epic's
 *                           title is its header's
 * @param phase              the phase of the state
 * @param state              the fully qualified identifier of the current state
 * @param callStack          the active sub-workflow call frames, bottom to top, at most {@value #MAX_CALL_DEPTH}
 * @param instanceVersion    the plan instance version in force (PM-IMPL-5); plan scopes only, {@code null} before the
 *                           plan's creation transaction composed version 1 and for every non-plan scope
 * @param loopBackIteration  the loop-back iterations begun; never reset
 * @param outlineLoopBacks   the {@code loop_back_outline} transitions taken; plan scopes only, 0 otherwise
 * @param outlineReviewRevisions the {@code revise} answers of the outline review of a light plan, charged by
 *                           {@code outline.route-review}; plan scopes only, 0 otherwise, never reset
 * @param policyCounters     the consumed budgets per remediation policy class; plan scopes only, empty otherwise
 * @param waiverRequests     the waiver requests filed in the plan, in the order of the document, each request id once
 *                           and at most one pending; plan scopes only, empty otherwise and when none was filed
 * @param retryCounters      the attempts of the server-rule retries and the condition budgets outside a condition
 * @param commitAttemptCaps  the attempts of the two {@code git.commit-fix} caps; {@code null} before the first one
 * @param activeJob          the binding of the current job, composite job or task state; {@code null} when the
 *                           current state is none of them
 * @param activeJobs         the jobs of the current job state by name; empty when there is none
 * @param activeTasks        the queue tasks of the current task state by entity; empty when there is none
 * @param ciWaits            the CI-wait records by the wait's state id; empty when there is none
 * @param pendingCondition   the condition overlay of the current state; {@code null} when there is none
 * @param outcome            the plan's outcome, set exactly once the phase is {@code completed} or {@code aborted} and
 *                           naming that phase; {@code null} before, and for every scope that is not a plan
 * @param terminalReason     how an epic ended ({@code completed}, {@code cancelled} or {@code released});
 *                           {@code null} while it lives and for every scope that is not an epic
 * @param setupAspect        the setup aspect a workspace's setup run is limited to; {@code null} otherwise
 * @param createdAt          the instant the scope was created; written once and never again
 * @param phaseEnteredAt     the instant the scope entered its current phase value
 * @param pause              the operator's pause of the plan; {@code null} while it runs and for every scope that is
 *                           not a plan. The activity ({@link #activity()}) is derived from it, never stored
 * @param updatedAt          the instant of the last write
 * @param retained           every member the codec carries outside the typed set, by name, as raw JSON text in its read
 *                           order
 * @param counters           the scope's identifier counters; empty before the first allocation and when absent. A
 *                           {@code null} is read as no kind counted, as the other optional collections of the
 *                           status are, and is not refused
 * @param amendments         the append-only intent amendments of the scope; empty when none was recorded. A
 *                           {@code null} is read as none and is not refused
 * @param steps              the typed step records by step id; empty when none was recorded
 * @param watchRestarts      explicit restarts of the current wait-region firing, at least 0
 * @param replanPending      the re-planning trigger a checkpoint raised and the re-planning unit has not yet judged
 *                           (PM-WF-17); plan scopes only, {@code null} otherwise
 * @param replans            the append-only re-planning records, each re-planning id once; plan scopes only, empty
 *                           otherwise and when the plan was never re-planned
 * @param followUps          the append-only follow-up plans the re-plannings recorded, each follow-up id once; plan
 *                           scopes only, empty otherwise
 * @param gaps               the append-only gap records: why the plan did not deliver all of its outline or did not end
 *                           merged; plan scopes only, empty otherwise and when none was recorded
 * @param queuedRevision     the revision the operator accepted in a chat that waits for the plan's next task
 *                           boundary (PM-WF-24); plan scopes only, {@code null} while none waits
 * @param outlineGatePassed  whether {@code outline.gate} has passed for the plan; {@code false} for every scope
 *                           that is not a plan, whatever is handed in. The record sets
 *                           it itself whenever it is built in a place only a passed gate reaches
 *                           ({@link #reachedBehindOutlineGate()}), and it is never taken back, so a plan that a
 *                           {@code revise} of the outline review returned to its authoring state still says so.
 *                           The codec writes the member only for such a returned plan, where no other member says it
 * @param worktreePath       the canonical absolute path of the plan's worktree root, set in the transaction that
 *                           records the worktree's creation and {@code null} again in the one that records its
 *                           removal; plan scopes only, {@code null} otherwise and while the plan has no worktree
 * @param remediationCause   the cause of the last remediation entered that no router has routed yet; plan scopes only,
 *                           {@code null} otherwise and once a router of Phase 5 cleared it
 * @param postRunOnly        whether the plan left its run for the post-run band without landing: it took the exit
 *                           to {@code finalize.hand-back}, or a post-run-only instance version took force (the events
 *                           {@code fallback} and {@code empty_harvest}). The engine sets it in that transaction and
 *                           never takes it back, so the status alone tells in every later state that the plan was
 *                           handed back or returned (PM-WF-24); {@code false} for every scope that is not a plan,
 *                           whatever is handed in. The codec writes the member only where it is {@code true}
 * @since 0.1
 */
@With
@Builder(toBuilder = true)
public record WorkflowStatus(
JournalScopeType scopeType,
@Nullable String scopeId,
@Nullable String title,
String phase,
String state,
List<CallFrame> callStack,
@Nullable Integer instanceVersion,
long loopBackIteration,
long outlineLoopBacks,
long outlineReviewRevisions,
Map<String, PolicyCounter> policyCounters,
List<WaiverRequest> waiverRequests,
RetryCounters retryCounters,
@Nullable CommitAttemptCaps commitAttemptCaps,
@Nullable ActiveJob activeJob,
Map<String, JobEntry> activeJobs,
Map<String, TaskEntry> activeTasks,
Map<String, CiWaitRecord> ciWaits,
@Nullable PendingCondition pendingCondition,
Map<String, Slot> slots,
@Nullable PlanOutcome outcome,
@Nullable String terminalReason,
@Nullable String setupAspect,
Instant createdAt,
Instant phaseEnteredAt,
@Nullable PlanPauseRecord pause,
Instant updatedAt,
Map<String, String> retained,
IdentifierCounters counters,
List<Amendment> amendments,
Map<String, StepRecord> steps,
long watchRestarts,
@Nullable ReplanTrigger replanPending,
List<ReplanRecord> replans,
List<FollowUpRecord> followUps,
List<GapRecord> gaps,
@Nullable QueuedRevision queuedRevision,
boolean outlineGatePassed,
@Nullable String worktreePath,
@Nullable RemediationCause remediationCause,
boolean postRunOnly) {

    /** The phases of a plan whose outline gate has not passed yet, unless another member says otherwise. */
    private static final Set<String> PHASES_UP_TO_THE_OUTLINE_GATE = Set.of("phase-1-init", "phase-2-refine",
            "phase-3-outline");

    /** The states of the outline phase that only a passed outline gate reaches: its review and the review's router. */
    private static final Set<String> STATES_BEHIND_THE_OUTLINE_GATE = Set.of("outline.review",
            "outline.route-review");

    /** The deepest call stack the schema admits. */
    public static final int MAX_CALL_DEPTH = 5;

    /** The null-check message shared by the value components of this store. */
    private static final String VALUE_NAME = "value";

    /** The terminal phase and reason of a plan that completed, the one name three closed sets share. */
    private static final String COMPLETED = "completed";

    /** The phases of the schema. */
    public static final Set<String> PHASES = Set.of("phase-1-init", "phase-2-refine", "phase-3-outline",
            "phase-4-plan", "phase-5-execute", "phase-sanity-check", "phase-6-finalize", COMPLETED, "aborted",
            "epic", "workspace", "machine");

    /** The remediation policy classes that key {@code policy_counters}. */
    public static final Set<String> POLICY_CLASSES = Set.of("ci-failure", "review-findings", "build-failure",
            "merge-conflict", "qgate-findings", "analysis");

    /** The reasons an epic's end records in {@code terminal_reason}. */
    public static final Set<String> TERMINAL_REASONS = Set.of(COMPLETED, "cancelled", "released");

    /** The phase values of a plan that ended; a plan in one of them has no activity. */
    public static final Set<String> TERMINAL_PHASES = Set.of(COMPLETED, "aborted");

    /**
     * The activity of a plan (Runtime Lifecycle § Pausing and Starting a Plan): running, pausing (running until its
     * point) or paused. Derived on read from {@link WorkflowStatus#pause()} and the phase, never stored; a terminal
     * plan has none of the three.
     *
     * @since 0.1
     */
    public enum Activity {

        /** The plan runs. */
        RUNNING("running"),

        /** The plan runs until the point its pause names. */
        PAUSING("pausing"),

        /** The plan holds at its point. */
        PAUSED("paused");

        private final String wireName;

        Activity(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the activity in the protocol */
        public String wireName() {
            return wireName;
        }
    }

    /** The longest title the schema admits. */
    static final int MAX_TITLE_LENGTH = 200;

    /** The grammar the schema admits for {@code setup_aspect}. */
    static final Pattern SETUP_ASPECT = Pattern.compile("^[a-z][a-z0-9_]*$");

    private static final Pattern SCOPE_ID = Pattern.compile("^[a-z0-9][a-z0-9-]{1,62}[a-z0-9]$");
    private static final Pattern SCOPE_JOB_ID = Pattern.compile("^[bcgpv]-[0-9a-f]{16}$");
    private static final Pattern BOUND_JOB_ID = Pattern
            .compile("^(?:[bcgpv]-[0-9a-f]{16}|[a-z][a-z0-9_-]{0,31}+(?:\\.[a-z][a-z0-9_-]{0,31}+)*+)$");
    private static final Pattern QUEUE_TASK_ID = Pattern.compile("^qt-[0-9a-f]{16}$");
    private static final Pattern REPLAN_ID = Pattern.compile("^RP-\\d+$");
    private static final Pattern FINGERPRINT = Pattern.compile("^[0-9a-f]{64}$");
    private static final String STATUS_SCHEMA = "de/planmarshall/core/store/status.schema.json";
    private static final Set<String> JOB_KINDS = jobKindsFromSchema();
    private static final Set<String> JOB_STATUSES = Set.of("queued", "running", "succeeded", "failed",
            "failed_unparsed", "refused", "cancelled", "timed_out", "killed", "indeterminate");
    private static final Set<String> TASK_STATES = Set.of("queued", "leased", "ended");
    private static final Set<String> TASK_OUTCOMES = Set.of("submitted", "asked", "infeasible", "lost");
    private static final Set<String> TASK_REASONS = Set.of("attempts_spent", "role_undefined", "class_mismatch",
            "role_unqualified", "role_unavailable", "deadline_expired", "withdrawn");
    /** The condition kind of an integrity breach, the one hold whose end is the abort; shared with {@link PlanOutcome}. */
    static final String INTEGRITY_BREACH = "integrity_breach";
    private static final String FOOTPRINT_VIOLATION = "footprint_violation";
    private static final String PRECONDITION_UNMET = "precondition_unmet";
    /** The kinds of a footprint violation only the operator ends. */
    private static final Set<String> OPERATOR_FOOTPRINTS = Set.of("protected_path", "baseline_dirty");
    private static final JsonFactory JSON = new JsonFactory();
    private static final String MAIN_SHA = "main_sha";
    private static final String BRANCH_PUSHED_AT = "branch_pushed_at";
    private static final String FACTS_MEMBER = "facts";
    private static final Pattern BASE_COMMIT = Pattern.compile("^[0-9a-f]{40}$");
    private static final Set<String> CONDITION_KINDS = Set.of(INTEGRITY_BREACH, FOOTPRINT_VIOLATION,
            "job_incomplete", "config_drift", "guard_indeterminate", PRECONDITION_UNMET);
    private static final Set<String> RETRY_REASONS = Set.of("flaky", "infra", "timeout");

    private static Set<String> jobKindsFromSchema() {
        try (var stream = WorkflowStatus.class.getClassLoader().getResourceAsStream(STATUS_SCHEMA)) {
            if (stream == null) {
                throw new IllegalStateException("The status schema is absent: " + STATUS_SCHEMA);
            }
            var root = JsonDocument.parse(stream.readAllBytes(), STATUS_SCHEMA);
            return root.member("properties").flatMap(value -> value.member("active_jobs"))
                    .flatMap(value -> value.member("additionalProperties"))
                    .flatMap(value -> value.member("properties"))
                    .flatMap(value -> value.member("kind")).flatMap(value -> value.member("enum"))
                    .map(value -> value.elements().stream().map(node -> node.text().orElseThrow())
                            .collect(Collectors.toUnmodifiableSet()))
                    .orElseThrow(() -> new IllegalStateException(
                            "The status schema names no active_jobs kind enum"));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the status schema", e);
        }
    }

    /**
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if a value lies outside the schema: the lesson store as scope type, a scope id
     *                                  missing for a plan or epic or present for a scope that has none, a blank or too
     *                                  long title or one on a scope that is not a plan, a phase outside
     *                                  the schema, a blank state, more than {@value #MAX_CALL_DEPTH} frames, an instance
     *                                  version below 1 or outside a plan scope, a negative counter, loop-back accounting
     *                                  or waiver requests outside a plan scope, an unknown policy class, the same waiver
     *                                  request id twice, a second pending request, a terminal reason outside its closed
     *                                  values or on a scope that is not an epic, a setup aspect outside its grammar, or a
     *                                  binding of another state than the
     *                                  current one
     */
    public WorkflowStatus {
        Objects.requireNonNull(scopeType, "scopeType");
        requireScope(scopeType, scopeId);
        requireTitle(scopeType, title);
        requireOneOf(PHASES, phase, "phase");
        requireNonBlank(state, "state");
        callStack = List.copyOf(Objects.requireNonNull(callStack, "callStack"));
        requireCallDepth(callStack);
        if (instanceVersion != null) {
            requireInstanceVersion(scopeType, instanceVersion);
        }
        requireNotNegative(loopBackIteration, "loop_back_iteration");
        requireNotNegative(outlineLoopBacks, "outline_loop_backs");
        requireNotNegative(outlineReviewRevisions, "outline_review_revisions");
        policyCounters = orderedCopy(policyCounters, "policyCounters",
                (policyClass, counter) -> requireOneOf(POLICY_CLASSES, policyClass, "policy_counters key"));
        waiverRequests = List.copyOf(Objects.requireNonNull(waiverRequests, "waiverRequests"));
        requireOneRequestPerId(waiverRequests);
        requireOnePendingRequest(waiverRequests);
        requirePlanOnlyAccounting(scopeType, outlineLoopBacks, outlineReviewRevisions, policyCounters, waiverRequests);
        Objects.requireNonNull(retryCounters, "retryCounters");
        if (activeJob != null && !activeJob.stateId().equals(state)) {
            throw new IllegalArgumentException("'active_job' is bound to '%s', not to the current state '%s'"
                    .formatted(activeJob.stateId(), state));
        }
        activeJobs = orderedCopy(activeJobs, "activeJobs", (name, job) -> requireNonBlank(name, "active_jobs key"));
        activeTasks = orderedCopy(activeTasks, "activeTasks",
                (entity, task) -> requireNonBlank(entity, "active_tasks key"));
        ciWaits = ciWaits == null ? Map.of()
                : orderedCopy(ciWaits, "ciWaits", (stateId, wait) -> requireNonBlank(stateId, "ci_waits key"));
        slots = slots == null ? Map.of() : orderedCopy(slots, "slots", (key, slot) -> requireNonBlank(key, "slots key"));
        requirePlanOutcome(scopeType, phase, outcome);
        requireTerminalReason(scopeType, terminalReason);
        requirePlanOnlyPause(scopeType, pause);
        if (setupAspect != null) {
            requireMatch(SETUP_ASPECT, setupAspect, "setup_aspect");
        }
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(phaseEnteredAt, "phaseEnteredAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
        retained = orderedCopy(retained, "retained", (member, raw) -> requireNonBlank(raw, member));
        counters = counters == null ? IdentifierCounters.empty() : counters;
        amendments = amendments == null ? List.of() : List.copyOf(amendments);
        steps = steps == null ? Map.of()
                : orderedCopy(steps, "steps", (stepId, stepRecord) -> requireNonBlank(stepId, "steps key"));
        requireNotNegative(watchRestarts, "watch_restarts");
        replans = replans == null ? List.of() : List.copyOf(replans);
        followUps = followUps == null ? List.of() : List.copyOf(followUps);
        requireReplanning(scopeType, replanPending, replans, followUps);
        gaps = gaps == null ? List.of() : List.copyOf(gaps);
        if (scopeType != JournalScopeType.PLAN && !gaps.isEmpty()) {
            throw new IllegalArgumentException("'gaps' is a plan-scope member");
        }
        requirePlanOnlyQueue(scopeType, queuedRevision);
        requirePlanOnlyWorktree(scopeType, worktreePath, remediationCause);
        outlineGatePassed = latchedOutlineGate(scopeType, outlineGatePassed,
                behindOutlineGate(phase, state, callStack, outlineLoopBacks, outlineReviewRevisions));
        postRunOnly = planOnly(scopeType, postRunOnly);
    }

    /** A flag only a plan carries: it is dropped for every other scope. */
    private static boolean planOnly(JournalScopeType scopeType, boolean flag) {
        return scopeType == JournalScopeType.PLAN && flag;
    }

    private static void requirePlanOnlyWorktree(JournalScopeType scopeType, @Nullable String worktreePath,
            @Nullable RemediationCause remediationCause) {
        if (worktreePath != null) {
            requireNonBlank(worktreePath, "worktree_path");
        }
        if (scopeType != JournalScopeType.PLAN && worktreePath != null) {
            throw new IllegalArgumentException(
                    "'worktree_path' is kept for the plan scope only: " + scopeType.wireName());
        }
        if (scopeType != JournalScopeType.PLAN && remediationCause != null) {
            throw new IllegalArgumentException(
                    "'remediation_cause' is kept for the plan scope only: " + scopeType.wireName());
        }
    }

    private static void requirePlanOnlyQueue(JournalScopeType scopeType, @Nullable QueuedRevision queuedRevision) {
        if (scopeType != JournalScopeType.PLAN && queuedRevision != null) {
            throw new IllegalArgumentException(
                    "'queued_revision' is kept for the plan scope only: " + scopeType.wireName());
        }
    }

    /** The latch of the passed outline gate: a plan's value once set stays set, another scope has none. */
    private static boolean latchedOutlineGate(JournalScopeType scopeType, boolean passedBefore, boolean behindGate) {
        return scopeType == JournalScopeType.PLAN && (passedBefore || behindGate);
    }

    private static boolean behindOutlineGate(String phase, String state, List<CallFrame> callStack,
            long outlineLoopBacks, long outlineReviewRevisions) {
        return !PHASES_UP_TO_THE_OUTLINE_GATE.contains(phase) || outlineLoopBacks > 0 || outlineReviewRevisions > 0
                || STATES_BEHIND_THE_OUTLINE_GATE.contains(state)
                || callStack.stream().anyMatch(frame -> STATES_BEHIND_THE_OUTLINE_GATE.contains(frame.callerStateId()));
    }

    /**
     * Whether the plan stands in a place only a passed {@code outline.gate} reaches: a phase after
     * {@code phase-3-outline} (only the gate, or the approval of its review, leads into Phase 4), a taken
     * {@code loop_back_outline} (it left Phase 4), a charged revision of the outline review, or the outline review or
     * its router as the current state or as a calling state of the call stack. A status built in such a place carries
     * {@code outline_gate_passed}, and keeps it wherever the plan goes next.
     *
     * @return whether the place itself says that the gate has passed
     */
    public boolean reachedBehindOutlineGate() {
        return scopeType == JournalScopeType.PLAN
                && behindOutlineGate(phase, state, callStack, outlineLoopBacks, outlineReviewRevisions);
    }

    /** @return the revision that waits for the plan's next task boundary; empty when none is queued */
    public Optional<QueuedRevision> queued() {
        return Optional.ofNullable(queuedRevision);
    }

    /**
     * What the re-plannings of this plan did about its infeasible plan tasks (PM-WF-17): the task ids in the evidence
     * keys of the triggers {@code infeasible} whose re-planning took a revision ({@code reintegrate_in_plan},
     * {@code split_change}, {@code defer_to_follow_up_plan}). One that ended {@code done} or {@code reentered} did
     * something about every named task, or its guards had refused it. One that went back to the outline
     * ({@code reauthor}) leaves the answer to the task derivation, which owes each named task a successor. A wait for a
     * prerequisite answers nothing, whatever its exit, and neither does a re-planning that was handed back, stepped
     * out of or is still open.
     *
     * @return the answers of the records; {@link InfeasibleAnswers#settled} reads with the plan tasks and the outline
     *         which infeasible tasks are settled
     */
    public InfeasibleAnswers infeasibleAnswers() {
        var revised = new TreeSet<String>();
        var reauthored = new TreeSet<String>();
        for (var replan : replans) {
            var trigger = replan.judgedTrigger();
            if (trigger.isPresent() && trigger.get().kind() == ReplanTrigger.Kind.INFEASIBLE && revises(replan)) {
                var named = List.of(trigger.get().evidenceKey().split(","));
                if (reauthored(replan)) {
                    reauthored.addAll(named);
                } else if (wentOn(replan)) {
                    revised.addAll(named);
                }
            }
        }
        return new InfeasibleAnswers(revised, reauthored);
    }

    private static boolean revises(ReplanRecord replan) {
        return replan.action() == ReplanRecord.Action.REINTEGRATE_IN_PLAN
                || replan.action() == ReplanRecord.Action.SPLIT_CHANGE
                || replan.action() == ReplanRecord.Action.DEFER_TO_FOLLOW_UP_PLAN;
    }

    /** Whether the re-planning ended with the plan going on in its phase. */
    private static boolean wentOn(ReplanRecord replan) {
        return replan.exit().filter(exit -> exit == ReplanRecord.Outcome.DONE
                || exit == ReplanRecord.Outcome.REENTERED).isPresent();
    }

    private static boolean reauthored(ReplanRecord replan) {
        return replan.exit().filter(exit -> exit == ReplanRecord.Outcome.REAUTHOR).isPresent();
    }

    /**
     * Whether a re-planning judged the infeasible tasks of that evidence and its judgment stands (PM-WF-17), so no
     * checkpoint raises the trigger for them again. The judgment of a wait for a prerequisite that ended with the
     * plan going on ({@code done} or {@code reentered}) does not stand: the prerequisite has landed and the base is
     * integrated, the wait answered no task, and the trigger is judged once more, charged like any other. The judgment
     * of a re-entry at the outline ({@code reauthor}) does not stand either: the successors the derivation writes
     * settle its tasks, and a task that got none is judged again.
     *
     * @param evidenceKey an evidence key of the trigger {@code infeasible}
     * @return whether a record other than such a wait or such a re-entry carries the trigger {@code infeasible} with
     *         that key
     * @throws NullPointerException if the key is {@code null}
     */
    public boolean infeasibleJudged(String evidenceKey) {
        Objects.requireNonNull(evidenceKey, "evidenceKey");
        return replans.stream().anyMatch(replan -> replan.judged(ReplanTrigger.Kind.INFEASIBLE, evidenceKey)
                && !waitedOut(replan) && !reauthored(replan));
    }

    private static boolean waitedOut(ReplanRecord replan) {
        return replan.action() == ReplanRecord.Action.WAIT_FOR_PREREQUISITE && wentOn(replan);
    }

    /** @return the commit of the base the plan was made on, {@code main_sha}; empty before the base stamp */
    public Optional<String> mainSha() {
        return Optional.ofNullable(retained.get(MAIN_SHA)).flatMap(WorkflowStatus::text)
                .filter(BASE_COMMIT.asMatchPredicate());
    }

    /**
     * The last recorded push of the plan's branch, {@code branch_pushed_at}: read from the member, which stays the
     * writer's own.
     *
     * @return the push; empty before the first one, and where the member holds no push that can be read
     */
    public Optional<BranchPush> branchPushedAt() {
        return Optional.ofNullable(retained.get(BRANCH_PUSHED_AT)).flatMap(WorkflowStatus::push);
    }

    /**
     * @param head a commit of the plan's branch
     * @return when that commit was pushed; empty when the last recorded push is the one of another commit, or none can
     *         be read
     * @throws NullPointerException if the commit is {@code null}
     */
    public Optional<Instant> pushedAt(String head) {
        Objects.requireNonNull(head, "head");
        return branchPushedAt().filter(push -> push.headSha().equals(head)).map(BranchPush::at);
    }

    private static Optional<BranchPush> push(String member) {
        try (var parser = JSON.createParser(member)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                return Optional.empty();
            }
            @Nullable Instant at = null;
            @Nullable String headSha = null;
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var field = parser.currentName();
                parser.nextToken();
                switch (field) {
                    case "at" -> at = StrictJson.instant(parser, field);
                    case "head_sha" -> headSha = StrictJson.string(parser, field);
                    default -> parser.skipChildren();
                }
            }
            return at == null || headSha == null || !BASE_COMMIT.matcher(headSha).matches()
                    ? Optional.empty()
                    : Optional.of(new BranchPush(at, headSha));
        } catch (IOException | StrictJson.Malformed _) {
            return Optional.empty();
        }
    }

    /** @return the text of a member that is a JSON string */
    private static Optional<String> text(String member) {
        try (var parser = JSON.createParser(member)) {
            return parser.nextToken() == JsonToken.VALUE_STRING ? Optional.of(parser.getText()) : Optional.empty();
        } catch (IOException _) {
            return Optional.empty();
        }
    }

    /**
     * @param commit the commit of the base ref
     * @return this status with that {@code main_sha}
     * @throws IllegalArgumentException if the text is no commit
     */
    public WorkflowStatus withMainSha(String commit) {
        if (!BASE_COMMIT.matcher(Objects.requireNonNull(commit, "commit")).matches()) {
            throw new IllegalArgumentException("'main_sha' is a commit: " + commit);
        }
        var members = new LinkedHashMap<>(retained);
        members.put(MAIN_SHA, '"' + commit + '"');
        return toBuilder().retained(members).build();
    }

    /**
     * @param name the name of a fact that holds
     * @return this status with {@code true} for that name in {@code facts}, the other facts kept as they are
     */
    public WorkflowStatus withFact(String name) {
        Objects.requireNonNull(name, "name");
        var facts = new StringWriter();
        try (var parser = JSON.createParser(retained.getOrDefault(FACTS_MEMBER, "{}"));
             var generator = JSON.createGenerator(facts)) {
            generator.writeStartObject();
            parser.nextToken();
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var kept = parser.currentName();
                parser.nextToken();
                if (kept.equals(name)) {
                    parser.skipChildren();
                } else {
                    generator.writeFieldName(kept);
                    generator.copyCurrentStructure(parser);
                }
            }
            generator.writeBooleanField(name, true);
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("The facts of the status are no JSON object", e);
        }
        var members = new LinkedHashMap<>(retained);
        members.put(FACTS_MEMBER, facts.toString());
        return toBuilder().retained(members).build();
    }

    /**
     * Replaces the identifier counters. Written by hand in place of the generated method, because a counter is never
     * decremented or reset (PM-WF-19) and only here the previous counters are at hand.
     *
     * @param counters the new counters
     * @return the status with the counters
     * @throws IllegalArgumentException if a kind would count less than in this status, naming the kind
     */
    public WorkflowStatus withCounters(IdentifierCounters counters) {
        Objects.requireNonNull(counters, "counters");
        return toBuilder().counters(counters.requireNotBelow(this.counters)).build();
    }

    /** @return the trigger the re-planning unit has not yet judged; empty when none is pending */
    public Optional<ReplanTrigger> pendingReplan() {
        return Optional.ofNullable(replanPending);
    }

    /**
     * Whether a re-planning record of the plan already judged that situation, so no checkpoint raises it again
     * (PM-WF-17).
     *
     * @param kind        a trigger kind
     * @param evidenceKey an evidence key of that kind
     * @return whether a record carries a trigger of that kind and key
     * @throws NullPointerException if an argument is {@code null}
     */
    public boolean replanJudged(ReplanTrigger.Kind kind, String evidenceKey) {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(evidenceKey, "evidenceKey");
        return replans.stream().anyMatch(replan -> replan.judged(kind, evidenceKey));
    }

    /** @return the re-planning records charged against the re-planning budget of the plan */
    public long chargedReplans() {
        return replans.stream().filter(ReplanRecord::charged).count();
    }

    /**
     * @param replanId a re-planning id
     * @return the record of that re-planning; empty when the plan holds none
     * @throws NullPointerException if the id is {@code null}
     */
    public Optional<ReplanRecord> replan(String replanId) {
        Objects.requireNonNull(replanId, "replanId");
        return replans.stream().filter(replan -> replan.replanId().equals(replanId)).findFirst();
    }

    private static void requireReplanning(JournalScopeType scopeType, @Nullable ReplanTrigger replanPending,
            List<ReplanRecord> replans, List<FollowUpRecord> followUps) {
        if (scopeType != JournalScopeType.PLAN
                && (replanPending != null || !replans.isEmpty() || !followUps.isEmpty())) {
            throw new IllegalArgumentException(
                    "'replan_pending', 'replans' and 'follow_ups' are plan-scope members");
        }
        var replanIds = new HashSet<String>();
        for (var replan : replans) {
            if (!replanIds.add(replan.replanId())) {
                throw new IllegalArgumentException("'replans' holds '%s' twice".formatted(replan.replanId()));
            }
        }
        var followUpIds = new HashSet<String>();
        for (var followUp : followUps) {
            if (!followUpIds.add(followUp.followUpId())) {
                throw new IllegalArgumentException(
                        "'follow_ups' holds '%s' twice".formatted(followUp.followUpId()));
            }
        }
    }

    /** @return the binding of the current state to its job; empty when the current state is no job or task state */
    public Optional<ActiveJob> activeJobBinding() {
        return Optional.ofNullable(activeJob);
    }

    /** @return the condition overlay of the current state; empty when there is none */
    public Optional<PendingCondition> condition() {
        return Optional.ofNullable(pendingCondition);
    }

    /**
     * The CI-wait record of a wait state.
     *
     * @param stateId the state id the wait is keyed by
     * @return the record of that wait; empty when the scope holds none for that state
     * @throws NullPointerException if the state id is {@code null}
     */
    public Optional<CiWaitRecord> ciWait(String stateId) {
        Objects.requireNonNull(stateId, "stateId");
        return Optional.ofNullable(ciWaits.get(stateId));
    }

    /**
     * The activity of the plan, derived on read from the pause record and the phase — never stored (PM-WF-23).
     *
     * @return {@code RUNNING}, {@code PAUSING} or {@code PAUSED}; empty for a terminal plan and for every scope that
     *         is not a plan
     */
    public Optional<Activity> activity() {
        if (scopeType != JournalScopeType.PLAN || TERMINAL_PHASES.contains(phase)) {
            return Optional.empty();
        }
        if (pause == null) {
            return Optional.of(Activity.RUNNING);
        }
        return Optional.of(pause.reachedAt() == null ? Activity.PAUSING : Activity.PAUSED);
    }

    /** @return the operator's pause of the plan; empty while it runs and for every scope that is not a plan */
    public Optional<PlanPauseRecord> pauseRecord() {
        return Optional.ofNullable(pause);
    }

    /**
     * @return the plan instance version in force; empty before the creation transaction composed version 1, and for
     *         every non-plan scope
     */
    public Optional<Integer> instanceVersionInForce() {
        return Optional.ofNullable(instanceVersion);
    }

    /**
     * One active sub-workflow call frame.
     *
     * @param callerWorkflowId the workflow that called
     * @param callerStateId    the calling state, whose transition the return selects
     * @param subworkflowId    the called sub-workflow
     * @param entry            the entry of the called sub-workflow the call went through (PM-WF-16); for a phase
     *                         sub-workflow the point at which the phase is entered
     * @param boundArgs        the arguments bound at the push, by parameter name, in their order
     * @param pushedAt         the instant of the push
     * @since 0.1
     */
    @Builder
    public record CallFrame(String callerWorkflowId, String callerStateId, String subworkflowId,
    String entry, Map<String, BoundArg> boundArgs, Map<String, ArgSource> argSources,
    CommandId commandId, CorrelationId correlationId, Instant pushedAt) {

        /**
         * @throws NullPointerException     if a component, a parameter name or an argument is {@code null}
         * @throws IllegalArgumentException if an identifier or the entry is blank
         */
        public CallFrame {
            requireNonBlank(callerWorkflowId, "caller_workflow_id");
            requireNonBlank(callerStateId, "caller_state_id");
            requireNonBlank(subworkflowId, "subworkflow_id");
            requireNonBlank(entry, "entry");
            boundArgs = orderedCopy(boundArgs, "boundArgs", (name, arg) -> requireNonBlank(name, "bound_args key"));
            argSources = argSources == null ? Map.of()
                    : orderedCopy(argSources, "argSources", (name, source) -> requireNonBlank(name, "arg_sources key"));
            Objects.requireNonNull(commandId, "commandId");
            Objects.requireNonNull(correlationId, "correlationId");
            Objects.requireNonNull(pushedAt, "pushedAt");
        }

        /**
         * The provenance of one bound call argument.
         *
         * @param source    {@code literal}, {@code config}, {@code default}, {@code task_submit} or
         *                  {@code operator_answer}
         * @param sourceRef the reference of the source (a queue task id or an act id); {@code null} when the source
         *                  has none
         * @since 0.1
         */
        @Builder
        public record ArgSource(String source, @Nullable String sourceRef) {

            /** The provenance of a value written at the call site. */
            public static final String LITERAL = "literal";

            /** The provenance of the value of the input's {@code input_fallback} key. */
            public static final String CONFIG = "config";

            /** The provenance of an input's compiled default. */
            public static final String DEFAULT = "default";

            /** The provenance of a value a task submission filled a slot with. */
            public static final String TASK_SUBMIT = "task_submit";

            /** The provenance of a value the operator's answer filled a slot with. */
            public static final String OPERATOR_ANSWER = "operator_answer";

            /** The provenance values the schema admits. */
            public static final Set<String> SOURCES = Set.of(LITERAL, CONFIG, DEFAULT, TASK_SUBMIT, OPERATOR_ANSWER);

            /** @throws IllegalArgumentException if the source lies outside the schema */
            public ArgSource {
                requireOneOf(SOURCES, source, "arg_sources.source");
                if (sourceRef != null) {
                    requireNonBlank(sourceRef, "arg_sources.source_ref");
                }
            }
        }
    }

    /**
     * A slot filled at the scope level.
     *
     * @param value     the value of the slot
     * @param source    the provenance of the value
     * @param sourceRef the reference of the source; {@code null} when the source has none
     * @param filledAt  the instant the slot was filled
     * @since 0.1
     */
    @Builder
    public record Slot(String value, String source, @Nullable String sourceRef, Instant filledAt) {

        /** The provenances a slot can have: only a task submission or an operator answer fills one. */
        public static final Set<String> SOURCES = Set.of(CallFrame.ArgSource.TASK_SUBMIT,
                CallFrame.ArgSource.OPERATOR_ANSWER);

        /** @throws NullPointerException if a required component is {@code null} */
        public Slot {
            Objects.requireNonNull(value, VALUE_NAME);
            requireOneOf(SOURCES, source, "slots.source");
            if (sourceRef != null) {
                requireNonBlank(sourceRef, "slots.source_ref");
            }
            Objects.requireNonNull(filledAt, "filledAt");
        }
    }

    /**
     * A call argument bound at a push: a string, an integer, or a set of strings.
     *
     * @since 0.1
     */
    public sealed interface BoundArg permits BoundArg.StringArg, BoundArg.IntegerArg, BoundArg.StringSetArg {

        /**
         * A string argument.
         *
         * @param value the value
         * @since 0.1
         */
        record StringArg(String value) implements BoundArg {

            /** @throws NullPointerException if the value is {@code null} */
            public StringArg {
                Objects.requireNonNull(value, VALUE_NAME);
            }
        }

        /**
         * An integer argument.
         *
         * @param value the value
         * @since 0.1
         */
        record IntegerArg(long value) implements BoundArg {
        }

        /**
         * A set of strings, in the order it was bound.
         *
         * @param values the strings, each once
         * @since 0.1
         */
        record StringSetArg(SequencedSet<String> values) implements BoundArg {

            /**
             * @throws NullPointerException if the set or a string is {@code null}
             */
            public StringSetArg {
                Objects.requireNonNull(values, "values");
                var copy = new LinkedHashSet<String>();
                values.forEach(value -> copy.add(Objects.requireNonNull(value, VALUE_NAME)));
                values = Collections.unmodifiableSequencedSet(copy);
            }
        }
    }

    /**
     * The binding of a job, composite job or task state to its job: the {@code job_id} of a job state, the state's
     * own identifier for a composite job or task state.
     *
     * @param stateId the bound state, the current state
     * @param jobId   the bound job id or the state identifier
     * @since 0.1
     */
    public record ActiveJob(String stateId, String jobId) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the state is blank or the job id has neither shape
         */
        public ActiveJob {
            requireNonBlank(stateId, "state_id");
            requireMatch(BOUND_JOB_ID, jobId, "active_job.job_id");
        }
    }

    /**
     * A job of the current job state.
     *
     * @param jobId     the job, {@code ^[bcgpv]-[0-9a-f]{16}$}
     * @param kind      {@code build}, {@code git}, {@code ci}, {@code project_script} or {@code probe}
     * @param status    the job record's status while queued or running, else its fate
     * @param startedAt the instant the job was started
     * @since 0.1
     */
    @Builder
    public record JobEntry(String jobId, String kind, String status, Instant startedAt) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if a value lies outside the schema
         */
        public JobEntry {
            requireMatch(SCOPE_JOB_ID, jobId, "active_jobs.job_id");
            requireOneOf(JOB_KINDS, kind, "active_jobs.kind");
            requireOneOf(JOB_STATUSES, status, "active_jobs.status");
            Objects.requireNonNull(startedAt, "startedAt");
        }
    }

    /**
     * A queue task of the current task state.
     *
     * @param queueTaskId the queue task, {@code ^qt-[0-9a-f]{16}$}
     * @param role        the role of the task
     * @param state       {@code queued}, {@code leased} or {@code ended}
     * @param outcome     the closed task outcome; {@code null} until the task ended
     * @param reason      why a {@code lost} task ended without a result; {@code null} otherwise
     * @since 0.1
     */
    @Builder
    public record TaskEntry(String queueTaskId, String role, String state, @Nullable String outcome,
    @Nullable String reason) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if a value lies outside the schema
         */
        public TaskEntry {
            requireMatch(QUEUE_TASK_ID, queueTaskId, "active_tasks.queue_task_id");
            requireMatch(RoleName.PATTERN, role, "active_tasks.role");
            requireOneOf(TASK_STATES, state, "active_tasks.state");
            if (outcome != null) {
                requireOneOf(TASK_OUTCOMES, outcome, "active_tasks.outcome");
            }
            if (reason != null) {
                requireOneOf(TASK_REASONS, reason, "active_tasks.reason");
            }
        }
    }

    /**
     * The condition overlay of the current state; while it is set, state, phase and call stack are unchanged.
     *
     * @param kind           the condition kind
     * @param remedyAttempts the server retries of this condition instance
     * @param integrities    every integrity cause the breach carries; non-empty for {@code integrity_breach} and
     *                       empty for every other kind, with no cause (same kind and store) twice
     * @param facts          the facts of the condition, a JSON object as raw text, kept unchanged
     * @param raisedAt       the instant the condition was raised
     * @since 0.1
     */
    @Builder
    public record PendingCondition(String kind, long remedyAttempts, List<Integrity> integrities, String facts,
    Instant raisedAt) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the kind lies outside the schema, the attempts are negative, the
         *                                  integrity causes are missing for {@code integrity_breach} or present for
         *                                  another kind, a cause is held twice, or the facts are no JSON object
         */
        public PendingCondition {
            requireOneOf(CONDITION_KINDS, kind, "pending_condition.kind");
            requireNotNegative(remedyAttempts, "pending_condition.remedy_attempts");
            integrities = List.copyOf(Objects.requireNonNull(integrities, "integrities"));
            if (INTEGRITY_BREACH.equals(kind) != !integrities.isEmpty()) {
                throw new IllegalArgumentException(
                        "'pending_condition.integrity' is required for integrity_breach and only for it");
            }
            var seen = new HashSet<String>();
            for (var cause : integrities) {
                if (!seen.add(cause.kind() + "\0" + cause.store())) {
                    throw new IllegalArgumentException("'pending_condition.integrity' holds the cause '%s' of '%s'"
                            .formatted(cause.kind(), cause.store()) + " twice");
                }
            }
            Objects.requireNonNull(facts, FACTS_MEMBER);
            if (!facts.startsWith("{") || !facts.endsWith("}")) {
                throw new IllegalArgumentException("'pending_condition.facts' must be a JSON object: " + facts);
            }
            Objects.requireNonNull(raisedAt, "raisedAt");
        }

        /**
         * Says whether the condition is a hold of the kind {@code condition} (State Catalogue § Holds and Their Acts):
         * {@code precondition_unmet}, and a {@code footprint_violation} whose fact {@code kind} is
         * {@code protected_path} or {@code baseline_dirty}. Every other condition is remedied by the server, and a
         * breach is a hold of its own kind.
         *
         * @return whether only an act of the operator clears the condition
         */
        public boolean awaitsOperator() {
            return switch (kind) {
                case PRECONDITION_UNMET -> true;
                case FOOTPRINT_VIOLATION -> OPERATOR_FOOTPRINTS.contains(factKind());
                default -> false;
            };
        }

        /** @return the text member {@code kind} of the facts; empty when they have none or are no JSON */
        private String factKind() {
            try (var parser = JSON.createParser(facts)) {
                parser.nextToken();
                while (parser.nextToken() == JsonToken.FIELD_NAME) {
                    var name = parser.currentName();
                    var value = parser.nextToken();
                    if ("kind".equals(name)) {
                        return value == JsonToken.VALUE_STRING ? parser.getText() : "";
                    }
                    parser.skipChildren();
                }
                return "";
            } catch (IOException _) {
                return "";
            }
        }
    }

    /**
     * One cause of an {@code integrity_breach} condition (State Catalogue § {@code integrity_breach}): a tampered
     * store or enrolment file with its recorded and current size and digest, or the changed git metadata of the
     * project with the parts that differ. An act clears only its own cause.
     *
     * @param kind           {@code store_tampered}, {@code enrolment_tampered} or {@code git_metadata_changed}
     * @param store          the relative store path, or the enrolment file of the project; {@code null} for the git
     *                       metadata cause, which names its parts instead
     * @param recordedSize   the recorded size in bytes; {@code null} where none is known
     * @param currentSize    the current size in bytes; {@code null} when the file is missing or none is known
     * @param recordedDigest the recorded digest; {@code null} for the git metadata cause
     * @param currentDigest  the current digest; {@code null} when the file is missing, and for the git cause
     * @param parts          the changed git-metadata parts; empty except for the git metadata cause
     * @since 0.1
     */
    @Builder
    public record Integrity(String kind, @Nullable String store, @Nullable Long recordedSize,
    @Nullable Long currentSize, @Nullable String recordedDigest, @Nullable String currentDigest,
    List<GitPart> parts) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the kind lies outside the schema, a tampered cause names no store or
         *                                  no recorded digest, a git cause names no part, a store, a size or a digest,
         *                                  a size is negative, or parts ride on a cause that is no git cause
         */
        public Integrity {
            Objects.requireNonNull(kind, "integrity.kind");
            var parsed = IntegrityKind.of(kind).orElseThrow(() -> new IllegalArgumentException(
                    "'integrity.kind' has the undeclared value '%s'".formatted(kind)));
            parts = List.copyOf(Objects.requireNonNull(parts, "parts"));
            if (recordedSize != null && recordedSize < 0) {
                throw new IllegalArgumentException("'integrity.recorded_size' is not negative: " + recordedSize);
            }
            if (currentSize != null && currentSize < 0) {
                throw new IllegalArgumentException("'integrity.current_size' is not negative: " + currentSize);
            }
            if (parsed == IntegrityKind.GIT_METADATA_CHANGED) {
                if (store != null || recordedSize != null || currentSize != null || recordedDigest != null
                        || currentDigest != null) {
                    throw new IllegalArgumentException("'integrity.store', its sizes and digests are null for "
                            + "git_metadata_changed; its parts carry the digests");
                }
                if (parts.isEmpty()) {
                    throw new IllegalArgumentException("'integrity.parts' names the changed parts of "
                            + "git_metadata_changed");
                }
            } else {
                Objects.requireNonNull(store, "store");
                Objects.requireNonNull(recordedDigest, "recordedDigest");
                if (!parts.isEmpty()) {
                    throw new IllegalArgumentException("'integrity.parts' is empty for " + kind);
                }
            }
        }

        /**
         * A tampered file by its digests alone, without the sizes its evidence may not carry.
         *
         * @param kind           {@code store_tampered} or {@code enrolment_tampered}
         * @param store          the relative store path, or the enrolment file of the project
         * @param recordedDigest the recorded digest
         * @param currentDigest  the current digest; {@code null} when the file is missing
         */
        public Integrity(String kind, String store, String recordedDigest, @Nullable String currentDigest) {
            this(kind, store, null, null, recordedDigest, currentDigest, List.of());
        }

        /**
         * One changed part of the project's git metadata.
         *
         * @param path           the part, relative to the git directory or the worktree link that names it
         * @param recordedDigest the digest the baseline records; {@code null} where the baseline holds no part
         * @param currentDigest  the digest the part has now; {@code null} where it cannot be read or is gone
         * @param mode           the mode of a hook part, as it stands; {@code null} for every other part
         * @since 0.1
         */
        @Builder
        public record GitPart(String path, @Nullable String recordedDigest, @Nullable String currentDigest,
        @Nullable String mode) {

            /**
             * @throws NullPointerException if the path is {@code null}
             */
            public GitPart {
                Objects.requireNonNull(path, "path");
                if (path.isBlank()) {
                    throw new IllegalArgumentException("'integrity.parts.path' is not blank");
                }
            }
        }
    }

    /**
     * The consumed budgets of one remediation policy class, never reset by re-entering its unit.
     *
     * @param retryUsed   the retries charged
     * @param fixUsed     the fixes charged
     * @param renewedFrom the counter values at the last re-planning that re-entered execution; {@code null} before
     *                    any renewal
     * @param lastRetry   the last retry and the failure fingerprints it answered; {@code null} before the first
     * @param rounds      the per-round records of the charged fixes, append-only; empty before the first charged fix
     * @since 0.1
     */
    @Builder
    public record PolicyCounter(long retryUsed, long fixUsed, @Nullable Renewal renewedFrom,
    @Nullable LastRetry lastRetry, List<RoundRecord> rounds) {

        /**
         * @throws NullPointerException     if the rounds list is {@code null}
         * @throws IllegalArgumentException if a count is negative
         */
        public PolicyCounter {
            requireNotNegative(retryUsed, "retry_used");
            requireNotNegative(fixUsed, "fix_used");
            rounds = List.copyOf(Objects.requireNonNull(rounds, "rounds"));
        }
    }

    /**
     * The record of one remediation round carried by a charged fix (Store Schemas § Fix Attribution; PM-WF-7).
     *
     * @param round           the round number: the value of {@code fix_used} the fix charged
     * @param findings        the ids of the findings the round's fix task carried; empty when the round carried none
     * @param reproducedTests the failing test each carried finding was reproduced by, by the finding's id; a finding
     *                        no test reproduced has no entry
     * @param fixCommit       the commit of the round's fix, written once when it exists, or {@code null} until then
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record RoundRecord(long round, List<String> findings, Map<String, String> reproducedTests,
    @Nullable String fixCommit) {

        private static final Pattern COMMIT = Pattern.compile("^[0-9a-f]{40}$");

        /**
         * @throws NullPointerException     if the findings, the reproduced tests or an element is {@code null}
         * @throws IllegalArgumentException if the round is below 1, a finding id or a test is blank, a reproduced test
         *                                  names a finding the round does not carry, or a present commit is not a full
         *                                  lowercase object name
         */
        public RoundRecord {
            if (round < 1) {
                throw new IllegalArgumentException("'rounds.round' must be at least 1: " + round);
            }
            findings = List.copyOf(Objects.requireNonNull(findings, "findings"));
            findings.forEach(finding -> requireNonBlank(finding, "rounds.findings"));
            reproducedTests = Collections.unmodifiableMap(new LinkedHashMap<>(
                    Objects.requireNonNull(reproducedTests, "reproducedTests")));
            for (var reproduced : reproducedTests.entrySet()) {
                requireNonBlank(Objects.requireNonNull(reproduced.getValue(), "reproduced test"),
                        "rounds.reproduced_tests");
                if (!findings.contains(reproduced.getKey())) {
                    throw new IllegalArgumentException(
                            "'rounds.reproduced_tests' names a finding the round does not carry: "
                                    + reproduced.getKey());
                }
            }
            if (fixCommit != null) {
                requireMatch(COMMIT, fixCommit, "rounds.fix_commit");
            }
        }
    }

    /**
     * The counter values of a policy class at a re-planning that re-entered execution.
     *
     * @param retryUsed the retries charged then
     * @param fixUsed   the fixes charged then
     * @param replanId  the re-planning, {@code ^RP-[0-9]+$}
     * @since 0.1
     */
    public record Renewal(long retryUsed, long fixUsed, String replanId) {

        /**
         * @throws NullPointerException     if the re-planning is {@code null}
         * @throws IllegalArgumentException if a count is negative or the re-planning id has another shape
         */
        public Renewal {
            requireNotNegative(retryUsed, "renewed_from.retry_used");
            requireNotNegative(fixUsed, "renewed_from.fix_used");
            requireMatch(REPLAN_ID, replanId, "renewed_from.replan_id");
        }
    }

    /**
     * The last retry of a policy class.
     *
     * @param reason       {@code flaky}, {@code infra} or {@code timeout}
     * @param fingerprints the failure fingerprints it answered, each 64 hexadecimal digits
     * @since 0.1
     */
    public record LastRetry(String reason, List<String> fingerprints) {

        /**
         * @throws NullPointerException     if a component or a fingerprint is {@code null}
         * @throws IllegalArgumentException if the reason lies outside the schema or a fingerprint has another shape
         */
        public LastRetry {
            requireOneOf(RETRY_REASONS, reason, "last_retry.reason");
            fingerprints = List.copyOf(Objects.requireNonNull(fingerprints, "fingerprints"));
            fingerprints.forEach(fingerprint -> requireMatch(FINGERPRINT, fingerprint, "last_retry.fingerprints"));
        }
    }

    /**
     * The scope type and the scope id: no lesson store, a scope id required for a plan or epic and forbidden for the
     * workspace and the machine, in the identifier grammar where it is required.
     *
     * @param scopeType the scope type
     * @param scopeId   the scope id, {@code null} for the workspace and the machine
     * @throws IllegalArgumentException if the store has no status document or the id does not fit the scope
     */
    private static void requireScope(JournalScopeType scopeType, @Nullable String scopeId) {
        if (scopeType == JournalScopeType.LESSONS) {
            throw new IllegalArgumentException("The lesson store has no status document");
        }
        if (scopeType.scopeIdRequired()) {
            if (scopeId == null) {
                throw new IllegalArgumentException(
                        "'scope_id' must be set for a %s scope".formatted(scopeType.wireName()));
            }
            requireMatch(SCOPE_ID, scopeId, "scope_id");
        } else if (scopeId != null) {
            throw new IllegalArgumentException("'scope_id' must be null for the %s scope: %s"
                    .formatted(scopeType.wireName(), scopeId));
        }
    }

    /**
     * @param callStack the call frames
     * @throws IllegalArgumentException if the stack is deeper than {@value #MAX_CALL_DEPTH}
     */
    private static void requireCallDepth(List<CallFrame> callStack) {
        if (callStack.size() > MAX_CALL_DEPTH) {
            throw new IllegalArgumentException("'call_stack' has %d frames, at most %d are allowed"
                    .formatted(callStack.size(), MAX_CALL_DEPTH));
        }
    }

    /**
     * The loop-back accounting, the policy counters and the waiver requests are a plan's.
     *
     * @param scopeType               the scope type
     * @param outlineLoopBacks        the outline loop-backs
     * @param outlineReviewRevisions  the outline review revisions
     * @param policyCounters          the policy counters
     * @param waiverRequests          the waiver requests
     * @throws IllegalArgumentException if any of them is set off the plan scope
     */
    private static void requirePlanOnlyAccounting(JournalScopeType scopeType, long outlineLoopBacks,
            long outlineReviewRevisions, Map<String, PolicyCounter> policyCounters, List<WaiverRequest> waiverRequests) {
        if (scopeType != JournalScopeType.PLAN
                && (outlineLoopBacks != 0 || outlineReviewRevisions != 0 || !policyCounters.isEmpty()
                || !waiverRequests.isEmpty())) {
            throw new IllegalArgumentException(
                    "'outline_loop_backs', 'outline_review_revisions', 'policy_counters' and 'waiver_requests' are kept "
                            + "for plan scopes only");
        }
    }

    /**
     * The outcome is the plan's, and it is written only into a terminal phase that it names: the schema sets it exactly
     * once the phase is {@code completed} or {@code aborted}. A non-null outcome before the terminal is refused, so a
     * writer cannot already mark a running plan ended.
     *
     * @param scopeType the scope type
     * @param phase     the phase of the status
     * @param outcome   the outcome; {@code null} before the terminal
     * @throws IllegalArgumentException if the outcome is set off the plan scope, before the terminal, or names another
     *                                  phase than the status holds
     */
    private static void requirePlanOutcome(JournalScopeType scopeType, String phase, @Nullable PlanOutcome outcome) {
        if (outcome == null) {
            return;
        }
        if (scopeType != JournalScopeType.PLAN) {
            throw new IllegalArgumentException("'outcome' is kept for the plan scope only: " + scopeType.wireName());
        }
        if (!outcome.phase().equals(phase)) {
            throw new IllegalArgumentException("'outcome' '%s' names the phase '%s', not '%s'"
                    .formatted(outcome.wireName(), outcome.phase(), phase));
        }
    }

    /**
     * A title is the plan's: within its bounds, and never on another scope.
     *
     * @param scopeType the scope type
     * @param title     the title, {@code null} for a scope without one
     * @throws IllegalArgumentException if the title is outside its bounds or the scope is not a plan
     */
    private static void requireTitle(JournalScopeType scopeType, @Nullable String title) {
        if (title == null) {
            return;
        }
        requireTitle(title);
        if (scopeType != JournalScopeType.PLAN) {
            throw new IllegalArgumentException("'title' is kept for the plan scope only: " + scopeType.wireName());
        }
    }

    /**
     * A terminal reason is the epic's: its closed value, and never on another scope.
     *
     * @param scopeType      the scope type
     * @param terminalReason the reason, {@code null} while the scope lives
     * @throws IllegalArgumentException if the value is outside the closed set or the scope is not an epic
     */
    private static void requireTerminalReason(JournalScopeType scopeType, @Nullable String terminalReason) {
        if (terminalReason == null) {
            return;
        }
        requireOneOf(TERMINAL_REASONS, terminalReason, "terminal_reason");
        if (scopeType != JournalScopeType.EPIC) {
            throw new IllegalArgumentException("'terminal_reason' is kept for the epic scope only: "
                    + scopeType.wireName());
        }
    }

    /**
     * The pause is the plan's: the schema declares it for a plan scope only.
     *
     * @param scopeType the scope type
     * @param pause     the pause record, {@code null} while the plan runs
     * @throws IllegalArgumentException if a scope that is not a plan carries one
     */
    private static void requirePlanOnlyPause(JournalScopeType scopeType, @Nullable PlanPauseRecord pause) {
        if (pause != null && scopeType != JournalScopeType.PLAN) {
            throw new IllegalArgumentException("'pause' is kept for the plan scope only: " + scopeType.wireName());
        }
    }

    private static void requireOneRequestPerId(List<WaiverRequest> requests) {
        var ids = new HashSet<String>();
        for (var request : requests) {
            if (!ids.add(request.requestId())) {
                throw new IllegalArgumentException(
                        "'waiver_requests' holds the request '%s' twice".formatted(request.requestId()));
            }
        }
    }

    /** At most one request awaits the operator: a second pending one would leave two answers to one gate. */
    private static void requireOnePendingRequest(List<WaiverRequest> requests) {
        var pending = requests.stream().filter(request -> request.outcome() == null)
                .map(WaiverRequest::requestId).toList();
        if (pending.size() > 1) {
            throw new IllegalArgumentException("'waiver_requests' holds more than one pending request: " + pending);
        }
    }

    private static <V> Map<String, V> orderedCopy(Map<String, V> map, String name, BiConsumer<String, V> check) {
        Objects.requireNonNull(map, name);
        var copy = new LinkedHashMap<String, V>();
        map.forEach((key, value) -> {
            Objects.requireNonNull(key, name + " key");
            Objects.requireNonNull(value, name + " value");
            check.accept(key, value);
            copy.put(key, value);
        });
        return Collections.unmodifiableMap(copy);
    }

    private static void requireOneOf(Set<String> allowed, String value, String name) {
        Objects.requireNonNull(value, name);
        if (!allowed.contains(value)) {
            throw new IllegalArgumentException("'%s' has the undeclared value '%s'".formatted(name, value));
        }
    }

    private static void requireMatch(Pattern pattern, String value, String name) {
        Objects.requireNonNull(value, name);
        if (!pattern.matcher(value).matches()) {
            throw new IllegalArgumentException("'%s' does not match %s: %s".formatted(name, pattern, value));
        }
    }

    private static void requireNonBlank(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException("'%s' must not be blank".formatted(name));
        }
    }

    /**
     * A title is one line of at most {@value #MAX_TITLE_LENGTH} code points — the schema's {@code maxLength} and
     * pattern — and this codec is the stricter of the two: it refuses a blank title, which the schema's
     * {@code minLength: 1} would admit.
     *
     * @param value the title
     * @throws IllegalArgumentException if the title is blank, carries a line break or is too long
     */
    private static void requireTitle(String value) {
        requireNonBlank(value, "title");
        if (value.codePointCount(0, value.length()) > MAX_TITLE_LENGTH) {
            throw new IllegalArgumentException("'title' is longer than %d characters".formatted(MAX_TITLE_LENGTH));
        }
        if (value.indexOf('\n') >= 0) {
            throw new IllegalArgumentException("'title' must not carry a line break");
        }
    }

    private static void requireNotNegative(long value, String name) {
        if (value < 0) {
            throw new IllegalArgumentException("'%s' must be at least 0: %d".formatted(name, value));
        }
    }

    /**
     * The instance version is a plan's: an integer from {@code 1}, and absent for every other scope.
     *
     * @param scopeType       the scope the status belongs to
     * @param instanceVersion the version in force
     * @throws IllegalArgumentException if the version is below {@code 1} or the scope is no plan scope
     */
    private static void requireInstanceVersion(JournalScopeType scopeType, int instanceVersion) {
        if (instanceVersion < 1) {
            throw new IllegalArgumentException("'instance_version' must be at least 1: " + instanceVersion);
        }
        if (scopeType != JournalScopeType.PLAN) {
            throw new IllegalArgumentException("'instance_version' is kept for plan scopes only");
        }
    }
}
