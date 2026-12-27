/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.HoldIntervals.HoldInterval;
import de.planmarshall.core.store.DecisionBlocks;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicRegisterItem;
import de.planmarshall.core.store.EpicSettingsStore;
import de.planmarshall.core.store.NarrativeLine;
import de.planmarshall.core.store.NarrativeLine.Key;
import de.planmarshall.core.store.NarrativeLine.Ref;
import de.planmarshall.core.store.PlanHistoryLine;
import de.planmarshall.core.store.PlanOutcome;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.ReplanRecord;
import de.planmarshall.core.store.ReplanTrigger;
import de.planmarshall.core.store.ReviewDraft;
import de.planmarshall.core.store.SourceManifest;
import de.planmarshall.core.store.WaiverRecord;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.workflow.ast.Phase;
import de.planmarshall.workflow.finalize.PullRequestObservation;
import de.planmarshall.workflow.plan.CompositionEvent;
import de.planmarshall.workflow.plan.CompositionRecord;

/**
 * Derives the lines of a subject's narrative from its events (State Catalogue § The Subject's Narrative): every key of
 * the closed catalogue has exactly one function here, and an event that is not in the catalogue yields no line.
 * <p>
 * The functions are pure, and read two kinds of events. A record that carries the instant of its event and lasts (a
 * plan's history, its compositions, questions and waivers, a hold's interval, an epic's rows and register) gives the
 * same lines whenever it is read. A change no lasting record dates (a task's end, a pull request's state, the pause of
 * a plan and its start, a re-planning trigger, the automatic mode, a review's disposition, an entry's sources) is given
 * as the state before and after it, and its caller derives the line where the change is made and keeps it.
 * <p>
 * The pause and the pending trigger stand in the plan's status with their instants, but only until the start and the
 * end of the re-planning unit clear them: read from the status later, their lines would be gone, so they are of the
 * second kind.
 * <p>
 * An argument is always an id, a number or a closed value. Where a record holds a text at that place (the reason of a
 * waiver, the verdict on a source, the statement of a finding), the line names the id or the kind instead.
 *
 * @since 0.1
 */
@UtilityClass
public class NarrativeLines {

    private static final String PLAN = "plan";

    private static final String CHANNEL = "channel";

    private static final String REASON = "reason";

    private static final String OUTCOME = "outcome";

    private static final String AT = "at";

    private static final String AFTER = "after";

    private static final String SOURCE = "source";

    /** The form of a reason that is a code of the server. */
    private static final Pattern REASON_CODE = Pattern.compile("[a-z][a-z0-9_]*+");

    /**
     * {@code phase_changed}: the plan entered a phase. A state entered within the phase, a state left, a call and a
     * return tell nothing.
     *
     * @param history the plan's history, in its order
     * @return the lines, in the order of the history
     */
    public static List<NarrativeLine> phases(List<PlanHistoryLine> history) {
        var lines = new ArrayList<NarrativeLine>();
        @Nullable Phase current = null;
        for (var event : history) {
            if (event.event() != PlanHistoryLine.Event.ENTERED) {
                continue;
            }
            var entered = Arrays.stream(Phase.values()).filter(phase -> phase.wireName().equals(event.phase()))
                    .findFirst();
            if (entered.isPresent() && entered.get() != current) {
                current = entered.get();
                lines.add(NarrativeLine.of(Key.PHASE_CHANGED, event.at(),
                        Map.of("phase", current.callStateId().substring(Phase.CALL_STATE_PREFIX.length()))));
            }
        }
        return List.copyOf(lines);
    }

    /**
     * {@code version_changed}: a composed instance version is in force, with what composed it: a revision from a chat,
     * another re-planning, or any other composition. An attempt that composed no version tells nothing.
     *
     * @param compositions the plan's composition log
     * @param replans      the plan's re-planning records, which name the chat a version came from
     * @return the lines, in the order of the log
     */
    public static List<NarrativeLine> versions(List<CompositionRecord> compositions, List<ReplanRecord> replans) {
        var lines = new ArrayList<NarrativeLine>();
        for (var composition : compositions) {
            var version = composition.version();
            if (version != null) {
                lines.add(NarrativeLine.of(Key.VERSION_CHANGED, composition.recordedAt(),
                        Map.of("version", version.toString(), "cause", cause(composition, version, replans))));
            }
        }
        return List.copyOf(lines);
    }

    private static String cause(CompositionRecord composition, Integer version, List<ReplanRecord> replans) {
        if (composition.event() != CompositionEvent.REPLAN) {
            return "other";
        }
        return replans.stream().anyMatch(replan -> version.equals(replan.instanceVersion()) && replan.chat() != null)
                ? "chat" : "replan";
    }

    /**
     * {@code task_ended}: a plan task is done or infeasible. A task that starts, waits or is removed tells nothing; the
     * catalogue's outcome {@code failed} has no status of a plan task.
     *
     * @param before the task before the change
     * @param after  the task after it
     * @param at     the instant of the change
     * @return the line; empty where the task did not end with this change
     */
    public static Optional<NarrativeLine> taskEnded(PlanTaskRecord before, PlanTaskRecord after, Instant at) {
        Objects.requireNonNull(after, AFTER);
        if (before.status() == after.status()) {
            return Optional.empty();
        }
        var outcome = switch (after.status()) {
            case COMPLETED -> "done";
            case INFEASIBLE -> "infeasible";
            case PENDING, IN_PROGRESS, REMOVED -> null;
        };
        return Optional.ofNullable(outcome).map(ended -> NarrativeLine.of(Key.TASK_ENDED, at,
                Map.of("task_id", after.taskId(), OUTCOME, ended), new Ref(Ref.Kind.TASK, after.taskId())));
    }

    /**
     * {@code decision_opened}, {@code decision_answered}, {@code decision_closed}: a decision of the subject, named by
     * the first question of its set, which is its address. The revision, adjudication and delivery of a question tell
     * nothing, nor do the further questions of the set.
     *
     * @param questions the subject's question log, in its order
     * @param scope     the kind of the scope that asked: what a question of the scope itself blocks, while one of a
     *                  plan task blocks that task
     * @return the lines, in the order of the log
     */
    public static List<NarrativeLine> decisions(List<QuestionRecord> questions, DecisionBlocks.ScopeKind scope) {
        Objects.requireNonNull(scope, "scope");
        var addresses = new LinkedHashSet<String>();
        var lines = new ArrayList<NarrativeLine>();
        for (var question : questions) {
            var id = question.questionId();
            if (question.event() == QuestionEvent.ASKED
                    && (question.questionSet() == null || id.equals(question.questionSet()))) {
                addresses.add(id);
            }
            if (addresses.contains(id)) {
                decision(question, scope).ifPresent(lines::add);
            }
        }
        return List.copyOf(lines);
    }

    private static Optional<NarrativeLine> decision(QuestionRecord question, DecisionBlocks.ScopeKind scope) {
        var id = question.questionId();
        var args = new HashMap<>(Map.of("id", id));
        var key = switch (question.event()) {
            case ASKED -> {
                args.put("blocks", question.planTaskId() == null
                        ? scope.block().wireName() : DecisionBlocks.TASK.wireName());
                yield Key.DECISION_OPENED;
            }
            case ANSWERED -> {
                args.put(CHANNEL, Objects.requireNonNull(question.channel(), CHANNEL).wireName());
                putDevice(args, question.deviceId());
                yield Key.DECISION_ANSWERED;
            }
            case WITHDRAWN, CANCELLED -> {
                args.put(REASON, codeOr(question.reason(), question.event().wireName()));
                yield Key.DECISION_CLOSED;
            }
            case REVISED, ADJUDICATED, DELIVERED -> null;
        };
        return Optional.ofNullable(key).map(told -> NarrativeLine.of(told, question.at(), args,
                new Ref(Ref.Kind.DECISION, id)));
    }

    /**
     * {@code hold_opened}, {@code hold_cleared}: a hold or condition of the subject.
     *
     * @param holds the intervals of the subject's holds
     * @return the opening of each and, where it has closed, its clearing
     */
    public static List<NarrativeLine> holds(List<HoldInterval> holds) {
        var lines = new ArrayList<NarrativeLine>();
        for (var hold : holds) {
            var args = Map.of(REASON, codeOr(hold.reason(), hold.kind()));
            var refs = NarrativeLine.isValue(hold.id()) ? new Ref[]{new Ref(Ref.Kind.HOLD, hold.id())} : new Ref[0];
            lines.add(NarrativeLine.of(Key.HOLD_OPENED, hold.openedAt(), args, refs));
            if (hold.closedAt() != null) {
                lines.add(NarrativeLine.of(Key.HOLD_CLEARED, hold.closedAt(), args, refs));
            }
        }
        return List.copyOf(lines);
    }

    /**
     * {@code waiver_granted}, {@code waiver_revoked}: a waiver of the plan, named by its gate. A revocation names the
     * gate of the waiver it revokes; the operator's reason is a text and is not told.
     *
     * @param waivers the plan's waiver log, in its order
     * @return the lines, in the order of the log
     */
    public static List<NarrativeLine> waivers(List<WaiverRecord> waivers) {
        var gates = new HashMap<String, String>();
        var lines = new ArrayList<NarrativeLine>();
        for (var waiver : waivers) {
            var granted = waiver.event() == WaiverRecord.Event.WAIVED;
            if (granted) {
                gates.put(waiver.waiverId(), valueOr(waiver.gate(), waiver.waiverId()));
            }
            lines.add(NarrativeLine.of(granted ? Key.WAIVER_GRANTED : Key.WAIVER_REVOKED, waiver.at(),
                    Map.of("gate", gates.getOrDefault(waiver.waiverId(), waiver.waiverId()))));
        }
        return List.copyOf(lines);
    }

    /**
     * {@code plan_pausing}, {@code plan_paused}: what a change of the plan's status did to the operator's pause. A
     * pause that holds in the moment it was asked for is told as paused alone, and one that was asked for earlier is
     * told as paused when the plan reaches its point.
     * <p>
     * The start clears the pause of the status, so the caller derives these lines with every write of the status and
     * keeps them, as it keeps {@link #started(String, String, String, Instant)}; a pause read from the status later is
     * lost with the start.
     *
     * @param planId the plan
     * @param before the pause of its status before the change; {@code null} where the plan ran
     * @param after  the pause of its status after it; {@code null} where the plan runs
     * @return the lines of what the pause reached with this change; none where it reached nothing new
     */
    public static List<NarrativeLine> paused(String planId, @Nullable PlanPauseRecord before,
            @Nullable PlanPauseRecord after) {
        if (after == null) {
            return List.of();
        }
        var told = before != null && before.requestedAt().equals(after.requestedAt()) ? before : null;
        var plan = new Ref(Ref.Kind.PLAN, planId);
        var lines = new ArrayList<NarrativeLine>();
        var reached = after.reachedAt();
        if (told == null && !after.requestedAt().equals(reached)) {
            lines.add(NarrativeLine.of(Key.PLAN_PAUSING, after.requestedAt(),
                    Map.of(PLAN, planId, "point", after.point()), plan));
        }
        if (reached != null && (told == null || told.reachedAt() == null)) {
            lines.add(NarrativeLine.of(Key.PLAN_PAUSED, reached, act(planId, after.channel(), after.deviceId()),
                    plan));
        }
        return List.copyOf(lines);
    }

    /**
     * {@code plan_started}: the operator started the paused or pausing plan again.
     *
     * @param planId   the plan
     * @param channel  the operator's channel
     * @param deviceId the paired device; {@code null} on the terminal
     * @param at       the instant of the start
     * @return the line
     */
    public static NarrativeLine started(String planId, String channel, @Nullable String deviceId, Instant at) {
        return NarrativeLine.of(Key.PLAN_STARTED, at, act(planId, channel, deviceId),
                new Ref(Ref.Kind.PLAN, planId));
    }

    private static Map<String, String> act(String planId, String channel, @Nullable String deviceId) {
        var args = new HashMap<>(Map.of(PLAN, planId, CHANNEL, channel));
        putDevice(args, deviceId);
        return args;
    }

    /**
     * {@code replan_triggered}: a change of the plan's status raised a re-planning trigger.
     * <p>
     * The end of the re-planning unit clears the pending trigger of the status, and a task that steps out before a
     * decision leaves no record of it, so the caller derives this line with every write of the status and keeps it.
     *
     * @param before the pending trigger of the status before the change; {@code null} where none was pending
     * @param after  the pending trigger of the status after it; {@code null} where none is pending
     * @return the line; empty where the change raised no trigger
     */
    public static Optional<NarrativeLine> triggered(@Nullable ReplanTrigger before, @Nullable ReplanTrigger after) {
        if (after == null || after.equals(before)) {
            return Optional.empty();
        }
        return Optional.of(NarrativeLine.of(Key.REPLAN_TRIGGERED, after.raisedAt(),
                Map.of("trigger", after.kind().wireName())));
    }

    /**
     * {@code replan_triggered} for one write of a plan's status: the trigger that is pending behind it and was not
     * before, and the trigger of every re-planning record the write added that was pending on neither side, because
     * one write can raise a trigger and judge it, and then no status ever shows it pending.
     *
     * @param before the status before the write
     * @param after  the status behind it
     * @return the lines, in the order the triggers were raised; empty where the write raised none
     * @throws NullPointerException if a status is {@code null}
     */
    public static List<NarrativeLine> triggered(WorkflowStatus before, WorkflowStatus after) {
        Objects.requireNonNull(before, "before");
        Objects.requireNonNull(after, "after");
        var pendingBefore = before.pendingReplan().orElse(null);
        var pendingAfter = after.pendingReplan().orElse(null);
        var lines = new ArrayList<NarrativeLine>();
        after.replans().stream().filter(replan -> !before.replans().contains(replan)).map(ReplanRecord::trigger)
                .filter(trigger -> trigger != null && !trigger.equals(pendingBefore) && !trigger.equals(pendingAfter))
                .distinct().forEach(trigger -> triggered(null, trigger).ifPresent(lines::add));
        triggered(pendingBefore, pendingAfter).ifPresent(lines::add);
        return lines.stream().sorted(Comparator.comparing(NarrativeLine::at)).toList();
    }

    /**
     * {@code pr_opened}, {@code pr_merged}, {@code pr_closed}: the state of the plan's pull request changed. A failed
     * read is no state of the pull request and tells nothing.
     *
     * @param before the state before; {@code null} where the plan had no pull request
     * @param after  the state after
     * @param number the number of the pull request
     * @param at     the instant of the change
     * @return the line; empty where the state is the same or unknown
     */
    public static Optional<NarrativeLine> pullRequest(PullRequestObservation.@Nullable State before,
            PullRequestObservation.State after, long number, Instant at) {
        if (before == after) {
            return Optional.empty();
        }
        var key = switch (after) {
            case OPEN -> Key.PR_OPENED;
            case MERGED -> Key.PR_MERGED;
            case CLOSED -> Key.PR_CLOSED;
            case UNAVAILABLE -> null;
        };
        return Optional.ofNullable(key)
                .map(told -> NarrativeLine.of(told, at, Map.of("number", Long.toString(number))));
    }

    /**
     * {@code row_staged}, {@code row_started}, {@code row_landed}, {@code row_failed}, {@code row_cancelled}: the rows
     * of the epic. A row that ends after its start landed or failed, and a failed one names the outcome of its plan,
     * never its own status; a row that ends before its start was cancelled. A row that pauses, is parked, superseded,
     * split, retired, transferred or resolved tells nothing more.
     * <p>
     * A failed row waits for the outcome of its plan, so its line arises only when the row has ended and the outcome
     * is known. It carries the later of the two instants: dated at the row's end alone, it would lie before the point
     * of a reader that read the history between the two, and that reader would never get it.
     *
     * @param rows the rows of the epic's queue
     * @param ends the ends of the ended plans by their ids; a failed row without one is not told yet
     * @return the lines, row by row
     */
    public static List<NarrativeLine> rows(List<EpicQueueRow> rows, Map<String, PlanEnd> ends) {
        var lines = new ArrayList<NarrativeLine>();
        for (var row : rows) {
            lines.add(row(Key.ROW_STAGED, row, row.stagedAt()));
            var startedAt = row.startedAt();
            if (startedAt != null) {
                lines.add(row(Key.ROW_STARTED, row, startedAt));
            }
            switch (row.status()) {
                case MERGED, COMPLETED -> lines.add(row(Key.ROW_LANDED, row, row.updatedAt()));
                case CANCELLED, ABANDONED, RETURNED -> {
                    if (startedAt != null) {
                        failed(row, ends.get(row.planId())).ifPresent(lines::add);
                    } else if (row.status() == EpicQueueRow.Status.CANCELLED) {
                        lines.add(row(Key.ROW_CANCELLED, row, row.updatedAt()));
                    }
                }
                case STAGED, RUNNING, PAUSING, PAUSED, HANDED_BACK, PARKED, SUPERSEDED, SPLIT, RETIRED, TRANSFERRED,
                    RESOLVED -> {
                    // no line of the catalogue
                }
            }
        }
        return List.copyOf(lines);
    }

    private static NarrativeLine row(Key key, EpicQueueRow row, Instant at) {
        return NarrativeLine.of(key, at, Map.of(PLAN, row.planId()), new Ref(Ref.Kind.PLAN, row.planId()));
    }

    private static Optional<NarrativeLine> failed(EpicQueueRow row, @Nullable PlanEnd end) {
        if (end == null) {
            return Optional.empty();
        }
        var at = end.at().isAfter(row.updatedAt()) ? end.at() : row.updatedAt();
        return switch (end.outcome()) {
            case CANCELLED, ABANDONED, ABORTED, RETURNED, HANDED_BACK -> Optional.of(NarrativeLine.of(Key.ROW_FAILED,
                    at, Map.of(PLAN, row.planId(), OUTCOME, end.outcome().wireName()),
                    new Ref(Ref.Kind.PLAN, row.planId())));
            case MERGED, NO_CHANGE, RELEASED -> Optional.empty();
        };
    }

    /**
     * The end of a plan as {@link #rows(List, Map)} reads it: the outcome a failed row names, and the instant from
     * which that outcome is known.
     *
     * @param outcome the outcome of the plan
     * @param at      the instant the outcome was recorded
     * @since 0.1
     */
    public record PlanEnd(PlanOutcome outcome, Instant at) {

        /** @throws NullPointerException if a component is {@code null} */
        public PlanEnd {
            Objects.requireNonNull(outcome, OUTCOME);
            Objects.requireNonNull(at, AT);
        }
    }

    /**
     * {@code auto_changed}: the epic's automatic mode was switched. Another setting tells nothing.
     *
     * @param before the epic's settings before the change
     * @param after  the settings after it
     * @param at     the instant of the change
     * @return the line; empty where the automatic mode is the same
     */
    public static Optional<NarrativeLine> autoChanged(EpicSettingsStore.Settings before,
            EpicSettingsStore.Settings after, Instant at) {
        if (before.autoStart() == after.autoStart()) {
            return Optional.empty();
        }
        return Optional.of(NarrativeLine.of(Key.AUTO_CHANGED, at, Map.of("state", after.autoStart() ? "on" : "off")));
    }

    /**
     * {@code register_added}: a finding or a watch of the epic's register, named by its id and never by its statement.
     *
     * @param items the items of the register
     * @return a line per item at its opening; the later changes of an item tell nothing
     */
    public static List<NarrativeLine> registered(List<EpicRegisterItem> items) {
        return items.stream().map(item -> NarrativeLine.of(Key.REGISTER_ADDED, item.openedAt(),
                Map.of("kind", item.register() == EpicRegisterItem.Register.WATCHES ? "watch" : "finding", "item",
                        item.itemId()))).toList();
    }

    /**
     * {@code item_disposed}: an item of the epic's review took a disposition outside a chat. A disposition a chat led
     * to is the chat's own event and tells nothing, nor does the withdrawal of one.
     *
     * @param before the review before the change; {@code null} where there was none
     * @param after  the review after it, whose instant is the line's
     * @return the lines, in the order of the review
     */
    public static List<NarrativeLine> disposed(@Nullable ReviewDraft before, ReviewDraft after) {
        Objects.requireNonNull(after, AFTER);
        var lines = new ArrayList<NarrativeLine>();
        for (var item : after.items()) {
            var disposition = item.disposition();
            var earlier = before == null ? null
                    : before.item(item.itemId()).map(ReviewDraft.Item::disposition).orElse(null);
            if (disposition != null && item.origin() == null && !disposition.equals(earlier)) {
                lines.add(NarrativeLine.of(Key.ITEM_DISPOSED, after.updatedAt(),
                        Map.of("item", item.itemId(), "disposition", disposition.kind().wireName())));
            }
        }
        return List.copyOf(lines);
    }

    /**
     * {@code source_added}, {@code source_removed}, {@code source_flagged}: the sources of an entry. A source is named
     * by its id, a flagged one by its id and kind, since its reference and the verdict's reason are untrusted.
     *
     * @param before the entry's sources before the change; {@code null} where it had none
     * @param after  the sources after it
     * @param at     the instant of the change
     * @return the lines: what was added and flagged in the order of the entry, then what was removed
     */
    public static List<NarrativeLine> sources(@Nullable SourceManifest before, SourceManifest after, Instant at) {
        Objects.requireNonNull(at, AT);
        var earlier = new HashMap<String, SourceManifest.Source>();
        if (before != null) {
            before.sources().forEach(source -> earlier.put(source.sourceId(), source));
        }
        var lines = new ArrayList<NarrativeLine>();
        for (var source : after.sources()) {
            var known = earlier.remove(source.sourceId());
            if (known == null) {
                lines.add(NarrativeLine.of(Key.SOURCE_ADDED, source.addedAt(), Map.of(SOURCE, source.sourceId())));
            }
            if (source.verdict() == SourceManifest.Verdict.SUSPICIOUS
                    && (known == null || known.verdict() != SourceManifest.Verdict.SUSPICIOUS)) {
                lines.add(NarrativeLine.of(Key.SOURCE_FLAGGED, at,
                        Map.of(SOURCE, source.sourceId(), REASON, source.kind().wireName())));
            }
        }
        if (before != null) {
            before.sources().stream().filter(source -> earlier.containsKey(source.sourceId()))
                    .forEach(source -> lines.add(NarrativeLine.of(Key.SOURCE_REMOVED, at,
                            Map.of(SOURCE, source.sourceId()))));
        }
        return List.copyOf(lines);
    }

    private static void putDevice(Map<String, String> args, @Nullable String deviceId) {
        if (deviceId != null) {
            args.put("device", deviceId);
        }
    }

    /** @return the reason where it is a code, else what names the same event: words joined by marks are no code */
    private static String codeOr(@Nullable String reason, String other) {
        return reason != null && REASON_CODE.matcher(reason).matches() ? valueOr(reason, other) : other;
    }

    /** @return the value where a line can carry it, else what names the same event without a text */
    private static String valueOr(@Nullable String value, String other) {
        return value != null && NarrativeLine.isValue(value) ? value : other;
    }
}
