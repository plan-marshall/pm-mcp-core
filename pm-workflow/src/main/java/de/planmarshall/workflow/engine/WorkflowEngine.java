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
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.StringJoiner;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.id.CommandId;
import de.planmarshall.core.id.CorrelationId;
import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.InternalFaultException.Reason;
import de.planmarshall.core.service.ProgressAwakeClock;
import de.planmarshall.core.spi.AwaitedEvent;
import de.planmarshall.core.spi.Command;
import de.planmarshall.core.spi.CommandSettlement;
import de.planmarshall.core.spi.JobStarter;
import de.planmarshall.core.spi.Primitive;
import de.planmarshall.core.spi.PrimitiveRegistry;
import de.planmarshall.core.spi.PrimitiveResult;
import de.planmarshall.core.spi.Provenance;
import de.planmarshall.core.spi.Provenance.Trigger;
import de.planmarshall.core.spi.QuestionRecordReader;
import de.planmarshall.core.spi.QuestionRecordReader.QuestionRead;
import de.planmarshall.core.spi.QueueTaskCreator;
import de.planmarshall.core.spi.WorkflowClock;
import de.planmarshall.core.spi.WorkflowExecutionContext;
import de.planmarshall.core.store.ConfinementOutcome;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.PathConfinement;
import de.planmarshall.core.store.PlanHistory;
import de.planmarshall.core.store.PlanHistoryLine;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatus.ActiveJob;
import de.planmarshall.core.store.WorkflowStatus.JobEntry;
import de.planmarshall.core.store.WorkflowStatus.TaskEntry;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.core.store.WorkspaceRoots;
import de.planmarshall.workflow.ast.ArgSource;
import de.planmarshall.workflow.ast.CallFrame;
import de.planmarshall.workflow.ast.CallValue;
import de.planmarshall.workflow.ast.GuardResult;
import de.planmarshall.workflow.ast.InputDecl;
import de.planmarshall.workflow.ast.InputType;
import de.planmarshall.workflow.ast.LinkAction;
import de.planmarshall.workflow.ast.LinkSpec;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.ParamSpec;
import de.planmarshall.workflow.ast.ParamType;
import de.planmarshall.workflow.ast.Phase;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.TerminalOutcome;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.input.InputValidator;
import de.planmarshall.workflow.plan.CompositionEvent;
import de.planmarshall.workflow.plan.CompositionResult;
import de.planmarshall.workflow.plan.InstanceComposition;
import de.planmarshall.workflow.plan.InstancePosition;
import de.planmarshall.workflow.plan.InstanceUnits;
import de.planmarshall.workflow.plan.PlanInstanceComposer;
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

    /** The characters a fact of a condition a reason raises carries at most, the cut marker included. */
    private static final int MAX_FACT_LENGTH = 256;

    /** The elements of a collection fact of a condition a reason raises that are rendered at most. */
    private static final int MAX_FACT_ELEMENTS = 50;

    /** The marker that ends a cut fact or a collection fact with elements left out. */
    private static final String ELLIPSIS = "…";

    /** The fact naming the primitive whose reason raised a condition. */
    private static final String FACT_PRIMITIVE = "primitive";

    /** The fact naming the outcome whose reason raised a condition. */
    private static final String FACT_OUTCOME = "outcome";

    /** The fact naming the reason that raised a condition. */
    private static final String FACT_REASON = "reason";

    /** The phase of a scope whose unit carries no phase sub-workflow. */
    private static final String WORKSPACE_PHASE = "workspace";

    private static final String MACHINE_PHASE = "machine";

    private static final String EPIC_PHASE = "epic";

    /** The phase a plan scope opens at, before its first state is entered. */
    private static final String FIRST_PHASE = "phase-1-init";

    /**
     * The phase of every end but an abort: the delivery terminals {@code completed}, {@code handed_back} and
     * {@code returned} take it whatever their outcome class; the outcome tells them apart.
     */
    private static final String COMPLETED_PHASE = "completed";

    /** The phase of an end whose terminal outcome id is {@value #ABORTED_OUTCOME}, as of {@code plan.aborted}. */
    private static final String ABORTED_PHASE = "aborted";

    /** The terminal outcome id of an operator-initiated end, the only end that takes {@value #ABORTED_PHASE}. */
    private static final String ABORTED_OUTCOME = "aborted";

    /**
     * The merge path's rebase-to-merge critical section (Phase Workflows § Merge Path; Runtime Lifecycle § Pausing and
     * Starting a Plan), which a pause at {@code now} drains before it holds. It is the explicit non-waiting set of
     * {@link MergeSection}, not a naming prefix: the section's waits release the merge mutex and so hold at once.
     */
    private static final Set<String> MERGE_SECTION = MergeSection.STATES;

    /** The states the plan unit declares itself that name no phase: they carry the phase the plan called last. */
    private static final Set<String> PLAN_UNIT_OWN_STATES = Set.of("plan.return", "plan.aborted");

    private final WorkflowDefinition unit;
    private final Map<String, WorkflowDefinition> units;
    private final PrimitiveRegistry registry;
    private final ParameterBinder binder;
    private final JobStarter jobs;
    private final QueueTaskCreator tasks;
    private final QuestionRecordReader questions;
    private final WorkflowClock clock;
    private final ProgressAwakeClock progress;
    private final Supplier<String> project;
    private final @Nullable WaitSlices waits;
    private final RandomGenerator ids;
    private final @Nullable InputBindingContext bindingContext;
    private final @Nullable InstanceComposition composition;
    private final @Nullable InstanceUnits versionUnits;
    private final GuardEvaluator.@Nullable GuardFacts guardFacts;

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
        this.registry = Objects.requireNonNull(registry, "registry");
        this.binder = Objects.requireNonNull(binder, "binder");
        Objects.requireNonNull(ports, "ports");
        this.jobs = ports.jobs();
        this.tasks = ports.tasks();
        this.questions = ports.questions();
        this.clock = ports.clock();
        this.progress = Objects.requireNonNullElse(ports.progress(), ProgressAwakeClock.NONE);
        this.project = Objects.requireNonNullElse(ports.project(), () -> "");
        this.waits = ports.waits();
        this.ids = ports.ids();
        this.bindingContext = ports.bindingContext();
        this.composition = ports.composition();
        this.versionUnits = ports.units();
        this.guardFacts = ports.guardFacts();
        var verified = new LinkedHashMap<String, WorkflowDefinition>();
        verifyWithCallees(unit, catalog, validator, verified);
        this.units = Collections.unmodifiableMap(verified);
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
        return new Run(status, Provenance.of(Trigger.START)).chain(startStateOf(unit).id());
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
        Objects.requireNonNull(store, "store");
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(history, "history");
        var before = initialStatus(scopeType, scopeId, title);
        var run = new Run(before, history, transaction, Provenance.of(Trigger.START));
        var refused = run.composeStart();
        if (refused.isPresent()) {
            return EngineStep.ConditionRaised.raise(before, PRECONDITION_UNMET, refused.orElseThrow(), clock.now());
        }
        return persisted(before, run.chain(startStateOf(run.unitOf(CallStack.empty())).id()), store, transaction);
    }

    private WorkflowStatus initialStatus(JournalScopeType scopeType, @Nullable String scopeId,
            @Nullable String title) {
        var startState = startStateOf(unit);
        var now = clock.now();
        var status = WorkflowStatus.builder()
                .scopeType(scopeType)
                .scopeId(scopeId)
                .title(title)
                .phase(initialPhase(scopeType))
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

    private static StateNode startStateOf(WorkflowDefinition definition) {
        var startStateId = definition.startState();
        if (startStateId == null) {
            throw new IllegalArgumentException(
                    "the unit '%s' declares no start state; a unit with entries is called, never started"
                            .formatted(definition.id()));
        }
        return stateOf(definition, startStateId);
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
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(event, "event");
        Objects.requireNonNull(store, "store");
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(history, "history");
        if (event.trigger() != CompositionEvent.Trigger.OPERATOR) {
            throw new IllegalArgumentException("the event '%s' is no operator or configuration event"
                    .formatted(event.wireName()));
        }
        if (status.scopeType() != JournalScopeType.PLAN) {
            throw new IllegalArgumentException("the %s scope composes no plan instance"
                    .formatted(status.scopeType().wireName()));
        }
        var projectId = progress != ProgressAwakeClock.NONE ? projectId() : null;
        var run = new Run(status, history, transaction, null);
        var result = run.composeOperator(event);
        var composed = run.flush();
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
            Objects.requireNonNull(status, "status");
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
        return advance(status, new Run(status, Provenance.of(Trigger.RESUME)));
    }

    private EngineStep advance(WorkflowStatus status, Run run) {
        Objects.requireNonNull(status, "status");
        if (status.condition().isPresent()) {
            return EngineStep.ConditionRaised.of(status);
        }
        var stack = CallStack.fromStore(status.callStack());
        var node = stateOf(run.unitOf(stack), status.state());
        if (pauseHolds(status, node, PauseStage.BEFORE_WORK, false)) {
            return run.hold(node);
        }
        run.resumeEntry(node);
        return switch (node.behavior()) {
            case StateBehavior.AutoStep _, StateBehavior.SubWorkflowCall _ -> run.chain(node.id());
            case StateBehavior.TerminalState _ ->
                stack.isEmpty() ? ended(status, node, run.settlements()) : run.chain(node.id());
            case StateBehavior.JobStep _, StateBehavior.ModelJob _ ->
                parked(status) ? resting(status, node, run.settlements()) : run.chain(node.id());
            case StateBehavior.InteractiveLinks _, StateBehavior.QuestionWait _ ->
                resting(status, node, run.settlements());
        };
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
        Objects.requireNonNull(event, "event");
        return advance(status, event, new Run(status, provenanceOf(event)));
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

    private EngineStep advance(WorkflowStatus status, EngineEvent event, Run run) {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(event, "event");
        if (status.condition().isPresent()) {
            return EngineStep.ConditionRaised.of(status);
        }
        var stack = CallStack.fromStore(status.callStack());
        var node = stateOf(run.unitOf(stack), status.state());
        var wait = RestingWait.of(status, awaitedEventOf(node.behavior()));
        if (!wait.accepts(event)) {
            throw new IllegalArgumentException("the state '%s' waits for %s and does not accept %s"
                    .formatted(node.id(), wait, event));
        }
        if (pauseHolds(status, node, PauseStage.BEFORE_EVENT, false)) {
            return run.hold(node);
        }
        run.taskBoundary = pausedAfterTask(status);
        return switch (node.behavior()) {
            case StateBehavior.JobStep job when job.composite() ->
                chainOrRaise(status, run, run.runPrimitive(node, job.primitiveId(), job.transitions()));
            case StateBehavior.JobStep job when event instanceof EngineEvent.JobSettled(_, var fate) ->
                run.chain(run.leftTo(node, transitionOf(node, job.transitions(), fate, Map.of()), fate));
            case StateBehavior.ModelJob modelJob when event instanceof EngineEvent.TasksSettled(var outcomes, var submissions, var outcome) -> {
                run.fillSlotFromTask(node, outcomes, submissions);
                yield run.chain(run.leftTo(node, transitionOf(node, modelJob.transitions(), outcome, Map.of()),
                        outcome));
            }
            case StateBehavior.QuestionWait question when event instanceof EngineEvent.QuestionResolved resolved ->
                resolve(run, status, node, question, resolved);
            case StateBehavior.InteractiveLinks links when event instanceof EngineEvent.OperatorAct act -> {
                var link = linkOf(links, act);
                var undecided = undecidedGuard(status, link);
                if (undecided.isPresent()) {
                    yield undecided.orElseThrow();
                }
                run.fillSlotFromOperator(node, act);
                yield chainOrRaise(status, run, run.runPrimitive(node, primitiveOf(link), link.transitions(),
                        act.parameters()));
            }
            default -> throw new IllegalStateException("the state '%s' accepted %s, which it cannot route"
                    .formatted(node.id(), event));
        };
    }

    /**
     * Chains on the target of a primitive an event resumed, or raises the condition its reason maps to over the status
     * the advance started from: nothing but an operator act's slot fill changed the run before the primitive, and a
     * raised condition keeps neither.
     */
    private EngineStep chainOrRaise(WorkflowStatus status, Run run, Run.PrimitiveRun primitiveRun) {
        return switch (primitiveRun) {
            case Run.PrimitiveRun.Raised(var conditionKind, var facts) ->
                EngineStep.ConditionRaised.raise(status, conditionKind, facts, clock.now(), run.settlements());
            case Run.PrimitiveRun.Routed(var targetStateId) -> run.chain(targetStateId);
        };
    }

    /**
     * The facts of a condition a reason raises: the wire names of the primitive, the outcome and the reason, then the
     * facts of the result in their order, a result fact named like one of those three dropped. A value is rendered as
     * text and bounded (ADR {@code workflow-engine/020}).
     */
    private static Map<String, String> conditionFacts(String primitiveId, String outcome, String reason,
            Map<String, Object> resultFacts) {
        var facts = new LinkedHashMap<String, String>();
        facts.put(FACT_PRIMITIVE, primitiveId);
        facts.put(FACT_OUTCOME, outcome);
        facts.put(FACT_REASON, reason);
        resultFacts.forEach((name, value) -> facts.putIfAbsent(name, factText(value)));
        return facts;
    }

    /**
     * Renders one result fact as bounded text: a collection by its elements joined with {@code ,}, at most
     * {@code MAX_FACT_ELEMENTS} of them and then {@code ,…}; every other value by {@link String#valueOf(Object)};
     * the text cut to {@code MAX_FACT_LENGTH} characters, the last of them {@code …}, never inside a surrogate pair.
     */
    private static String factText(Object value) {
        String text;
        if (value instanceof Collection<?> elements) {
            var joined = new StringJoiner(",");
            elements.stream().limit(MAX_FACT_ELEMENTS).forEach(element -> joined.add(String.valueOf(element)));
            if (elements.size() > MAX_FACT_ELEMENTS) {
                joined.add(ELLIPSIS);
            }
            text = joined.toString();
        } else {
            text = String.valueOf(value);
        }
        if (text.length() <= MAX_FACT_LENGTH) {
            return text;
        }
        var cut = MAX_FACT_LENGTH - ELLIPSIS.length();
        if (Character.isHighSurrogate(text.charAt(cut - 1))) {
            cut--;
        }
        return text.substring(0, cut) + ELLIPSIS;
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
        return persisted(status, advance(status, new Run(status, null, transaction, Provenance.of(Trigger.RESUME))),
                store, transaction);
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
        Objects.requireNonNull(history, "history");
        return persisted(status,
                advance(status, new Run(status, history, transaction, Provenance.of(Trigger.RESUME))), store,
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
        Objects.requireNonNull(event, "event");
        return persisted(status, advance(status, event, new Run(status, null, transaction, provenanceOf(event))),
                store, transaction);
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
        Objects.requireNonNull(history, "history");
        Objects.requireNonNull(event, "event");
        return persisted(status, advance(status, event, new Run(status, history, transaction, provenanceOf(event))),
                store, transaction);
    }

    /**
     * @param status the status of a scope
     * @return what the current state waits for; empty when it is no resting state
     */
    public Optional<RestingWait> restingWait(WorkflowStatus status) {
        Objects.requireNonNull(status, "status");
        var run = new Run(status, null);
        var node = stateOf(run.unitOf(CallStack.fromStore(status.callStack())), status.state());
        return switch (node.behavior()) {
            case StateBehavior.InteractiveLinks _, StateBehavior.JobStep _, StateBehavior.ModelJob _,
                StateBehavior.QuestionWait _ -> Optional.of(RestingWait.of(status, awaitedEventOf(node.behavior())));
            case StateBehavior.AutoStep _, StateBehavior.SubWorkflowCall _, StateBehavior.TerminalState _ ->
                Optional.empty();
        };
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
        Objects.requireNonNull(store, "store");
        Objects.requireNonNull(transaction, "transaction");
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

    private static boolean parked(WorkflowStatus status) {
        return status.activeJobBinding().filter(binding -> binding.stateId().equals(status.state())).isPresent();
    }

    /**
     * Whether the pause of the plan holds at the state the engine is about to move from (Runtime Lifecycle § Pausing
     * and Starting a Plan). A plan paused at {@code now} holds at once, unless it is inside the merge section, which it
     * runs to its end first. A plan paused at {@code after_task} holds at the state the settlement of the work that runs
     * reaches, and at once when nothing of it runs. A plan paused at {@code after_phase} holds at once when no phase
     * sub-workflow is on its stack, else where that phase returns to the plan unit. No pause holds a plan before its own
     * terminal: the plan's end is not work.
     *
     * @param stage         where the advance stands: before the state's work, before it routes an event, or at the state
     *                      a transition just entered
     * @param taskBoundary  whether the entered state is the state a task settlement reached
     */
    private static boolean pauseHolds(WorkflowStatus status, StateNode node, PauseStage stage, boolean taskBoundary) {
        var activity = status.activity().orElse(null);
        if (activity == null || activity == WorkflowStatus.Activity.RUNNING || endsPlan(node, status)) {
            return false;
        }
        if (activity == WorkflowStatus.Activity.PAUSED) {
            // The merge section's states run only for a pause at once: that point drains the section and holds as the plan
            // leaves it. A pause that reached its point in a merge state holds there like at any other state.
            return !PlanPauseRecord.NOW.equals(status.pause().point()) || !inMergeSection(node.id());
        }
        var point = status.pause().point();
        if (PlanPauseRecord.AFTER_TASK.equals(point)) {
            return stage == PauseStage.AT_NODE ? taskBoundary : !runsWork(status, node);
        }
        if (PlanPauseRecord.AFTER_PHASE.equals(point)) {
            return !hasPhaseFrame(status.callStack());
        }
        return !inMergeSection(node.id());
    }

    /** Where an advance stands when it asks whether a pause holds. */
    private enum PauseStage {
        /** Before the current state's work starts, at an advance that carries no event. */
        BEFORE_WORK,
        /** Before the outcome of the event the current rest accepts is routed. */
        BEFORE_EVENT,
        /** At the state the transition just entered. */
        AT_NODE
    }

    /** Whether the pause of the plan at the point {@code after_task} awaits the settlement of the state just resumed. */
    private static boolean pausedAfterTask(WorkflowStatus status) {
        return status.activity().orElse(null) == WorkflowStatus.Activity.PAUSING
                && PlanPauseRecord.AFTER_TASK.equals(status.pause().point());
    }

    /** Whether a state is a terminal of the top-level plan unit, which ends the plan rather than holding it. */
    private static boolean endsPlan(StateNode node, WorkflowStatus status) {
        return node.behavior() instanceof StateBehavior.TerminalState && status.callStack().isEmpty();
    }

    /** Whether one of the frames of the stack is a phase sub-workflow, whose return a pause at after_phase awaits. */
    private static boolean hasPhaseFrame(List<WorkflowStatus.CallFrame> callStack) {
        return callStack.stream().anyMatch(frame -> Phase.ofUnit(frame.subworkflowId()).isPresent());
    }

    /**
     * Whether the bound state runs work the point {@code after_task} lets finish: a job of its own or a queue task.
     * A parked composite job waits for time and runs nothing, so a pause holds it at once.
     */
    private static boolean runsWork(WorkflowStatus status, StateNode node) {
        if (!parked(status)) {
            return false;
        }
        return switch (node.behavior()) {
            case StateBehavior.JobStep job -> !job.composite();
            case StateBehavior.ModelJob _ -> true;
            default -> false;
        };
    }

    /** Whether a state belongs to the rebase-to-merge section of the merge path. */
    private static boolean inMergeSection(String stateId) {
        return MERGE_SECTION.contains(stateId);
    }

    private EngineStep resolve(Run run, WorkflowStatus status, StateNode node, StateBehavior.QuestionWait question,
            EngineEvent.QuestionResolved resolved) {
        var read = questions.read(new QuestionRecordReader.ReadRequest(status.scopeId(), resolved.questionId()));
        return switch (read) {
            case QuestionRead.Resolved(var outcome) when outcome.equals(resolved.outcome()) ->
                run.chain(run.leftTo(node, transitionOf(node, question.transitions(), outcome, Map.of()),
                        outcome));
            case QuestionRead.Resolved(var outcome) -> throw new IllegalArgumentException(
                    "the question %s resolved with '%s', not with '%s'".formatted(resolved.questionId(), outcome,
                            resolved.outcome()));
            case QuestionRead.Open _ -> throw new IllegalArgumentException(
                    "the question %s is still open".formatted(resolved.questionId()));
            case QuestionRead.Unreadable(var reason) -> {
                var facts = new LinkedHashMap<String, String>();
                facts.put("question_id", resolved.questionId());
                facts.put("reason", reason);
                yield raise(status, PRECONDITION_UNMET, facts);
            }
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
        return stepOut(Objects.requireNonNull(status, "status"), new Run(status, Provenance.of(Trigger.STEP_OUT)));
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
        Objects.requireNonNull(history, "history");
        return persisted(status,
                stepOut(Objects.requireNonNull(status, "status"),
                        new Run(status, history, transaction, Provenance.of(Trigger.STEP_OUT))),
                store, transaction);
    }

    private EngineStep stepOut(WorkflowStatus status, Run run) {
        if (status.condition().isPresent()) {
            throw new IllegalStateException("the state '%s' carries a condition; it cannot be stepped out of"
                    .formatted(status.state()));
        }
        var stack = CallStack.fromStore(status.callStack());
        if (stack.isEmpty()) {
            throw new IllegalStateException("the scope is in no sub-workflow; there is no frame to step out of");
        }
        var node = stateOf(run.unitOf(stack), status.state());
        if (!(node.behavior() instanceof StateBehavior.InteractiveLinks)) {
            throw new IllegalStateException("only a resting link state offers the step-out, not '%s'"
                    .formatted(node.id()));
        }
        return run.chain(run.returnFromFrame(STEPPED_OUT));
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
        Objects.requireNonNull(status, "status");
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
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(fallbackStateId, "fallbackStateId");
        return unwindToFallback(status,
                new Run(status.toBuilder().pendingCondition(null).build(), Provenance.of(Trigger.FALLBACK)),
                fallbackStateId);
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
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(fallbackStateId, "fallbackStateId");
        Objects.requireNonNull(history, "history");
        closeConditionHold(status, transaction);
        return persisted(status,
                unwindToFallback(status,
                        new Run(status.toBuilder().pendingCondition(null).build(), history, transaction,
                                Provenance.of(Trigger.FALLBACK)),
                        fallbackStateId),
                store, transaction);
    }

    /**
     * Closes the row of a condition hold the fallback clears, from the raise to now. The unwinding leaves no state by a
     * transition, so no other wait writes a row in this transaction.
     */
    private void closeConditionHold(WorkflowStatus status, ScopeTransaction transaction) {
        var phase = MetricsRow.Phase.fromWireName(status.phase());
        if (waits == null || status.scopeType() != JournalScopeType.PLAN || phase.isEmpty()) {
            return;
        }
        status.condition().filter(WorkflowStatus.PendingCondition::awaitsOperator)
                .ifPresent(condition -> waits.close(transaction, WaitReason.CONDITION_HOLD, phase.get(),
                        condition.raisedAt(), clock.now()));
    }

    private EngineStep unwindToFallback(WorkflowStatus status, Run run, String fallbackStateId) {
        var top = run.unitOf(CallStack.empty());
        if (!top.states().containsKey(fallbackStateId)) {
            throw new IllegalArgumentException("the unit '%s' has no fallback state '%s'"
                    .formatted(top.id(), fallbackStateId));
        }
        run.unwindAll();
        return run.chain(fallbackStateId);
    }

    private EngineStep ended(WorkflowStatus status, StateNode terminal, List<CommandSettlement> settlements) {
        var outcome = terminalOutcomeOf(terminal);
        var phase = ABORTED_OUTCOME.equals(outcome.id()) ? ABORTED_PHASE : COMPLETED_PHASE;
        var at = clock.now();
        var endedStatus = phase.equals(status.phase()) ? status
                : status.toBuilder().phase(phase).phaseEnteredAt(at).updatedAt(at).build();
        return new EngineStep.Ended(RevisionWindow.keptOrLapsed(endedStatus), outcome.id(), outcome.outcomeClass(), settlements);
    }

    /** The outcome a terminal state reports; a terminal state without one is a fault of the unit. */
    private static TerminalOutcome terminalOutcomeOf(StateNode terminal) {
        var outcome = terminal.terminalOutcome();
        if (outcome == null) {
            throw fault(Reason.UNRESOLVED_NAME, "the terminal state '%s' declares no outcome", terminal.id());
        }
        return outcome;
    }

    private EngineStep resting(WorkflowStatus status, StateNode node, List<CommandSettlement> settlements) {
        return new EngineStep.Resting(status, node.id(), awaitedEventOf(node.behavior()), settlements);
    }

    private AwaitedEvent awaitedEventOf(StateBehavior behavior) {
        return switch (behavior) {
            case StateBehavior.InteractiveLinks _ -> AwaitedEvent.OPERATOR_ACT;
            case StateBehavior.JobStep job -> job.composite() ? primitiveOf(job.primitiveId()).awaitedEvent()
                    : AwaitedEvent.JOB_SETTLED;
            case StateBehavior.ModelJob _ -> AwaitedEvent.TASK_SETTLED;
            case StateBehavior.QuestionWait _ -> AwaitedEvent.QUESTION_ANSWER;
            case StateBehavior.AutoStep _, StateBehavior.SubWorkflowCall _, StateBehavior.TerminalState _ ->
                AwaitedEvent.NONE;
        };
    }

    private WorkflowDefinition verifiedUnit(String unitId) {
        var found = units.get(unitId);
        if (found == null) {
            throw fault(Reason.UNRESOLVED_NAME, "the sub-workflow '%s' is not a verified unit of the engine", unitId);
        }
        return found;
    }

    private static StateNode stateOf(WorkflowDefinition definition, String stateId) {
        var node = definition.states().get(stateId);
        if (node == null) {
            throw fault(Reason.UNRESOLVED_NAME, "the unit '%s' has no state '%s'", definition.id(), stateId);
        }
        return node;
    }

    private Primitive<?, ?> primitiveOf(String primitiveId) {
        return registry.find(primitiveId).orElseThrow(
                () -> fault(Reason.UNRESOLVED_NAME, "the primitive '%s' is not registered", primitiveId));
    }

    /** The link of an operator wait the operator's act names, with its submitted parameters checked against its free parameters. */
    private static LinkSpec linkOf(StateBehavior.InteractiveLinks links, EngineEvent.OperatorAct act) {
        var link = links.links().stream().filter(candidate -> candidate.idPattern().equals(act.linkId())).findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "the operator wait '%s' offers no link '%s'".formatted(act.stateId(), act.linkId())));
        if (link.freeParams().isEmpty() && !act.parameters().isEmpty()) {
            throw new IllegalArgumentException("the link '%s' declares no parameters, but the act submits %s"
                    .formatted(link.idPattern(), act.parameters().keySet()));
        }
        if (!link.freeParams().isEmpty() && act.parameters().isEmpty()) {
            throw new IllegalArgumentException("the link '%s' requires its free parameters %s".formatted(
                    link.idPattern(), link.freeParams().stream().map(ParamSpec::name).toList()));
        }
        link.freeParams().forEach(param -> requireSecretFits(link, param, act.parameters().get(param.name())));
        return link;
    }

    /**
     * Holds an act to the guard of its link: the operator may act on a representation the facts have left behind, so
     * the guard is asked again with the act. An engine without {@link Ports#guardFacts()} leaves a guard to its
     * caller, but never takes a link with a configuration clause: nothing tells it what the configuration holds.
     *
     * @return the condition of a guard that could not be evaluated; empty when the link may be taken
     * @throws IllegalArgumentException if the guard does not hold
     */
    private Optional<EngineStep> undecidedGuard(WorkflowStatus status, LinkSpec link) {
        var guard = link.guard();
        if (guard == null || (guardFacts == null && guard.dependsOnConfig().isEmpty())) {
            return Optional.empty();
        }
        if (guardFacts == null) {
            throw fault(Reason.UNRESOLVED_NAME, "the link '%s' depends on the configuration, but the engine has no guard facts",
                    link.idPattern());
        }
        return switch (GuardEvaluator.evaluate(guard, guardFacts)) {
            case GuardResult.Held _ -> Optional.empty();
            case GuardResult.NotHeld _ -> throw new IllegalArgumentException(
                    "the operator wait '%s' does not offer the link '%s': its guard does not hold"
                            .formatted(status.state(), link.idPattern()));
            case GuardResult.CouldNotEvaluate(var reason) ->
                Optional.of(new GuardEvaluator(clock).raise(status, link.idPattern(), guard, reason));
        };
    }

    /**
     * Refuses the submitted value of a {@code secret} parameter that is outside its length range, before a binder, a
     * slot or a primitive sees it. The refusal names the link, the parameter and the range, never the value: nothing
     * repeats a secret, a refused one included.
     *
     * @throws IllegalArgumentException if the value is outside the declared range
     */
    private static void requireSecretFits(LinkSpec link, ParamSpec param, @Nullable String value) {
        if (value == null || !(param.type() instanceof ParamType.Secret(var minLength, var maxLength))
                || minLength == null || maxLength == null) {
            return;
        }
        var length = value.codePointCount(0, value.length());
        if (length < minLength || length > maxLength) {
            throw new IllegalArgumentException(
                    "the secret parameter '%s' of the link '%s' is outside its length range %d..%d"
                            .formatted(param.name(), link.idPattern(), minLength, maxLength));
        }
    }

    /** The primitive a link runs; {@code do <primitive_id>} is the only link action. */
    private static String primitiveOf(LinkSpec link) {
        return ((LinkAction.ExecutePrimitive) link.action()).primitiveId();
    }

    /**
     * The phase a scope opens at, before its first state is entered: the scope's own phase for the scope types that
     * carry one, and the first plan phase otherwise. {@code enter} derives the phase of the state actually reached.
     */
    private static String initialPhase(JournalScopeType scopeType) {
        return switch (scopeType) {
            case WORKSPACE -> WORKSPACE_PHASE;
            case MACHINE -> MACHINE_PHASE;
            case EPIC -> EPIC_PHASE;
            case PLAN -> FIRST_PHASE;
            case LESSONS -> throw new IllegalArgumentException("the lesson store has no status document");
        };
    }

    /**
     * The phase of the state about to be current (PM-WF-16): the phase sub-workflow on the call stack, else the phase
     * unit the current unit itself is, else the phase the plan unit's call state {@code phases.<name>} names, else the
     * scope's own phase. No unit and no state declares a phase of its own.
     *
     * @param currentUnit the unit the state belongs to
     * @param stateId     the identifier of the state
     * @param stack       the call stack at the state
     * @param previous    the phase the scope carried before, the last fallback of a plan scope
     */
    private static String phaseOf(WorkflowDefinition currentUnit, String stateId, CallStack stack, String previous,
            JournalScopeType scopeType) {
        for (var frame : stack.unwound()) {
            var phase = Phase.ofUnit(frame.subWorkflowId());
            if (phase.isPresent()) {
                return phase.get().wireName();
            }
        }
        var unitPhase = Phase.ofUnit(currentUnit.id());
        if (unitPhase.isPresent()) {
            return unitPhase.get().wireName();
        }
        var callStatePhase = Phase.ofCallState(stateId);
        if (callStatePhase.isPresent()) {
            return callStatePhase.get().wireName();
        }
        if (scopeType == JournalScopeType.PLAN) {
            var prefixed = phaseOfStatePrefix(stateId);
            if (prefixed.isPresent()) {
                return prefixed.get().wireName();
            }
        }
        return previous;
    }

    /**
     * The phase a flat <em>plan</em> unit's state names by the first segment of its identifier ({@code execute.commit}),
     * which the engine's fixtures and a pre-split unit carry where a composed unit has the call state
     * {@code phases.execute}. The caller consults it for a plan scope only: a unit of another scope never takes a plan
     * phase from its state ids.
     * A composed unit derives its phase from the call stack, so this is the last fallback before the previous phase. A
     * state of the plan unit itself that names no phase ({@code plan.return}, {@code plan.aborted}) keeps the phase the
     * plan called last, so those two are not read as the phase {@code plan}.
     */
    private static Optional<Phase> phaseOfStatePrefix(String stateId) {
        var dot = stateId.indexOf('.');
        if (dot < 0) {
            return Optional.empty();
        }
        var segment = stateId.substring(0, dot);
        if (PLAN_UNIT_OWN_STATES.contains(stateId)) {
            return Optional.empty();
        }
        return Phase.ofStatePrefix(segment);
    }

    private static String phaseOf(WorkflowDefinition currentUnit, String stateId, CallStack stack,
            WorkflowStatus status) {
        var scopePhase = switch (status.scopeType()) {
            case WORKSPACE -> WORKSPACE_PHASE;
            case MACHINE -> MACHINE_PHASE;
            case EPIC -> EPIC_PHASE;
            case PLAN -> status.phase();
            case LESSONS -> throw new IllegalArgumentException("the lesson store has no status document");
        };
        return phaseOf(currentUnit, stateId, stack, scopePhase, status.scopeType());
    }

    private static InternalFaultException fault(Reason reason, String message, Object... names) {
        var details = new HashMap<String, Object>();
        for (var index = 0; index < names.length; index++) {
            details.put("name_" + index, String.valueOf(names[index]));
        }
        return new InternalFaultException(reason, message.formatted(names), details);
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

    private static <P extends Record> PrimitiveResult<?> execute(
            Primitive<P, ?> primitive, WorkflowExecutionContext context, Record parameters) {
        var parameterType = primitive.parameterType();
        if (!parameterType.isInstance(parameters)) {
            throw new IllegalStateException("the binder bound %s for the primitive '%s', which takes %s"
                    .formatted(parameters.getClass().getName(), primitive.id(), parameterType.getName()));
        }
        return primitive.execute(context, parameterType.cast(parameters));
    }

    /**
     * One advance: the status it changes, the call stack, and per frame the result record its sub-workflow's
     * primitives returned in this advance.
     */
    private final class Run {

        private WorkflowStatus status;
        private CallStack stack;
        private final Deque<Map<String, Object>> results = new ArrayDeque<>();
        private int transitions;

        /** The plan's history the advance appends to, and the transaction that writes it; {@code null} for none. */
        private final @Nullable PlanHistory history;

        private final @Nullable ScopeTransaction transaction;

        /** The instance version in force from here on; the status's, or the version a composition just took force. */
        private int instanceVersion;

        /** The units of the version in force, read once per advance by unit id. */
        private final Map<String, WorkflowDefinition> unitsInForce = new HashMap<>();

        /** The units of a version this advance composed, readable before its files are committed; {@code null} for none. */
        private @Nullable InstanceUnits justComposed;

        /** The state the last transition left, until the state it leads to is entered; {@code null} without one. */
        private @Nullable String leftStateId;

        /** The outcome the last transition was chosen by; {@code null} with {@link #leftStateId}. */
        private @Nullable String leftOutcome;

        /** The history lines of this advance, in the order the advance produced them. */
        private final List<Pending> lines = new ArrayList<>();

        /** The job a job-starting outcome reported, which the job state the transition enters binds. */
        private @Nullable String spawnedJobId;

        /** The settlements of the primitives this advance ran, in run order; the step of the advance copies them. */
        private final List<CommandSettlement> settlements = new ArrayList<>();

        /** The correlation id of this advance: one per Run, shared by every frame it pushes and every command it runs. */
        private final CorrelationId correlationId;

        /** The cause of this advance, which every command it runs carries; {@code null} for a run that runs none. */
        private final @Nullable Provenance provenance;

        /** Whether the state the chain enters is the point a pause at {@code after_task} named. */
        private boolean taskBoundary;

        Run(WorkflowStatus status, @Nullable Provenance provenance) {
            this(status, null, null, provenance);
        }

        Run(WorkflowStatus status, @Nullable PlanHistory history, @Nullable ScopeTransaction transaction,
                @Nullable Provenance provenance) {
            this.status = status;
            this.stack = CallStack.fromStore(status.callStack());
            this.history = history;
            this.transaction = transaction;
            this.provenance = provenance;
            this.instanceVersion = status.instanceVersionInForce().orElse(1);
            this.correlationId = CorrelationId.random(ids);
            for (var index = 0; index < stack.depth(); index++) {
                results.push(new LinkedHashMap<>());
            }
        }

        /** @return the settlements of the primitives this advance ran so far, in run order */
        List<CommandSettlement> settlements() {
            return settlements;
        }

        /**
         * The unit a state belongs to: the version in force's unit where the version is readable, else the verified
         * unit the engine was built with.
         *
         * @param stack the call stack at the state
         * @return the unit that declares the state
         */
        private WorkflowDefinition unitOf(CallStack stack) {
            return unitById(stack.top().map(frame -> frame.subWorkflowId()).orElse(unit.id()));
        }

        /**
         * @param unitId the id of a unit
         * @return the unit as the version in force carries it, else the verified unit the engine was built with
         */
        private WorkflowDefinition unitById(String unitId) {
            return unitsInForce.computeIfAbsent(unitId, this::loadUnit);
        }

        /**
         * Reads one unit of the version in force: its own plan unit, the composed file of a phase sub-workflow or bound
         * axis variant, or the stored text of a unit the header binds by digest. A version this advance composed is
         * read through the units the composition answered for it, because its files are staged and not yet committed.
         *
         * @param unitId the id of the unit
         * @return the unit as the version carries it
         * @throws InternalFaultException if the version carries no such unit
         */
        private WorkflowDefinition loadUnit(String unitId) {
            var version = status.instanceVersionInForce().orElse(null);
            var units = justComposed != null ? justComposed : versionUnits;
            if (version == null || units == null) {
                return verifiedUnit(unitId);
            }
            var plan = units.planUnit(version).orElseThrow(() -> fault(Reason.UNRESOLVED_NAME,
                    "the version %d in force carries no plan unit", version));
            if (unitId.equals(plan.id())) {
                return plan;
            }
            return units.composedUnit(version, unitId)
                    .or(() -> units.subUnit(version, unitId))
                    .orElseThrow(() -> fault(Reason.UNRESOLVED_NAME,
                            "the version %d in force carries no unit '%s'", version, unitId));
        }


        /**
         * @return where the scope stands: the unit and state it is in, and the calling unit and state of every frame
         */
        InstancePosition position() {
            return InstancePosition.of(unitOf(stack).id(), status.state(),
                    stack.frames().stream()
                            .map(frame -> new InstancePosition.UnitState(frame.callerWorkflowId(),
                                    frame.callerStateId()))
                            .toList());
        }

        /** Records a history line of the advance; a run without a history records nothing. */
        private void record(PlanHistoryLine.Event event, String node, @Nullable String outcome) {
            record(event, node, outcome, null);
        }

        private void record(PlanHistoryLine.Event event, String node, @Nullable String outcome,
                @Nullable String reason) {
            if (history != null) {
                var frames = stack.toStore();
                lines.add(Pending.builder()
                        .event(event)
                        .node(node)
                        .callPath(frames.stream().map(WorkflowStatus.CallFrame::subworkflowId).toList())
                        .callerPath(frames.stream().map(WorkflowStatus.CallFrame::callerStateId).toList())
                        .phase(status.phase())
                        .outcome(outcome)
                        .reason(reason)
                        .instanceVersion(instanceVersion)
                        .build());
            }
        }

        /**
         * Records that the state was left, with the outcome its transition was chosen by and the wire name of the
         * reason the primitive's result carried, if any.
         */
        void leave(StateNode node, String outcome, @Nullable String reason) {
            leftStateId = node.id();
            leftOutcome = outcome;
            recordWaitOnLeave(node);
            record(PlanHistoryLine.Event.LEFT, node.id(), outcome, reason);
        }

        /**
         * Closes the wait the state was resting in, in this advance's transaction, when the state is a wait this plan
         * writes. The wait's start instant comes from the state's entry line in the plan history, so a wait open over
         * a restart closes with its true beginning.
         */
        private void recordWaitOnLeave(StateNode node) {
            if (waits == null || transaction == null || history == null
                    || status.scopeType() != JournalScopeType.PLAN) {
                return;
            }
            var waitReason = waitReasonOf(node);
            if (waitReason == null) {
                return;
            }
            var unitCallPath = stack.toStore().stream().map(WorkflowStatus.CallFrame::subworkflowId).toList();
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
            waits.open(waitReason, phase, entry.at()).close(transaction, clock.now());
        }

        private @Nullable WaitReason waitReasonOf(StateNode node) {
            return switch (node.behavior()) {
                case StateBehavior.InteractiveLinks _, StateBehavior.QuestionWait _ -> WaitReason.OPERATOR_WAIT;
                case StateBehavior.ModelJob _ -> WaitReason.MODEL_JOB;
                case StateBehavior.JobStep job -> {
                    if (job.composite()) {
                        var awaited = awaitedEventOf(job);
                        yield awaited == AwaitedEvent.TIME ? WaitReason.SERVER_RETRY
                                : awaited == AwaitedEvent.OPERATOR_WAIVER ? WaitReason.OPERATOR_WAIT : null;
                    }
                    var jobId = status.activeJobBinding()
                            .filter(binding -> binding.stateId().equals(node.id()))
                            .map(WorkflowStatus.ActiveJob::jobId)
                            .orElse(null);
                    if (jobId == null || jobId.isEmpty()) {
                        yield null;
                    }
                    yield switch (jobId.charAt(0)) {
                        case 'b', 'p' -> WaitReason.BUILD;
                        case 'g' -> WaitReason.GIT;
                        default -> null;
                    };
                }
                default -> null;
            };
        }

        /**
         * Fills the state's slot from the accepted task submission, when the state declares a fills clause. Only the
         * outcome {@code submitted} fills: a lost, asked or infeasible task submitted nothing.
         */
        void fillSlotFromTask(StateNode node, Map<String, String> taskOutcomes,
                Map<String, Map<String, String>> submissions) {
            var fills = node.fills();
            if (fills == null) {
                return;
            }
            for (var entry : submissions.entrySet()) {
                if (!"submitted".equals(taskOutcomes.get(entry.getKey()))) {
                    continue;
                }
                var value = entry.getValue().get(fills.fromParam());
                if (value != null) {
                    storeSlot(node, fills.slotName(), value, ArgSource.TASK_SUBMIT, entry.getKey());
                    return;
                }
            }
        }

        /** Fills the state's slot from the operator act, when the state declares a fills clause. */
        void fillSlotFromOperator(StateNode node, EngineEvent.OperatorAct act) {
            var fills = node.fills();
            if (fills == null) {
                return;
            }
            var value = act.parameters().get(fills.fromParam());
            if (value != null) {
                storeSlot(node, fills.slotName(), value, ArgSource.OPERATOR_ANSWER, act.linkId());
            }
        }

        /**
         * Validates the filled value against the slot's closed type and stores it under
         * {@code <declaring unit id>:<slot name>}.
         *
         * @param node      the state whose {@code fills} clause names the slot
         * @param slotName  the name of the slot
         * @param value     the value as the submission or the act carried it
         * @param source    {@code task_submit} or {@code operator_answer}
         * @param sourceRef the queue task id or the link id
         * @throws IllegalArgumentException if the value does not fit the slot's type, which the submitter or the
         *                                  operator corrects by submitting again
         */
        private void storeSlot(StateNode node, String slotName, String value, String source, String sourceRef) {
            var unit = unitOf(stack);
            var declaration = unit.frontmatter().slots().stream()
                    .filter(slot -> slot.name().equals(slotName)).findFirst()
                    .orElseThrow(() -> fault(Reason.UNRESOLVED_NAME, "the unit '%s' declares no slot '%s' at '%s'",
                            unit.id(), slotName, node.id()));
            var parsed = InputValidator.parse(declaration.type(), value);
            if (parsed.refusal() != null) {
                throw invalidLinkArgs(declaration, parsed.refusal().ruleId());
            }
            var refusal = InputValidator.validate(declaration.type(), parsed.value());
            if (refusal.isPresent()) {
                throw invalidLinkArgs(declaration, refusal.get().ruleId());
            }
            var slots = new LinkedHashMap<>(status.slots());
            slots.put(unit.id() + ":" + slotName,
                    new WorkflowStatus.Slot(value, source, sourceRef, clock.now()));
            status = status.toBuilder().slots(slots).build();
        }

        private static IllegalArgumentException invalidLinkArgs(InputDecl declaration, String rule) {
            return new IllegalArgumentException(
                    "invalid_link_args: the %s of the slot '%s' refuses the submitted value (%s)"
                            .formatted(declaration.type().sourceText(), declaration.name(), rule));
        }

        /** Records the state as left and returns the target its transition was chosen for. */
        String leftTo(StateNode node, OutcomeTransition transition, String outcome) {
            leave(node, outcome, null);
            return taken(transition);
        }

        /**
         * Takes a transition: the one that lands the plan's work records its landing step {@code done} and lets a
         * queued revision lapse, before any task boundary could come (State Catalogue § A Proposal's States).
         *
         * @return the target of the transition
         */
        private String taken(OutcomeTransition transition) {
            status = RevisionWindow.passed(status, transition, clock.now());
            return transition.targetStateId();
        }

        /** Writes the lines of the advance into the transaction, numbered after the history in force. */
        private void recordHistory() {
            if (history == null || lines.isEmpty()) {
                return;
            }
            var seq = history.nextSeq();
            var numbered = new ArrayList<PlanHistoryLine>(lines.size());
            for (var line : lines) {
                numbered.add(line.line(seq++, clock.now()));
            }
            history.append(transaction, numbered);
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

        EngineStep chain(String firstStateId) {
            var stateId = firstStateId;
            while (true) {
                if (++transitions > MAX_CHAIN) {
                    throw fault(Reason.UNBOUNDED_CHAIN, "the advance chained more than %d transitions at '%s'",
                            MAX_CHAIN, stateId);
                }
                var node = stateOf(unitOf(stack), stateId);
                var refusedComposition = enter(node);
                if (refusedComposition != null) {
                    return EngineStep.ConditionRaised.raise(finish(), PRECONDITION_UNMET, refusedComposition,
                            clock.now(), settlements);
                }
                node = stateOf(unitOf(stack), stateId);
                if (pauseHolds(status, node, PauseStage.AT_NODE, taskBoundary)) {
                    return hold(node);
                }
                var spawned = spawnedJobId;
                spawnedJobId = null;
                switch (node.behavior()) {
                    case StateBehavior.AutoStep auto -> {
                        switch (runPrimitive(node, auto.primitiveId(), auto.transitions())) {
                            case PrimitiveRun.Raised(var conditionKind, var facts) -> {
                                return EngineStep.ConditionRaised.raise(finish(), conditionKind, facts, clock.now(),
                                        settlements);
                            }
                            case PrimitiveRun.Routed(var targetStateId) -> stateId = targetStateId;
                        }
                    }
                    case StateBehavior.SubWorkflowCall call -> {
                        var outcome = call(node, call);
                        if (outcome.refusal() != null) {
                            return EngineStep.ConditionRaised.raise(finish(), PRECONDITION_UNMET,
                                    outcome.refusal(), clock.now(), settlements);
                        }
                        stateId = outcome.targetStateId();
                    }
                    case StateBehavior.TerminalState _ -> {
                        if (stack.isEmpty()) {
                            return ended(finish(), node, settlements);
                        }
                        stateId = returnFromFrame(terminalOutcomeOf(node).id());
                    }
                    case StateBehavior.JobStep job -> {
                        var refused = parkJob(node, job, spawned);
                        if (refused.isEmpty()) {
                            return resting(finish(), node, settlements);
                        }
                        stateId = refused.get();
                    }
                    case StateBehavior.ModelJob modelJob -> {
                        parkTasks(node, modelJob);
                        return resting(finish(), node, settlements);
                    }
                    case StateBehavior.InteractiveLinks _, StateBehavior.QuestionWait _ -> {
                        return resting(finish(), node, settlements);
                    }
                }
            }
        }

        /**
         * Holds the plan at the state the advance entered, one transition after the point its pause names: the
         * transition into the state stamps {@code pause.reached_at} in the same status write, and the state's behaviour
         * does not run. A plan already paused keeps the instant its act stamped and its status unchanged.
         */
        EngineStep hold(StateNode node) {
            var pause = status.pause();
            if (pause != null && pause.reachedAt() == null) {
                status = status.toBuilder().pause(PlanPauseRecord.builder()
                        .point(pause.point())
                        .requestedAt(pause.requestedAt())
                        .reachedAt(holdInstant(pause.requestedAt()))
                        .channel(pause.channel())
                        .deviceId(pause.deviceId())
                        .build()).build();
                return new EngineStep.Resting(finish(), node.id(), awaitedEventOf(node.behavior()), settlements);
            }
            if (transitions > 0) {
                // The advance ran transitions before this hold (leaving the merge section, for one): their history lines
                // and the instant of the advance belong to the status the hold persists.
                return new EngineStep.Resting(finish(), node.id(), awaitedEventOf(node.behavior()), settlements);
            }
            return new EngineStep.Resting(status, node.id(), awaitedEventOf(node.behavior()), settlements);
        }

        /**
         * The instant the hold is reached at: the clock's, but never before the instant the operator asked. A wall
         * clock adjusted backwards is no reason to refuse the hold, so the request's instant stands where the clock is
         * behind it and the record keeps its {@code reached_at >= requested_at} invariant.
         */
        private Instant holdInstant(Instant requestedAt) {
            var now = clock.now();
            return now.isBefore(requestedAt) ? requestedAt : now;
        }

        /**
         * Binds a job state to its job: the composite job state to itself, the job state to the job a job-starting
         * outcome just reported or, without one, to the job the starter starts now.
         *
         * @return the target of the {@code refused} transition when the starter refused the start; empty when the state
         *         is parked
         */
        private Optional<String> parkJob(StateNode node, StateBehavior.JobStep job, @Nullable String spawned) {
            if (job.composite()) {
                status = status.toBuilder().activeJob(new ActiveJob(node.id(), node.id())).build();
                return Optional.empty();
            }
            var jobId = spawned;
            if (jobId == null) {
                var started = jobs.start(JobStarter.StartRequest.builder()
                        .scopeId(status.scopeId())
                        .stateId(node.id())
                        .primitiveId(job.primitiveId())
                        .build());
                if (!(started instanceof JobStarter.StartResult.Started(var startedId))) {
                    leave(node, "refused", null);
                    return Optional.of(taken(transitionOf(node, job.transitions(), "refused", Map.of())));
                }
                jobId = startedId;
            }
            var kind = new JobStarter.StartResult.Started(jobId).kind().wireName();
            status = status.toBuilder()
                    .activeJob(new ActiveJob(node.id(), jobId))
                    .activeJobs(Map.of(job.primitiveId(), JobEntry.builder()
                            .jobId(jobId)
                            .kind(kind)
                            .status("queued")
                            .startedAt(clock.now())
                            .build()))
                    .build();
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
            var entity = modelJob.entityKind();
            var created = tasks.create(QueueTaskCreator.CreateRequest.builder()
                    .scopeId(status.scopeId())
                    .stateId(node.id())
                    .entityKey(entity)
                    .role(role)
                    .build());
            status = status.toBuilder()
                    .activeJob(new ActiveJob(node.id(), node.id()))
                    .activeTasks(Map.of(entity, TaskEntry.builder()
                            .queueTaskId(created.queueTaskId())
                            .role(role)
                            .state("queued")
                            .outcome(null)
                            .reason(null)
                            .build()))
                    .build();
        }

        /**
         * Makes the state current: its phase applies, the bindings of the state left are cleared, and a queued revision
         * lapses where the state lies outside the window of a revision. The hand-back is entered for good: the status
         * says from here on that the plan left its run ({@code post_run_only}), and it says so already at every state
         * where the exit is taken and a pause can hold the plan before the hand-back: the state that calls it, and the
         * terminal of a phase, or of a unit the phase called, whose exit leads there.
         */
        private @Nullable Map<String, String> enter(StateNode node) {
            var entry = new InstanceComposition.Entry(node.id(), leftStateId, leftOutcome);
            leftStateId = null;
            leftOutcome = null;
            var phase = phaseOf(unitOf(stack), node.id(), stack, status);
            var phaseEnteredAt = phase.equals(status.phase()) ? status.phaseEnteredAt() : clock.now();
            status = status.toBuilder()
                    .state(node.id())
                    .phase(phase)
                    .phaseEnteredAt(phaseEnteredAt)
                    .callStack(stack.toStore())
                    .activeJob(null)
                    .activeJobs(Map.of())
                    .activeTasks(Map.of())
                    .build();
            status = RevisionWindow.HAND_BACK.equals(node.id()) ? RevisionWindow.left(status)
                    : RevisionWindow.keptOrLapsed(status);
            record(PlanHistoryLine.Event.ENTERED, node.id(), null);
            var refused = composeAtEntry(entry);
            // Asked behind the composition: the state and its callee are read from the version in force, which the
            // entry may have composed.
            if (refused == null && leadsToTheHandBack(stateOf(unitOf(stack), node.id()))) {
                status = RevisionWindow.left(status);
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
         */
        void resumeEntry(StateNode node) {
            if (composition == null || history == null || status.scopeType() != JournalScopeType.PLAN) {
                return;
            }
            var path = stack.toStore().stream().map(WorkflowStatus.CallFrame::subworkflowId).toList();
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
            var remaining = stack;
            var frameResults = results.iterator();
            while (reached.behavior() instanceof StateBehavior.TerminalState && !remaining.isEmpty()) {
                var outcome = terminalOutcomeOf(reached).id();
                var result = frameResults.next();
                var popped = remaining.pop();
                remaining = popped.remaining();
                var unit = unitOf(remaining);
                var targets = stateOf(unit, popped.frame().callerStateId()).behavior()
                        instanceof StateBehavior.SubWorkflowCall call ? targetsOf(call, outcome, result)
                        : List.<String>of();
                if (targets.size() != 1) {
                    return false;
                }
                reached = stateOf(unit, targets.getFirst());
            }
            return RevisionWindow.HAND_BACK.equals(reached.id()) || callsTheHandBack(reached);
        }

        private static List<String> targetsOf(StateBehavior.SubWorkflowCall call, String outcome,
                Map<String, Object> result) {
            return call.transitions().stream()
                    .filter(transition -> transition.outcomeName().equals(outcome) && resultGuardHolds(transition, result))
                    .map(OutcomeTransition::targetStateId).toList();
        }

        /**
         * Whether the state calls the hand-back: the call state the exit {@code hand_back} of a phase and {@code
         * plan.return} lead to, whose callee is entered at {@code finalize.hand-back}. A plan paused at {@code
         * after_phase} rests at that call state before the call, and it has left its run there. A call whose entry
         * cannot be named here (it names none, and the callee binds several) is no such call; the call itself reports
         * it.
         */
        private boolean callsTheHandBack(StateNode node) {
            if (status.scopeType() != JournalScopeType.PLAN
                    || !(node.behavior() instanceof StateBehavior.SubWorkflowCall call)) {
                return false;
            }
            var bindings = unitById(call.subWorkflowId()).entryBindings();
            var entry = call.entry() != null ? call.entry() : bindings.size() == 1 ? bindings.keySet().iterator().next()
                    : null;
            var bound = entry == null ? null : bindings.get(entry);
            return bound != null && RevisionWindow.HAND_BACK.equals(bound.stateId());
        }

        /**
         * Composes the version of the server event whose target state the state is, in the transaction that enters it,
         * so the version is in force for the rest of this chain (Workflow DSL § Versions &amp; Composition Events).
         *
         * @return the facts of a refused composition, which the signal raises as {@code precondition_unmet}; {@code
         *         null} when the state composes no event or the version composed
         */
        private @Nullable Map<String, String> composeAtEntry(InstanceComposition.Entry entry) {
            if (composition == null || status.scopeType() != JournalScopeType.PLAN) {
                return null;
            }
            var event = composition.serverEventAt(entry).orElse(null);
            if (event == null || event == CompositionEvent.START
                    || event.trigger() != CompositionEvent.Trigger.SERVER) {
                return null;
            }
            if (transaction == null || history == null) {
                return Map.of("reason", PRECONDITION_UNMET, "detail",
                        ("the event '%s' composes only in an advance that carries the transaction and the plan's "
                                + "history").formatted(event.wireName()));
            }
            if (justComposed != null) {
                return Map.of("reason", PRECONDITION_UNMET, "detail",
                        "the version composed earlier in this advance must be committed before '%s' composes another"
                                .formatted(event.wireName()));
            }
            return composeAndTakeForce(event);
        }

        /**
         * Composes the event at the position and puts a composed version in force; a refused version leaves the version
         * in force and is reported as the condition facts.
         *
         * @param event the composition event
         * @return the facts of the refusal, {@code null} when a version took force
         */
        private @Nullable Map<String, String> composeAndTakeForce(CompositionEvent event) {
            if (composition == null) {
                throw new IllegalStateException("no plan instance composition is wired");
            }
            if (status.scopeType() != JournalScopeType.PLAN) {
                throw new IllegalStateException(
                        "the %s scope composes no plan instance".formatted(status.scopeType().wireName()));
            }
            var composing = transaction;
            if (composing == null) {
                throw new IllegalStateException(
                        "the event '%s' composes in the transaction of an advance".formatted(event.wireName()));
            }
            if (history == null) {
                throw new IllegalStateException("the event '%s' composes in an advance that carries the plan's history"
                        .formatted(event.wireName()));
            }
            var result = composition.compose(event, position(), status.instanceVersionInForce().orElse(0));
            return switch (result) {
                case CompositionResult.Composed composed -> {
                    takeForce(composing, composed);
                    yield null;
                }
                case CompositionResult.Refused refused -> {
                    composition.recordOutcome(composing, refused);
                    yield refusalFacts(event, refused);
                }
            };
        }

        /**
         * Puts a composed version in force from here on: records it and its history line in the transaction, switches
         * the units to the version's composed files, and leaves every counter and every history line as they are. A
         * post-run-only version (the events {@code fallback} and {@code empty_harvest}) is the plan's way out of its
         * run, so the status says so from here on and a queued revision lapses.
         *
         * @param composing the transaction of the advance
         * @param composed  the composed version
         */
        private void takeForce(ScopeTransaction composing, CompositionResult.Composed composed) {
            var version = composed.instance().version();
            instanceVersion = version;
            composition.recordOutcome(composing, composed);
            justComposed = composition.unitsOf(composed);
            unitsInForce.clear();
            status = status.toBuilder().instanceVersion(version).build();
            if (composed.instance().header().event().postRunOnly()) {
                status = RevisionWindow.left(status);
            }
            record(PlanHistoryLine.Event.INSTANCE, PlanInstanceComposer.PLAN_UNIT,
                    composed.instance().header().event().wireName());
        }

        private static Map<String, String> refusalFacts(CompositionEvent event, CompositionResult.Refused refused) {
            var facts = new LinkedHashMap<String, String>();
            facts.put("event", event.wireName());
            facts.put("reason", refused.refusal().wireName());
            if (!refused.violations().isEmpty()) {
                facts.put("violation", String.join("; ", refused.violations()));
            }
            return facts;
        }

        /**
         * Composes version 1 of a plan in its creation transaction: {@code start} is the creation's event, so a refused
         * creation composition creates no plan and is returned as a value.
         *
         * @return the facts of a refused creation composition, which {@code start} returns as a raised condition; empty
         *         when it composed or composes nothing
         */
        private Optional<Map<String, String>> composeStart() {
            if (composition == null || status.scopeType() != JournalScopeType.PLAN) {
                return Optional.empty();
            }
            return Optional.ofNullable(composeAndTakeForce(CompositionEvent.START));
        }

        /**
         * Composes an operator or configuration event at the current position and puts its version in force from the
         * next transition: the state does not move.
         *
         * @param event the operator or configuration event
         * @return the composition's result
         */
        CompositionResult composeOperator(CompositionEvent event) {
            if (composition == null) {
                throw new IllegalStateException("no plan instance composition is wired");
            }
            var composing = transaction;
            if (composing == null) {
                throw new IllegalStateException(
                        "the event '%s' composes in a transaction".formatted(event.wireName()));
            }
            var result = composition.compose(event, position(), status.instanceVersionInForce().orElse(0));
            switch (result) {
                case CompositionResult.Composed composed -> takeForce(composing, composed);
                case CompositionResult.Refused refused -> composition.recordOutcome(composing, refused);
            }
            return result;
        }

        /** Writes the status and the pending history lines of an operator composition. */
        WorkflowStatus flush() {
            status = status.toBuilder().updatedAt(clock.now()).build();
            recordHistory();
            return status;
        }

        /**
         * Runs the primitive of an {@code auto} state, or of a composite job state its event resumes, and selects the
         * transition of the returned outcome, or the condition its reason maps to.
         *
         * @return the target of that transition, or the condition to raise instead of it
         */
        PrimitiveRun runPrimitive(StateNode node, String primitiveId, List<OutcomeTransition> transitions) {
            return runPrimitive(node, primitiveId, transitions, Map.of());
        }

        /**
         * Runs the primitive of an {@code auto} state, or of a composite job state its event resumes, and selects the
         * transition of the returned outcome. The primitive runs as a {@link Command}: the record the binder returns is
         * its input, with a fresh command id, the correlation id and the provenance of the advance. A reason the outcome
         * does not declare is a fault; a reason that maps to a condition kind raises that condition instead of the
         * transition: the result's facts are not merged, no job is bound, no {@code left} line is recorded and no
         * transition is taken. Either exit appends one {@link CommandSettlement} of the run to the advance.
         *
         * @param operatorParameters the operator's submission for an operator link's free parameters; empty otherwise
         * @return the target of that transition, or the condition to raise instead of it
         * @throws NullPointerException if the run carries no provenance: a primitive never runs without a cause
         */
        PrimitiveRun runPrimitive(StateNode node, String primitiveId, List<OutcomeTransition> transitions,
                Map<String, String> operatorParameters) {
            var cause = Objects.requireNonNull(provenance, "provenance");
            var primitive = primitiveOf(primitiveId);
            var parameters = Objects.requireNonNull(binder.bind(primitive, status, operatorParameters), "parameters");
            var command = Command.builder()
                    .commandId(CommandId.random(ids))
                    .correlationId(correlationId)
                    .primitiveId(primitive.id())
                    .input(parameters)
                    .provenance(cause)
                    .issuedAt(clock.now())
                    .build();
            var scopeId = Optional.ofNullable(status.scopeId());
            WorkflowExecutionContext context = () -> scopeId;
            PrimitiveResult<?> result = execute(primitive, context, command.input());
            if (!primitive.outcomeType().isInstance(result.outcome())) {
                throw fault(Reason.UNDECLARED_OUTCOME, "the primitive '%s' of the state '%s' returned %s",
                        primitive.id(), node.id(), result.outcome());
            }
            requireDeclaredReason(primitive, node, result);
            var outcome = result.outcome().wireName();
            var reason = result.reason();
            var conditionKind = reason == null ? Optional.<String>empty() : reason.conditionKind();
            if (reason != null && conditionKind.isPresent()) {
                settle(command, result, conditionKind.get());
                return new PrimitiveRun.Raised(conditionKind.get(),
                        conditionFacts(primitive.id(), outcome, reason.wireName(), result.updatedFacts()));
            }
            if (!results.isEmpty()) {
                results.peek().putAll(result.updatedFacts());
            }
            spawnedJobId = result.spawnedJobId();
            leave(node, outcome, reason == null ? null : reason.wireName());
            var targetStateId = taken(transitionOf(node, transitions, outcome, Map.of()));
            settle(command, result, null);
            return new PrimitiveRun.Routed(targetStateId);
        }

        /**
         * Appends the settlement of one run to the advance: the command, the outcome, its class and reason, the raw
         * facts, the job the result reported, and the condition the reason raised.
         *
         * @param raisedCondition the condition kind the reason raised; {@code null} on the routed exit
         */
        private void settle(Command command, PrimitiveResult<?> result, @Nullable String raisedCondition) {
            var reason = result.reason();
            settlements.add(CommandSettlement.builder()
                    .command(command)
                    .outcome(result.outcome().wireName())
                    .outcomeClass(result.outcome().outcomeClass())
                    .reason(reason == null ? null : reason.wireName())
                    .facts(result.updatedFacts())
                    .spawnedJobId(result.spawnedJobId())
                    .raisedCondition(raisedCondition)
                    .settledAt(clock.now())
                    .build());
        }

        /**
         * Requires the reason of a result to pair with its outcome: none when the outcome declares no reason type, a
         * constant of the declared type when it declares one. The result refuses a foreign reason when it is built; this
         * check holds for a result whose outcome answers another reason type after that.
         *
         * @throws InternalFaultException {@code UNDECLARED_OUTCOME} naming the primitive, the state and the reason
         */
        private static void requireDeclaredReason(Primitive<?, ?> primitive, StateNode node,
                PrimitiveResult<?> result) {
            var reason = result.reason();
            var declaredType = result.outcome().reasonType().orElse(null);
            var declared = reason == null ? declaredType == null : declaredType != null && declaredType.isInstance(reason);
            if (!declared) {
                if (reason == null) {
                    throw fault(Reason.UNDECLARED_OUTCOME,
                            "the primitive '%s' of the state '%s' returned the outcome '%s' with no reason, although "
                                    + "the outcome declares one",
                            primitive.id(), node.id(), result.outcome().wireName());
                }
                throw fault(Reason.UNDECLARED_OUTCOME,
                        "the primitive '%s' of the state '%s' returned the outcome '%s' with the reason '%s', which the "
                                + "outcome does not declare",
                        primitive.id(), node.id(), result.outcome().wireName(), reason.wireName());
            }
        }

        /**
         * What running a primitive ends in: the target of the transition of its outcome, or the condition its reason
         * maps to, raised instead of the transition.
         */
        private sealed interface PrimitiveRun {

            /**
             * The transition of the outcome is taken.
             *
             * @param targetStateId the target of the transition
             */
            record Routed(String targetStateId) implements PrimitiveRun {
            }

            /**
             * The condition the reason maps to is raised instead of the transition.
             *
             * @param conditionKind the condition kind the reason maps to
             * @param facts         the facts of the condition
             */
            record Raised(String conditionKind, Map<String, String> facts) implements PrimitiveRun {
            }
        }

        /**
         * The outcome of one call: the state the callee is entered at, or the facts of a refused bind.
         *
         * @param targetStateId the entry state of the callee; {@code null} when the bind refused
         * @param refusal       the facts of the refusal, {@code null} when the call bound and pushed its frame
         */
        private record CallOutcome(@Nullable String targetStateId, @Nullable Map<String, String> refusal) {

            static CallOutcome into(String stateId) {
                return new CallOutcome(stateId, null);
            }

            static CallOutcome refused(Map<String, String> facts) {
                return new CallOutcome(null, facts);
            }
        }

        /**
         * Binds a call: resolves every input of the callee in the order of ADR {@code workflow-dsl/014}, resolves a slot
         * reference to the slot's value and consumes it, validates every value against the input's closed type and
         * pushes the frame with the provenance of each value. A refusal leaves the state and the stack as they are.
         *
         * @param node the calling state
         * @param call the call
         * @return the entry state, or the facts of the refusal
         */
        private CallOutcome call(StateNode node, StateBehavior.SubWorkflowCall call) {
            var callee = unitById(call.subWorkflowId());
            var entry = entryOf(callee, call);
            var declaringUnit = unitOf(stack);
            var declared = callee.frontmatter().inputs().stream().map(InputDecl::name).toList();
            for (var name : call.paramBindings().keySet()) {
                if (!declared.contains(name)) {
                    return CallOutcome.refused(undeclared(callee, name));
                }
            }
            var slots = new LinkedHashMap<>(status.slots());
            var bound = new LinkedHashMap<String, CallValue>();
            var sources = new LinkedHashMap<String, ArgSource>();
            for (var input : callee.frontmatter().inputs()) {
                var resolution = resolve(declaringUnit, callee, input, call.paramBindings(), slots);
                if (resolution instanceof Resolution.Refused(var facts)) {
                    return CallOutcome.refused(facts);
                }
                if (resolution instanceof Resolution.Bound(var value, var source)) {
                    var refusal = validateInput(callee, input, value);
                    if (refusal.isPresent()) {
                        return CallOutcome.refused(refusal.get());
                    }
                    bound.put(input.name(), value);
                    sources.put(input.name(), source);
                }
            }
            if (!slots.equals(status.slots())) {
                status = status.toBuilder().slots(slots).build();
            }
            var frame = CallFrame.builder()
                    .callerWorkflowId(declaringUnit.id())
                    .callerStateId(node.id())
                    .subWorkflowId(callee.id())
                    .entry(entry)
                    .boundArgs(bound)
                    .argSources(sources)
                    .commandId(CommandId.random(ids))
                    .correlationId(correlationId)
                    .pushedAt(clock.now().toString())
                    .build();
            record(PlanHistoryLine.Event.CALLED, callee.id(), null);
            stack = stack.push(frame);
            results.push(new LinkedHashMap<>());
            return CallOutcome.into(callee.entryBindings().get(entry).stateId());
        }

        /** The resolution of one input of a call: a value with its provenance, an absent optional input, or a refusal. */
        private sealed interface Resolution {

            /** @param value the value to bind @param source its provenance */
            record Bound(CallValue value, ArgSource source) implements Resolution {
            }

            /** An input whose absence the optional form admits. */
            record Absent() implements Resolution {
            }

            /** @param facts the facts of the refusal */
            record Refused(Map<String, String> facts) implements Resolution {
            }
        }

        /**
         * Resolves one input of the callee in the order of ADR {@code workflow-dsl/014}: the value the call site binds,
         * the value of the {@code input_fallback} configuration key, the compiled default, and absence under {@code ?}.
         *
         * @param declaringUnit the unit that declares the slot the call site may bind
         * @param callee        the called unit
         * @param input         the input to resolve
         * @param bindings      the values the call site binds
         * @param slots         the slots of the scope, from which a bound slot is consumed
         * @return the resolution
         */
        private Resolution resolve(WorkflowDefinition declaringUnit, WorkflowDefinition callee, InputDecl input,
                Map<String, CallValue> bindings, Map<String, WorkflowStatus.Slot> slots) {
            var bound = bindings.get(input.name());
            if (bound != null) {
                if (bound instanceof CallValue.SlotRef(var name)) {
                    var key = declaringUnit.id() + ":" + name;
                    var slot = slots.remove(key);
                    if (slot == null) {
                        return new Resolution.Refused(unbound(callee, input));
                    }
                    var parsed = InputValidator.parse(input.type(), slot.value());
                    if (parsed.refusal() != null) {
                        return new Resolution.Refused(refused(callee, input, parsed.refusal().ruleId()));
                    }
                    return new Resolution.Bound(parsed.value(), new ArgSource(slot.source(), slot.sourceRef()));
                }
                return new Resolution.Bound(bound, new ArgSource(ArgSource.LITERAL, null));
            }
            if (input.fallback() != null) {
                if (bindingContext == null && !input.optional() && input.defaultValue() == null) {
                    return new Resolution.Refused(noBindingContext(callee, input));
                }
                var configured = bindingContext == null ? Optional.<String>empty()
                        : bindingContext.configValue(input.fallback());
                if (configured.isPresent()) {
                    var parsed = InputValidator.parse(input.type(), configured.get());
                    if (parsed.refusal() != null) {
                        return new Resolution.Refused(refused(callee, input, parsed.refusal().ruleId()));
                    }
                    return new Resolution.Bound(parsed.value(), new ArgSource(ArgSource.CONFIG, input.fallback()));
                }
            }
            if (input.defaultValue() != null) {
                return new Resolution.Bound(input.defaultValue(), new ArgSource(ArgSource.DEFAULT, null));
            }
            if (input.optional()) {
                return new Resolution.Absent();
            }
            return new Resolution.Refused(missing(callee, input));
        }

        /**
         * Validates a bound value against the closed type of the callee's input, the confinement and the staging set.
         *
         * @return the facts of the refusal, empty when the value is accepted
         */
        private Optional<Map<String, String>> validateInput(WorkflowDefinition callee, InputDecl input,
                CallValue value) {
            var type = input.type();
            if (type instanceof InputType.PathList && value instanceof CallValue.EnumList(var texts)
                    && texts.isEmpty()) {
                return Optional.of(refused(callee, input, InputValidator.RULE_EMPTY));
            }
            var refusal = InputValidator.validate(type, value);
            if (refusal.isPresent()) {
                return Optional.of(refused(callee, input, refusal.get().ruleId()));
            }
            if (type instanceof InputType.Path && value instanceof CallValue.EnumValue(var text)) {
                return confined(text) ? Optional.empty()
                        : Optional.of(refused(callee, input, confinementRule(text)));
            }
            if (type instanceof InputType.PathList && value instanceof CallValue.EnumList(var texts)) {
                for (var text : texts) {
                    if (!confined(text)) {
                        return Optional.of(refused(callee, input, confinementRule(text)));
                    }
                }
            }
            return Optional.empty();
        }

        /**
         * @param text a path that passed the syntactic rules
         * @return whether the path is confined to the worktree and belongs to the staging set
         */
        private boolean confined(String text) {
            if (bindingContext == null) {
                return false;
            }
            var roots = new WorkspaceRoots(bindingContext.worktreeRoot(), Set.of());
            if (!(PathConfinement.confine(roots, text) instanceof ConfinementOutcome.Confined)) {
                return false;
            }
            return bindingContext.stagingSet().contains(text);
        }

        private String confinementRule(String text) {
            if (bindingContext == null) {
                return InputValidator.RULE_PATH_NO_CONTEXT;
            }
            var roots = new WorkspaceRoots(bindingContext.worktreeRoot(), Set.of());
            return PathConfinement.confine(roots, text) instanceof ConfinementOutcome.Confined
                    ? InputValidator.RULE_PATH_STAGING
                    : InputValidator.RULE_PATH_CONFINEMENT;
        }

        private static Map<String, String> unbound(WorkflowDefinition callee, InputDecl input) {
            var facts = new LinkedHashMap<String, String>();
            facts.put("reason", "input_unbound");
            facts.put("input", callee.id() + ".input." + input.name());
            return facts;
        }

        /**
         * The facts of a required input no source supplied: no value at the call site, no configuration value, no
         * compiled default and no optional form.
         */
        private static Map<String, String> missing(WorkflowDefinition callee, InputDecl input) {
            var facts = new LinkedHashMap<String, String>();
            facts.put("reason", "missing_param");
            facts.put("input", callee.id() + ".input." + input.name());
            return facts;
        }

        /**
         * The facts of an argument the callee does not declare: a call may not pass a name that is no input, and the
         * bind refuses it before it resolves any declared input.
         */
        private static Map<String, String> undeclared(WorkflowDefinition callee, String name) {
            var facts = new LinkedHashMap<String, String>();
            facts.put("reason", "undeclared_param");
            facts.put("input", callee.id() + ".input." + name);
            return facts;
        }

        /**
         * The facts of a fallback input the bind cannot resolve: the engine carries no binding context, so the
         * configuration value the input names cannot be read.
         */
        private static Map<String, String> noBindingContext(WorkflowDefinition callee, InputDecl input) {
            var facts = new LinkedHashMap<String, String>();
            facts.put("reason", "input_refused");
            facts.put("input", callee.id() + ".input." + input.name());
            facts.put("rule", InputValidator.RULE_NO_CONTEXT);
            return facts;
        }

        private static Map<String, String> refused(WorkflowDefinition callee, InputDecl input, String rule) {
            var facts = new LinkedHashMap<String, String>();
            facts.put("reason", "input_refused");
            facts.put("input", callee.id() + ".input." + input.name());
            facts.put("rule", rule);
            return facts;
        }

        /**
         * The entry a call goes through, which its frame records and whose bound state the call enters: the entry the
         * call names, or the callee's sole entry when the call names none.
         */
        private String entryOf(WorkflowDefinition callee, StateBehavior.SubWorkflowCall call) {
            var bindings = callee.entryBindings();
            var entry = call.entry();
            if (entry != null) {
                if (!bindings.containsKey(entry)) {
                    throw fault(Reason.UNRESOLVED_NAME, "the sub-workflow '%s' binds no entry '%s'", callee.id(),
                            entry);
                }
                return entry;
            }
            if (bindings.size() != 1) {
                throw fault(Reason.UNRESOLVED_NAME, "the call of '%s' names no entry, and the callee binds %s entries",
                        callee.id(), bindings.size());
            }
            return bindings.keySet().iterator().next();
        }

        /**
         * Pops the top frame, drops the retry counts of the left sub-workflow, restores the caller's phase and selects
         * the caller's transition of the returned outcome.
         *
         * @return the target of that transition, in the calling unit
         */
        String returnFromFrame(String outcome) {
            var callee = unitOf(stack);
            leave(stateOf(callee, status.state()), outcome, null);
            var popped = stack.pop();
            var result = results.pop();
            stack = popped.remaining();
            var frame = popped.frame();
            var caller = stateOf(unitOf(stack), frame.callerStateId());
            var phase = phaseOf(unitOf(stack), caller.id(), stack, status);
            status = status.toBuilder()
                    .phase(phase)
                    .phaseEnteredAt(phase.equals(status.phase()) ? status.phaseEnteredAt() : clock.now())
                    .callStack(stack.toStore())
                    .retryCounters(clearedFor(status.retryCounters(), callee))
                    .build();
            record(PlanHistoryLine.Event.RETURNED, callee.id(), outcome);
            if (!(caller.behavior() instanceof StateBehavior.SubWorkflowCall call)) {
                throw fault(Reason.UNRESOLVED_NAME, "the calling state '%s' of the frame is no call state",
                        caller.id());
            }
            leave(caller, outcome, null);
            return taken(transitionOf(caller, call.transitions(), outcome, result));
        }

        /** Unwinds every frame and drops the retry counts of every unwound sub-workflow. */
        void unwindAll() {
            var retryCounters = status.retryCounters();
            var remaining = stack;
            for (var _ : stack.unwound()) {
                retryCounters = clearedFor(retryCounters, unitOf(remaining));
                remaining = remaining.pop().remaining();
            }
            stack = CallStack.empty();
            results.clear();
            status = status.toBuilder().callStack(List.of()).retryCounters(retryCounters).build();
        }

        private WorkflowStatus finish() {
            status = status.toBuilder().callStack(stack.toStore()).updatedAt(clock.now()).build();
            recordHistory();
            return status;
        }
    }

    private static RetryCounters clearedFor(RetryCounters counters, WorkflowDefinition subWorkflow) {
        var cleared = counters;
        for (var stateId : subWorkflow.states().keySet()) {
            cleared = cleared.clearedFor(stateId);
        }
        return cleared;
    }

    /**
     * Selects the one transition of an outcome: of the transitions routing it, the one without a result guard or whose
     * result guard holds over the result record.
     */
    private static OutcomeTransition transitionOf(StateNode node, List<OutcomeTransition> transitions, String outcome,
            Map<String, Object> result) {
        var matching = transitions.stream()
                .filter(transition -> transition.outcomeName().equals(outcome))
                .filter(transition -> resultGuardHolds(transition, result))
                .toList();
        if (matching.size() != 1) {
            throw fault(Reason.UNDECLARED_OUTCOME, "the state '%s' has %d transitions for the outcome '%s', not one",
                    node.id(), matching.size(), outcome);
        }
        return matching.getFirst();
    }

    /** Whether a transition has no result guard, or its result guard holds over the result record. */
    private static boolean resultGuardHolds(OutcomeTransition transition, Map<String, Object> result) {
        var guard = transition.resultGuard();
        return guard == null || GuardEvaluator.holds(guard, result);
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
