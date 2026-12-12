/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.role.qualification;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.AtomicStoreFile;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.StoreSnapshot;

/**
 * The decision calibration records of the project role set (Store Schemas § Decision Calibration Record; Filesystem
 * Layout § Role Sets): one file per declaration digest, {@code qualification/decisions/<declaration-digest>.json},
 * written by atomic write-and-rename under a transaction of the store's lock. A new calibration of the declaration
 * replaces the record.
 * <p>
 * The store is the project set's writer and reader only. The shipped set's records lie on the classpath and are read by
 * another reader ({@code PLAN-CL-38}); a lookup that must see both reads the project set first, as
 * {@link QualificationRecordStore} does for a qualification record.
 *
 * @since 0.1
 */
public final class DecisionCalibrationStore {

    /** The directory below the qualification directory that holds the records, one per declaration digest. */
    public static final String DIRECTORY_NAME = "decisions";

    private static final Pattern DIGEST = Pattern.compile("[0-9a-f]{64}");

    private final Path directory;
    private final LockKey lockKey;
    private final LockManager lockManager;

    /**
     * @param qualificationDirectory the {@code qualification/} directory of the project role set
     * @param lockKey                the key of the lock a write runs under
     * @param lockManager            the lock manager of the runtime
     */
    public DecisionCalibrationStore(Path qualificationDirectory, LockKey lockKey, LockManager lockManager) {
        this.directory = Objects.requireNonNull(qualificationDirectory, "qualificationDirectory")
                .toAbsolutePath().normalize().resolve(DIRECTORY_NAME);
        this.lockKey = Objects.requireNonNull(lockKey, "lockKey");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
    }

    /**
     * @param declarationDigest the digest the declaration is named by
     * @return the record of that declaration; empty if the project set holds none
     * @throws StoreRefusal         if the record exists and is unreadable, or its {@code declaration_digest} does not
     *                              name the file
     * @throws UncheckedIOException if the record exists and cannot be read
     * @throws IllegalArgumentException if the digest is not a declaration digest
     */
    public Optional<DecisionCalibrationRecord> lookup(String declarationDigest) {
        var file = file(declarationDigest);
        return StoreSnapshot.read(file).content()
                .map(document -> named(file, declarationDigest, DecisionCalibrationRecordCodec.read(file, document)));
    }

    /**
     * Writes the declaration's record, replacing the one the set held, in one transaction of the store's lock.
     *
     * @param entry the record
     * @throws UncheckedIOException   if the record cannot be written
     * @throws InternalFaultException if the lock must not be acquired by the transaction
     */
    public void write(DecisionCalibrationRecord entry) {
        Objects.requireNonNull(entry, "entry");
        var file = file(entry.declarationDigest());
        try {
            Files.createDirectories(directory);
        } catch (IOException e) {
            throw new UncheckedIOException("The decision calibration directory cannot be created: " + directory, e);
        }
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(lockKey);
            new AtomicStoreFile(file, lockKey).write(transaction, DecisionCalibrationRecordCodec.write(entry));
        }
    }

    /**
     * @param declarationDigest the digest the declaration is named by
     * @return the file of the declaration's record, absolute and normalized
     * @throws IllegalArgumentException if the digest is not a declaration digest
     */
    public Path file(String declarationDigest) {
        Objects.requireNonNull(declarationDigest, "declarationDigest");
        if (!DIGEST.matcher(declarationDigest).matches()) {
            throw new IllegalArgumentException("Not a declaration digest: " + declarationDigest);
        }
        return directory.resolve(declarationDigest + ".json");
    }

    /** @return the decisions directory, absolute and normalized */
    public Path directory() {
        return directory;
    }

    private static DecisionCalibrationRecord named(Path file, String digest, DecisionCalibrationRecord record) {
        if (!record.declarationDigest().equals(digest)) {
            throw StoreRefusal.unreadable(file, DecisionCalibrationRecord.FORMAT_VERSION,
                    "'declaration_digest' does not name the file: " + digest, null);
        }
        return record;
    }
}
