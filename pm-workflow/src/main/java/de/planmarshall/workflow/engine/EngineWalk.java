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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.InternalFaultException.Reason;
import de.planmarshall.core.spi.JobStarter;
import de.planmarshall.core.spi.QuestionRecordReader;
import de.planmarshall.core.spi.QuestionRecordReader.QuestionRead;
import de.planmarshall.core.spi.QueueTaskCreator;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatus.ActiveJob;
import de.planmarshall.core.store.WorkflowStatus.JobEntry;
import de.planmarshall.core.store.WorkflowStatus.TaskEntry;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;

/**
 * The walk of one advance of {@link WorkflowEngine}: the loop over the states that do not rest, the route by an
 * outcome, the call and the return through a frame, the step-out and the fallback.
 * <p>
 * The walk owns the call stack of the advance ({@link Frames}) and reads the units in force ({@link UnitsInForce}).
 * It tells {@link StatePassage} every state it enters and leaves, binds the inputs of a call through
 * {@link CallBinding}, fills a slot through {@link SlotFills}, runs a primitive through {@link PrimitiveRuns} and asks
 * {@link PlanPause} whether the operator's pause holds the plan where it stands.
 *
 * @since 0.1
 */
final class EngineWalk implements StateWalk {

    private static final String REFUSED = "refused";

    private final EngineParts parts;
    private final Advance advance;
    private final Frames frames;
    private final UnitsInForce units;
    private final StatePassage passage;
    private final CallBinding calls;
    private final SlotFills slots;
    private final PrimitiveRuns primitives;

    /** The transitions this advance chained so far. */
    private int transitions;

    /** The job a job-starting outcome reported, which the job state the transition enters binds. */
    private @Nullable String spawnedJobId;

    /** Whether the state the walk enters is the point a pause at {@code after_task} named. */
    private boolean taskBoundary;

    /**
     * @param parts   what the engine was built with
     * @param advance the advance to walk, with the status it starts from
     */
    EngineWalk(EngineParts parts, Advance advance) {
        this.parts = Objects.requireNonNull(parts, "parts");
        this.advance = Objects.requireNonNull(advance, "advance");
        this.frames = new Frames(CallStack.fromStore(advance.status().callStack()));
        this.units = new UnitsInForce(parts, advance);
        this.passage = new StatePassage(parts, advance, units, frames);
        this.calls = new CallBinding(parts, advance);
        this.slots = new SlotFills(parts, advance, units, frames);
        this.primitives = new PrimitiveRuns(parts, advance, frames, passage);
    }

    @Override
    public Optional<Map<String, String>> composeStart() {
        return passage.composeStart();
    }

    @Override
    public EngineStep start() {
        return from(Routing.startStateOf(units.of(CallStack.empty())).id());
    }

    @Override
    public EngineStep resume() {
        var status = advance.status();
        if (status.condition().isPresent()) {
            return EngineStep.ConditionRaised.of(status);
        }
        var node = current();
        if (PlanPause.holds(status, node, PlanPause.Stage.BEFORE_WORK, false)) {
            return hold(node);
        }
        passage.resumed(node);
        return switch (node.behavior()) {
            case StateBehavior.AutoStep _, StateBehavior.SubWorkflowCall _ -> from(node.id());
            case StateBehavior.TerminalState _ ->
                frames.stack().isEmpty() ? ended(status, node) : from(node.id());
            case StateBehavior.JobStep _, StateBehavior.ModelJob _ ->
                PlanPause.parked(status) ? resting(status, node) : from(node.id());
            case StateBehavior.InteractiveLinks _, StateBehavior.QuestionWait _ -> resting(status, node);
        };
    }

    @Override
    public EngineStep resume(EngineEvent event) {
        Objects.requireNonNull(event, "event");
        var status = advance.status();
        if (status.condition().isPresent()) {
            return EngineStep.ConditionRaised.of(status);
        }
        var node = current();
        var wait = RestingWait.of(status, parts.awaitedEventOf(node.behavior()));
        if (!wait.accepts(event)) {
            throw new IllegalArgumentException("the state '%s' waits for %s and does not accept %s"
                    .formatted(node.id(), wait, event));
        }
        if (PlanPause.holds(status, node, PlanPause.Stage.BEFORE_EVENT, false)) {
            return hold(node);
        }
        taskBoundary = PlanPause.awaitsTask(status);
        return switch (node.behavior()) {
            case StateBehavior.JobStep job when job.composite() ->
                fromOrRaise(status, primitives.run(node, job.primitiveId(), job.transitions(), Map.of()));
            case StateBehavior.JobStep job when event instanceof EngineEvent.JobSettled(_, var fate) ->
                from(leftBy(node, job.transitions(), fate));
            case StateBehavior.ModelJob modelJob when event instanceof EngineEvent.TasksSettled(var outcomes, var submissions, var outcome) -> {
                slots.fromTask(node, outcomes, submissions);
                yield from(leftBy(node, modelJob.transitions(), outcome));
            }
            case StateBehavior.QuestionWait question when event instanceof EngineEvent.QuestionResolved resolved ->
                resolve(status, node, question, resolved);
            case StateBehavior.InteractiveLinks links when event instanceof EngineEvent.OperatorAct act -> {
                var link = OperatorLinks.linkOf(links, act);
                var undecided = OperatorLinks.undecidedGuard(parts, status, link);
                if (undecided.isPresent()) {
                    yield undecided.orElseThrow();
                }
                slots.fromOperator(node, act);
                yield fromOrRaise(status, primitives.run(node, OperatorLinks.primitiveOf(link), link.transitions(),
                        act.parameters()));
            }
            default -> throw new IllegalStateException("the state '%s' accepted %s, which it cannot route"
                    .formatted(node.id(), event));
        };
    }

    @Override
    public EngineStep stepOut() {
        var status = advance.status();
        if (status.condition().isPresent()) {
            throw new IllegalStateException("the state '%s' carries a condition; it cannot be stepped out of"
                    .formatted(status.state()));
        }
        if (frames.stack().isEmpty()) {
            throw new IllegalStateException("the scope is in no sub-workflow; there is no frame to step out of");
        }
        var node = current();
        if (!(node.behavior() instanceof StateBehavior.InteractiveLinks)) {
            throw new IllegalStateException("only a resting link state offers the step-out, not '%s'"
                    .formatted(node.id()));
        }
        return from(returnThroughFrame(WorkflowEngine.STEPPED_OUT));
    }

    @Override
    public EngineStep fallback(String fallbackStateId) {
        var top = units.of(CallStack.empty());
        if (!top.states().containsKey(fallbackStateId)) {
            throw new IllegalArgumentException("the unit '%s' has no fallback state '%s'"
                    .formatted(top.id(), fallbackStateId));
        }
        frames.unwind();
        return from(fallbackStateId);
    }

    @Override
    public Optional<RestingWait> restingWait() {
        var node = current();
        return switch (node.behavior()) {
            case StateBehavior.InteractiveLinks _, StateBehavior.JobStep _, StateBehavior.ModelJob _,
                StateBehavior.QuestionWait _ ->
                Optional.of(RestingWait.of(advance.status(), parts.awaitedEventOf(node.behavior())));
            case StateBehavior.AutoStep _, StateBehavior.SubWorkflowCall _, StateBehavior.TerminalState _ ->
                Optional.empty();
        };
    }

    /** @return the state the status names, in the unit on top of the call stack */
    private StateNode current() {
        return Routing.stateOf(units.of(frames.stack()), advance.status().state());
    }

    /**
     * Walks from a state until the scope rests, ends or raises a condition. Every state is entered through the
     * passage first; a refused composition at the entry and a pause that holds at the state stop the walk before the
     * state's behaviour runs.
     */
    private EngineStep from(String firstStateId) {
        var stateId = firstStateId;
        while (true) {
            if (++transitions > WorkflowEngine.MAX_CHAIN) {
                throw EngineParts.fault(Reason.UNBOUNDED_CHAIN, "the advance chained more than %d transitions at '%s'",
                        WorkflowEngine.MAX_CHAIN, stateId);
            }
            var refusedComposition = passage.entered(Routing.stateOf(units.of(frames.stack()), stateId));
            if (refusedComposition.isPresent()) {
                return EngineStep.ConditionRaised.raise(passage.finished(), WorkflowEngine.PRECONDITION_UNMET,
                        refusedComposition.orElseThrow(), parts.clock().now(), advance.settlements());
            }
            // Read again: the entry may have composed a version, whose unit declares the state from here on.
            var node = Routing.stateOf(units.of(frames.stack()), stateId);
            if (PlanPause.holds(advance.status(), node, PlanPause.Stage.AT_NODE, taskBoundary)) {
                return hold(node);
            }
            var spawned = spawnedJobId;
            spawnedJobId = null;
            var next = behave(node, spawned);
            if (next instanceof Next.Stop(var step)) {
                return step;
            }
            stateId = ((Next.Go) next).stateId();
        }
    }

    /** What the behaviour of a state leaves the walk with: the state to go on at, or the step the advance ends in. */
    private sealed interface Next {

        /** @param stateId the state the walk goes on at */
        record Go(String stateId) implements Next {
        }

        /** @param step the step the advance ends in */
        record Stop(EngineStep step) implements Next {
        }
    }

    /** Runs the behaviour of the state just entered. */
    private Next behave(StateNode node, @Nullable String spawned) {
        return switch (node.behavior()) {
            case StateBehavior.AutoStep auto ->
                switch (primitives.run(node, auto.primitiveId(), auto.transitions(), Map.of())) {
                    case PrimitiveRuns.PrimitiveRun.Raised(var conditionKind, var facts) ->
                        new Next.Stop(EngineStep.ConditionRaised.raise(passage.finished(), conditionKind, facts,
                                parts.clock().now(), advance.settlements()));
                    case PrimitiveRuns.PrimitiveRun.Routed(var targetStateId, var spawnedJob) -> {
                        spawnedJobId = spawnedJob;
                        yield new Next.Go(targetStateId);
                    }
                };
            case StateBehavior.SubWorkflowCall call -> call(node, call);
            case StateBehavior.TerminalState _ -> frames.stack().isEmpty()
                    ? new Next.Stop(ended(passage.finished(), node))
                    : new Next.Go(returnThroughFrame(Routing.terminalOutcomeOf(node).id()));
            case StateBehavior.JobStep job -> parkJob(node, job, spawned)
                    .<Next>map(Next.Go::new)
                    .orElseGet(() -> new Next.Stop(resting(passage.finished(), node)));
            case StateBehavior.ModelJob modelJob -> {
                parkTasks(node, modelJob);
                yield new Next.Stop(resting(passage.finished(), node));
            }
            case StateBehavior.InteractiveLinks _, StateBehavior.QuestionWait _ ->
                new Next.Stop(resting(passage.finished(), node));
        };
    }

    /**
     * Walks on at the target of a primitive an event resumed, or raises the condition its reason maps to over the
     * status the advance started from: nothing but an operator act's slot fill changed the advance before the
     * primitive, and a raised condition keeps neither.
     */
    private EngineStep fromOrRaise(WorkflowStatus status, PrimitiveRuns.PrimitiveRun primitiveRun) {
        return switch (primitiveRun) {
            case PrimitiveRuns.PrimitiveRun.Raised(var conditionKind, var facts) -> EngineStep.ConditionRaised
                    .raise(status, conditionKind, facts, parts.clock().now(), advance.settlements());
            case PrimitiveRuns.PrimitiveRun.Routed(var targetStateId, var spawnedJob) -> {
                spawnedJobId = spawnedJob;
                yield from(targetStateId);
            }
        };
    }

    /** Leaves a resting state by the outcome its event reports and answers the target of the transition it selects. */
    private String leftBy(StateNode node, List<OutcomeTransition> routes,
            String outcome) {
        var transition = Routing.transitionOf(node, routes, outcome, Map.of());
        passage.left(node, outcome, null, transition);
        return transition.targetStateId();
    }

    private EngineStep resolve(WorkflowStatus status, StateNode node, StateBehavior.QuestionWait question,
            EngineEvent.QuestionResolved resolved) {
        var read = parts.ports().questions()
                .read(new QuestionRecordReader.ReadRequest(status.scopeId(), resolved.questionId()));
        return switch (read) {
            case QuestionRead.Resolved(var outcome) when outcome.equals(resolved.outcome()) ->
                from(leftBy(node, question.transitions(), outcome));
            case QuestionRead.Resolved(var outcome) -> throw new IllegalArgumentException(
                    "the question %s resolved with '%s', not with '%s'".formatted(resolved.questionId(), outcome,
                            resolved.outcome()));
            case QuestionRead.Open _ -> throw new IllegalArgumentException(
                    "the question %s is still open".formatted(resolved.questionId()));
            case QuestionRead.Unreadable(var reason) -> {
                var facts = new LinkedHashMap<String, String>();
                facts.put("question_id", resolved.questionId());
                facts.put("reason", reason);
                yield EngineStep.ConditionRaised.raise(status, WorkflowEngine.PRECONDITION_UNMET, facts,
                        parts.clock().now());
            }
        };
    }

    /**
     * Holds the plan at the state the advance stands at, one transition after the point its pause names: the
     * transition into the state stamps {@code pause.reached_at} in the same status write, and the state's behaviour
     * does not run. A plan already paused keeps the instant its act stamped and its status unchanged.
     */
    private EngineStep hold(StateNode node) {
        var status = advance.status();
        var stamped = PlanPause.reached(status, parts.clock());
        if (stamped != status) {
            advance.status(stamped);
            return resting(passage.finished(), node);
        }
        if (transitions > 0) {
            // The advance ran transitions before this hold (leaving the merge section, for one): their history lines
            // and the instant of the advance belong to the status the hold persists.
            return resting(passage.finished(), node);
        }
        return resting(status, node);
    }

    /**
     * Calls a sub-workflow: binds the inputs of the call, takes the slots the call consumed out of the status, pushes
     * the frame and goes on at the state the entry binds. A refused bind leaves the state and the stack as they are
     * and raises {@code precondition_unmet}.
     */
    private Next call(StateNode node, StateBehavior.SubWorkflowCall call) {
        var callee = units.byId(call.subWorkflowId());
        return switch (calls.bind(node, call, units.of(frames.stack()), callee)) {
            case CallBinding.Binding.Refused(var facts) -> new Next.Stop(EngineStep.ConditionRaised.raise(
                    passage.finished(), WorkflowEngine.PRECONDITION_UNMET, facts, parts.clock().now(),
                    advance.settlements()));
            case CallBinding.Binding.Bound(var frame, var entryStateId, var remainingSlots) -> {
                var status = advance.status();
                if (!remainingSlots.equals(status.slots())) {
                    advance.status(status.toBuilder().slots(remainingSlots).build());
                }
                frames.push(frame);
                yield new Next.Go(entryStateId);
            }
        };
    }

    /**
     * Returns through the top frame: the state the scope stands at is left by the outcome, exactly one frame is
     * popped, and the calling state routes the outcome over the result record of the frame.
     *
     * @return the target of the calling state's transition, in the calling unit
     */
    private String returnThroughFrame(String outcome) {
        passage.left(current(), outcome, null, null);
        var returned = frames.pop();
        var caller = Routing.stateOf(units.of(frames.stack()), returned.frame().callerStateId());
        if (!(caller.behavior() instanceof StateBehavior.SubWorkflowCall call)) {
            throw EngineParts.fault(Reason.UNRESOLVED_NAME, "the calling state '%s' of the frame is no call state",
                    caller.id());
        }
        var transition = Routing.transitionOf(caller, call.transitions(), outcome, returned.result());
        passage.left(caller, outcome, null, transition);
        return transition.targetStateId();
    }

    /**
     * Binds a job state to its job: the composite job state to itself, the job state to the job a job-starting
     * outcome just reported or, without one, to the job the starter starts now.
     *
     * @return the target of the {@code refused} transition when the starter refused the start; empty when the state
     *         is parked
     */
    private Optional<String> parkJob(StateNode node, StateBehavior.JobStep job, @Nullable String spawned) {
        var status = advance.status();
        if (job.composite()) {
            advance.status(status.toBuilder().activeJob(new ActiveJob(node.id(), node.id())).build());
            return Optional.empty();
        }
        var jobId = spawned;
        if (jobId == null) {
            var started = parts.ports().jobs().start(JobStarter.StartRequest.builder()
                    .scopeId(status.scopeId())
                    .stateId(node.id())
                    .primitiveId(job.primitiveId())
                    .build());
            if (!(started instanceof JobStarter.StartResult.Started(var startedId))) {
                return Optional.of(leftBy(node, job.transitions(), REFUSED));
            }
            jobId = startedId;
        }
        var kind = new JobStarter.StartResult.Started(jobId).kind().wireName();
        advance.status(status.toBuilder()
                .activeJob(new ActiveJob(node.id(), jobId))
                .activeJobs(Map.of(job.primitiveId(), JobEntry.builder()
                        .jobId(jobId)
                        .kind(kind)
                        .status("queued")
                        .startedAt(parts.clock().now())
                        .build()))
                .build());
        return Optional.empty();
    }

    /**
     * Creates the queue task of a task state for the one entity of its kind and binds the state to itself.
     *
     * @throws IllegalStateException for a fan-out state ({@code each}, {@code role each}), whose entity list the
     *                               package that computes it parks
     */
    private void parkTasks(StateNode node, StateBehavior.ModelJob modelJob) {
        var role = modelJob.roleName();
        if (modelJob.fanOutPrimitiveId() != null || role == null) {
            throw new IllegalStateException("the fan-out task state '%s' is not parked by this engine"
                    .formatted(node.id()));
        }
        var status = advance.status();
        var entity = modelJob.entityKind();
        var created = parts.ports().tasks().create(QueueTaskCreator.CreateRequest.builder()
                .scopeId(status.scopeId())
                .stateId(node.id())
                .entityKey(entity)
                .role(role)
                .build());
        advance.status(status.toBuilder()
                .activeJob(new ActiveJob(node.id(), node.id()))
                .activeTasks(Map.of(entity, TaskEntry.builder()
                        .queueTaskId(created.queueTaskId())
                        .role(role)
                        .state("queued")
                        .outcome(null)
                        .reason(null)
                        .build()))
                .build());
    }

    private EngineStep ended(WorkflowStatus status, StateNode terminal) {
        var outcome = Routing.terminalOutcomeOf(terminal);
        return new EngineStep.Ended(passage.ended(status, outcome.id()), outcome.id(), outcome.outcomeClass(),
                advance.settlements());
    }

    private EngineStep resting(WorkflowStatus status, StateNode node) {
        return new EngineStep.Resting(status, node.id(), parts.awaitedEventOf(node.behavior()),
                advance.settlements());
    }
}
