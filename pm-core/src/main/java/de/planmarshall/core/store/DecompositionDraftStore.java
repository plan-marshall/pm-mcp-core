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
import java.nio.charset.StandardCharsets;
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

import de.planmarshall.core.config.SettingsConflict;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.text.LedgerTextCheck;

/**
 * The writer and reader of an epic's decomposition draft {@code epics/<epic_id>/decomposition.json} in the per-project
 * machine store (Store Schemas § Decomposition Draft, § Epic Drafts).
 * <p>
 * The store takes the epic's machine scope ({@link JournalScope#epic}) and writes and deletes the draft through
 * {@link ScopeTransaction}, so the epic scope's journal and digest sidecar cover it and its deletion is one transaction
 * of the scope. A read takes no lock: an absent file is an empty result, an unreadable one a {@link StoreRefusal}.
 * <p>
 * Every free text of the draft — including the declared surfaces — is checked against the hidden-character table
 * ({@link LedgerTextCheck}, the hidden-character table with no exception) before one byte is written; a text carrying
 * one is refused naming its field and position.
 *
 * @since 0.1
 */
public final class DecompositionDraftStore {

    /** The name of the draft document below the epic's machine directory. */
    public static final String FILE_NAME = "decomposition.json";

    /** The durable counter of the last revision a draft of the epic held, below the epic's machine directory. */
    public static final String REVISION_FILE_NAME = "decomposition-revision";

    /**
     * The SHA-256 of the last deleted draft document, below the epic's machine directory, and, on a second line when
     * the commit supplied one, the SHA-256 of the ledger it left.
     */
    public static final String COMMITTED_FILE_NAME = "decomposition-committed";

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
     * Writes the draft in one scope transaction on the epic lock at the revision after the one the write names.
     *
     * @param draft    the draft to write; its revision is replaced by the assigned one
     * @param revision the revision the write was made on; 0 for the first write of a draft
     * @return the draft as written, at its assigned revision
     * @throws SettingsConflict        if the stored draft holds another revision than {@code revision}, carrying the
     *                                 current revision and the current draft
     * @throws IllegalArgumentException if a free text of the draft holds a hidden character
     * @throws UncheckedIOException     if the directory or the journal cannot be written
     */
    public DecompositionDraft write(DecompositionDraft draft, long revision) {
        Objects.requireNonNull(draft, "draft");
        requireNoHiddenCharacters(draft);
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(scope.lockKey());
            recover(transaction);
            var current = readStored();
            var lastIssued = lastIssuedRevision();
            var currentRevision = current.map(DecompositionDraft::revision).orElse(lastIssued);
            if (currentRevision != revision) {
                throw new SettingsConflict(store(), revision, currentRevision, current.orElse(null));
            }
            var next = nextRevision(Math.max(currentRevision, lastIssued));
            var written = withRevision(draft, next);
            ensureDirectory();
            var scopeTransaction = ScopeTransaction.open(transaction, scope, auditSink, clock);
            scopeTransaction.replace(FILE_NAME, DecompositionDraftCodec.write(written));
            scopeTransaction.replace(REVISION_FILE_NAME, Long.toString(next).getBytes(StandardCharsets.UTF_8));
            scopeTransaction.commit();
            return written;
        }
    }

    /**
     * @return the revision of the stored draft, or the durable last revision while no draft exists
     */
    public long currentRevision() {
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(scope.lockKey());
            recover(transaction);
            return readStored().map(DecompositionDraft::revision).orElseGet(this::lastIssuedRevision);
        }
    }

    /**
     * Recovers a pending journal of the epic scope under the transaction that already holds the epic lock, and refuses
     * while a journal stays open after recovery.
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
                    "the journal of the decomposition draft could not be rolled forward: " + violation.stores(), null);
        }
        if (Files.exists(scope.journalFile(), LinkOption.NOFOLLOW_LINKS)) {
            throw StoreRefusal.unreadable(scope.journalFile(), TransactionJournal.FORMAT_VERSION,
                    "the journal of the decomposition draft is still open after recovery", null);
        }
    }

    /**
     * @param draft an agreed decomposition draft
     * @return whether the last deletion of a draft deleted exactly this draft's document
     */
    public boolean committedMatches(DecompositionDraft draft) {
        Objects.requireNonNull(draft, "draft");
        var file = committedFile();
        try {
            if (!Files.exists(file)) {
                return false;
            }
            var lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            return !lines.isEmpty() && lines.getFirst().trim()
                    .equals(StoreDigest.of(DecompositionDraftCodec.write(draft)).sha256());
        } catch (IOException e) {
            throw new UncheckedIOException("The committed decomposition draft marker cannot be read: " + file, e);
        }
    }

    /**
     * @param draft        an agreed decomposition draft
     * @param ledgerDigest the SHA-256 of the ledger the commit left
     * @return whether the last deletion deleted exactly this draft's document and left exactly that ledger
     */
    public boolean committedMatches(DecompositionDraft draft, String ledgerDigest) {
        Objects.requireNonNull(draft, "draft");
        Objects.requireNonNull(ledgerDigest, "ledgerDigest");
        var file = committedFile();
        try {
            if (!Files.exists(file)) {
                return false;
            }
            var lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            return lines.size() == 2
                    && lines.getFirst().trim()
                    .equals(StoreDigest.of(DecompositionDraftCodec.write(draft)).sha256())
                    && lines.get(1).trim().equals(ledgerDigest);
        } catch (IOException e) {
            throw new UncheckedIOException("The committed decomposition draft marker cannot be read: " + file, e);
        }
    }

    private Path committedFile() {
        return scope.pathBase().resolve(COMMITTED_FILE_NAME).toAbsolutePath().normalize();
    }

    private Optional<DecompositionDraft> readStored() {
        return StoreSnapshot.read(store()).content()
                .map(document -> DecompositionDraftCodec.read(store(), document));
    }

    private long lastIssuedRevision() {
        var file = scope.pathBase().resolve(REVISION_FILE_NAME).toAbsolutePath().normalize();
        try {
            if (!Files.exists(file)) {
                return 0L;
            }
            var text = Files.readString(file, StandardCharsets.UTF_8).trim();
            var value = Long.parseLong(text);
            if (value < 0) {
                throw StoreRefusal.unreadable(file, DecompositionDraft.FORMAT_VERSION,
                        "the revision counter is negative: " + value, null);
            }
            return value;
        } catch (IOException e) {
            throw new UncheckedIOException("The decomposition draft revision counter cannot be read: " + file, e);
        } catch (NumberFormatException e) {
            throw StoreRefusal.unreadable(file, DecompositionDraft.FORMAT_VERSION,
                    "the revision counter is unreadable", e);
        }
    }

    private static long nextRevision(long current) {
        try {
            return Math.addExact(current, 1L);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("'revision' cannot advance beyond " + current, e);
        }
    }

    private static DecompositionDraft withRevision(DecompositionDraft draft, long revision) {
        return DecompositionDraft.builder()
                .formatVersion(draft.formatVersion())
                .revision(revision)
                .run(draft.run())
                .instruction(draft.instruction())
                .intent(draft.intent())
                .rows(draft.rows())
                .sections(draft.sections())
                .workstreams(draft.workstreams())
                .dropped(draft.dropped())
                .operatorDropped(draft.operatorDropped())
                .updatedAt(draft.updatedAt())
                .build();
    }

    /**
     * Deletes the draft in one scope transaction on the epic lock, after the ledger write.
     *
     * @return whether a draft existed and was deleted
     * @throws UncheckedIOException if the transaction cannot be written
     */
    public boolean delete() {
        return delete(null);
    }

    /**
     * Deletes the draft in one scope transaction on the epic lock and records the ledger digest beside the draft's
     * own digest, so a repeated commit can verify the exact ledger it left.
     *
     * @param ledgerDigest the SHA-256 of the ledger left, or {@code null} to record the draft digest alone
     * @return whether a draft existed and was deleted
     * @throws UncheckedIOException if the transaction cannot be written
     */
    public boolean delete(@Nullable String ledgerDigest) {
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(scope.lockKey());
            recover(transaction);
            if (!exists()) {
                return false;
            }
            final byte[] document;
            try {
                document = Files.readAllBytes(store());
            } catch (IOException e) {
                throw new UncheckedIOException("The decomposition draft cannot be read for deletion: " + store(), e);
            }
            ensureDirectory();
            var scopeTransaction = ScopeTransaction.open(transaction, scope, auditSink, clock);
            var marker = StoreDigest.of(document).sha256()
                    + (ledgerDigest == null ? "" : "\n" + ledgerDigest);
            scopeTransaction.replace(COMMITTED_FILE_NAME, marker.getBytes(StandardCharsets.UTF_8));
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
            throw new UncheckedIOException("Decomposition draft existence cannot be read: " + store(), e);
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
        LedgerTextCheck.requireClean(field, value);
    }
}
