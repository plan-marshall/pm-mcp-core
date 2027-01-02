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

import java.io.UncheckedIOException;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import de.planmarshall.core.queue.ActivityEntry;
import de.planmarshall.core.queue.ActivityJournal;
import de.planmarshall.core.queue.SecretRedactor;
import de.planmarshall.core.role.RoleArtifact;

/**
 * Writes a worker's activity into the journal of the task's scope and evaluates the off-track signals at every entry
 * (Model Work § Output Read While the Worker Runs: every appended entry is the evaluation point).
 * <p>
 * The journal hands the attempt's entries, the new one included, to the detector inside its own leaf-lock transaction,
 * which assigns the sequence, redacts the entry and bounds it; each signal that holds is then reported to the task
 * protocol after the lock, and the protocol takes its action and records it. A signal already on the attempt's record
 * is not reported twice, so one cause never takes its action twice.
 * <p>
 * The recorder never evaluates a signal for a task whose facts it cannot read: an unknown task gets no signal, because
 * a signal without an attempt and a role would guess at a threshold.
 *
 * @since 0.1
 */
public final class ActivityRecorder {

    private final ActivityJournal journal;
    private final WorkerTaskActivity tasks;
    private final WorkerProtocol protocol;
    private final OffTrackDetector detector;
    private final InstantSource clock;
    private final Map<String, Set<RoleArtifact.OffTrackSignal>> reported = new ConcurrentHashMap<>();
    private final Map<String, PendingSignals> pendingSignals = new ConcurrentHashMap<>();

    /** The signals detected for an appended entry whose commit could not return because lock cleanup failed. */
    private record PendingSignals(String generationId, int attempt, List<ActivitySignal> signals) {

        PendingSignals {
            signals = List.copyOf(signals);
        }
    }

    /**
     * @param journal  the journal of the task's scope
     * @param tasks    the facts of the served task
     * @param protocol where an off-track signal is reported
     * @param detector the detector of the activity signals
     * @param clock    the clock of the entry's instant
     */
    public ActivityRecorder(ActivityJournal journal, WorkerTaskActivity tasks, WorkerProtocol protocol,
            OffTrackDetector detector, InstantSource clock) {
        this.journal = Objects.requireNonNull(journal, "journal");
        this.tasks = Objects.requireNonNull(tasks, "tasks");
        this.protocol = Objects.requireNonNull(protocol, "protocol");
        this.detector = Objects.requireNonNull(detector, "detector");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Appends one activity entry and evaluates the signals it may raise.
     *
     * @param queueTaskId  the task
     * @param generationId the worker's generation
     * @param builder      the entry, without its sequence, attempt and instant
     * @return the entry as the journal wrote it
     * @throws TaskNotOpenException if the task's facts cannot be read
     */
    public ActivityEntry append(String queueTaskId, String generationId, ActivityEntry.ActivityEntryBuilder builder) {
        return append(queueTaskId, generationId, builder, _ -> {
        });
    }

    /**
     * Appends one activity entry, hands the written entry to the caller once the journal committed it, and only then
     * reports the signals the entry raised. A report that fails after the commit reaches the caller with the entry
     * already handed over, so the caller knows the entry is in the journal although the call threw.
     *
     * @param queueTaskId  the task
     * @param generationId the worker's generation
     * @param builder      the entry, without its sequence, attempt and instant
     * @param onWritten    receives the entry as the journal wrote it, before any signal is reported
     * @return the entry as the journal wrote it
     * @throws TaskNotOpenException if the task's facts cannot be read
     */
    ActivityEntry append(String queueTaskId, String generationId, ActivityEntry.ActivityEntryBuilder builder,
            Consumer<ActivityEntry> onWritten) {
        Objects.requireNonNull(onWritten, "onWritten");
        var facts = tasks.facts(queueTaskId).orElseThrow(() -> new TaskNotOpenException(queueTaskId));
        var at = clock.instant();
        var committed = new ActivityEntry[1];
        var detected = new ArrayList<ActivitySignal>();
        var key = queueTaskId + "#" + facts.attempt();
        try {
            journal.appendNext(queueTaskId,
                    seq -> builder.seq(seq).attempt(facts.attempt()).at(at).build(),
                    entries -> {
                        var raised = EnumSet.noneOf(RoleArtifact.OffTrackSignal.class);
                        raised.addAll(facts.alreadyRaised());
                        raised.addAll(OffTrackDetector.raisedOf(entries, facts.attempt()));
                        raised.addAll(reported.getOrDefault(key, Set.of()));
                        detected.addAll(detector.detect(facts.attempt(), entries, facts.role(), raised, facts.builds()));
                    }, entry -> {
                        committed[0] = entry;
                        onWritten.accept(entry);
                    });
        } catch (UncheckedIOException failure) {
            if (committed[0] != null && !detected.isEmpty()) {
                pendingSignals.put(queueTaskId, new PendingSignals(generationId, facts.attempt(), detected));
            }
            throw failure;
        }
        if (!detected.isEmpty()) {
            pendingSignals.put(queueTaskId, new PendingSignals(generationId, facts.attempt(), detected));
            deliverPending(queueTaskId);
        }
        return committed[0];
    }

    /**
     * Drops the pending report of a task, without touching the signals already reported for it. Called when a report
     * fails at the attempt's end: the attempt ends anyway and the failed report is not made again.
     *
     * @param queueTaskId the task whose pending report is dropped
     */
    void forgetPending(String queueTaskId) {
        pendingSignals.remove(queueTaskId);
    }

    /**
     * Delivers the signals of an entry whose journal commit was followed by a cleanup failure: the entry stands, and
     * the retry delivers its report instead of losing it. A report that throws keeps its signal and the signals behind
     * it pending, so a later call delivers the rest without repeating a signal already reported.
     *
     * @param queueTaskId the task whose pending report is delivered
     */
    void deliverPending(String queueTaskId) {
        var pending = pendingSignals.get(queueTaskId);
        if (pending == null) {
            return;
        }
        var remaining = new ArrayList<>(pending.signals());
        try {
            while (!remaining.isEmpty()) {
                report(queueTaskId, pending.generationId(), pending.attempt(), remaining.getFirst());
                remaining.removeFirst();
            }
        } finally {
            if (remaining.isEmpty()) {
                pendingSignals.remove(queueTaskId, pending);
            } else {
                pendingSignals.put(queueTaskId, new PendingSignals(pending.generationId(), pending.attempt(),
                        remaining));
            }
        }
    }

    @SuppressWarnings("java:S1181")
    private void report(String queueTaskId, String generationId, int attempt, ActivitySignal signal) {
        try {
            protocol.offTrack(WorkerProtocol.OffTrackReport.builder()
                    .generationId(generationId)
                    .queueTaskId(queueTaskId)
                    .attempt(attempt)
                    .signal(signal.signal().wireName())
                    .action(signal.action().wireName())
                    .measurement(signal.measurement())
                    .threshold(signal.threshold())
                    .at(clock.instant())
                    .build());
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException failure) {
            throw new OffTrackReportFailure(failure.getMessage(), failure);
        }
        reported.computeIfAbsent(queueTaskId + "#" + attempt,
                ignored -> EnumSet.noneOf(RoleArtifact.OffTrackSignal.class)).add(signal.signal());
    }

    /**
     * Appends the attempt's end, or answers the end the journal already holds for the attempt when it names the same
     * end.
     * <p>
     * The journal commits the line inside its lock transaction and its close can still throw after that write, so a
     * caller that retried on the throw must not append a second end. The committed entry is the authority: the retry
     * reads the journal's end entry of the attempt and answers it only when it names the retry's own end; a retry with
     * a different end appends that one.
     *
     * @param queueTaskId  the task
     * @param generationId the worker's generation
     * @param end          the end this call writes
     * @param builder      the end entry, without its sequence, attempt and instant
     * @param onWritten    receives the entry as the journal wrote it
     * @return the attempt's end entry for that end
     * @throws TaskNotOpenException if the task's facts cannot be read
     */
    ActivityEntry appendEnd(String queueTaskId, String generationId, String end,
            ActivityEntry.ActivityEntryBuilder builder, Consumer<ActivityEntry> onWritten) {
        var facts = tasks.facts(queueTaskId).orElseThrow(() -> new TaskNotOpenException(queueTaskId));
        var committed = committedEnd(queueTaskId, facts.attempt(), end);
        if (committed.isPresent()) {
            return committed.get();
        }
        return append(queueTaskId, generationId, builder, onWritten);
    }

    /**
     * Appends the end of an attempt whose task closed, or answers the end the journal already holds for the attempt
     * when it names the same end.
     *
     * @param queueTaskId the task
     * @param attempt     the attempt the entry belongs to
     * @param end         the end this call writes
     * @param builder     the end entry, without its sequence, attempt and instant
     * @return the attempt's end entry for that end
     */
    ActivityEntry appendClosedEnd(String queueTaskId, int attempt, String end,
            ActivityEntry.ActivityEntryBuilder builder) {
        var committed = committedEnd(queueTaskId, attempt, end);
        if (committed.isPresent()) {
            return committed.get();
        }
        return appendClosed(queueTaskId, attempt, builder);
    }

    /**
     * Reads the journal's end entry of the attempt that names the end the caller intends to write. Any recorded row of
     * that end is the retry's own, not only the last one, so a retry after an end of another reason was appended does
     * not duplicate the end it already wrote; a retry naming an end the journal does not hold appends that one.
     *
     * @param queueTaskId the task
     * @param attempt     the attempt
     * @param end         the end the caller intends to write
     * @return the attempt's committed end entry for that end, empty otherwise
     */
    private Optional<ActivityEntry> committedEnd(String queueTaskId, int attempt, String end) {
        for (var entry : journal.entries(queueTaskId)) {
            if (entry.kind() == ActivityEntry.Kind.ATTEMPT_END && entry.attempt() == attempt
                    && end.equals(entry.end())) {
                return Optional.of(SecretRedactor.redact(entry));
            }
        }
        return Optional.empty();
    }

    /**
     * Appends one entry of an attempt whose task closed, with the attempt the caller read while it was open: the task's
     * facts are gone by then, so no off-track signal is evaluated on a closed attempt, and the entry still carries the
     * attempt it belongs to. Used for the tail a worker wrote before its task closed and for that attempt's end.
     *
     * @param queueTaskId  the task
     * @param attempt      the attempt the entry belongs to
     * @param builder      the entry, without its sequence, attempt and instant
     * @return the entry as the journal wrote it
     */
    public ActivityEntry appendClosed(String queueTaskId, int attempt,
            ActivityEntry.ActivityEntryBuilder builder) {
        return appendClosed(queueTaskId, attempt, builder, _ -> {
        });
    }

    /**
     * Appends one entry of an attempt whose task closed and tells the caller once the journal holds it, before the
     * transaction releases its locks.
     *
     * @param queueTaskId  the task
     * @param attempt      the attempt the entry belongs to
     * @param builder      the entry, without its sequence, attempt and instant
     * @param onWritten    receives the entry as the journal wrote it
     * @return the entry as the journal wrote it
     */
    public ActivityEntry appendClosed(String queueTaskId, int attempt,
            ActivityEntry.ActivityEntryBuilder builder, Consumer<ActivityEntry> onWritten) {
        Objects.requireNonNull(queueTaskId, "queueTaskId");
        Objects.requireNonNull(builder, "builder");
        Objects.requireNonNull(onWritten, "onWritten");
        var at = clock.instant();
        var committed = new ActivityEntry[1];
        journal.appendNext(queueTaskId, seq -> builder.seq(seq).attempt(attempt).at(at).build(),
                entries -> {
                }, entry -> {
                    committed[0] = entry;
                    onWritten.accept(entry);
                });
        return committed[0];
    }

    /**
     * Forgets the signals reported for a task whose attempt ended, so a successor attempt and a long-lived runtime do
     * not accumulate entries.
     *
     * @param queueTaskId the task
     */
    public void forget(String queueTaskId) {
        reported.keySet().removeIf(key -> key.startsWith(queueTaskId + "#"));
        pendingSignals.remove(queueTaskId);
    }
}
