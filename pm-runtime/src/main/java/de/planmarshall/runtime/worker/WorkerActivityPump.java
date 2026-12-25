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
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.queue.ActivityEntry;
import de.planmarshall.core.queue.QueueTaskRecord;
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

    private static final String QUEUE_TASK_ARGUMENT = "queueTaskId";

    private static final CuiLogger LOGGER = new CuiLogger(WorkerActivityPump.class);

    private final ActivityEventMapper mapper;
    private final ActivityRecorder recorder;
    private final ServedModelWatch watch;
    private final @Nullable FileChangeObserver observer;
    private @Nullable String task;
    private int attempt;
    private long offset;
    private int unmapped;
    private int batchSkipped;
    private int batchObserved;
    private long batchOffset = -1;
    private @Nullable Ended ended;
    private boolean baselineWarned;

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
        this.mapper = Objects.requireNonNull(mapper, "mapper");
        this.recorder = Objects.requireNonNull(recorder, "recorder");
        this.watch = Objects.requireNonNull(watch, "watch");
        this.observer = observer;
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
     * @return whether the hand-over may take place: {@code false} when the previous attempt's tail cannot be read yet
     */
    synchronized boolean begin(String queueTaskId, String generationId, int attempt, JobLog log) {
        Objects.requireNonNull(queueTaskId, QUEUE_TASK_ARGUMENT);
        Objects.requireNonNull(log, "log");
        var switching = task != null && (!task.equals(queueTaskId) || this.attempt != attempt);
        if (switching && !closeTracked(generationId, log).switched()) {
            return false;
        }
        if (task == null || switching) {
            baselineWarned = false;
            // The watch restarts when an attempt begins, never on a baseline retry.
            watch.restart();
        }
        if (task == null || switching || (observer != null && !observer.hasBaseline())) {
            if (observer != null) {
                observer.beginAttempt();
            }
            task = queueTaskId;
            this.attempt = attempt;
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
        var switching = task != null && (!task.equals(queueTaskId) || this.attempt != attempt);
        if (switching && !closeTracked(generationId, log).switched()) {
            // The previous attempt's tail cannot be read yet: switching now would append its lines to the next task.
            return 0;
        }
        if (task == null || switching) {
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
        var read = log.readLines(offset);
        var appended = read instanceof JobLog.Lines lines ? appendLines(queueTaskId, generationId, attempt, lines, false)
                : 0;
        task = queueTaskId;
        this.attempt = attempt;
        return appended;
    }

    /**
     * Appends the tail of the attempt the pump read and its end, for a task whose lease ended without an end path (a
     * warm worker whose task closed). The task's facts are gone by then, so the entries carry the attempt the pump
     * read and no off-track signal is evaluated on a closed attempt. A tail that cannot be read leaves the attempt
     * open, so its lines are never appended to a later task.
     *
     * @param generationId the worker's generation
     * @param log          the worker's job log
     * @return the attempt's end entry, the one a failed finish committed if there is one; empty when the pump read no
     *         task or the tail cannot be read yet
     */
    public synchronized Optional<ActivityEntry> close(String generationId, JobLog log) {
        Objects.requireNonNull(log, "log");
        return Optional.ofNullable(closeTracked(generationId, log).entry());
    }

    /**
     * Closes the tracked attempt: its tail, its end and the recorder's state for the task. A read of the tail that can
     * heal ({@code UNREADABLE}) answers no switch, because the lines it would leave behind are the next task's if the
     * pump moved on; a log that does not exist and one that shrank close the attempt with the lines they offered.
     * <p>
     * An end a finish of the same task committed before it threw is the attempt's end, of any end reason: the close
     * reads the tail as
     * always, so the offset leaves no line for the next task, but it answers that end and appends no second one.
     *
     * @param generationId the worker's generation
     * @param log          the worker's job log
     * @return whether the pump may move on, and the entry written when it closed an attempt
     */
    private Closed closeTracked(String generationId, JobLog log) {
        var closed = task;
        if (closed == null) {
            return new Closed(true, null);
        }
        var read = log.readLines(offset);
        if (read instanceof JobLog.Unavailable unavailable && unavailable.state() == LogState.UNREADABLE) {
            return new Closed(false, null);
        }
        if (read instanceof JobLog.Lines lines) {
            appendLines(closed, generationId, attempt, lines, true);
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
        recorder.forget(closed);
        if (observer != null) {
            observer.forget();
        }
        ended = null;
        baselineWarned = false;
        return new Closed(true, written);
    }

    /**
     * Appends the attempt's end with the count of the lines that matched no mapping, once per end reason.
     * <p>
     * The pump keeps the end the journal committed before anything later in the call can throw — the report of an
     * off-track signal the end raised is such a step. A retry of a finish that threw after the commit therefore
     * appends no second end: it completes the rest of the finish and answers the end that is in the journal. A retry
     * that names another end appends that one, because the journal does not hold it (the operator's L9 decision: the
     * retry compares its own end with the committed one, never answering an earlier end unread).
     *
     * @param queueTaskId  the task the worker held
     * @param generationId the worker's generation
     * @param end          how the attempt ended
     * @return the written entry
     */
    public synchronized ActivityEntry finish(String queueTaskId, String generationId, QueueTaskRecord.AttemptEnd end) {
        Objects.requireNonNull(queueTaskId, QUEUE_TASK_ARGUMENT);
        Objects.requireNonNull(end, "end");
        var kept = ended;
        var written = kept != null && kept.queueTaskId().equals(queueTaskId)
                && kept.entry().end().equals(end.wireName()) ? kept.entry()
                : recorder.appendEnd(queueTaskId, generationId, end.wireName(), ActivityEntry.builder()
                .source(ActivityEntry.Source.SERVER)
                .kind(ActivityEntry.Kind.ATTEMPT_END)
                .end(end.wireName())
                .unmappedLines(unmapped), entry -> ended = new Ended(queueTaskId, entry));
        unmapped = 0;
        task = null;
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

    private int appendLines(String queueTaskId, String generationId, int attempt, JobLog.Lines lines, boolean closed) {
        if (batchOffset != offset) {
            // A new batch: nothing of it has been appended yet.
            batchOffset = offset;
            batchSkipped = 0;
            batchObserved = 0;
        }
        var appended = 0;
        // Register the batch's harness paths before the first take of the batch: a harness line that follows an earlier
        // tool_result of the same batch names a write the take already sees, so the runtime would append the same write
        // a second time. Registering them first makes one write one entry whichever line of the batch reported it.
        for (var line : lines.lines()) {
            var mapped = mapper.map(line);
            if (mapped.isPresent() && mapped.get().kind() == ActivityEntry.Kind.FILE_CHANGED) {
                observerReported(mapped.get().path());
            }
        }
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
        offset = lines.nextOffset();
        batchOffset = -1;
        batchSkipped = 0;
        batchObserved = 0;
        return appended;
    }

    /**
     * Appends one line of the batch and its observation, and records how much of the batch is committed so a retry
     * resumes after it.
     *
     * @return the number of entries appended
     */
    private int appendLine(String queueTaskId, String generationId, int attempt, String line, boolean closed,
            int index) {
        var appended = 0;
        if (appendModelChange(queueTaskId, generationId, attempt, line, closed)) {
            appended++;
        }
        var mapped = mapper.map(line);
        if (mapped.isEmpty()) {
            unmapped++;
            batchSkipped = index;
            return appended;
        }
        if (closed) {
            recorder.appendClosed(queueTaskId, attempt, builder(mapped.get()));
        } else {
            recorder.append(queueTaskId, generationId, builder(mapped.get()));
        }
        appended++;
        batchSkipped = index;
        if (!closed && mapped.get().kind() == ActivityEntry.Kind.TOOL_RESULT) {
            batchObserved = index;
            appended += observe(queueTaskId, generationId);
            batchObserved = 0;
        }
        return appended;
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
        var model = mapper.servedModel(line).orElse(null);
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
        if (closed) {
            recorder.appendClosed(queueTaskId, attempt, entry);
        } else {
            recorder.append(queueTaskId, generationId, entry);
        }
        // The watch advances only after the entry is written: a failed write leaves the change pending, and the retry of
        // the same line offers it again instead of losing it.
        watch.recorded();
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
     * The end a finish wrote to the journal before a later step of that finish threw.
     *
     * @param queueTaskId the task whose attempt the end closes
     * @param entry       the end as the journal wrote it
     */
    private record Ended(String queueTaskId, ActivityEntry entry) {
    }
}
