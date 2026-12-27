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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.CleanupEvent.Decision;
import de.planmarshall.core.store.CleanupEvent.Event;
import de.planmarshall.core.store.CleanupEvent.Item;
import de.planmarshall.core.store.CleanupEvent.ItemRef;
import de.planmarshall.core.store.CleanupEvent.Kind;
import de.planmarshall.core.store.JsonlStoreFile.Accepted;
import de.planmarshall.core.store.JsonlStoreFile.Refused;

/**
 * The cleanup journal {@code <PM_MCP_BASE>/state/cleanup.jsonl} (PM-ARCH-10; Store Schemas § Cleanup Journal): one
 * append-only journal of the machine scope in which a cleanup job and its decisions and item outcomes are lines, and a
 * job's state, its summary counts and the kept list are the fold of its events.
 * <p>
 * The journal has its own leaf lock ({@link LockKey#cleanup(Path)}), whose OS lock is taken on the sidecar beside the
 * file, like the report journal's; no project lock is taken and the leaf lock is the last lock of any transaction. It
 * appends through {@link JsonlStoreFile}, so a torn tail is repaired by the next append and a malformed complete line
 * stays in place, reported with its line number while the other lines stay readable. Nothing rewrites the journal.
 * <p>
 * A job id is allocated as {@code cln-NNNN}, the number above the highest id the journal holds, inside the transaction
 * that holds the leaf lock, so two concurrent appends allocate two ids. A line the codec cannot read contributes no
 * id, and an append is refused while the journal holds one, so an id is never reused from a line the journal cannot
 * read.
 *
 * @since 0.1
 */
public final class CleanupJournal {

    private static final String JOB_ID = "jobId";
    private static final String ARG_TRANSACTION = "transaction";
    private static final String ARG_AUDIT_SINK = "auditSink";
    private static final String ARG_ITEMS = "items";
    private static final String ARG_EVENTS = "events";

    private final JsonlStoreFile store;
    private final Clock clock;

    /**
     * @param base the base directory of the runtime
     */
    public CleanupJournal(Path base) {
        this(base, Clock.systemUTC());
    }

    /**
     * @param base  the base directory of the runtime
     * @param clock the clock of the instants the journal stamps
     */
    public CleanupJournal(Path base, Clock clock) {
        Objects.requireNonNull(base, "base");
        var key = LockKey.cleanup(base);
        this.store = new JsonlStoreFile(key.lockFile(), key);
        this.clock = Objects.requireNonNull(clock, "clock");
        createDirectory(store.store());
    }

    /** The journal lies in the machine's {@code state/} directory, which this type creates. */
    private static void createDirectory(Path journalFile) {
        try {
            Files.createDirectories(journalFile.getParent());
        } catch (IOException e) {
            throw new UncheckedIOException("The cleanup journal's directory cannot be created: " + journalFile, e);
        }
    }

    /** @return the journal file {@code state/cleanup.jsonl}, absolute and normalized */
    public Path file() {
        return store.store();
    }

    /** @return the key of the leaf lock that guards the journal */
    public LockKey lockKey() {
        return store.lockKey();
    }

    /**
     * Reads the journal without a lock, as it is at the moment of the read. An append in progress shows as a torn tail
     * and never as a line; nothing is repaired.
     *
     * @return the fold of the readable lines and the refused lines
     */
    public Fold fold() {
        return fold(store.snapshot());
    }

    /**
     * Reads the journal under its lock. Nothing is repaired; a torn tail is reported, never a line.
     *
     * @param transaction a transaction that holds the lock of the journal
     * @return the fold of the readable lines and the refused lines
     * @throws de.planmarshall.core.service.InternalFaultException if the transaction does not hold the lock
     */
    public Fold fold(LockTransaction transaction) {
        return fold(store.read(transaction));
    }

    /**
     * Opens a cleanup job: allocates the next {@code cln-NNNN} id above the highest id of the journal and appends its
     * {@code job} event with the items and the instant of the append.
     *
     * @param transaction a transaction that holds the lock of the journal
     * @param auditSink   where the record of a tail repair is handed over
     * @param items       the items of the job, at least one
     * @return the {@code job} event as it was appended
     * @throws de.planmarshall.core.service.InternalFaultException if the transaction does not hold the lock
     * @throws IllegalArgumentException if the item list is empty
     * @throws IllegalStateException    if the journal holds a line it cannot read
     */
    public CleanupEvent openJob(LockTransaction transaction, AuditSink auditSink, List<Item> items) {
        Objects.requireNonNull(transaction, ARG_TRANSACTION);
        Objects.requireNonNull(auditSink, ARG_AUDIT_SINK);
        Objects.requireNonNull(items, ARG_ITEMS);
        var content = store.read(transaction);
        requireReadable(fold(content));
        var at = clock.instant();
        var event = CleanupEvent.builder()
                .formatVersion(CleanupEvent.FORMAT_VERSION)
                .event(Event.JOB)
                .jobId(CleanupJobId.of(nextNumber(content).add(BigInteger.ONE)))
                .at(at)
                .items(List.copyOf(items))
                .build();
        appendBlock(transaction, auditSink, List.of(event));
        return event;
    }

    /**
     * Appends one event to the journal.
     *
     * @param transaction a transaction that holds the lock of the journal
     * @param auditSink   where the record of a tail repair is handed over
     * @param event       the event to append
     * @return the event as it was appended
     * @throws de.planmarshall.core.service.InternalFaultException if the transaction does not hold the lock
     * @throws IllegalStateException    if the journal holds a line it cannot read
     */
    public CleanupEvent append(LockTransaction transaction, AuditSink auditSink, CleanupEvent event) {
        Objects.requireNonNull(transaction, ARG_TRANSACTION);
        Objects.requireNonNull(auditSink, ARG_AUDIT_SINK);
        Objects.requireNonNull(event, "event");
        requireReadable(fold(store.read(transaction)));
        appendBlock(transaction, auditSink, List.of(event));
        return event;
    }

    /**
     * Refuses an append while a complete line of the journal cannot be read: the identity of a job is allocated from
     * the journal, and a line whose id the codec cannot establish must not let the next job take that id.
     */
    private static void requireReadable(Fold fold) {
        if (fold.failingLine() != null) {
            throw new IllegalStateException("The cleanup journal holds a line that cannot be read: "
                    + fold.failingLine());
        }
    }

    private Fold fold(JsonlStoreFile.Content content) {
        var refused = new ArrayList<Refused<CleanupEvent>>();
        var jobs = new LinkedHashMap<CleanupJobId, JobPart>();
        var keptJobs = new LinkedHashMap<ItemRef, CleanupJobId>();
        var released = new LinkedHashSet<ItemRef>();
        var decisionPositions = new LinkedHashMap<CleanupJobId, Long>();
        var releasePositions = new LinkedHashMap<ItemRef, Long>();
        @Nullable Long failingLine = null;
        long position = 0;
        for (var entry : content.decode(CleanupEvent.FORMAT_VERSION,
                line -> CleanupEventCodec.read(store.store(), line))) {
            if (entry instanceof Refused<CleanupEvent> refusedLine) {
                refused.add(refusedLine);
                failingLine = failingLine == null ? refusedLine.line() : failingLine;
            } else {
                var event = ((Accepted<CleanupEvent>) entry).value();
                position++;
                var job = jobs.computeIfAbsent(event.jobId(), JobPart::new);
                if (job.apply(event)) {
                    foldEvent(event, position, keptJobs, released, decisionPositions, releasePositions);
                }
            }
        }
        var folded = jobs.values().stream().filter(JobPart::isOpened).map(JobPart::toJob).toList();
        return new Fold(folded, keptJobs, released, decisionPositions, releasePositions, refused, failingLine);
    }

    private static void foldEvent(CleanupEvent event, long position, Map<ItemRef, CleanupJobId> keptJobs,
            Set<ItemRef> released, Map<CleanupJobId, Long> decisionPositions,
            Map<ItemRef, Long> releasePositions) {
        switch (event.event()) {
            case DECIDED -> decisionPositions.putIfAbsent(event.jobId(), position);
            case KEPT -> keptJobs.put(Objects.requireNonNull(event.ref()), event.jobId());
            case RELEASED -> {
                var ref = Objects.requireNonNull(event.ref());
                keptJobs.remove(ref);
                released.add(ref);
                releasePositions.put(ref, position);
            }
            default -> {
                // the job part of every other event is folded into its job
            }
        }
    }

    /** @return the highest job number the journal has ever carried; 0 if it holds none */
    private BigInteger nextNumber(JsonlStoreFile.Content content) {
        var highest = BigInteger.ZERO;
        for (var entry : content.decode(CleanupEvent.FORMAT_VERSION,
                line -> CleanupEventCodec.read(store.store(), line))) {
            if (entry instanceof Accepted<CleanupEvent> accepted) {
                highest = highest.max(accepted.value().jobId().number());
            }
        }
        return highest;
    }

    /**
     * Appends a block of events in one write under the lock of the transaction.
     *
     * @param transaction a transaction that holds the lock of the journal
     * @param auditSink   where the record of a tail repair is handed over
     * @param events      the events to append, at least one
     * @throws de.planmarshall.core.service.InternalFaultException if the transaction does not hold the lock
     * @throws IllegalStateException    if the journal holds a line it cannot read
     * @throws IllegalArgumentException if the block is empty
     */
    public void appendAll(LockTransaction transaction, AuditSink auditSink, List<CleanupEvent> events) {
        Objects.requireNonNull(transaction, ARG_TRANSACTION);
        Objects.requireNonNull(auditSink, ARG_AUDIT_SINK);
        if (Objects.requireNonNull(events, ARG_EVENTS).isEmpty()) {
            throw new IllegalArgumentException("A block of cleanup events is not empty");
        }
        requireReadable(fold(store.read(transaction)));
        appendBlock(transaction, auditSink, events);
    }

    private void appendBlock(LockTransaction transaction, AuditSink auditSink, List<CleanupEvent> events) {
        var block = new ByteArrayOutputStream();
        for (var event : events) {
            block.writeBytes(CleanupEventCodec.write(event));
            block.write('\n');
        }
        store.append(transaction, block.toByteArray(), auditSink);
    }

    /**
     * The state of one cleanup job, derived only from its events.
     *
     * @since 0.1
     */
    public enum JobState {
        /** The job is open and waits for the operator's decision. */
        OPEN,
        /** The operator reminded the job; it comes back at the reminder. */
        POSTPONED,
        /** The operator chose delete and the checked items are being deleted. */
        DELETING,
        /** The job is decided and its checked items have an outcome. */
        DONE
    }

    /**
     * One cleanup job as the fold establishes it: the items of its {@code job} event, its state, its decision and,
     * when a delete decision names them, its unchecked items.
     *
     * @param jobId         the store-assigned identity
     * @param openedAt      the instant of the {@code job} event
     * @param items         the items of the job, in the order of the {@code job} event
     * @param state         the state derived from the events
     * @param decision      the first decision taken; {@code null} while no decision event exists
     * @param unchecked     the items kept for good by a delete decision; empty otherwise
     * @param terminal      the items that carry a {@code deleted} or {@code delete_failed} event; empty when none has an
     *                      outcome yet
     * @param remindAt      when a remind decision comes back; {@code null} unless the decision is remind
     * @param at            the instant of the decision; {@code null} while the job is undecided
     * @param channel       the channel of the decision; {@code null} while the job is undecided
     * @param deviceId      the device of a web decision; {@code null} otherwise
     * @since 0.1
     */
    @Builder
    public record Job(CleanupJobId jobId, Instant openedAt, List<Item> items, JobState state,
    @Nullable Decision decision, List<ItemRef> unchecked, Set<ItemRef> terminal, @Nullable Instant remindAt,
    @Nullable Instant at,
    CleanupEvent.@Nullable Channel channel, @Nullable String deviceId) {

        /** @throws NullPointerException if a required component is {@code null} */
        public Job {
            Objects.requireNonNull(jobId, JOB_ID);
            Objects.requireNonNull(openedAt, "openedAt");
            items = List.copyOf(Objects.requireNonNull(items, ARG_ITEMS));
            Objects.requireNonNull(state, "state");
            unchecked = List.copyOf(Objects.requireNonNull(unchecked, "unchecked"));
            terminal = Set.copyOf(Objects.requireNonNull(terminal, "terminal"));
        }

        /**
         * @param kind a kind of cleanup item
         * @return how many items of the job have that kind
         */
        public int count(Kind kind) {
            Objects.requireNonNull(kind, "kind");
            return (int) items.stream().filter(item -> item.ref().kind() == kind).count();
        }

        /** @return the counts per kind of the job's items, in the kind's declaration order */
        public Map<Kind, Integer> counts() {
            var counts = new LinkedHashMap<Kind, Integer>();
            for (var kind : Kind.values()) {
                var count = count(kind);
                if (count > 0) {
                    counts.put(kind, count);
                }
            }
            return Collections.unmodifiableMap(counts);
        }

        /** @return the space the job frees when every item is deleted, the sum of its item sizes */
        public long sizeBytes() {
            return items.stream().mapToLong(Item::sizeBytes).sum();
        }
    }

    /**
     * The fold of the cleanup journal: the jobs in the order of their first event, the kept items with the job that
     * kept each, and the refused lines.
     *
     * @param jobs              the jobs that have a {@code job} event, in the order of their first event
     * @param keptJobs          the items kept for good by their job, in the order they were kept; an item released is gone
     * @param released          the items that carry a {@code released} event, whether they were kept again since
     * @param decisionPositions the position of the first {@code decided} event per job
     * @param releasePositions  the position of the last {@code released} event per item
     * @param refused           the refused lines, in the order of the journal
     * @param failingLine       the first line that makes the journal unreadable; {@code null} when it is readable
     * @since 0.1
     */
    @Builder
    public record Fold(List<Job> jobs, Map<ItemRef, CleanupJobId> keptJobs, Set<ItemRef> released,
    Map<CleanupJobId, Long> decisionPositions, Map<ItemRef, Long> releasePositions,
    List<Refused<CleanupEvent>> refused, @Nullable Long failingLine) {

        /** @throws NullPointerException if a required component is {@code null} */
        public Fold {
            jobs = List.copyOf(Objects.requireNonNull(jobs, "jobs"));
            keptJobs = Collections.unmodifiableMap(
                    new LinkedHashMap<>(Objects.requireNonNull(keptJobs, "keptJobs")));
            released = Collections.unmodifiableSet(new LinkedHashSet<>(Objects.requireNonNull(released, "released")));
            decisionPositions = Collections.unmodifiableMap(
                    new LinkedHashMap<>(Objects.requireNonNull(decisionPositions, "decisionPositions")));
            releasePositions = Collections.unmodifiableMap(
                    new LinkedHashMap<>(Objects.requireNonNull(releasePositions, "releasePositions")));
            refused = List.copyOf(Objects.requireNonNull(refused, "refused"));
        }

        /**
         * @param jobId a cleanup job
         * @return the job; empty if the fold establishes none of that id
         */
        public Optional<Job> job(CleanupJobId jobId) {
            Objects.requireNonNull(jobId, JOB_ID);
            return jobs.stream().filter(job -> job.jobId().equals(jobId)).findFirst();
        }

        /** @return the items kept for good, in the order they were kept; an item released is gone */
        public List<ItemRef> kept() {
            return List.copyOf(keptJobs.keySet());
        }

        /**
         * The effective kept set: the materialized kept items plus the items a first decision keeps while a stopped
         * write left their {@code kept} events missing, except an item released after that decision.
         *
         * @return the job that effectively keeps each item, in kept order then pending decision order
         */
        Map<ItemRef, CleanupJobId> effectiveKept() {
            var current = new LinkedHashMap<ItemRef, CleanupJobId>();
            current.putAll(keptJobs);
            for (var job : jobs) {
                if (job.decision() == null) {
                    continue;
                }
                var expected = switch (job.decision()) {
                    case DELETE -> job.unchecked();
                    case IGNORE -> job.items().stream().map(Item::ref).toList();
                    case REMIND -> List.<ItemRef>of();
                };
                for (var ref : expected) {
                    if (!current.containsKey(ref) && !wasReleasedAfterDecision(job.jobId(), ref)) {
                        current.put(ref, job.jobId());
                    }
                }
            }
            return current;
        }

        /**
         * @param ref an item reference
         * @return the job that kept the item; empty when the item is not kept
         */
        public Optional<CleanupJobId> keptIn(ItemRef ref) {
            Objects.requireNonNull(ref, "ref");
            return Optional.ofNullable(keptJobs.get(ref));
        }

        /**
         * @param ref an item reference
         * @return whether the item is kept for good
         */
        public boolean isKept(ItemRef ref) {
            Objects.requireNonNull(ref, "ref");
            return keptJobs.containsKey(ref);
        }

        /**
         * @param ref an item reference
         * @return whether the item carries a {@code released} event
         */
        public boolean wasReleased(ItemRef ref) {
            Objects.requireNonNull(ref, "ref");
            return released.contains(ref);
        }

        /**
         * @param jobId a cleanup job
         * @param ref   an item reference
         * @return whether the item carries a {@code released} event after the first decision of the job
         */
        public boolean wasReleasedAfterDecision(CleanupJobId jobId, ItemRef ref) {
            Objects.requireNonNull(jobId, JOB_ID);
            Objects.requireNonNull(ref, "ref");
            var decision = decisionPositions.get(jobId);
            var release = releasePositions.get(ref);
            return decision != null && release != null && release > decision;
        }

        /**
         * The population input of a later job: the due items whose reference is not effectively kept for good. An
         * item kept by a decision is excluded even while a stopped write left its {@code kept} event missing, and a
         * release after the decision restores it; an item is never offered again until released.
         *
         * @param due the due item references
         * @return the references not kept for good, in the given order
         */
        public List<ItemRef> populationInput(List<ItemRef> due) {
            Objects.requireNonNull(due, "due");
            var effective = effectiveKept();
            return due.stream().filter(ref -> !effective.containsKey(ref)).toList();
        }
    }

    /** The mutable fold state of one job while the journal is read. */
    private static final class JobPart {

        private final CleanupJobId jobId;
        private List<Item> items = List.of();
        private @Nullable Instant openedAt;
        private @Nullable CleanupEvent decided;
        private final LinkedHashSet<ItemRef> terminal = new LinkedHashSet<>();

        private JobPart(CleanupJobId jobId) {
            this.jobId = jobId;
        }

        private boolean isOpened() {
            return openedAt != null;
        }

        private boolean apply(CleanupEvent event) {
            var kind = event.event();
            if (kind == Event.JOB) {
                if (openedAt != null) {
                    return false;
                }
                items = List.copyOf(Objects.requireNonNull(event.items()));
                openedAt = event.at();
                return true;
            }
            if (openedAt == null) {
                return false;
            }
            if (kind == Event.DECIDED) {
                if (decided != null) {
                    return false;
                }
                decided = event;
                return true;
            }
            if ((kind == Event.DELETED || kind == Event.DELETE_FAILED) && event.ref() != null) {
                terminal.add(event.ref());
            }
            return true;
        }

        private Job toJob() {
            var state = state();
            var opened = Objects.requireNonNull(openedAt, "openedAt");
            if (decided == null) {
                return Job.builder().jobId(jobId).openedAt(opened).items(items).state(state).decision(null)
                        .unchecked(List.of()).terminal(terminal).build();
            }
            return Job.builder()
                    .jobId(jobId)
                    .openedAt(opened)
                    .items(items)
                    .state(state)
                    .decision(decided.decision())
                    .unchecked(decided.unchecked() == null ? List.of() : decided.unchecked())
                    .terminal(terminal)
                    .remindAt(decided.remindAt())
                    .at(decided.at())
                    .channel(decided.channel())
                    .deviceId(decided.deviceId())
                    .build();
        }

        private JobState state() {
            if (decided == null) {
                return JobState.OPEN;
            }
            return switch (Objects.requireNonNull(decided.decision())) {
                case REMIND -> JobState.POSTPONED;
                case IGNORE -> JobState.DONE;
                case DELETE -> {
                    var unchecked = decided.unchecked() == null ? List.<ItemRef>of() : decided.unchecked();
                    var pending = items.stream().map(Item::ref).filter(ref -> !unchecked.contains(ref))
                            .filter(ref -> !terminal.contains(ref)).findAny();
                    yield pending.isEmpty() ? JobState.DONE : JobState.DELETING;
                }
            };
        }
    }
}
