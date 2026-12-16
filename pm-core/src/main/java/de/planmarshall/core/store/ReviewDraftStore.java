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
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.text.HiddenCharacters;

/**
 * The writer and reader of an epic's review draft {@code epics/<epic_id>/review.json} in the per-project machine store
 * (Store Schemas § Review Dispositions, § Epic Drafts).
 * <p>
 * The store takes the epic's machine scope ({@link JournalScope#epic}) and writes and deletes the draft through
 * {@link ScopeTransaction}, so the epic scope's journal and digest sidecar cover it and its deletion is one transaction
 * of the scope. A read takes no lock: an absent file is an empty result, an unreadable one a {@link StoreRefusal}.
 * <p>
 * Every free text of the draft — the proposal rationales, the disposition's reason, statement and rules, the drafted
 * row's texts and declared surface and the trigger's paths — is checked against the hidden-character table
 * ({@link HiddenCharacters}) before one byte is written; a text carrying one is refused naming its field.
 *
 * @since 0.1
 */
public final class ReviewDraftStore {

    /** The name of the review draft document below the epic's machine directory. */
    public static final String FILE_NAME = "review.json";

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
    public ReviewDraftStore(JournalScope epicScope, LockManager lockManager, AuditSink auditSink, Clock clock) {
        this.scope = Objects.requireNonNull(epicScope, "epicScope");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.clock = Objects.requireNonNull(clock, "clock");
        if (epicScope.type() != JournalScopeType.EPIC) {
            throw new IllegalArgumentException(
                    "The review draft is guarded by an epic scope: " + epicScope.pathBase());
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
     * @throws StoreRefusal         if the document exists but does not have the one shape of a review draft
     * @throws UncheckedIOException if the document exists and cannot be read
     */
    public Optional<ReviewDraft> read() {
        return StoreSnapshot.read(store()).content()
                .map(document -> ReviewDraftCodec.read(store(), document));
    }

    /**
     * Writes the draft in one scope transaction on the epic lock.
     *
     * @param draft the draft to write
     * @throws IllegalArgumentException if a free text of the draft holds a hidden character
     * @throws UncheckedIOException     if the directory or the journal cannot be written
     */
    public void write(ReviewDraft draft) {
        Objects.requireNonNull(draft, "draft");
        requireNoHiddenCharacters(draft);
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(scope.lockKey());
            ensureDirectory();
            var scopeTransaction = ScopeTransaction.open(transaction, scope, auditSink, clock);
            scopeTransaction.replace(FILE_NAME, ReviewDraftCodec.write(draft));
            scopeTransaction.commit();
        }
    }

    /**
     * Recovers a pending journal of the epic scope under the transaction that already holds the epic lock, and refuses
     * while a journal stays open after recovery (for example because the audit sink deferred a record). A caller that
     * binds a commit to the saved draft calls this first, so a journaled replacement is applied before the comparison
     * and a newer draft is never mistaken for the older one.
     *
     * @param transaction the transaction holding the epic lock
     * @throws NullPointerException if the transaction is {@code null}
     * @throws StoreRefusal         if the journal is unreadable, holds an invariant violation, or stays open
     * @throws UncheckedIOException if a file of the scope cannot be read or written
     */
    public void recover(LockTransaction transaction) {
        Objects.requireNonNull(transaction, "transaction");
        if (JournalRecovery.recover(transaction, scope, auditSink) instanceof JournalRecovery.InvariantViolation
                violation) {
            throw StoreRefusal.unreadable(scope.journalFile(), TransactionJournal.FORMAT_VERSION,
                    "the journal of the review draft could not be rolled forward: " + violation.stores(), null);
        }
        if (Files.exists(scope.journalFile(), LinkOption.NOFOLLOW_LINKS)) {
            throw StoreRefusal.unreadable(scope.journalFile(), TransactionJournal.FORMAT_VERSION,
                    "the journal of the review draft is still open after recovery", null);
        }
    }

    /**
     * Deletes the draft in one scope transaction on the epic lock, after the ledger write. A pending journal is
     * recovered first and a journal that stays open (deferred audit delivery) refuses the delete instead of reporting
     * the draft absent.
     *
     * @return whether a draft existed and was deleted
     * @throws UncheckedIOException if the transaction cannot be written
     */
    public boolean delete() {
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(scope.lockKey());
            recover(transaction);
            if (!exists()) {
                return false;
            }
            ensureDirectory();
            var scopeTransaction = ScopeTransaction.open(transaction, scope, auditSink, clock);
            scopeTransaction.delete(FILE_NAME);
            scopeTransaction.commit();
            return true;
        }
    }

    private boolean exists() {
        try {
            Files.readAttributes(store(), BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            return true;
        } catch (NoSuchFileException _) {
            return false;
        } catch (IOException e) {
            throw new UncheckedIOException("Review draft existence cannot be read: " + store(), e);
        }
    }

    private void ensureDirectory() {
        try {
            Files.createDirectories(scope.pathBase());
            Files.createDirectories(scope.journalFile().getParent());
        } catch (IOException e) {
            throw new UncheckedIOException("Review draft directory cannot be created: " + scope.pathBase(), e);
        }
    }

    private static void requireNoHiddenCharacters(ReviewDraft draft) {
        for (var item : draft.items()) {
            if (item.proposal() != null) {
                check("items.proposal.rationale", item.proposal().rationale());
            }
            var disposition = item.disposition();
            if (disposition != null) {
                check("items.disposition.reason", disposition.reason());
                check("items.disposition.statement", disposition.statement());
                if (disposition.rules() != null) {
                    checkAll("items.disposition.rules", disposition.rules());
                }
                if (disposition.row() != null) {
                    var row = disposition.row();
                    check("items.disposition.row.done_when", row.doneWhen());
                    check("items.disposition.row.section_text", row.sectionText());
                    checkAll("items.disposition.row.declared_surface.paths", row.declaredSurface().paths());
                    checkAll("items.disposition.row.declared_surface.modules", row.declaredSurface().modules());
                }
                if (disposition.trigger() != null) {
                    checkAll("items.disposition.trigger.paths", disposition.trigger().paths());
                }
            }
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
