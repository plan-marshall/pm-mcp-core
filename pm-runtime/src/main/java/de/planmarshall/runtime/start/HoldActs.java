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

import de.cuioss.tools.logging.CuiLogger;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.SortedMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.spi.ScopeEnd;
import de.planmarshall.core.spi.ScopeStepNow;
import de.planmarshall.core.store.AuditRecord;
import de.planmarshall.core.store.IntegrityBreachRaise;
import de.planmarshall.core.store.IntegrityKind;
import de.planmarshall.core.store.JournalRecovery;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.MetricsStore;
import de.planmarshall.core.store.PlanOutcome;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.ScopeIntegrity;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.StoreDigest;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.TransactionId;
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.core.store.WaitRow;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;

/**
 * The acts a hold offers (State Catalogue § Holds and Their Acts; PM-WF-23): each act is validated like every
 * operator act, audited with its channel and device, and answered with the hold as it stands then — {@code released},
 * or still held with its cause. An act on a scope whose hold is no longer the hold presented is answered
 * {@code released} and never run.
 * <p>
 * The acts of {@code stalled} run through the step port and the worker end port; the assembly adapts the engine's
 * step and the supervisor's end path to them. An integrity hold is derived here from the scope's stored condition;
 * every other kind is read through {@link CurrentHold}, which the assembly supplies from the detectors and stores
 * that derive those holds.
 *
 * @since 0.1
 */
public final class HoldActs {

    private static final CuiLogger LOGGER = new CuiLogger(HoldActs.class);

    /** The act name that steps a stalled scope at once. */
    public static final String RETRY_NOW = "retry_now";
    /** The act name that ends the worker of a stalled task. */
    public static final String RECYCLE_WORKER = "recycle_worker";
    /** The act name that accepts an edited store or enrolment file as it is. */
    public static final String ACCEPT_EDIT = "accept-edit";
    /** The act name that takes changed git metadata as the project's baseline. */
    public static final String REBASELINE = "rebaseline";
    /** The act name that ends the held scope. */
    public static final String CANCEL = "cancel";

    private static final String CAUSE_ARG = "cause";
    private static final String ACT_ARG = "act";
    private static final String SCOPE_ID_ARG = "scope_id";
    private static final String STATE_ARG = "state";
    private static final String HOLD_ARG = "hold";
    private static final String INTEGRITY_BREACH = "integrity_breach";
    private static final String GIT_METADATA_CHANGED = IntegrityKind.GIT_METADATA_CHANGED.wireName();
    private static final String REBASELINE_STALE = "rebaseline_stale";
    private static final String ACT_NOT_OFFERED = "act_not_offered";
    private static final String THE_PART = "the part '";
    private static final String STORE_UNREADABLE = "store_unreadable";
    private static final String DIFFERS_FROM_SHOWN = "' differs from what was shown";

    /**
     * The holds the act surface does not derive itself, read fresh for the stale check and for the answer: the
     * stalled detector's hold, a condition hold, a held item and a failed landing, derived by their owners.
     */
    @FunctionalInterface
    public interface CurrentHold {

        /**
         * @param scopeType the type of the scope
         * @param scopeId   the id of the plan or epic
         * @return the hold that stands now; empty where the scope carries no such hold
         */
        Optional<Hold> currentHold(AuditRecord.Scope scopeType, String scopeId);
    }

    /**
     * The end of the worker of a stalled task (PLAN-CL-17 D2): ends the generation through the supervisor's end
     * path at the operator's cause, so its task is offered again within its re-offer budget. The assembly adapts
     * the supervisor and its recycling to this port.
     */
    @FunctionalInterface
    public interface StalledWorkerEnd {

        /**
         * @param generationId the worker generation of the stalled task
         * @return whether the worker was ended within the re-offer budget; {@code false} where the budget refuses
         */
        boolean endStalledWorker(String generationId);
    }

    /**
     * The re-baseline of an enrolment file the operator accepted (PLAN-CL-17 D3), through
     * {@code Enrolments.rebaseline} in the assembly's wiring.
     */
    @FunctionalInterface
    public interface EnrolmentRebaseline {

        /** Re-baselines the project's enrolment file as it is. */
        void rebaseline();
    }

    /**
     * The git-metadata baseline of the project (PLAN-CL-17 D3): the current digests the {@code rebaseline} act
     * shows and checks, and the baseline it moves.
     */
    public interface GitBaseline {

        /** @return whether the stored baseline is withheld (the tree was unreadable when it was taken) */
        boolean withheld();

        /** @return the digest the baseline records for every part of the project's git metadata, by part name */
        SortedMap<String, String> baselineDigests();

        /** @return the current digest of every part of the project's git metadata, by part name */
        SortedMap<String, String> currentDigests();

        /**
         * Takes the git metadata as it is as the project's baseline only when its live digests still equal
         * {@code shown}, compared under the baseline's own lock; when they differ, nothing is written and
         * {@code false} is answered.
         *
         * @param shown the very digests the operator was shown and confirmed
         * @return {@code true} if the baseline was written, {@code false} if the metadata changed since shown
         */
        boolean rebaseline(SortedMap<String, String> shown);
    }

    /**
     * One act taken on a hold.
     *
     * @param hold      the hold the operator acts on, as presented
     * @param act       the act, by its wire name
     * @param channel   the client of the act
     * @param deviceId  the paired device of a {@code web} act; {@code null} on the {@code cli} channel
     * @param reason    the operator's reason of the act; never blank
     * @param confirmed whether the operator confirmed an act that cannot be undone, where the act asks it
     * @param arguments the arguments of the act, by name
     * @param at        the instant of the act
     * @since 0.1
     */
    @Builder
    public record ActRequest(Hold hold, String act, ScopeEnd.Channel channel, @Nullable String deviceId,
    String reason, boolean confirmed, Map<String, String> arguments, Instant at) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public ActRequest {
            Objects.requireNonNull(hold, "hold");
            Objects.requireNonNull(act, ACT_ARG);
            Objects.requireNonNull(channel, "channel");
            Objects.requireNonNull(reason, "reason");
            arguments = arguments == null ? Map.of() : Map.copyOf(arguments);
            Objects.requireNonNull(at, "at");
        }
    }

    /**
     * What an act answered: the hold released, still held with its cause, or the act refused.
     *
     * @since 0.1
     */
    public sealed interface Outcome permits Outcome.Released, Outcome.StillHeld, Outcome.Refused {

        /** The hold no longer stands. */
        record Released() implements Outcome {
        }

        /**
         * The hold stands as it stood after the act.
         *
         * @param hold  the hold as it stands now
         * @param cause the cause it still carries
         * @since 0.1
         */
        record StillHeld(Hold hold, Hold.Cause cause) implements Outcome {

            /** @throws NullPointerException if a component is {@code null} */
            public StillHeld {
                Objects.requireNonNull(hold, HOLD_ARG);
                Objects.requireNonNull(cause, CAUSE_ARG);
            }
        }

        /**
         * The act was refused and nothing ran.
         *
         * @param refusal the closed refusal name
         * @param detail  what the refusal names
         * @since 0.1
         */
        record Refused(String refusal, String detail) implements Outcome {

            /** @throws NullPointerException if a component is {@code null} */
            public Refused {
                Objects.requireNonNull(refusal, "refusal");
                Objects.requireNonNull(detail, "detail");
            }
        }
    }

    private final Path base;
    private final String projectId;
    private final LockManager locks;
    private final AuditSink audit;
    private final Clock clock;
    private final CurrentHold currentHolds;
    private final ScopeStepNow stepNow;
    private final StalledWorkerEnd workers;
    private final ScopeEnd scopeEnd;
    private final ReportSink reports;
    private final EnrolmentRebaseline enrolments;
    private final GitBaseline gitBaseline;
    private final OverdueActs overdueActs;
    /**
     * Serializes the integrity resolutions that release the scope lock before their baseline move and cause clear,
     * shared by every instance of this JVM (two instances for one project serialize on the same monitor).
     */
    private static final Object[] RESOLUTION_GUARDS = createResolutionGuards();
    /** Release reports whose hand-off failed; retried on the next act and kept independent of the hold. */
    private final Map<String, PendingReport> pendingReports = new ConcurrentHashMap<>();

    private static Object[] createResolutionGuards() {
        var guards = new Object[64];
        for (var index = 0; index < guards.length; index++) {
            guards[index] = new Object();
        }
        return guards;
    }

    private Object resolutionGuard() {
        var seed = base.toAbsolutePath().normalize() + "|" + projectId;
        return RESOLUTION_GUARDS[Math.floorMod(seed.hashCode(), RESOLUTION_GUARDS.length)];
    }

    /** One {@code plan.hold_released} report whose hand-off failed and is retried later. */
    private record PendingReport(ReportFrom from, Map<String, String> subjectArgs, Map<String, String> bodyArgs) {
    }

    /**
     * @param base          the base directory of the runtime, below which the scope stores lie
     * @param projectId     the project whose holds the acts address
     * @param locks         the lock manager of the runtime
     * @param audit         where the record of an act is handed over
     * @param clock         the clock of the act records
     * @param currentHolds  the holds this surface does not derive itself
     * @param stepNow       the port that steps a scope now
     * @param workers       the port that ends the worker of a stalled task
     * @param scopeEnd      the port that ends a plan or an epic (the cancel every hold offers)
     * @param reports       where the report of a hold released by an act is handed over, after the act's transaction
     *                      (the self-clear report stays with the detector path's port)
     * @param enrolments    the re-baseline of the project's enrolment file
     * @param gitBaseline   the git-metadata baseline of the project
     * @param overdueActs   the acts of the hold {@code overdue}, over the observation and run-cancel ports
     * @throws NullPointerException if an argument is {@code null}
     */
    @SuppressWarnings("java:S107") // the act surface is built once by the assembly from its runtime seams; the
    // seams stay explicit collaborators so no class of this module reaches into the engine or the assembly.
    public HoldActs(Path base, String projectId, LockManager locks, AuditSink audit, Clock clock,
            CurrentHold currentHolds, ScopeStepNow stepNow, StalledWorkerEnd workers, ScopeEnd scopeEnd,
            ReportSink reports, EnrolmentRebaseline enrolments, GitBaseline gitBaseline, OverdueActs overdueActs) {
        this.base = Objects.requireNonNull(base, "base");
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.locks = Objects.requireNonNull(locks, "locks");
        this.audit = Objects.requireNonNull(audit, "audit");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.currentHolds = Objects.requireNonNull(currentHolds, "currentHolds");
        this.stepNow = Objects.requireNonNull(stepNow, "stepNow");
        this.workers = Objects.requireNonNull(workers, "workers");
        this.scopeEnd = Objects.requireNonNull(scopeEnd, "scopeEnd");
        this.reports = Objects.requireNonNull(reports, "reports");
        this.enrolments = Objects.requireNonNull(enrolments, "enrolments");
        this.gitBaseline = Objects.requireNonNull(gitBaseline, "gitBaseline");
        this.overdueActs = Objects.requireNonNull(overdueActs, "overdueActs");
    }

    /**
     * Takes one act on the presented hold: validates it like every operator act, re-reads the hold as it stands
     * now, runs it once where its seam is built, audits it with its channel and device, and answers with the hold
     * as it stands after it.
     *
     * @param request the act
     * @return {@code released}, still held with its cause, or the refusal
     * @throws IllegalArgumentException if the reason is blank, or the channel or the device lies outside the schema
     */
    public Outcome act(ActRequest request) {
        Objects.requireNonNull(request, "request");
        if (request.reason().isBlank()) {
            throw new IllegalArgumentException("An act on a hold is the operator's and needs a reason");
        }
        PlanPauseRecord.requireSource(request.channel().wireName(), request.deviceId());
        flushPendingReports();
        var presented = request.hold();
        Routed routed;
        try {
            var standing = current(presented);
            if (standing.isEmpty() || !standing.get().holdId().equals(presented.holdId())) {
                return new Outcome.Released();
            }
            routed = dispatch(request, presented);
        } catch (StoreRefusal | UncheckedIOException e) {
            auditAct(request, presented, false);
            return refused(STORE_UNREADABLE, detailOf(e));
        }
        if (routed.outcome() instanceof Outcome.Refused) {
            if (!routed.audited()) {
                auditAct(request, presented, false);
            }
            return routed.outcome();
        }
        if (!routed.acted()) {
            return routed.outcome();
        }
        if (!routed.audited()) {
            auditAct(request, presented, !(routed.outcome() instanceof Outcome.StillHeld));
        }
        if (routed.outcome() instanceof Outcome.StillHeld held) {
            return held;
        }
        Outcome answer;
        try {
            answer = answerAfter(presented);
        } catch (StoreRefusal | UncheckedIOException _) {
            return new Outcome.StillHeld(presented, presented.cause());
        }
        if (answer instanceof Outcome.Released) {
            reportReleased(request, presented);
        }
        return answer;
    }

    private static String detailOf(Exception e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }

    /**
     * One dispatched act: whether its audit record was already owed in the act's own transaction, and whether the
     * act ran at all — a concurrent duplicate whose cause another act already cleared ran nothing, owes no audit and
     * hands no second report.
     */
    private record Routed(Outcome outcome, boolean audited, boolean acted) {

        private Routed(Outcome outcome, boolean audited) {
            this(outcome, audited, true);
        }
    }

    /** Runs the act where its kind and seam are built; a kind whose seam is not built is refused as owed. */
    private Routed dispatch(ActRequest request, Hold presented) {
        if (CANCEL.equals(request.act())) {
            return cancelAct(request, presented);
        }
        return switch (presented.kind()) {
            case STALLED -> new Routed(stalledAct(request, presented), false);
            case INTEGRITY_HOLD -> integrityAct(request, presented);
            case OVERDUE -> new Routed(overdueActs.act(request, presented), false);
            case CONDITION, HELD, LANDING_FAILED -> new Routed(refused("seam_owed",
                    "the acts of a hold of kind " + presented.kind().wireName() + " are owed with their seam"),
                    false);
        };
    }

    /**
     * The cancel every hold of a plan or an epic offers (PLAN-CL-17 D4): a plan's cancel hands the presented hold to
     * {@link ScopeEnd#cancelPlan}, which checks the hold under the end lock and classifies the outcome there — the
     * engine's {@code PlanEndActs} under that lock calls {@link PlanOutcome#classify(WorkflowStatus)} ({@code aborted}
     * under an integrity hold, {@code abandoned} for a paused plan, {@code cancelled} otherwise); no outcome table of
     * this surface's own. An epic ends through the epic half, its integrity hold naming the direct entry into
     * {@code epic.aborted} ({@link ScopeEnd.TerminalReason#ABORTED}).
     */
    private Routed cancelAct(ActRequest request, Hold presented) {
        var scope = journalOf(presented.scopeType(), presented.scopeId());
        if (scope.isEmpty()) {
            return new Routed(refused(ACT_NOT_OFFERED, "a hold outside a plan or an epic offers no cancel"), false);
        }
        // preflight under the scope lock with its journal rolled forward: only the last complete transaction names
        // the activity and condition, and an unrecoverable journal is refused distinctly from an absent status
        // (PLAN-CL-17 review F13, round 2)
        var found = readLocked(scope.get());
        if (found instanceof LockedRead.JournalUnrecoverable(var detail)) {
            return new Routed(refused("journal_unrecoverable", detail), false);
        }
        if (found instanceof LockedRead.Missing) {
            return new Routed(refused("unknown_scope", "the scope has no status document"), false);
        }
        ScopeEnd.Result result;
        if (presented.scopeType() == AuditRecord.Scope.EPIC) {
            var terminal = presented.kind() == HoldKind.INTEGRITY_HOLD
                    ? ScopeEnd.TerminalReason.ABORTED
                    : ScopeEnd.TerminalReason.CANCELLED;
            result = scopeEnd.endEpic(new ScopeEnd.EpicEnd(presented.scopeId(), terminal, request.reason()));
        } else {
            result = scopeEnd.cancelPlan(ScopeEnd.PlanCancel.builder()
                    .planId(presented.scopeId())
                    .holdId(presented.holdId())
                    .holdKind(presented.kind().wireName())
                    .since(presented.since())
                    .state(presented.state())
                    .callPath(presented.callPath())
                    .instanceVersion(presented.instanceVersion())
                    .reason(request.reason())
                    .channel(request.channel())
                    .deviceId(request.deviceId())
                    .build());
        }
        if (result instanceof ScopeEnd.Refused(var cause)) {
            if (cause == ScopeEnd.Cause.HOLD_CHANGED) {
                return new Routed(answerAfter(presented), false, false);
            }
            return new Routed(refused("end_refused", cause.wireName()), false);
        }
        return new Routed(new Outcome.Released(), false);
    }

    /** What the preflight read of the cancel found: the status, no status, or a journal that cannot roll forward. */
    private sealed interface LockedRead
            permits LockedRead.Found, LockedRead.Missing, LockedRead.JournalUnrecoverable {

        record Found(WorkflowStatus status) implements LockedRead {
        }

        record Missing() implements LockedRead {
        }

        record JournalUnrecoverable(String detail) implements LockedRead {
        }
    }

    /**
     * Reads the scope's status under its lock, the journal rolled forward first. An invariant violation of the journal
     * is answered as such, distinct from an absent status; a refused or unreadable store is answered as an
     * unrecoverable journal rather than propagating out of the act.
     */
    private LockedRead readLocked(JournalScope scope) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            if (JournalRecovery.recover(transaction, scope, audit) instanceof JournalRecovery.InvariantViolation violation) {
                return new LockedRead.JournalUnrecoverable(
                        "the journal cannot be rolled forward: " + violation.stores());
            }
            return new WorkflowStatusStore(scope).read()
                    .<LockedRead>map(LockedRead.Found::new)
                    .orElseGet(LockedRead.Missing::new);
        } catch (StoreRefusal | UncheckedIOException e) {
            return new LockedRead.JournalUnrecoverable(
                    e.getMessage() == null ? "the scope store cannot be read" : e.getMessage());
        }
    }

    /**
     * Hands the report {@code plan.hold_released} for a hold an act released, after the act's transaction — for
     * every kind, a stalled hold included (PLAN-CL-17 D4). A stalled hold reserves the episode's report before the
     * hand-off, marks it complete only after the sink accepted it, and abandons the reservation on failure so the
     * detector can report and a failed delivery stays retryable. Another hold's failed hand-off is kept as pending
     * and retried on the next act, independently of whether its hold still stands.
     */
    private void reportReleased(ActRequest request, Hold presented) {
        var body = new LinkedHashMap<String, String>();
        body.put(CAUSE_ARG, presented.cause().wireName());
        body.put(ACT_ARG, request.act());
        presented.facts().forEach(body::putIfAbsent);
        var from = presented.scopeType() == AuditRecord.Scope.EPIC
                ? ReportFrom.epic(projectId, presented.scopeId())
                : ReportFrom.plan(projectId, presented.scopeId());
        var subject = Map.of(SCOPE_ID_ARG, presented.scopeId(), STATE_ARG, presented.state());
        var stalled = presented.kind() == HoldKind.STALLED;
        if (stalled) {
            HoldReleaseDedupe.reserveActReleased(projectId, presented);
        }
        try {
            reports.report(ReportKind.PLAN_HOLD_RELEASED, from, subject, body, null);
            if (stalled) {
                HoldReleaseDedupe.markActReleased(projectId, presented);
            }
        } catch (UncheckedIOException e) {
            LOGGER.warn(e, WARN.HOLD_RELEASE_REPORT_FAILED, presented.scopeId(), detailOf(e));
            if (stalled) {
                HoldReleaseDedupe.abandonActReleased(projectId, presented);
            } else {
                pendingReports.put(pendingKey(from, subject), new PendingReport(from, subject, body));
            }
        }
    }

    /** Retries the release reports whose earlier hand-off failed, independently of any hold still standing. */
    private void flushPendingReports() {
        for (var entry : List.copyOf(pendingReports.entrySet())) {
            var pending = entry.getValue();
            try {
                reports.report(ReportKind.PLAN_HOLD_RELEASED, pending.from(), pending.subjectArgs(),
                        pending.bodyArgs(), null);
                pendingReports.remove(entry.getKey(), pending);
            } catch (UncheckedIOException e) {
                LOGGER.warn(e, WARN.HOLD_RELEASE_REPORT_FAILED,
                        pending.subjectArgs().getOrDefault(SCOPE_ID_ARG, ""), detailOf(e));
            }
        }
    }

    private static String pendingKey(ReportFrom from, Map<String, String> subject) {
        return from + "|" + subject.getOrDefault(SCOPE_ID_ARG, "");
    }

    private Outcome stalledAct(ActRequest request, Hold presented) {
        return switch (request.act()) {
            case RETRY_NOW -> {
                var scopeType = presented.scopeType().wireName();
                var result = stepNow.stepNow(new ScopeStepNow.StepNow(scopeType, presented.scopeId(),
                        request.reason(), request.channel(), request.deviceId()));
                yield result instanceof ScopeStepNow.Refused(var cause)
                        ? refused("step_refused", cause.wireName())
                        : new Outcome.Released();
            }
            case RECYCLE_WORKER -> {
                var generationId = request.arguments().get("generation_id");
                if (generationId == null) {
                    yield refused("invalid_link_args", "recycle_worker names its generation_id");
                }
                yield workers.endStalledWorker(generationId)
                        ? new Outcome.Released()
                        : new Outcome.StillHeld(presented, presented.cause());
            }
            default -> refused(ACT_NOT_OFFERED,
                    "a hold of kind stalled offers retry_now and recycle_worker, not " + request.act());
        };
    }

    /**
     * The acts of an integrity hold (PLAN-CL-17 D3): {@code accept-edit} accepts a tampered file as it is and
     * clears only its cause; {@code rebaseline} takes changed git metadata as the baseline and clears its cause on
     * every plan. An act clears only its own cause; the hold is released when no cause remains, and the release
     * appends its one {@code integrity_hold} wait row in the transaction of the release.
     */
    private Routed integrityAct(ActRequest request, Hold presented) {
        return switch (request.act()) {
            case ACCEPT_EDIT -> acceptEdit(request, presented);
            case REBASELINE -> rebaseline(request, presented);
            default -> new Routed(refused(ACT_NOT_OFFERED,
                    "a hold of kind integrity_hold offers accept-edit, rebaseline and cancel, not "
                            + request.act()), false);
        };
    }

    private Routed acceptEdit(ActRequest request, Hold presented) {
        if (!request.confirmed()) {
            return new Routed(refused("unconfirmed", "accept-edit is confirmed first"), false);
        }
        var store = request.arguments().get("store");
        if (store == null) {
            return new Routed(refused("invalid_link_args", "accept-edit names its store"), false);
        }
        var cause = presented.integrityCauses().stream()
                .filter(carried -> store.equals(carried.store()))
                .findFirst();
        if (cause.isEmpty()) {
            return new Routed(refused("cause_not_carried", "the hold carries no cause for the store " + store),
                    false);
        }
        var held = cause.get();
        if (IntegrityKind.ENROLMENT_TAMPERED.wireName().equals(held.kind())) {
            return acceptEditEnrolment(request, presented, held);
        }
        return acceptEditStore(request, presented, held);
    }

    private Routed acceptEditEnrolment(ActRequest request, Hold presented, WorkflowStatus.Integrity held) {
        synchronized (resolutionGuard()) {
            if (!carries(scopeOf(presented), held)) {
                return new Routed(answerAfter(presented), false, false);
            }
            var stale = staleEnrolment(held);
            if (stale.isPresent()) {
                return new Routed(stale.get(), false);
            }
            try {
                enrolments.rebaseline();
            } catch (StoreRefusal | UncheckedIOException e) {
                return new Routed(refused(STORE_UNREADABLE, detailOf(e)), false);
            }
            return clearRouted(request, presented, held, List.of(scopeOf(presented)), null);
        }
    }

    private Routed acceptEditStore(ActRequest request, Hold presented, WorkflowStatus.Integrity held) {
        var scope = scopeOf(presented);
        Outcome outcome;
        boolean audited;
        boolean acted;
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            JournalRecovery.recover(transaction, scope, audit);
            if (!carriesLocked(scope, held)) {
                return new Routed(answerAfter(presented), false, false);
            }
            var stale = staleStore(scope, held);
            if (stale.isPresent()) {
                return new Routed(stale.get(), false);
            }
            List<ScopeIntegrity.Verification> verifications;
            try {
                verifications = ScopeIntegrity.rebaseline(transaction, scope, held.store(), audit);
            } catch (IllegalArgumentException e) {
                return new Routed(refused(REBASELINE_STALE, detailOf(e)), false);
            } catch (StoreRefusal | UncheckedIOException e) {
                return new Routed(refused(STORE_UNREADABLE, detailOf(e)), false);
            }
            if (verifications.stream().anyMatch(JournalRecovery.InvariantViolation.class::isInstance)) {
                return new Routed(new Outcome.StillHeld(presented, presented.cause()), false, false);
            }
            var mismatches = verifications.stream()
                    .filter(ScopeIntegrity.Mismatch.class::isInstance)
                    .map(ScopeIntegrity.Mismatch.class::cast)
                    .toList();
            if (mismatches.stream().anyMatch(mismatch -> mismatch.store().equals(held.store()))) {
                return new Routed(new Outcome.StillHeld(presented, presented.cause()), false, false);
            }
            var alsoRaised = mismatches.stream().map(IntegrityBreachRaise::storeTampered).toList();
            var cleared = clearCause(transaction, scope, held, request.at(), owedAudit(request, presented),
                    alsoRaised, null);
            audited = cleared.changed();
            acted = cleared.changed();
            outcome = acted ? new Outcome.Released() : answerAfter(presented);
        }
        return new Routed(outcome, audited, acted);
    }

    /** @return the refusal when the store no longer matches the cause or cannot be read, empty while it matches */
    private Optional<Outcome.Refused> staleStore(JournalScope scope, WorkflowStatus.Integrity held) {
        try {
            var content = readIfExists(scope.resolve(held.store()));
            if (staleContent(held, content)) {
                return Optional.of(new Outcome.Refused(REBASELINE_STALE,
                        THE_PART + held.store() + DIFFERS_FROM_SHOWN));
            }
            return Optional.empty();
        } catch (IOException | IllegalArgumentException e) {
            return Optional.of(new Outcome.Refused(STORE_UNREADABLE,
                    THE_PART + held.store() + "' cannot be read: " + detailOf(e)));
        }
    }

    /** @return the refusal when the enrolment no longer matches the cause or cannot be read, empty while it matches */
    private Optional<Outcome.Refused> staleEnrolment(WorkflowStatus.Integrity held) {
        Optional<byte[]> content;
        try {
            content = readIfExists(base.resolve("enrolments").resolve(held.store()));
        } catch (IOException e) {
            return Optional.of(new Outcome.Refused(STORE_UNREADABLE,
                    THE_PART + held.store() + "' cannot be read: " + detailOf(e)));
        }
        return staleContent(held, content)
                ? Optional.of(new Outcome.Refused(REBASELINE_STALE, THE_PART + held.store() + DIFFERS_FROM_SHOWN))
                : Optional.empty();
    }

    private static Optional<byte[]> readIfExists(Path path) throws IOException {
        try {
            return Optional.of(Files.readAllBytes(path));
        } catch (NoSuchFileException _) {
            return Optional.empty();
        }
    }

    private static boolean staleContent(WorkflowStatus.Integrity held, Optional<byte[]> content) {
        if (content.isEmpty()) {
            return held.currentDigest() != null || held.currentSize() != null;
        }
        var digest = StoreDigest.of(content.get());
        return !digest.sha256().equals(held.currentDigest())
                || (held.currentSize() != null && digest.size() != held.currentSize());
    }

    private Routed rebaseline(ActRequest request, Hold presented) {
        if (!request.confirmed()) {
            return new Routed(refused("unconfirmed", "rebaseline is confirmed first"), false);
        }
        var cause = presented.integrityCauses().stream()
                .filter(carried -> GIT_METADATA_CHANGED.equals(carried.kind()))
                .findFirst();
        if (cause.isEmpty()) {
            return new Routed(refused("cause_not_carried", "the hold carries no git metadata cause"), false);
        }
        var held = cause.get();
        synchronized (resolutionGuard()) {
            // cause membership first: an already-cleared git cause with another cause standing is stale, never a
            // digest refusal (round 4 minor)
            if (!carries(scopeOf(presented), held)) {
                return new Routed(answerAfter(presented), false, false);
            }
            var current = gitBaseline.currentDigests();
            var baseline = gitBaseline.baselineDigests();
            var withheld = gitBaseline.withheld();
            var stale = staleReason(held, current, baseline, withheld);
            if (stale.isPresent()) {
                return new Routed(refused(REBASELINE_STALE, stale.get()), false);
            }
            if ((withheld || !baseline.equals(current)) && !gitBaseline.rebaseline(current)) {
                return new Routed(refused(REBASELINE_STALE,
                        "the git metadata changed before the baseline was written"), false);
            }
            return clearRouted(request, presented, held, rebaselineScopes(presented), current);
        }
    }

    /**
     * @return why the git metadata differs from what the hold showed, empty when it still matches: the presented
     *         parts, and — for a baseline that is not withheld — every other baseline part that changed and every
     *         part that appeared unseen
     */
    private static Optional<String> staleReason(WorkflowStatus.Integrity held, SortedMap<String, String> current,
            SortedMap<String, String> baseline, boolean withheld) {
        for (var part : held.parts()) {
            if (!Objects.equals(current.get(part.path()), part.currentDigest())) {
                return Optional.of(THE_PART + part.path() + DIFFERS_FROM_SHOWN);
            }
        }
        if (withheld) {
            return Optional.empty();
        }
        var shown = held.parts().stream().map(WorkflowStatus.Integrity.GitPart::path).collect(Collectors.toSet());
        for (var entry : baseline.entrySet()) {
            if (!shown.contains(entry.getKey()) && !Objects.equals(current.get(entry.getKey()), entry.getValue())) {
                return Optional.of(THE_PART + entry.getKey() + "' changed since the hold was shown");
            }
        }
        for (var part : current.keySet()) {
            if (!shown.contains(part) && !baseline.containsKey(part)) {
                return Optional.of(THE_PART + part + "' appeared since the hold was shown");
            }
        }
        return Optional.empty();
    }

    private List<JournalScope> rebaselineScopes(Hold presented) {
        var scopes = new ArrayList<JournalScope>();
        if (presented.scopeType() == AuditRecord.Scope.EPIC) {
            scopes.add(scopeOf(presented));
        }
        for (var planId : planIds()) {
            scopes.add(JournalScope.plan(base, projectId, planId));
        }
        return scopes;
    }

    /**
     * Clears one cause on each given scope, each in its own transaction under its lock; owes the act's audit once
     * for the presented scope and hands the one {@code plan.hold_released} report for every OTHER plan whose last
     * cause the act cleared (the presented hold's report is written by the act itself after the transaction). The
     * presented scope is processed last, so an interrupted sweep keeps the presented hold standing and the act can be
     * repeated; a failed report never stops the sweep and stays pending for the next act.
     */
    private Routed clearRouted(ActRequest request, Hold presented, WorkflowStatus.Integrity cause,
            List<JournalScope> scopes, @Nullable SortedMap<String, String> acceptedGitBaseline) {
        var audited = false;
        var acted = false;
        var presentedScope = scopeOf(presented);
        var ordered = new ArrayList<JournalScope>();
        var hadPresented = false;
        for (var scope : scopes) {
            if (scope.equals(presentedScope)) {
                hadPresented = true;
            } else {
                ordered.add(scope);
            }
        }
        if (hadPresented) {
            ordered.add(presentedScope);
        }
        for (var scope : ordered) {
            var owe = !audited && scope.equals(presentedScope);
            Clear cleared;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                cleared = clearCause(transaction, scope, cause, request.at(),
                        owe ? owedAudit(request, presented) : null, List.of(), acceptedGitBaseline);
            }
            acted |= cleared.changed();
            audited |= cleared.changed() && owe;
            if (cleared.changed() && cleared.released() && !scope.equals(presentedScope)) {
                reportOtherReleased(request, cause, scope, cleared.state());
            }
        }
        return new Routed(acted ? new Outcome.Released() : answerAfter(presented), audited, acted);
    }

    /** Hands {@code plan.hold_released} for another plan whose hold the act released (e.g. a git rebaseline). */
    private void reportOtherReleased(ActRequest request, WorkflowStatus.Integrity cause, JournalScope scope,
            String state) {
        var body = new LinkedHashMap<String, String>();
        body.put(CAUSE_ARG, Hold.Cause.ofIntegrityKind(cause.kind()).wireName());
        body.put(ACT_ARG, request.act());
        var from = scope.type() == JournalScopeType.EPIC
                ? ReportFrom.epic(projectId, scope.scopeId())
                : ReportFrom.plan(projectId, scope.scopeId());
        var subject = Map.of(SCOPE_ID_ARG, scope.scopeId(), STATE_ARG, state);
        try {
            reports.report(ReportKind.PLAN_HOLD_RELEASED, from, subject, body, null);
        } catch (UncheckedIOException e) {
            LOGGER.warn(e, WARN.HOLD_RELEASE_REPORT_FAILED, scope.scopeId(), detailOf(e));
            pendingReports.put(pendingKey(from, subject), new PendingReport(from, subject, body));
        }
    }

    /** What one clearing transaction did: whether it changed the status and released the hold, and the state. */
    private record Clear(boolean changed, boolean released, String state) {

        private static final Clear NONE = new Clear(false, false, "");
    }

    /**
     * Clears one cause from the breach of a scope, in one transaction of the scope: when the last cause goes, the
     * condition is cleared and — for a plan — its one {@code integrity_hold} wait row is appended (from the
     * condition's {@code raised_at} to the release) in the same transaction.
     *
     * @return whether the stored status changed, whether the hold was thereby released, and the scope's state
     */
    private Clear clearCause(LockTransaction transaction, JournalScope scope, WorkflowStatus.Integrity cause,
            Instant at, @Nullable Supplier<AuditEvent> owedAudit, List<WorkflowStatus.Integrity> alsoRaised,
            @Nullable SortedMap<String, String> acceptedGitBaseline) {
        JournalRecovery.recover(transaction, scope, audit);
        var store = new WorkflowStatusStore(scope);
        var found = store.read();
        if (found.isEmpty()) {
            return Clear.NONE;
        }
        var status = found.get();
        var condition = status.condition().filter(held -> INTEGRITY_BREACH.equals(held.kind()));
        if (condition.isEmpty()) {
            return Clear.NONE;
        }
        var held = condition.get();
        var remaining = new ArrayList<>(held.integrities().stream()
                .filter(carried -> !carried.equals(cause)
                        && !(acceptedGitBaseline != null && supersededGitCause(carried, acceptedGitBaseline)))
                .toList());
        if (remaining.size() == held.integrities().size()) {
            return Clear.NONE;
        }
        for (var extra : alsoRaised) {
            mergeCause(remaining, extra);
        }
        var updatedCauses = List.copyOf(remaining);
        var write = ScopeTransaction.open(transaction, scope, audit, clock);
        if (updatedCauses.isEmpty()) {
            appendWaitRow(write, scope, status, held, at);
            store.write(write, status.toBuilder().pendingCondition(null).updatedAt(at).build());
        } else {
            var updated = new WorkflowStatus.PendingCondition(held.kind(), held.remedyAttempts(), updatedCauses,
                    IntegrityBreachRaise.facts(updatedCauses), held.raisedAt());
            store.write(write, status.toBuilder().pendingCondition(updated).updatedAt(at).build());
        }
        if (owedAudit != null) {
            write.owe(owedAudit.get());
        }
        write.commit();
        return new Clear(true, updatedCauses.isEmpty(), status.state());
    }

    /**
     * @return whether a git-metadata cause was recorded against an older baseline than the one the rebaseline
     *         accepted, so the accepted baseline supersedes its evidence; a cause already recorded against the
     *         accepted baseline is a later mismatch and is kept
     */
    private static boolean supersededGitCause(WorkflowStatus.Integrity carried,
            SortedMap<String, String> acceptedBaseline) {
        if (!GIT_METADATA_CHANGED.equals(carried.kind())) {
            return false;
        }
        for (var part : carried.parts()) {
            if (!Objects.equals(part.recordedDigest(), acceptedBaseline.get(part.path()))) {
                return true;
            }
        }
        return false;
    }

    /** Refreshes a cause of the same kind and store in place, or adds it once, as the raiser merges causes. */
    private static void mergeCause(List<WorkflowStatus.Integrity> causes, WorkflowStatus.Integrity cause) {
        for (var index = 0; index < causes.size(); index++) {
            var carried = causes.get(index);
            if (carried.kind().equals(cause.kind()) && Objects.equals(carried.store(), cause.store())) {
                if (!carried.equals(cause)) {
                    causes.set(index, cause);
                }
                return;
            }
        }
        causes.add(cause);
    }

    /** Appends the one wait row of a released integrity hold to a plan's metrics store, in the release transaction. */
    private void appendWaitRow(ScopeTransaction transaction, JournalScope scope, WorkflowStatus status,
            WorkflowStatus.PendingCondition held, Instant at) {
        if (scope.type() != JournalScopeType.PLAN) {
            return;
        }
        var phase = MetricsRow.Phase.fromWireName(status.phase());
        if (phase.isEmpty()) {
            return;
        }
        var duration = Math.max(0L, Duration.between(held.raisedAt(), at).toMillis());
        new MetricsStore(scope).append(transaction, WaitRow.builder()
                .phase(phase.get())
                .waitReason(WaitReason.INTEGRITY_HOLD)
                .deliberate(false)
                .durationMs(duration)
                .startedAt(held.raisedAt())
                .build());
    }

    /** @return the succeeded audit record of this act, owed in the transaction that carries it */
    private Supplier<AuditEvent> owedAudit(ActRequest request, Hold presented) {
        return () -> AuditEvent.holdActed(presented.scopeType().wireName(), presented.scopeId(),
                presented.holdId(), presented.kind().wireName(), presented.cause().wireName(), request.act(),
                request.channel().wireName(), request.deviceId(), request.reason(),
                AuditEvent.OUTCOME_SUCCEEDED, TransactionId.generate(clock).value());
    }

    /** @return the plan ids of the project, from its plans directory */
    private List<String> planIds() {
        var plans = new ProjectStore(base, projectId).directory(ProjectStore.Directory.PLANS);
        try (var entries = Files.list(plans)) {
            return entries.filter(Files::isDirectory).map(entry -> entry.getFileName().toString()).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException("The plans of the project " + projectId + " cannot be listed", e);
        }
    }

    /**
     * @return whether the stored breach of the scope still carries the cause exactly as presented — checked under
     *         the scope lock before any side effect, so a stale or concurrent duplicate act changes nothing
     */
    private boolean carries(JournalScope scope, WorkflowStatus.Integrity cause) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            JournalRecovery.recover(transaction, scope, audit);
            return carriesLocked(scope, cause);
        }
    }

    /** Like {@link #carries} for a caller that already holds the scope lock and rolled its journal forward. */
    private static boolean carriesLocked(JournalScope scope, WorkflowStatus.Integrity cause) {
        var found = new WorkflowStatusStore(scope).read();
        if (found.isEmpty()) {
            return false;
        }
        return found.get().condition()
                .filter(held -> INTEGRITY_BREACH.equals(held.kind()))
                .map(held -> held.integrities().contains(cause))
                .orElse(false);
    }

    /** @return the journal scope of the presented hold */
    private JournalScope scopeOf(Hold presented) {
        return journalOf(presented.scopeType(), presented.scopeId())
                .orElseThrow(() -> new IllegalStateException("The presented hold names no plan or epic scope"));
    }

    /**
     * @return the hold that stands now for the presented scope: derived from the stored condition for an integrity
     *         hold, read through {@link CurrentHold} for every other kind
     */
    Optional<Hold> current(Hold presented) {
        return presented.kind() == HoldKind.INTEGRITY_HOLD ? integrityHold(presented.scopeType(),
                presented.scopeId()) : currentHolds.currentHold(presented.scopeType(), presented.scopeId());
    }

    /** @return the answer with the hold as it stands after the act ran */
    private Outcome answerAfter(Hold presented) {
        var standing = current(presented);
        if (standing.isEmpty() || !standing.get().holdId().equals(presented.holdId())) {
            return new Outcome.Released();
        }
        return new Outcome.StillHeld(standing.get(), standing.get().cause());
    }

    /** Audits the act with its channel and device, as every operator act is audited. */
    private void auditAct(ActRequest request, Hold presented, boolean succeeded) {
        audit.append(AuditEvent.holdActed(presented.scopeType().wireName(), presented.scopeId(),
                presented.holdId(), presented.kind().wireName(), presented.cause().wireName(), request.act(),
                request.channel().wireName(), request.deviceId(), request.reason(),
                succeeded ? AuditEvent.OUTCOME_SUCCEEDED : AuditEvent.OUTCOME_FAILED,
                TransactionId.generate(clock).value()));
    }

    private static Outcome.Refused refused(String refusal, String detail) {
        return new Outcome.Refused(refusal, detail);
    }

    /**
     * Derives the integrity hold of a scope from its stored {@code integrity_breach} condition.
     *
     * @param scopeType the type of the scope
     * @param scopeId   the id of the plan or epic
     * @return the hold the condition carries, with every cause; empty where the scope carries no breach
     */
    Optional<Hold> integrityHold(AuditRecord.Scope scopeType, String scopeId) {
        var scope = journalOf(scopeType, scopeId);
        if (scope.isEmpty()) {
            return Optional.empty();
        }
        var found = new WorkflowStatusStore(scope.get()).read();
        if (found.isEmpty()) {
            return Optional.empty();
        }
        var status = found.get();
        // The condition kind of the integrity breach, the wire name the status store persists.
        var condition = status.condition().filter(held -> INTEGRITY_BREACH.equals(held.kind()));
        if (condition.isEmpty()) {
            return Optional.empty();
        }
        var held = condition.get();
        var causes = held.integrities();
        return Optional.of(Hold.builder()
                .holdId("integrity_hold:" + scopeType.wireName() + ":" + scopeId + ":"
                        + held.raisedAt().toEpochMilli())
                .kind(HoldKind.INTEGRITY_HOLD)
                .cause(Hold.Cause.ofIntegrityKind(causes.getFirst().kind()))
                .integrityCauses(causes)
                .since(held.raisedAt())
                .tried(List.of())
                .scopeType(scopeType)
                .scopeId(scopeId)
                .state(status.state())
                .callPath(status.callStack().stream().map(WorkflowStatus.CallFrame::callerStateId).toList())
                .instanceVersion(status.instanceVersion())
                .facts(Map.of())
                .build());
    }

    /** @return the journal scope of a plan or an epic; empty for a scope type this surface does not hold */
    private Optional<JournalScope> journalOf(AuditRecord.Scope scopeType, String scopeId) {
        return switch (scopeType) {
            case PLAN -> Optional.of(JournalScope.plan(base, projectId, scopeId));
            case EPIC -> Optional.of(JournalScope.epic(base, projectId, scopeId));
            default -> Optional.empty();
        };
    }
}
