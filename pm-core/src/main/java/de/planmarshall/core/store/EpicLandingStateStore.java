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
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.LockManager;

/**
 * The writer and reader of the epic landing state {@code epic-landing-state.json} of the per-project machine store
 * (Model Work § Epic Landing, item 8): what the epic landing remembers across a restart, written in the transaction
 * that stamps the landing outcome.
 * <p>
 * A write is one short transaction on the project-wide epics-worktree lock, replacing the document by atomic
 * write-and-rename ({@link AtomicStoreFile}); a read takes no lock and answers empty when the project has not landed
 * yet. A document that exists and does not have the one shape of the record is a {@link StoreRefusal}, never empty.
 *
 * @since 0.1
 */
public final class EpicLandingStateStore {

    /** The name of the landing-state document at the root of the per-project machine store. */
    public static final String FILE_NAME = "epic-landing-state.json";

    private final AtomicStoreFile storeFile;
    private final LockManager lockManager;

    /**
     * @param storeFile   the landing-state file with the key of the project-wide epics-worktree lock
     * @param lockManager the lock manager of the runtime
     * @throws IllegalArgumentException if the store's lock is not the epics-worktree lock
     */
    public EpicLandingStateStore(AtomicStoreFile storeFile, LockManager lockManager) {
        this.storeFile = Objects.requireNonNull(storeFile, "storeFile");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        if (storeFile.lockKey().level() != LockLevel.EPICS_WORKTREE) {
            throw new IllegalArgumentException("The epic landing state is guarded by the epics-worktree lock: "
                    + storeFile.lockKey().lockFile());
        }
    }

    /** @return the store file, absolute and normalized */
    public Path store() {
        return storeFile.store();
    }

    /**
     * Reads the landing state without a lock.
     *
     * @return the state; empty when the project has recorded none
     * @throws StoreRefusal         if the document exists but does not have the one shape of the record
     * @throws UncheckedIOException if the document exists and cannot be read
     */
    public Optional<EpicLandingState> read() {
        return StoreSnapshot.read(storeFile.store()).content()
                .map(document -> EpicLandingStateCodec.read(storeFile.store(), document));
    }

    /**
     * Writes the landing state in one transaction on the epics-worktree lock.
     *
     * @param state the state to write
     * @return the state as it was written
     * @throws UncheckedIOException   if the document cannot be written
     * @throws InternalFaultException if the lock of the document must not be acquired by the transaction
     */
    public EpicLandingState write(EpicLandingState state) {
        Objects.requireNonNull(state, "state");
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(storeFile.lockKey());
            storeFile.write(transaction, EpicLandingStateCodec.write(state));
        }
        return state;
    }
}
