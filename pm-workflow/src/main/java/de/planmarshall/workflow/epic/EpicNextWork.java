/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.workflow.task.PlanActRefusal;

/**
 * The decision of {@code epic.next-work} (Model Work § Epic Workflow, {@code state epic.next-work}): a pending operator
 * request first, in the order received, then the first outcome that holds in the fixed closed order from
 * {@code reconciled} to {@code idle}. An outcome is a fact of the epic and never of one row; a {@code held} row is
 * skipped where rows are chosen, by {@link EpicLaunchability}, so it is neither started nor reported launchable.
 * <p>
 * Each outcome has one owner of its predicate. {@code reconciled} holds when the reconciliation pass of the run
 * ({@link EpicReconciliation}, handed in with the run's inputs as {@link RunRequest#reconciliation()}) wrote a queue
 * row or a landing fact, and not when it wrote neither; a run whose pending operator request is taken first keeps the
 * outcome owed for the next run; {@code rows_impacted}, {@code message_pending} and
 * {@code landing_unanalyzed} are the predicates of {@link EpicEndedPlanReaction#predicates}. The predicates built
 * elsewhere are handed in as values; this class owns
 * the closed order, the operator-request queue ({@code decompose_requested}, {@code review_requested},
 * {@code archive_requested}), {@code settings_changed}, {@code idle}, the start of rows and the guard that while the
 * epic's archive flag is set it starts and serves nothing.
 * <p>
 * With {@code auto_start} on the decision starts every admitted row; with it off it starts nothing and reports each
 * newly launchable row once through {@link ReportSink} as {@code epic.launchable}, and a row whose hold was lifted
 * once more. A row that starts to wait for an
 * overlap is reported once as {@code epic.waits_overlap}, at reporting time. {@code nextPlan} starts the next
 * launchable row under the same admission in both modes, answers per row when none is launchable, is refused on an
 * ended epic by {@link EpicActGuard}, and at a full scope starts the next row once on confirmation, leaving the scope
 * unchanged and naming the over-scope start in the audit record.
 * <p>
 * An archive outcome is a decision and ends nothing: {@code epic.ended} is reported by
 * {@link EpicArchiveLedger#settleTerminal}, which writes the epic's terminal status, after that write committed.
 * <p>
 * <b>Lifetime of the guarantees.</b> The rows this instance started, the rows it reported as launchable or as waiting
 * for an overlap, the pending operator requests and a pending {@code settings_changed} live in the memory of the
 * instance and in no store (operator decision 2026-12-19). "Once per row" and "no row starts twice" therefore hold
 * for the lifetime of one instance. A new instance, as after a restart of the daemon, reports each launchable and each
 * overlap-waiting row again, has lost the pending requests and the pending settings change, and starts no row twice
 * only because the caller's facts name the plans that exist ({@link EpicLaunchability.Facts#existingPlanIds()}) and
 * the rows read back from the ledger carry their status. A start the caller could not carry out is taken back with
 * {@link #startFailed(String)}: the row is offered again and counts neither toward the scope nor toward an overlap. A
 * caller that neither starts an admitted row nor takes it back leaves the row counted as started for the lifetime of
 * the instance. A row is marked as reported after its report was handed over, so a report that failed is made again by
 * the next run; a row that stopped waiting for an overlap and waits for one again is reported again. A
 * {@code reconciled} that a pending operator request preceded is owed and selected by a later run of the instance.
 *
 * @since 0.1
 */
public final class EpicNextWork {

    /** The audit event name of a next-plan start. */
    public static final String AUDIT_EVENT = "epic_next_plan";

    private static final String EPIC_ID_ARGUMENT = "epic_id";
    private static final String PLAN_ID_ARGUMENT = "plan_id";
    private static final String RUNNING_PLAN_ID_ARGUMENT = "running_plan_id";
    private static final String CHANNEL_ARGUMENT = "channel";
    private static final String HEADER_ARGUMENT = "header";
    private static final String SETTINGS_ARGUMENT = "settings";
    private static final String ROWS_ARGUMENT = "rows";
    private static final String DUPLICATES_ARGUMENT = "duplicatePositions";
    private static final String LAUNCH_FACTS_ARGUMENT = "launchFacts";
    private static final String SURFACES_ARGUMENT = "declaredSurfaces";
    private static final String FOOTPRINTS_ARGUMENT = "footprints";
    private static final String AT_ARGUMENT = "at";
    private static final String OUTCOME_ARGUMENT = "outcome";
    private static final String EPIC_DETAIL_PREFIX = "/api/v1/epics/";

    private final String projectId;
    private final String epicId;
    private final ReportSink reports;
    private final Map<Outcome, BooleanSupplier> predicates;
    private final Deque<Outcome> pendingRequests = new ArrayDeque<>();
    private final Set<String> reportedLaunchable = new HashSet<>();
    private final Set<String> reportedOverlap = new HashSet<>();
    private final Set<String> plannedStarts = new HashSet<>();
    private boolean settingsChanged;
    private boolean reconciledOwed;

    /**
     * @param projectId  the project of the epic
     * @param epicId     the epic
     * @param reports    where the reports are handed over
     * @param predicates the predicates handed in from their owners, by outcome
     */
    public EpicNextWork(String projectId, String epicId, ReportSink reports,
            Map<Outcome, BooleanSupplier> predicates) {
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.epicId = Objects.requireNonNull(epicId, "epicId");
        this.reports = Objects.requireNonNull(reports, "reports");
        this.predicates = Map.copyOf(Objects.requireNonNull(predicates, "predicates"));
    }

    /** The closed outcome list of Model Work § Epic Workflow, in the fixed order. */
    public enum Outcome {
        RECONCILED("reconciled"),
        DECOMPOSITION_PENDING("decomposition_pending"),
        DECOMPOSE_REQUESTED("decompose_requested"),
        REVIEW_REQUESTED("review_requested"),
        ARCHIVE_REQUESTED("archive_requested"),
        SETTINGS_CHANGED("settings_changed"),
        ROWS_IMPACTED("rows_impacted"),
        MESSAGE_PENDING("message_pending"),
        LANDING_UNANALYZED("landing_unanalyzed"),
        WATCH_FIRED("watch_fired"),
        LEDGER_UNLANDED("ledger_unlanded"),
        THROUGH("through"),
        ARCHIVE_UNCOMMITTED("archive_uncommitted"),
        ARCHIVE_LANDED("archive_landed"),
        CANCEL_LANDED("cancel_landed"),
        IDLE("idle");

        private final String wireName;

        Outcome(String wireName) {
            this.wireName = wireName;
        }

        /** @return the outcome's wire name */
        public String wireName() {
            return wireName;
        }
    }

    /** The operator requests this class's queue owns, in the order they arrive. */
    public static boolean isOperatorRequest(Outcome outcome) {
        return outcome == Outcome.DECOMPOSE_REQUESTED || outcome == Outcome.REVIEW_REQUESTED
                || outcome == Outcome.ARCHIVE_REQUESTED;
    }

    /**
     * @return the closed outcome order
     */
    public static List<Outcome> outcomeOrder() {
        return List.of(Outcome.values());
    }

    /**
     * Records one pending operator request.
     *
     * @param outcome one of {@code decompose_requested}, {@code review_requested}, {@code archive_requested}
     * @throws IllegalArgumentException if the outcome is not an operator request
     */
    public void request(Outcome outcome) {
        Objects.requireNonNull(outcome, OUTCOME_ARGUMENT);
        if (!isOperatorRequest(outcome)) {
            throw new IllegalArgumentException("Not an operator request: " + outcome.wireName());
        }
        pendingRequests.addLast(outcome);
    }

    /** Records that the epic's settings changed, so {@code settings_changed} holds once. */
    public void settingsChanged() {
        settingsChanged = true;
    }

    /**
     * Takes back a start the caller reports failed: the row this instance handed out as started, by a run or by
     * {@code next plan}, is no longer counted as running, so the next admission offers it again and it holds neither
     * a slot of the scope nor an overlap against another row. A plan id this instance did not start changes nothing.
     *
     * @param planId the row whose start failed
     */
    public void startFailed(String planId) {
        Objects.requireNonNull(planId, PLAN_ID_ARGUMENT);
        plannedStarts.remove(planId);
    }

    /**
     * Takes back a start the gate or the row read refused, and holds its row with the refusal's reason
     * ({@link RefusedStartHolds#refused}): the row counts as running no longer, and it is not admitted again while it
     * is held. When the hold ends, the row is reported launchable again. A refusal that holds no row leaves the row
     * offered again, as {@link #startFailed(String)} does.
     *
     * @param planId the row whose start was refused
     * @param reason the reason of the refusal
     * @param at     the instant of the report
     * @param holds  the holds of the epic's refused starts
     * @return the hold that was written; empty when the refusal holds no row
     * @throws de.planmarshall.core.store.StoreRefusal if the row cannot be read or written; the start is taken back
     *                                                 all the same, so the row counts as running no longer
     */
    public Optional<EpicQueueRow.Held> startRefused(String planId, String reason, Instant at,
            RefusedStartHolds holds) {
        Objects.requireNonNull(holds, "holds");
        try {
            var held = holds.refused(planId, reason, at);
            held.ifPresent(_ -> reportedLaunchable.remove(planId));
            return held;
        } finally {
            startFailed(planId);
        }
    }

    /**
     * The inputs of one {@code epic.next-work} run.
     *
     * @param header             the epic header
     * @param settings           the epic's settings
     * @param rows               the epic's queue rows
     * @param duplicatePositions the duplicate positions the listing reports
     * @param launchFacts        the launchability facts
     * @param declaredSurfaces   the resolved declared path sets by plan id
     * @param footprints         the running plans' realized footprints by plan id
     * @param at                 the instant
     * @param channel            the act channel
     * @param deviceId           the paired device, or {@code null}
     * @param reconciliation     what the reconciliation pass of this run found and wrote, the rows being those read
     *                           after it; {@code null} when the caller ran none
     */
    @Builder(toBuilder = true)
    public record RunRequest(EpicHeader header, EpicSettings settings, List<EpicQueueRow> rows,
    List<Integer> duplicatePositions, EpicLaunchability.Facts launchFacts,
    Map<String, Set<String>> declaredSurfaces, Map<String, EpicAdmission.Footprint> footprints, Instant at,
    String channel, @Nullable String deviceId, EpicReconciliation.@Nullable Result reconciliation) {

        /** Validates the non-null components and copies the collections. */
        public RunRequest {
            Objects.requireNonNull(header, HEADER_ARGUMENT);
            Objects.requireNonNull(settings, SETTINGS_ARGUMENT);
            rows = List.copyOf(Objects.requireNonNull(rows, ROWS_ARGUMENT));
            duplicatePositions = List.copyOf(Objects.requireNonNull(duplicatePositions, DUPLICATES_ARGUMENT));
            Objects.requireNonNull(launchFacts, LAUNCH_FACTS_ARGUMENT);
            declaredSurfaces = Map.copyOf(Objects.requireNonNull(declaredSurfaces, SURFACES_ARGUMENT));
            footprints = Map.copyOf(Objects.requireNonNull(footprints, FOOTPRINTS_ARGUMENT));
            Objects.requireNonNull(at, AT_ARGUMENT);
            Objects.requireNonNull(channel, CHANNEL_ARGUMENT);
        }
    }

    /**
     * The inputs of one {@code next plan} call.
     *
     * @param header                 the epic header
     * @param machineTerminalReason  the machine scope's terminal reason, or {@code null}
     * @param projectReleased        whether the project is released now, handed in by the caller
     * @param settings               the epic's settings
     * @param rows                   the epic's queue rows
     * @param duplicatePositions     the duplicate positions the listing reports
     * @param launchFacts            the launchability facts
     * @param declaredSurfaces       the resolved declared path sets by plan id
     * @param footprints             the running plans' realized footprints by plan id
     * @param confirmedOverScope     whether the operator confirmed an over-scope start
     * @param at                     the instant
     * @param channel                the act channel
     * @param deviceId               the paired device, or {@code null}
     */
    @Builder
    public record NextPlanRequest(EpicHeader header, @Nullable String machineTerminalReason, boolean projectReleased,
    EpicSettings settings, List<EpicQueueRow> rows, List<Integer> duplicatePositions, EpicLaunchability.Facts launchFacts,
    Map<String, Set<String>> declaredSurfaces, Map<String, EpicAdmission.Footprint> footprints,
    boolean confirmedOverScope, Instant at, String channel, @Nullable String deviceId) {

        /** Validates the non-null components and copies the collections. */
        public NextPlanRequest {
            Objects.requireNonNull(header, HEADER_ARGUMENT);
            Objects.requireNonNull(settings, SETTINGS_ARGUMENT);
            rows = List.copyOf(Objects.requireNonNull(rows, ROWS_ARGUMENT));
            duplicatePositions = List.copyOf(Objects.requireNonNull(duplicatePositions, DUPLICATES_ARGUMENT));
            Objects.requireNonNull(launchFacts, LAUNCH_FACTS_ARGUMENT);
            declaredSurfaces = Map.copyOf(Objects.requireNonNull(declaredSurfaces, SURFACES_ARGUMENT));
            footprints = Map.copyOf(Objects.requireNonNull(footprints, FOOTPRINTS_ARGUMENT));
            Objects.requireNonNull(at, AT_ARGUMENT);
            Objects.requireNonNull(channel, CHANNEL_ARGUMENT);
        }
    }

    /**
     * The decision of one run.
     *
     * @param outcome            the selected outcome
     * @param archiveFlagSet     whether the archive flag stopped the run
     * @param started            the rows started
     * @param waiting            the rows that wait, with their reasons
     * @param launchableReported the rows reported as {@code epic.launchable}
     * @param overlapReported    the rows reported as {@code epic.waits_overlap}
     */
    @Builder
    public record Decision(Outcome outcome, boolean archiveFlagSet, List<EpicAdmission.Admitted> started,
    List<EpicAdmission.Waiting> waiting, List<String> launchableReported, List<String> overlapReported) {

        /** Validates the non-null components and copies the collections. */
        public Decision {
            Objects.requireNonNull(outcome, OUTCOME_ARGUMENT);
            started = List.copyOf(Objects.requireNonNull(started, "started"));
            waiting = List.copyOf(Objects.requireNonNull(waiting, "waiting"));
            launchableReported = List.copyOf(Objects.requireNonNull(launchableReported, "launchableReported"));
            overlapReported = List.copyOf(Objects.requireNonNull(overlapReported, "overlapReported"));
        }
    }

    /** The result of one {@code next plan} call. */
    public sealed interface NextPlanResult
            permits EpicNextWork.Started, EpicNextWork.NeedsConfirmation, EpicNextWork.NoLaunchable,
            EpicNextWork.Refused {
    }

    /**
     * A row was started.
     *
     * @param planId     the started plan
     * @param overScope  whether the start was the confirmed over-scope start
     * @param audit      the audit record of the start
     */
    public record Started(String planId, boolean overScope, AuditEvent audit) implements NextPlanResult {
    }

    /**
     * The scope is full and the next row is launchable apart from the scope; the operator's confirmation is needed.
     *
     * @param planId the next row that would start
     */
    public record NeedsConfirmation(String planId) implements NextPlanResult {
    }

    /**
     * No row is launchable, with the answer per row.
     *
     * @param waiting the waiting rows and their reasons
     */
    public record NoLaunchable(List<EpicAdmission.Waiting> waiting) implements NextPlanResult {
    }

    /**
     * The act was refused.
     *
     * @param refusal the refusal code
     */
    public record Refused(String refusal) implements NextPlanResult {
    }

    /**
     * Runs {@code epic.next-work}.
     *
     * @param request the run inputs
     * @return the decision
     */
    public Decision run(RunRequest request) {
        Objects.requireNonNull(request, "request");
        if (request.header().archivedAt() != null) {
            return new Decision(selectArchiveOutcome(request.header()), true, List.of(), List.of(), List.of(),
                    List.of());
        }
        if (request.reconciliation() != null && request.reconciliation().reconciled()) {
            reconciledOwed = true;
        }
        forgetHeldRows(request);
        var outcome = selectOutcome();
        var decision = EpicAdmission.admit(admissionRequest(request.rows(), request.duplicatePositions(),
                request.settings(), request.launchFacts(), request.declaredSurfaces(), request.footprints()));
        var overlapReportedNow = reportOverlaps(decision);
        var starting = startOrReport(request, decision);
        consumeOutcome(outcome);
        return new Decision(outcome, false, starting.started(), decision.waiting(), starting.launchableReported(),
                overlapReportedNow);
    }

    /**
     * A row that is held, or was until the pass of this run, is no longer the one that was reported launchable: once
     * its hold is gone it became launchable again and is reported again.
     */
    private void forgetHeldRows(RunRequest request) {
        request.rows().stream().filter(row -> row.held() != null).map(EpicQueueRow::planId)
                .forEach(reportedLaunchable::remove);
        if (request.reconciliation() != null) {
            request.reconciliation().holdsLifted().forEach(reportedLaunchable::remove);
        }
    }

    private void consumeOutcome(Outcome outcome) {
        if (isOperatorRequest(outcome)) {
            pendingRequests.removeFirst();
        } else if (outcome == Outcome.SETTINGS_CHANGED) {
            settingsChanged = false;
        } else if (outcome == Outcome.RECONCILED) {
            reconciledOwed = false;
        }
    }

    private Starting startOrReport(RunRequest request, EpicAdmission.Decision decision) {
        if (request.settings().autoStart()) {
            for (var admitted : decision.admitted()) {
                plannedStarts.add(admitted.planId());
            }
            return new Starting(decision.admitted(), List.of());
        }
        var launchable = new ArrayList<String>();
        for (var admitted : decision.admitted()) {
            launchable.add(admitted.planId());
        }
        for (var waiting : decision.waiting()) {
            if (waiting.reason() == EpicLaunchability.WaitReason.SCOPE
                    || waiting.reason() == EpicLaunchability.WaitReason.OVERLAP) {
                launchable.add(waiting.planId());
            }
        }
        return new Starting(List.of(), reportLaunchable(launchable));
    }

    private List<String> reportLaunchable(List<String> launchable) {
        var reported = new ArrayList<String>();
        for (var planId : launchable) {
            if (!reportedLaunchable.contains(planId)) {
                reports.report(ReportKind.EPIC_LAUNCHABLE, ReportFrom.epic(projectId, epicId),
                        Map.of(EPIC_ID_ARGUMENT, epicId), Map.of(PLAN_ID_ARGUMENT, planId),
                        ReportKind.EPIC_LAUNCHABLE.detailPath(EPIC_DETAIL_PREFIX + epicId));
                reportedLaunchable.add(planId);
                reported.add(planId);
            }
        }
        return List.copyOf(reported);
    }

    private record Starting(List<EpicAdmission.Admitted> started, List<String> launchableReported) {
    }

    private Outcome selectArchiveOutcome(EpicHeader header) {
        for (var outcome : List.of(Outcome.ARCHIVE_UNCOMMITTED, Outcome.LEDGER_UNLANDED,
                Outcome.ARCHIVE_LANDED, Outcome.CANCEL_LANDED)) {
            if (eligibleArchiveOutcome(header, outcome)) {
                var predicate = predicates.get(outcome);
                if (predicate != null && predicate.getAsBoolean()) {
                    return outcome;
                }
            }
        }
        return Outcome.IDLE;
    }

    private static boolean eligibleArchiveOutcome(EpicHeader header, Outcome outcome) {
        if (outcome == Outcome.ARCHIVE_LANDED) {
            return header.terminalReason() == EpicHeader.TerminalReason.COMPLETED;
        }
        if (outcome == Outcome.CANCEL_LANDED) {
            return header.terminalReason() == EpicHeader.TerminalReason.CANCELLED;
        }
        return true;
    }

    /**
     * @param header  the epic header
     * @param outcome the archive outcome next work selected
     * @return {@code epic.archived} only on {@code archive_landed} of a completed epic and {@code epic.aborted} only on
     *         {@code cancel_landed} of a cancelled one; empty otherwise
     */
    public static Optional<String> terminalState(EpicHeader header, Outcome outcome) {
        Objects.requireNonNull(header, HEADER_ARGUMENT);
        Objects.requireNonNull(outcome, OUTCOME_ARGUMENT);
        if (outcome == Outcome.ARCHIVE_LANDED
                && header.terminalReason() == EpicHeader.TerminalReason.COMPLETED) {
            return Optional.of("epic.archived");
        }
        if (outcome == Outcome.CANCEL_LANDED
                && header.terminalReason() == EpicHeader.TerminalReason.CANCELLED) {
            return Optional.of("epic.aborted");
        }
        return Optional.empty();
    }

    private Outcome selectOutcome() {
        if (!pendingRequests.isEmpty()) {
            return pendingRequests.peekFirst();
        }
        if (reconciledOwed) {
            return Outcome.RECONCILED;
        }
        for (var outcome : Outcome.values()) {
            if (outcome == Outcome.IDLE) {
                return Outcome.IDLE;
            }
            if (holds(outcome)) {
                return outcome;
            }
        }
        return Outcome.IDLE;
    }

    private boolean holds(Outcome outcome) {
        if (isOperatorRequest(outcome)) {
            return false;
        }
        if (outcome == Outcome.SETTINGS_CHANGED) {
            return settingsChanged;
        }
        if (outcome == Outcome.RECONCILED) {
            return false;
        }
        var predicate = predicates.get(outcome);
        return predicate != null && predicate.getAsBoolean();
    }

    private List<String> reportOverlaps(EpicAdmission.Decision decision) {
        var reported = new ArrayList<String>();
        var waitingNow = new HashSet<String>();
        for (var waiting : decision.waiting()) {
            if (waiting.reason() == EpicLaunchability.WaitReason.OVERLAP) {
                waitingNow.add(waiting.planId());
            }
        }
        reportedOverlap.retainAll(waitingNow);
        for (var waiting : decision.waiting()) {
            if (waiting.reason() == EpicLaunchability.WaitReason.OVERLAP
                    && !reportedOverlap.contains(waiting.planId())) {
                var body = new LinkedHashMap<String, String>();
                body.put(PLAN_ID_ARGUMENT, waiting.planId());
                body.put(RUNNING_PLAN_ID_ARGUMENT, waiting.namedPlanId() == null ? "" : waiting.namedPlanId());
                reports.report(ReportKind.EPIC_WAITS_OVERLAP, ReportFrom.epic(projectId, epicId),
                        Map.of(EPIC_ID_ARGUMENT, epicId), Map.copyOf(body),
                        ReportKind.EPIC_WAITS_OVERLAP.detailPath(EPIC_DETAIL_PREFIX + epicId));
                reportedOverlap.add(waiting.planId());
                reported.add(waiting.planId());
            }
        }
        return List.copyOf(reported);
    }

    /**
     * Runs the operator's {@code next plan} act.
     *
     * @param request the next-plan inputs
     * @return the result
     */
    public NextPlanResult nextPlan(NextPlanRequest request) {
        Objects.requireNonNull(request, "request");
        var refusal = EpicActGuard.refusal(request.header(), request.machineTerminalReason(),
                request.projectReleased(), EpicAct.NEXT_PLAN);
        if (refusal.isPresent()) {
            return new Refused(refusal.get().wireName());
        }
        if (request.header().archivedAt() != null) {
            return new Refused(PlanActRefusal.ACT_NOT_AVAILABLE.wireName());
        }
        var effectiveFacts = request.launchFacts().withExistingPlanIds(plannedStarts);
        var decision = EpicAdmission.admit(admissionRequest(request.rows(), request.duplicatePositions(),
                request.settings(), effectiveFacts, request.declaredSurfaces(), request.footprints()));
        if (!decision.admitted().isEmpty()) {
            var planId = decision.admitted().getFirst().planId();
            plannedStarts.add(planId);
            return new Started(planId, false, audit(planId, false, request.channel(), request.deviceId(),
                    request.at()));
        }
        var scopeCandidates = new ArrayList<EpicAdmission.Waiting>();
        for (var waiting : decision.waiting()) {
            if (waiting.reason() == EpicLaunchability.WaitReason.SCOPE) {
                scopeCandidates.add(waiting);
            }
        }
        // in the order of the admission: a row a running plan waits for stands before the position order
        if (!scopeCandidates.isEmpty()) {
            var candidate = scopeCandidates.getFirst().planId();
            if (!request.confirmedOverScope()) {
                return new NeedsConfirmation(candidate);
            }
            plannedStarts.add(candidate);
            return new Started(candidate, true, audit(candidate, true, request.channel(), request.deviceId(),
                    request.at()));
        }
        var answers = new ArrayList<EpicAdmission.Waiting>();
        var covered = new HashSet<String>();
        for (var waiting : decision.waiting()) {
            answers.add(waiting);
            covered.add(waiting.planId());
        }
        for (var row : request.rows()) {
            if (!covered.contains(row.planId())) {
                answers.add(new EpicAdmission.Waiting(row.planId(), EpicLaunchability.WaitReason.HELD, null,
                        "not_staged:" + row.status().wireName()));
            }
        }
        return new NoLaunchable(List.copyOf(answers));
    }

    private AuditEvent audit(String planId, boolean overScope, String channel, @Nullable String deviceId,
            Instant at) {
        var details = new LinkedHashMap<String, Object>();
        details.put(EPIC_ID_ARGUMENT, epicId);
        details.put(PLAN_ID_ARGUMENT, planId);
        details.put("over_scope_start", overScope);
        details.put(CHANNEL_ARGUMENT, channel);
        if (deviceId != null) {
            details.put("device_id", deviceId);
        }
        details.put("at", at.toString());
        return AuditEvent.builder()
                .event(AUDIT_EVENT)
                .category(AuditEvent.CATEGORY_TRANSITION)
                .outcome(AuditEvent.OUTCOME_SUCCEEDED)
                .details(Map.copyOf(details))
                .build();
    }

    private EpicAdmission.Request admissionRequest(List<EpicQueueRow> rows, List<Integer> duplicatePositions,
            EpicSettings settings, EpicLaunchability.Facts facts, Map<String, Set<String>> declaredSurfaces,
            Map<String, EpicAdmission.Footprint> footprints) {
        var effectiveRows = new ArrayList<EpicQueueRow>();
        for (var row : rows) {
            if (plannedStarts.contains(row.planId()) && row.status() == EpicQueueRow.Status.STAGED) {
                effectiveRows.add(row.withStatus(EpicQueueRow.Status.RUNNING, row.updatedAt()));
            } else {
                effectiveRows.add(row);
            }
        }
        return EpicAdmission.Request.builder()
                .rows(effectiveRows)
                .duplicatePositions(duplicatePositions)
                .settings(settings)
                .launchFacts(facts.withExistingPlanIds(plannedStarts))
                .declaredSurfaces(declaredSurfaces)
                .footprints(footprints)
                .build();
    }
}
