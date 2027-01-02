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

import de.cuioss.tools.logging.CuiLogger;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.profile.CanonicalJson;
import de.planmarshall.core.profile.ProfileSetKind;
import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.JobRunner;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.WorkerState;
import de.planmarshall.runtime.job.JobConfinementComposer;
import de.planmarshall.runtime.job.JobRefusal;
import de.planmarshall.runtime.job.SubprocessJobRunner;
import de.planmarshall.runtime.job.TreeNotSetUpException;
import de.planmarshall.runtime.job.WithheldFilesUnlistedException;
import de.planmarshall.runtime.job.WorkerEgressProxy;
import de.planmarshall.runtime.job.WorkerStart;
import de.planmarshall.runtime.launch.HarnessEnrolment;
import de.planmarshall.runtime.launch.HarnessVerification;
import de.planmarshall.runtime.launch.HeadlessBlock;
import de.planmarshall.runtime.launch.LaunchComposer;
import de.planmarshall.runtime.launch.LaunchRefusal;
import de.planmarshall.runtime.launch.LaunchRequest;
import de.planmarshall.runtime.launch.MachineHostTools;
import de.planmarshall.runtime.launch.WorkerLaunch;
import de.planmarshall.runtime.log.RuntimeLogMessages.INFO;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;
import de.planmarshall.runtime.start.JobPrivateDirectories;

/**
 * The supervisor of one role in one project (PM-WORK-3, PM-WF-14): it starts the workers its queued tasks need, up to
 * the role's {@code count}, and keeps the generations it started in a registry that every later step of the supervision
 * — detection, recycling, ending, fencing and replacement — reads.
 * <p>
 * The start decision is the specification's: a {@code fresh} role gets one worker per queued task, a {@code warm} role
 * one worker per working directory, never more than the role's {@code count} workers of its form at once and, for a
 * warm role, only while the role has queued work. Every start is bounded by the start-failure guard, the
 * verification-record gate, the machine model slots and one writer per plan, and it composes and starts through the
 * landed {@link LaunchComposer} and {@link SubprocessJobRunner#startWorker(WorkerStart)} — the supervisor keeps no
 * launch composition and no process of its own. A launch the runtime refuses before its spawn is recorded through
 * {@link SubprocessJobRunner#refuseWorker(WorkerStart.Refusal)} and reported as a declined start of the role on its
 * harness; it is counted here into the start-failure guard. A worker that died after its spawn and before its first
 * call is counted by the {@link SupervisionPass}, which alone sees that end.
 * <p>
 * Every generation is registered with its {@link WorkerLifecycle}, which maps onto the job record's worker state
 * ({@link WorkerState.State}); {@link WorkerLifecycle#transitionTo(WorkerLifecycle)} refuses a transition the protocol
 * does not have and every transition out of a terminal state.
 * <p>
 * The role's starts are serialized by one start lock, so two concurrent callers never start beyond the role's count.
 * That lock is NOT the registry's monitor: the harness's start spacing is awaited outside the registry monitor, and a
 * worker's call never takes the start lock, so the pending worker's first call — which reads the registry through
 * {@link #generation(String)} — releases the wait instead of queueing behind it. A successful start logs
 * {@code WORKER_GENERATION_STARTED} exactly once.
 *
 * @since 0.1
 */
public final class WorkerSupervisor implements GradingWorkers {

    private static final CuiLogger LOGGER = new CuiLogger(WorkerSupervisor.class);

    /** The budget key of the worker of a role; the learned budget of the plan package replaces the floor later. */
    private static final String BUDGET_KEY_PREFIX = "worker:";

    /** {@code 0}: the launch prompt carries no in-band bound. */
    private static final int NO_IN_BAND_BOUND = 0;

    private static final String JOBS = "jobs";
    private static final String RUN = "run";

    private final SupervisorEnvironment environment;
    private final ModelSlots chatSlots;
    private final Object startLock = new Object();

    /**
     * The registry, in start order. It changes and is iterated under this supervisor's monitor alone; a single read of
     * {@link #liveGeneration} needs no more than the map's own lock, which no thread holds while it waits.
     */
    private final Map<String, WorkerGeneration> generations = Collections.synchronizedMap(new LinkedHashMap<>());

    /** The generations started for a chat, entered before the spawn, so the first call of a chat's worker finds its own. */
    private final Set<String> chatGenerations = ConcurrentHashMap.newKeySet();

    private final Map<String, WorkerEgressProxy> egressProxies = new ConcurrentHashMap<>();

    /**
     * The tasks of refused {@code zero_tool} starts that are still to be ended, each once: noted by the start that
     * was refused, ended by {@link #closeRefused()} with no monitor held, and taken back before a later start for the
     * same task spawns its worker. A close asks this map inside its queue transaction, so it is read without a monitor.
     * The question and the start that takes a note back change its state in one step each, so exactly one of the two
     * gets the task while the note is there; it goes with the close that succeeded.
     */
    private final ConcurrentMap<RefusedTask, CloseState> refusedTasks = new ConcurrentHashMap<>();

    /** The noted tasks a start is closing at this moment, so two starts never close one task at the same time. */
    private final Set<RefusedTask> closingRefused = ConcurrentHashMap.newKeySet();
    private final AtomicReference<Consumer<WorkerGeneration>> observationBegin =
            new AtomicReference<>(_ -> {
            });
    private boolean admitting = true;

    /**
     * @param environment the collaborators and installation values of the project
     * @throws NullPointerException if the environment is {@code null}
     */
    public WorkerSupervisor(SupervisorEnvironment environment) {
        this(environment, Objects.requireNonNull(environment, "environment").slots());
    }

    /**
     * @param environment the collaborators of the supervisor
     * @param chatSlots   the model slots a chat's worker claims its own slot from: a {@code read_only} claim that
     *                    names no plan, so it never waits behind the plan's writer and a paused plan's chat still
     *                    gets one. A lease of it is released through the environment's slots, by its generation
     * @throws NullPointerException if an argument is {@code null}
     */
    public WorkerSupervisor(SupervisorEnvironment environment, ModelSlots chatSlots) {
        this.chatSlots = Objects.requireNonNull(chatSlots, "chatSlots");
        this.environment = Objects.requireNonNull(environment, "environment");
    }

    /**
     * What one start of a request decided.
     *
     * @since 0.1
     */
    public sealed interface StartOutcome permits StartOutcome.Started, StartOutcome.Declined {

        /**
         * The worker was started and registered.
         *
         * @param generation the started generation
         * @since 0.1
         */
        record Started(WorkerGeneration generation) implements StartOutcome {

            /** @throws NullPointerException if the generation is {@code null} */
            public Started {
                Objects.requireNonNull(generation, "generation");
            }
        }

        /**
         * The supervisor did not start the requested worker.
         *
         * @param reason why the start was declined
         * @param report the bounded, redacted report of a refusal this decline counted as a start failure, or that it
         *               would have counted for a role with a connection, which the assembly's clients show to the
         *               operator; {@code null} for every other decline
         * @since 0.1
         */
        record Declined(WorkerStartRefusal reason, @Nullable StartFailureReport report) implements StartOutcome {

            /** @throws NullPointerException if the reason is {@code null} */
            public Declined {
                Objects.requireNonNull(reason, "reason");
            }
        }
    }

    /**
     * Starts the workers these requests ask for, as far as the role's form, its {@code count}, the guard, the gate and
     * the model slots admit them.
     *
     * @param requests the starts one caller asks for, all of one role with one configuration, since a plan can
     *                 override that of a role and the usage limit holds each configuration on its own
     * @return one outcome per request the role's bounds and the guard admitted, in request order; the requests beyond
     *         the role's count, and the requests left after the guard began to hold mid-batch, are not attempted and
     *         have no outcome; a request the gate no longer admits mid-batch is declined {@code harness_ineligible}.
     *         A call that begins after the drain, and a call with no request, return an empty list.
     * @throws NullPointerException     if the list or an element is {@code null}
     * @throws IllegalArgumentException if the requests name different roles or configurations
     * @throws RuntimeException         whatever a start raises — the eligibility gate, the verification, the
     *                                  composition, the refusal write or the spawn; the probe the guard admitted is
     *                                  settled before it propagates, so a throwing start never leaves the guard held
     *                                  with no future probe. An earlier request of the same call that started a worker
     *                                  keeps the probe in flight, and it is settled through that worker's own first call
     *                                  or failure instead.
     */
    public List<StartOutcome> start(List<WorkerStartRequest> requests) {
        return startReplacing(requests, Set.of());
    }

    @Override
    public Optional<String> start(WorkerStartRequest request, Collection<String> endedGenerationIds) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(endedGenerationIds, "endedGenerationIds");
        var outcomes = startReplacing(List.of(request), endedGenerationIds);
        if (outcomes.isEmpty()) {
            return Optional.empty();
        }
        return outcomes.getFirst() instanceof StartOutcome.Started(WorkerGeneration generation)
                ? Optional.of(generation.generationId())
                : Optional.empty();
    }

    /**
     * Starts the workers these requests ask for, as far as the role's form, its {@code count}, the guard, the gate and
     * the model slots admit them. A generation the caller already asked to end holds no place of the role's
     * {@code count}: its replacement starts in the same call, instead of after the ended generation left the registry.
     *
     * @param requests            the starts one caller asks for, all of one role with one configuration
     * @param endedGenerationIds  the generations the caller already asked to end
     * @return one outcome per request the role's bounds and the guard admitted, in request order
     */
    private List<StartOutcome> startReplacing(List<WorkerStartRequest> requests,
            Collection<String> endedGenerationIds) {
        Objects.requireNonNull(requests, "requests");
        if (requests.isEmpty()) {
            return List.of();
        }
        var role = requests.getFirst().role();
        for (var request : requests) {
            requireSameRole(role, request.role());
        }
        try {
            return startLocked(role, requests, endedGenerationIds);
        } finally {
            // closing tasks waits for the queue lock: no monitor is held meanwhile
            try {
                closeRefused();
            } finally {
                environment.startGuard().closeHeld(role.artifact().name(), role.harness());
            }
        }
    }

    /**
     * Ends the tasks of the refused {@code zero_tool} starts noted since the last call, each through
     * {@link WorkerProtocol#closeRefused}. A close the store or its lock refuses is logged and stays owed, so the
     * next start makes it good and the start that asked keeps its result, as for the tasks of a hold; a fault the
     * contract of {@link WorkerProtocol#closeRefused} does not name is passed on and leaves the task owed too. A task
     * stays noted until its close succeeded, and the close asks for the note inside its queue transaction. A start for
     * the task takes the note away before it spawns its worker, so a close that asks from then on closes nothing, and
     * one that fails restores nothing; a start that brings no worker puts the note back. Once a close was answered
     * that the task is owed, a start for the task is declined ({@link WorkerStartRefusal#TASK_CLOSING}) until the close
     * has failed. A task another start is closing at this moment is left to it.
     */
    private void closeRefused() {
        for (var refused : List.copyOf(refusedTasks.keySet())) {
            if (closingRefused.add(refused)) {
                try {
                    if (refusedTasks.containsKey(refused) && closed(refused)) {
                        refusedTasks.remove(refused);
                    }
                } finally {
                    // a close that did not succeed leaves the task owed, and a start may take it back again
                    refusedTasks.replace(refused, CloseState.CLOSING, CloseState.OWED);
                    closingRefused.remove(refused);
                }
            }
        }
    }

    /**
     * @return whether the task was closed; a close the store or its lock refused is logged and answers no, as does
     *         one a start of the task put off, so a note that start put back is not dropped with it
     */
    private boolean closed(RefusedTask refused) {
        var putOff = new AtomicBoolean();
        try {
            environment.protocol().closeRefused(refused.queueTaskId(), refused.role(), refused.harness(), () -> {
                var owed = refusedTasks.replace(refused, CloseState.OWED, CloseState.CLOSING)
                        || refusedTasks.get(refused) == CloseState.CLOSING;
                putOff.set(!owed);
                return owed;
            });
            return !putOff.get();
        } catch (StoreRefusal | UncheckedIOException | InternalFaultException | IllegalStateException failure) {
            LOGGER.warn(failure, WARN.WORKER_REFUSED_TASK_NOT_CLOSED, refused.queueTaskId(), refused.role(),
                    refused.harness(), failure.getMessage());
            return false;
        }
    }

    /** The task of a refused {@code zero_tool} start that is still to be ended. */
    private record RefusedTask(String queueTaskId, String role, String harness) {
    }

    /** How far the close of a refused start's task is. */
    private enum CloseState {
        /** Still to be made; a start for the task takes the note back. */
        OWED,

        /** The close was answered that the task is owed and ends it in its queue transaction. */
        CLOSING
    }

    /**
     * Takes the owed closes of a task back before a worker is started for it.
     *
     * @param takenBack receives the notes taken back, for a start that brings no worker to restore
     * @return whether no close is ending the task; a close that ended it before leaves no note, and the caller of the
     *         start finds the task closed when it takes it out of the queue
     */
    private boolean takeBack(@Nullable String queueTaskId, List<RefusedTask> takenBack) {
        for (var refused : List.copyOf(refusedTasks.keySet())) {
            if (refused.queueTaskId().equals(queueTaskId)) {
                if (!refusedTasks.remove(refused, CloseState.OWED)) {
                    return false;
                }
                takenBack.add(refused);
            }
        }
        return true;
    }

    /** Starts the requests under the start lock and settles the probe the guard admitted to them. */
    private List<StartOutcome> startLocked(EffectiveRole role, List<WorkerStartRequest> requests,
            Collection<String> endedGenerationIds) {
        synchronized (startLock) {
            var roleName = role.artifact().name();
            var harness = role.harness();
            var outcomes = new ArrayList<StartOutcome>();
            var usageLimit = environment.usageLimitHold();
            var probeAdmitted = false;
            try {
                synchronized (this) {
                    if (!admitting) {
                        return List.of();
                    }
                    if (usageLimit.holds(roleName, harness, role.configurationDigest())) {
                        return declineAll(requests, WorkerStartRefusal.USAGE_LIMIT_HELD);
                    }
                    if (environment.startGuard().holds(roleName, harness)) {
                        return declineAll(requests, WorkerStartRefusal.ROLE_GUARD_HELD);
                    }
                    // from here on this start owns whatever probe the guard admitted: every exit settles it, the
                    // gate's decline included, and an unheld guard has no probe for the settle to release
                    probeAdmitted = true;
                    if (!environment.eligibilityGate().admits(roleName, harness)) {
                        return declineAll(requests, WorkerStartRefusal.HARNESS_INELIGIBLE);
                    }
                }
                for (var request : startable(role, requests, endedGenerationIds)) {
                    // the gate is asked at each start: an acceptance withdrawn mid-batch declines the later requests
                    outcomes.add(startOne(request, !outcomes.isEmpty()));
                    if (usageLimit.holds(roleName, harness, role.configurationDigest())
                            || environment.startGuard().holds(roleName, harness)) {
                        // the guard filled mid-batch, or the one probe of a usage limit is out: the remaining requests
                        // are not attempted and count nothing
                        break;
                    }
                }
                return List.copyOf(outcomes);
            } finally {
                // without effect on a probe whose worker started; the hold keeps every other start back meanwhile
                usageLimit.probeDeclined(roleName, harness, role.configurationDigest());
                if (probeAdmitted) {
                    settleProbeUnlessStarted(role, outcomes);
                }
            }
        }
    }

    /**
     * @param generationId the worker's generation
     * @return the registered generation, or empty when this supervisor started none of that id
     */
    @Override
    public synchronized Optional<WorkerGeneration> generation(String generationId) {
        Objects.requireNonNull(generationId, "generationId");
        return Optional.ofNullable(generations.get(generationId));
    }

    /**
     * Reads one generation without this supervisor's monitor, for an offer: it holds the queue lock, which a start waits
     * for under that monitor when the job runner writes the worker's record (ADR {@code runtime-worker/042}).
     *
     * @param generationId the worker's generation
     * @return whether the generation is registered and not terminal
     */
    boolean liveGeneration(String generationId) {
        var generation = generations.get(generationId);
        return generation != null && !generation.terminal();
    }

    /**
     * Tells a chat's generation without this supervisor's monitor, as {@link #liveGeneration} does. A generation counts
     * from before its spawn on, because its worker can call before the start has registered it.
     *
     * @param generationId the worker's generation
     * @return whether the generation was started for a chat
     */
    boolean chatGeneration(String generationId) {
        return chatGenerations.contains(generationId);
    }

    /** @return the registered generations in start order */
    @Override
    public synchronized List<WorkerGeneration> generations() {
        return List.copyOf(generations.values());
    }

    /**
     * Replaces one registered generation with its successor value, so a lifecycle transition and the terminal state a
     * caller wrote are visible to the next decision.
     *
     * @param generation the generation in its new state
     * @throws NullPointerException if the generation is {@code null}
     */
    public synchronized void replaced(WorkerGeneration generation) {
        Objects.requireNonNull(generation, "generation");
        generations.put(generation.generationId(), generation);
        if (generation.terminal()) {
            var proxy = egressProxies.remove(generation.generationId());
            if (proxy != null) {
                proxy.close();
            }
        }
        notifyAll();
    }

    /** Closes and clears every egress proxy the supervisor still holds, for the drain's close phase. */
    synchronized void closeEgressProxies() {
        for (var proxy : egressProxies.values()) {
            proxy.close();
        }
        egressProxies.clear();
    }

    /**
     * Retires the failed generations of one role on one harness from the registry, so a start-failure guard rebuilt from
     * the registry does not recreate a hold that was cleared. Only the terminal {@link WorkerLifecycle#START_FAILED}
     * generations of that role and harness are removed; every other generation stays.
     *
     * @param role    the role
     * @param harness the harness id of the harness
     * @throws NullPointerException if a value is {@code null}
     */
    public synchronized void forgetStartFailures(String role, String harness) {
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(harness, "harness");
        generations.values().removeIf(generation -> generation.lifecycle() == WorkerLifecycle.START_FAILED
                && generation.role().equals(role) && generation.harness().equals(harness));
    }

    /** Stops admitting starts, as the runtime drain requires; a start after this one starts nothing. */
    public synchronized void stopAdmitting() {
        admitting = false;
    }

    /** Readmits starts after a withdrawn drain: a start after this one starts workers on demand again. */
    public synchronized void readmit() {
        admitting = true;
    }

    /** @return whether this supervisor still admits starts */
    public synchronized boolean admitting() {
        return admitting;
    }

    /** @return whether no generation of this supervisor is running any more */
    public synchronized boolean quiet() {
        return generations.values().stream().noneMatch(generation -> !generation.terminal());
    }

    /**
     * Waits until no generation runs any more, at most until the deadline.
     *
     * @param deadline the end of the drain timeout
     * @return {@code true} when nothing runs any more, {@code false} when the deadline passed first
     * @throws InterruptedException if the wait is interrupted
     */
    public synchronized boolean awaitQuiet(Instant deadline) throws InterruptedException {
        Objects.requireNonNull(deadline, "deadline");
        while (!quiet()) {
            var remaining = Duration.between(environment.clock().instant(), deadline).toMillis();
            if (remaining <= 0) {
                return false;
            }
            wait(remaining);
        }
        return true;
    }

    /** @return the environment this supervisor was built with */
    public SupervisorEnvironment environment() {
        return environment;
    }

    /**
     * Registers the action that takes the observation's baseline when a task is handed to a worker. The
     * {@link SupervisionPass} registers its own begin step, so a write the worker makes before its first output line is
     * observed instead of being folded into the baseline. One action serves the supervisor; a later registration
     * replaces it, and the action must not throw at the calls' transport.
     *
     * @param action the action, called with the generation that was handed a task
     */
    void onTaskOffered(Consumer<WorkerGeneration> action) {
        observationBegin.set(Objects.requireNonNull(action, "action"));
    }

    /**
     * Tells the registered action that the generation was handed a task.
     *
     * @param generation the generation that now leases the task
     */
    void taskOffered(WorkerGeneration generation) {
        observationBegin.get().accept(generation);
    }

    /**
     * Settles the probe the start-failure guard admitted to this start when no worker of it started: the start
     * returned only declines — the eligibility gate's decline included — or it threw. Neither settles the probe through
     * a first call or a counted failure, so the consumed probe is released and its backoff restarted, instead of the
     * guard holding with no future probe. A probe worker that did start keeps the probe in flight and settles it
     * through its own first call or its own failure.
     *
     * @param role     the role whose start the guard admitted
     * @param outcomes the outcomes attempted before the start returned or threw, in request order
     */
    private void settleProbeUnlessStarted(EffectiveRole role, List<StartOutcome> outcomes) {
        if (outcomes.stream().noneMatch(StartOutcome.Started.class::isInstance)) {
            environment.startGuard().probeDeclined(role.artifact().name(), role.harness());
        }
    }

    /**
     * What declines a request before it claims a slot, verifies, composes or counts. The caller holds this supervisor's
     * monitor.
     *
     * @param role    the role of the request
     * @param askGate whether the eligibility gate is asked again
     * @return {@code STOPPED_ADMITTING} when the drain began before this request of the batch, else
     *         {@code HARNESS_INELIGIBLE} when the gate is asked and no longer admits the harness, else empty
     */
    private Optional<WorkerStartRefusal> refusalBeforeClaim(EffectiveRole role, boolean askGate) {
        if (!admitting) {
            return Optional.of(WorkerStartRefusal.STOPPED_ADMITTING);
        }
        if (askGate && !environment.eligibilityGate().admits(role.artifact().name(), role.harness())) {
            return Optional.of(WorkerStartRefusal.HARNESS_INELIGIBLE);
        }
        return Optional.empty();
    }

    /**
     * Asks again, under the registry monitor, what can have changed while a start waited for its harness's turn. The
     * worker it waited for can have ended, and the turn is handed on only once a hold that end began is in force.
     *
     * @param role the role of the start
     * @return why the start brings no worker any more; empty when it goes on
     */
    private Optional<WorkerStartRefusal> refusalAfterTheWait(EffectiveRole role) {
        var roleName = role.artifact().name();
        if (!admitting) {
            return Optional.of(WorkerStartRefusal.STOPPED_ADMITTING);
        }
        if (environment.usageLimitHold().heldMeanwhile(roleName, role.harness(), role.configurationDigest())) {
            return Optional.of(WorkerStartRefusal.USAGE_LIMIT_HELD);
        }
        if (environment.startGuard().heldMeanwhile(roleName, role.harness())) {
            return Optional.of(WorkerStartRefusal.ROLE_GUARD_HELD);
        }
        return Optional.empty();
    }

    /**
     * Starts one request of an admitted batch: claims the model slot, verifies and composes outside the registry
     * monitor, waits for the harness's turn, asks again whether the role may start, then spawns and registers.
     * <p>
     * `register()` must not throw in a working environment: it reads the environment's clock for the start instant and
     * the values the start already holds (the launch, the request, the job id and the lease), so a clock failure is the
     * only runtime failure it can raise. A throw after the spawn leaves the started worker running with its model slot
     * not released and registers no generation for it; the batch's settling {@code finally} records no {@code Started}
     * outcome and therefore declines the probe the running worker owns. The harness's spacing turn stays with that live
     * worker: nothing observes an unregistered generation's first call or end, so the next start's bound releases it,
     * never this failure — the next start of the harness is not unspaced beside a worker the registry cannot name.
     * <p>
     * The lease handoff before the spacing wait cannot leak the lease on an exception: {@link HarnessStartSpacing#awaitTurn}
     * declares only the checked {@link InterruptedException}, which {@link #awaitTurn} consumes and restores the flag
     * for, and the spacing's monitor is released while it waits. The second block's {@code try} therefore starts with
     * the lease accounted for.
     *
     * @param request one admitted start request
     * @param askGate whether the eligibility gate is asked again, as for every request after the first of a batch; it
     *                is asked behind the drain check, so a drain keeps its own refusal
     * @return the started generation, or the refusal that declined it
     */
    private StartOutcome startOne(WorkerStartRequest request, boolean askGate) {
        var role = request.role();
        var harness = role.harness();
        var generationId = JobId.random(JobId.Kind.LLM).value();
        var block = HeadlessBlock.of(environment.profile());
        ModelSlots.Lease lease;
        WorkerLaunch launch;
        Map<String, Path> hostTools;
        synchronized (this) {
            var refusal = refusalBeforeClaim(role, askGate);
            if (refusal.isPresent()) {
                return new StartOutcome.Declined(refusal.get(), null);
            }
            var slots = request.chat() == null ? environment.slots() : chatSlots;
            var slot = slots.claim(generationId, role.artifact().name());
            if (slot.isEmpty()) {
                slots.withdraw(generationId);
                return new StartOutcome.Declined(WorkerStartRefusal.NO_MODEL_SLOT, null);
            }
            lease = slot.get();
            var handedOn = false;
            try {
                var verification = environment.harnessVerifier().verify(harness, block);
                if (verification instanceof HarnessVerification.Refused refused) {
                    handedOn = true;
                    return declineRefused(request, generationId, refused, lease);
                }
                var enrolment = ((HarnessVerification.Accepted) verification).enrolment();
                hostTools = MachineHostTools.read(environment.base());
                var writable = helperWritable(role, block, enrolment, generationId, request, hostTools);
                if (writable.isPresent()) {
                    handedOn = true;
                    return declineRefused(request, generationId,
                            new HarnessVerification.Refused(LaunchRefusal.HELPER_WRITABLE,
                                    "the program '%s' lies in the composed write set".formatted(writable.get())), lease);
                }
                try {
                    launch = environment.composer()
                            .compose(launchRequest(role, request, block, enrolment, generationId, hostTools));
                } catch (LaunchComposer.CompositionException failure) {
                    handedOn = true;
                    return declineRefused(request, generationId,
                            new HarnessVerification.Refused(failure.refusal(), failure.getMessage()), lease);
                }
                handedOn = true;
            } finally {
                if (!handedOn) {
                    // the verification or the composition raised: no launch holds the lease, so it is released
                    environment.slots().release(lease);
                }
            }
        }
        awaitTurn(harness, generationId);
        synchronized (this) {
            var started = false;
            var spawned = false;
            var takenBack = new ArrayList<RefusedTask>();
            @Nullable WorkerEgressProxy proxy = null;
            try {
                var refusal = refusalAfterTheWait(role);
                if (refusal.isPresent()) {
                    // nothing is started or registered
                    removeLaunchFiles(generationId);
                    environment.slots().release(lease);
                    return new StartOutcome.Declined(refusal.get(), null);
                }
                try {
                    proxy = startEgressProxy(block, generationId);
                } catch (IllegalStateException failure) {
                    removeLaunchFiles(generationId);
                    environment.slots().release(lease);
                    throw failure;
                }
                if (request.chat() != null) {
                    chatGenerations.add(generationId);
                }
                // a close still owed from an earlier refusal would end the task under the worker started for it now
                if (!takeBack(request.queueTaskId(), takenBack)) {
                    removeLaunchFiles(generationId);
                    environment.slots().release(lease);
                    return new StartOutcome.Declined(WorkerStartRefusal.TASK_CLOSING, null);
                }
                var result = startWorker(role, block, launch, hostTools, lease, request, proxy);
                if (!(result instanceof Launched.Started(JobId job))) {
                    // most refusals leave no record, and without one the sweep does not find the files
                    removeLaunchFiles(generationId);
                    environment.slots().release(lease);
                    return declined(request, result);
                }
                spawned = true;
                var generation = register(role, request, launch, job, lease);
                if (proxy != null) {
                    egressProxies.put(generationId, proxy);
                }
                started = true;
                LOGGER.info(INFO.WORKER_GENERATION_STARTED, generation.generationId(), generation.role(),
                        generation.harness());
                return new StartOutcome.Started(generation);
            } finally {
                if (!started) {
                    undo(harness, generationId, proxy, takenBack, spawned);
                }
            }
        }
    }

    /**
     * Removes what was composed for a launch no worker was started for. Most have no job record, so no sweep finds them,
     * and the next try composes another one. What cannot be removed is no reason to fail the start.
     */
    private void removeLaunchFiles(String generationId) {
        try {
            JobPrivateDirectories.remove(environment.base(), new JobId(generationId));
        } catch (UncheckedIOException failure) {
            LOGGER.debug(failure, "The files of the launch %s stay", generationId);
        }
    }

    /**
     * Gives back what a start that registered no generation had taken: the proxy always, and the owed closes, the chat
     * mark and the harness's turn only where no worker was spawned that holds them.
     */
    private void undo(String harness, String generationId, @Nullable WorkerEgressProxy proxy,
            List<RefusedTask> takenBack, boolean spawned) {
        if (proxy != null) {
            proxy.close();
        }
        if (spawned) {
            return;
        }
        takenBack.forEach(refused -> refusedTasks.putIfAbsent(refused, CloseState.OWED));
        chatGenerations.remove(generationId);
        environment.spacing().ended(harness, generationId);
    }

    /**
     * Records a launch the runtime refused before its spawn, releases its model slot and, where the specification
     * counts the refusal, counts it into the role's start-failure guard. The refusal is recorded and the slot released
     * FIRST, so a guard whose count throws, as the audit sink can, neither loses the
     * refusal nor leaks the slot; the count's bounded, redacted report travels on the declined outcome, which is where
     * the assembly's clients read the operator-facing text. A refusal write that throws is the runner's own failure:
     * the slot is still released, and the refusal record and its count are lost with that failure, which is stated here
     * and not closed, because only the runner can record a refusal it could not write.
     *
     * @param request      the start whose launch was refused
     * @param generationId the refused launch's generation
     * @param refused      the refusal of the launch
     * @param lease        the model slot the refused launch held
     * @return the declined outcome, carrying the report when the refusal was counted
     */
    private StartOutcome declineRefused(WorkerStartRequest request, String generationId,
            HarnessVerification.Refused refused, ModelSlots.Lease lease) {
        try {
            refuse(request.role(), generationId, refused);
        } finally {
            environment.slots().release(lease);
        }
        var report = countsAsStartFailure(refused.reason()) ? startFailed(request, refused.detail()) : null;
        return new StartOutcome.Declined(WorkerStartRefusal.LAUNCH_REFUSED, report);
    }

    /**
     * @param result what the runner made of a launch it did not start
     * @return the declined outcome: a start that is put off is asked for again and counts for nothing, a refused one
     *         counts into the start-failure guard
     */
    private StartOutcome declined(WorkerStartRequest request, Launched result) {
        return switch (result) {
            case Launched.PutOff(WorkerStartRefusal refusal) -> new StartOutcome.Declined(refusal, null);
            case Launched.Refused(String detail) -> new StartOutcome.Declined(WorkerStartRefusal.LAUNCH_REFUSED,
                    startFailed(request, detail));
            case Launched.Started(JobId job) -> throw new IllegalStateException("The worker runs as job " + job);
        };
    }

    /**
     * Counts a refused start into the role's start-failure guard. A {@code zero_tool} worker makes no call that could
     * clear the guard again, so its refusal is reported with its cause and never counted (Model Work § Start-Failure
     * Guard). Nobody else would end the task such a start was for, so it is noted here and ended once the start
     * holds no monitor ({@link #closeRefused()}); no other task of the role is touched.
     */
    private StartFailureReport startFailed(WorkerStartRequest request, String detail) {
        var role = request.role();
        var name = role.artifact().name();
        if (!role.zeroTool()) {
            return environment.startGuard().startFailed(name, role.harness(), detail);
        }
        if (request.queueTaskId() != null) {
            refusedTasks.putIfAbsent(new RefusedTask(request.queueTaskId(), name, role.harness()), CloseState.OWED);
        }
        return StartFailureReport.of(name, role.harness(), detail);
    }

    /**
     * Waits for the harness's start spacing outside the registry monitor: the workers of one harness start one after
     * another on the machine, so a start waits until the previous worker of that harness made its first call or ended,
     * at most the spacing's bound. The start lock is held and no worker call takes it, so the pending worker's first
     * call reaches the release. The spacing only ever delays a start and never refuses one, so an interrupted wait
     * proceeds at once with the thread's flag restored; the started worker then owns no turn, and the next start of the
     * harness is not spaced behind it (ADR {@code runtime-worker/024}).
     */
    private void awaitTurn(String harness, String generationId) {
        try {
            environment.spacing().awaitTurn(harness, generationId);
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Starts the composed worker and answers the runner's result. A runner that throws has already settled or left no
     * job, so the slot is released and the failure passes on; a runner that refuses releases nothing here — the caller
     * releases the slot and the spacing turn, because no worker of the start is left. A started worker keeps the slot
     * for the generation. The release runs in a {@code finally} guarded by whether the start returned, so no failure of
     * the start needs to be caught, but two: secret files that cannot be listed and a working tree that could not be
     * set up are refusals of this start, which the guard counts with their cause. Passed on, either would leave a role
     * whose start always fails waiting without an end.
     * <p>
     * The start carries the launch's role class and, for a start in a plan worktree, the launch's working directory as
     * the plan worktree, so the worker's write set follows its role class.
     */
    private Launched startWorker(EffectiveRole role, HeadlessBlock block, WorkerLaunch launch,
            Map<String, Path> hostTools, ModelSlots.Lease lease, WorkerStartRequest request,
            @Nullable WorkerEgressProxy egressProxy) {
        var returned = false;
        try {
            var readable = new ArrayList<>(block.readablePaths(environment.home()));
            for (var helper : block.helpers()) {
                if (helper.variable() != null && helper.hostTool() != null) {
                    var tool = hostTools.get(helper.hostTool());
                    if (tool != null) {
                        readable.add(tool.toAbsolutePath().normalize());
                    }
                }
            }
            var result = environment.starter().startWorker(WorkerStart.builder()
                    .launch(launch)
                    .enrolment(environment.enrolment())
                    .scope(new JobRecord.Scope(JobRecord.Scope.Type.PROJECT, null))
                    .budgetKey(budgetKey(role))
                    .budgetSeconds(role.artifact().budgetFloorSeconds())
                    .budgetDerivation(floorDerivation())
                    .writablePaths(block.writablePaths(environment.home()))
                    .readablePaths(readable)
                    .egressProxy(egressProxy == null ? null : egressProxy.proxyUrl())
                    .roleClass(launch.roleClass())
                    .planWorktree(request.workdirKind() == LaunchRequest.WorkdirKind.PLAN_WORKTREE
                            ? launch.workingDirectory()
                            : null)
                    .build());
            returned = true;
            return switch (result) {
                case JobRunner.StartResult.Started(JobId jobId) -> new Launched.Started(jobId);
                case JobRunner.StartResult.Refused(String reason)
                when JobRefusal.Reason.TREE_OCCUPIED.code().equals(reason) ->
                    new Launched.PutOff(WorkerStartRefusal.TREE_OCCUPIED);
                case JobRunner.StartResult.Refused(String reason)
                when SubprocessJobRunner.DISK_SHORT.equals(reason) ->
                    new Launched.PutOff(WorkerStartRefusal.DISK_SHORT);
                case JobRunner.StartResult.Refused(String reason)
                when SubprocessJobRunner.TREE_PREPARING.equals(reason) ->
                    new Launched.PutOff(WorkerStartRefusal.TREE_PREPARING);
                case JobRunner.StartResult.Refused(String reason) -> new Launched.Refused(reason);
            };
        } catch (WithheldFilesUnlistedException | TreeNotSetUpException failure) {
            returned = true;
            return new Launched.Refused(failure.getMessage());
        } finally {
            if (!returned) {
                environment.slots().release(lease);
            }
        }
    }

    /** What the runner made of a composed launch: its job, or why none runs, as the guard reports it. */
    private sealed interface Launched {

        record Started(JobId jobId) implements Launched {
        }

        record Refused(String detail) implements Launched {
        }

        record PutOff(WorkerStartRefusal refusal) implements Launched {
        }
    }

    private @Nullable WorkerEgressProxy startEgressProxy(HeadlessBlock block, String generationId) {
        if (block.endpoints().isEmpty()) {
            return null;
        }
        var activity = new WorkerEgressActivity(generationId, environment.egressActivity());
        try {
            return WorkerEgressProxy.start(generationId, block.endpoints(), activity, environment.audit());
        } catch (IOException failure) {
            throw new IllegalStateException("The worker egress proxy cannot be started", failure);
        }
    }

    /**
     * Registers the started generation and logs it. In a working environment the method must not throw (see
     * {@link #startOne(WorkerStartRequest, boolean)}): it reads the clock for the start instant and puts the generation built
     * from the launch, the request and the job id the start already holds into the registry.
     *
     * @param role    the role the generation belongs to
     * @param request the request the generation was started for
     * @param launch  the composed launch
     * @param jobId   the started job's id
     * @param lease   the model slot the generation holds
     * @return the registered generation
     */
    private WorkerGeneration register(EffectiveRole role, WorkerStartRequest request, WorkerLaunch launch, JobId jobId,
            ModelSlots.Lease lease) {
        var generation = WorkerGeneration.builder()
                .generationId(launch.generationId())
                .role(role.artifact().name())
                .harness(role.harness())
                .model(launch.model())
                .form(request.form())
                .workdirKind(request.workdirKind())
                .planId(request.planId())
                .workdir(launch.workingDirectory())
                .configurationDigest(role.configurationDigest())
                .startedAt(environment.clock().instant())
                .jobId(jobId)
                .slot(lease)
                .lifecycle(WorkerLifecycle.STARTING)
                .leasedTask(null)
                .servedTasks(List.of())
                .idleWakeups(0L)
                .contextTokens(WorkerState.ContextTokens.NOT_MEASURED)
                .worktreeMark(null)
                .chat(request.chat() == null ? null : request.chat().chat().chatId())
                .build();
        generations.put(generation.generationId(), generation);
        // under this monitor, which the worker's first call waits for: the probe is known before that call can end it
        environment.usageLimitHold().started(generation);
        return generation;
    }

    /**
     * Counts a launch the runtime refused before its spawn into the role's start-failure guard where the specification
     * counts it: the four enrolment-store refusals the Store Schemas part names — {@code harness_store_unreadable},
     * {@code harness_tampered}, {@code harness_version_unsupported} and {@code harness_not_enrolled} — a launch the
     * composer cannot compose, and a start the runner refuses. The update evidence is the one refusal the specification
     * does not count: its act is the verification of the executable, not a new enrolment of a broken store, so it stays
     * a decision about that one start. A refusal the supervisor declines before any launch is no launch refusal at all.
     *
     * @param reason the refusal reason of the launch
     * @return whether the refusal counts as one start failure of the role on the harness
     */
    private static boolean countsAsStartFailure(LaunchRefusal reason) {
        return reason != LaunchRefusal.HARNESS_UPDATE_UNVERIFIED;
    }

    private void refuse(EffectiveRole role, String generationId, HarnessVerification.Refused refused) {
        environment.starter().refuseWorker(WorkerStart.Refusal.builder()
                .generationId(generationId)
                .role(role)
                .enrolment(environment.enrolment())
                .scope(new JobRecord.Scope(JobRecord.Scope.Type.PROJECT, null))
                .budgetKey(budgetKey(role))
                .budgetSeconds(role.artifact().budgetFloorSeconds())
                .budgetDerivation(floorDerivation())
                .workerBlock(CanonicalJson.write(LaunchComposer.refusalBlock(role, generationId,
                        environment.clock().instant(), profileSource(environment.profile().kind()),
                        HeadlessBlock.of(environment.profile()).endpoints())))
                .reason(refused.reason())
                .detail(refused.detail())
                .build());
    }

    private static String profileSource(ProfileSetKind kind) {
        return switch (kind) {
            case SHIPPED -> "release";
            case MACHINE -> "machine";
            case PROJECT -> "project";
        };
    }

    private LaunchRequest launchRequest(EffectiveRole role, WorkerStartRequest request, HeadlessBlock block,
            HarnessEnrolment enrolment, String generationId, Map<String, Path> hostTools) {
        return LaunchRequest.builder()
                .role(role)
                .block(block)
                .profileSource(profileSource(environment.profile().kind()))
                .enrolment(enrolment)
                .generationId(generationId)
                .runtimeHome(environment.runtimeHome())
                .jobPrivateDirectory(environment.base().resolve(RUN).resolve(JOBS).resolve(generationId))
                .workdirKind(request.workdirKind())
                .planId(request.planId())
                .workdir(request.workdir())
                .relaySocket(environment.relaySocket())
                .shimParagraph(environment.shimParagraph())
                .skills(environment.skills())
                .fresh(request.form() == RoleForm.FRESH)
                .chat(request.chat())
                .writesFreeText(request.writesFreeText())
                .stateSkills(request.stateSkills())
                .domainSkills(request.domainSkills())
                .envelope(request.envelope())
                .inBandBoundChars(NO_IN_BAND_BOUND)
                .zeroToolPrompt(request.zeroToolPrompt())
                .resumeSessionId(request.resumeSessionId())
                .clock(environment.clock())
                .hostTools(hostTools)
                .build();
    }

    /**
     * @return the path of the harness executable (links resolved), of a declared helper or of the enrolled host tool a
     *         helper selects that lies in the write set a launcher using the standard composer would receive for this
     *         start; empty when none does
     */
    private Optional<Path> helperWritable(EffectiveRole role, HeadlessBlock block, HarnessEnrolment enrolment,
            String generationId, WorkerStartRequest request, Map<String, Path> hostTools) {
        var jobId = JobId.parse(generationId);
        if (jobId.isEmpty()) {
            return Optional.empty();
        }
        var planWorktree = planWorktree(request);
        var roleClass = LaunchComposer.effectiveRoleClass(role, request.chat() != null);
        var write = composedWorkerWriteSet(jobId.get(), block, roleClass, planWorktree);
        var executable = JobConfinementComposer.resolvedThroughExistingAncestor(enrolment.executablePath());
        if (inside(executable, write)) {
            return Optional.of(executable);
        }
        var helper = helperPathWritable(block, write);
        return helper.isPresent() ? helper : hostToolWritable(block, hostTools, write);
    }

    private @Nullable Path planWorktree(WorkerStartRequest request) {
        var planWorktree = request.workdirKind() == LaunchRequest.WorkdirKind.PLAN_WORKTREE ? request.workdir() : null;
        if (planWorktree == null) {
            return null;
        }
        var root = Path.of(environment.enrolment().projectRoot()).toAbsolutePath().normalize();
        var worktree = planWorktree.toAbsolutePath().normalize();
        return worktree.startsWith(root) && !worktree.equals(root) ? worktree : null;
    }

    private List<Path> composedWorkerWriteSet(JobId jobId, HeadlessBlock block, RoleClass roleClass,
            @Nullable Path planWorktree) {
        return JobConfinementComposer.standard(environment.base()).workerWriteSet(environment.enrolment(), jobId,
                block.writablePaths(environment.home()), roleClass, planWorktree, environment.home()).stream()
                .map(JobConfinementComposer::resolvedThroughExistingAncestor).toList();
    }

    private Optional<Path> helperPathWritable(HeadlessBlock block, List<Path> write) {
        for (var helper : block.helperPaths(environment.home())) {
            var resolvedHelper = JobConfinementComposer.resolvedThroughExistingAncestor(helper);
            if (inside(resolvedHelper, write)) {
                return Optional.of(helper);
            }
        }
        return Optional.empty();
    }

    private static Optional<Path> hostToolWritable(HeadlessBlock block, Map<String, Path> hostTools,
            List<Path> write) {
        for (var helper : block.helpers()) {
            if (helper.variable() != null && helper.hostTool() != null) {
                var tool = hostTools.get(helper.hostTool());
                if (tool != null && inside(JobConfinementComposer.resolvedThroughExistingAncestor(tool), write)) {
                    return Optional.of(tool);
                }
            }
        }
        return Optional.empty();
    }

    private static boolean inside(Path path, List<Path> write) {
        return write.stream().anyMatch(entry -> path.equals(entry) || path.startsWith(entry));
    }

    /**
     * @return the requests the role's form and count admit, in request order: one per queued task for a fresh role, one
     *         per working directory for a warm role. A generation the caller already asked to end holds no place.
     */
    private synchronized List<WorkerStartRequest> admitted(EffectiveRole role, List<WorkerStartRequest> requests,
            Collection<String> endedGenerationIds) {
        var limit = role.artifact().count();
        var existing = existing(role, endedGenerationIds);
        var room = Math.max(0, limit - existing.size());
        if (room == 0) {
            return List.of();
        }
        if (role.form() == RoleForm.FRESH) {
            return List.copyOf(requests.subList(0, Math.min(room, requests.size())));
        }
        var served = workingDirectories(existing);
        var admitted = new ArrayList<WorkerStartRequest>();
        for (var request : requests) {
            if (admitted.size() == room) {
                break;
            }
            if (served.add(workingDirectory(request))) {
                admitted.add(request);
            }
        }
        return List.copyOf(admitted);
    }

    /**
     * @return the requests of the batch that are started, in the order of the batch: a chat's worker is one of its
     *         chat and not one of the role's count, so every chat request is started (its binding asks for one per
     *         chat); every other request passes the role's admission
     */
    private List<WorkerStartRequest> startable(EffectiveRole role, List<WorkerStartRequest> requests,
            Collection<String> endedGenerationIds) {
        var others = requests.stream().filter(request -> request.chat() == null).toList();
        if (others.size() == requests.size()) {
            return admitted(role, others, endedGenerationIds);
        }
        // the admitted requests are a subsequence of the others: each is taken once, at its place in the batch, so
        // a request the batch holds twice is not started for both places when one was admitted
        var admittedOthers = new ArrayDeque<>(others.isEmpty() ? List.<WorkerStartRequest>of()
                : admitted(role, others, endedGenerationIds));
        var started = new ArrayList<WorkerStartRequest>();
        for (var request : requests) {
            if (request.chat() != null) {
                started.add(request);
            } else if (admittedOthers.peekFirst() == request) {
                started.add(admittedOthers.pollFirst());
            }
        }
        return started;
    }

    /**
     * @param endedGenerationIds the generations the caller already asked to end
     * @return the generations of the role's form that have not reached a terminal lifecycle state and that the caller did
     *         not ask to end
     */
    private List<WorkerGeneration> existing(EffectiveRole role, Collection<String> endedGenerationIds) {
        return generations.values().stream()
                .filter(generation -> generation.role().equals(role.artifact().name()))
                .filter(generation -> generation.form() == role.form())
                .filter(generation -> generation.chat() == null)
                .filter(generation -> !generation.lifecycle().terminal())
                .filter(generation -> !endedGenerationIds.contains(generation.generationId()))
                .toList();
    }

    private static Set<WorkingDirectory> workingDirectories(List<WorkerGeneration> generations) {
        var directories = new LinkedHashSet<WorkingDirectory>();
        for (var generation : generations) {
            directories.add(new WorkingDirectory(generation.workdirKind(), generation.planId(), generation.workdir()));
        }
        return directories;
    }

    private static WorkingDirectory workingDirectory(WorkerStartRequest request) {
        return new WorkingDirectory(request.workdirKind(), request.planId(), request.workdir());
    }

    private static List<StartOutcome> declineAll(List<WorkerStartRequest> requests, WorkerStartRefusal reason) {
        return Collections.nCopies(requests.size(), new StartOutcome.Declined(reason, null));
    }

    private static void requireSameRole(EffectiveRole expected, EffectiveRole actual) {
        if (!expected.artifact().name().equals(actual.artifact().name())) {
            throw new IllegalArgumentException("One start asks for one role, not '%s' and '%s'"
                    .formatted(expected.artifact().name(), actual.artifact().name()));
        }
        if (!expected.configurationDigest().equals(actual.configurationDigest())) {
            throw new IllegalArgumentException("One start asks for one configuration of the role '%s', not for two"
                    .formatted(expected.artifact().name()));
        }
    }

    private static String budgetKey(EffectiveRole role) {
        return BUDGET_KEY_PREFIX + role.artifact().name();
    }

    private static JobRecord.BudgetDerivation floorDerivation() {
        return new JobRecord.BudgetDerivation(JobRecord.BudgetDerivation.Kind.FLOOR_DEFAULT, null);
    }

    /**
     * The working directory a warm worker serves: its kind, the plan of a plan worktree and the path itself.
     *
     * @param kind   the kind of the location
     * @param planId the plan of a plan worktree; {@code null} otherwise
     * @param path   the working directory
     */
    private record WorkingDirectory(LaunchRequest.WorkdirKind kind, @Nullable String planId, Path path) {
    }
}
