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
        Objects.requireNonNull(instance, "instance");
        Objects.requireNonNull(history, "history");
        Objects.requireNonNull(jobs, "jobs");
        Objects.requireNonNull(queueTasks, "queueTasks");
        Objects.requireNonNull(waitRows, "waitRows");
        var drafts = new ArrayList<Draft>();
        var prefixes = new LinkedHashMap<List<String>, String>();
        var units = new LinkedHashMap<String, WorkflowDefinition>();
        units.put(instance.unit().id(), instance.unit());
        instance.units().forEach(composed -> units.put(composed.unit(), composed.definition()));
        indexUnits(instance.unit(), List.of(), "", prefixes, units);
        var opened = new LinkedHashMap<String, Instant>();
        var lastStateByUnitPath = new LinkedHashMap<List<String>, String>();
        var orderedHistory = history.stream().sorted(Comparator.comparingLong(PlanHistoryLine::seq)).toList();
        for (var line : orderedHistory) {
            var prefix = prefixes.getOrDefault(line.callPath(), "");
            String target;
            if (line.event() == PlanHistoryLine.Event.ENTERED) {
                lastStateByUnitPath.put(line.callPath(), line.node());
                target = line.node();
            } else if (line.event() == PlanHistoryLine.Event.CALLED
                    || line.event() == PlanHistoryLine.Event.RETURNED) {
                target = lastStateByUnitPath.getOrDefault(line.callPath(), line.node());
            } else {
                target = line.node();
            }
            var nodeId = PlanProcessTree.nodeId(prefix, target);
            var kind = "history." + line.event().wireName();
            Long duration = null;
            if (line.event() == PlanHistoryLine.Event.ENTERED) {
                opened.put(nodeId, line.at());
            } else if (line.event() == PlanHistoryLine.Event.LEFT) {
                var start = opened.remove(nodeId);
                if (start != null && !line.at().isBefore(start)) {
                    duration = Duration.between(start, line.at()).toMillis();
                }
            }
            drafts.add(new Draft(line.at(), 0, "%010d".formatted(line.seq()), kind, nodeId, null, null, null,
                    null, line.outcome(), line.reason(), duration, null, null, null, line.phaseValue().orElse(null)));
        }
        for (var job : jobs) {
            var at = job.endedAt() != null ? job.endedAt() : job.createdAt();
            Long elapsed = null;
            if (job.endedAt() != null) {
                var start = job.spawnedAt() != null ? job.spawnedAt() : job.createdAt();
                elapsed = Math.max(0L, Duration.between(start, job.endedAt()).toMillis());
            }
            var outcome = job.fate() != null ? job.fate().wireName() : job.status().wireName();
            drafts.add(new Draft(at, 2, job.jobId().value(), "job", null, null, job.jobId().value(), null, null,
                    outcome, null, elapsed, job.budgetSeconds(), null, null, job.kind().wireName()));
        }
        for (var task : queueTasks) {
            var reOffers = task.spentReOffers();
            for (var attempt : task.attempts()) {
                var at = attempt.endedAt() != null ? attempt.endedAt() : attempt.offeredAt();
                Long elapsed = attempt.endedAt() != null && !attempt.endedAt().isBefore(attempt.offeredAt())
                        ? Duration.between(attempt.offeredAt(), attempt.endedAt()).toMillis() : null;
                var outcome = attempt.end() != null ? attempt.end().wireName() : "open";
                drafts.add(new Draft(at, 3, task.queueTaskId() + "#" + attempt.attempt(), "queue_attempt", null,
                        null, attempt.jobId(), task.queueTaskId(), attempt.generationId(), outcome, null, elapsed,
                        null, null, reOffers, "attempt=" + attempt.attempt()));
            }
        }
        for (var row : waitRows) {
            drafts.add(new Draft(row.startedAt(), 4, row.phase().wireName() + "#" + row.waitReason().wireName(),
                    "wait", null, null, null, null, null, null, row.waitReason().wireName(), row.durationMs(), null,
                    null, null, row.phase().wireName()));
        }
        if (stepFirings != null) {
            for (var firing : stepFirings.firings(instance.header().planId())) {
                var taskId = firing.queueTaskIds().isEmpty() ? null : firing.queueTaskIds().getFirst();
                drafts.add(new Draft(firing.firedAt(), 1, firing.stepId(), "step.firing", null, null,
                        firing.jobId(), taskId, null, firing.outcome(), null, null, null, firing.stepId(), null,
                        "loop_back_iteration=" + firing.loopBackIteration()));
            }
        }
        if (holdIntervals != null) {
            for (var interval : holdIntervals.read(new HoldIntervals.ReadRequest(instance.header().planId()))) {
                var prefix = "condition".equals(interval.kind()) ? "condition" : "hold";
                drafts.add(new Draft(interval.openedAt(), 5, interval.id() + "#open", prefix + ".opened",
                        interval.nodeId(), null, null, null, null, null, interval.reason(), null, null, null, null,
                        interval.id()));
                if (interval.closedAt() != null) {
                    var duration = Duration.between(interval.openedAt(), interval.closedAt()).toMillis();
                    drafts.add(new Draft(interval.closedAt(), 5, interval.id() + "#closed", prefix + ".closed",
                            interval.nodeId(), null, null, null, null, null, interval.reason(), duration, null,
                            null, null, interval.id()));
                }
            }
        }
        drafts.sort(Comparator.comparing(Draft::at)
                .thenComparingInt(Draft::source)
                .thenComparing(Draft::tie));
        var entries = new ArrayList<Entry>(drafts.size());
        long seq = 1;
        for (var draft : drafts) {
            entries.add(Entry.builder()
                    .seq(seq++)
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
        return new PlanTimeline(entries);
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
    private record Draft(Instant at, int source, String tie, String kind, @Nullable String nodeId,
    @Nullable String transactionId, @Nullable String jobId, @Nullable String queueTaskId,
    @Nullable String generationId, @Nullable String outcome, @Nullable String reason,
    @Nullable Long durationMs, @Nullable Long budgetSeconds, @Nullable String stepId,
    @Nullable Long reOfferCount, @Nullable String detail) {
    }
}
