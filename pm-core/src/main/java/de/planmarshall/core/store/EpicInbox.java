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
import java.time.Instant;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.LockManager;

/**
 * The epic inbox {@code inbox.jsonl} of the git-tracked epic ledger (Store Schemas § Epic Inbox &amp; Plan Mailbox
 * Records): the strictly append-only event log from plans, from other epics and from the server's operator acts.
 * <p>
 * The inbox takes the epic's ledger directory — the directory {@code epics/<epic_id>/} of the shared epic worktree — and
 * the epic's lock ({@link LockKey#epic}); resolving the directory is the epic ledger resolution seam, which is the
 * consumer's. An append is one transaction on the epic lock that allocates the message's identity, checks it against the
 * fold and appends one line through {@link JsonlStoreFile}; the read takes no lock
 * ({@link MessageLog#fold()}). The lock is not released by a channel of the inbox: a non-leaf key has its lock file
 * elsewhere than the store (ADR {@code doc/adr/core-store/068}), which settles Wa26 for the epic key.
 *
 * @since 0.1
 */
public final class EpicInbox {

    /** The name of the inbox log below the epic's ledger directory. */
    public static final String FILE_NAME = "inbox.jsonl";

    private final JsonlStoreFile storeFile;
    private final MessageLog log;
    private final LockManager lockManager;

    /**
     * @param ledgerDirectory the epic's ledger directory, {@code epics/<epic_id>/} of the shared epic worktree
     * @param epicLock        the epic's lock key
     * @param lockManager     the lock manager of the runtime
     * @throws IllegalArgumentException if the key is not an epic lock
     */
    public EpicInbox(Path ledgerDirectory, LockKey epicLock, LockManager lockManager) {
        Objects.requireNonNull(ledgerDirectory, "ledgerDirectory");
        Objects.requireNonNull(epicLock, "epicLock");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        if (epicLock.level() != LockLevel.EPIC) {
            throw new IllegalArgumentException("The epic inbox is guarded by the epic lock: " + epicLock.lockFile());
        }
        this.storeFile = new JsonlStoreFile(ledgerDirectory.resolve(FILE_NAME), epicLock);
        this.log = new MessageLog(storeFile, MessageLog.Direction.INBOX);
    }

    /** @return the inbox file, absolute and normalized */
    public Path store() {
        return storeFile.store();
    }

    /**
     * @return the fold of the inbox as it is at the moment of the read; no lock is taken and nothing is repaired
     */
    public MessageLog.Fold fold() {
        return log.fold();
    }

    /**
     * Appends a {@code message} event under the epic lock. The store allocates the {@code message_id}.
     *
     * @param auditSink where the record of a tail repair is handed over
     * @param at        when the message was sent
     * @param sender    who sent it
     * @param kind      the message's kind
     * @param summary   the one-line summary
     * @param body      the body, or {@code null}
     * @param payload   the raw JSON object of a kind-specific payload, or {@code null}
     * @return the event as it was written, with the allocated {@code message_id}
     * @throws UncheckedIOException   if the inbox cannot be read or appended to
     * @throws InternalFaultException if the lock of the inbox must not be acquired by the transaction
     */
    public MessageEvent appendMessage(AuditSink auditSink, Instant at, MessageEvent.Sender sender,
            MessageEvent.Kind kind, String summary, @Nullable String body, @Nullable String payload) {
        ensureDirectory();
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(storeFile.lockKey());
            return log.appendMessage(transaction, auditSink, at, sender, kind, summary, body, payload);
        }
    }

    /**
     * Appends a transition event under the epic lock, after checking it against the fold of its message.
     *
     * @param auditSink where the record of a tail repair is handed over
     * @param event     the transition; its {@code message_id} names the message it references
     * @throws IllegalArgumentException if the event references no readable message or belongs to the other vocabulary
     * @throws IllegalStateException    if the message's fold is terminal
     * @throws UncheckedIOException     if the inbox cannot be read or appended to
     * @throws InternalFaultException   if the lock of the inbox must not be acquired by the transaction
     */
    public void appendTransition(AuditSink auditSink, MessageEvent event) {
        ensureDirectory();
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(storeFile.lockKey());
            log.appendTransition(transaction, auditSink, event);
        }
    }

    private void ensureDirectory() {
        var directory = storeFile.store().getParent();
        try {
            Files.createDirectories(directory);
        } catch (IOException e) {
            throw new UncheckedIOException("Epic ledger directory cannot be created: " + directory, e);
        }
    }
}
