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

import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.function.UnaryOperator;

import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.LockManager;

/**
 * The writer and reader of an epic's header {@code epic.json} in the git-tracked epic ledger (Store Schemas § Epic
 * Header, § Epic Ledger Records).
 * <p>
 * The store takes the epic's ledger directory — the directory {@code epics/<epic_id>/} of the shared epic worktree — and
 * the epic's lock ({@link LockKey#epic}); resolving the directory is the epic ledger resolution seam, which is the
 * consumer's. A read takes no lock: an absent file is an empty result, an unreadable one a {@link StoreRefusal}. A write
 * is one short transaction on the epic lock that replaces the document by atomic write-and-rename
 * ({@link AtomicStoreFile}): {@link #create(EpicHeader)} only when the file is absent, {@link #replace(EpicHeader)} only
 * when it exists and parses, and {@link #update(UnaryOperator)} as the one read-modify-write a writer uses so that two
 * writers of different members never overwrite each other's change. The ledger is git-tracked in the shared worktree, so
 * the store touches no journal, no digest sidecar and no git; its integrity is its git history (ADR
 * {@code doc/adr/core-store/095-the-epic-ledger-store-takes-a-directory-and-the-epic-lock.adoc}).
 *
 * @since 0.1
 */
public final class EpicHeaderStore {

    /** The name of the header document below the epic's ledger directory. */
    public static final String FILE_NAME = "epic.json";

    private final AtomicStoreFile storeFile;
    private final LockManager lockManager;

    /**
     * @param ledgerDirectory the epic's ledger directory, {@code epics/<epic_id>/} of the shared epic worktree
     * @param epicLock        the epic's lock key
     * @param lockManager     the lock manager of the runtime
     * @throws IllegalArgumentException if the key is not an epic lock
     */
    public EpicHeaderStore(Path ledgerDirectory, LockKey epicLock, LockManager lockManager) {
        Objects.requireNonNull(ledgerDirectory, "ledgerDirectory");
        Objects.requireNonNull(epicLock, "epicLock");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        if (epicLock.level() != LockLevel.EPIC) {
            throw new IllegalArgumentException(
                    "The epic header is guarded by the epic lock: " + epicLock.lockFile());
        }
        this.storeFile = new AtomicStoreFile(ledgerDirectory.resolve(FILE_NAME), epicLock);
    }

    /**
     * Reads the header without a lock.
     *
     * @return the header; empty if the document does not exist
     * @throws StoreRefusal         if the document exists but does not have the one shape of an epic header
     * @throws UncheckedIOException if the document exists and cannot be read
     */
    public Optional<EpicHeader> read() {
        return StoreSnapshot.read(storeFile.store()).content()
                .map(document -> EpicHeaderCodec.read(storeFile.store(), document));
    }

    /**
     * Creates the header when it does not exist yet, in one transaction on the epic lock.
     *
     * @param header the header to create
     * @throws IllegalArgumentException if the header's {@code epic_id} is not the epic lock's id
     * @throws IllegalStateException  if the document already exists; nothing is written then
     * @throws UncheckedIOException   if the document cannot be read or written
     * @throws InternalFaultException if the lock of the document must not be acquired by the transaction
     */
    public void create(EpicHeader header) {
        Objects.requireNonNull(header, "header");
        requireIdentity(header);
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(storeFile.lockKey());
            if (storeFile.read(transaction).isPresent()) {
                throw new IllegalStateException("The epic header already exists: " + storeFile.store());
            }
            storeFile.write(transaction, EpicHeaderCodec.write(header));
        }
    }

    /**
     * Replaces an existing header in one transaction on the epic lock. The epic's identity is immutable: a header whose
     * {@code epic_id} differs from the stored one is refused.
     *
     * @param header the header to write
     * @throws StoreRefusal           if the document is absent or unreadable, or declares another format version
     * @throws IllegalArgumentException if the header's {@code epic_id} is not the epic lock's id or differs from the
     *                                  stored one
     * @throws UncheckedIOException   if the document cannot be read or written
     * @throws InternalFaultException if the lock of the document must not be acquired by the transaction
     */
    public void replace(EpicHeader header) {
        Objects.requireNonNull(header, "header");
        requireIdentity(header);
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(storeFile.lockKey());
            var document = storeFile.read(transaction)
                    .orElseThrow(() -> StoreRefusal.absent(storeFile.store(), EpicHeader.FORMAT_VERSION));
            var current = EpicHeaderCodec.read(storeFile.store(), document);
            if (!current.epicId().equals(header.epicId())) {
                throw new IllegalArgumentException(
                        "The epic_id of a stored header cannot change: %s, not %s".formatted(current.epicId(),
                                header.epicId()));
            }
            storeFile.write(transaction, EpicHeaderCodec.write(header));
        }
    }

    /** @return the header document, absolute and normalized */
    public Path store() {
        return storeFile.store();
    }

    /**
     * Reads, changes and writes the header in one transaction on the epic lock. This is the one owner of the header's
     * read-modify-write: a settings, decomposition and archive writer that called a lock-free {@link #read()} and then
     * {@link #replace(EpicHeader)} would overwrite a change another writer made between the two calls, so every writer
     * changes the header through this method. The change runs under the epic lock, so it must not write the header
     * again: a callback that does is refused, and the header it wrote stays, rather than being overwritten by the
     * outer call's older snapshot.
     *
     * @param change the change applied to the stored header
     * @return the header as it was written
     * @throws StoreRefusal             if the document is absent or unreadable, or declares another format version
     * @throws IllegalStateException    if the stored document changed while the change ran; nothing is written then
     * @throws IllegalArgumentException if the changed header's {@code epic_id} is not the epic lock's id or differs
     *                                  from the stored one
     * @throws UncheckedIOException     if the document cannot be read or written
     * @throws InternalFaultException   if the lock of the document must not be acquired by the transaction
     */
    public EpicHeader update(UnaryOperator<EpicHeader> change) {
        Objects.requireNonNull(change, "change");
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(storeFile.lockKey());
            var document = storeFile.read(transaction)
                    .orElseThrow(() -> StoreRefusal.absent(storeFile.store(), EpicHeader.FORMAT_VERSION));
            var current = EpicHeaderCodec.read(storeFile.store(), document);
            var updated = Objects.requireNonNull(change.apply(current), "change");
            requireIdentity(updated);
            if (!current.epicId().equals(updated.epicId())) {
                throw new IllegalArgumentException(
                        "The epic_id of a stored header cannot change: %s, not %s".formatted(current.epicId(),
                                updated.epicId()));
            }
            var afterTheChange = storeFile.read(transaction)
                    .orElseThrow(() -> StoreRefusal.absent(storeFile.store(), EpicHeader.FORMAT_VERSION));
            if (!Arrays.equals(document, afterTheChange)) {
                throw new IllegalStateException(
                        "The header changed while the update ran: " + storeFile.store());
            }
            storeFile.write(transaction, EpicHeaderCodec.write(updated));
            return updated;
        }
    }

    /**
     * The ledger directory and the lock are the epic's, so the document's identity is theirs as well; a header of
     * another epic would write one epic's identity into another epic's ledger.
     *
     * @throws IllegalArgumentException if the header's {@code epic_id} is not the epic lock's id
     */
    private void requireIdentity(EpicHeader header) {
        if (!header.epicId().equals(storeFile.lockKey().id())) {
            throw new IllegalArgumentException("The header's epic_id is the epic lock's: %s, not %s".formatted(
                    storeFile.lockKey().id(), header.epicId()));
        }
    }
}
