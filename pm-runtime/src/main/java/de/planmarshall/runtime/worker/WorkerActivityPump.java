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
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.build.BuildLogText;
import de.planmarshall.core.queue.ActivityEntry;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.queue.SecretRedactor;
import de.planmarshall.core.spi.ChatReplySink;
import de.planmarshall.runtime.job.JobEvidence.LogState;
import de.planmarshall.runtime.job.JobLog;
import de.planmarshall.runtime.log.RuntimeLogMessages;

/**
 * Reads a running worker's output stream into its task's activity journal (Model Work § Output Read While the Worker
 * Runs): each complete line the job log gained since the previous pass is mapped through the harness's profile and
 * appended as it arrives, and a line that matches no mapping is counted, never shown.
 * <p>
 * The pump keeps the byte offset of the log it has read and the task the offset belongs to, so a line the warm worker
 * wrote for one task is never appended to the next one: a pump that is asked for another task first closes the attempt
 * it read — its tail and its {@code attempt_end} — and only then reads the new task. That close is also what a task
 * whose lease ended without an end path gets, so every attempt carries its own lines and one end entry per end reason:
 * a retry of a finish that threw after its end was committed appends no second end of the same reason, and a retry that
 * names another end appends that one because the journal does not hold it.
 * <p>
 * A log that cannot be read when a warm worker takes its next task delays that close and moves no line: the pump keeps
 * the length the log had at the hand-over, and once the log can be read it closes the old attempt with the lines up to
 * there and reads the new task from there on (ADR {@code runtime-worker/044}). Where the length cannot be had either,
 * the lines up to the first length the pump learns afterwards are in doubt: they are given to neither task and are
 * named, by their number alone, in the runtime's log.
 * <p>
 * The stream of a worker is one JSON document per line, so the pump reads the lines as the worker wrote them
 * ({@link JobLog#readRawLines(long, long)}) and never a masked window: a mask laid over a line can break its document,
 * and a quote that one event opens behind a credential label would hide every event up to the next quote. A raw line
 * does not leave this package. It is mapped here, and what leaves is a value: an entry for the journal, which the
 * recorder and the journal mask part by part and whose text the pump masks up to the end of a key block that an
 * earlier text of the same attempt left open, a path for the file-change observation, which only compares it, a model
 * identifier for the watch, which the pump masks, and, for a task that writes the reply of a chat ({@link ReplyFeed}),
 * the whole text of a line for the reply's sink, which masks its own text. A line that matches no mapping is counted
 * and its content is never logged.
 * <p>
 * A take of the file-change observation that keeps failing does not leave the log unread (PLAN-V2-270 D6): the pump
 * reads the lines regardless, and a missing baseline switches off only the file-change signals, logged once per attempt
 * through {@link RuntimeLogMessages}. The activity entries, the {@code model_differs} decision and the
 * {@code repeating}, {@code no_progress} and {@code edit_churn} signals therefore keep being evaluated while git is
 * unwell; only the runtime's own {@code file_changed} entries wait for a take, and a write made during the gap is folded
 * into the next successful baseline rather than replayed as its own entry.
 *
 * @since 0.1
 */
public final class WorkerActivityPump {

    /** Stands in a message where the worker held no task. */
    private static final String NO_TASK = "none";

    private static final String QUEUE_TASK_ARGUMENT = "queueTaskId";

    private static final CuiLogger LOGGER = new CuiLogger(WorkerActivityPump.class);

    private final ActivityEventMapper mapper;
    private final ActivityRecorder recorder;
    private final ServedModelWatch watch;
    private final @Nullable FileChangeObserver observer;
    private final ReplyFeed replies;
    private @Nullable String task;
    private int attempt;
    private long offset;
    private int unmapped;
    private int batchSkipped;
    private int batchEntries;
    private int batchObserved;
    private int batchRegistered;
    private long batchOffset = -1;
    private @Nullable Ended ended;
    private boolean baselineWarned;
    /**
     * Whether a text of the tracked attempt left a key block open, so the texts behind it are masked up to its end. The
     * mark belongs to the attempt and not to one read: a worker's stream gives the lines of one key as events of their
     * own, and two reads of the log can part them anywhere. It lasts until a text closes the block or the attempt ends;
     * a block that never closes masks every later text of that attempt.
     */
    private boolean keyBlockOpen;

    /** The tasks handed over since the tracked attempt could last be closed, in their order. */
    private final List<Handover> handovers = new ArrayList<>();

    /** The task handed over last when its attempt was never begun: the lines from there on are no other task's. */
    private @Nullable String unopened;

    /** How often the worker was handed a task, which tells a close that it comes too late. */
    private int offers;

    /**
     * @param mapper   the harness's line mapper
     * @param recorder where a mapped entry is written
     */
    public WorkerActivityPump(ActivityEventMapper mapper, ActivityRecorder recorder) {
        this(mapper, recorder, ServedModelWatch.recordingNothing(), null);
    }

    /**
     * @param mapper   the harness's line mapper
     * @param recorder where a mapped entry is written
     * @param watch    the attempt's watch of the model that answered its turns
     */
    public WorkerActivityPump(ActivityEventMapper mapper, ActivityRecorder recorder, ServedModelWatch watch) {
        this(mapper, recorder, watch, null);
    }

    /**
     * @param mapper   the harness's line mapper
     * @param recorder where a mapped entry is written
     * @param watch    the attempt's watch of the model that answered its turns
     * @param observer the runtime's own observation of the worker's worktree; {@code null} when the role or the
     *                 working directory is not observed
     */
    public WorkerActivityPump(ActivityEventMapper mapper, ActivityRecorder recorder, ServedModelWatch watch,
            @Nullable FileChangeObserver observer) {
        this(mapper, recorder, watch, observer, _ -> Optional.empty());
    }

    /**
     * @param mapper   the harness's line mapper
     * @param recorder where a mapped entry is written
     * @param watch    the attempt's watch of the model that answered its turns
     * @param observer the runtime's own observation of the worker's worktree; {@code null} when the role or the
     *                 working directory is not observed
     * @param replies  the reply of a chat a task writes, which is fed the whole text of its lines
     */
    public WorkerActivityPump(ActivityEventMapper mapper, ActivityRecorder recorder, ServedModelWatch watch,
            @Nullable FileChangeObserver observer, ReplyFeed replies) {
        this.mapper = Objects.requireNonNull(mapper, "mapper");
        this.recorder = Objects.requireNonNull(recorder, "recorder");
        this.watch = Objects.requireNonNull(watch, "watch");
        this.observer = observer;
        this.replies = Objects.requireNonNull(replies, "replies");
    }

    /**
     * Names the reply of a chat that a task writes ({@code chat-reply}), so the pump can feed it. The pump is the one
     * place that holds a line of the worker as the worker wrote it, so it is the one place that can hand a reply the
     * whole text of a line: the journal's entry of the same line is cut to its bound and masked.
     * <p>
     * A line is fed at most once, after its journal entry is written. A sink that throws on a line is not handed that
     * line again, because the entry is written and the next pass goes on behind it: the reply keeps what it took
     * before it threw, and a step whose write failed is missing from the reply while the journal holds it.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface ReplyFeed {

        /**
         * @param queueTaskId the task whose lines the pump reads
         * @return the sink of the reply the task writes; empty for a task that writes none and for a reply that is
         *         gone
         */
        Optional<ChatReplySink> replyOf(String queueTaskId);
    }

    /**
     * Notes the length of the log at the moment the worker is handed a task, before it can write a line for it. The
     * attempt may be begun later, when the task's facts can be read; it still starts at this length. When it is never
     * begun, the attempt before still ends there, and the lines after it go to no other task. The first task a worker
     * is handed has no length to note while nothing of the log is read: the lines the worker wrote at its start are
     * its own, also when its attempt is begun only after a pass that could not read its facts.
     *
     * @param queueTaskId the task the worker is handed
     * @param log         the worker's job log
     */
    synchronized void offered(String queueTaskId, JobLog log) {
        Objects.requireNonNull(queueTaskId, QUEUE_TASK_ARGUMENT);
        offers++;
        if (offers == 1 && task == null && unopened == null && offset == 0 && handovers.isEmpty()) {
            // the first task of the log: what the worker wrote at its start is read with it, so nothing lies before it
            unopened = queueTaskId;
            return;
        }
        var known = handovers.isEmpty() ? queueTaskId.equals(unopened) : handovers.getLast().isOffer(queueTaskId);
        if (!known) {
            note(queueTaskId, null, log);
        }
    }

    /** @return how often the worker was handed a task so far, for {@link #close(String, JobLog, int)} */
    synchronized int offers() {
        return offers;
    }

    /**
     * Begins the attempt when the task is handed to the worker: closes the attempt this pump read before, starts the
     * model watch over and takes the observation's baseline before the worker can write, so a write that precedes the
     * attempt's first output line is observed instead of being folded into the baseline. The pump reads no line here;
     * the next {@link #pump} reads the lines the worker wrote after the hand-over.
     *
     * @param queueTaskId  the task the worker is handed
     * @param generationId the worker's generation
     * @param attempt      the attempt of that task
     * @param log          the worker's job log
     * @return whether the attempt has begun: {@code false} when the previous attempt's tail cannot be read yet; the
     *         length of the log at this hand-over is kept then, and a later call closes that attempt up to it
     */
    synchronized boolean begin(String queueTaskId, String generationId, int attempt, JobLog log) {
        Objects.requireNonNull(queueTaskId, QUEUE_TASK_ARGUMENT);
        Objects.requireNonNull(log, "log");
        noteHandover(queueTaskId, attempt, log);
        if (!closeHandedOver(generationId, log)) {
            return false;
        }
        var fresh = task == null;
        // Tracked before anything below can throw: the hand-over is used up, and a later one has to find this attempt.
        track(queueTaskId, attempt);
        if (fresh) {
            baselineWarned = false;
            // The watch restarts when an attempt begins, never on a baseline retry.
            watch.restart();
        }
        if (observer != null && (fresh || !observer.hasBaseline())) {
            observer.beginAttempt();
        }
        return true;
    }

    /**
     * Appends every complete line the log gained since the previous pass, into the task the generation holds. A line
     * of the attempt this pump read before is appended to that attempt first, with its end, so no line is attributed
     * to a task that did not write it.
     *
     * @param queueTaskId  the task the worker holds
     * @param generationId the worker's generation
     * @param attempt      the attempt of that task
     * @param log          the worker's job log
     * @return the number of entries appended
     */
    public synchronized int pump(String queueTaskId, String generationId, int attempt, JobLog log) {
        Objects.requireNonNull(queueTaskId, QUEUE_TASK_ARGUMENT);
        Objects.requireNonNull(log, "log");
        deliverPending(queueTaskId);
        noteHandover(queueTaskId, attempt, log);
        if (!closeHandedOver(generationId, log)) {
            // The previous attempt's tail cannot be read yet: switching now would append its lines to the next task.
            return 0;
        }
        var fresh = task == null;
        // Tracked before the append can throw: the hand-over is used up, and the close has to find this attempt.
        track(queueTaskId, attempt);
        if (fresh) {
            baselineWarned = false;
            // The closing attempt's served models stay readable until the next attempt begins, when the watch starts
            // over from the launch model (ADR 023, amended 2026-12-04). A baseline retry is no new attempt.
            watch.restart();
        }
        if (observer != null && !observer.hasBaseline()) {
            observer.beginAttempt();
        }
        if (observer != null && !observer.hasBaseline() && !baselineWarned) {
            // A persistently failing take no longer blinds the attempt's supervision: the lines are read below and only
            // the file-change signals are off. Naming it once per attempt keeps a dead observation visible.
            LOGGER.warn(RuntimeLogMessages.WARN.OBSERVATION_WITHOUT_BASELINE, queueTaskId);
            baselineWarned = true;
        }
        var read = log.readRawLines(offset, Long.MAX_VALUE);
        return read instanceof JobLog.Lines lines ? appendLines(queueTaskId, generationId, attempt, lines, false) : 0;
    }

    /**
     * Appends the tail of the attempt the pump read and its end, for a task whose lease ended without an end path (a
     * warm worker whose task closed). The task's facts are gone by then, so the entries carry the attempt the pump
     * read and no off-track signal is evaluated on a closed attempt. A tail that cannot be read leaves the attempt
     * open, so its lines are never appended to a later task. A task that was handed over while the tail of the one
     * before could not be read is closed the same way, after that one.
     *
     * @param generationId the worker's generation
     * @param log          the worker's job log
     * @return the attempt's end entry, the one a failed finish committed if there is one; empty when the pump read no
     *         task or the tail cannot be read yet
     */
    public synchronized Optional<ActivityEntry> close(String generationId, JobLog log) {
        if (!closePrevious(generationId, log)) {
            return Optional.empty();
        }
        return Optional.ofNullable(closeTracked(generationId, log, null).entry());
    }

    /**
     * As {@link #close(String, JobLog)}, unless the worker was handed a task since the caller decided to close: the
     * attempt this pump holds then is that task's, and the hand-over ends the one before.
     *
     * @param generationId the worker's generation
     * @param log          the worker's job log
     * @param offers       the {@link #offers()} the caller read before it saw that the worker holds no task
     * @return the attempt's end entry; empty also when a task was handed over since
     */
    synchronized Optional<ActivityEntry> close(String generationId, JobLog log, int offers) {
        return offers == this.offers ? close(generationId, log) : Optional.empty();
    }

    /**
     * Closes the attempts before the task handed over last and needs no fact of that task. Its own attempt goes on when
     * it was begun; when it was not, because its facts cannot be read yet, it still starts at its hand-over when it is
     * begun later.
     *
     * @param generationId the worker's generation
     * @param log          the worker's job log
     * @return whether no attempt before the last hand-over is open any more
     */
    synchronized boolean closePrevious(String generationId, JobLog log) {
        Objects.requireNonNull(log, "log");
        var last = lastHandover();
        if (!closeHandedOver(generationId, log)) {
            return false;
        }
        last.filter(handover -> handover.attempt() != null).ifPresent(this::track);
        return true;
    }

    /**
     * Names the number of the lines of a task whose attempt was never begun, when its worker has ended: no hand-over
     * follows that would name them.
     *
     * @param log the worker's job log
     */
    synchronized void leaveUnopened(JobLog log) {
        if (unopened != null && log.readRawLines(offset, Long.MAX_VALUE) instanceof JobLog.Lines lines) {
            passOver(unopened, null, lines);
        }
    }

    /**
     * Notes the hand-over an attempt begins with, unless the pump reads that attempt already: with the length the
     * supervisor had it note for the task, or with the length of the log now. The first task of the log needs none: what
     * the worker writes at its start, before that task, is read with it. Neither does one nobody told of while no
     * attempt is tracked, nor one whose hand-over is where the pump stands.
     */
    private void noteHandover(String queueTaskId, int attempt, JobLog log) {
        var offered = !handovers.isEmpty() && handovers.getLast().isOffer(queueTaskId) ? handovers.removeLast() : null;
        if (isRead(queueTaskId, attempt, offered != null)) {
            return;
        }
        if (offered == null) {
            note(queueTaskId, attempt, log);
        } else {
            handovers.add(offered.toBuilder().attempt(attempt).build());
        }
    }

    /** Whether the attempt is the last one handed over or tracked, or nothing lies before it. */
    private boolean isRead(String queueTaskId, int attempt, boolean offered) {
        if (!handovers.isEmpty()) {
            return handovers.getLast().names(queueTaskId, attempt);
        }
        if (task == null) {
            return unopened == null ? !offered || offset == 0 : unopened.equals(queueTaskId);
        }
        return task.equals(queueTaskId) && this.attempt == attempt;
    }

    /** Adds a hand-over at the length the log has now, which also bounds the lines in doubt before it. */
    private void note(String queueTaskId, @Nullable Integer attempt, JobLog log) {
        var length = log.length();
        length.ifPresent(this::learnLength);
        handovers.add(Handover.builder().queueTaskId(queueTaskId).attempt(attempt).exact(true)
                .length(length.isPresent() ? length.getAsLong() : null).build());
    }

    private Optional<Handover> lastHandover() {
        return handovers.isEmpty() ? Optional.empty() : Optional.of(handovers.getLast());
    }

    /**
     * Gives every hand-over whose length could not be had the length of the log now: the lines before it are in doubt,
     * and what the log gains from here on was written after that hand-over.
     */
    private void learnLength(long length) {
        handovers.replaceAll(handover -> handover.length() != null ? handover
                : handover.toBuilder().length(length).exact(false).build());
    }

    /** Drops the hand-overs of the tracked task itself: a task that is handed over again goes on. */
    private void dropRepeated() {
        while (!handovers.isEmpty() && task != null && handovers.getFirst().isOffer(task)) {
            handovers.removeFirst();
        }
    }

    /**
     * Closes the tracked attempt and every later one that was handed over since, each with the lines up to the next
     * hand-over; the task handed over last is left for the caller to begin.
     *
     * @return whether no attempt before the last hand-over is open any more
     */
    private boolean closeHandedOver(String generationId, JobLog log) {
        if (handovers.stream().anyMatch(handover -> handover.length() == null)) {
            log.length().ifPresent(this::learnLength);
        }
        dropRepeated();
        while (!handovers.isEmpty()) {
            var next = handovers.getFirst();
            if (!closeTracked(generationId, log, next).switched()) {
                return false;
            }
            handovers.removeFirst();
            if (next.attempt() == null) {
                unopened = next.queueTaskId();
            } else if (!handovers.isEmpty()) {
                track(next);
            }
            dropRepeated();
        }
        return true;
    }

    /** Tracks an attempt that was handed over while the one before it was still open. */
    private void track(Handover handover) {
        watch.restart();
        track(handover.queueTaskId(), Objects.requireNonNull(handover.attempt(), "attempt"));
    }

    private void track(String queueTaskId, int attempt) {
        task = queueTaskId;
        this.attempt = attempt;
        unopened = null;
    }

    /**
     * Closes the tracked attempt: its tail, its end and the recorder's state for the task. A read of the tail that can
     * heal ({@code UNREADABLE}) answers no switch, because the lines it would leave behind are the next task's if the
     * pump moved on; a log that does not exist and one that shrank close the attempt with the lines they offered. So
     * does a hand-over whose length is not known as long as the log is there.
     * <p>
     * An end a finish of the same task committed before it threw is the attempt's end, of any end reason: the close
     * reads the tail as
     * always, so the offset leaves no line for the next task, but it answers that end and appends no second one.
     *
     * @param generationId the worker's generation
     * @param log          the worker's job log
     * @param handover     the hand-over that ended the attempt; {@code null} when none did and the log is read to its
     *                     end
     * @return whether the pump may move on, and the entry written when it closed an attempt
     */
    private Closed closeTracked(String generationId, JobLog log, @Nullable Handover handover) {
        var closed = task;
        if (closed == null && handover == null) {
            return new Closed(true, null);
        }
        if (!readTail(closed, generationId, log, handover)) {
            return new Closed(false, null);
        }
        unopened = null;
        if (closed == null) {
            return new Closed(true, null);
        }
        var kept = ended;
        var written = kept != null && kept.queueTaskId().equals(closed) ? kept.entry()
                : recorder.appendClosedEnd(closed, attempt, QueueTaskRecord.AttemptEnd.CLOSED.wireName(),
                ActivityEntry.builder()
                        .source(ActivityEntry.Source.SERVER)
                        .kind(ActivityEntry.Kind.ATTEMPT_END)
                        .end(QueueTaskRecord.AttemptEnd.CLOSED.wireName())
                        .unmappedLines(unmapped));
        unmapped = 0;
        task = null;
        keyBlockOpen = false;
        recorder.forget(closed);
        if (observer != null) {
            observer.forget();
        }
        ended = null;
        baselineWarned = false;
        return new Closed(true, written);
    }

    /**
     * Reads the log up to the hand-over, or to its end without one: the lines go to the tracked attempt, or to no task.
     *
     * @return whether the log could be read as far as the close needs it
     */
    private boolean readTail(@Nullable String closed, String generationId, JobLog log, @Nullable Handover handover) {
        var until = handover == null ? Long.valueOf(Long.MAX_VALUE) : handover.length();
        var read = log.readRawLines(offset, until == null ? Long.MAX_VALUE : until);
        var state = read instanceof JobLog.Unavailable unavailable ? unavailable.state() : LogState.READABLE;
        if (state == LogState.UNREADABLE || (until == null && state != LogState.MISSING)) {
            // Without the length of a log that is there the close waits too: the next call learns it.
            return false;
        }
        if (read instanceof JobLog.Lines lines) {
            if (closed != null && (handover == null || handover.exact())) {
                appendLines(closed, generationId, attempt, lines, true);
            } else {
                passOver(closed, handover, lines);
            }
        }
        return true;
    }

    /**
     * Appends the attempt's end with the count of the lines that matched no mapping, once per end reason.
     * <p>
     * The pump keeps the end the journal committed before anything later in the call can throw — the report of an
     * off-track signal the end raised is such a step. A retry of a finish that threw after the commit therefore
     * appends no second end: it answers the end that is in the journal. A retry that names another end appends that
     * one, because the journal does not hold it (the operator's L9 decision: the retry compares its own end with the
     * committed one, never answering an earlier end unread). A pending off-track report is delivered after the end is
     * in the journal, so a report that keeps failing cannot keep the attempt's end out of it. A report of an off-track
     * signal that fails at the end of an attempt is not made again: the pending report is dropped and the supervision
     * path completes the generation's end and drops the pump.
     *
     * @param queueTaskId  the task the worker held
     * @param generationId the worker's generation
     * @param end          how the attempt ended
     * @return the written entry
     */
    public synchronized ActivityEntry finish(String queueTaskId, String generationId, QueueTaskRecord.AttemptEnd end) {
        Objects.requireNonNull(queueTaskId, QUEUE_TASK_ARGUMENT);
        Objects.requireNonNull(end, "end");
        dropRepeated();
        // With a hand-over open the lines counted so far are those of an attempt before, whose tail is not read yet.
        var ownUnmapped = handovers.isEmpty() ? unmapped : 0;
        var kept = ended;
        final ActivityEntry written;
        try {
            written = kept != null && kept.queueTaskId().equals(queueTaskId)
                    && kept.entry().end().equals(end.wireName()) ? kept.entry()
                    : recorder.appendEnd(queueTaskId, generationId, end.wireName(), ActivityEntry.builder()
                    .source(ActivityEntry.Source.SERVER)
                    .kind(ActivityEntry.Kind.ATTEMPT_END)
                    .end(end.wireName())
                    .unmappedLines(ownUnmapped), entry -> ended = new Ended(queueTaskId, entry));
            recorder.deliverPending(queueTaskId);
        } catch (OffTrackReportFailure failure) {
            recorder.forgetPending(queueTaskId);
            throw failure;
        }
        unmapped = 0;
        task = null;
        keyBlockOpen = false;
        handovers.clear();
        unopened = null;
        recorder.forget(queueTaskId);
        if (observer != null) {
            observer.forget();
        }
        ended = null;
        baselineWarned = false;
        return written;
    }

    /** @return the number of lines that matched no mapping since the last end */
    public int unmappedLines() {
        return unmapped;
    }

    /**
     * Passes over lines that are given to no task. Those between the last line read and the first length known after a
     * hand-over nobody can attribute, and those of a task whose attempt was never begun have no attempt to lie under:
     * their number is named, their content is never logged. Those a worker wrote while it held no task are known to
     * belong to none, and nothing is named. The number counts the lines as the worker wrote them; so does the count of
     * the lines that matched no mapping.
     */
    private void passOver(@Nullable String closed, @Nullable Handover handover, JobLog.Lines lines) {
        var count = lines.lines().size() - (batchOffset == offset ? batchSkipped : 0);
        if (count > 0 && (unopened != null || handover != null && !handover.exact())) {
            LOGGER.warn(RuntimeLogMessages.WARN.WORKER_LINES_NOT_ATTRIBUTABLE, count,
                    Objects.requireNonNullElse(closed == null ? unopened : closed, NO_TASK),
                    handover == null ? NO_TASK : handover.queueTaskId());
        }
        nextBatch(lines);
    }

    private void nextBatch(JobLog.Lines lines) {
        offset = lines.nextOffset();
        batchOffset = -1;
        batchSkipped = 0;
        batchEntries = 0;
        batchObserved = 0;
        batchRegistered = 0;
    }

    private int appendLines(String queueTaskId, String generationId, int attempt, JobLog.Lines lines, boolean closed) {
        if (batchOffset != offset) {
            // A new batch: nothing of it has been appended yet.
            batchOffset = offset;
            batchSkipped = 0;
            batchEntries = 0;
            batchObserved = 0;
            batchRegistered = 0;
        }
        var appended = 0;
        // Register each line's harness paths once, before the first take of the batch: a harness line that follows an
        // earlier tool_result of the same batch names a write the take already sees, so the runtime would append the
        // same write a second time. A retry does not register any line again, so a later write to a path a line named
        // is still observed after the earlier take has retired that report.
        var lineIndex = 0;
        for (var line : lines.lines()) {
            lineIndex++;
            if (lineIndex > batchRegistered) {
                mapper.changedPaths(line).forEach(this::observerReported);
            }
        }
        batchRegistered = lines.lines().size();
        var index = 0;
        for (var line : lines.lines()) {
            index++;
            if (index > batchSkipped) {
                appended += appendLine(queueTaskId, generationId, attempt, line, closed, index);
            } else if (!closed && index == batchObserved) {
                // The failed pass committed this line's entry and threw while observing it: the observation runs now.
                appended += observe(queueTaskId, generationId);
                batchObserved = 0;
            }
        }
        nextBatch(lines);
        return appended;
    }

    /** Delivers a pending report without keeping the pump from reading; a failing one stays pending for a later pass. */
    private void deliverPending(String queueTaskId) {
        try {
            recorder.deliverPending(queueTaskId);
        } catch (OffTrackReportFailure _) {
            // The report stays pending and is tried again on a later pass.
        }
    }

    /**
     * Appends one line of the batch and its observation, and records how much of the batch is committed so a retry
     * resumes behind the last entry written: a failure in the middle of a line leaves the entries already written and
     * the retry appends the rest of the line, so none stands twice.
     *
     * @return the number of entries appended
     */
    private int appendLine(String queueTaskId, String generationId, int attempt, String line, boolean closed,
            int index) {
        var appended = 0;
        deliverPending(queueTaskId);
        if (appendModelChange(queueTaskId, generationId, attempt, line, closed)) {
            appended++;
        }
        // A text that follows one which left a key block open is masked up to the block's end: a worker's stream gives
        // the lines of one block as events of their own, and the mask of each value alone finds no marker in them.
        var mapped = mapper.map(line, keyBlockOpen);
        if (mapped.isEmpty()) {
            unmapped++;
            batchSkipped = index;
            batchEntries = 0;
            return appended;
        }
        var open = keyBlockOpenBehind(line);
        for (var position = batchEntries; position < mapped.size(); position++) {
            var entry = builder(mapped.get(position));
            var committed = position + 1;
            if (closed) {
                // Committed: a retry of a failed line resumes behind this entry, before any lock cleanup can throw.
                recorder.appendClosed(queueTaskId, attempt, entry, _ -> batchEntries = committed);
            } else {
                // Committed: a retry of a failed line resumes behind this entry, before any report or close can throw.
                recorder.append(queueTaskId, generationId, entry, _ -> batchEntries = committed);
            }
            appended++;
        }
        // Every entry of the line stands: mark the line done and the key-block mark behind it. A pass repeated after
        // the reply feed or the observation threw goes on behind the line.
        batchSkipped = index;
        batchEntries = 0;
        keyBlockOpen = open;
        var observed = !closed
                && mapped.stream().anyMatch(entry -> entry.kind() == ActivityEntry.Kind.TOOL_RESULT);
        if (observed) {
            batchObserved = index;
        }
        feedReply(queueTaskId, line, mapped);
        if (observed) {
            appended += observe(queueTaskId, generationId);
            batchObserved = 0;
        }
        return appended;
    }

    /**
     * Whether a key block is open behind the line: only a text opens, continues or closes one. The whole line is read,
     * so a text the per-line entry bound excluded still updates the state for the lines behind it.
     */
    private boolean keyBlockOpenBehind(String line) {
        // The markers are looked for in the separator-free text the entries are masked from, without its escape
        // sequences, so a marker split over two blocks still opens or closes the block.
        return mapper.keyBlockText(line).map(BuildLogText::stripAnsi)
                .map(text -> SecretRedactor.leavesKeyBlockOpen(text, keyBlockOpen))
                .orElse(keyBlockOpen);
    }

    /**
     * Feeds the reply of a chat the entries of its task's line: the whole text of the line's text blocks, joined and
     * neither cut nor masked, since the reply masks its own text and a mask laid on a piece first can hide what a later
     * piece completes, once; and the kind of every other entry, from which the reply derives a step. The feed follows
     * the journal's entries of the line and is made once: the line counts as appended before the sink is called, so a
     * pass that is repeated after a sink threw goes on behind the line, and no piece is fed twice.
     */
    private void feedReply(String queueTaskId, String line, List<ActivityEventMapper.Mapped> mapped) {
        var reply = replies.replyOf(queueTaskId).orElse(null);
        if (reply == null) {
            return;
        }
        var blocks = mapper.replyBlocks(line);
        var textFed = false;
        for (var entry : mapped) {
            if (entry.kind() == ActivityEntry.Kind.TEXT) {
                if (!textFed) {
                    blocks.ifPresent(found -> feedText(reply, found));
                    textFed = true;
                }
            } else {
                reply.step(entry.kind());
            }
        }
        // The per-line entry bound can drop every text entry; the reply still gets the whole text of the line.
        if (!textFed) {
            blocks.ifPresent(found -> feedText(reply, found));
        }
    }

    private static void feedText(ChatReplySink reply, List<String> blocks) {
        if (blocks.size() > 1) {
            reply.textBlocks(blocks);
        } else {
            reply.text(blocks.getFirst());
        }
    }

    /**
     * Tells the observation that the harness itself named a path, so the runtime does not count the same write twice.
     */
    private void observerReported(@Nullable String path) {
        if (observer != null) {
            observer.harnessReported(path);
        }
    }

    /**
     * Takes the observation a {@code tool_result} entry owes and appends one runtime {@code file_changed} entry per
     * changed path. The take is not repeated in a closed pass: the lease has ended, so the tail the worker wrote before
     * the close is recorded by the harness lines it carried, never observed after the lease ended.
     *
     * @return the number of entries appended
     */
    private int observe(String queueTaskId, String generationId) {
        var fileChanges = this.observer;
        if (fileChanges == null || !fileChanges.hasBaseline()) {
            // Without a baseline the take cannot name what changed, so the file-change signals stay off; every other
            // signal of the entry is evaluated as usual.
            return 0;
        }
        var observed = 0;
        for (var path : fileChanges.afterToolResult()) {
            var entry = ActivityEntry.builder()
                    .source(ActivityEntry.Source.RUNTIME)
                    .kind(ActivityEntry.Kind.FILE_CHANGED)
                    .path(path);
            // The acknowledgement runs once the journal committed the entry and before any off-track report can throw,
            // so a retry after that report threw does not append the same write again.
            recorder.append(queueTaskId, generationId, entry, _ -> fileChanges.written(path));
            observed++;
        }
        fileChanges.committed();
        return observed;
    }

    /**
     * Asks the mapper for the model of one line and records a change through the watch, before the line's own entry.
     *
     * @return whether a {@code model_differs} entry was appended
     */
    private boolean appendModelChange(String queueTaskId, String generationId, int attempt, @Nullable String line,
            boolean closed) {
        // the watch keeps the identifier for the metrics of the attempt, so it is masked before it leaves the line
        var model = mapper.servedModel(line).flatMap(SecretRedactor::redactText).orElse(null);
        if (model == null) {
            // A line that reported no model offers no decision, so it commits none: committing here would advance the
            // watch past the pending change of an earlier line whose entry write failed.
            return false;
        }
        var change = watch.see(model).orElse(null);
        if (change == null) {
            watch.recorded();
            return false;
        }
        var entry = ActivityEntry.builder()
                .source(ActivityEntry.Source.SERVER)
                .kind(ActivityEntry.Kind.MODEL_DIFFERS)
                .launchModel(change.launch())
                .servedModel(change.served());
        // The watch advances once the entry is committed, before a cleanup failure can reach us: a failed write leaves
        // the change pending, and the retry of the same line offers it again instead of losing it.
        if (closed) {
            recorder.appendClosed(queueTaskId, attempt, entry, _ -> watch.recorded());
        } else {
            recorder.append(queueTaskId, generationId, entry, _ -> watch.recorded());
        }
        return true;
    }

    private static ActivityEntry.ActivityEntryBuilder builder(ActivityEventMapper.Mapped mapped) {
        var builder = ActivityEntry.builder()
                .source(ActivityEntry.Source.HARNESS)
                .kind(mapped.kind());
        return switch (mapped.kind()) {
            case TEXT -> builder.text(mapped.text()).truncated(mapped.truncated());
            case TOOL_CALL -> builder.tool(mapped.tool()).callId(mapped.callId());
            case TOOL_RESULT -> builder.result(mapped.result()).callId(mapped.callId());
            case FILE_CHANGED -> builder.path(mapped.path());
            case TURN -> builder.stopReason(mapped.stopReason()).usage(mapped.usage());
            default -> throw new IllegalArgumentException("Not a harness kind: " + mapped.kind());
        };
    }

    /**
     * What a close decided: whether the pump may move on to another task, and the entry it wrote when it closed one.
     *
     * @param switched whether the tracked attempt is closed, so another task may be read
     * @param entry    the written end entry; {@code null} when nothing was closed
     */
    private record Closed(boolean switched, @Nullable ActivityEntry entry) {
    }

    /**
     * A task that was handed to the worker while the attempt before it was still open.
     *
     * @param queueTaskId the task handed over
     * @param attempt     the attempt of that task; {@code null} while only the supervisor's offer is known
     * @param length      the length of the log that ends the attempt before; {@code null} while it cannot be had
     * @param exact       whether the length was read at the hand-over; the lines before a later one are in doubt
     */
    @Builder(toBuilder = true)
    private record Handover(String queueTaskId, @Nullable Integer attempt, @Nullable Long length, boolean exact) {

        boolean isOffer(String otherTask) {
            return attempt == null && queueTaskId.equals(otherTask);
        }

        boolean names(String otherTask, int otherAttempt) {
            return queueTaskId.equals(otherTask) && attempt != null && attempt == otherAttempt;
        }
    }

    /**
     * The end a finish wrote to the journal before a later step of that finish threw.
     *
     * @param queueTaskId the task whose attempt the end closes
     * @param entry       the end as the journal wrote it
     */
    private record Ended(String queueTaskId, ActivityEntry entry) {
    }
}
