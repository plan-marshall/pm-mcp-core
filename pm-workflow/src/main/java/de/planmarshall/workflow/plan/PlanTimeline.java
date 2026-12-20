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
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.spi.HoldIntervals;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.PlanHistoryLine;
import de.planmarshall.core.store.WaitRow;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The plan's timeline: one merged list of everything that happened in the plan, derived on read from its history,
 * step firings, job records, queue task attempts, wait rows and hold intervals, paged by cursor. It keeps no store and
 * never reads the audit log.
 *
 * @since 0.1
 */
public final class PlanTimeline {

    private final List<Entry> entries;

    private PlanTimeline(List<Entry> entries) {
        this.entries = List.copyOf(entries);
    }

    /**
     * @return every entry, in time order
     */
    public List<Entry> entries() {
        return entries;
    }

    /**
     * @param cursor the last sequence the client saw; 0 for the whole timeline
     * @param limit  the largest number of entries a page holds, at least 1
     * @return the page after the cursor
     */
    public Page page(long cursor, int limit) {
        if (cursor < 0) {
            throw new IllegalArgumentException("the cursor is not negative: " + cursor);
        }
        if (limit < 1) {
            throw new IllegalArgumentException("the page limit is at least 1: " + limit);
        }
        var after = entries.stream().filter(entry -> entry.seq() > cursor).toList();
        var page = after.stream().limit(limit).toList();
        var nextCursor = page.isEmpty() ? cursor : page.getLast().seq();
        return new Page(page, nextCursor, page.size() == after.size());
    }

    /**
     * One entry of the plan's timeline.
     *
     * @param seq           the stable sequence, from 1
     * @param at            the instant it happened
     * @param kind          the kind of entry
     * @param nodeId        the node id where it has one; {@code null} otherwise
     * @param transactionId the transaction id where it has one; {@code null} otherwise
     * @param jobId         the job id where it has one; {@code null} otherwise
     * @param queueTaskId   the queue task id where it has one; {@code null} otherwise
     * @param generationId  the worker generation id where it has one; {@code null} otherwise
     * @param outcome       the outcome where it has one; {@code null} otherwise
     * @param reason        the reason where it has one; {@code null} otherwise
     * @param durationMs    the measured duration in milliseconds; {@code null} when none
     * @param budgetSeconds the job's budget in seconds; {@code null} otherwise
     * @param stepId        the step id of a step firing; {@code null} otherwise
     * @param reOfferCount  the re-offer count of a queue task attempt; {@code null} otherwise
     * @param detail        the additional detail text; {@code null} when none
     * @since 0.1
     */
    @Builder
    public record Entry(long seq, Instant at, String kind, @Nullable String nodeId, @Nullable String transactionId,
    @Nullable String jobId, @Nullable String queueTaskId, @Nullable String generationId,
    @Nullable String outcome, @Nullable String reason, @Nullable Long durationMs,
    @Nullable Long budgetSeconds, @Nullable String stepId, @Nullable Long reOfferCount,
    @Nullable String detail) {

        /** @throws NullPointerException if the instant or kind is {@code null}; a non-positive seq is refused */
        public Entry {
            Objects.requireNonNull(at, "at");
            Objects.requireNonNull(kind, "kind");
            if (seq < 1) {
                throw new IllegalArgumentException("the timeline sequence is at least 1: " + seq);
            }
        }
    }

    /**
     * One page of the timeline.
     *
     * @param entries    the entries of the page
     * @param nextCursor the cursor to pass for the next page
     * @param complete   whether this page reaches the end
     * @since 0.1
     */
    public record Page(List<Entry> entries, long nextCursor, boolean complete) {

        /** @throws NullPointerException if the entries are {@code null}; copies the list */
        public Page {
            entries = List.copyOf(Objects.requireNonNull(entries, "entries"));
        }
    }

    /**
     * Merges the plan's sources into one timeline.
     *
     * @param history      the plan's history, in log order
     * @param jobs         the job records of the plan
     * @param queueTasks   the queue task records of the plan
     * @param waitRows     the plan's wait rows
     * @param stepFirings  the step-firing port; {@code null} when not wired
     * @param holdIntervals the hold-interval port; {@code null} when not wired
     * @return the timeline
     */
    public static PlanTimeline of(PlanInstance instance, List<PlanHistoryLine> history, List<JobRecord> jobs,
            List<QueueTaskRecord> queueTasks, List<WaitRow> waitRows, @Nullable StepFirings stepFirings,
            @Nullable HoldIntervals holdIntervals) {
        return of(instance, history, jobs, queueTasks, waitRows, stepFirings, holdIntervals, Map.of());
    }

    /**
     * Merges the plan's sources into one timeline, expanding digest-bound sub-units the caller resolved.
     *
     * @param instance      the plan instance in force
     * @param history       the plan's history, in log order
     * @param jobs          the job records of the plan
     * @param queueTasks    the queue task records of the plan
     * @param waitRows      the plan's wait rows
     * @param stepFirings   the step-firing port; {@code null} when not wired
     * @param holdIntervals the hold-interval port; {@code null} when not wired
     * @param subUnits      the resolved digest-bound sub-units by unit id
     * @return the timeline
     */
    // The existing seven-source seam plus the resolved sub-unit map; kept explicit for the caller.
    @SuppressWarnings("java:S107")
    public static PlanTimeline of(PlanInstance instance, List<PlanHistoryLine> history, List<JobRecord> jobs,
            List<QueueTaskRecord> queueTasks, List<WaitRow> waitRows, @Nullable StepFirings stepFirings,
            @Nullable HoldIntervals holdIntervals, Map<String, WorkflowDefinition> subUnits) {
        Objects.requireNonNull(instance, "instance");
        Objects.requireNonNull(history, "history");
        Objects.requireNonNull(jobs, "jobs");
        Objects.requireNonNull(queueTasks, "queueTasks");
        Objects.requireNonNull(waitRows, "waitRows");
        Objects.requireNonNull(subUnits, "subUnits");
        var drafts = new ArrayList<Draft>();
        var prefixes = new LinkedHashMap<List<String>, String>();
        var units = new LinkedHashMap<String, WorkflowDefinition>();
        units.put(instance.unit().id(), instance.unit());
        instance.units().forEach(composed -> units.put(composed.unit(), composed.definition()));
        units.putAll(subUnits);
        indexUnits(instance.unit(), List.of(), "", prefixes, units);
        var opened = new LinkedHashMap<String, Instant>();
        var lastStateByUnitPath = new LinkedHashMap<List<String>, String>();
        history.stream().sorted(Comparator.comparingLong(PlanHistoryLine::seq))
                .forEach(line -> drafts.add(historyDraft(line, prefixes, lastStateByUnitPath, opened)));
        jobs.forEach(job -> drafts.add(jobDraft(job)));
        queueTasks.forEach(task -> drafts.addAll(taskDrafts(task)));
        waitRows.forEach(row -> drafts.add(waitDraft(row)));
        if (stepFirings != null) {
            drafts.addAll(firingDrafts(stepFirings, instance));
        }
        if (holdIntervals != null) {
            drafts.addAll(holdDrafts(holdIntervals, instance));
        }
        return new PlanTimeline(numbered(drafts));
    }

    private static List<Entry> numbered(List<Draft> drafts) {
        var keyed = new ArrayList<Keyed>();
        var ordinals = new HashMap<Long, Integer>();
        for (var draft : drafts) {
            keyed.add(new Keyed(seqOf(draft, ordinals), draft.tie(), draft));
        }
        keyed.sort(Comparator.comparingLong(Keyed::seq).thenComparing(Keyed::tie));
        var entries = new ArrayList<Entry>(keyed.size());
        for (var item : keyed) {
            var draft = item.draft();
            entries.add(Entry.builder()
                    .seq(item.seq())
                    .at(draft.at())
                    .kind(draft.kind())
                    .nodeId(draft.nodeId())
                    .transactionId(draft.transactionId())
                    .jobId(draft.jobId())
                    .queueTaskId(draft.queueTaskId())
                    .generationId(draft.generationId())
                    .outcome(draft.outcome())
                    .reason(draft.reason())
                    .durationMs(draft.durationMs())
                    .budgetSeconds(draft.budgetSeconds())
                    .stepId(draft.stepId())
                    .reOfferCount(draft.reOfferCount())
                    .detail(draft.detail())
                    .build());
        }
        return List.copyOf(entries);
    }

    private static long seqOf(Draft draft, Map<Long, Integer> ordinals) {
        var micros = draft.anchorAt().getEpochSecond() * 1_000_000L + draft.anchorAt().getNano() / 1000L;
        var bucket = micros * 10L + draft.source();
        var tie = ordinals.merge(bucket, 1, Integer::sum) - 1;
        if (tie >= 100) {
            throw new IllegalStateException("More than 100 timeline entries share an anchor and source: " + bucket);
        }
        return micros * 1000L + draft.source() * 100L + tie;
    }

    private record Keyed(long seq, String tie, Draft draft) {
    }

    private static Draft historyDraft(PlanHistoryLine line, Map<List<String>, String> prefixes,
            Map<List<String>, String> lastStateByUnitPath, Map<String, Instant> opened) {
        var prefix = prefixes.getOrDefault(line.callPath(), "");
        var target = historyTarget(line, lastStateByUnitPath);
        var nodeId = PlanProcessTree.nodeId(prefix, target);
        var duration = historyDuration(line, nodeId, opened);
        return new Draft(line.at(), line.at(), 0, "%010d".formatted(line.seq()), "history." + line.event().wireName(),
                nodeId, null, null, null, null, line.outcome(), line.reason(), duration, null, null, null,
                line.phaseValue().orElse(null));
    }

    private static String historyTarget(PlanHistoryLine line, Map<List<String>, String> lastStateByUnitPath) {
        if (line.event() == PlanHistoryLine.Event.ENTERED) {
            lastStateByUnitPath.put(line.callPath(), line.node());
            return line.node();
        }
        if (line.event() == PlanHistoryLine.Event.CALLED || line.event() == PlanHistoryLine.Event.RETURNED) {
            return lastStateByUnitPath.getOrDefault(line.callPath(), line.node());
        }
        return line.node();
    }

    private static @Nullable Long historyDuration(PlanHistoryLine line, String nodeId, Map<String, Instant> opened) {
        if (line.event() == PlanHistoryLine.Event.ENTERED) {
            opened.put(nodeId, line.at());
            return null;
        }
        if (line.event() != PlanHistoryLine.Event.LEFT) {
            return null;
        }
        var start = opened.remove(nodeId);
        return start != null && !line.at().isBefore(start) ? Duration.between(start, line.at()).toMillis() : null;
    }

    private static Draft jobDraft(JobRecord job) {
        var at = job.endedAt() != null ? job.endedAt() : job.createdAt();
        var outcome = job.fate() != null ? job.fate().wireName() : job.status().wireName();
        return new Draft(at, job.createdAt(), 2, job.jobId().value(), "job", null, null, job.jobId().value(), null,
                null, outcome, null, jobElapsed(job), job.budgetSeconds(), null, null, job.kind().wireName());
    }

    private static @Nullable Long jobElapsed(JobRecord job) {
        if (job.endedAt() == null) {
            return null;
        }
        var start = job.spawnedAt() != null ? job.spawnedAt() : job.createdAt();
        return Math.max(0L, Duration.between(start, job.endedAt()).toMillis());
    }

    private static List<Draft> taskDrafts(QueueTaskRecord task) {
        var drafts = new ArrayList<Draft>();
        var reOffers = task.spentReOffers();
        for (var attempt : task.attempts()) {
            var at = attempt.endedAt() != null ? attempt.endedAt() : attempt.offeredAt();
            var outcome = attempt.end() != null ? attempt.end().wireName() : "open";
            drafts.add(new Draft(at, attempt.offeredAt(), 3, task.queueTaskId() + "#" + attempt.attempt(),
                    "queue_attempt", null, null, attempt.jobId(), task.queueTaskId(), attempt.generationId(), outcome,
                    null, attemptElapsed(attempt), null, null, reOffers, "attempt=" + attempt.attempt()));
        }
        return List.copyOf(drafts);
    }

    private static @Nullable Long attemptElapsed(QueueTaskRecord.Attempt attempt) {
        if (attempt.endedAt() == null || attempt.endedAt().isBefore(attempt.offeredAt())) {
            return null;
        }
        return Duration.between(attempt.offeredAt(), attempt.endedAt()).toMillis();
    }

    private static Draft waitDraft(WaitRow row) {
        return new Draft(row.startedAt(), row.startedAt(), 4, row.phase().wireName() + "#" + row.waitReason().wireName(),
                "wait", null, null, null, null, null, null, row.waitReason().wireName(), row.durationMs(), null, null,
                null, row.phase().wireName());
    }

    private static List<Draft> firingDrafts(StepFirings stepFirings, PlanInstance instance) {
        var drafts = new ArrayList<Draft>();
        for (var firing : stepFirings.firings(instance.header().planId())) {
            var taskId = firing.queueTaskIds().isEmpty() ? null : firing.queueTaskIds().getFirst();
            drafts.add(new Draft(firing.firedAt(), firing.firedAt(), 1, firing.stepId(), "step.firing", null, null,
                    firing.jobId(), taskId, null, firing.outcome(), null, null, null, firing.stepId(), null,
                    "loop_back_iteration=" + firing.loopBackIteration()));
        }
        return List.copyOf(drafts);
    }

    private static List<Draft> holdDrafts(HoldIntervals holdIntervals, PlanInstance instance) {
        var drafts = new ArrayList<Draft>();
        for (var interval : holdIntervals.read(new HoldIntervals.ReadRequest(instance.header().planId()))) {
            var prefix = "condition".equals(interval.kind()) ? "condition" : "hold";
            drafts.add(new Draft(interval.openedAt(), interval.openedAt(), 5, interval.id() + "#0open",
                    prefix + ".opened", interval.nodeId(), null, null, null, null, null, interval.reason(), null, null,
                    null, null, interval.id()));
            if (interval.closedAt() != null) {
                var duration = Duration.between(interval.openedAt(), interval.closedAt()).toMillis();
                drafts.add(new Draft(interval.closedAt(), interval.closedAt(), 5, interval.id() + "#1closed",
                        prefix + ".closed", interval.nodeId(), null, null, null, null, null, interval.reason(),
                        duration, null, null, null, interval.id()));
            }
        }
        return List.copyOf(drafts);
    }

    private static void indexUnits(WorkflowDefinition unit, List<String> unitPath, String prefix,
            Map<List<String>, String> prefixes, Map<String, WorkflowDefinition> units) {
        prefixes.putIfAbsent(unitPath, prefix);
        for (var state : unit.states().values()) {
            if (state.behavior() instanceof StateBehavior.SubWorkflowCall call) {
                var callee = units.get(call.subWorkflowId());
                if (callee != null) {
                    var childPath = new ArrayList<>(unitPath);
                    childPath.add(call.subWorkflowId());
                    indexUnits(callee, List.copyOf(childPath), PlanProcessTree.nodeId(prefix, state.id()), prefixes,
                            units);
                }
            }
        }
    }

    @Builder
    private record Draft(Instant at, Instant anchorAt, int source, String tie, String kind, @Nullable String nodeId,
    @Nullable String transactionId, @Nullable String jobId, @Nullable String queueTaskId,
    @Nullable String generationId, @Nullable String outcome, @Nullable String reason,
    @Nullable Long durationMs, @Nullable Long budgetSeconds, @Nullable String stepId,
    @Nullable Long reOfferCount, @Nullable String detail) {
    }
}
