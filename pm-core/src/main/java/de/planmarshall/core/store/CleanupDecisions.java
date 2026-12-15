/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.CleanupEvent.Channel;
import de.planmarshall.core.store.CleanupEvent.Decision;
import de.planmarshall.core.store.CleanupEvent.Event;
import de.planmarshall.core.store.CleanupEvent.ItemRef;

/**
 * The operator's acts on a cleanup job (PM-ARCH-10; Timeouts &amp; Budgets § One Cleanup): delete, remind and ignore, and
 * the whole write of the kept list.
 * <p>
 * A delete selects the checked items for deletion by the later deletion executor and keeps the unchecked items for
 * good, a remind deletes nothing and sets when the job comes back, and an ignore deletes nothing and keeps every item
 * for good. Each act appends one {@code decided} event with the channel, the device and the instant, and one
 * {@code kept} event for every item kept for good. The first decision of a job is the one taken: a later act on a
 * decided job answers that first decision unchanged and appends no new decision; if a stopped write of the first
 * decision left some of its {@code kept} events missing, the later act restores them from the first decision, while a
 * {@code released} event after the decision keeps its effect. A decision on a job the journal does not hold is refused
 * with {@link IllegalArgumentException}.
 * <p>
 * The kept list can be written whole: an item left out of the list is released with one {@code released} event and is
 * due again at the next check, an item added to the list is kept with one {@code kept} event. The check that reopens a
 * reminded job after the reminder and the deletion itself are the cleanup's later steps.
 *
 * @since 0.1
 */
public final class CleanupDecisions {

    private static final String ARG_TRANSACTION = "transaction";
    private static final String ARG_AUDIT_SINK = "auditSink";
    private static final String ARG_JOB_ID = "jobId";
    private static final String ARG_UNCHECKED = "unchecked";
    private static final String ARG_CHANNEL = "channel";
    private static final String ARG_DECISION = "decision";

    private final CleanupJournal journal;
    private final Clock clock;

    /**
     * @param base  the base directory of the runtime
     * @param clock the clock of the instants the decision events stamp
     */
    public CleanupDecisions(Path base, Clock clock) {
        this(new CleanupJournal(base, clock), clock);
    }

    /**
     * @param journal the cleanup journal the decisions are appended to
     * @param clock   the clock of the instants the decision events stamp
     */
    public CleanupDecisions(CleanupJournal journal, Clock clock) {
        this.journal = Objects.requireNonNull(journal, "journal");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * The decision taken on a cleanup job as the fold establishes it.
     *
     * @param decision  the decision taken
     * @param unchecked the items kept for good by a delete decision; empty otherwise
     * @param remindAt  when a remind decision comes back; {@code null} unless the decision is remind
     * @param channel   the channel of the act
     * @param deviceId  the paired web device of a web act; {@code null} otherwise
     * @param at        the instant of the decision
     * @since 0.1
     */
    @Builder
    public record Decided(Decision decision, List<ItemRef> unchecked, @Nullable Instant remindAt, Channel channel,
    @Nullable String deviceId, Instant at) {

        /** @throws NullPointerException if a required component is {@code null} */
        public Decided {
            Objects.requireNonNull(decision, ARG_DECISION);
            unchecked = List.copyOf(Objects.requireNonNull(unchecked, ARG_UNCHECKED));
            Objects.requireNonNull(channel, ARG_CHANNEL);
            Objects.requireNonNull(at, "at");
        }

        static Decided of(CleanupJournal.Job job) {
            return new Decided(Objects.requireNonNull(job.decision(), ARG_DECISION), job.unchecked(), job.remindAt(),
                    Objects.requireNonNull(job.channel(), ARG_CHANNEL), job.deviceId(),
                    Objects.requireNonNull(job.at(), "at"));
        }
    }

    /**
     * Answers the operator's delete decision: the checked items are selected for deletion and the unchecked items are
     * kept for good. A delete appends one {@code decided} event naming the unchecked items and one {@code kept} event
     * per unchecked item.
     *
     * @param transaction a transaction that holds the lock of the journal
     * @param auditSink   where the record of a tail repair is handed over
     * @param jobId       the cleanup job
     * @param unchecked   the items kept for good; each must be an item of the job
     * @param channel     the channel of the act
     * @param deviceId    the paired web device of a web act; {@code null} on the cli channel
     * @return the decision taken; the first decision when the job is already decided
     * @throws IllegalArgumentException if the job is not in the journal, or an unchecked item belongs to another job
     */
    public Decided delete(LockTransaction transaction, AuditSink auditSink, CleanupJobId jobId,
            List<ItemRef> unchecked, Channel channel, @Nullable String deviceId) {
        return decide(transaction, auditSink, jobId, Decision.DELETE, unchecked, null, channel, deviceId);
    }

    /**
     * Answers the operator's remind decision: nothing is deleted, the job is postponed until the reminder. The act
     * appends one {@code decided} event with the reminder instant and no {@code kept} event.
     *
     * @param transaction a transaction that holds the lock of the journal
     * @param auditSink   where the record of a tail repair is handed over
     * @param jobId       the cleanup job
     * @param remindAt    when the job comes back
     * @param channel     the channel of the act
     * @param deviceId    the paired web device of a web act; {@code null} on the cli channel
     * @return the decision taken; the first decision when the job is already decided
     * @throws IllegalArgumentException if the job is not in the journal
     */
    public Decided remind(LockTransaction transaction, AuditSink auditSink, CleanupJobId jobId, Instant remindAt,
            Channel channel, @Nullable String deviceId) {
        Objects.requireNonNull(remindAt, "remindAt");
        return decide(transaction, auditSink, jobId, Decision.REMIND, List.of(), remindAt, channel, deviceId);
    }

    /**
     * Answers the operator's ignore decision: nothing is deleted and every item of the job is kept for good. The act
     * appends one {@code decided} event and one {@code kept} event per item of the job.
     *
     * @param transaction a transaction that holds the lock of the journal
     * @param auditSink   where the record of a tail repair is handed over
     * @param jobId       the cleanup job
     * @param channel     the channel of the act
     * @param deviceId    the paired web device of a web act; {@code null} on the cli channel
     * @return the decision taken; the first decision when the job is already decided
     * @throws IllegalArgumentException if the job is not in the journal
     */
    public Decided ignore(LockTransaction transaction, AuditSink auditSink, CleanupJobId jobId, Channel channel,
            @Nullable String deviceId) {
        return decide(transaction, auditSink, jobId, Decision.IGNORE, List.of(), null, channel, deviceId);
    }

    // java:S107 does not apply: the method writes one member of the decision per argument, a grouping type would hide
    // which member a caller sets.
    @SuppressWarnings("java:S107")
    private Decided decide(LockTransaction transaction, AuditSink auditSink, CleanupJobId jobId, Decision decision,
            List<ItemRef> unchecked, @Nullable Instant remindAt, Channel channel, @Nullable String deviceId) {
        Objects.requireNonNull(transaction, ARG_TRANSACTION);
        Objects.requireNonNull(auditSink, ARG_AUDIT_SINK);
        Objects.requireNonNull(jobId, ARG_JOB_ID);
        Objects.requireNonNull(unchecked, ARG_UNCHECKED);
        Objects.requireNonNull(channel, ARG_CHANNEL);
        var fold = journal.fold(transaction);
        var job = requireJob(fold, jobId);
        if (job.decision() != null) {
            restoreKept(transaction, auditSink, fold, job);
            return Decided.of(job);
        }
        if (decision == Decision.DELETE) {
            requireItemsOfJob(job, unchecked);
        }
        var at = clock.instant();
        var decided = CleanupEvent.builder()
                .formatVersion(CleanupEvent.FORMAT_VERSION)
                .event(Event.DECIDED)
                .jobId(jobId)
                .at(at)
                .decision(decision)
                .unchecked(decision == Decision.DELETE ? List.copyOf(unchecked) : null)
                .remindAt(remindAt)
                .channel(channel)
                .deviceId(deviceId)
                .build();
        var kept = switch (decision) {
            case DELETE -> unchecked;
            case IGNORE -> job.items().stream().map(CleanupEvent.Item::ref).toList();
            case REMIND -> List.<ItemRef>of();
        };
        var events = new ArrayList<CleanupEvent>();
        events.add(decided);
        for (var ref : kept) {
            events.add(keptEvent(jobId, at, ref, channel, deviceId));
        }
        journal.appendAll(transaction, auditSink, events);
        return new Decided(decision, List.copyOf(unchecked), remindAt, channel, deviceId, at);
    }

    /**
     * Writes the kept list whole: every item currently kept — including an item a first decision keeps whose
     * {@code kept} event a stopped write left missing — that the list leaves out is released with one
     * {@code released} event and is due again at the next check, and every item the list adds is kept with one
     * {@code kept} event. The events carry the channel and the device of the act and the instant of the write.
     *
     * @param transaction a transaction that holds the lock of the journal
     * @param auditSink   where the record of a tail repair is handed over
     * @param kept        the whole kept list
     * @param channel     the channel of the act
     * @param deviceId    the paired web device of a web act; {@code null} on the cli channel
     * @return the events appended, in order; empty when the list changes nothing
     * @throws IllegalArgumentException if a newly kept item belongs to no job of the journal
     */
    public List<CleanupEvent> writeKept(LockTransaction transaction, AuditSink auditSink, List<ItemRef> kept,
            Channel channel, @Nullable String deviceId) {
        Objects.requireNonNull(transaction, ARG_TRANSACTION);
        Objects.requireNonNull(auditSink, ARG_AUDIT_SINK);
        Objects.requireNonNull(kept, "kept");
        Objects.requireNonNull(channel, ARG_CHANNEL);
        var fold = journal.fold(transaction);
        var current = currentKept(fold);
        var wanted = new LinkedHashSet<>(kept);
        var at = clock.instant();
        var events = new ArrayList<CleanupEvent>();
        for (var entry : current.entrySet()) {
            if (!wanted.contains(entry.getKey())) {
                events.add(itemEvent(Event.RELEASED, entry.getValue(), at, entry.getKey(), channel, deviceId));
            }
        }
        for (var ref : wanted) {
            if (!fold.isKept(ref)) {
                var jobId = current.get(ref);
                if (jobId == null) {
                    jobId = jobHolding(fold, ref)
                            .orElseThrow(() -> new IllegalArgumentException(
                                    "The kept item belongs to no cleanup job: " + ref));
                }
                events.add(itemEvent(Event.KEPT, jobId, at, ref, channel, deviceId));
            }
        }
        if (!events.isEmpty()) {
            journal.appendAll(transaction, auditSink, events);
        }
        return List.copyOf(events);
    }

    private static Map<ItemRef, CleanupJobId> currentKept(CleanupJournal.Fold fold) {
        var current = new LinkedHashMap<ItemRef, CleanupJobId>();
        for (var ref : fold.kept()) {
            current.put(ref, fold.keptIn(ref).orElseThrow());
        }
        for (var job : fold.jobs()) {
            if (job.decision() == null) {
                continue;
            }
            var expected = switch (job.decision()) {
                case DELETE -> job.unchecked();
                case IGNORE -> job.items().stream().map(CleanupEvent.Item::ref).toList();
                case REMIND -> List.<ItemRef>of();
            };
            for (var ref : expected) {
                if (!current.containsKey(ref) && !fold.wasReleasedAfterDecision(job.jobId(), ref)) {
                    current.put(ref, job.jobId());
                }
            }
        }
        return current;
    }

    private static void requireItemsOfJob(CleanupJournal.Job job, List<ItemRef> unchecked) {
        for (var ref : unchecked) {
            if (job.items().stream().noneMatch(item -> item.ref().equals(ref))) {
                throw new IllegalArgumentException("The unchecked item belongs to another cleanup job: " + ref);
            }
        }
    }

    private void restoreKept(LockTransaction transaction, AuditSink auditSink, CleanupJournal.Fold fold,
            CleanupJournal.Job job) {
        var expected = switch (Objects.requireNonNull(job.decision(), ARG_DECISION)) {
            case DELETE -> job.unchecked();
            case IGNORE -> job.items().stream().map(CleanupEvent.Item::ref).toList();
            case REMIND -> List.<ItemRef>of();
        };
        var missing = expected.stream()
                .filter(ref -> !fold.isKept(ref) && !fold.wasReleasedAfterDecision(job.jobId(), ref))
                .map(ref -> keptEvent(job.jobId(), Objects.requireNonNull(job.at(), "at"), ref,
                        Objects.requireNonNull(job.channel(), ARG_CHANNEL), job.deviceId()))
                .toList();
        if (!missing.isEmpty()) {
            journal.appendAll(transaction, auditSink, missing);
        }
    }

    private static Optional<CleanupJobId> jobHolding(CleanupJournal.Fold fold, ItemRef ref) {
        return fold.jobs().stream().filter(job -> job.items().stream().anyMatch(item -> item.ref().equals(ref)))
                .map(CleanupJournal.Job::jobId).findFirst();
    }

    private static CleanupJournal.Job requireJob(CleanupJournal.Fold fold, CleanupJobId jobId) {
        return fold.job(jobId).orElseThrow(() -> new IllegalArgumentException(
                "The cleanup job is not in the journal: " + jobId));
    }

    private static CleanupEvent keptEvent(CleanupJobId jobId, Instant at, ItemRef ref, Channel channel,
            @Nullable String deviceId) {
        return itemEvent(Event.KEPT, jobId, at, ref, channel, deviceId);
    }

    private static CleanupEvent itemEvent(Event event, CleanupJobId jobId, Instant at, ItemRef ref, Channel channel,
            @Nullable String deviceId) {
        return CleanupEvent.builder()
                .formatVersion(CleanupEvent.FORMAT_VERSION)
                .event(event)
                .jobId(jobId)
                .at(at)
                .ref(ref)
                .channel(channel)
                .deviceId(deviceId)
                .build();
    }
}
