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
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.JsonlStoreFile.Accepted;
import de.planmarshall.core.store.JsonlStoreFile.Entry;
import de.planmarshall.core.store.JsonlStoreFile.Refused;

/**
 * The decision log {@code decision-log.jsonl} of one scope (Store Schemas § Decision Log; Model Work § Decision Log):
 * one {@link DecisionRecord} per decision or correction of the scope, modelled on {@link QuestionLog}. This writer only
 * appends: it rewrites and removes no line, and a correction is a new {@code corrected} line. The one removal of lines
 * is not this type's: the periodic residue sweep removes the workspace scope's old decision rows whose facts nothing
 * references any more (Store Schemas § Decision Log, Retention; PM-WF-19).
 * <p>
 * Every scope that takes decisions has one log: a plan {@code plans/<plan_id>/decision-log.jsonl}, an epic
 * {@code epics/<epic_id>/decision-log.jsonl}, the workspace {@code workspace/decision-log.jsonl}, and a pending entry
 * {@code pending/<entry_id>/decision-log.jsonl} ({@link #ofEntry(JournalScope, EntryId)}), which is copied into the
 * plan scope the entry creates. The directory of a log exists before its first append; this type does not create it.
 * <p>
 * An append is never committed on its own: it adds its lines as the one append target the log is in the caller's
 * {@link ScopeTransaction}, which holds the lock of the scope; a transaction that has to add several lines to one log
 * adds them as one block ({@link #append(ScopeTransaction, List)}), and a second append to the same log in the same
 * transaction is refused. The scope-wide identifier {@code D-0001} is the next
 * value of the scope's {@code decision_id} counter, taken through {@link IdentifierCounters#allocate} in the same
 * transaction ({@link #allocateDecisionId(ScopeTransaction)}); a pending entry, which has no status and no counters,
 * takes the highest identifier its own log holds or this transaction already allocated for it plus one, and reserves
 * the result in the transaction. A {@code corrected} line names a decision the log holds and
 * carries no identifier of its own; {@code follows} names a decision the log holds. A log that holds a line refused
 * when read refuses every append (fail closed, as {@link QuestionLog} does).
 * <p>
 * A read without the lock ({@link #read()}) reports a torn tail and refused lines with their line numbers while the
 * lines around them stay readable. This read is the engine read of the resource
 * {@code pm://plan/{plan_id}/decision-log}.
 *
 * @since 0.1
 */
public final class DecisionLog {

    /** The file name of the decision log of a scope. */
    public static final String FILE_NAME = "decision-log.jsonl";

    private static final String WORKSPACE_DIRECTORY = "workspace";
    private static final String WORKSPACE_PARAMETER = WORKSPACE_DIRECTORY;
    private static final Pattern DECISION_ID = Pattern.compile("D-(\\d+)");
    private static final String DECISION_ID_FORMAT = "D-%04d";
    private static final long MAX_DECISION_NUMBER = 9_999_999L;

    private final JournalScope scope;
    private final String storePath;
    private final boolean entry;

    /**
     * What a read of the log found: one entry per complete line, each a record or a refused line, and a torn tail
     * apart from them.
     *
     * @param store          the log that was read
     * @param entries        one entry per complete line, in the order of the log
     * @param tornTailOffset the byte offset where a last line without a newline begins; {@code null} if there is none
     * @since 0.1
     */
    public record Lines(Path store, List<Entry<DecisionRecord>> entries, @Nullable Long tornTailOffset) {

        /** @throws NullPointerException if the store or the entries are {@code null} */
        public Lines {
            Objects.requireNonNull(store, "store");
            entries = List.copyOf(entries);
        }

        /** @return the decision records that were read, in the order of the log, without the refused lines */
        public List<DecisionRecord> records() {
            return entries.stream().filter(line -> line instanceof Accepted<DecisionRecord>)
                    .map(line -> ((Accepted<DecisionRecord>) line).value()).toList();
        }

        /** @return the refused lines with their line numbers and refusals, in the order of the log */
        public List<Refused<DecisionRecord>> refused() {
            return entries.stream().filter(line -> line instanceof Refused<DecisionRecord>)
                    .map(line -> (Refused<DecisionRecord>) line).toList();
        }

        /**
         * @param decisionId a decision identifier
         * @return whether the readable decided lines name that decision
         */
        public boolean holdsDecision(String decisionId) {
            Objects.requireNonNull(decisionId, "decisionId");
            return records().stream().anyMatch(decision -> decision.event() == DecisionRecord.Event.DECIDED
                    && decision.decisionId().equals(decisionId));
        }

        /**
         * The highest identifier number the readable lines carry; 0 when the log has no readable line.
         *
         * @return the highest {@code D-<n>} number of the readable lines
         */
        public long highestDecisionNumber() {
            var highest = 0L;
            for (var decision : records()) {
                Matcher matcher = DECISION_ID.matcher(decision.decisionId());
                if (matcher.matches()) {
                    highest = Math.max(highest, Long.parseLong(matcher.group(1)));
                }
            }
            return highest;
        }
    }

    /**
     * Why an append was refused; nothing was added to the transaction then.
     *
     * @param detail the reason, naming the decision or the refused line
     * @since 0.1
     */
    public record Refusal(String detail) {

        /** @throws NullPointerException if the detail is {@code null} */
        public Refusal {
            Objects.requireNonNull(detail, "detail");
        }
    }

    /**
     * @param scope the plan, epic or workspace scope whose decision log this is
     * @throws IllegalArgumentException if the scope is the machine scope or the lesson store, which have no decision log
     */
    public DecisionLog(JournalScope scope) {
        this(Objects.requireNonNull(scope, "scope"), switch (scope.type()) {
            case PLAN, EPIC -> FILE_NAME;
            case WORKSPACE -> WORKSPACE_DIRECTORY + "/" + FILE_NAME;
            case MACHINE, LESSONS -> throw new IllegalArgumentException(
                    "A decision log lives in a plan, epic or workspace scope, not " + scope.type().wireName());
        }, false);
    }

    private DecisionLog(JournalScope scope, String storePath, boolean entry) {
        this.scope = scope;
        this.storePath = storePath;
        this.entry = entry;
    }

    /**
     * @param workspace the workspace scope of the project, whose stores include the pending entries
     * @param entryId   the pending entry
     * @return the decision log of the entry, {@code pending/<entry_id>/decision-log.jsonl}
     * @throws IllegalArgumentException if the scope is no workspace scope
     */
    public static DecisionLog ofEntry(JournalScope workspace, EntryId entryId) {
        Objects.requireNonNull(workspace, WORKSPACE_PARAMETER);
        Objects.requireNonNull(entryId, "entryId");
        if (workspace.type() != JournalScopeType.WORKSPACE) {
            throw new IllegalArgumentException("The decision log of an entry belongs to the workspace scope, not to "
                    + workspace.type().wireName());
        }
        return new DecisionLog(workspace,
                PendingEntryStore.DIRECTORY + "/" + entryId.value() + "/" + FILE_NAME, true);
    }

    /** @return the log file, absolute and normalized */
    public Path store() {
        return scope.resolve(storePath);
    }

    /** @return the path of the log relative to the path base of its scope, as its journal and sidecar name it */
    public String storePath() {
        return storePath;
    }

    /**
     * Reads the log without a lock. A torn tail is reported, never read as a line, and a refused line keeps its line
     * number; nothing is repaired.
     *
     * @return what the log holds; no entry if it does not exist
     * @throws UncheckedIOException if the log exists and cannot be read
     */
    public Lines read() {
        var file = store();
        var content = new JsonlStoreFile(file, scope.lockKey()).snapshot();
        return new Lines(file, content.decode(DecisionRecord.FORMAT_VERSION,
                line -> DecisionRecordCodec.read(file, line)), content.tornTailOffset());
    }

    private Lines read(ScopeTransaction transaction) {
        var file = store();
        if (transaction.isReplaceTarget(file)) {
            var content = transaction.targetContent(storePath);
            if (content.isPresent()) {
                var staged = new JsonlStoreFile(file, scope.lockKey()).parse(content.get());
                return new Lines(file, staged.decode(DecisionRecord.FORMAT_VERSION,
                        line -> DecisionRecordCodec.read(file, line)), staged.tornTailOffset());
            }
        }
        return read();
    }

    /**
     * Allocates the next scope-wide decision identifier: the next value of the scope's {@code decision_id} counter for
     * a plan, epic or workspace scope, counted as a target of the caller's transaction through
     * {@link IdentifierCounters#allocate}, or the highest identifier the entry's own log holds or this transaction
     * already allocated for it plus one for a pending entry, reserved in the transaction. The highest identifier the
     * scope's log holds, including a log copied into the transaction before the commit, repairs a lagging counter
     * first. A transaction that is not committed leaves the counter unchanged and the same identifier is returned
     * again; within one entry transaction, repeated allocations take consecutive identifiers.
     *
     * @param transaction an open transaction of this log's scope, opened by the caller's lock transaction
     * @return the decision identifier, {@code D-} and at least four digits
     * @throws IllegalArgumentException if the transaction belongs to another scope
     * @throws IllegalStateException    if the log holds a refused line or the scope has no status document
     */
    public String allocateDecisionId(ScopeTransaction transaction) {
        Objects.requireNonNull(transaction, "transaction");
        WaiverLog.requireOwnScope(transaction, scope, "decision log");
        var lines = read(transaction);
        if (!lines.refused().isEmpty()) {
            throw new IllegalStateException("The decision log of %s holds a refused line %d and cannot allocate an id"
                    .formatted(scope.pathBase(), lines.refused().getFirst().line()));
        }
        if (entry) {
            var reserved = transaction.decisionAllocations(storePath).stream().mapToLong(DecisionLog::decisionNumber)
                    .max().orElse(0);
            var next = Math.max(lines.highestDecisionNumber(), reserved) + 1;
            if (next > MAX_DECISION_NUMBER) {
                throw new IllegalStateException(
                        "The decision log of %s has no decision id left".formatted(scope.pathBase()));
            }
            var decisionId = String.format(Locale.ROOT, DECISION_ID_FORMAT, next);
            transaction.markDecisionAllocation(storePath, decisionId);
            return decisionId;
        }
        var highest = lines.highestDecisionNumber();
        var store = new WorkflowStatusStore(transaction.scope());
        var status = store.read(transaction).orElseThrow(() -> new IllegalStateException(
                "The scope %s has no status document to allocate a decision id in"
                        .formatted(scope.pathBase())));
        var current = status.counters().counter(IdentifierCounters.Kind.DECISION_ID);
        if (Math.max(highest, current) + 1 > MAX_DECISION_NUMBER) {
            throw new IllegalStateException(
                    "The scope %s has no decision id left".formatted(scope.pathBase()));
        }
        if (highest > current) {
            store.update(transaction, currentStatus -> currentStatus.withCounters(currentStatus.counters()
                    .with(IdentifierCounters.Kind.DECISION_ID, highest)));
        }
        long next = IdentifierCounters.allocate(IdentifierCounters.Kind.DECISION_ID, transaction);
        var decisionId = String.format(Locale.ROOT, DECISION_ID_FORMAT, next);
        transaction.markDecisionAllocation(storePath, decisionId);
        return decisionId;
    }

    /**
     * Adds one decision record line as an append target of the caller's transaction. The log is read while the
     * caller's transaction holds the lock of the scope; a log holding a refused line refuses every append, and a
     * correction or a followed decision must name a decision the log holds.
     *
     * @param transaction an open transaction of this log's scope
     * @param decision    the record to append
     * @return empty if the line was added to the transaction; the refusal naming the reason otherwise, nothing added
     * @throws IllegalArgumentException if the transaction belongs to another scope or the log is a target of the
     *                                  transaction already: a second append to one log in one transaction is refused
     * @throws IllegalStateException    if the transaction was committed
     * @throws UncheckedIOException     if the log exists and cannot be read
     */
    public Optional<Refusal> append(ScopeTransaction transaction, DecisionRecord decision) {
        Objects.requireNonNull(decision, "decision");
        return append(transaction, List.of(decision));
    }

    /**
     * Adds several decision record lines as one append target of the caller's transaction, in their order. The same
     * checks as {@link #append(ScopeTransaction, DecisionRecord)} apply to every line, so a decided line and the
     * correction of an earlier decision it takes can be written in one transaction and one block of the log.
     *
     * @param transaction an open transaction of this log's scope
     * @param decisions   the records to append, at least one
     * @return empty if the lines were added to the transaction; the refusal naming the reason otherwise, nothing added
     * @throws IllegalArgumentException if the transaction belongs to another scope, the log is a target of the
     *                                  transaction already, or the list is empty
     * @throws NullPointerException     if a decision in the list is {@code null}
     * @throws IllegalStateException    if the transaction was committed
     * @throws UncheckedIOException     if the log exists and cannot be read
     */
    public Optional<Refusal> append(ScopeTransaction transaction, List<DecisionRecord> decisions) {
        Objects.requireNonNull(transaction, "transaction");
        var toAppend = List.copyOf(Objects.requireNonNull(decisions, "decisions"));
        if (toAppend.isEmpty()) {
            throw new IllegalArgumentException("An append to the decision log has at least one decision");
        }
        WaiverLog.requireOwnScope(transaction, scope, "decision log");
        var lines = read();
        if (!lines.refused().isEmpty()) {
            return Optional.of(new Refusal(
                    "The decision log of %s holds a refused line %d and refuses every append"
                            .formatted(scope.pathBase(), lines.refused().getFirst().line())));
        }
        var refusal = batchRefusal(transaction, lines, toAppend);
        if (refusal.isPresent()) {
            return refusal;
        }
        var block = new ByteArrayOutputStream();
        toAppend.forEach(decision -> block.writeBytes(WaiverLog.line(DecisionRecordCodec.write(decision))));
        transaction.append(storePath, block.toByteArray());
        return Optional.empty();
    }

    /** Checks every line of a batch against the persisted log and the lines before it. */
    private Optional<Refusal> batchRefusal(ScopeTransaction transaction, Lines lines,
            List<DecisionRecord> toAppend) {
        var records = lines.records();
        var decidedIds = new HashSet<String>();
        for (var decision : toAppend) {
            if (decision.event() == DecisionRecord.Event.CORRECTED
                    && !holdsDecision(records, decision.decisionId())) {
                return Optional.of(new Refusal(
                        "The corrected decision '%s' is not held by the decision log"
                                .formatted(decision.decisionId())));
            }
            if (decision.follows() != null && !holdsDecision(records, decision.follows())) {
                return Optional.of(new Refusal(
                        "The followed decision '%s' is not held by the decision log"
                                .formatted(decision.follows())));
            }
            if (decision.event() == DecisionRecord.Event.DECIDED) {
                if (!decidedIds.add(decision.decisionId())) {
                    return Optional.of(new Refusal(
                            "The decision id '%s' occurs twice in the batch".formatted(decision.decisionId())));
                }
                var refusal = decidedIdRefusal(transaction, lines, decision.decisionId());
                if (refusal.isPresent()) {
                    return refusal;
                }
            }
        }
        return Optional.empty();
    }

    private Optional<Refusal> decidedIdRefusal(ScopeTransaction transaction, Lines lines, String decisionId) {
        var highest = lines.highestDecisionNumber();
        var number = decisionNumber(decisionId);
        if (number <= highest) {
            return Optional.of(new Refusal(
                    "The decision id '%s' is not after the highest decision id in the log".formatted(decisionId)));
        }
        if (!transaction.isDecisionAllocationMarked(storePath, decisionId)) {
            return Optional.of(new Refusal(
                    "The decided decision '%s' takes no allocated id in this transaction".formatted(decisionId)));
        }
        return Optional.empty();
    }

    private static long decisionNumber(String decisionId) {
        Matcher matcher = DECISION_ID.matcher(decisionId);
        return matcher.matches() ? Long.parseLong(matcher.group(1)) : 0;
    }

    private static boolean holdsDecision(List<DecisionRecord> records, String decisionId) {
        return records.stream().anyMatch(decision -> decision.event() == DecisionRecord.Event.DECIDED
                && decision.decisionId().equals(decisionId));
    }
}
