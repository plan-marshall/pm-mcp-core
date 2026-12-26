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

import de.cuioss.tools.logging.CuiLogger;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import lombok.Builder;

import de.planmarshall.core.log.CoreLogMessages.WARN;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.TransactionJournal.Mode;
import de.planmarshall.core.store.TransactionJournal.Target;

/**
 * One write to the stores of a scope, run through the transaction journal of the scope (PM-IMPL-7). A single-store
 * write is a transaction with one target.
 * <p>
 * The targets are collected first, at most one per store, each a replace, a create, an append or a delete, and
 * written by {@link #commit()} in five steps:
 * <ol>
 * <li><em>Stage</em>: the new content of every replaced store is written to {@code <store>.tmp.<transaction id>}, and
 * the block of every append to {@code <store>.append.<transaction id>}, each forced to disk. A torn tail of a JSONL
 * store is repaired first, so the size before the append is the repaired size. A delete stages nothing.</li>
 * <li><em>Journal</em>: the journal is written by atomic rename and forced to disk with its directory. From here on a
 * stopped write is completed by {@link JournalRecovery}.</li>
 * <li><em>Apply</em>: every replaced store is renamed over by its staged file, every staged block appended, every
 * deleted store removed, and the directories of the stores are forced to disk.</li>
 * <li><em>Digests</em>: the digest sidecar of the scope is written with the size and SHA-256 the journal records for
 * each replaced or appended store, and without the entry of each deleted store.</li>
 * <li><em>Close</em>: the audit records the transaction owes ({@link #owe(AuditEvent)}) are handed to the audit sink,
 * then, where none stayed owed, the journal is deleted and its directory forced to disk. A refused record keeps the
 * journal for the recovery, which hands it over again. After this step the actions registered through
 * {@link #afterCommit(Runnable)} run; they belong to no transaction, a rollback runs none of them, and an action
 * failing with {@link UncheckedIOException} is caught and logged as {@code PM_CORE-103}, so it neither masks the
 * commit nor stops the later actions; other runtime failures are not caught. Because a refused audit
 * record keeps the journal, an after-commit action may run while the journal still exists for the recovery; the
 * committed data is already in place, and reconciliation happens against the stores rather than the report alone.</li>
 * </ol>
 * Every step is a check-then-act on files that only the holder of the scope lock writes, so the transaction is opened
 * and committed only by a transaction that holds the key of the scope. Nothing removes a staged file or the journal
 * when a step fails: a write stopped at any point leaves exactly what a killed process leaves, and the recovery of the
 * scope decides what becomes of it.
 * <p>
 * A create ({@link #create(String, byte[])}) is a replace of a store that must not exist yet. Whether it exists is
 * checked by the commit, under the scope lock and before anything is staged, not while the targets are collected:
 * two transactions of one lock transaction can both collect a create of the same store, and only the check at the
 * commit sees the store the first of them wrote. The journal records a create as a replace, so the recovery of the
 * scope treats both alike.
 * <p>
 * The directory of every store exists before the commit; this type does not create it.
 *
 * @since 0.1
 */
public final class ScopeTransaction {

    private static final CuiLogger LOGGER = new CuiLogger(ScopeTransaction.class);
    private static final String FIELD_LOG_STORE_PATH = "logStorePath";

    /**
     * A step of {@link #commit()}, after which the step hook is called.
     *
     * @since 0.1
     */
    public enum Step {
        /** A target was staged; the hook is called once per target. */
        STAGE,
        /** The journal was written. */
        JOURNAL,
        /** A target was applied; the hook is called once per target. */
        APPLY,
        /** The digest sidecar was written. */
        DIGESTS
    }

    /**
     * Called between the steps of {@link #commit()} and between the targets of one step. The tests of crash
     * consistency stop a write there by throwing; production passes {@link #NONE}.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface StepHook {

        /** The hook that does nothing. */
        StepHook NONE = (step, target) -> {
            // production: no boundary is observed
        };

        /**
         * @param step   the step that just completed
         * @param target the index of the target the step completed for; 0 for a step without targets
         */
        void after(Step step, int target);
    }

    private final LockTransaction transaction;
    private final JournalScope scope;
    private final AuditSink auditSink;
    private final Clock clock;
    private final StepHook hook;
    private final TransactionId transactionId;
    private final Map<Path, PendingTarget> targets = new LinkedHashMap<>();
    private final List<AuditEvent> owedEvents = new ArrayList<>();
    private final List<Runnable> afterCommitActions = new ArrayList<>();
    private final Set<String> decisionAllocations = new LinkedHashSet<>();
    private boolean committed;

    /**
     * A target collected before the commit.
     * <p>
     * The record is package-private so its contract test, in this package, can reach it: a pending target is an
     * in-memory value of the transaction until the commit, not part of the store's public API (operator decision at the
     * refine of PLAN-V2-86).
     *
     * @param path         the store, relative to the path base in normalized form with {@code /} as separator
     * @param mode         replace, append or delete
     * @param content      the new content or the appended block, held, not copied; empty for a delete
     * @param mustBeAbsent whether the commit is refused when the store exists; true only for a create
     */
    @Builder
    record PendingTarget(String path, Mode mode, byte[] content, boolean mustBeAbsent) {

        @Override
        public boolean equals(Object other) {
            return other instanceof PendingTarget(String otherPath, Mode otherMode, byte[] otherContent,
                    boolean otherMustBeAbsent)
                    && path.equals(otherPath) && mode == otherMode && Arrays.equals(content, otherContent)
                    && mustBeAbsent == otherMustBeAbsent;
        }

        @Override
        public int hashCode() {
            return Objects.hash(path, mode, mustBeAbsent) * 31 + Arrays.hashCode(content);
        }

        @Override
        public String toString() {
            return "PendingTarget[path=%s, mode=%s, mustBeAbsent=%s, %d bytes]".formatted(path, mode, mustBeAbsent,
                    content.length);
        }
    }

    private ScopeTransaction(LockTransaction transaction, JournalScope scope, AuditSink auditSink, Clock clock,
            StepHook hook) {
        this.transaction = transaction;
        this.scope = scope;
        this.auditSink = auditSink;
        this.clock = clock;
        this.hook = hook;
        this.transactionId = TransactionId.generate(clock);
    }

    /**
     * @return the id of the transaction, which its journal, its staged files and its {@code transaction_rolled_forward}
     *         record carry; never the id of a record it owes
     */
    public TransactionId transactionId() {
        return transactionId;
    }

    /**
     * Issues the {@code transaction_id} of one record the transaction owes. The id names that one record: it is
     * distinct from {@link #transactionId()} and from the id of every other record the transaction owes, and it is the
     * key by which the reader of the audit log drops a record handed over again. It travels with the owed record into
     * the journal, so a record the recovery hands over again keeps it.
     *
     * @return a fresh id, of the same form as a transaction id
     */
    public TransactionId recordId() {
        return TransactionId.generate(clock);
    }

    /** @return the scope whose stores the transaction writes; a store of this package checks it is its own */
    JournalScope scope() {
        return scope;
    }

    /**
     * @return the lock transaction whose key the transaction holds; a store of this package hands it to
     *         {@link ScopeIntegrity#verify} for a locked read
     */
    LockTransaction lockTransaction() {
        return transaction;
    }

    /**
     * @return where the records of the recovery and of the transaction are handed over; a store of this package hands
     *         it to {@link ScopeIntegrity#verify} for a locked read
     */
    AuditSink auditSink() {
        return auditSink;
    }

    /**
     * @param store a store of the scope, absolute and normalized
     * @return whether the store is a target of this transaction already
     */
    boolean isTarget(Path store) {
        return targets.containsKey(Objects.requireNonNull(store, "store"));
    }

    /** @return the store paths of the targets collected so far, relative to the path base in the journal's form */
    Set<String> targetPaths() {
        return targets.values().stream().map(PendingTarget::path)
                .collect(Collectors.toUnmodifiableSet());
    }

    /**
     * Replaces the content of a store that is a target of this transaction already, so a store composed by one writer
     * can be completed by another before the commit.
     *
     * @param relativePath a store path of the scope, relative to its path base
     * @param content      the new content
     * @throws IllegalArgumentException if the store is no target of the transaction, is a delete target, or does not
     *                                  lie in a directory the scope owns
     * @throws IllegalStateException    if the transaction was committed
     */
    void replaceTargetContent(String relativePath, byte[] content) {
        requireOpen();
        var store = scope.resolveWithoutLinks(relativePath);
        var existing = targets.get(store);
        if (existing == null || existing.mode() == Mode.DELETE) {
            throw new IllegalArgumentException(
                    "Store '%s' is no writable target of the transaction".formatted(relativePath));
        }
        targets.put(store, PendingTarget.builder().path(existing.path()).mode(existing.mode())
                .content(Objects.requireNonNull(content, "replacement content").clone())
                .mustBeAbsent(existing.mustBeAbsent()).build());
    }

    /**
     * Records that this transaction allocated one decision identifier for a log, so the log's append can require an
     * allocation of this transaction rather than any status target.
     *
     * @param logStorePath the decision log's store path
     * @param decisionId   the allocated decision identifier
     * @throws IllegalStateException if the transaction was committed
     */
    void markDecisionAllocation(String logStorePath, String decisionId) {
        requireOpen();
        decisionAllocations.add(Objects.requireNonNull(logStorePath, FIELD_LOG_STORE_PATH)
                + '\0' + Objects.requireNonNull(decisionId, "decisionId"));
    }

    /**
     * @param logStorePath the decision log's store path
     * @param decisionId   a decision identifier
     * @return whether this transaction allocated the identifier for the log
     */
    boolean isDecisionAllocationMarked(String logStorePath, String decisionId) {
        return decisionAllocations.contains(
                Objects.requireNonNull(logStorePath, FIELD_LOG_STORE_PATH) + '\0' + Objects.requireNonNull(decisionId,
                        "decisionId"));
    }

    /**
     * @param logStorePath the decision log's store path
     * @return the decision identifiers this transaction allocated for the log, in allocation order
     */
    Set<String> decisionAllocations(String logStorePath) {
        var prefix = Objects.requireNonNull(logStorePath, FIELD_LOG_STORE_PATH) + '\0';
        return decisionAllocations.stream().filter(marked -> marked.startsWith(prefix))
                .map(marked -> marked.substring(prefix.length())).collect(Collectors.toUnmodifiableSet());
    }

    /**
     * @param store a store of the scope, absolute and normalized
     * @return whether the store is a replace or create target of this transaction
     */
    boolean isReplaceTarget(Path store) {
        var target = targets.get(Objects.requireNonNull(store, "store"));
        return target != null && target.mode() == Mode.REPLACE;
    }

    /**
     * @param relativePath a store path of the scope, in the journal's form
     * @return the content the transaction will write to the store; empty if the store is a delete target or no target
     */
    Optional<byte[]> targetContent(String relativePath) {
        Objects.requireNonNull(relativePath, "relativePath");
        return targets.values().stream()
                .filter(target -> target.path().equals(relativePath) && target.mode() != Mode.DELETE)
                .map(target -> target.content().clone())
                .findFirst();
    }

    /**
     * Owes an audit record that the transaction hands over once its targets are applied, such as the
     * {@code cross_scope_reconciled} record of a derived write. The record is written into the journal before the
     * first store is touched, and the journal is deleted only after the sink accepted it; if the sink refuses it, or
     * the commit stops, the next recovery of the scope hands it over again.
     *
     * @param event the record, carrying its own {@link #recordId()} as {@code transaction_id}, so that a record handed
     *              over again is recognised
     * @throws IllegalArgumentException if a detail of the record is not a string, an integer, a list of strings or a
     *                                  non-empty nested object of those values
     * @throws IllegalStateException    if the transaction was committed
     */
    public void owe(AuditEvent event) {
        requireOpen();
        owedEvents.add(OwedAuditEvents.requireWritable(event));
    }

    /**
     * @return whether the transaction has a target: one without any has nothing to commit, and its {@link #commit()}
     *         is refused
     */
    boolean hasTarget() {
        return !targets.isEmpty();
    }

    /**
     * Registers an action to run after the transaction committed its data: the targets are applied, their digests are
     * written, the owed audit records are handed over and, where none stayed owed, the journal is closed. A refused
     * owed audit record keeps the journal for the recovery, and the actions still run because the data is already
     * committed; an action must therefore reconcile against the committed stores rather than assume the journal is
     * gone. Nothing of the action belongs to the transaction, so a rolled-back transaction runs it not; an action
     * throwing {@link UncheckedIOException} is caught and logged as {@code PM_CORE-103}, so it does not undo the
     * commit or stop the actions after it, while any other runtime failure is not caught. The close sites that announce a
     * committed change through an outside port (for example the {@code decision.closed_elsewhere} report of an answer)
     * register that call here rather than before the commit.
     *
     * @param action the action
     * @throws NullPointerException  if the action is {@code null}
     * @throws IllegalStateException if the transaction was committed
     */
    public void afterCommit(Runnable action) {
        requireOpen();
        afterCommitActions.add(Objects.requireNonNull(action, "action"));
    }

    /**
     * @param transaction a transaction that holds the key of the scope
     * @param scope       the scope whose stores are written
     * @param auditSink   where the record of a JSONL tail repair is handed over
     * @param clock       the clock of the transaction id and the journal
     * @return an open transaction without targets
     * @throws InternalFaultException if the transaction does not hold the key of the scope
     */
    public static ScopeTransaction open(LockTransaction transaction, JournalScope scope, AuditSink auditSink,
            Clock clock) {
        return open(transaction, scope, auditSink, clock, StepHook.NONE);
    }

    /**
     * Opens a transaction whose commit calls a hook between its steps, so a test can stop a write at a boundary as a
     * killed process stops it. Production opens the transaction without a hook.
     *
     * @param hook called between the steps of the commit and between the targets of one step
     * @see #open(LockTransaction, JournalScope, AuditSink, Clock)
     */
    public static ScopeTransaction open(LockTransaction transaction, JournalScope scope, AuditSink auditSink,
            Clock clock, StepHook hook) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(auditSink, "auditSink");
        Objects.requireNonNull(clock, "clock");
        Objects.requireNonNull(hook, "hook");
        StoreLockGuard.requireHeld(transaction, scope.journalFile(), scope.lockKey());
        return new ScopeTransaction(transaction, scope, auditSink, clock, hook);
    }

    /**
     * Replaces a store of the scope by new content.
     *
     * @param relativePath the store, relative to the path base of the scope
     * @param content      the new content of the store
     * @throws IllegalArgumentException if the store does not lie in a directory the scope owns, is reached through a
     *                                  symbolic link below the path base, is the journal or the sidecar of the
     *                                  scope, or is a target of this transaction already
     * @throws IllegalStateException    if the transaction was committed
     */
    public void replace(String relativePath, byte[] content) {
        add(relativePath, Mode.REPLACE, Objects.requireNonNull(content, "content").clone(), false);
    }

    /**
     * Creates a store of the scope that must not exist when the transaction commits. The target is a replace in the
     * journal; {@link #commit()} refuses the whole transaction, before anything is staged, when the store exists then.
     * The check belongs to the commit and not to this method: a store that is absent while the targets are collected
     * can have been written by another transaction of the same lock transaction before this one commits.
     *
     * @param relativePath the store, relative to the path base of the scope
     * @param content      the content of the new store
     * @throws IllegalArgumentException for a store as {@link #replace(String, byte[])} refuses it
     * @throws IllegalStateException    if the transaction was committed
     */
    public void create(String relativePath, byte[] content) {
        add(relativePath, Mode.REPLACE, Objects.requireNonNull(content, "content").clone(), true);
    }

    /**
     * Appends a block of records to a JSONL store of the scope.
     *
     * @param relativePath the store, relative to the path base of the scope
     * @param records      the records, UTF-8 encoded, each ending with a newline
     * @throws IllegalArgumentException if the block is empty or does not end with a newline, or for a store as
     *                                  {@link #replace(String, byte[])} refuses it
     * @throws IllegalStateException    if the transaction was committed
     */
    public void append(String relativePath, byte[] records) {
        JsonlStoreFile.requireBlock(scope.pathBase().resolve(relativePath), records);
        add(relativePath, Mode.APPEND, records.clone(), false);
    }

    /**
     * Removes a store of the scope. Nothing is staged for it; the apply step removes the store, if it exists, and the
     * digests step drops its entry from the sidecar. Deleting a store that does not exist is no error: the target is
     * applied when the store is absent.
     *
     * @param relativePath the store, relative to the path base of the scope
     * @throws IllegalArgumentException for a store as {@link #replace(String, byte[])} refuses it
     * @throws IllegalStateException    if the transaction was committed
     */
    public void delete(String relativePath) {
        add(relativePath, Mode.DELETE, new byte[0], false);
    }

    /**
     * Writes every target in the five steps of the journal. A commit is tried once: a transaction whose commit
     * failed leaves its journal and its staged files to the recovery of the scope, and is not committed again.
     * <p>
     * The records the transaction owes are handed to the audit sink after the digests and before the close. If the
     * sink refuses one, the commit still completes its data, but the journal stays as the intent of the records, and
     * the next recovery of the scope hands them over again.
     * <p>
     * A store collected by {@link #create(String, byte[])} is checked here, under the scope lock and before anything
     * is staged: if it exists, the commit is refused, nothing is written, and the transaction stays uncommitted.
     *
     * @throws InternalFaultException if the transaction no longer holds the key of the scope; nothing was written then
     * @throws IllegalStateException  if the transaction has no target or was committed, if the scope has a journal
     *                                that its recovery has not closed yet, or if a store collected by
     *                                {@link #create(String, byte[])} exists; nothing was written then
     * @throws UncheckedIOException   if a file cannot be written; what was written stays for the recovery
     */
    public void commit() {
        requireOpen();
        if (targets.isEmpty()) {
            throw new IllegalStateException("A transaction of the scope " + scope.pathBase() + " has no target");
        }
        StoreLockGuard.requireHeld(transaction, scope.journalFile(), scope.lockKey());
        if (Files.exists(scope.journalFile(), LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalStateException("The scope %s has a journal to recover before a new transaction"
                    .formatted(scope.pathBase()));
        }
        for (var target : targets.values()) {
            if (target.mustBeAbsent() && Files.exists(scope.resolve(target.path()), LinkOption.NOFOLLOW_LINKS)) {
                throw new IllegalStateException("Store '%s' of the scope %s exists and cannot be created"
                        .formatted(target.path(), scope.pathBase()));
            }
        }
        committed = true;
        try {
            var journal = stage();
            new AtomicStoreFile(scope.journalFile(), scope.lockKey()).write(transaction, journal.write(),
                    transactionId);
            hook.after(Step.JOURNAL, 0);
            apply(journal);
            writeDigests(scope, transaction, journal);
            hook.after(Step.DIGESTS, 0);
            if (OwedAuditEvents.deliver(journal.owedEvents(), auditSink, scope.journalFile()).isEmpty()) {
                close(scope);
            }
            runAfterCommitActions();
        } catch (IOException e) {
            throw new UncheckedIOException("Transaction %s of the scope %s cannot be written"
                    .formatted(transactionId, scope.pathBase()), e);
        }
    }

    private void runAfterCommitActions() {
        for (var action : afterCommitActions) {
            try {
                action.run();
            } catch (UncheckedIOException e) {
                LOGGER.warn(e, WARN.AFTER_COMMIT_ACTION_FAILED, transactionId.value(), e.getMessage());
            }
        }
    }

    private void add(String relativePath, Mode mode, byte[] content, boolean mustBeAbsent) {
        requireOpen();
        var store = scope.resolveWithoutLinks(relativePath);
        if (store.equals(scope.journalFile()) || store.equals(scope.sidecarFile())) {
            throw new IllegalArgumentException("The journal and the sidecar are not stores of a transaction: "
                    + relativePath);
        }
        if (scope.ownedDirectories().stream().noneMatch(store::startsWith)) {
            throw new IllegalArgumentException("Store '%s' does not lie in a directory the scope owns: %s"
                    .formatted(relativePath, scope.ownedDirectories()));
        }
        var target = PendingTarget.builder().path(storePath(scope, store)).mode(mode).content(content)
                .mustBeAbsent(mustBeAbsent).build();
        if (targets.putIfAbsent(store, target) != null) {
            throw new IllegalArgumentException("Store '%s' is a target of the transaction already"
                    .formatted(relativePath));
        }
    }

    /**
     * @param scope the scope the store belongs to
     * @param store a store of the scope, absolute and normalized
     * @return the store path relative to the path base, normalized, with {@code /} as separator
     */
    static String storePath(JournalScope scope, Path store) {
        var relative = scope.pathBase().relativize(store);
        return StreamSupport.stream(relative.spliterator(), false).map(Path::toString)
                .collect(Collectors.joining("/"));
    }

    private TransactionJournal stage() throws IOException {
        var staged = new ArrayList<Target>();
        var index = 0;
        for (var target : targets.values()) {
            staged.add(stageTarget(target));
            hook.after(Step.STAGE, index++);
        }
        return TransactionJournal.builder().transactionId(transactionId).scopeType(scope.type())
                .scopeId(scope.scopeId()).createdAt(clock.instant()).targets(staged).owedEvents(owedEvents).build();
    }

    private Target stageTarget(PendingTarget target) throws IOException {
        if (target.mode() == Mode.DELETE) {
            return Target.delete(target.path());
        }
        var store = scope.resolve(target.path());
        var stagedPath = transactionId.stagedName(target.path(), target.mode());
        if (target.mode() == Mode.REPLACE) {
            SyncedFiles.writeNew(scope.resolve(stagedPath), target.content());
            return Target.builder().path(target.path()).mode(Mode.REPLACE).stagedPath(stagedPath)
                    .sizeBefore(null).newDigest(StoreDigest.of(target.content())).build();
        }
        new JsonlStoreFile(store, scope.lockKey()).repairTail(transaction, auditSink);
        var after = StoreDigest.builder();
        var sizeBefore = 0L;
        if (Files.exists(store, LinkOption.NOFOLLOW_LINKS)) {
            sizeBefore = Files.size(store);
            after.update(store, sizeBefore);
        }
        SyncedFiles.writeNew(scope.resolve(stagedPath), target.content());
        return Target.builder().path(target.path()).mode(Mode.APPEND).stagedPath(stagedPath)
                .sizeBefore(sizeBefore).newDigest(after.update(target.content()).build()).build();
    }

    private void apply(TransactionJournal journal) throws IOException {
        var directories = new LinkedHashSet<Path>();
        var index = 0;
        for (var target : journal.targets()) {
            var store = scope.resolve(target.path());
            switch (target.mode()) {
                case REPLACE -> Files.move(scope.resolve(target.stagedPath()), store, StandardCopyOption.ATOMIC_MOVE);
                case APPEND -> {
                    var staged = scope.resolve(target.stagedPath());
                    SyncedFiles.append(store, Files.readAllBytes(staged));
                    Files.delete(staged);
                }
                case DELETE -> Files.deleteIfExists(store);
            }
            var parent = store.getParent();
            if (Files.isDirectory(parent)) {
                directories.add(parent);
            }
            hook.after(Step.APPLY, index++);
        }
        for (var directory : directories) {
            SyncedFiles.forceDirectory(directory);
        }
    }

    /**
     * Writes the sidecar of the scope with the digests the journal records for its targets and without the entries of
     * its deleted stores; the digests of the other stores stay as they are.
     */
    static void writeDigests(JournalScope scope, LockTransaction transaction, TransactionJournal journal) {
        var sidecar = DigestSidecar.load(scope.sidecarFile());
        for (var target : journal.targets()) {
            sidecar = target.mode() == Mode.DELETE ? sidecar.without(target.path())
                    : sidecar.with(target.path(), target.newDigest());
        }
        new AtomicStoreFile(scope.sidecarFile(), scope.lockKey()).write(transaction, sidecar.write(),
                journal.transactionId());
    }

    /** Deletes the journal and forces its directory to disk; the transaction is complete then. */
    static void close(JournalScope scope) throws IOException {
        Files.delete(scope.journalFile());
        SyncedFiles.forceDirectory(scope.journalFile().getParent());
    }

    /** Refuses the call when the transaction was committed. */
    void requireOpen() {
        if (committed) {
            throw new IllegalStateException("The transaction of the scope %s was committed"
                    .formatted(scope.pathBase()));
        }
    }
}
