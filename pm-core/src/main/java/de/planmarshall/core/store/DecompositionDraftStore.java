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
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.text.HiddenCharacters;

/**
 * The writer and reader of an epic's decomposition draft {@code epics/<epic_id>/decomposition.json} in the per-project
 * machine store (Store Schemas § Decomposition Draft, § Epic Drafts).
 * <p>
 * The store takes the epic's machine scope ({@link JournalScope#epic}) and writes and deletes the draft through
 * {@link ScopeTransaction}, so the epic scope's journal and digest sidecar cover it and its deletion is one transaction
 * of the scope. A read takes no lock: an absent file is an empty result, an unreadable one a {@link StoreRefusal}.
 * <p>
 * Every free text of the draft — including the declared surfaces — is checked against the hidden-character table
 * ({@link HiddenCharacters}) before one byte is written; a text carrying one is refused naming its field and position.
 *
 * @since 0.1
 */
public final class DecompositionDraftStore {

    /** The name of the draft document below the epic's machine directory. */
    public static final String FILE_NAME = "decomposition.json";

    private static final String HIDDEN_CHARACTERS = "hidden_characters";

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
    public DecompositionDraftStore(JournalScope epicScope, LockManager lockManager, AuditSink auditSink, Clock clock) {
        this.scope = Objects.requireNonNull(epicScope, "epicScope");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.clock = Objects.requireNonNull(clock, "clock");
        if (epicScope.type() != JournalScopeType.EPIC) {
            throw new IllegalArgumentException(
                    "The decomposition draft is guarded by an epic scope: " + epicScope.pathBase());
        }
    }

    /** @return the draft document, absolute and normalized */
    public Path store() {
        return scope.pathBase().resolve(FILE_NAME).toAbsolutePath().normalize();
    }

    /**
     * Reads the draft without a lock.
     *
     * @return the draft; empty if the document does not exist
     * @throws StoreRefusal         if the document exists but does not have the one shape of a draft
     * @throws UncheckedIOException if the document exists and cannot be read
     */
    public Optional<DecompositionDraft> read() {
        return StoreSnapshot.read(store()).content()
                .map(document -> DecompositionDraftCodec.read(store(), document));
    }

    /**
     * Writes the draft in one scope transaction on the epic lock.
     *
     * @param draft the draft to write
     * @throws IllegalArgumentException if a free text of the draft holds a hidden character
     * @throws UncheckedIOException     if the directory or the journal cannot be written
     */
    public void write(DecompositionDraft draft) {
        Objects.requireNonNull(draft, "draft");
        requireNoHiddenCharacters(draft);
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(scope.lockKey());
            ensureDirectory();
            var scopeTransaction = ScopeTransaction.open(transaction, scope, auditSink, clock);
            scopeTransaction.replace(FILE_NAME, DecompositionDraftCodec.write(draft));
            scopeTransaction.commit();
        }
    }

    /**
     * Deletes the draft in one scope transaction on the epic lock, after the ledger write.
     *
     * @return whether a draft existed and was deleted
     * @throws UncheckedIOException if the transaction cannot be written
     */
    public boolean delete() {
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(scope.lockKey());
            if (!Files.exists(store())) {
                return false;
            }
            ensureDirectory();
            var scopeTransaction = ScopeTransaction.open(transaction, scope, auditSink, clock);
            scopeTransaction.delete(FILE_NAME);
            scopeTransaction.commit();
            return true;
        }
    }

    private void ensureDirectory() {
        try {
            Files.createDirectories(scope.pathBase());
            Files.createDirectories(scope.journalFile().getParent());
        } catch (IOException e) {
            throw new UncheckedIOException("Decomposition draft directory cannot be created: " + scope.pathBase(), e);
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
            checkAll("rows.declared_surface.paths", row.declaredSurface().paths());
            checkAll("rows.declared_surface.modules", row.declaredSurface().modules());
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

    private static void check(String field, @Nullable String value) {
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
