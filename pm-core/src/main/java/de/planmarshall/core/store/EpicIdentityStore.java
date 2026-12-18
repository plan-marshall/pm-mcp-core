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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;

/**
 * The writer and reader of an epic's machine-side identity record {@code epics/<epic_id>/identity.json} in the
 * per-project machine store (Store Schemas § Epic &amp; Change Ledger Records, Epic Identity).
 * <p>
 * The store takes the epic's machine scope ({@link JournalScope#epic}) and writes through {@link ScopeTransaction}, so
 * the epic scope's journal and digest sidecar cover it and an absent file reads as empty. A read takes no lock: an
 * absent file is an empty result, an unreadable one a {@link StoreRefusal}.
 *
 * @since 0.1
 */
public final class EpicIdentityStore {

    /** The name of the identity document below the epic's machine directory. */
    public static final String FILE_NAME = "identity.json";

    private final JournalScope scope;
    private final LockManager lockManager;
    private final AuditSink auditSink;
    private final Clock clock;

    /**
     * @param epicScope   the epic's machine scope, {@link JournalScope#epic}
     * @param lockManager the lock manager of the runtime
     * @param auditSink   where the audit records of the scope transaction are handed over
     * @param clock       the clock of the scope transaction
     * @throws IllegalArgumentException if the scope is not an epic scope
     */
    public EpicIdentityStore(JournalScope epicScope, LockManager lockManager, AuditSink auditSink, Clock clock) {
        this.scope = Objects.requireNonNull(epicScope, "epicScope");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.clock = Objects.requireNonNull(clock, "clock");
        if (epicScope.type() != JournalScopeType.EPIC) {
            throw new IllegalArgumentException(
                    "The epic identity is guarded by an epic scope: " + epicScope.pathBase());
        }
    }

    /** @return the identity document, absolute and normalized */
    public Path store() {
        return scope.pathBase().resolve(FILE_NAME).toAbsolutePath().normalize();
    }

    /**
     * Reads the identity record without a lock.
     *
     * @return the identity record; empty if the document does not exist
     * @throws StoreRefusal         if the document exists but does not have the one shape of an epic identity record
     * @throws UncheckedIOException if the document exists and cannot be read
     */
    public Optional<EpicIdentity> read() {
        return StoreSnapshot.read(store()).content()
                .map(document -> EpicIdentityCodec.read(store(), document));
    }

    /**
     * Runs an action while the epic's lock is held, so a read of another store of the same epic and a write of this
     * store form one serialised step; the store's own {@link #write(EpicIdentity)} re-enters the same lock. The
     * action must not block.
     *
     * @param action the action to run under the epic lock
     * @param <T>    the result type of the action
     * @return the action's result
     * @throws NullPointerException if the action is {@code null}
     */
    public <T> T underLock(Supplier<T> action) {
        Objects.requireNonNull(action, "action");
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(scope.lockKey());
            return action.get();
        }
    }

    /**
     * Writes the identity record in one scope transaction on the epic lock.
     *
     * @param identity the identity record to write
     * @throws UncheckedIOException if the directory or the journal cannot be written
     */
    public void write(EpicIdentity identity) {
        Objects.requireNonNull(identity, "identity");
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(scope.lockKey());
            ensureDirectory();
            var scopeTransaction = ScopeTransaction.open(transaction, scope, auditSink, clock);
            scopeTransaction.replace(FILE_NAME, EpicIdentityCodec.write(identity));
            scopeTransaction.commit();
        }
    }

    private void ensureDirectory() {
        try {
            Files.createDirectories(scope.pathBase());
            Files.createDirectories(scope.journalFile().getParent());
        } catch (IOException e) {
            throw new UncheckedIOException("Epic identity directory cannot be created: " + scope.pathBase(), e);
        }
    }
}
