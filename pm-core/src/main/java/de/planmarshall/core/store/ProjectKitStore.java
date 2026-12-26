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
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.ProjectKit;
import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.LockManager;

/**
 * The reader and writer of a project's whitelist of the kit, the {@code kit} member of its {@code local-config.json}
 * (PM-SKILL-6; Store Schemas § Operator Local Configuration, {@code kit}). The operator's act is the only caller of the
 * write.
 * <p>
 * An absent {@code kit} is not an empty one: it means the default of the onboarding's proposal, and
 * {@link Snapshot#kitValue()} answers it as empty.
 * <p>
 * The store never creates the operator's file. A write is one short transaction on the project's local-configuration
 * lock: it reads the document, checks that the caller's revision is the one the document holds, replaces the
 * {@code kit} member, increments the document's {@code revision} and writes the document back, so every other member
 * survives byte-equal. A write against an older revision is refused with a {@link StoreRefusal} of outcome
 * {@link StoreRefusal.Outcome#CONFLICT conflict}.
 *
 * @since 0.1
 */
public final class ProjectKitStore {

    /** The format version of the operator's local configuration document that is read and written. */
    public static final int FORMAT_VERSION = 1;

    private final AtomicStoreFile storeFile;
    private final LockManager lockManager;

    /**
     * What a read found.
     *
     * @param kit      the recorded kit, or {@code null} where the project records none
     * @param revision the document's revision; {@code 0} when the document does not exist
     * @since 0.1
     */
    public record Snapshot(@Nullable ProjectKit kit, long revision) {

        /** @return the recorded kit; empty where the project records none, which means the default */
        public Optional<ProjectKit> kitValue() {
            return Optional.ofNullable(kit);
        }
    }

    /**
     * @param storeFile   the local-configuration file with the key of the local-configuration lock
     * @param lockManager the lock manager of the runtime
     * @throws IllegalArgumentException if the key of the store file is not the local-configuration lock of a project
     */
    public ProjectKitStore(AtomicStoreFile storeFile, LockManager lockManager) {
        this.storeFile = Objects.requireNonNull(storeFile, "storeFile");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        if (storeFile.lockKey().level() != LockLevel.LOCAL_CONFIGURATION) {
            throw new IllegalArgumentException("The project's kit is guarded by the local-configuration lock: "
                    + storeFile.lockKey().lockFile());
        }
    }

    /**
     * Reads the kit and the document's revision without a lock.
     *
     * @return the kit and the revision
     * @throws StoreRefusal         if the document is unreadable, of another format version or holds an invalid kit
     * @throws UncheckedIOException if the document exists and cannot be read
     */
    public Snapshot read() {
        return StoreSnapshot.read(storeFile.store()).content()
                .map(document -> ProjectKitCodec.read(storeFile.store(), document))
                .map(document -> new Snapshot(document.kit(), document.revision()))
                .orElseGet(() -> new Snapshot(null, 0L));
    }

    /**
     * Replaces the kit in one transaction on the lock of the document and increments its revision.
     *
     * @param kit      the kit
     * @param revision the revision the caller read
     * @throws IllegalArgumentException if the kit breaks a rule {@link ProjectKit#from} refuses; nothing is written
     * @throws StoreRefusal             as {@link StoreRefusal.Outcome#CONFLICT conflict} if the document holds another
     *                                  revision than {@code revision}; if the document is unreadable, of another format
     *                                  version, absent, or would become too large for its reader
     * @throws UncheckedIOException     if the document cannot be read or written
     * @throws InternalFaultException   if the lock of the document must not be acquired by the transaction
     */
    public void write(ProjectKit kit, long revision) {
        var valid = ProjectKit.from(Objects.requireNonNull(kit, "kit").toNode());
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(storeFile.lockKey());
            var document = storeFile.read(transaction)
                    .orElseThrow(() -> StoreRefusal.absent(storeFile.store(), FORMAT_VERSION));
            var current = ProjectKitCodec.read(storeFile.store(), document).revision();
            if (current != revision) {
                throw StoreRefusal.conflict(storeFile.store(), revision, current);
            }
            storeFile.write(transaction, ProjectKitCodec.write(storeFile.store(), document, valid));
        }
    }

    /** @return the document file, absolute and normalized */
    public Path store() {
        return storeFile.store();
    }
}
