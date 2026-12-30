/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.engine;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.AwaitedEvent;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.PlanHistoryLine;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.workflow.ast.CallFrame;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.Phase;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;

/**
 * What a plan keeps about the passage from one state to the next, in one place: the walk of an advance tells that a
 * state was left ({@link #left}) and that a state was entered ({@link #entered}), and the phase with its instant, the
 * cleared bindings, the retry counts, the revision window, the history lines, the closed wait and the version a
 * server event composes are written here and nowhere else. Three changes of the status are not a passage and stay
 * with the walk: the slots a call consumes, the binding of a state that parks, and the stamp of a pause that holds.
 * <p>
 * Both calls read the call stack of the advance as the walk left it and compare it with the stack of the call before,
 * so a call, a return and an unwinding need no call of their own.
 * <p>
 * The order within {@link #left}:
 * <ol>
 * <li>where the walk popped a frame since the call before, the return through it: the phase of the calling state and
 * its instant, the call stack, the dropped retry counts of every state of the left sub-workflow, and the history line
 * {@code returned};</li>
 * <li>the state and the outcome are kept for the entry they lead to;</li>
 * <li>the wait the state rested in is closed in the transaction of the advance;</li>
 * <li>the history line {@code left}, with the outcome and the reason;</li>
 * <li>where the outcome selected a transition, the revision window: the transition that lands the plan's work records
 * its landing step and lets a queued revision lapse.</li>
 * </ol>
 * The order within {@link #entered}:
 * <ol>
 * <li>where the walk pushed a frame since the call before, the history line {@code called}, written with the stack and
 * the phase of the calling state; where it unwound the stack, the dropped retry counts of every state of every unwound
 * sub-workflow;</li>
 * <li>the state is current: its phase and the instant of the phase, the call stack, and the cleared job and task
 * bindings of the state left;</li>
 * <li>the revision window: the hand-back is left for good, any other state keeps a queued revision or lets it
 * lapse;</li>
 * <li>the history line {@code entered};</li>
 * <li>the server event whose target the state is composes its version, which is in force for the rest of the advance:
 * it is recorded with its history line {@code instance}, the units switch to it, and a post-run-only version leaves
 * the run;</li>
 * <li>where no composition was refused, a state that leads to the hand-back leaves the run, read from the units the
 * entry may have composed.</li>
 * </ol>
 * Beside the two calls the type closes what they wrote: the end of the scope ({@link #ended}), the end of the advance
 * with its history lines ({@link #finished}, {@link #flushed}), the entry an advance makes again ({@link #resumed}),
 * the compositions that enter no state ({@link #composeStart}, {@link #composeOperator}) and the hold of a condition
 * the fallback clears ({@link #closeConditionHold}).
 *
 * @since 0.1
 */
final class StatePassage {

    /** The fact that names why a composition was refused. */
    private static final String FACT_REASON = "reason";

    private final EngineParts parts;
    private final Advance advance;
    private final UnitsInForce units;
    private final Frames frames;
    private final @Nullable VersionComposition<?, ?> composition;
    private final @Nullable WaitSlices waits;

    /** The call stack as the call before saw it. */
    private CallStack seen;

    /** The instance version in force from here on; the status's, or the version a composition just took force. */
    private int instanceVersion;

    /** The state the last transition left, until the state it leads to is entered; {@code null} without one. */
    private @Nullable String leftStateId;

    /** The outcome the last transition was chosen by; {@code null} with {@link #leftStateId}. */
    private @Nullable String leftOutcome;

    /** The history lines of this advance, in the order the advance produced them. */
    private final List<Pending> lines = new ArrayList<>();

    /**
     * @param parts   what the engine was built with
     * @param advance the advance whose status the passage changes
     * @param units   the units the advance runs, which a composition switches
     * @param frames  the call stack of the advance, which the walk changes and the passage reads
     */
    StatePassage(EngineParts parts, Advance advance, UnitsInForce units, Frames frames) {
        this.parts = Objects.requireNonNull(parts, "parts");
        this.advance = Objects.requireNonNull(advance, "advance");
        this.units = Objects.requireNonNull(units, "units");
        this.frames = Objects.requireNonNull(frames, "frames");
        this.composition = parts.ports().composition();
        this.waits = parts.ports().waits();
        this.seen = frames.stack();
        this.instanceVersion = advance.status().instanceVersionInForce().orElse(1);
    }

    /**
     * Tells that a state was left, in the order the type documents.
     *
     * @param node       the state left; after a return through a frame, the calling state
     * @param outcome    the outcome the state was left by
     * @param reason     the wire name of the reason the primitive's result carried; {@code null} for none
     * @param transition the transition the outcome selected; {@code null} for the terminal of a sub-workflow and the
     *                   state a step-out leaves, whose outcome the calling state routes
     */
    void left(StateNode node, String outcome, @Nullable String reason, @Nullable OutcomeTransition transition) {
        var stack = frames.stack();
        if (stack.depth() < seen.depth()) {
            returned(seen.top().orElseThrow(), node, outcome);
        }
        seen = stack;
        leftStateId = node.id();
        leftOutcome = outcome;
        closeWait(node);
        note(PlanHistoryLine.Event.LEFT, node.id(), outcome, reason, stack);
        if (transition != null) {
            advance.status(RevisionWindow.passed(advance.status(), transition, parts.clock().now()));
        }
    }

    /**
     * Tells that a state was entered, in the order the type documents.
     *
     * @param node the state entered
     * @return the facts of a refused composition, which the walk raises as {@code precondition_unmet}; empty when the
     *         state composes no event or the version composed
     */
    Optional<Map<String, String>> entered(StateNode node) {
        var stack = frames.stack();
        if (stack.depth() > seen.depth()) {
            note(PlanHistoryLine.Event.CALLED, stack.top().orElseThrow().subWorkflowId(), null, null, seen);
        } else if (stack.depth() < seen.depth()) {
            unwound();
        }
        seen = stack;
        var entry = new VersionComposition.Entry(node.id(), leftStateId, leftOutcome);
        leftStateId = null;
        leftOutcome = null;
        var status = advance.status();
        var phase = ScopePhase.of(units.of(stack), node.id(), stack, status);
        var phaseEnteredAt = phase.equals(status.phase()) ? status.phaseEnteredAt() : parts.clock().now();
        status = status.toBuilder()
                .state(node.id())
                .phase(phase)
                .phaseEnteredAt(phaseEnteredAt)
                .callStack(stack.toStore())
                .activeJob(null)
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .build();
        advance.status(RevisionWindow.HAND_BACK.equals(node.id()) ? RevisionWindow.left(status)
                : RevisionWindow.keptOrLapsed(status));
        note(PlanHistoryLine.Event.ENTERED, node.id(), null, null, stack);
        var refused = composeAtEntry(entry);
        // Asked behind the composition: the state and its callee are read from the version in force, which the
        // entry may have composed.
        if (refused.isEmpty() && leadsToTheHandBack(Routing.stateOf(units.of(stack), node.id()))) {
            advance.status(RevisionWindow.left(advance.status()));
        }
        return refused;
    }

    /**
     * Tells the entry the advance makes again at the state it resumes at: the transition that led there, as the
     * plan's history holds it, while no server event has composed at that entry. A composition the port refused
     * is so asked for again with the entry it was refused for, however often the condition is raised, and also
     * where the operator composed a version meanwhile. An entry whose event took force, one without a transition,
     * and a history that does not end with the entry of the state tell nothing, and the state is entered without
     * a state left.
     *
     * @param node the state the advance resumes at
     */
    void resumed(StateNode node) {
        var history = advance.history().orElse(null);
        if (composition == null || history == null || advance.status().scopeType() != JournalScopeType.PLAN) {
            return;
        }
        var path = frames.stack().toStore().stream().map(WorkflowStatus.CallFrame::subworkflowId).toList();
        PlanHistoryLine later = null;
        var entered = false;
        for (var line : history.read().records().reversed()) {
            if (later != null && line.seq() != later.seq() - 1) {
                return;
            }
            later = line;
            if (line.event() == PlanHistoryLine.Event.INSTANCE && operatorComposed(line)) {
                continue;
            }
            if (line.event() == PlanHistoryLine.Event.LEFT && entered && line.callPath().equals(path)) {
                leftStateId = line.node();
                leftOutcome = line.outcome();
                return;
            }
            if (line.event() != PlanHistoryLine.Event.ENTERED || !line.node().equals(node.id())
                    || !line.callPath().equals(path)) {
                return;
            }
            entered = true;
        }
    }

    /**
     * Composes version 1 of a plan in its creation transaction: {@code start} is the creation's event, so a refused
     * creation composition creates no plan and is returned as a value.
     *
     * @return the facts of a refused creation composition, which {@code start} returns as a raised condition; empty
     *         when it composed or composes nothing
     */
    Optional<Map<String, String>> composeStart() {
        if (composition == null || advance.status().scopeType() != JournalScopeType.PLAN) {
            return Optional.empty();
        }
        return composeAndTakeForce(CompositionEvent.START);
    }

    /**
     * Composes an operator or configuration event at the current position and puts its version in force from the
     * next transition: the state does not move.
     *
     * @param event the operator or configuration event
     * @return the composition's result
     * @throws IllegalStateException if the engine carries no instance composition, or the advance no transaction
     */
    VersionOutcome<?> composeOperator(CompositionEvent event) {
        if (composition == null) {
            throw new IllegalStateException("no plan instance composition is wired");
        }
        var composing = advance.transaction().orElseThrow(() -> new IllegalStateException(
                "the event '%s' composes in a transaction".formatted(event.wireName())));
        return composed(composition, composing, event);
    }

    /**
     * Composes the event at the position, puts a composed version in force and records a refused one.
     *
     * @param composing   the composition port
     * @param transaction the transaction of the advance
     * @param event       the composition event
     * @param <R>         the result of the port
     * @param <C>         the composed version of the port
     * @return the outcome as the port answered it
     */
    private <R extends VersionOutcome<C>, C extends VersionOutcome.Version> R composed(
            VersionComposition<R, C> composing, ScopeTransaction transaction, CompositionEvent event) {
        var result = composing.compose(event, position(), advance.status().instanceVersionInForce().orElse(0));
        var version = result.composedVersion();
        if (version.isPresent()) {
            takeForce(composing, transaction, result, version.get());
        } else {
            composing.recordOutcome(transaction, result);
        }
        return result;
    }

    /**
     * Ends the scope at a terminal of the top-level unit: the phase of the end and its instant apply, and a queued
     * revision is kept or lapses. The status of the advance is not touched: the scope may have ended in an earlier
     * advance, and the walk hands in the status the step carries.
     *
     * @param status    the status the scope ends with
     * @param outcomeId the outcome id of the terminal
     * @return the status of the ended scope
     */
    WorkflowStatus ended(WorkflowStatus status, String outcomeId) {
        var phase = ScopePhase.ofEnd(outcomeId);
        var at = parts.clock().now();
        var endedStatus = phase.equals(status.phase()) ? status
                : status.toBuilder().phase(phase).phaseEnteredAt(at).updatedAt(at).build();
        return RevisionWindow.keptOrLapsed(endedStatus);
    }

    /**
     * Ends the advance: the status takes the call stack and the instant of the advance, and the history lines of the
     * advance are written into its transaction.
     *
     * @return the status the advance ends with
     */
    WorkflowStatus finished() {
        advance.status(advance.status().toBuilder().callStack(frames.stack().toStore())
                .updatedAt(parts.clock().now()).build());
        writeLines();
        return advance.status();
    }

    /**
     * Ends an operator composition, which moves no state: the status takes the instant of the composition, and the
     * pending history lines are written into its transaction.
     *
     * @return the status after the composition
     */
    WorkflowStatus flushed() {
        advance.status(advance.status().toBuilder().updatedAt(parts.clock().now()).build());
        writeLines();
        return advance.status();
    }

    /**
     * Closes the row of a condition hold the fallback clears, from the raise to now. The unwinding leaves no state by a
     * transition, so no other wait writes a row in that transaction.
     *
     * @param parts       what the engine was built with
     * @param status      the status of the scope, with the condition the fallback clears
     * @param transaction the transaction of the fallback
     */
    static void closeConditionHold(EngineParts parts, WorkflowStatus status, ScopeTransaction transaction) {
        var slices = parts.ports().waits();
        if (slices != null) {
            status.condition().filter(WorkflowStatus.PendingCondition::awaitsOperator)
                    .ifPresent(condition -> slices.closeHold(transaction, WaitReason.CONDITION_HOLD, status.phase(),
                            condition.raisedAt(), parts.clock().now()));
        }
    }

    /**
     * The return through a frame the walk popped: the calling state's phase applies again, the retry counts of every
     * state of the left sub-workflow are dropped, and the return is recorded.
     */
    private void returned(CallFrame frame, StateNode caller, String outcome) {
        var stack = frames.stack();
        var callee = units.byId(frame.subWorkflowId());
        var status = advance.status();
        var phase = ScopePhase.of(units.of(stack), caller.id(), stack, status);
        advance.status(status.toBuilder()
                .phase(phase)
                .phaseEnteredAt(phase.equals(status.phase()) ? status.phaseEnteredAt() : parts.clock().now())
                .callStack(stack.toStore())
                .retryCounters(Routing.clearedFor(status.retryCounters(), callee))
                .build());
        note(PlanHistoryLine.Event.RETURNED, callee.id(), outcome, null, stack);
    }

    /** The unwinding of every frame: the retry counts of every unwound sub-workflow are dropped. */
    private void unwound() {
        var status = advance.status();
        var retryCounters = status.retryCounters();
        for (var frame : seen.unwound()) {
            retryCounters = Routing.clearedFor(retryCounters, units.byId(frame.subWorkflowId()));
        }
        advance.status(status.toBuilder().callStack(List.of()).retryCounters(retryCounters).build());
    }

    /** Records a history line of the advance under the given call stack; an advance without a history records nothing. */
    private void note(PlanHistoryLine.Event event, String node, @Nullable String outcome, @Nullable String reason,
            CallStack stack) {
        if (advance.history().isPresent()) {
            var stored = stack.toStore();
            lines.add(Pending.builder()
                    .event(event)
                    .node(node)
                    .callPath(stored.stream().map(WorkflowStatus.CallFrame::subworkflowId).toList())
                    .callerPath(stored.stream().map(WorkflowStatus.CallFrame::callerStateId).toList())
                    .phase(advance.status().phase())
                    .outcome(outcome)
                    .reason(reason)
                    .instanceVersion(instanceVersion)
                    .build());
        }
    }

    /**
     * Closes the wait the state was resting in, in this advance's transaction, when the state is a wait this plan
     * writes. The wait's start instant comes from the state's entry line in the plan history, so a wait open over
     * a restart closes with its true beginning.
     */
    private void closeWait(StateNode node) {
        var transaction = advance.transaction().orElse(null);
        var history = advance.history().orElse(null);
        var status = advance.status();
        if (waits == null || transaction == null || history == null || status.scopeType() != JournalScopeType.PLAN) {
            return;
        }
        var waitReason = waitReasonOf(node).orElse(null);
        if (waitReason == null) {
            return;
        }
        var unitCallPath = frames.stack().toStore().stream().map(WorkflowStatus.CallFrame::subworkflowId).toList();
        PlanHistoryLine entry = null;
        var records = history.read().records();
        for (var index = records.size() - 1; index >= 0; index--) {
            var line = records.get(index);
            if (line.event() == PlanHistoryLine.Event.ENTERED && line.node().equals(node.id())
                    && line.callPath().equals(unitCallPath)) {
                entry = line;
                break;
            }
        }
        if (entry == null) {
            return;
        }
        var phaseText = entry.phase() != null ? entry.phase() : status.phase();
        var phase = MetricsRow.Phase.fromWireName(phaseText).orElse(null);
        if (phase == null) {
            return;
        }
        waits.open(waitReason, phase, entry.at()).close(transaction, parts.clock().now());
    }

    private Optional<WaitReason> waitReasonOf(StateNode node) {
        return switch (node.behavior()) {
            case StateBehavior.InteractiveLinks _, StateBehavior.QuestionWait _ ->
                Optional.of(WaitReason.OPERATOR_WAIT);
            case StateBehavior.ModelJob _ -> Optional.of(WaitReason.MODEL_JOB);
            case StateBehavior.JobStep job when job.composite() -> compositeWaitReasonOf(job);
            case StateBehavior.JobStep _ -> jobWaitReasonOf(node);
            default -> Optional.empty();
        };
    }

    private Optional<WaitReason> compositeWaitReasonOf(StateBehavior.JobStep job) {
        var awaited = parts.awaitedEventOf(job);
        if (awaited == AwaitedEvent.TIME) {
            return Optional.of(WaitReason.SERVER_RETRY);
        }
        return awaited == AwaitedEvent.OPERATOR_WAIVER ? Optional.of(WaitReason.OPERATOR_WAIT) : Optional.empty();
    }

    private Optional<WaitReason> jobWaitReasonOf(StateNode node) {
        var jobId = advance.status().activeJobBinding()
                .filter(binding -> binding.stateId().equals(node.id()))
                .map(WorkflowStatus.ActiveJob::jobId)
                .orElse(null);
        if (jobId == null || jobId.isEmpty()) {
            return Optional.empty();
        }
        return switch (jobId.charAt(0)) {
            case 'b', 'p' -> Optional.of(WaitReason.BUILD);
            case 'g' -> Optional.of(WaitReason.GIT);
            default -> Optional.empty();
        };
    }

    /** Whether an instance line tells a version of an operator or configuration event, which no entry composed. */
    private static boolean operatorComposed(PlanHistoryLine line) {
        return line.outcomeValue().flatMap(CompositionEvent::fromWireName)
                .filter(event -> event.trigger() == CompositionEvent.Trigger.OPERATOR).isPresent();
    }

    /**
     * Whether the plan takes the exit to the hand-back at the state: the state calls the hand-back, or it is a
     * terminal whose outcome the calling state routes there, through as many units as the exit passes (the lane
     * {@code land} ends in a phase, whose own exit leads on). A plan paused at {@code after_task} rests at such a
     * terminal. The routes are read from the units in force, so the name of an exit decides nothing; an outcome
     * the caller does not route to one state is no such exit here, and the return itself reports it.
     */
    private boolean leadsToTheHandBack(StateNode node) {
        var reached = node;
        var remaining = frames.stack();
        var frameResults = frames.results();
        while (reached.behavior() instanceof StateBehavior.TerminalState && !remaining.isEmpty()) {
            var outcome = Routing.terminalOutcomeOf(reached).id();
            var result = frameResults.next();
            var popped = remaining.pop();
            remaining = popped.remaining();
            var unit = units.of(remaining);
            var targets = Routing.stateOf(unit, popped.frame().callerStateId()).behavior()
                    instanceof StateBehavior.SubWorkflowCall call ? Routing.targetsOf(call, outcome, result)
                    : List.<String>of();
            if (targets.size() != 1) {
                return false;
            }
            reached = Routing.stateOf(unit, targets.getFirst());
        }
        return RevisionWindow.HAND_BACK.equals(reached.id()) || callsTheHandBack(reached);
    }

    /**
     * Whether the state calls the hand-back: the call state the exit {@code hand_back} of a phase and {@code
     * plan.return} lead to, whose callee is entered at {@code finalize.hand-back}. A plan paused at {@code
     * after_phase} rests at that call state before the call, and it has left its run there. A call whose entry
     * cannot be named here (it names none, and the callee binds several) is no such call; the call itself reports
     * it.
     */
    private boolean callsTheHandBack(StateNode node) {
        if (advance.status().scopeType() != JournalScopeType.PLAN
                || !(node.behavior() instanceof StateBehavior.SubWorkflowCall call)) {
            return false;
        }
        var bindings = units.byId(call.subWorkflowId()).entryBindings();
        var entry = call.entry() != null ? call.entry() : bindings.size() == 1 ? bindings.keySet().iterator().next()
                : null;
        var bound = entry == null ? null : bindings.get(entry);
        return bound != null && RevisionWindow.HAND_BACK.equals(bound.stateId());
    }

    /**
     * Composes the version of the server event whose target state the state is, in the transaction that enters it,
     * so the version is in force for the rest of this chain (Workflow DSL § Versions &amp; Composition Events).
     *
     * @return the facts of a refused composition; empty when the state composes no event or the version composed
     */
    private Optional<Map<String, String>> composeAtEntry(VersionComposition.Entry entry) {
        if (composition == null || advance.status().scopeType() != JournalScopeType.PLAN) {
            return Optional.empty();
        }
        var event = composition.serverEventAt(entry).orElse(null);
        if (event == null || event == CompositionEvent.START || event.trigger() != CompositionEvent.Trigger.SERVER) {
            return Optional.empty();
        }
        if (advance.transaction().isEmpty() || advance.history().isEmpty()) {
            return Optional.of(Map.of(FACT_REASON, WorkflowEngine.PRECONDITION_UNMET, "detail",
                    ("the event '%s' composes only in an advance that carries the transaction and the plan's "
                            + "history").formatted(event.wireName())));
        }
        if (units.switched()) {
            return Optional.of(Map.of(FACT_REASON, WorkflowEngine.PRECONDITION_UNMET, "detail",
                    "the version composed earlier in this advance must be committed before '%s' composes another"
                            .formatted(event.wireName())));
        }
        return composeAndTakeForce(event);
    }

    /**
     * Composes the event at the position and puts a composed version in force; a refused version leaves the version
     * in force and is reported as the condition facts.
     *
     * @param event the composition event
     * @return the facts of the refusal, empty when a version took force
     */
    private Optional<Map<String, String>> composeAndTakeForce(CompositionEvent event) {
        var composing = composition;
        if (composing == null) {
            throw new IllegalStateException("no plan instance composition is wired");
        }
        var status = advance.status();
        if (status.scopeType() != JournalScopeType.PLAN) {
            throw new IllegalStateException(
                    "the %s scope composes no plan instance".formatted(status.scopeType().wireName()));
        }
        var transaction = advance.transaction().orElseThrow(() -> new IllegalStateException(
                "the event '%s' composes in the transaction of an advance".formatted(event.wireName())));
        if (advance.history().isEmpty()) {
            throw new IllegalStateException("the event '%s' composes in an advance that carries the plan's history"
                    .formatted(event.wireName()));
        }
        return composed(composing, transaction, event).refusedBecause().map(refusal -> refusalFacts(event, refusal));
    }

    /**
     * Puts a composed version in force from here on: records it and its history line in the transaction, switches
     * the units to the version's composed files, and leaves every counter and every history line as they are. A
     * post-run-only version (the events {@code fallback} and {@code empty_harvest}) is the plan's way out of its
     * run, so the status says so from here on and a queued revision lapses.
     *
     * @param composing   the composition port
     * @param transaction the transaction of the advance
     * @param result      the outcome the port answered, which holds the composed version
     * @param composed    the composed version
     * @param <R>         the result of the port
     * @param <C>         the composed version of the port
     */
    private <R extends VersionOutcome<C>, C extends VersionOutcome.Version> void takeForce(
            VersionComposition<R, C> composing, ScopeTransaction transaction, R result, C composed) {
        var version = composed.version();
        instanceVersion = version;
        composing.recordOutcome(transaction, result);
        units.switchTo(composing.unitsOf(composed));
        advance.status(advance.status().toBuilder().instanceVersion(version).build());
        if (composed.event().postRunOnly()) {
            advance.status(RevisionWindow.left(advance.status()));
        }
        note(PlanHistoryLine.Event.INSTANCE, Phase.PLAN_UNIT, composed.event().wireName(), null, frames.stack());
    }

    private static Map<String, String> refusalFacts(CompositionEvent event, VersionOutcome.Declined refused) {
        var facts = new LinkedHashMap<String, String>();
        facts.put("event", event.wireName());
        facts.put(FACT_REASON, refused.reason());
        if (!refused.violations().isEmpty()) {
            facts.put("violation", String.join("; ", refused.violations()));
        }
        return facts;
    }

    /** @return where the scope stands: the unit and state it is in, and the calling unit and state of every frame */
    private InstancePosition position() {
        var stack = frames.stack();
        return InstancePosition.of(units.of(stack).id(), advance.status().state(),
                stack.frames().stream()
                        .map(frame -> new InstancePosition.UnitState(frame.callerWorkflowId(), frame.callerStateId()))
                        .toList());
    }

    /** Writes the lines of the advance into the transaction, numbered after the history in force. */
    private void writeLines() {
        var history = advance.history().orElse(null);
        if (history == null || lines.isEmpty()) {
            return;
        }
        var seq = history.nextSeq();
        var numbered = new ArrayList<PlanHistoryLine>(lines.size());
        for (var line : lines) {
            numbered.add(line.line(seq++, parts.clock().now()));
        }
        history.append(advance.transaction().orElse(null), numbered);
    }

    /**
     * A line of the advance before it is numbered; the instance version in force is the one the line was produced
     * under, so a line before a composition keeps the version it belongs to.
     */
    @Builder
    private record Pending(PlanHistoryLine.Event event, String node, List<String> callPath,
    List<String> callerPath, String phase,
    @Nullable String outcome, @Nullable String reason, int instanceVersion) {

        PlanHistoryLine line(long seq, Instant at) {
            return PlanHistoryLine.builder()
                    .formatVersion(PlanHistoryLine.FORMAT_VERSION)
                    .seq(seq)
                    .event(event)
                    .node(node)
                    .callPath(callPath)
                    .callerPath(callerPath)
                    .phase(phase)
                    .outcome(outcome)
                    .reason(reason)
                    .instanceVersion(instanceVersion)
                    .at(at)
                    .build();
        }
    }
}
