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

import java.io.Serial;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.id.CorrelationId;
import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.ProgressAwakeClock;
import de.planmarshall.core.spi.JobStarter;
import de.planmarshall.core.spi.Primitive;
import de.planmarshall.core.spi.PrimitiveRegistry;
import de.planmarshall.core.spi.Provenance;
import de.planmarshall.core.spi.Provenance.Trigger;
import de.planmarshall.core.spi.QuestionRecordReader;
import de.planmarshall.core.spi.QueueTaskCreator;
import de.planmarshall.core.spi.WorkflowClock;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.PlanHistory;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.plan.CompositionEvent;
import de.planmarshall.workflow.plan.CompositionResult;
import de.planmarshall.workflow.plan.InstanceComposition;
import de.planmarshall.workflow.plan.InstanceUnits;
import de.planmarshall.workflow.verify.VerificationResult;
import de.planmarshall.workflow.verify.WorkflowCatalog;
import de.planmarshall.workflow.verify.WorkflowValidator;

/**
 * The deterministic interpreter of one workflow unit (PM-IMPL-5; PM-WF-1: only verified units run; PM-WF-16: sub-workflow
 * calls with a persisted call stack; PM-ARCH-4: every run state lives in the status store).
 * <p>
 * The engine accepts a unit only when {@link WorkflowValidator} reports no violation for it and for every sub-workflow
 * it calls, directly or through another sub-workflow ({@link UnverifiedUnitException}). That is what makes an outcome
 * without a transition impossible: a verified unit routes every outcome of every primitive it names, so an outcome
 * that finds no transition at run time is an {@link InternalFaultException}, never a fallback.
 * <p>
 * One advance runs from the current state and chains in one transaction:
 * <ul>
 * <li>an {@code auto} state runs its primitive through the {@link PrimitiveRegistry} and takes the transition of the
 * returned outcome; a reason of the outcome that maps to a condition kind raises that condition instead, with the
 * primitive, the outcome, the reason and the bounded facts of the result as its facts, and a reason the outcome does
 * not declare is an {@link InternalFaultException};</li>
 * <li>a {@code call} state pushes a frame (the calling unit and state, the sub-workflow, the entry
 * the call goes through, the bound arguments, {@code pushed_at} from the {@link WorkflowClock}) and enters the
 * sub-workflow at the state that entry binds, the entry the call names or the callee's sole entry when the call names
 * none; the frame and its entry are written with the status in the transaction of the call; the phase of the scope is
 * the phase sub-workflow on the stack, which the callee shares;</li>
 * <li>a terminal state of a sub-workflow pops exactly one frame and takes the calling state's transition of the
 * returned outcome; of an outcome routed twice, the one whose result guard holds over the frame's result record, the
 * facts the sub-workflow's primitives returned in this advance;</li>
 * <li>a terminal state of the top-level unit ends the unit ({@link EngineStep.Ended});</li>
 * <li>every other state (a link, job, composite job, task or question state) rests ({@link EngineStep.Resting}).</li>
 * </ul>
 * Entering a resting state parks it in the same status write: a {@code job} state binds the job a job-starting outcome
 * just reported, or starts its job through the {@link JobStarter} and binds that ({@code active_job},
 * {@code active_jobs}); a refused start is routed as the state's {@code refused} outcome. A {@code composite_job} state
 * binds itself; a task state creates its queue task through the {@link QueueTaskCreator} ({@code active_tasks}). A
 * resting state whose binding is in the store only waits: an advance after a restart never starts its job again. The
 * wait of the state ({@link RestingWait}) is derived from the store, and only the {@link EngineEvent} it waits for
 * resumes it ({@link #advance(WorkflowStatus, EngineEvent)}): a settled job routes its fate, settled tasks the evaluated
 * outcome, a time event re-runs the composite job's primitive, and a question resolution routes the outcome the record
 * read through the {@link QuestionRecordReader} reports. Waiting on a job is an engine event, never a link.
 * <p>
 * The advance returns the new status with {@code updated_at} from the clock; the caller writes it in the transaction
 * of the advance ({@link #advance(WorkflowStatus, WorkflowStatusStore, ScopeTransaction)}). Leaving a state clears the
 * job and task bindings of the state, and the engine holds no state outside the status. The engine counts no retry
 * itself: the retrying primitives count through
 * {@link RetryCounters}, and the engine drops the retry counts of every state of a sub-workflow when it pops or unwinds
 * the frame of that sub-workflow, in the same status write; entering and leaving states within a frame keeps them.
 * <p>
 * A condition overlay stops the scope where it is: {@link #raise(WorkflowStatus, String, Map)} sets it without changing
 * state, phase or call stack, an advance of a scope that carries one returns it unchanged, and
 * {@link #unwindToFallback(WorkflowStatus, String)} takes the fallback of a spent condition budget, unwinding every frame
 * in one transaction without taking a caller's {@code stepped_out} transition.
 * <p>
 * The operator's pause of a plan ({@link WorkflowStatus#activity()}) holds it at the point its record names: a pause
 * after the current task holds at the state the settlement of the work that runs reaches, a pause after the current
 * phase holds where the phase sub-workflow returns to the plan unit, and a pause at once holds before any work starts
 * unless the plan is inside the rebase-to-merge section of the merge path, which it runs to its end first. The
 * transition that reaches the point stamps {@code pause.reached_at}; the hold is an {@link EngineStep.Resting} at the
 * current state, and the engine starts no task or job and routes no event of a paused plan.
 * <p>
 * This class is the engine's public face. One advance is an {@link Advance} that an {@link EngineWalk} walks, behind
 * the interface {@link StateWalk}: the loop over the states, the route by an
 * outcome, the call and the return through a frame, the step-out and the fallback. What the scope does between two
 * states, its phase, its history lines, its waits and the version a server event composes, is in
 * {@link StatePassage}, which the walk tells every state it enters and leaves. Two operations move no state and need
 * no walk: the composition of an operator event, and the hold of a condition the fallback clears; this class asks the
 * passage for them itself.
 *
 * @since 0.1
 */
public final class WorkflowEngine {

    /** The outcome a sub-workflow returns when it is left early. */
    public static final String STEPPED_OUT = "stepped_out";

    /** The condition a refused composition of a server event raises on the composing transition. */
    public static final String PRECONDITION_UNMET = "precondition_unmet";

    /** The transitions one advance may chain at most; a verified unit never comes near it. */
    static final int MAX_CHAIN = 1_000;

    private static final String ARG_STATUS = "status";
    private static final String ARG_HISTORY = "history";
    private static final String ARG_EVENT = "event";
    private static final String ARG_STORE = "store";
    private static final String ARG_TRANSACTION = "transaction";

    private final WorkflowDefinition unit;
    private final EngineParts parts;
    private final WorkflowClock clock;
    private final ProgressAwakeClock progress;
    private final Supplier<String> project;
    private final RandomGenerator ids;

    /**
     * The ports through which the engine causes and observes what lies outside the status store.
     *
     * @param jobs        starts the job of a job state
     * @param tasks       creates the queue task of a task state
     * @param questions   reads the question record a question state waits on
     * @param clock       the clock of {@code updated_at}, {@code pushed_at}, {@code raised_at} and a job's start
     * @param progress    the in-memory awake-clock stamp of a scope's progress, read by the stall detector; {@code null}
     *                    when the runtime records none
     * @param project     the project the engine writes for; a wired {@code progress} requires a supplier that returns a
     *                    non-null, non-empty project id, and a {@code null} or empty id is refused at the stamp.
     *                    {@link de.planmarshall.core.service.ProgressAwakeClock#NONE} never reads the supplier, so an
     *                    engine that records no stamp runs without one
     * @param composition composes and records the plan instance versions; {@code null} for a scope that composes none
     * @param units       reads the units of the version in force; {@code null} runs the verified unit the engine was
     *                    built with
     * @param guardFacts  the values the guard of a link reads when the operator acts on it; {@code null} leaves the
     *                    guards to the caller, and a link whose guard carries {@code depends_on_config} is then an
     *                    internal fault
     * @since 0.1
     */
    @Builder
    public record Ports(JobStarter jobs, QueueTaskCreator tasks, QuestionRecordReader questions, WorkflowClock clock,
    RandomGenerator ids,
    @Nullable InputBindingContext bindingContext,
    @Nullable InstanceComposition composition,
    @Nullable InstanceUnits units,
    @Nullable ProgressAwakeClock progress,
    @Nullable Supplier<String> project,
    @Nullable WaitSlices waits,
    GuardEvaluator.@Nullable GuardFacts guardFacts) {

        /** @throws NullPointerException if a port other than the two instance ports is {@code null} */
        public Ports {
            Objects.requireNonNull(jobs, "jobs");
            Objects.requireNonNull(tasks, "tasks");
            Objects.requireNonNull(questions, "questions");
            Objects.requireNonNull(clock, "clock");
            Objects.requireNonNull(ids, "ids");
        }
    }

    /**
     * Binds the parameter record of a primitive the engine runs: the parameters the engine resolves from state.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface ParameterBinder {

        /**
         * @param primitive the primitive the current state runs
         * @param status    the status of the scope at the state
         * @return the parameter record, an instance of {@link Primitive#parameterType()}
         */
        Record bind(Primitive<?, ?> primitive, WorkflowStatus status);

        /**
         * Binds the parameters of a primitive an operator act runs, with the operator's submission for the link's free
         * parameters. A binder that reads the submission overrides it; the default ignores it and binds from the status
         * alone, as every non-operator caller does.
         *
         * @param primitive  the primitive the current state runs
         * @param status     the status of the scope at the state
         * @param parameters the operator's submission for the link's free parameters, by name; empty for a link without
         *                   one
         * @return the parameter record, an instance of {@link Primitive#parameterType()}
         */
        default Record bind(Primitive<?, ?> primitive, WorkflowStatus status, Map<String, String> parameters) {
            if (!parameters.isEmpty()) {
                throw new UnsupportedOperationException(
                        "the binder of '%s' accepts no operator link parameters; install a parameter-aware binder"
                                .formatted(primitive.id()));
            }
            return bind(primitive, status);
        }
    }

    /**
     * Creates the engine of a unit after verifying it and every sub-workflow it calls.
     *
     * @param unit      the top-level unit
     * @param catalog   the sub-workflows the units may call
     * @param validator the verifier, built over the same primitives and catalog
     * @param registry  the primitives the units name
     * @param binder    the binder of the parameters of a primitive
     * @param ports     the ports of jobs, queue tasks, question records and time
     * @throws NullPointerException    if an argument is {@code null}
     * @throws UnverifiedUnitException if the unit, or a sub-workflow it calls, violates a rule of the verifier, or a
     *                                 called sub-workflow is not in the catalog
     */
    public WorkflowEngine(WorkflowDefinition unit, WorkflowCatalog catalog, WorkflowValidator validator,
            PrimitiveRegistry registry, ParameterBinder binder, Ports ports) {
        this.unit = Objects.requireNonNull(unit, "unit");
        Objects.requireNonNull(catalog, "catalog");
        Objects.requireNonNull(validator, "validator");
        Objects.requireNonNull(registry, "registry");
        Objects.requireNonNull(binder, "binder");
        Objects.requireNonNull(ports, "ports");
        this.clock = ports.clock();
        var wiredProgress = ports.progress();
        this.progress = wiredProgress == null ? ProgressAwakeClock.NONE : wiredProgress;
        var wiredProject = ports.project();
        this.project = wiredProject == null ? () -> "" : wiredProject;
        this.ids = ports.ids();
        var verified = new LinkedHashMap<String, WorkflowDefinition>();
        verifyWithCallees(unit, catalog, validator, verified);
        this.parts = new EngineParts(unit, Collections.unmodifiableMap(verified), registry, binder, ports);
    }

    /** @return the top-level unit the engine runs */
    public WorkflowDefinition unit() {
        return unit;
    }

    /**
     * Starts a scope at the unit's start state and chains from there, without a title.
     *
     * @param scopeType the type of the scope
     * @param scopeId   the plan or epic id; {@code null} for the workspace and the machine scope
     * @return the step the start ends in, with the first status of the scope
     * @throws IllegalArgumentException if the unit declares no start state (a unit with entries is called, never
     *                                  started), or the scope does not fit the status store
     */
    public EngineStep start(JournalScopeType scopeType, @Nullable String scopeId) {
        return start(scopeType, scopeId, null);
    }

    /**
     * Starts a scope at the unit's start state and chains from there, recording the plan's title in the first status.
     *
     * @param scopeType the type of the scope
     * @param scopeId   the plan or epic id; {@code null} for the workspace and the machine scope
     * @param title     the plan's title, which the creating caller hands in; {@code null} when it has none
     * @return the step the start ends in, with the first status of the scope
     * @throws IllegalArgumentException if the unit declares no start state (a unit with entries is called, never
     *                                  started), the title lies outside the schema, or the scope does not fit the
     *                                  status store
     */
    public EngineStep start(JournalScopeType scopeType, @Nullable String scopeId, @Nullable String title) {
        var status = initialStatus(scopeType, scopeId, title);
        return walk(status, null, null, Provenance.of(Trigger.START)).start();
    }

    /**
     * Starts a scope at the unit's start state, composing version 1 of a plan instance in the same creation
     * transaction, and chains from there.
     * <p>
     * {@code start} is the creation's composition event (Workflow DSL § Versions &amp; Composition Events): the version
     * is composed before the first state is entered, so it is in force from the plan's first state, and a refused
     * creation composition creates no plan.
     *
     * @param scopeType   the type of the scope
     * @param scopeId     the plan or epic id; {@code null} for the workspace and the machine scope
     * @param store       the status store of the scope
     * @param transaction the transaction that creates the scope
     * @param history     the plan's history
     * @return the step the start ends in, with the first status of the scope; the refused creation composition as a
     *         {@link EngineStep.ConditionRaised} of kind {@value #PRECONDITION_UNMET} carrying the refusal's reason
     *         and violations, with the status not written, so the caller creates no plan and commits only the
     *         composition log line
     * @throws IllegalArgumentException if the unit declares no start state, or the scope does not fit the status store
     */
    public EngineStep start(JournalScopeType scopeType, @Nullable String scopeId, WorkflowStatusStore store,
            ScopeTransaction transaction, PlanHistory history) {
        return start(scopeType, scopeId, null, store, transaction, history);
    }

    /**
     * Starts a scope at the unit's start state, recording the plan's title and composing version 1 of a plan instance
     * in the same creation transaction, and chains from there.
     * <p>
     * {@code start} is the creation's composition event (Workflow DSL § Versions &amp; Composition Events): the version
     * is composed before the first state is entered, so it is in force from the plan's first state, and a refused
     * creation composition creates no plan.
     *
     * @param scopeType   the type of the scope
     * @param scopeId     the plan or epic id; {@code null} for the workspace and the machine scope
     * @param title       the plan's title, which the creating caller hands in; {@code null} when it has none
     * @param store       the status store of the scope
     * @param transaction the transaction that creates the scope
     * @param history     the plan's history
     * @return the step the start ends in, with the first status of the scope; the refused creation composition as a
     *         {@link EngineStep.ConditionRaised} of kind {@value #PRECONDITION_UNMET} carrying the refusal's reason
     *         and violations, with the status not written, so the caller creates no plan and commits only the
     *         composition log line
     * @throws IllegalArgumentException if the unit declares no start state, the title lies outside the schema, or the
     *                                  scope does not fit the status store
     */
    public EngineStep start(JournalScopeType scopeType, @Nullable String scopeId, @Nullable String title,
            WorkflowStatusStore store, ScopeTransaction transaction, PlanHistory history) {
        Objects.requireNonNull(store, ARG_STORE);
        Objects.requireNonNull(transaction, ARG_TRANSACTION);
        Objects.requireNonNull(history, ARG_HISTORY);
        var before = initialStatus(scopeType, scopeId, title);
        var walk = walk(before, history, transaction, Provenance.of(Trigger.START));
        var refused = walk.composeStart();
        if (refused.isPresent()) {
            return EngineStep.ConditionRaised.raise(before, PRECONDITION_UNMET, refused.orElseThrow(), clock.now());
        }
        return persisted(before, walk.start(), store, transaction);
    }

    private WorkflowStatus initialStatus(JournalScopeType scopeType, @Nullable String scopeId,
            @Nullable String title) {
        var startState = Routing.startStateOf(unit);
        var now = clock.now();
        var status = WorkflowStatus.builder()
                .scopeType(scopeType)
                .scopeId(scopeId)
                .title(title)
                .phase(ScopePhase.initial(scopeType))
                .state(startState.id())
                .callStack(List.of())
                .policyCounters(Map.of())
                .waiverRequests(List.of())
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .createdAt(now)
                .phaseEnteredAt(now)
                .updatedAt(now)
                .retained(Map.of())
                .build();
        stamp(scopeType, scopeId);
        return status;
    }

    /**
     * Composes an operator or configuration event ({@code config_adopted}, {@code waiver}, {@code override}) at the
     * scope's position and puts its version in force from the next transition: the state does not move, and a version
     * is never in force mid-state (Workflow DSL § Versions &amp; Composition Events, item 1).
     * <p>
     * The status and the version's history line are written in {@code transaction}; a refused version leaves the
     * version in force and is returned as the result, its attempt logged in the same transaction. The version's files
     * are staged in that transaction, so the transition that runs the new version is a later advance, after this call
     * committed; an advance inside this transaction reads the committed store and does not see the staged version, so
     * the caller commits before it advances.
     *
     * @param status      the status of the scope
     * @param event       the operator or configuration event
     * @param store       the status store of the scope
     * @param transaction the transaction of the advance
     * @param history     the plan's history
     * @return the status after the composition, with the version in force, and the composition's result
     * @throws IllegalArgumentException if the event is a server event, or the scope is no plan scope
     * @throws IllegalStateException    if the engine carries no instance composition
     */
    public OperatorComposition composeOperatorEvent(WorkflowStatus status, CompositionEvent event,
            WorkflowStatusStore store, ScopeTransaction transaction, PlanHistory history) {
        Objects.requireNonNull(status, ARG_STATUS);
        Objects.requireNonNull(event, ARG_EVENT);
        Objects.requireNonNull(store, ARG_STORE);
        Objects.requireNonNull(transaction, ARG_TRANSACTION);
        Objects.requireNonNull(history, ARG_HISTORY);
        if (event.trigger() != CompositionEvent.Trigger.OPERATOR) {
            throw new IllegalArgumentException("the event '%s' is no operator or configuration event"
                    .formatted(event.wireName()));
        }
        if (status.scopeType() != JournalScopeType.PLAN) {
            throw new IllegalArgumentException("the %s scope composes no plan instance"
                    .formatted(status.scopeType().wireName()));
        }
        var projectId = progress == ProgressAwakeClock.NONE ? null : projectId();
        var advance = advanceOf(status, history, transaction, null);
        var passage = new StatePassage(parts, advance, new UnitsInForce(parts, advance),
                new Frames(CallStack.fromStore(status.callStack())));
        var result = passage.composeOperator(event);
        var composed = passage.flushed();
        if (projectId != null) {
            stamp(projectId, composed.scopeType(), composed.scopeId());
        }
        store.write(transaction, composed);
        return new OperatorComposition(composed, result);
    }

    /**
     * The outcome of composing an operator or configuration event: the status with the version in force, and the
     * composition's result, the refusal of a version the position rule or a check refused included.
     *
     * @param status the status after the composition
     * @param result the composition's result
     * @since 0.1
     */
    public record OperatorComposition(WorkflowStatus status, CompositionResult result) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public OperatorComposition {
            Objects.requireNonNull(status, ARG_STATUS);
            Objects.requireNonNull(result, "result");
        }
    }

    /**
     * Advances a scope from its current state. A scope that ended, that carries a condition, or that rests in a parked
     * state or a link or question state is returned unchanged; a job, composite job or task state the store binds
     * nothing to is parked now; from any other state the engine chains until the scope rests or ends. A primitive whose
     * result carries a reason that maps to a condition raises that condition instead of taking its transition, so any
     * state that runs a primitive can end the advance in {@link EngineStep.ConditionRaised}.
     *
     * @param status the status of the scope as the store holds it
     * @return the step the advance ends in, the condition a reason raised included
     * @throws InternalFaultException if the status names a state or sub-workflow the verified units do not hold, a
     *                                primitive returns an outcome its state does not route, or the chain does not end
     */
    public EngineStep advance(WorkflowStatus status) {
        return walk(status, null, null, Provenance.of(Trigger.RESUME)).resume();
    }

    /**
     * Resumes a resting state by the event it waits for: the state routes the event's outcome, the binding of the state
     * is cleared in the transition that leaves it, and the engine chains on. A job state routes the fate of its settled
     * job, a task state the outcome its tasks were evaluated to, a composite job state the outcome its primitive returns
     * when it runs again on the event, and a question state the resolution the question record reports.
     *
     * @param status the status of the scope as the store holds it
     * @param event  the event
     * @return the step the advance ends in; the raised condition {@code precondition_unmet} when the question record
     *         of a resolution cannot be read; the condition a resolved primitive's reason maps to instead of its
     *         transition; the status unchanged when the scope carries a condition
     * @throws IllegalArgumentException if the event is not the one the current state waits for, or the question record
     *                                  is still open or resolved with another outcome; the status stays as it is
     * @throws InternalFaultException   see {@link #advance(WorkflowStatus)}
     */
    public EngineStep advance(WorkflowStatus status, EngineEvent event) {
        Objects.requireNonNull(event, ARG_EVENT);
        return walk(status, null, null, provenanceOf(event)).resume(event);
    }

    /**
     * The cause of an advance an event resumes: the trigger of the event's kind, with the job id of a settled job, the
     * question id of a resolved question, or {@code <state id>/<link id>} of an operator act as its reference.
     *
     * @param event the event that resumes the resting state
     * @return the provenance of the commands the advance runs
     */
    static Provenance provenanceOf(EngineEvent event) {
        return switch (event) {
            case EngineEvent.JobSettled settled -> new Provenance(Trigger.JOB_SETTLED, settled.jobId());
            case EngineEvent.TasksSettled _ -> Provenance.of(Trigger.TASKS_SETTLED);
            case EngineEvent.QuestionResolved resolved ->
                new Provenance(Trigger.QUESTION_RESOLVED, resolved.questionId());
            case EngineEvent.OperatorAct act ->
                new Provenance(Trigger.OPERATOR_ACT, act.stateId() + "/" + act.linkId());
            case EngineEvent.TimeElapsed _ -> Provenance.of(Trigger.TIME_ELAPSED);
        };
    }

    /**
     * Advances a scope and adds the new status to the transaction of the advance, so the state change and the other
     * writes of the transaction are one journaled write. A status the advance did not change is not written again.
     *
     * @param status      the status of the scope as the store holds it
     * @param store       the status store of the scope
     * @param transaction the open transaction of the scope
     * @return the step the advance ends in
     * @throws InternalFaultException see {@link #advance(WorkflowStatus)}
     */
    public EngineStep advance(WorkflowStatus status, WorkflowStatusStore store, ScopeTransaction transaction) {
        return persisted(status, walk(status, null, transaction, Provenance.of(Trigger.RESUME)).resume(), store,
                transaction);
    }

    /**
     * Advances a scope, adds the new status to the transaction of the advance, and appends the history lines the
     * advance produced to the plan's history in the same transaction, so the state change and its history are one
     * journaled write.
     *
     * @param status          the status of the scope as the store holds it
     * @param store           the status store of the scope
     * @param transaction     the open transaction of the scope
     * @param history         the plan's history
     * @return the step the advance ends in
     * @throws InternalFaultException see {@link #advance(WorkflowStatus)}
     */
    public EngineStep advance(WorkflowStatus status, WorkflowStatusStore store, ScopeTransaction transaction,
            PlanHistory history) {
        Objects.requireNonNull(history, ARG_HISTORY);
        return persisted(status, walk(status, history, transaction, Provenance.of(Trigger.RESUME)).resume(), store,
                transaction);
    }

    /**
     * Resumes a resting state by an event and adds the new status to the transaction of the advance.
     *
     * @param status      the status of the scope as the store holds it
     * @param event       the event
     * @param store       the status store of the scope
     * @param transaction the open transaction of the scope
     * @return the step the advance ends in
     * @throws IllegalArgumentException see {@link #advance(WorkflowStatus, EngineEvent)}
     */
    public EngineStep advance(WorkflowStatus status, EngineEvent event, WorkflowStatusStore store,
            ScopeTransaction transaction) {
        Objects.requireNonNull(event, ARG_EVENT);
        return persisted(status, walk(status, null, transaction, provenanceOf(event)).resume(event), store,
                transaction);
    }

    /**
     * Resumes a resting state by an event, adds the new status to the transaction of the advance, and appends the
     * history lines the advance produced to the plan's history in the same transaction.
     *
     * @param status          the status of the scope as the store holds it
     * @param event           the event
     * @param store           the status store of the scope
     * @param transaction     the open transaction of the scope
     * @param history         the plan's history
     * @return the step the advance ends in
     * @throws IllegalArgumentException see {@link #advance(WorkflowStatus, EngineEvent)}
     */
    public EngineStep advance(WorkflowStatus status, EngineEvent event, WorkflowStatusStore store,
            ScopeTransaction transaction, PlanHistory history) {
        Objects.requireNonNull(history, ARG_HISTORY);
        Objects.requireNonNull(event, ARG_EVENT);
        return persisted(status, walk(status, history, transaction, provenanceOf(event)).resume(event), store,
                transaction);
    }

    /**
     * @param status the status of a scope
     * @return what the current state waits for; empty when it is no resting state
     */
    public Optional<RestingWait> restingWait(WorkflowStatus status) {
        Objects.requireNonNull(status, ARG_STATUS);
        return walk(status, null, null, null).restingWait();
    }

    /**
     * The walk of one advance. Every advance draws its correlation id here, before anything else of it runs.
     */
    private StateWalk walk(WorkflowStatus status, @Nullable PlanHistory history,
            @Nullable ScopeTransaction transaction, @Nullable Provenance provenance) {
        return new EngineWalk(parts, advanceOf(status, history, transaction, provenance));
    }

    private Advance advanceOf(WorkflowStatus status, @Nullable PlanHistory history,
            @Nullable ScopeTransaction transaction, @Nullable Provenance provenance) {
        Objects.requireNonNull(status, ARG_STATUS);
        return new Advance(status, history, transaction, provenance, CorrelationId.random(ids));
    }

    /**
     * @return the project the engine writes for; a port that names no project is refused, so a stamp is never keyed
     *         under a value the detector cannot match
     * @throws NullPointerException     if the port answers {@code null}
     * @throws IllegalArgumentException if the port answers the empty string, which no detector matches
     */
    private String projectId() {
        var id = Objects.requireNonNull(project.get(), "project");
        if (id.isEmpty()) {
            throw new IllegalArgumentException("the project port names no project");
        }
        return id;
    }

    /** Records the awake-clock stamp of a progress at the scope; a runtime that wires no clock records nothing. */
    private void stamp(JournalScopeType scopeType, @Nullable String scopeId) {
        if (progress != ProgressAwakeClock.NONE) {
            stamp(projectId(), scopeType, scopeId);
        }
    }

    /** Records the awake-clock stamp of a progress at the scope under the project already validated. */
    private void stamp(String projectId, JournalScopeType scopeType, @Nullable String scopeId) {
        progress.progressed(projectId, scopeType, scopeId, System.nanoTime());
    }

    private EngineStep persisted(WorkflowStatus before, EngineStep step, WorkflowStatusStore store,
            ScopeTransaction transaction) {
        Objects.requireNonNull(store, ARG_STORE);
        Objects.requireNonNull(transaction, ARG_TRANSACTION);
        if (step.status() != before) {
            stamp(step.status().scopeType(), step.status().scopeId());
        }
        return withStatus(step, store.writeTransition(transaction, before, step.status()));
    }

    /** The step with the status the transaction writes, so the next advance starts from what the store holds. */
    private static EngineStep withStatus(EngineStep step, WorkflowStatus written) {
        if (written == step.status()) {
            return step;
        }
        return switch (step) {
            case EngineStep.Resting(_, var stateId, var awaited, var settlements) ->
                new EngineStep.Resting(written, stateId, awaited, settlements);
            case EngineStep.Ended(_, var outcomeId, var outcomeClass, var settlements) ->
                new EngineStep.Ended(written, outcomeId, outcomeClass, settlements);
            case EngineStep.ConditionRaised(_, var kind, var facts, var settlements) ->
                new EngineStep.ConditionRaised(written, kind, facts, settlements);
        };
    }

    /**
     * Leaves the current sub-workflow through its step-out: exactly one frame unwinds, and the calling state routes the
     * outcome {@value #STEPPED_OUT}. This is the implicit {@code step_out} of a resting link state of an operator wait
     * in a sub-workflow.
     *
     * @param status the status of a scope inside a sub-workflow
     * @return the step the caller's routing of the step-out ends in
     * @throws IllegalStateException if the scope is in no sub-workflow, carries a condition, or does not rest on a link
     *                               state
     */
    public EngineStep stepOut(WorkflowStatus status) {
        return walk(Objects.requireNonNull(status, ARG_STATUS), null, null, Provenance.of(Trigger.STEP_OUT)).stepOut();
    }

    /**
     * Leaves the current sub-workflow through its step-out and adds the new status to the transaction of the advance,
     * so the state change and its history are one journaled write. The transactional form carries the store, the
     * transaction and the history the caller's composition needs: a step-out that enters a state a server event
     * composes can compose it, which the non-transactional form cannot.
     *
     * @param status      the status of a scope inside a sub-workflow
     * @param store       the status store of the scope
     * @param transaction the open transaction of the scope
     * @param history     the plan's history
     * @return the step the caller's routing of the step-out ends in
     * @throws IllegalStateException if the scope is in no sub-workflow, carries a condition, or does not rest on a link
     *                               state
     */
    public EngineStep stepOut(WorkflowStatus status, WorkflowStatusStore store, ScopeTransaction transaction,
            PlanHistory history) {
        Objects.requireNonNull(history, ARG_HISTORY);
        return persisted(status, walk(Objects.requireNonNull(status, ARG_STATUS), history, transaction,
                Provenance.of(Trigger.STEP_OUT)).stepOut(), store, transaction);
    }

    /**
     * Raises a condition on the current state. State, phase and call stack stay as they are, so a condition raised
     * inside a sub-workflow leaves the scope inside it.
     *
     * @param status the status of the scope, without a condition
     * @param kind   the condition kind, one of the closed kinds except {@code integrity_breach}, whose breached store
     *               the digest check names
     * @param facts  the facts of the condition, by name in their order
     * @return the step with the condition set
     * @throws IllegalStateException    if the status carries a condition already
     * @throws IllegalArgumentException if the kind is {@code integrity_breach} or no condition kind
     */
    public EngineStep.ConditionRaised raise(WorkflowStatus status, String kind, Map<String, String> facts) {
        Objects.requireNonNull(status, ARG_STATUS);
        Objects.requireNonNull(facts, "facts");
        return EngineStep.ConditionRaised.raise(status, kind, facts, clock.now());
    }

    /**
     * Takes the fallback of a spent condition budget: every frame unwinds in one transaction, the retry counts of every
     * unwound sub-workflow are dropped, the condition is cleared, and the scope enters the fallback state of the
     * top-level unit directly; no caller's {@value #STEPPED_OUT} transition is taken, so no unit's own recovery state
     * catches it.
     *
     * @param status          the status of the scope
     * @param fallbackStateId the fallback state of the phase in the top-level unit, for example {@code plan.return}
     * @return the step the fallback ends in
     * @throws IllegalArgumentException if the top-level unit has no such state
     */
    public EngineStep unwindToFallback(WorkflowStatus status, String fallbackStateId) {
        Objects.requireNonNull(status, ARG_STATUS);
        Objects.requireNonNull(fallbackStateId, "fallbackStateId");
        return walk(status.toBuilder().pendingCondition(null).build(), null, null, Provenance.of(Trigger.FALLBACK))
                .fallback(fallbackStateId);
    }

    /**
     * Takes the fallback of a spent condition budget and adds the new status to the transaction of the advance, so the
     * state change and its history are one journaled write. The transactional form carries the store, the transaction
     * and the history the caller's composition needs: the fallback entry can enter a state a server event composes
     * (for example {@code plan.return} of the {@code fallback} event), which the non-transactional form cannot.
     *
     * @param status          the status of the scope
     * @param fallbackStateId the fallback state of the phase in the top-level unit, for example {@code plan.return}
     * @param store           the status store of the scope
     * @param transaction     the open transaction of the scope
     * @param history         the plan's history
     * @return the step the fallback ends in
     * @throws IllegalArgumentException if the top-level unit of the version in force has no such state
     */
    public EngineStep unwindToFallback(WorkflowStatus status, String fallbackStateId, WorkflowStatusStore store,
            ScopeTransaction transaction, PlanHistory history) {
        Objects.requireNonNull(status, ARG_STATUS);
        Objects.requireNonNull(fallbackStateId, "fallbackStateId");
        Objects.requireNonNull(history, ARG_HISTORY);
        StatePassage.closeConditionHold(parts, status, transaction);
        return persisted(status, walk(status.toBuilder().pendingCondition(null).build(), history, transaction,
                Provenance.of(Trigger.FALLBACK)).fallback(fallbackStateId), store, transaction);
    }


    private static void verifyWithCallees(WorkflowDefinition definition, WorkflowCatalog catalog,
            WorkflowValidator validator, Map<String, WorkflowDefinition> verified) {
        if (verified.containsKey(definition.id())) {
            return;
        }
        var result = validator.verify(definition);
        if (!result.passed()) {
            throw new UnverifiedUnitException(definition.id(), result);
        }
        verified.put(definition.id(), definition);
        for (var state : definition.states().values()) {
            if (state.behavior() instanceof StateBehavior.SubWorkflowCall call) {
                var callee = catalog.find(call.subWorkflowId()).orElseThrow(() -> new UnverifiedUnitException(
                        call.subWorkflowId(), new VerificationResult(List.of())));
                verifyWithCallees(callee, catalog, validator, verified);
            }
        }
    }


    /**
     * The refusal of a unit that the verifier does not pass: the engine runs no unit with a violation, and no unit that
     * calls a sub-workflow with one or a sub-workflow the catalog does not hold.
     *
     * @since 0.1
     */
    public static final class UnverifiedUnitException extends IllegalArgumentException {

        @Serial
        private static final long serialVersionUID = 1L;

        /** The refused unit. */
        private final String unitId;

        /** What the verifier found; not part of the serialized form. */
        private final transient @Nullable VerificationResult verification;

        /**
         * @param unitId       the refused unit
         * @param verification what the verifier found; empty violations for a called unit the catalog does not hold
         */
        UnverifiedUnitException(String unitId, VerificationResult verification) {
            super(verification.passed()
                    ? "the sub-workflow '%s' is not in the catalog".formatted(unitId)
                    : "the unit '%s' violates %d rules of the verifier, the first: %s".formatted(unitId,
                    verification.violations().size(), verification.violations().getFirst()));
            this.unitId = unitId;
            this.verification = verification;
        }

        /** @return the refused unit */
        public String unitId() {
            return unitId;
        }

        /** @return what the verifier found; empty after deserialization or for a unit the catalog does not hold */
        public VerificationResult verification() {
            return verification == null ? new VerificationResult(List.of()) : verification;
        }
    }
}
