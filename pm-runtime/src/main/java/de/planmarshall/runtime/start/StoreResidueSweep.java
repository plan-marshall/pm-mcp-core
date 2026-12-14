/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.queue.QueueStore;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.MetricsCodec;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.MetricsStore;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.StoreSnapshot;
import de.planmarshall.core.store.StrictJson;
import de.planmarshall.core.store.TransactionId;

/**
 * The residue steps of the stores (doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc, Periodic Sweep;
 * Store Schemas § Evidence-Based Removal Sweeps): {@link SweepStep.Name#WORKSPACE_ROWS} removes the workspace scope's
 * technical rows older than {@code retention.workspace_rows_days}, and
 * {@link SweepStep.Name#ENDED_TASK_AND_JOB_RECORDS} the ended queue task records and the records of ended jobs older
 * than {@code retention.task_records_days}.
 * <p>
 * Both steps select by the retention kind of {@link SweepStep.Selection#RETENTION}: the item's end must be positively
 * evidenced — a closed finding's resolution, an answered question, a closed decision, a cached screen verdict, a
 * recorded task row, a closed queue task, a settled job — and the store must record the instant that end was recorded,
 * older than the step's window. A row whose evidence or recorded instant cannot be read is kept and counted as
 * {@code skipped_no_evidence}; a row whose end carries no recorded instant is kept as well.
 * <p>
 * The workspace rows are removed one store per transaction of the workspace scope: the store is replaced without the
 * swept rows, the scope's digest sidecar covers the replacement, and every removed row owes one
 * {@code technical_residue_removed} record; a removed decision's facts snapshot is deleted in the same transaction when
 * no remaining decision references it. The workspace holds no row of a plan, and a plan's metrics rows are never in its
 * store, so a plan's rows are never selected. Ended queue and job records are removed in their own store's lock; a job
 * record of a plan or epic is kept, because it goes with its archived plan or epic through the cleanup.
 *
 * @since 0.1
 */
public final class StoreResidueSweep implements SweepStep, ResidueLister {

    private static final String WORKSPACE_DIRECTORY = "workspace";
    private static final String FINDINGS = WORKSPACE_DIRECTORY + "/findings.jsonl";
    private static final String QUESTIONS = WORKSPACE_DIRECTORY + "/questions.jsonl";
    private static final String DECISION_LOG = WORKSPACE_DIRECTORY + "/decision-log.jsonl";
    private static final String SCREEN_VERDICTS = WORKSPACE_DIRECTORY + "/screen-verdicts.jsonl";
    private static final String DECISION_FACTS = WORKSPACE_DIRECTORY + "/decision-facts/";
    private static final String ANSWERED = "answered";
    private static final String FACTS_DIGEST = "facts_digest";
    private static final String EVENT = "event";
    private static final Pattern DIGEST = Pattern.compile("[0-9a-f]{64}");

    private static final String FINDING_CLOSED = "workspace_rows.closed_finding";
    private static final String QUESTION_ANSWERED = "workspace_rows.answered_question";
    private static final String DECISION_CLOSED = "workspace_rows.closed_decision";
    private static final String SCREEN_VERDICT = "workspace_rows.screen_verdict";
    private static final String METRICS_TASK = "workspace_rows.metrics_task";
    private static final String QUEUE_TASK_ENDED = "ended_records.queue_task";
    private static final String JOB_ENDED = "ended_records.job";

    private final Name name;
    private final Path base;
    private final LockManager lockManager;
    private final AuditSink auditSink;
    private final Clock clock;
    private final SweepRetention retention;

    /**
     * @param name        the step this instance is: {@link Name#WORKSPACE_ROWS} or
     *                    {@link Name#ENDED_TASK_AND_JOB_RECORDS}
     * @param base        the base directory of the runtime
     * @param lockManager the lock manager the removals are made under
     * @param auditSink   where the removal records are handed over
     * @param clock       the clock of the transaction ids
     * @param retention   the retention periods the steps read
     * @throws IllegalArgumentException if the name is neither of the two store steps
     */
    public StoreResidueSweep(Name name, Path base, LockManager lockManager, AuditSink auditSink, Clock clock,
            SweepRetention retention) {
        if (name != Name.WORKSPACE_ROWS && name != Name.ENDED_TASK_AND_JOB_RECORDS) {
            throw new IllegalArgumentException("The store residue sweep is one of the two store steps, not " + name);
        }
        this.name = name;
        this.base = Objects.requireNonNull(base, "base");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.retention = Objects.requireNonNull(retention, "retention");
    }

    @Override
    public Name name() {
        return name;
    }

    @Override
    public Selection selection() {
        return Selection.RETENTION;
    }

    @Override
    public RecoveryStep.Outcome run(String projectId, Instant at) {
        Objects.requireNonNull(at, "at");
        return name == Name.WORKSPACE_ROWS ? workspaceRows(projectId, at) : endedRecords(projectId, at);
    }

    /**
     * Lists what the next pass would remove, without removing anything. The selection is the removal's own: a
     * candidate the pass re-judges and keeps because its evidence changed is not named here.
     */
    @Override
    public List<Candidate> list(String projectId, Instant at) {
        Objects.requireNonNull(at, "at");
        var candidates = new ArrayList<Candidate>();
        if (name == Name.WORKSPACE_ROWS) {
            workspaceCandidates(projectId, at, candidates);
        } else {
            endedCandidates(projectId, at, candidates);
        }
        return candidates;
    }

    private void workspaceCandidates(String projectId, Instant at, List<Candidate> candidates) {
        var workspace = JournalScope.workspace(base, projectId);
        var cutoff = at.minus(retention.workspaceRowsDays(), ChronoUnit.DAYS);
        var skipped = new ArrayList<String>();
        findingsCandidates(workspace, cutoff, skipped, candidates);
        questionsCandidates(workspace, cutoff, skipped, candidates);
        decisionsCandidates(workspace, cutoff, skipped, candidates);
        verdictsCandidates(workspace, cutoff, skipped, candidates);
        metricsCandidates(workspace, cutoff, candidates);
    }

    private void findingsCandidates(JournalScope workspace, Instant cutoff, List<String> skipped,
            List<Candidate> candidates) {
        var findings = jsonl(workspace, FINDINGS, skipped, (fields, storePath, index, bytes) -> {
            var id = fields.string("finding_id");
            var resolution = fields.string("resolution");
            var known = resolution != null && Resolution.fromWireName(resolution).isPresent();
            var closed = id != null && known && Resolution.fromWireName(resolution)
                    .filter(value -> value != Resolution.PENDING).isPresent();
            if (id != null && !known) {
                skipped.add(id + " (unknown resolution)");
            }
            return new Row(id, closed, fields.instant("updated_at"), closed ? "resolution " + resolution : null,
                    null, storePath, bytes);
        });
        if (findings != null) {
            addCandidates(findings, FINDING_CLOSED, removable(findings, cutoff), candidates);
        }
    }

    private void questionsCandidates(JournalScope workspace, Instant cutoff, List<String> skipped,
            List<Candidate> candidates) {
        var questions = jsonl(workspace, QUESTIONS, skipped, (fields, storePath, index, bytes) -> {
            var id = fields.string("question_id");
            var answered = id != null && ANSWERED.equals(fields.string(EVENT));
            return new Row(id, answered, fields.instant("at"), answered ? ANSWERED : null, null, storePath,
                    bytes);
        });
        if (questions != null) {
            addCandidates(questions, QUESTION_ANSWERED, removable(questions, cutoff), candidates);
        }
    }

    private void decisionsCandidates(JournalScope workspace, Instant cutoff, List<String> skipped,
            List<Candidate> candidates) {
        var decisions = jsonl(workspace, DECISION_LOG, skipped, (fields, storePath, index, bytes) -> decisionRow(fields,
                storePath, bytes));
        if (decisions != null) {
            var decisionIds = removable(decisions, cutoff);
            retainReferenced(decisions, decisionIds);
            addCandidates(decisions, DECISION_CLOSED, decisionIds, candidates);
        }
    }

    private void verdictsCandidates(JournalScope workspace, Instant cutoff, List<String> skipped,
            List<Candidate> candidates) {
        var verdicts = jsonl(workspace, SCREEN_VERDICTS, skipped, (fields, storePath, index, bytes) -> screenRow(
                fields, storePath, bytes));
        if (verdicts != null) {
            addCandidates(verdicts, SCREEN_VERDICT, removable(verdicts, cutoff), candidates);
        }
    }

    private static Row screenRow(Fields fields, String storePath, String line) {
        var hash = fields.string("sha256");
        var verdict = fields.string("verdict");
        var valid = hash != null && ("clean".equals(verdict) || "suspicious".equals(verdict));
        return new Row(hash, valid, fields.instant("screened_at"),
                valid ? "verdict " + verdict : null, null, storePath, line);
    }

    private static void metricsCandidates(JournalScope workspace, Instant cutoff, List<Candidate> candidates) {
        var store = new MetricsStore(workspace);
        try {
            for (var row : store.snapshot().taskRows()) {
                if (row.phase() == null && row.recordedAt().isBefore(cutoff)) {
                    candidates.add(new Candidate(METRICS_TASK, row.queueTaskId(),
                            "task row recorded at " + row.recordedAt()));
                }
            }
        }
        catch (StoreRefusal | UncheckedIOException _) {
            // A metrics store that cannot be read lists nothing; the removal reports it as skipped no evidence.
        }
    }

    private static void addCandidates(@Nullable List<Row> rows, String kind, Set<String> removable,
            List<Candidate> candidates) {
        if (rows == null) {
            return;
        }
        var current = new LinkedHashMap<String, Row>();
        for (var row : rows) {
            current.put(row.id(), row);
        }
        for (var id : removable) {
            var row = current.get(id);
            candidates.add(new Candidate(kind, id, row.evidence() == null ? "end evidence" : row.evidence()));
        }
    }

    /**
     * Removes from a decision selection every decision whose facts snapshot a decision that stays still references. The
     * listing and the removal apply the same filter, so a decision on a shared snapshot is not promised by the one and
     * kept by the other.
     */
    private static void retainReferenced(List<Row> rows, Set<String> removable) {
        var keptDigests = new LinkedHashSet<String>();
        for (var row : rows) {
            if (!removable.contains(row.id()) && row.factsDigest() != null) {
                keptDigests.add(row.factsDigest());
            }
        }
        removable.removeIf(id -> rows.stream().anyMatch(row -> row.id().equals(id) && row.factsDigest() != null
                && keptDigests.contains(row.factsDigest())));
    }

    private void endedCandidates(String projectId, Instant at, List<Candidate> candidates) {
        var cutoff = at.minus(retention.taskRecordsDays(), ChronoUnit.DAYS);
        var queue = QueueStore.ofProject(base, projectId, lockManager);
        var skipped = new ArrayList<String>();
        for (var id : queue.queueTaskIds()) {
            var read = readQueueTask(queue, id.value(), skipped);
            if (read.isPresent() && read.get().closedAt() != null && read.get().closedAt().isBefore(cutoff)) {
                candidates.add(new Candidate(QUEUE_TASK_ENDED, read.get().queueTaskId(),
                        "queue task closed at " + read.get().closedAt()));
            }
        }
        addJobCandidates(JobRecordStore.ofProject(base, projectId), cutoff, candidates, skipped);
        addJobCandidates(JobRecordStore.ofMachine(base), cutoff, candidates, skipped);
    }

    private void addJobCandidates(JobRecordStore store, Instant cutoff, List<Candidate> candidates,
            List<String> skipped) {
        for (var jobId : store.jobIds()) {
            var read = readJob(store, jobId, skipped);
            if (read.isPresent() && read.get().status().isSettled() && read.get().endedAt() != null
                    && read.get().endedAt().isBefore(cutoff)) {
                candidates.add(new Candidate(JOB_ENDED, jobId.value(), "job ended at " + read.get().endedAt()));
            }
        }
    }

    /**
     * Removes the workspace scope's technical rows older than the window, one store per transaction of the workspace
     * scope.
     */
    private RecoveryStep.Outcome workspaceRows(String projectId, Instant at) {
        var workspace = JournalScope.workspace(base, projectId);
        var cutoff = at.minus(retention.workspaceRowsDays(), ChronoUnit.DAYS);
        var swept = new ArrayList<String>();
        var skipped = new ArrayList<String>();
        try (var lock = lockManager.openTransaction()) {
            lock.acquire(workspace.lockKey());
            var transaction = ScopeTransaction.open(lock, workspace, auditSink, clock);
            var hadTarget = false;
            hadTarget |= sweepFindings(workspace, transaction, cutoff, at, swept, skipped);
            hadTarget |= sweepQuestions(workspace, transaction, cutoff, at, swept, skipped);
            hadTarget |= sweepDecisions(workspace, transaction, cutoff, at, swept, skipped);
            hadTarget |= sweepScreenVerdicts(workspace, transaction, cutoff, at, swept, skipped);
            hadTarget |= sweepMetrics(workspace, transaction, cutoff, at, swept, skipped);
            if (hadTarget) {
                transaction.commit();
            }
        } catch (UncheckedIOException | IllegalArgumentException | IllegalStateException e) {
            return new RecoveryStep.Outcome.Failed("workspace rows not swept: " + e.getClass().getSimpleName() + ": "
                    + e.getMessage() + "; removed before the fault: " + swept);
        }
        return new RecoveryStep.Outcome.Done(report("workspace rows", swept, skipped));
    }

    /**
     * Removes the ended queue task records and the records of ended jobs older than the window, each under the lock of
     * its store.
     */
    private RecoveryStep.Outcome endedRecords(String projectId, Instant at) {
        var cutoff = at.minus(retention.taskRecordsDays(), ChronoUnit.DAYS);
        var swept = new ArrayList<String>();
        var skipped = new ArrayList<String>();
        try {
            sweepQueue(projectId, cutoff, at, swept, skipped);
            sweepJobs(JobRecordStore.ofProject(base, projectId), cutoff, at, swept, skipped);
            sweepJobs(JobRecordStore.ofMachine(base), cutoff, at, swept, skipped);
        } catch (UncheckedIOException | IllegalArgumentException | IllegalStateException e) {
            return new RecoveryStep.Outcome.Failed("ended records not swept: " + e.getClass().getSimpleName() + ": "
                    + e.getMessage() + "; removed before the fault: " + swept);
        }
        return new RecoveryStep.Outcome.Done(report("ended records", swept, skipped));
    }

    private void sweepQueue(String projectId, Instant cutoff, Instant at, List<String> swept, List<String> skipped) {
        var queue = QueueStore.ofProject(base, projectId, lockManager);
        var candidates = new ArrayList<QueueTaskRecord>();
        for (var id : queue.queueTaskIds()) {
            var read = readQueueTask(queue, id.value(), skipped);
            if (read.isPresent()) {
                var task = read.get();
                if (task.closedAt() == null) {
                    skipped.add(task.queueTaskId() + " (no recorded instant)");
                } else if (task.closedAt().isBefore(cutoff)) {
                    candidates.add(task);
                }
            }
        }
        if (candidates.isEmpty()) {
            return;
        }
        try (var lock = lockManager.openTransaction()) {
            lock.acquire(queue.lockKey());
            for (var candidate : candidates) {
                var id = candidate.queueTaskId();
                var current = readQueueTask(queue, id, skipped);
                if (current.isEmpty() || current.get().closedAt() == null
                        || !current.get().closedAt().isBefore(cutoff)) {
                    continue;
                }
                var closedAt = current.get().closedAt();
                if (deleteRecord(queue.recordPath(id))) {
                    auditSink.append(AuditEvent.technicalResidueRemoved(QUEUE_TASK_ENDED, id,
                            "queue task closed at " + closedAt, at, TransactionId.generate(clock).value()));
                    swept.add("queue task " + id);
                } else {
                    skipped.add(id + " (removed by another pass)");
                }
            }
        }
    }

    private Optional<QueueTaskRecord> readQueueTask(QueueStore queue, String id, List<String> skipped) {
        try {
            return queue.read(id);
        } catch (StoreRefusal | UncheckedIOException unreadable) {
            skipped.add(id + " (" + unreadable.getClass().getSimpleName() + ")");
            return Optional.empty();
        }
    }

    private void sweepJobs(JobRecordStore store, Instant cutoff, Instant at, List<String> swept, List<String> skipped) {
        for (var jobId : store.jobIds()) {
            sweepJob(store, jobId, cutoff, at, swept, skipped);
        }
    }

    private void sweepJob(JobRecordStore store, JobId jobId, Instant cutoff, Instant at, List<String> swept,
            List<String> skipped) {
        var read = readJob(store, jobId, skipped);
        if (read.isEmpty() || !read.get().status().isSettled()) {
            return;
        }
        var job = read.get();
        if (job.endedAt() == null) {
            skipped.add(jobId.value() + " (no recorded instant)");
            return;
        }
        if (!job.endedAt().isBefore(cutoff)) {
            return;
        }
        var jobDirectory = base.resolve("run/jobs").resolve(jobId.value());
        if (Files.isDirectory(jobDirectory, LinkOption.NOFOLLOW_LINKS)) {
            skipped.add(jobId.value() + " (its job-private directory remains)");
            return;
        }
        removeJob(store, job, cutoff, at, swept, skipped);
    }

    private Optional<JobRecord> readJob(JobRecordStore store, JobId jobId,
            List<String> skipped) {
        try {
            return store.read(jobId);
        } catch (StoreRefusal | UncheckedIOException unreadable) {
            skipped.add(jobId.value() + " (" + unreadable.getClass().getSimpleName() + ")");
            return Optional.empty();
        }
    }

    private void removeJob(JobRecordStore store, JobRecord job, Instant cutoff, Instant at, List<String> swept,
            List<String> skipped) {
        try (var lock = lockManager.openTransaction()) {
            lock.acquire(store.lockKey(job.scope()));
            var current = readJob(store, job.jobId(), skipped);
            if (current.isEmpty() || current.get().endedAt() == null
                    || !current.get().endedAt().isBefore(cutoff) || !current.get().status().isSettled()) {
                return;
            }
            if (deleteRecord(store.recordPath(job.jobId()))) {
                auditSink.append(AuditEvent.technicalResidueRemoved(JOB_ENDED, job.jobId().value(),
                        "job ended at " + current.get().endedAt(), at, TransactionId.generate(clock).value()));
                swept.add("job " + job.jobId().value());
            } else {
                skipped.add(job.jobId().value() + " (removed by another pass)");
            }
        }
    }

    private static boolean deleteRecord(Path file) {
        try {
            return Files.deleteIfExists(file);
        } catch (IOException e) {
            throw new UncheckedIOException("Residue record cannot be removed: " + file, e);
        }
    }

    private boolean sweepFindings(JournalScope workspace, ScopeTransaction transaction, Instant cutoff, Instant at,
            List<String> swept, List<String> skipped) {
        var rows = jsonl(workspace, FINDINGS, skipped, (fields, storePath, index, bytes) -> {
            var id = fields.string("finding_id");
            var resolution = fields.string("resolution");
            var known = resolution != null && Resolution.fromWireName(resolution).isPresent();
            var closed = id != null && known && Resolution.fromWireName(resolution)
                    .filter(value -> value != Resolution.PENDING).isPresent();
            if (id != null && !known) {
                skipped.add(id + " (unknown resolution)");
            }
            return new Row(id, closed, fields.instant("updated_at"), closed ? "resolution " + resolution : null,
                    null, storePath, bytes);
        });
        return sweepGrouped(transaction, rows, FINDING_CLOSED, cutoff, at, swept);
    }

    private boolean sweepQuestions(JournalScope workspace, ScopeTransaction transaction, Instant cutoff, Instant at,
            List<String> swept, List<String> skipped) {
        var rows = jsonl(workspace, QUESTIONS, skipped, (fields, storePath, index, bytes) -> {
            var id = fields.string("question_id");
            var event = fields.string(EVENT);
            var answered = id != null && ANSWERED.equals(event);
            return new Row(id, answered, fields.instant("at"), answered ? ANSWERED : null, null, storePath, bytes);
        });
        return sweepGrouped(transaction, rows, QUESTION_ANSWERED, cutoff, at, swept);
    }

    private boolean sweepDecisions(JournalScope workspace, ScopeTransaction transaction, Instant cutoff, Instant at,
            List<String> swept, List<String> skipped) {
        var rows = jsonl(workspace, DECISION_LOG, skipped, (fields, storePath, index, bytes) -> decisionRow(fields,
                storePath, bytes));
        if (rows == null) {
            return false;
        }
        var keptDigests = new LinkedHashSet<String>();
        var removable = removable(rows, cutoff);
        for (var row : rows) {
            if (!removable.contains(row.id()) && row.factsDigest() != null) {
                keptDigests.add(row.factsDigest());
            }
        }
        removable.removeIf(id -> rows.stream().anyMatch(row -> row.id().equals(id) && row.factsDigest() != null
                && keptDigests.contains(row.factsDigest())));
        var factsToDelete = new LinkedHashSet<String>();
        for (var row : rows) {
            if (removable.contains(row.id()) && row.factsDigest() != null && !keptDigests.contains(row.factsDigest())) {
                factsToDelete.add(row.factsDigest());
            }
        }
        var replaced = replace(transaction, rows, removable, DECISION_CLOSED, at, swept);
        for (var digest : factsToDelete) {
            transaction.delete(DECISION_FACTS + digest + ".toon");
            replaced = true;
        }
        return replaced;
    }

    /**
     * Reads one decision-log line: a decision is closed, and its facts snapshot deletable, only when its identifier is
     * present and its {@code facts_digest}, when it carries one, is a lower-case SHA-256; any other value is kept as no
     * end evidence.
     */
    private static Row decisionRow(Fields fields, String storePath, String line) {
        var id = fields.string("decision_id");
        var event = fields.string(EVENT);
        var digest = fields.evidence(FACTS_DIGEST);
        var knownEvent = "decided".equals(event) || "corrected".equals(event);
        var validDigest = digest != null && DIGEST.matcher(digest).matches();
        var valid = id != null && knownEvent && (digest == null || validDigest);
        return new Row(id, valid, fields.instant("at"), valid ? event : null, validDigest ? digest : null, storePath,
                line);
    }

    private boolean sweepScreenVerdicts(JournalScope workspace, ScopeTransaction transaction, Instant cutoff,
            Instant at, List<String> swept, List<String> skipped) {
        var rows = jsonl(workspace, SCREEN_VERDICTS, skipped, (fields, storePath, index, bytes) -> screenRow(fields,
                storePath, bytes));
        return sweepGrouped(transaction, rows, SCREEN_VERDICT, cutoff, at, swept);
    }

    /** Removes the rows of every group whose current line is closed and older than the window. */
    private boolean sweepGrouped(ScopeTransaction transaction, @Nullable List<Row> rows,
            String kind, Instant cutoff, Instant at, List<String> swept) {
        if (rows == null) {
            return false;
        }
        return replace(transaction, rows, removable(rows, cutoff), kind, at, swept);
    }

    /**
     * Replaces the JSONL store without the rows whose group is removable, and owes one record per removed group. The
     * evidence and the recorded instant are the group's current line.
     */
    private boolean replace(ScopeTransaction transaction, List<Row> rows,
            Set<String> removable, String kind, Instant at, List<String> swept) {
        if (removable.isEmpty()) {
            return false;
        }
        var kept = new StringBuilder();
        for (var row : rows) {
            if (removable.contains(row.id())) {
                continue;
            }
            kept.append(row.line()).append('\n');
        }
        transaction.replace(rowStorePath(rows), kept.toString().getBytes(StandardCharsets.UTF_8));
        var current = new LinkedHashMap<String, Row>();
        for (var row : rows) {
            current.put(row.id(), row);
        }
        for (var id : removable) {
            var evidence = Optional.ofNullable(current.get(id)).map(Row::evidence).orElse("end evidence");
            transaction.owe(AuditEvent.technicalResidueRemoved(kind, id, evidence, at,
                    transaction.recordId().value()));
            swept.add(shortKind(kind) + " " + id);
        }
        return true;
    }

    private static String shortKind(String kind) {
        return kind.substring(kind.indexOf('.') + 1);
    }

    private static String rowStorePath(List<Row> rows) {
        return rows.getFirst().storePath();
    }

    /** The ids of the groups whose current line is closed and whose recorded instant is older than the window. */
    private static Set<String> removable(List<Row> rows, Instant cutoff) {
        var current = new LinkedHashMap<String, Row>();
        for (var row : rows) {
            current.put(row.id(), row);
        }
        var removable = new LinkedHashSet<String>();
        current.values().stream()
                .filter(row -> row.closed() && row.endedAt() != null && row.endedAt().isBefore(cutoff))
                .forEach(row -> removable.add(row.id()));
        return removable;
    }

    private boolean sweepMetrics(JournalScope workspace, ScopeTransaction transaction, Instant cutoff, Instant at,
            List<String> swept, List<String> skipped) {
        var store = new MetricsStore(workspace);
        MetricsCodec.Document document;
        try {
            document = store.snapshot();
        }
        catch (StoreRefusal | UncheckedIOException unreadable) {
            skipped.add("metrics.json (" + unreadable.getClass().getSimpleName() + ")");
            return false;
        }
        var kept = new ArrayList<MetricsRow>();
        var removed = new ArrayList<MetricsRow>();
        for (var row : document.taskRows()) {
            if (row.phase() == null && row.recordedAt().isBefore(cutoff)) {
                removed.add(row);
            } else {
                kept.add(row);
            }
        }
        if (removed.isEmpty()) {
            return false;
        }
        transaction.replace(store.storePath(),
                MetricsCodec.write(new MetricsCodec.Document(kept, document.idleRows(), document.waitRows(),
                        document.foreignRows())));
        for (var row : removed) {
            transaction.owe(AuditEvent.technicalResidueRemoved(METRICS_TASK, row.queueTaskId(),
                    "task row recorded at " + row.recordedAt(), at, transaction.recordId().value()));
            swept.add("metrics row " + row.queueTaskId());
        }
        return true;
    }

    /**
     * Reads a workspace JSONL store as its complete lines, each parsed into a {@link Row}; {@code null} when the store
     * does not exist, and a store with any line that cannot be read is skipped whole, because a row that cannot be read
     * may belong to a group that would otherwise be removed.
     */
    private @Nullable List<Row> jsonl(JournalScope workspace, String storePath, List<String> skipped,
            LineReader reader) {
        var file = workspace.resolve(storePath);
        var content = StoreSnapshot.read(file).content();
        if (content.isEmpty()) {
            return null;
        }
        var rows = new ArrayList<Row>();
        var lines = completeLines(content.get());
        if (lines.isEmpty()) {
            return null;
        }
        for (var index = 0; index < lines.size(); index++) {
            var bytes = lines.get(index);
            try {
                StrictJson.requireCurrentVersion(file, bytes, 1);
                rows.add(reader.read(fields(file, bytes), storePath, index,
                        new String(bytes, StandardCharsets.UTF_8)));
            }
            catch (StoreRefusal | UncheckedIOException | DateTimeException refused) {
                skipped.add(storePath + " line " + (index + 1) + " (" + refused.getClass().getSimpleName() + ")");
                return null;
            }
        }
        return rows;
    }

    private static List<byte[]> completeLines(byte[] content) {
        var lines = new ArrayList<byte[]>();
        var start = 0;
        for (var index = 0; index < content.length; index++) {
            if (content[index] == '\n') {
                lines.add(Arrays.copyOfRange(content, start, index));
                start = index + 1;
            }
        }
        return lines;
    }

    /**
     * Reads the scalar fields a row's selection needs; a nested {@code evidence} object contributes its
     * {@code facts_digest}.
     */
    private static Fields fields(Path file, byte[] line) {
        var values = new LinkedHashMap<String, String>();
        var evidence = new LinkedHashMap<String, String>();
        try (JsonParser parser = StrictJson.factory().createParser(line)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                throw StrictJson.unreadable("not a JSON object");
            }
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var field = parser.currentName();
                var token = parser.nextToken();
                if ("evidence".equals(field) && token == JsonToken.START_OBJECT) {
                    readEvidence(parser, evidence);
                } else if (token == JsonToken.VALUE_STRING) {
                    values.put(field, parser.getText());
                } else if (token == JsonToken.START_OBJECT || token == JsonToken.START_ARRAY) {
                    parser.skipChildren();
                } else if (token == JsonToken.VALUE_NULL) {
                    values.remove(field);
                }
            }
            return new Fields(values, evidence);
        } catch (IOException e) {
            throw new UncheckedIOException("Store row cannot be read: " + file, e);
        }
    }

    private static void readEvidence(JsonParser parser, Map<String, String> evidence) throws IOException {
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = parser.currentName();
            var token = parser.nextToken();
            if (FACTS_DIGEST.equals(field) && token == JsonToken.VALUE_STRING) {
                evidence.put(field, parser.getText());
            } else if (token == JsonToken.START_OBJECT || token == JsonToken.START_ARRAY) {
                parser.skipChildren();
            }
        }
    }

    /**
     * One parsed line of a workspace JSONL store.
     *
     * @param id          the key of the row's group: a finding id, a question id, a decision id, a verdict's SHA-256
     * @param closed      whether the line evidences the group's end
     * @param endedAt     the instant the store recorded that end; {@code null} when it records none
     * @param evidence    the positive evidence, named for the removal record
     * @param factsDigest a decision's facts snapshot digest; {@code null} for every other row
     * @param storePath   the store the row was read from, relative to the scope
     * @param bytes       the line as it was read
     * @since 0.1
     */
    @Builder
    record Row(String id, boolean closed, @Nullable Instant endedAt, @Nullable String evidence,
    @Nullable String factsDigest, String storePath, String line) {
    }

    /** Reads one row from the fields of its line. */
    @FunctionalInterface
    private interface LineReader {

        Row read(Fields fields, String storePath, int index, String line);
    }

    /** The scalar fields of one row and the fields of its {@code evidence} object. */
    record Fields(Map<String, String> values, Map<String, String> evidence) {

        @Nullable
        String string(String field) {
            return values.get(field);
        }

        @Nullable
        Instant instant(String field) {
            var text = values.get(field);
            return text == null ? null : Instant.parse(text);
        }

        @Nullable
        String evidence(String field) {
            return evidence.get(field);
        }
    }

    private static String report(String subject, List<String> swept, List<String> skipped) {
        if (swept.isEmpty() && skipped.isEmpty()) {
            return subject + ": none";
        }
        if (swept.isEmpty()) {
            return subject + ": all kept, skipped no evidence: " + String.join(", ", skipped);
        }
        var report = new StringBuilder(subject).append(": removed ").append(swept.size()).append(" (")
                .append(String.join(", ", swept)).append(')');
        if (!skipped.isEmpty()) {
            report.append("; skipped no evidence: ").append(String.join(", ", skipped));
        }
        return report.toString();
    }
}
