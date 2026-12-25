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
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.JsonlStoreFile.Accepted;
import de.planmarshall.core.store.JsonlStoreFile.Entry;
import de.planmarshall.core.store.JsonlStoreFile.Refused;

/**
 * One access grant store {@code grants.jsonl} (PM-SEC-2, PM-SEC-6, PM-IMPL-2, PM-IMPL-7): one {@link GrantRecord} per
 * operator act, appended and never changed (Store Schemas § Access Grant Record).
 * <p>
 * There are three stores, and the store a line lies in decides for whom it holds:
 * <ul>
 * <li>{@code plans/<plan_id>/grants.jsonl} of a plan ({@link #ofPlan}): the grants of that plan, until it ends;</li>
 * <li>{@code pending/<entry_id>/grants.jsonl} of a pending entry ({@link #ofEntry}): the grants given once, for that
 * start;</li>
 * <li>{@code workspace/grants.jsonl} of the workspace ({@link #ofWorkspace}): the grants given for the project, which
 * every later start under the same enrolment reads ({@link Lines#grantedUnder(ProjectStore)}).</li>
 * </ul>
 * An append is never committed on its own: it adds one line as an append target to the {@link ScopeTransaction} of the
 * caller, which holds the lock of the scope, so the line is journaled, a torn tail is repaired first, and the digest
 * sidecar of the scope covers the store. No method of this type rewrites or removes a line, and there is no revoking
 * record. That the operator's act ({@link GrantAct}) is the only writer is the rule of the caller that executes it.
 * <p>
 * At {@code start.create-scope} the lines of the entry's store move into the plan's ({@link #moveEntryGrants}) as the
 * record of the start. They grant the plan nothing: the grant ended with its start. The schema of a line is closed, so
 * a moved line carries no mark; it is told from a grant of the plan by its instant, which lies before the plan was
 * created. {@link Lines#grantedSince(Instant)} is that rule, and {@link GrantAct} stamps a plan's own grant after the
 * plan's creation.
 * <p>
 * A read without the lock ({@link #read()}) reports the store as it is at that moment: an append in progress shows as
 * a torn tail and never as a line, and a refused line is reported with its line number while the lines around it stay
 * readable. {@link #readVerified()} is the read of a decision: it gives the lines only of a store whose bytes are the
 * ones the digest sidecar of the scope records, so a line written outside a transaction grants nothing.
 *
 * @since 0.1
 */
public final class GrantLog {

    /** The file name of an access grant store. */
    public static final String FILE_NAME = "grants.jsonl";

    private static final String WORKSPACE_DIRECTORY = "workspace";

    private static final String WORKSPACE_PARAMETER = "workspace transaction";

    private final JournalScope scope;
    private final String storePath;

    /**
     * What a read of the store found: one entry per complete line, each a record or a refused line, and a torn tail
     * apart from them.
     *
     * @param store          the store that was read
     * @param entries        one entry per complete line, in the order of the store
     * @param tornTailOffset the byte offset where a last line without a newline begins; {@code null} if there is
     *                       none
     * @since 0.1
     */
    public record Lines(Path store, List<Entry<GrantRecord>> entries, @Nullable Long tornTailOffset) {

        /** @throws NullPointerException if the store or the entries are {@code null} */
        public Lines {
            Objects.requireNonNull(store, "store");
            entries = List.copyOf(entries);
        }

        /** @return the records that were read, in the order of the store, without the refused lines */
        public List<GrantRecord> records() {
            return entries.stream().filter(entry -> entry instanceof Accepted<GrantRecord>)
                    .map(entry -> ((Accepted<GrantRecord>) entry).value()).toList();
        }

        /** @return the refused lines with their line numbers and refusals, in the order of the store */
        public List<Refused<GrantRecord>> refused() {
            return entries.stream().filter(entry -> entry instanceof Refused<GrantRecord>)
                    .map(entry -> (Refused<GrantRecord>) entry).toList();
        }

        /**
         * The grants of a plan among the lines of its store: the lines given after the plan was created. A line at or
         * before that instant is the record of the start that created the plan and grants it nothing.
         *
         * @param createdAt the instant the plan was created
         * @return the records given after it, in the order of the store
         */
        public List<GrantRecord> grantedSince(Instant createdAt) {
            Objects.requireNonNull(createdAt, "createdAt");
            return records().stream().filter(grant -> grant.at().isAfter(createdAt)).toList();
        }

        /**
         * The grants of the project among the lines of its store: the lines given after the enrolment in force began.
         * An earlier line belongs to an enrolment that ended and grants nothing, and no line counts while the project
         * is unenrolled or its store cannot tell ({@link ProjectStore#enrolmentInForce()}). The enrolment is read
         * after the lines, so a line of an enrolment that ends in between does not count.
         *
         * @param project the store of the project the lines were read from
         * @return the records in force, in the order of the store
         * @throws UncheckedIOException if the identity record of the store exists and cannot be read
         */
        public List<GrantRecord> grantedUnder(ProjectStore project) {
            return project.enrolmentInForce().map(this::grantedSince).orElseGet(List::of);
        }
    }

    private GrantLog(JournalScope scope, String storePath) {
        this.scope = scope;
        this.storePath = storePath;
    }

    /**
     * @param plan the scope of a plan
     * @return the grant store of the plan, {@code plans/<plan_id>/grants.jsonl}
     * @throws IllegalArgumentException if the scope is no plan scope
     */
    public static GrantLog ofPlan(JournalScope plan) {
        requireType(plan, JournalScopeType.PLAN, "of a plan");
        return new GrantLog(plan, FILE_NAME);
    }

    /**
     * @param workspace the workspace scope of the project, whose stores include the pending entries
     * @param entryId   the pending entry
     * @return the grant store of the entry, {@code pending/<entry_id>/grants.jsonl}
     * @throws IllegalArgumentException if the scope is no workspace scope
     */
    public static GrantLog ofEntry(JournalScope workspace, EntryId entryId) {
        requireType(workspace, JournalScopeType.WORKSPACE, "of an entry");
        return new GrantLog(workspace, PendingEntryStore.entryPath(Objects.requireNonNull(entryId, "entryId"),
                FILE_NAME));
    }

    /**
     * @param workspace the workspace scope of the project
     * @return the grant store of the project, {@code workspace/grants.jsonl}
     * @throws IllegalArgumentException if the scope is no workspace scope
     */
    public static GrantLog ofWorkspace(JournalScope workspace) {
        requireType(workspace, JournalScopeType.WORKSPACE, "of the project");
        return new GrantLog(workspace, WORKSPACE_DIRECTORY + "/" + FILE_NAME);
    }

    private static void requireType(JournalScope scope, JournalScopeType type, String store) {
        if (Objects.requireNonNull(scope, "scope").type() != type) {
            throw new IllegalArgumentException("The grant store %s belongs to a %s scope, not to a %s".formatted(store,
                    type.wireName(), scope.type().wireName()));
        }
    }

    /** @return the scope whose transaction writes the store */
    public JournalScope scope() {
        return scope;
    }

    /** @return the store file, absolute and normalized */
    public Path store() {
        return scope.resolve(storePath);
    }

    /** @return the path of the store relative to the path base of its scope, as its journal and sidecar name it */
    public String storePath() {
        return storePath;
    }

    /**
     * Reads the store without a lock. A torn tail is reported, never read as a line, and a refused line keeps its line
     * number; nothing is repaired.
     *
     * @return what the store holds; no entry if it does not exist
     * @throws UncheckedIOException if the store exists and cannot be read
     */
    public Lines read() {
        var file = store();
        return lines(file, new JsonlStoreFile(file, scope.lockKey()).snapshot());
    }

    /**
     * Reads the store without a lock, for a decision: the lines count only if the bytes of the store are the ones the
     * digest sidecar of the scope records. A store that differs from its sidecar, one the sidecar does not know, and
     * one read while a journal of the scope is open give no line, so a line no transaction wrote grants nothing and a
     * write in progress is not decided on. A store that does not exist and that the sidecar does not record is the
     * verified empty store.
     *
     * @return the lines of the verified store; no entry where it is absent or not verified
     * @throws JournalScope.SymbolicLinkRefusal if the store is reached through a symbolic link below the path base
     * @throws StoreRefusal                     if the sidecar is unreadable or of another format version
     * @throws UncheckedIOException             if the store or the sidecar exists and cannot be read
     */
    public Lines readVerified() {
        return readIfVerified().orElseGet(() -> new Lines(store(), List.of(), null));
    }

    /**
     * Reads the store as {@link #readVerified()} does and says whether it could be decided on.
     *
     * @return the lines of the verified store, none for a store that is absent and unrecorded; empty if the store
     *         differs from the sidecar, is unknown to it, or is read while a journal of the scope is open
     * @throws JournalScope.SymbolicLinkRefusal if the store is reached through a symbolic link below the path base
     * @throws StoreRefusal                     if the sidecar is unreadable or of another format version
     * @throws UncheckedIOException             if the store or the sidecar exists and cannot be read
     */
    public Optional<Lines> readIfVerified() {
        var snapshot = ScopeIntegrity.snapshot(scope, storePath);
        var file = store();
        var content = snapshot.content().orElse(null);
        return switch (snapshot.integrity()) {
            case DIGEST_UNVERIFIED -> Optional.empty();
            case UNCHECKED -> content == null ? Optional.of(new Lines(file, List.of(), null)) : Optional.empty();
            case VERIFIED -> content == null ? Optional.empty()
                    : Optional.of(lines(file, new JsonlStoreFile(file, scope.lockKey()).parse(content)));
        };
    }

    /**
     * @param workspace the workspace scope of the project
     * @param entryId   the pending entry of a start
     * @return the latest instant a grant of the entry was given at; empty if the entry has no readable grant line
     * @throws UncheckedIOException if the entry's store exists and cannot be read
     */
    public static Optional<Instant> latestOfEntry(JournalScope workspace, EntryId entryId) {
        return ofEntry(workspace, entryId).read().records().stream().map(GrantRecord::at)
                .max(Comparator.naturalOrder());
    }

    private static Lines lines(Path file, JsonlStoreFile.Content content) {
        return new Lines(file, content.decode(GrantRecord.FORMAT_VERSION, line -> GrantCodec.read(file, line)),
                content.tornTailOffset());
    }

    /**
     * Adds one line as an append target to a transaction of the scope; it is written when the caller commits the
     * transaction.
     *
     * @param transaction an open transaction of this store's scope, opened by the caller's lock transaction
     * @param grant       the line
     * @throws IllegalArgumentException if the transaction belongs to another scope, or the store is a target of the
     *                                  transaction already
     * @throws IllegalStateException    if the transaction was committed
     */
    public void append(ScopeTransaction transaction, GrantRecord grant) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(grant, "grant");
        WaiverLog.requireOwnScope(transaction, scope, "grant store");
        transaction.append(storePath, WaiverLog.line(GrantCodec.write(grant)));
    }

    /**
     * The grants that apply to a start, before a plan exists: the lines given once for the entry and the lines given
     * for the project under its enrolment in force ({@link Lines#grantedUnder(ProjectStore)}). Only verified stores
     * count ({@link #readVerified()}).
     *
     * @param project the store of the project
     * @param entryId the pending entry of the start
     * @return the entry's records, then the project's
     */
    public static List<GrantRecord> forStart(ProjectStore project, EntryId entryId) {
        var workspace = JournalScope.workspace(project.base(), project.projectId());
        return Stream.concat(ofEntry(workspace, entryId).readVerified().records().stream(),
                ofWorkspace(workspace).readVerified().grantedUnder(project).stream()).toList();
    }

    /**
     * Moves the grant store of a pending entry into the plan or epic scope the entry creates, as the record of the
     * start. The complete lines of {@code pending/<entry_id>/grants.jsonl} are added unchanged as the new
     * {@code grants.jsonl} of the new scope to its transaction, which creates the store and is refused at its commit
     * if the scope has one already, and the removal of the entry's store is added to the transaction of the workspace;
     * a torn tail is not moved. The moved lines grant the new scope nothing ({@link Lines#grantedSince(Instant)}).
     * <p>
     * A scope's transaction writes only the stores of its scope, so the move is two targets of two transactions, both
     * held by the caller that creates the scope, as {@link QuestionLog#moveEntryQuestions} is. The caller commits the
     * transaction of the new scope first: a stop before the second commit leaves the entry's store in place, and a
     * repeated move is refused by the creation instead of appending the lines twice.
     *
     * @param workspace an open transaction of the workspace scope
     * @param entryId   the pending entry
     * @param target    an open transaction of the plan or epic scope the entry creates
     * @return the number of lines moved; 0 if the entry has no store or no complete line
     * @throws IllegalArgumentException if the workspace transaction is not of a workspace, the target is neither a
     *                                  plan nor an epic, or a store is a target of its transaction already
     * @throws IllegalStateException    if a transaction was committed
     * @throws UncheckedIOException     if the entry's store exists and cannot be read
     */
    public static int moveEntryGrants(ScopeTransaction workspace, EntryId entryId, ScopeTransaction target) {
        Objects.requireNonNull(workspace, WORKSPACE_PARAMETER);
        Objects.requireNonNull(target, "target");
        var entry = ofEntry(workspace.scope(), entryId);
        var type = target.scope().type();
        if (type != JournalScopeType.PLAN && type != JournalScopeType.EPIC) {
            throw new IllegalArgumentException("An entry creates a plan or an epic, not a " + type.wireName());
        }
        var file = entry.store();
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            return 0;
        }
        var content = new JsonlStoreFile(file, workspace.scope().lockKey()).snapshot();
        var block = new ByteArrayOutputStream();
        content.lines().forEach(line -> block.writeBytes(WaiverLog.line(line.content())));
        if (!content.lines().isEmpty()) {
            target.create(FILE_NAME, block.toByteArray());
        }
        workspace.delete(entry.storePath());
        return content.lines().size();
    }
}
