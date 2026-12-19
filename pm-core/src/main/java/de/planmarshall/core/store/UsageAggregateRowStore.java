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
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.spi.UsageRow;
import de.planmarshall.core.spi.UsageRows;
import de.planmarshall.core.store.JsonlStoreFile.Accepted;
import de.planmarshall.core.store.JsonlStoreFile.Refused;

/**
 * The machine's usage aggregate {@code <PM_MCP_BASE>/state/usage-aggregate.jsonl} (Store Schemas § Machine Stores, Usage
 * aggregate): one append-only journal of the machine scope under its own leaf lock ({@link LockKey#usageAggregate(Path)}),
 * in which the cleanup keeps what a deleted plan or a deleted archived epic used, per UTC day, project, model and role,
 * so the models' windows keep counting the deleted work.
 * <p>
 * The store implements the read port {@link UsageRows} of {@code core.spi}: {@link #rows()} answers every stored row as
 * the port's {@link UsageRow}, and the reader folds the rows of one key by summation. {@link #append} appends rows in the
 * caller's transaction, which holds the journal's leaf key, so the rows are written before the deletion they belong to.
 * A line the codec cannot read is a refusal naming the file; an unreadable store is never an empty one.
 *
 * @since 0.1
 */
public final class UsageAggregateRowStore implements UsageRows {

    /** The store path relative to the base directory of the runtime. */
    public static final String RELATIVE_PATH = "state/usage-aggregate.jsonl";

    private final JsonlStoreFile store;
    private final Clock clock;

    /**
     * @param base the base directory of the runtime
     */
    public UsageAggregateRowStore(Path base) {
        this(base, Clock.systemUTC());
    }

    /**
     * @param base  the base directory of the runtime
     * @param clock the clock of the store's rows where its caller reads no instant
     */
    public UsageAggregateRowStore(Path base, Clock clock) {
        Objects.requireNonNull(base, "base");
        var key = LockKey.usageAggregate(base);
        this.store = new JsonlStoreFile(key.lockFile(), key);
        this.clock = Objects.requireNonNull(clock, "clock");
        try {
            Files.createDirectories(store.store().getParent());
        } catch (IOException e) {
            throw new UncheckedIOException("The usage aggregate's directory cannot be created: " + store.store(), e);
        }
    }

    /** @return the journal file {@code state/usage-aggregate.jsonl}, absolute and normalized */
    public Path file() {
        return store.store();
    }

    /** @return the key of the leaf lock that guards the journal */
    public LockKey lockKey() {
        return store.lockKey();
    }

    /** @return the clock of the store's own instants */
    public Clock clock() {
        return clock;
    }

    /**
     * @return every stored row, in the order of the journal
     * @throws StoreRefusal         if a line of the journal cannot be read
     * @throws UncheckedIOException if the journal exists and cannot be read
     */
    public List<UsageAggregateRow> storedRows() {
        var content = store.snapshot();
        var rows = new ArrayList<UsageAggregateRow>();
        for (var entry : content.decode(UsageAggregateRow.FORMAT_VERSION,
                line -> UsageAggregateRowCodec.read(store.store(), line))) {
            if (entry instanceof Refused<UsageAggregateRow> refused) {
                throw refused.refusal();
            }
            rows.add(((Accepted<UsageAggregateRow>) entry).value());
        }
        return List.copyOf(rows);
    }

    @Override
    public List<UsageRow> rows() {
        return storedRows().stream().map(UsageAggregateRow::toUsageRow).toList();
    }

    /**
     * Appends one row in the caller's transaction, which holds the journal's leaf key.
     *
     * @param transaction a transaction that holds the lock of the journal
     * @param auditSink   where the record of a tail repair is handed over
     * @param row         the row
     * @throws de.planmarshall.core.service.InternalFaultException if the transaction does not hold the leaf key
     */
    public void append(LockTransaction transaction, AuditSink auditSink, UsageAggregateRow row) {
        append(transaction, auditSink, List.of(row));
    }

    /**
     * Appends rows in the caller's transaction, which holds the journal's leaf key.
     *
     * @param transaction a transaction that holds the lock of the journal
     * @param auditSink   where the record of a tail repair is handed over
     * @param rows        the rows, at least one
     * @throws de.planmarshall.core.service.InternalFaultException if the transaction does not hold the leaf key
     * @throws IllegalArgumentException if the row list is empty
     */
    public void append(LockTransaction transaction, AuditSink auditSink, List<UsageAggregateRow> rows) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(auditSink, "auditSink");
        var copy = List.copyOf(Objects.requireNonNull(rows, "rows"));
        if (copy.isEmpty()) {
            throw new IllegalArgumentException("A block of usage aggregate rows is not empty");
        }
        var block = new ByteArrayOutputStream();
        for (var row : copy) {
            block.writeBytes(UsageAggregateRowCodec.write(row));
            block.write('\n');
        }
        store.append(transaction, block.toByteArray(), auditSink);
    }

    /**
     * Appends only the rows whose day, project, model, role and plan or epic id the journal does not hold yet, so a
     * retry after a stopped batch append completes the remaining rows without duplicating the stored prefix.
     *
     * @param transaction a transaction that holds the lock of the journal
     * @param auditSink   where the record of a tail repair is handed over
     * @param rows        the rows that should be stored, at least one
     * @throws IllegalArgumentException if the row list is empty
     */
    public void appendMissing(LockTransaction transaction, AuditSink auditSink, List<UsageAggregateRow> rows) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(auditSink, "auditSink");
        var copy = List.copyOf(Objects.requireNonNull(rows, "rows"));
        if (copy.isEmpty()) {
            throw new IllegalArgumentException("A block of usage aggregate rows is not empty");
        }
        var existing = storedRows();
        var missing = copy.stream().filter(row -> existing.stream().noneMatch(had -> sameKey(had, row))).toList();
        if (!missing.isEmpty()) {
            append(transaction, auditSink, missing);
        }
    }

    private static boolean sameKey(UsageAggregateRow left, UsageAggregateRow right) {
        return left.day().equals(right.day()) && left.projectId().equals(right.projectId())
                && left.model().equals(right.model()) && left.role().equals(right.role())
                && Objects.equals(left.planId(), right.planId()) && Objects.equals(left.epicId(), right.epicId());
    }
}
