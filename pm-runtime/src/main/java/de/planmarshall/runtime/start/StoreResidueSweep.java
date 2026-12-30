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

import de.planmarshall.core.build.BaselineWorktreePlan;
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
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;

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
 * older than the step's window. A row whose evidence or recorded instant cannot be read is kept; an unknown resolution
 * of an identified finding, a decision-log line without a {@code decision_id}, or a malformed line that skips its whole
 * store is counted as {@code skipped_no_evidence}. A row whose end carries no recorded instant is kept as well.
 * <p>
 * The workspace rows are removed one store per transaction of the workspace scope: the store is replaced without the
 * swept rows, the scope's digest sidecar covers the replacement, and every removed row owes one
 * {@code technical_residue_removed} record; a removed decision's facts snapshot is deleted in the same transaction when
 * no remaining decision and no live pending entry's decision log references it. A facts snapshot that nothing
 * references, which an entry's decision leaves in the workspace when the entry is promoted or dropped, is removed in
 * that transaction too, with its own record, once its file is older than the window. When the pending entries cannot
 * be read, every facts snapshot is kept and so is every decision that names one. The workspace holds no row of a plan,
 * and a plan's metrics rows are never in its store, so a plan's rows are never selected.
 * <p>
 * The ended records are the closed queue task records of the project and the machine (a task its scope's
 * {@code active_tasks} still lists is kept), and the settled job records of the workspace, the project's workers and
 * the machine. A job record of a plan or epic is kept: it goes with its archived plan or epic through the cleanup. A
 * job record whose job-private directory still remains is kept as well, and the filesystem step removes the directory.
 * Every removal hands its audit record over before the record file is deleted.
 *
 * @since 0.1
 */
public final class StoreResidueSweep implements SweepStep, ResidueLister {

    private static final String WORKSPACE_DIRECTORY = "workspace";
    private static final String FINDINGS = WORKSPACE_DIRECTORY + "/findings.jsonl";
    private static final String QUESTIONS = WORKSPACE_DIRECTORY + "/questions.jsonl";
    private static final String DECISION_LOG = WORKSPACE_DIRECTORY + "/decision-log.jsonl";
    private static final String PENDING = "pending";
    private static final String DECISION_LOG_FILE = "decision-log.jsonl";
    private static final String PENDING_ENTRY_DIRECTORY = PENDING + "/%s";
    private static final String PENDING_DECISION_LOG = PENDING_ENTRY_DIRECTORY + "/" + DECISION_LOG_FILE;
    private static final String SCREEN_VERDICTS = WORKSPACE_DIRECTORY + "/screen-verdicts.jsonl";
    private static final String DECISION_FACTS = WORKSPACE_DIRECTORY + "/decision-facts/";
    private static final String FACTS_SUFFIX = ".toon";
    private static final String ANSWERED = "answered";
    private static final String FACTS_DIGEST = "facts_digest";
    private static final String EVENT = "event";
    private static final Pattern DIGEST = Pattern.compile("[0-9a-f]{64}");

    private static final String FINDING_CLOSED = "workspace_rows.closed_finding";
    private static final String QUESTION_ANSWERED = "workspace_rows.answered_question";
    private static final String DECISION_CLOSED = "workspace_rows.closed_decision";
    private static final String FACTS_UNREFERENCED = "workspace_rows.unreferenced_facts";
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
     * Lists what the next pass would remove, without removing anything. The selection is the removal's own: the one
     * selection function the step uses for both its listing and its removal.
     */
    @Override
    public List<Candidate> list(String projectId, Instant at) {
        Objects.requireNonNull(at, "at");
        var skipped = new ArrayList<String>();
        if (name == Name.WORKSPACE_ROWS) {
            var workspace = JournalScope.workspace(base, projectId);
            var cutoff = at.minus(retention.workspaceRowsDays(), ChronoUnit.DAYS);
            return selectWorkspaceRows(workspace, cutoff, skipped).candidates();
        }
        var cutoff = at.minus(retention.taskRecordsDays(), ChronoUnit.DAYS);
        return selectEndedRecords(projectId, cutoff, skipped).candidates();
    }

    // ---------------------------------------------------------------- workspace rows selection

    private WorkspaceRowsSelection selectWorkspaceRows(JournalScope workspace, Instant cutoff, List<String> skipped) {
        var candidates = new ArrayList<Candidate>();
        var findings = selectFindingsRows(workspace, skipped);
        var findingsRemovable = removableOrEmpty(findings.orElse(null), cutoff);
        addCandidates(findings.orElse(null), FINDING_CLOSED, findingsRemovable, candidates);
        var questions = selectQuestionsRows(workspace, skipped);
        var questionsRemovable = removableOrEmpty(questions.orElse(null), cutoff);
        addCandidates(questions.orElse(null), QUESTION_ANSWERED, questionsRemovable, candidates);
        var decisions = selectDecisionRows(workspace, cutoff, skipped).orElse(null);
        if (decisions != null) {
            addCandidates(decisions.rows(), DECISION_CLOSED, decisions.removable(), candidates);
            for (var orphan : decisions.orphanFacts()) {
                candidates.add(new Candidate(FACTS_UNREFERENCED, orphan.digest(), orphan.evidence()));
            }
        }
        var verdicts = selectVerdictRows(workspace, skipped);
        var verdictsRemovable = removableOrEmpty(verdicts.orElse(null), cutoff);
        addCandidates(verdicts.orElse(null), SCREEN_VERDICT, verdictsRemovable, candidates);
        var metrics = selectMetrics(workspace, cutoff, skipped, candidates).orElse(null);
        return new WorkspaceRowsSelection(List.copyOf(candidates), findings.orElse(null), findingsRemovable,
                questions.orElse(null), questionsRemovable, decisions, verdicts.orElse(null), verdictsRemovable,
                metrics);
    }

    private static Set<String> removableOrEmpty(@Nullable List<Row> rows, Instant cutoff) {
        return rows == null ? Set.of() : removable(rows, cutoff);
    }

    private Optional<List<Row>> selectFindingsRows(JournalScope workspace, List<String> skipped) {
        return jsonl(workspace, FINDINGS, skipped,
                (fields, storePath, index, bytes) -> findingRow(skipped, fields, storePath, bytes));
    }

    private Row findingRow(List<String> skipped, Fields fields, String storePath, String bytes) {
        var id = fields.string("finding_id");
        var resolution = fields.string("resolution");
        var known = resolution != null && Resolution.fromWireName(resolution).isPresent();
        var closed = id != null && known && Resolution.fromWireName(resolution)
                .filter(value -> value != Resolution.PENDING).isPresent();
        if (id != null && !known) {
            skipped.add(id + " (unknown resolution)");
        }
        return new Row(id, closed, fields.instant("updated_at"), closed ? "resolution " + resolution : null, null,
                storePath, bytes);
    }

    private Optional<List<Row>> selectQuestionsRows(JournalScope workspace, List<String> skipped) {
        return jsonl(workspace, QUESTIONS, skipped, (fields, storePath, index, bytes) -> {
            var id = fields.string("question_id");
            var answered = id != null && ANSWERED.equals(fields.string(EVENT));
            return new Row(id, answered, fields.instant("at"), answered ? ANSWERED : null, null, storePath, bytes);
        });
    }

    private Optional<DecisionsSelection> selectDecisionRows(JournalScope workspace, Instant cutoff,
            List<String> skipped) {
        var rows = jsonl(workspace, DECISION_LOG, skipped, (fields, storePath, index, bytes) -> {
            var row = decisionRow(fields, storePath, bytes);
            if (row.id() == null) {
                skipped.add("decision-log line " + (index + 1) + " (missing decision_id)");
            }
            return row;
        });
        if (rows.isEmpty() && holdsNoLine(workspace.resolve(DECISION_LOG))) {
            // A workspace whose decision log is absent or holds no line (the sweep itself empties it once every row
            // aged out) names no snapshot: what a promoted or dropped entry left is judged.
            return Optional.of(decisionSelection(workspace, List.of(), cutoff, skipped));
        }
        return rows.map(value -> decisionSelection(workspace, value, cutoff, skipped));
    }

    /** Whether the store is absent or holds no complete line; a store that cannot be read holds lines unknown. */
    private static boolean holdsNoLine(Path file) {
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) {
            return true;
        }
        return StoreSnapshot.read(file).content().map(content -> completeLines(content).isEmpty()).orElse(false);
    }

    private Optional<List<Row>> selectVerdictRows(JournalScope workspace, List<String> skipped) {
        return jsonl(workspace, SCREEN_VERDICTS, skipped, (fields, storePath, index, bytes) -> screenRow(fields,
                storePath, bytes));
    }

    @Builder
    private record WorkspaceRowsSelection(List<Candidate> candidates, @Nullable List<Row> findings,
    Set<String> findingsRemovable, @Nullable List<Row> questions, Set<String> questionsRemovable,
    @Nullable DecisionsSelection decisions, @Nullable List<Row> verdicts, Set<String> verdictsRemovable,
    @Nullable MetricsSelection metrics) {
    }

    /**
     * The selection of the workspace's decisions.
     *
     * @param rows          the lines of the workspace decision log; empty when the workspace holds none
     * @param removable     the decisions to remove
     * @param factsToDelete the facts snapshots that go with the removed decisions
     * @param orphanFacts   the facts snapshots that nothing references, removed on their own evidence
     */
    @Builder
    private record DecisionsSelection(List<Row> rows, Set<String> removable, Set<String> factsToDelete,
    List<OrphanFacts> orphanFacts) {
    }

    /**
     * One facts snapshot no decision references.
     *
     * @param digest     the snapshot's digest, its file name without the suffix
     * @param modifiedAt the instant the file was last written
     */
    private record OrphanFacts(String digest, Instant modifiedAt) {

        private String evidence() {
            return "referenced by no decision, written at " + modifiedAt;
        }
    }

    private record MetricsSelection(MetricsCodec.Document document, List<MetricsRow> kept, List<MetricsRow> removed) {
    }

    private static Row screenRow(Fields fields, String storePath, String line) {
        var hash = fields.string("sha256");
        var verdict = fields.string("verdict");
        var valid = hash != null && ("clean".equals(verdict) || "suspicious".equals(verdict));
        return new Row(hash, valid, fields.instant("screened_at"),
                valid ? "verdict " + verdict : null, null, storePath, line);
    }

    private static Optional<MetricsSelection> selectMetrics(JournalScope workspace, Instant cutoff,
            List<String> skipped, List<Candidate> candidates) {
        var store = new MetricsStore(workspace);
        MetricsCodec.Document document;
        try {
            document = store.snapshot();
        } catch (StoreRefusal | UncheckedIOException unreadable) {
            skipped.add("metrics.json (" + unreadable.getClass().getSimpleName() + ")");
            return Optional.empty();
        }
        var kept = new ArrayList<MetricsRow>();
        var removed = new ArrayList<MetricsRow>();
        for (var row : document.taskRows()) {
            if (row.phase() == null && row.recordedAt().isBefore(cutoff)) {
                removed.add(row);
                candidates.add(new Candidate(METRICS_TASK, row.queueTaskId(), "task row recorded at " + row.recordedAt()));
            } else {
                kept.add(row);
            }
        }
        return Optional.of(new MetricsSelection(document, List.copyOf(kept), List.copyOf(removed)));
    }

    private static void addCandidates(@Nullable List<Row> rows, String kind, Set<String> removable,
            List<Candidate> candidates) {
        if (rows == null) {
            return;
        }
        var current = new LinkedHashMap<String, Row>();
        for (var row : rows) {
            if (row.id() != null) {
                current.put(row.id(), row);
            }
        }
        for (var id : removable) {
            var row = current.get(id);
            candidates.add(new Candidate(kind, id, row == null || row.evidence() == null ? "end evidence" : row.evidence()));
        }
    }

    /**
     * One selection for both the decision listing and the decision removal: the removable decisions, whose facts
     * snapshots are not referenced by a kept decision or a live pending entry's decision log, the facts snapshots to
     * delete with them, and the facts snapshots nothing references ({@link #orphanFacts}). A line without a decision
     * id is no selection and never throws.
     * <p>
     * When the pending entries cannot be read, what they reference is unknown: every facts snapshot is kept, and so is
     * every decision that names one, so that no kept snapshot loses the decision that names it. A decision that names
     * no snapshot is still removed.
     */
    private DecisionsSelection decisionSelection(JournalScope workspace, List<Row> rows, Instant cutoff,
            List<String> skipped) {
        var removable = removable(rows, cutoff);
        var pendingDigests = pendingEntryDigests(workspace, skipped);
        if (pendingDigests.isEmpty()) {
            removable.removeIf(id -> rows.stream().anyMatch(row -> id.equals(row.id()) && row.factsDigest() != null));
            return new DecisionsSelection(rows, removable, Set.of(), List.of());
        }
        var keptDigests = new LinkedHashSet<String>();
        retainReferencedDigests(rows, removable, keptDigests);
        keptDigests.addAll(pendingDigests.get());
        var factsToDelete = factsToDelete(rows, removable, keptDigests);
        var referenced = new LinkedHashSet<>(keptDigests);
        referenced.addAll(factsToDelete);
        return new DecisionsSelection(rows, removable, factsToDelete,
                orphanFacts(workspace, referenced, cutoff, skipped));
    }

    /**
     * The facts snapshots of the workspace that no line of the workspace decision log and no live pending entry's
     * decision log references, and whose file was last written before the window: the snapshot an entry's decision
     * left behind when the entry was promoted (its copy went into the new scope) or dropped. A snapshot written inside
     * the window is kept, because its decision may still be to come; one whose instant cannot be read is kept and
     * counted; a file that is no {@code <digest>.toon} is not a snapshot and is never touched.
     */
    private static List<OrphanFacts> orphanFacts(JournalScope workspace, Set<String> referenced, Instant cutoff,
            List<String> skipped) {
        var directory = workspace.resolve(DECISION_FACTS);
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            return List.of();
        }
        var orphans = new ArrayList<OrphanFacts>();
        try (var files = Files.list(directory)) {
            for (var file : files.sorted().toList()) {
                var digest = snapshotDigest(file);
                if (digest.isEmpty() || referenced.contains(digest.get())) {
                    continue;
                }
                var modifiedAt = Files.getLastModifiedTime(file, LinkOption.NOFOLLOW_LINKS).toInstant();
                if (modifiedAt.isBefore(cutoff)) {
                    orphans.add(new OrphanFacts(digest.get(), modifiedAt));
                }
            }
        } catch (IOException e) {
            skipped.add(DECISION_FACTS + " (" + e.getClass().getSimpleName() + ")");
            return List.of();
        }
        return List.copyOf(orphans);
    }

    private static Optional<String> snapshotDigest(Path file) {
        var fileName = file.getFileName().toString();
        if (!fileName.endsWith(FACTS_SUFFIX) || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            return Optional.empty();
        }
        var digest = fileName.substring(0, fileName.length() - FACTS_SUFFIX.length());
        return DIGEST.matcher(digest).matches() ? Optional.of(digest) : Optional.empty();
    }

    private Optional<Set<String>> pendingEntryDigests(JournalScope workspace, List<String> skipped) {
        var pending = workspace.resolve(PENDING);
        if (!Files.exists(pending, LinkOption.NOFOLLOW_LINKS)) {
            return Optional.of(Set.of());
        }
        if (!Files.isDirectory(pending, LinkOption.NOFOLLOW_LINKS)) {
            return unknownDigests(skipped, PENDING + " (not a directory)");
        }
        var digests = new LinkedHashSet<String>();
        try (var entries = Files.list(pending)) {
            for (var entry : entries.sorted().toList()) {
                if (!addEntryDigests(workspace, entry, digests, skipped)) {
                    return Optional.empty();
                }
            }
        } catch (IOException e) {
            return unknownDigests(skipped, PENDING + " (" + e.getClass().getSimpleName() + ")");
        }
        return Optional.of(digests);
    }

    private boolean addEntryDigests(JournalScope workspace, Path entry, Set<String> digests,
            List<String> skipped) {
        var entryName = entry.getFileName().toString();
        var label = PENDING_ENTRY_DIRECTORY.formatted(entryName);
        var storePath = PENDING_DECISION_LOG.formatted(entryName);
        if (!Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)) {
            skipped.add(label + " (not a directory)");
            return false;
        }
        var log = entry.resolve(DECISION_LOG_FILE);
        if (!Files.exists(log, LinkOption.NOFOLLOW_LINKS)) {
            return true;
        }
        if (!Files.isRegularFile(log, LinkOption.NOFOLLOW_LINKS)) {
            skipped.add(storePath + " (not a regular file)");
            return false;
        }
        var rows = jsonl(workspace, storePath, skipped,
                (fields, path, index, bytes) -> decisionRow(fields, path, bytes));
        if (rows.isEmpty() && holdsNoLine(log)) {
            // A pending entry is created with an empty decision log: it names no snapshot and is no unknown.
            return true;
        }
        if (rows.isEmpty()) {
            skipped.add(storePath + " (unreadable)");
            return false;
        }
        for (var row : rows.get()) {
            if (row.factsDigest() != null) {
                digests.add(row.factsDigest());
            }
        }
        return true;
    }

    private static Optional<Set<String>> unknownDigests(List<String> skipped, String reason) {
        skipped.add(reason);
        return Optional.empty();
    }

    private static void retainReferencedDigests(List<Row> rows, Set<String> removable, Set<String> keptDigests) {
        boolean changed;
        do {
            var added = addRetainedDigests(rows, removable, keptDigests);
            var removed = removeDecisionsWithKeptDigest(rows, removable, keptDigests);
            changed = added || removed;
        } while (changed);
    }

    private static boolean addRetainedDigests(List<Row> rows, Set<String> removable, Set<String> keptDigests) {
        var changed = false;
        for (var row : rows) {
            if (row.factsDigest() != null && (row.id() == null || !removable.contains(row.id()))
                    && keptDigests.add(row.factsDigest())) {
                changed = true;
            }
        }
        return changed;
    }

    private static boolean removeDecisionsWithKeptDigest(List<Row> rows, Set<String> removable,
            Set<String> keptDigests) {
        var changed = false;
        for (var iterator = removable.iterator(); iterator.hasNext(); ) {
            var id = iterator.next();
            if (rows.stream().anyMatch(row -> id.equals(row.id()) && row.factsDigest() != null
                    && keptDigests.contains(row.factsDigest()))) {
                iterator.remove();
                changed = true;
            }
        }
        return changed;
    }

    private static Set<String> factsToDelete(List<Row> rows, Set<String> removable, Set<String> keptDigests) {
        var factsToDelete = new LinkedHashSet<String>();
        for (var row : rows) {
            if (row.id() != null && removable.contains(row.id()) && row.factsDigest() != null
                    && !keptDigests.contains(row.factsDigest())) {
                factsToDelete.add(row.factsDigest());
            }
        }
        return factsToDelete;
    }

    private RecoveryStep.Outcome workspaceRows(String projectId, Instant at) {
        var workspace = JournalScope.workspace(base, projectId);
        var cutoff = at.minus(retention.workspaceRowsDays(), ChronoUnit.DAYS);
        var swept = new ArrayList<String>();
        var skipped = new ArrayList<String>();
        try (var lock = lockManager.openTransaction()) {
            lock.acquire(workspace.lockKey());
            var transaction = ScopeTransaction.open(lock, workspace, auditSink, clock);
            var selection = selectWorkspaceRows(workspace, cutoff, skipped);
            var hadTarget = false;
            hadTarget |= replace(transaction, selection.findings(), selection.findingsRemovable(), FINDING_CLOSED, at,
                    swept);
            hadTarget |= replace(transaction, selection.questions(), selection.questionsRemovable(),
                    QUESTION_ANSWERED, at, swept);
            if (selection.decisions() != null) {
                var decisions = selection.decisions();
                hadTarget |= replace(transaction, decisions.rows(), decisions.removable(), DECISION_CLOSED, at, swept);
                for (var digest : decisions.factsToDelete()) {
                    transaction.delete(DECISION_FACTS + digest + FACTS_SUFFIX);
                    hadTarget = true;
                }
                for (var orphan : decisions.orphanFacts()) {
                    transaction.delete(DECISION_FACTS + orphan.digest() + FACTS_SUFFIX);
                    transaction.owe(AuditEvent.technicalResidueRemoved(FACTS_UNREFERENCED, orphan.digest(),
                            orphan.evidence(), at, transaction.recordId().value()));
                    swept.add(shortKind(FACTS_UNREFERENCED) + " " + orphan.digest());
                    hadTarget = true;
                }
            }
            hadTarget |= replace(transaction, selection.verdicts(), selection.verdictsRemovable(), SCREEN_VERDICT, at,
                    swept);
            hadTarget |= sweepMetrics(transaction, workspace, selection.metrics(), at, swept);
            if (hadTarget) {
                transaction.commit();
            }
        } catch (UncheckedIOException | IllegalArgumentException | IllegalStateException e) {
            return new RecoveryStep.Outcome.Failed("workspace rows not swept: " + e.getClass().getSimpleName() + ": "
                    + e.getMessage() + "; removed before the fault: " + swept);
        }
        return new RecoveryStep.Outcome.Done(report("workspace rows", swept, skipped));
    }

    private boolean sweepMetrics(ScopeTransaction transaction, JournalScope workspace, @Nullable MetricsSelection selection,
            Instant at, List<String> swept) {
        if (selection == null || selection.removed().isEmpty()) {
            return false;
        }
        transaction.replace(new MetricsStore(workspace).storePath(),
                MetricsCodec.write(new MetricsCodec.Document(selection.kept(), selection.document().idleRows(),
                        selection.document().waitRows(), selection.document().foreignRows())));
        for (var row : selection.removed()) {
            transaction.owe(AuditEvent.technicalResidueRemoved(METRICS_TASK, row.queueTaskId(),
                    "task row recorded at " + row.recordedAt(), at, transaction.recordId().value()));
            swept.add("metrics row " + row.queueTaskId());
        }
        return true;
    }

    // ---------------------------------------------------------------- ended records selection

    private record QueueCandidate(QueueStore store, QueueTaskRecord task) {
    }

    private record JobCandidate(JobRecordStore store, JobRecord job) {
    }

    private EndedSelection selectEndedRecords(String projectId, Instant cutoff, List<String> skipped) {
        var queues = new ArrayList<QueueCandidate>();
        var jobs = new ArrayList<JobCandidate>();
        selectQueue(projectId, QueueStore.ofProject(base, projectId, lockManager), cutoff, skipped, queues);
        selectQueue(projectId, QueueStore.ofMachine(base, lockManager), cutoff, skipped, queues);
        selectJobs(JobRecordStore.ofProject(base, projectId), cutoff, skipped, jobs);
        selectJobs(JobRecordStore.ofMachine(base), cutoff, skipped, jobs);
        return new EndedSelection(List.copyOf(queues), List.copyOf(jobs));
    }

    private record EndedSelection(List<QueueCandidate> queues, List<JobCandidate> jobs) {

        private List<Candidate> candidates() {
            var candidates = new ArrayList<Candidate>();
            for (var queue : queues) {
                candidates.add(new Candidate(QUEUE_TASK_ENDED, queue.task().queueTaskId(),
                        "queue task closed at " + queue.task().closedAt()));
            }
            for (var job : jobs) {
                candidates.add(new Candidate(JOB_ENDED, job.job().jobId().value(),
                        "job ended at " + job.job().endedAt()));
            }
            return List.copyOf(candidates);
        }
    }

    private void selectQueue(String projectId, QueueStore queue, Instant cutoff, List<String> skipped,
            List<QueueCandidate> out) {
        for (var id : queue.queueTaskIds()) {
            readQueueTask(queue, id.value(), skipped)
                    .flatMap(task -> queueCandidate(projectId, queue, task, cutoff, skipped))
                    .ifPresent(out::add);
        }
    }

    private Optional<QueueCandidate> queueCandidate(String projectId, QueueStore queue, QueueTaskRecord task,
            Instant cutoff, List<String> skipped) {
        if (task.closedAt() == null || !task.closedAt().isBefore(cutoff) || holdsDeliveredAnswer(queue, task)
                || stillListedByScope(projectId, task, skipped)) {
            return Optional.empty();
        }
        return Optional.of(new QueueCandidate(queue, task));
    }

    /**
     * Whether a delivered-answer record of the task is still there. The answer of a closed task that fell back is
     * kept in that record until the next task of its slot has acknowledged it, and the task protocol reads it only
     * through the task's own record: the task is kept as long as the record is, whatever its age. The protocol deletes
     * the record, so the task becomes a candidate with the pass after that.
     */
    private static boolean holdsDeliveredAnswer(QueueStore queue, QueueTaskRecord task) {
        return Files.exists(queue.deliveredAnswerPath(task.queueTaskId()), LinkOption.NOFOLLOW_LINKS);
    }

    /**
     * Whether the task's scope still lists it in its {@code active_tasks}. A scope whose status cannot be read keeps
     * the task and is reported, so no task still listed is removed on unreadable evidence.
     */
    private boolean stillListedByScope(String projectId, QueueTaskRecord task, List<String> skipped) {
        var scope = scopeOf(projectId, task.scope());
        try {
            Optional<WorkflowStatus> status = new WorkflowStatusStore(scope).read();
            if (status.isEmpty()) {
                return false;
            }
            return status.get().activeTasks().values().stream()
                    .anyMatch(entry -> task.queueTaskId().equals(entry.queueTaskId()));
        } catch (StoreRefusal | UncheckedIOException unreadable) {
            skipped.add(task.queueTaskId() + " (scope status " + unreadable.getClass().getSimpleName() + ")");
            return true;
        }
    }

    private JournalScope scopeOf(String projectId, QueueTaskRecord.Scope scope) {
        return switch (scope.type()) {
            case PLAN -> JournalScope.plan(base, projectId, Objects.requireNonNull(scope.id()));
            case EPIC -> JournalScope.epic(base, projectId, Objects.requireNonNull(scope.id()));
            case WORKSPACE -> JournalScope.workspace(base, projectId);
            case MACHINE -> JournalScope.machine(base);
        };
    }

    private void selectJobs(JobRecordStore store, Instant cutoff, List<String> skipped, List<JobCandidate> out) {
        for (var jobId : store.jobIds()) {
            readJob(store, jobId, skipped)
                    .flatMap(job -> jobCandidate(store, job, cutoff, skipped))
                    .ifPresent(out::add);
        }
    }

    private Optional<JobCandidate> jobCandidate(JobRecordStore store, JobRecord job, Instant cutoff,
            List<String> skipped) {
        if (!job.status().isSettled() || job.endedAt() == null || !job.endedAt().isBefore(cutoff)) {
            return Optional.empty();
        }
        if (job.scope().type() == JobRecord.Scope.Type.PLAN || job.scope().type() == JobRecord.Scope.Type.EPIC) {
            return Optional.empty();
        }
        if (tellsOfAWorktree(job)) {
            return Optional.empty();
        }
        var jobDirectory = base.resolve("run/jobs").resolve(job.jobId().value());
        if (Files.isDirectory(jobDirectory, LinkOption.NOFOLLOW_LINKS)) {
            skipped.add(job.jobId().value() + " (its job-private directory remains)");
            return Optional.empty();
        }
        return Optional.of(new JobCandidate(store, job));
    }

    /**
     * Whether the job worked in a worktree of the product whose directory is still there. Its records say that somebody
     * worked in it, or that the project script set it up or failed there, and a later start would otherwise run that
     * script in a tree that is in use. The records go once the directory is gone and no renewal of it is under way; all
     * others go by their age alone.
     */
    private static boolean tellsOfAWorktree(JobRecord job) {
        var tree = job.tree();
        if (tree == null) {
            return false;
        }
        var directory = Path.of(tree);
        return directory.getParent() != null && directory.getParent().endsWith(BaselineWorktreePlan.ROOT)
                && !directory.getFileName().toString().startsWith("_")
                && (Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)
                || Files.exists(directory.getParent().resolveSibling("renewals").resolve(directory.getFileName())));
    }

    private RecoveryStep.Outcome endedRecords(String projectId, Instant at) {
        var cutoff = at.minus(retention.taskRecordsDays(), ChronoUnit.DAYS);
        var swept = new ArrayList<String>();
        var skipped = new ArrayList<String>();
        try {
            var selection = selectEndedRecords(projectId, cutoff, skipped);
            sweepQueues(projectId, selection.queues(), cutoff, at, swept, skipped);
            sweepJobs(selection.jobs(), cutoff, at, swept, skipped);
        } catch (UncheckedIOException | IllegalArgumentException | IllegalStateException e) {
            return new RecoveryStep.Outcome.Failed("ended records not swept: " + e.getClass().getSimpleName() + ": "
                    + e.getMessage() + "; removed before the fault: " + swept);
        }
        return new RecoveryStep.Outcome.Done(report("ended records", swept, skipped));
    }

    private void sweepQueues(String projectId, List<QueueCandidate> candidates, Instant cutoff, Instant at,
            List<String> swept, List<String> skipped) {
        for (var candidate : candidates) {
            var queue = candidate.store();
            var id = candidate.task().queueTaskId();
            try (var lock = lockManager.openTransaction()) {
                lock.acquire(queue.lockKey());
                var skippedBefore = skipped.size();
                var current = readQueueTask(queue, id, skipped)
                        .flatMap(task -> queueCandidate(projectId, queue, task, cutoff, skipped));
                if (current.isEmpty()) {
                    if (skipped.size() == skippedBefore) {
                        skipped.add(id + " (kept: evidence changed)");
                    }
                    continue;
                }
                var closedAt = current.get().task().closedAt();
                auditSink.append(AuditEvent.technicalResidueRemoved(QUEUE_TASK_ENDED, id,
                        "queue task closed at " + closedAt, at, TransactionId.generate(clock).value()));
                if (deleteRecord(queue.recordPath(id))) {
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

    private void sweepJobs(List<JobCandidate> candidates, Instant cutoff, Instant at, List<String> swept,
            List<String> skipped) {
        for (var candidate : candidates) {
            var store = candidate.store();
            var jobId = candidate.job().jobId();
            try (var lock = lockManager.openTransaction()) {
                lock.acquire(store.lockKey(candidate.job().scope()));
                var skippedBefore = skipped.size();
                // A candidate of the selection whose evidence changed before its turn is counted as kept: evidence
                // changed; the reasons of the re-judge are not repeated here.
                var rejudged = new ArrayList<String>();
                var current = readJob(store, jobId, skipped)
                        .flatMap(job -> jobCandidate(store, job, cutoff, rejudged));
                if (current.isEmpty()) {
                    if (skipped.size() == skippedBefore) {
                        skipped.add(jobId.value() + " (kept: evidence changed)");
                    }
                    continue;
                }
                var endedAt = current.get().job().endedAt();
                auditSink.append(AuditEvent.technicalResidueRemoved(JOB_ENDED, jobId.value(),
                        "job ended at " + endedAt, at, TransactionId.generate(clock).value()));
                if (deleteRecord(store.recordPath(jobId))) {
                    swept.add("job " + jobId.value());
                } else {
                    skipped.add(jobId.value() + " (removed by another pass)");
                }
            }
        }
    }

    private Optional<JobRecord> readJob(JobRecordStore store, JobId jobId, List<String> skipped) {
        try {
            return store.read(jobId);
        } catch (StoreRefusal | UncheckedIOException unreadable) {
            skipped.add(jobId.value() + " (" + unreadable.getClass().getSimpleName() + ")");
            return Optional.empty();
        }
    }

    private static boolean deleteRecord(Path file) {
        try {
            return Files.deleteIfExists(file);
        } catch (IOException e) {
            throw new UncheckedIOException("Residue record cannot be removed: " + file, e);
        }
    }

    /** Replaces the JSONL store without the removable rows and owes one audit record per removed group. */
    private boolean replace(ScopeTransaction transaction, @Nullable List<Row> rows, Set<String> removable,
            String kind, Instant at, List<String> swept) {
        if (rows == null || removable.isEmpty()) {
            return false;
        }
        var kept = new StringBuilder();
        for (var row : rows) {
            if (row.id() != null && removable.contains(row.id())) {
                continue;
            }
            kept.append(row.line()).append('\n');
        }
        transaction.replace(rowStorePath(rows), kept.toString().getBytes(StandardCharsets.UTF_8));
        var current = new LinkedHashMap<String, Row>();
        for (var row : rows) {
            if (row.id() != null) {
                current.put(row.id(), row);
            }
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
            if (row.id() != null) {
                current.put(row.id(), row);
            }
        }
        var removable = new LinkedHashSet<String>();
        current.values().stream()
                .filter(row -> row.closed() && row.endedAt() != null && row.endedAt().isBefore(cutoff))
                .forEach(row -> removable.add(row.id()));
        return removable;
    }

    /**
     * Reads a workspace JSONL store as its complete lines, each parsed into a {@link Row}; {@code null} when the store
     * does not exist, and a store with any line that cannot be read is skipped whole, because a row that cannot be read
     * may belong to a group that would otherwise be removed.
     */
    private Optional<List<Row>> jsonl(JournalScope workspace, String storePath, List<String> skipped,
            LineReader reader) {
        var file = workspace.resolve(storePath);
        var content = StoreSnapshot.read(file).content();
        if (content.isEmpty()) {
            return Optional.empty();
        }
        var rows = new ArrayList<Row>();
        var lines = completeLines(content.get());
        if (lines.isEmpty()) {
            return Optional.empty();
        }
        for (var index = 0; index < lines.size(); index++) {
            var bytes = lines.get(index);
            try {
                StrictJson.requireCurrentVersion(file, bytes, 1);
                rows.add(reader.read(fields(file, bytes), storePath, index,
                        new String(bytes, StandardCharsets.UTF_8)));
            } catch (StoreRefusal | UncheckedIOException | DateTimeException refused) {
                skipped.add(storePath + " line " + (index + 1) + " (" + refused.getClass().getSimpleName() + ")");
                return Optional.empty();
            }
        }
        return Optional.of(rows);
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
     * Reads one decision-log line: a decision is closed, and its facts snapshot deletable, only when its identifier is
     * present and its {@code facts_digest}, when it carries one, is a lower-case SHA-256; any other value is kept as no
     * end evidence. A line without a decision id answers a row with a {@code null} id, which no selection names.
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

    /**
     * One parsed line of a workspace JSONL store.
     *
     * @param id          the key of the row's group, or {@code null} when the line carries none
     * @param closed      whether the line evidences the group's end
     * @param endedAt     the instant the store recorded that end; {@code null} when it records none
     * @param evidence    the positive evidence, named for the removal record
     * @param factsDigest a decision's facts snapshot digest; {@code null} for every other row
     * @param storePath   the store the row was read from, relative to the scope
     * @param line        the line as it was read
     * @since 0.1
     */
    @Builder
    record Row(@Nullable String id, boolean closed, @Nullable Instant endedAt, @Nullable String evidence,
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
