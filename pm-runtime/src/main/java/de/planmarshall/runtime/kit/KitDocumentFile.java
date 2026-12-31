/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.ToLongFunction;
import java.util.function.UnaryOperator;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.SettingsConflict;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.AtomicStoreFile;
import de.planmarshall.core.store.AuditIntentFile;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.StoreSnapshot;
import de.planmarshall.runtime.start.PosixModes;

/**
 * One document of the kit directory under {@code locks/kit.lock}: read without a lock, and changed in one short
 * transaction that reads the document again, refuses a change against another revision with a {@link SettingsConflict}
 * carrying the current document, and replaces the file. The new document is read back before the file is replaced, so a
 * store never writes what it would refuse to read.
 *
 * @param <D> the document
 * @since 0.1
 */
final class KitDocumentFile<D> {

    private static final String DIRECTORY = "kit";

    private final AtomicStoreFile storeFile;
    private final LockManager lockManager;
    private final Format<D> format;
    private final D absent;

    /**
     * How a document is read and written.
     *
     * @param read     reads the bytes of the file
     * @param write    writes the document
     * @param revision the document's revision
     * @param <D>      the document
     * @since 0.1
     */
    record Format<D>(BiFunction<Path, byte[], D> read, Function<D, byte[]> write, ToLongFunction<D> revision) {
    }

    /**
     * @param storeFile   the document's file with the key of the kit's lock
     * @param lockManager the lock manager of the runtime
     * @param format      how the document is read and written
     * @param absent      the document of a machine without the file
     * @throws IllegalArgumentException if the file is guarded by another lock than the kit's of the same base
     */
    KitDocumentFile(AtomicStoreFile storeFile, LockManager lockManager, Format<D> format, D absent) {
        this.storeFile = Objects.requireNonNull(storeFile, "storeFile");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.format = Objects.requireNonNull(format, "format");
        this.absent = Objects.requireNonNull(absent, "absent");
        var key = storeFile.lockKey();
        if (!key.equals(kitLock(storeFile.store()).orElse(null))) {
            throw new IllegalArgumentException("A kit store is guarded by the kit's lock of its base: " + key.lockFile());
        }
    }

    /**
     * @param base the base directory of the runtime
     * @param name the file's name in the kit directory
     * @return the file with the key of the kit's lock
     */
    static AtomicStoreFile file(Path base, String name) {
        var root = Objects.requireNonNull(base, "base").toAbsolutePath().normalize();
        return new AtomicStoreFile(root.resolve(DIRECTORY).resolve(name), LockKey.kit(root));
    }

    /** The lock of the base the file {@code <base>/kit/<name>} lies in; empty for a file at another place. */
    private static Optional<LockKey> kitLock(Path file) {
        return Optional.ofNullable(file.getParent())
                .filter(directory -> directory.endsWith(DIRECTORY))
                .map(Path::getParent)
                .map(LockKey::kit);
    }

    D read() {
        return StoreSnapshot.read(storeFile.store()).content().map(this::parse).orElse(absent);
    }

    /**
     * @param revision the revision the caller read
     * @param change   makes the next document from the current one, at the next revision; a refusal it throws leaves the
     *                 file as it is
     * @return the document as it was written
     * @throws SettingsConflict if the document holds another revision
     * @throws StoreRefusal     if the next document could not be read back
     */
    D change(long revision, UnaryOperator<D> change) {
        return change(revision, change, null);
    }

    /**
     * Changes the document, and lets {@code beforeWrite} write intent state inside the same transaction before the
     * document is replaced.
     *
     * @param revision    the revision the caller read
     * @param change      makes the next document from the current one, at the next revision; a refusal it throws
     *                    leaves the file as it is
     * @param beforeWrite an action given the transaction and the next document before the store is replaced, or
     *                    {@code null}
     * @return the document as it was written
     * @throws SettingsConflict if the document holds another revision
     * @throws StoreRefusal     if the next document could not be read back
     */
    D change(long revision, UnaryOperator<D> change, @Nullable BiConsumer<LockTransaction, D> beforeWrite) {
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(storeFile.lockKey());
            var current = storeFile.read(transaction).map(this::parse).orElse(absent);
            var currentRevision = format.revision().applyAsLong(current);
            if (currentRevision != revision) {
                throw new SettingsConflict(storeFile.store(), revision, currentRevision, current);
            }
            var next = change.apply(current);
            var written = format.write().apply(next);
            parse(written);
            createDirectory();
            if (beforeWrite != null) {
                beforeWrite.accept(transaction, next);
            }
            storeFile.write(transaction, written);
            return next;
        }
    }

    /**
     * Runs an action that changes a file of the same kit lock under that lock.
     *
     * @param action the action, given the transaction that holds the kit's lock
     */
    void locked(Consumer<LockTransaction> action) {
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(storeFile.lockKey());
            action.accept(transaction);
        }
    }

    /**
     * @return the file beside this document that holds the audit records its mutations owe
     */
    AuditIntentFile auditIntent() {
        return AuditIntentFile.beside(storeFile.store(), storeFile.lockKey());
    }

    private D parse(byte[] document) {
        return format.read().apply(storeFile.store(), document);
    }

    private void createDirectory() {
        var directory = storeFile.store().getParent();
        try {
            Files.createDirectories(directory, PosixModes.directoryAttribute());
        } catch (IOException e) {
            throw new UncheckedIOException("The kit directory cannot be created: " + directory, e);
        }
    }
}
