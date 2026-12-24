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
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import de.planmarshall.core.service.LockTransaction;

/**
 * The writer and reader of a {@code change-ledger.jsonl} (Store Schemas § Change Ledger Record): the append-only ledger
 * of a plan, an epic or the workspace, one {@link ChangeLedgerRecord} per line.
 * <p>
 * A row is never rewritten. An append is never committed on its own: it adds the line as one append target to the
 * {@link ScopeTransaction} of the caller, which holds the lock of the scope, so the line is journaled, a torn tail is
 * repaired first, and the digest sidecar of the scope covers the ledger. The ledger carries the {@code worktree_sha}
 * every freshness gate is keyed by, and it preserves the order in which the runtime observed the rows.
 *
 * @since 0.1
 */
public final class ChangeLedger {

    /** The file name of the change ledger of a plan or an epic scope. */
    public static final String FILE_NAME = "change-ledger.jsonl";

    private static final String WORKSPACE_DIRECTORY = "workspace";

    private final JournalScope scope;
    private final String storePath;

    /**
     * @param scope the plan, epic, workspace or machine scope whose ledger this is
     * @throws IllegalArgumentException if the scope is the lesson store, which has no change ledger
     */
    public ChangeLedger(JournalScope scope) {
        this.scope = Objects.requireNonNull(scope, "scope");
        this.storePath = switch (scope.type()) {
            case PLAN, EPIC -> FILE_NAME;
            case WORKSPACE -> Path.of(WORKSPACE_DIRECTORY, FILE_NAME).toString();
            case MACHINE -> FILE_NAME;
            case LESSONS -> throw new IllegalArgumentException("The lesson store has no change ledger");
        };
    }

    /**
     * Adds one record as an append target to a transaction of the scope; it is written when the caller commits the
     * transaction.
     *
     * @param transaction an open transaction of this ledger's scope, opened by the caller's lock transaction
     * @param row         the record
     * @throws IllegalArgumentException if the transaction belongs to another scope, or the ledger is a target of the
     *                                  transaction already
     * @throws IllegalStateException    if the transaction was committed
     */
    public void append(ScopeTransaction transaction, ChangeLedgerRecord row) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(row, "row");
        WaiverLog.requireOwnScope(transaction, scope, "change ledger");
        transaction.append(storePath, WaiverLog.line(ChangeLedgerCodec.write(row)));
    }

    /**
     * Adds several records as one append target to a transaction of the scope, in their order; they are written
     * together when the caller commits the transaction. A transaction takes the ledger as a target once, so the rows
     * one transition owes, as the {@code change} row and the {@code commit} row of a commit, are appended here in one
     * call.
     *
     * @param transaction an open transaction of this ledger's scope, opened by the caller's lock transaction
     * @param rows        the records, at least one
     * @throws IllegalArgumentException if no record is given, the transaction belongs to another scope, or the ledger
     *                                  is a target of the transaction already
     * @throws IllegalStateException    if the transaction was committed
     */
    public void appendAll(ScopeTransaction transaction, List<ChangeLedgerRecord> rows) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(rows, "rows");
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("An append to the change ledger carries at least one row");
        }
        WaiverLog.requireOwnScope(transaction, scope, "change ledger");
        var block = new ByteArrayOutputStream();
        rows.forEach(row -> block.writeBytes(WaiverLog.line(ChangeLedgerCodec.write(row))));
        transaction.append(storePath, block.toByteArray());
    }

    /**
     * Reads the ledger without a lock. A line that is unreadable or of another format version stays in the ledger and
     * is reported with its line number, while the other records stay readable.
     *
     * @return one entry per complete line, in the order of the ledger
     * @throws UncheckedIOException if the ledger exists and cannot be read
     */
    public List<JsonlStoreFile.Entry<ChangeLedgerRecord>> read() {
        var file = store();
        return new JsonlStoreFile(file, scope.lockKey()).snapshot().decode(ChangeLedgerRecord.FORMAT_VERSION,
                line -> ChangeLedgerCodec.read(file, line));
    }

    /**
     * Reads the ledger while the transaction holds the lock of the ledger's scope. A line that is unreadable or of
     * another format version stays in the ledger and is reported with its line number. A decision that depends on the
     * rows — stamping a row only when an equivalent one is absent — reads them through this method inside the same
     * lock transaction that appends its result, so two concurrent settlements see one another's rows.
     *
     * @param transaction a transaction that holds the lock of the ledger's scope
     * @return one entry per complete line, in the order of the ledger
     * @throws NullPointerException if the transaction is {@code null}
     * @throws de.planmarshall.core.service.InternalFaultException if the transaction does not hold the scope lock
     * @throws UncheckedIOException if the ledger exists and cannot be read
     */
    public List<JsonlStoreFile.Entry<ChangeLedgerRecord>> read(LockTransaction transaction) {
        Objects.requireNonNull(transaction, "transaction");
        var file = store();
        return new JsonlStoreFile(file, scope.lockKey()).read(transaction).decode(ChangeLedgerRecord.FORMAT_VERSION,
                line -> ChangeLedgerCodec.read(file, line));
    }

    /**
     * Reads the Task Diff Records of the ledger while the transaction holds the lock of the ledger's scope: the rows
     * {@link ChangeAttribution#derive} and the unplanned-change provenance are computed from.
     *
     * @param transaction a transaction that holds the lock of the ledger's scope
     * @return the readable {@code task_diff} rows, in the order of the ledger; an unreadable line is left out, so the
     *         task it would attribute counts as not measured
     * @throws NullPointerException if the transaction is {@code null}
     * @throws de.planmarshall.core.service.InternalFaultException if the transaction does not hold the scope lock
     * @throws UncheckedIOException if the ledger exists and cannot be read
     */
    public List<ChangeLedgerRecord> taskDiffs(LockTransaction transaction) {
        return read(transaction).stream()
                .flatMap(entry -> entry instanceof JsonlStoreFile.Accepted<ChangeLedgerRecord> accepted
                        ? Stream.of(accepted.value())
                        : Stream.<ChangeLedgerRecord>empty())
                .filter(row -> row.kind() == ChangeLedgerRecord.Kind.TASK_DIFF)
                .toList();
    }

    /** @return the ledger file, absolute and normalized */
    public Path store() {
        return scope.resolve(storePath);
    }

    /** @return the path of the ledger relative to the path base of its scope, as its journal and sidecar name it */
    public String storePath() {
        return storePath;
    }
}
