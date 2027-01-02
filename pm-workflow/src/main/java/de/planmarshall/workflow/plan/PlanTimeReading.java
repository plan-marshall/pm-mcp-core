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

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.spi.HoldIntervals.HoldInterval;
import de.planmarshall.core.store.CiWaitRecord;
import de.planmarshall.core.store.FollowUpRecord;
import de.planmarshall.core.store.HoldWaitRows;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.PauseSlices;
import de.planmarshall.core.store.PlanHistoryLine;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.ReplanRecord;
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.core.store.WaitRow;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatus.PendingCondition;
import de.planmarshall.workflow.plan.PlanTime.Now;
import de.planmarshall.workflow.plan.PlanTime.OpenWait;
import de.planmarshall.workflow.plan.PlanTime.PhaseTime;
import de.planmarshall.workflow.plan.PlanTime.ReasonTime;
import de.planmarshall.workflow.plan.PlanTime.Span;
import de.planmarshall.workflow.plan.PlanTime.Subject;
import de.planmarshall.workflow.plan.PlanTime.Subject.Kind;
import de.planmarshall.workflow.plan.TimePieces.Covered;
import de.planmarshall.workflow.plan.TimePieces.Interval;
import de.planmarshall.workflow.plan.TimePieces.Unrecorded;

/**
 * One reading of a plan's records for {@link PlanTime}.
 * <p>
 * A closed wait is its row. A wait that is open, and one the end of the plan cut off, has no row and is taken from the
 * state it stands in. A state the plan left whose wait has no row is a wait nobody recorded. The engine closes its row
 * when it leaves the state and stamps the lines of the history at the end of that advance, so what lies between the end
 * of such a row and the next line is the runtime's work. A row of another writer can end before its state was left, so
 * what it does not cover stays unmeasured.
 * <p>
 * The engine records a state's wait under the reason the state tells, so a row is the engine's only where it begins
 * with the state and names that reason. A composite state that runs several jobs
 * ({@link StateWaits.StateWait#severalJobs}) has no writer: a row another writer adds for one of its jobs covers that
 * job, and the rest of the state stays unmeasured. While such a state is open it counts from the start of the job that
 * runs in it, and the time before that job is unmeasured; so does a state that tells its reason by its running job.
 * <p>
 * A breach raised after the end of the plan lies behind its span and gives no wait. A hold that stops nothing and a
 * condition the server remedies by itself are no waits either: what needs the operator shows the first, and the time of
 * the second keeps the group of what lies under it.
 *
 * @since 0.1
 */
final class PlanTimeReading {

    private static final String INTEGRITY_BREACH = "integrity_breach";
    private static final String CONDITION = "condition";

    /** The reasons the engine itself records, for the whole time between entering and leaving a state. */
    private static final Set<WaitReason> ENGINE_REASONS = Collections.unmodifiableSet(EnumSet.of(
            WaitReason.OPERATOR_WAIT, WaitReason.MODEL_JOB, WaitReason.BUILD, WaitReason.GIT,
            WaitReason.SERVER_RETRY));

    private final PlanTime.Inputs inputs;
    private final WorkflowStatus status;
    private final boolean ended;
    private final Instant end;
    private final Interval span;
    private final List<PlanHistoryLine> history;
    private final List<Rest> rests;

    PlanTimeReading(PlanTime.Inputs inputs) {
        this.inputs = inputs;
        this.status = inputs.status();
        this.ended = WorkflowStatus.TERMINAL_PHASES.contains(status.phase());
        this.end = ended ? status.phaseEnteredAt() : inputs.asOf();
        this.span = Interval.of(status.createdAt(), end);
        this.history = inputs.history().stream()
                .sorted(Comparator.comparingLong(PlanHistoryLine::seq))
                .toList();
        this.rests = readRests();
    }

    /**
     * The time the plan stood in one state.
     *
     * @param entered the line that entered the state
     * @param left    the instant it was left; {@code null} while it is the plan's state, or when the end cut it off
     * @param awaits  what the state waits for
     */
    private record Rest(PlanHistoryLine entered, @Nullable Instant left, StateWaits.StateWait awaits) {

        String nodeId() {
            return PlanProcessTree.nodeId(entered.callerPath(), entered.node());
        }
    }

    /**
     * A wait without a row that counts up to the end of the span.
     *
     * @param reason  the reason
     * @param since   the instant it began
     * @param subject what the plan waits for
     */
    private record Standing(WaitReason reason, Instant since, Subject subject) {
    }

    PlanTime time() {
        var standing = standing();
        var slept = slept();
        var covered = new ArrayList<Covered>();
        inputs.waitRows().forEach(row -> covered.add(new Covered(intervalOf(row), TimeGroup.of(row.waitReason()))));
        slept.forEach(interval -> covered.add(new Covered(interval, TimeGroup.ASLEEP)));
        standing.forEach(wait -> awake(wait)
                .forEach(interval -> covered.add(new Covered(interval, TimeGroup.of(wait.reason())))));
        var pieces = TimePieces.cut(span, covered, unrecorded(), queued(standing).orElse(null));
        return PlanTime.builder()
                .span(Span.builder()
                        .startedAt(status.createdAt())
                        .endedAt(ended ? end : null)
                        .asOf(inputs.asOf())
                        .total(Duration.ofMillis(span.length()))
                        .build())
                .now(now().orElse(null))
                .split(pieces.split(List.of(span)))
                .reasons(reasonTimes(standing, slept))
                .phases(phaseTimes(pieces))
                .operator(pieces.of(TimeGroup.OPERATOR))
                .build();
    }

    Optional<Now> now() {
        if (ended) {
            return Optional.empty();
        }
        var entered = currentLine();
        var callers = status.callStack().stream().map(WorkflowStatus.CallFrame::callerStateId).toList();
        var waits = new ArrayList<OpenWait>();
        standing().stream()
                .sorted(Comparator.comparing((Standing wait) -> TimeGroup.of(wait.reason()))
                        .thenComparing(Standing::since))
                .forEach(wait -> waits.addAll(openWaits(wait)));
        return Optional.of(Now.builder()
                .nodeId(PlanProcessTree.nodeId(callers, status.state()))
                .enteredAt(entered.map(PlanHistoryLine::at).orElse(null))
                .unmeasured(waits.isEmpty() && openRest().isPresent())
                .waits(waits)
                .build());
    }

    /** @return the open waits a standing wait is shown as: one, or one per awaited reviewer where they are known */
    private List<OpenWait> openWaits(Standing wait) {
        if (wait.reason() != WaitReason.REVIEW_BOT_WINDOW || inputs.awaitedReviewers().isEmpty()) {
            return List.of(openWait(wait, wait.subject()));
        }
        return inputs.awaitedReviewers().stream()
                .map(name -> openWait(wait, Subject.named(Kind.REVIEWER, name)))
                .toList();
    }

    /** @return the last line that entered the state the status names */
    private Optional<PlanHistoryLine> currentLine() {
        var callPath = status.callStack().stream().map(WorkflowStatus.CallFrame::subworkflowId).toList();
        return history.reversed().stream()
                .filter(line -> line.event() == PlanHistoryLine.Event.ENTERED && line.node().equals(status.state())
                        && line.callPath().equals(callPath))
                .findFirst();
    }

    private List<Rest> readRests() {
        var found = new ArrayList<Rest>();
        PlanHistoryLine open = null;
        for (var line : history) {
            if (open != null && ends(open, line)) {
                found.add(new Rest(open, line.at(), inputs.stateWaits().of(open)));
                open = null;
            }
            if (line.event() == PlanHistoryLine.Event.ENTERED) {
                open = line;
            }
        }
        if (open != null) {
            found.add(new Rest(open, null, inputs.stateWaits().of(open)));
        }
        return List.copyOf(found);
    }

    private static boolean ends(PlanHistoryLine open, PlanHistoryLine line) {
        return line.event() == PlanHistoryLine.Event.ENTERED || line.event() == PlanHistoryLine.Event.LEFT
                && line.node().equals(open.node()) && line.callPath().equals(open.callPath());
    }

    /** @return the waits that have no row because they are open, or because the end of the plan cut them off */
    private List<Standing> standing() {
        var waits = new ArrayList<Standing>();
        openRest().ifPresent(rest -> reasonOf(rest).ifPresent(reason -> sinceOf(rest)
                .ifPresent(since -> waits.add(new Standing(reason, since, subjectOf(reason))))));
        status.pauseRecord().map(PlanPauseRecord::reachedAt)
                .ifPresent(reached -> waits.add(new Standing(WaitReason.PAUSED, reached,
                        Subject.at(Kind.PLAN, planPath()))));
        status.condition().filter(condition -> INTEGRITY_BREACH.equals(condition.kind()))
                .filter(condition -> !ended || condition.raisedAt().isBefore(end))
                .ifPresent(condition -> waits.add(new Standing(WaitReason.INTEGRITY_HOLD, condition.raisedAt(),
                        integrityHold(condition))));
        status.condition().filter(PendingCondition::awaitsOperator)
                .filter(condition -> !ended || condition.raisedAt().isBefore(end))
                .ifPresent(condition -> waits.add(new Standing(WaitReason.CONDITION_HOLD, condition.raisedAt(),
                        conditionHold(condition))));
        openStall().ifPresent(stall -> waits.add(new Standing(WaitReason.STALLED,
                HoldWaitRows.stalledSince(inputs.waitRows(), stall.openedAt()),
                Subject.at(Kind.HOLD, PlanAddresses.hold(planPath(), stall.id())))));
        return List.copyOf(waits);
    }

    private String planPath() {
        return PlanAddresses.plan(Objects.requireNonNull(status.scopeId(), "scopeId"));
    }

    /** @return the integrity hold of the plan; the breach tells its id, as the operator's acts on the hold read it */
    private Subject integrityHold(PendingCondition breach) {
        return Subject.at(Kind.HOLD, PlanAddresses.hold(planPath(), "integrity_hold:" + status.scopeType().wireName()
                + ":" + status.scopeId() + ":" + breach.raisedAt().toEpochMilli()));
    }

    /**
     * @return the hold a condition of the operator is, with its address where an open interval of the plan names it
     */
    private Subject conditionHold(PendingCondition condition) {
        return inputs.holds().stream()
                .filter(interval -> interval.closedAt() == null && names(interval, condition))
                .findFirst()
                .map(interval -> Subject.at(Kind.HOLD, PlanAddresses.hold(planPath(), interval.id())))
                .orElseGet(() -> Subject.of(Kind.HOLD));
    }

    /**
     * @return whether the interval is the hold of the condition: it gives the condition as the reason of a hold, or it
     *         is the condition's own interval, whose reason is the kind of the condition or not recorded
     */
    private static boolean names(HoldInterval interval, PendingCondition condition) {
        var reason = interval.reason();
        return WaitReason.CONDITION_HOLD.wireName().equals(reason) || CONDITION.equals(reason)
                || CONDITION.equals(interval.kind()) && (reason == null || reason.equals(condition.kind()));
    }

    /**
     * @return the stall the running plan is held by; empty when it made progress since the stall was read, and for an
     *         ended plan, whose end wrote the row
     */
    private Optional<HoldInterval> openStall() {
        return inputs.holds().stream()
                .filter(interval -> !ended && interval.closedAt() == null && isStall(interval))
                .filter(interval -> interval.openedAt().toEpochMilli() == status.updatedAt().toEpochMilli())
                .findFirst();
    }

    private static boolean isStall(HoldInterval interval) {
        return WaitReason.STALLED.wireName().equals(interval.reason());
    }

    private Optional<Rest> openRest() {
        return rests.isEmpty() ? Optional.empty()
                : Optional.of(rests.getLast()).filter(rest -> rest.left() == null && rest.awaits().waits());
    }

    /** @return whether the wait of the open state is that of the job that runs in it, not of the state as a whole */
    private static boolean isToldByItsJob(Rest rest) {
        return rest.awaits().severalJobs() || rest.awaits().reason() == null;
    }

    /**
     * @return the instant an open wait counts from: the entry of its state, and for a state told by its job the start of
     *         the job that runs in it, never before the entry; empty for such a state in which no job runs
     */
    private Optional<Instant> sinceOf(Rest rest) {
        var entered = rest.entered().at();
        if (!isToldByItsJob(rest)) {
            return Optional.of(entered);
        }
        return runningJob().map(WorkflowStatus.JobEntry::startedAt)
                .map(started -> started.isBefore(entered) ? entered : started);
    }

    /** @return the reason the state tells, else the kind of the job that runs in it now */
    private Optional<WaitReason> reasonOf(Rest rest) {
        return Optional.ofNullable(rest.awaits().reason()).or(() -> runningJob().map(WorkflowStatus.JobEntry::kind)
                .map(kind -> switch (kind) {
                    case "git" -> WaitReason.GIT;
                    case "ci" -> WaitReason.CI;
                    default -> WaitReason.BUILD;
                }));
    }

    private Optional<WorkflowStatus.JobEntry> runningJob() {
        return status.activeJobs().values().stream()
                .filter(job -> "queued".equals(job.status()) || "running".equals(job.status()))
                .min(Comparator.comparing(WorkflowStatus.JobEntry::startedAt));
    }

    /** The binding of a composite job state names the state itself and no job, so its running job is asked for. */
    private Subject subjectOf(WaitReason reason) {
        var known = switch (reason) {
            case BUILD, GIT, CI -> status.activeJobBinding().filter(job -> !job.jobId().equals(job.stateId()))
                    .map(_ -> Subject.of(Kind.JOB))
                    .or(() -> runningJob().map(_ -> Subject.of(Kind.JOB)));
            case MODEL_JOB -> status.activeTasks().values().stream()
                    .filter(task -> !"ended".equals(task.state()))
                    .map(task -> Subject.at(Kind.TASK, PlanAddresses.task(planPath(), task.queueTaskId())))
                    .findFirst();
            case OPERATOR_WAIT -> status.waiverRequests().stream()
                    .filter(request -> request.outcome() == null)
                    .map(request -> Subject.at(Kind.DECISION,
                            PlanAddresses.waiverRequest(planPath(), request.requestId())))
                    .findFirst();
            case PREREQUISITE -> prerequisite().map(this::prerequisiteSubject);
            case MERGE_MUTEX -> Optional.of(Subject.of(Kind.LEASE));
            default -> Optional.<Subject>empty();
        };
        return known.orElseGet(() -> Subject.of(Kind.STATE));
    }

    /** The record of a prerequisite holds the number of a pull request and no link to it. */
    private Subject prerequisiteSubject(ReplanRecord.Prerequisite wanted) {
        return switch (wanted.kind()) {
            case PULL_REQUEST -> Subject.named(Kind.PR, wanted.ref());
            case PLAN -> Subject.at(Kind.PLAN, PlanAddresses.plan(wanted.ref()));
            case FOLLOW_UP -> Subject.named(Kind.PLAN, status.followUps().stream()
                    .filter(followUp -> followUp.followUpId().equals(wanted.ref()))
                    .map(FollowUpRecord::title)
                    .findFirst().orElse(wanted.ref()));
        };
    }

    private Optional<ReplanRecord.Prerequisite> prerequisite() {
        return status.replans().isEmpty() ? Optional.empty()
                : Optional.ofNullable(status.replans().getLast().prerequisite());
    }

    private OpenWait openWait(Standing wait, Subject subject) {
        var watched = status.ciWait(status.state()).filter(_ -> isWatched(wait.reason()));
        Duration expected = watched.map(CiWaitRecord::expectedDuration).orElse(null);
        if (wait.reason() == WaitReason.PREREQUISITE) {
            expected = prerequisite().map(wanted -> Duration.between(wanted.waitStartedAt(), wanted.deadlineAt()))
                    .orElse(null);
        }
        return OpenWait.builder()
                .group(TimeGroup.of(wait.reason()))
                .reason(wait.reason().wireName())
                .since(wait.since())
                .expected(expected)
                .lastChange(watched.map(CiWaitRecord::lastObservedChange).orElse(null))
                .subject(subject)
                .build();
    }

    private static boolean isWatched(WaitReason reason) {
        return TimeGroup.of(reason) == TimeGroup.EXTERNAL;
    }

    private List<Unrecorded> unrecorded() {
        if (history.isEmpty()) {
            return List.of(new Unrecorded(span, null, status.state()));
        }
        var found = new ArrayList<Unrecorded>();
        for (var rest : rests) {
            var left = rest.left();
            if (rest.awaits().waits() && left != null && !isRecorded(rest)) {
                found.add(new Unrecorded(Interval.of(rest.entered().at(), left), rest.awaits().reason(), rest.nodeId()));
            }
        }
        openRest().filter(PlanTimeReading::isToldByItsJob)
                .ifPresent(rest -> found.add(new Unrecorded(Interval.of(rest.entered().at(), end),
                        rest.awaits().reason(), rest.nodeId())));
        return found;
    }

    /**
     * @return whether the engine recorded the wait: the state is one it writes a row for, and a row of the reason the
     *         state tells begins with the state, or behind the sleep of the machine that lay over the entry
     */
    private boolean isRecorded(Rest rest) {
        if (rest.awaits().severalJobs()) {
            return false;
        }
        var told = rest.awaits().reason();
        var enteredAt = rest.entered().at().toEpochMilli();
        var beginnings = new HashSet<Long>();
        beginnings.add(enteredAt);
        inputs.waitRows().stream()
                .filter(row -> row.waitReason() == WaitReason.ASLEEP)
                .map(PlanTimeReading::intervalOf)
                .filter(sleep -> sleep.from() == enteredAt)
                .forEach(sleep -> beginnings.add(sleep.to()));
        return inputs.waitRows().stream()
                .filter(row -> ENGINE_REASONS.contains(row.waitReason()))
                .filter(row -> told == null || row.waitReason() == told)
                .anyMatch(row -> beginnings.contains(row.startedAt().toEpochMilli()));
    }

    /** @return the time the machine slept in the span, from the rows and from the spans the runtime still keeps */
    private List<Interval> slept() {
        var found = new ArrayList<Interval>();
        inputs.waitRows().stream().filter(row -> row.waitReason() == WaitReason.ASLEEP)
                .forEach(row -> found.add(intervalOf(row).clipped(span)));
        inputs.sleepSpans().forEach(sleep -> found.add(Interval.of(sleep.start(), sleep.end()).clipped(span)));
        return TimePieces.union(found);
    }

    private static Interval intervalOf(WaitRow row) {
        var from = row.startedAt().toEpochMilli();
        return new Interval(from, from + row.durationMs());
    }

    /** @return the intervals of a standing wait in which the machine was awake, as its rows will name them */
    private List<Interval> awake(Standing wait) {
        return PauseSlices.derive(wait.since(), end, wait.reason(), wait.reason().deliberate(), inputs.sleepSpans())
                .stream()
                .filter(slice -> slice.waitReason() == wait.reason())
                .map(slice -> new Interval(slice.startedAt().toEpochMilli(),
                        slice.startedAt().toEpochMilli() + slice.durationMs()))
                .toList();
    }

    private List<ReasonTime> reasonTimes(List<Standing> standing, List<Interval> slept) {
        var times = new ArrayList<ReasonTime>();
        for (var reason : WaitReason.values()) {
            var intervals = new ArrayList<Interval>();
            var count = 0;
            if (reason == WaitReason.ASLEEP) {
                intervals.addAll(slept);
                count = slept.size();
            } else {
                var rows = inputs.waitRows().stream().filter(row -> row.waitReason() == reason)
                        .map(PlanTimeReading::intervalOf).toList();
                var open = standing.stream().filter(wait -> wait.reason() == reason).toList();
                intervals.addAll(rows);
                open.forEach(wait -> intervals.addAll(awake(wait)));
                count = waitsOf(rows) + (int) open.stream().filter(wait -> !continuesARow(wait)).count();
            }
            if (count > 0) {
                times.add(new ReasonTime(reason, Duration.ofMillis(
                        intervals.stream().mapToLong(interval -> interval.clipped(span).length()).sum()), count));
            }
        }
        return times;
    }

    /** @return whether the open wait is a stall a part of which is recorded, which makes one wait of both */
    private boolean continuesARow(Standing wait) {
        return wait.reason() == WaitReason.STALLED
                && inputs.waitRows().stream().anyMatch(row -> HoldWaitRows.isOfStall(row, status.updatedAt()));
    }

    /** @return the number of waits the rows of one reason record; the rows on both sides of a sleep are one wait */
    private int waitsOf(List<Interval> rows) {
        var ends = new HashSet<Long>();
        rows.forEach(row -> ends.add(row.to()));
        var continued = inputs.waitRows().stream()
                .filter(row -> row.waitReason() == WaitReason.ASLEEP)
                .map(PlanTimeReading::intervalOf)
                .filter(sleep -> ends.contains(sleep.from()))
                .map(Interval::to)
                .distinct()
                .filter(woke -> rows.stream().anyMatch(row -> row.from() == woke))
                .count();
        return rows.size() - (int) continued;
    }

    private List<PhaseTime> phaseTimes(TimePieces pieces) {
        var windows = new EnumMap<MetricsRow.Phase, List<Interval>>(MetricsRow.Phase.class);
        for (var window : phaseWindows()) {
            window.phase().ifPresent(phase -> windows.computeIfAbsent(phase, _ -> new ArrayList<>())
                    .add(window.interval()));
        }
        return windows.entrySet().stream()
                .map(entry -> PhaseTime.builder()
                        .phase(entry.getKey())
                        .runs(entry.getValue().size())
                        .total(Duration.ofMillis(entry.getValue().stream().mapToLong(Interval::length).sum()))
                        .split(pieces.split(entry.getValue()))
                        .build())
                .toList();
    }

    private record PhaseWindow(String name, Interval interval) {

        Optional<MetricsRow.Phase> phase() {
            return MetricsRow.Phase.fromWireName(name);
        }
    }

    /** @return the runs of the phases, contiguous over the span: the first from its start, the last up to its end */
    private List<PhaseWindow> phaseWindows() {
        var windows = new ArrayList<PhaseWindow>();
        String phase = null;
        var from = span.from();
        for (var line : history) {
            var next = line.phaseValue().orElse(phase);
            if (next != null && !next.equals(phase)) {
                if (phase != null) {
                    var to = Math.clamp(line.at().toEpochMilli(), from, span.to());
                    windows.add(new PhaseWindow(phase, new Interval(from, to)));
                    from = to;
                }
                phase = next;
            }
        }
        if (phase != null) {
            windows.add(new PhaseWindow(phase, new Interval(from, span.to())));
        }
        return windows;
    }

    /**
     * @param standing the waits without a row
     * @return the time a model task stood in the queue without an attempt; empty when a model wait of the plan has no
     *         queue record left
     */
    private Optional<List<Interval>> queued(List<Standing> standing) {
        var modelWaits = new ArrayList<Interval>();
        inputs.waitRows().stream().filter(row -> row.waitReason() == WaitReason.MODEL_JOB)
                .forEach(row -> modelWaits.add(intervalOf(row)));
        standing.stream().filter(wait -> wait.reason() == WaitReason.MODEL_JOB)
                .forEach(wait -> modelWaits.addAll(awake(wait)));
        var lives = inputs.queueTasks().stream().map(this::lifeOf).toList();
        var recorded = modelWaits.stream().map(wait -> wait.clipped(span)).filter(wait -> wait.length() > 0)
                .allMatch(wait -> lives.stream().anyMatch(wait::overlaps));
        if (!recorded) {
            return Optional.empty();
        }
        var waiting = new ArrayList<Interval>();
        inputs.queueTasks().forEach(task -> waiting.addAll(queuedOf(task)));
        return Optional.of(TimePieces.union(waiting));
    }

    private Interval lifeOf(QueueTaskRecord task) {
        var closed = task.closedAt();
        return Interval.of(task.createdAt(), closed == null ? end : closed);
    }

    private List<Interval> queuedOf(QueueTaskRecord task) {
        var life = lifeOf(task);
        var waiting = new ArrayList<Interval>();
        var from = life.from();
        for (var attempt : task.attempts()) {
            var offered = attempt.offeredAt().toEpochMilli();
            if (offered > from) {
                waiting.add(new Interval(from, offered));
            }
            var endedAt = attempt.endedAt();
            from = Math.max(from, endedAt == null ? life.to() : endedAt.toEpochMilli());
        }
        if (life.to() > from) {
            waiting.add(new Interval(from, life.to()));
        }
        return waiting;
    }
}
