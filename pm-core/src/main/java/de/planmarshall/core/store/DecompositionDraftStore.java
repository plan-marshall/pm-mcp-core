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
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.text.HiddenCharacters;

/**
 * The writer and reader of an epic's decomposition draft {@code epics/<epic_id>/decomposition.json} in the per-project
 * machine store (Store Schemas § Decomposition Draft).
 * <p>
 * The store takes the epic's machine directory — the directory {@code epics/<epic_id>/} of the project store — and the
 * epic's lock ({@link LockKey#epic}), as {@link EpicHeaderStore} does with the ledger directory. A read takes no lock:
 * an absent file is an empty result, an unreadable one a {@link StoreRefusal}. A write and a delete are one short
 * transaction on the epic lock; the write replaces the document by atomic write-and-rename ({@link AtomicStoreFile}).
 * The draft is the record deleted last by the ledger write ({@code DecompositionCommit}), so a crash before the whole
 * commit leaves it in place for the resume.
 * <p>
 * Every free text of the draft is checked against the hidden-character table ({@link HiddenCharacters}) before one
 * byte is written; a text carrying one is refused naming its field and position.
 *
 * @since 0.1
 */
public final class DecompositionDraftStore {

    /** The name of the draft document below the epic's machine directory. */
    public static final String FILE_NAME = "decomposition.json";

    private static final String HIDDEN_CHARACTERS = "hidden_characters";

    private final AtomicStoreFile storeFile;
    private final LockManager lockManager;

    /**
     * @param epicMachineDirectory the epic's machine directory, {@code epics/<epic_id>/} of the project store
     * @param epicLock             the epic's lock key
     * @param lockManager          the lock manager of the runtime
     * @throws IllegalArgumentException if the key is not an epic lock
     */
    public DecompositionDraftStore(Path epicMachineDirectory, LockKey epicLock, LockManager lockManager) {
        Objects.requireNonNull(epicMachineDirectory, "epicMachineDirectory");
        Objects.requireNonNull(epicLock, "epicLock");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        if (epicLock.level() != LockLevel.EPIC) {
            throw new IllegalArgumentException(
                    "The decomposition draft is guarded by the epic lock: " + epicLock.lockFile());
        }
        this.storeFile = new AtomicStoreFile(epicMachineDirectory.resolve(FILE_NAME), epicLock);
    }

    /** @return the draft document, absolute and normalized */
    public Path store() {
        return storeFile.store();
    }

    /**
     * Reads the draft without a lock.
     *
     * @return the draft; empty if the document does not exist
     * @throws StoreRefusal         if the document exists but does not have the one shape of a draft
     * @throws UncheckedIOException if the document exists and cannot be read
     */
    public Optional<DecompositionDraft> read() {
        return StoreSnapshot.read(storeFile.store()).content()
                .map(document -> DecompositionDraftCodec.read(storeFile.store(), document));
    }

    /**
     * Writes the draft in one transaction on the epic lock.
     *
     * @param draft the draft to write
     * @throws IllegalArgumentException if a free text of the draft holds a hidden character
     * @throws UncheckedIOException     if the directory or the document cannot be written
     * @throws InternalFaultException   if the lock of the document must not be acquired by the transaction
     */
    public void write(DecompositionDraft draft) {
        Objects.requireNonNull(draft, "draft");
        requireNoHiddenCharacters(draft);
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(storeFile.lockKey());
            ensureDirectory();
            storeFile.write(transaction, DecompositionDraftCodec.write(draft));
        }
    }

    /**
     * Deletes the draft in one transaction on the epic lock, after the ledger write.
     *
     * @return whether a draft existed and was deleted
     * @throws UncheckedIOException   if the document cannot be deleted
     * @throws InternalFaultException if the lock of the document must not be acquired by the transaction
     */
    public boolean delete() {
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(storeFile.lockKey());
            try {
                return Files.deleteIfExists(storeFile.store());
            } catch (IOException e) {
                throw new UncheckedIOException("Decomposition draft cannot be deleted: " + storeFile.store(), e);
            }
        }
    }

    private void ensureDirectory() {
        var directory = storeFile.store().getParent();
        try {
            Files.createDirectories(directory);
        } catch (IOException e) {
            throw new UncheckedIOException("Decomposition draft directory cannot be created: " + directory, e);
        }
    }

    private static void requireNoHiddenCharacters(DecompositionDraft draft) {
        check("instruction", draft.instruction());
        if (draft.intent() != null) {
            check("intent.destination", draft.intent().destination());
            checkAll("intent.done_when", draft.intent().doneWhen());
            checkAll("intent.non_goals", draft.intent().nonGoals());
            checkAll("intent.not_yet_specified", draft.intent().notYetSpecified());
            for (var claim : draft.intent().sourceClaims()) {
                check("intent.source_claims.claim", claim.claim());
                check("intent.source_claims.landed_in", claim.landedIn());
                check("intent.source_claims.reason", claim.reason());
            }
        }
        for (var row : draft.rows()) {
            check("rows.done_when", row.doneWhen());
        }
        for (var entry : draft.sections().entrySet()) {
            check("sections." + entry.getKey(), entry.getValue());
        }
        for (var workstream : draft.workstreams()) {
            check("workstreams.title", workstream.title());
        }
    }

    private static void checkAll(String field, List<String> values) {
        for (var value : values) {
            check(field, value);
        }
    }

    private static void check(String field, String value) {
        if (value == null) {
            return;
        }
        var occurrence = HiddenCharacters.first(value);
        if (occurrence.isPresent()) {
            throw new IllegalArgumentException("%s in '%s' at position %d".formatted(HIDDEN_CHARACTERS, field,
                    occurrence.get().position()));
        }
    }
}
