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
 * The plan mailbox {@code mcp/mailbox.jsonl} of the per-project machine store (Store Schemas § Epic Inbox &amp; Plan
 * Mailbox Records, Model Work § Plan Mailbox): the epic → plan channel, with the same append-only event model and
 * store-assigned identities as the epic inbox.
 * <p>
 * The mailbox takes the plan directory — {@code projects/<project_id>/plans/<plan_id>/} of the per-project machine store
 * — the epic's lock and the mailbox's own leaf lock ({@link LockKey#mailbox}). An epic's append is one transaction that
 * takes the epic lock, then the mailbox leaf lock, reads the last {@code message_id} and appends one line; the plan's
 * {@code consumed} event is one transaction on the leaf lock alone. The two locks are distinct files, and the leaf
 * lock's OS lock is taken on the sidecar {@code mcp/mailbox.jsonl.lock} beside the mailbox, so an append and a repair of
 * the mailbox do not release the lock held on its sidecar (ADR {@code doc/adr/core-store/068}; the guard of
 * {@code PM-WATCH-DISP-26}). The read takes no lock ({@link MessageLog#fold()}).
 *
 * @since 0.1
 */
public final class PlanMailbox {

    /** The name of the mailbox log below the plan directory's {@code mcp} directory. */
    public static final String FILE_NAME = "mailbox.jsonl";

    /** The name of the plan's machine-store directory. */
    public static final String MCP_DIRECTORY = "mcp";

    private final JsonlStoreFile storeFile;
    private final LockKey epicLock;
    private final MessageLog log;
    private final LockManager lockManager;

    /**
     * @param planDirectory the plan's directory in the per-project machine store
     * @param epicLock      the epic's lock key
     * @param mailboxLock   the mailbox's leaf lock key, naming the mailbox file
     * @param lockManager   the lock manager of the runtime
     * @throws IllegalArgumentException if the epic key is not an epic lock, or the mailbox key is not the leaf of the
     *                                  mailbox file
     */
    public PlanMailbox(Path planDirectory, LockKey epicLock, LockKey mailboxLock, LockManager lockManager) {
        Objects.requireNonNull(planDirectory, "planDirectory");
        Objects.requireNonNull(epicLock, "epicLock");
        Objects.requireNonNull(mailboxLock, "mailboxLock");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        if (epicLock.level() != LockLevel.EPIC) {
            throw new IllegalArgumentException("The mailbox's epic lock is an epic lock: " + epicLock.lockFile());
        }
        var file = planDirectory.resolve(MCP_DIRECTORY).resolve(FILE_NAME).toAbsolutePath().normalize();
        if (mailboxLock.level() != LockLevel.LEAF || !mailboxLock.lockFile().equals(file)) {
            throw new IllegalArgumentException("The mailbox is guarded by its own leaf lock: " + file);
        }
        this.epicLock = epicLock;
        this.storeFile = new JsonlStoreFile(file, mailboxLock);
        this.log = new MessageLog(storeFile, MessageLog.Direction.MAILBOX);
    }

    /** @return the mailbox file, absolute and normalized */
    public Path store() {
        return storeFile.store();
    }

    /**
     * @return the fold of the mailbox as it is at the moment of the read; no lock is taken and nothing is repaired
     */
    public MessageLog.Fold fold() {
        return log.fold();
    }

    /**
     * Appends a {@code message} event from the epic: the transaction takes the epic lock, then the mailbox leaf lock, and
     * the store allocates the {@code message_id}.
     *
     * @param auditSink where the record of a tail repair is handed over
     * @param at        when the message was sent
     * @param sender    the epic; a mailbox message is sent by its owning epic
     * @param kind       the message's kind
     * @param summary   the one-line summary
     * @param body      the body, or {@code null}
     * @param payload   the raw JSON object of a kind-specific payload, or {@code null}
     * @return the event as it was written, with the allocated {@code message_id}
     * @throws IllegalArgumentException if the sender is not the epic
     * @throws UncheckedIOException     if the mailbox cannot be created, read or appended to
     * @throws InternalFaultException   if the locks must not be acquired in this order by the transaction
     */
    public MessageEvent appendMessage(AuditSink auditSink, Instant at, MessageEvent.Sender sender,
            MessageEvent.Kind kind, String summary, @Nullable String body, @Nullable String payload) {
        Objects.requireNonNull(sender, "sender");
        if (sender.scope() != MessageEvent.Scope.EPIC) {
            throw new IllegalArgumentException("A mailbox message is sent by the epic: " + sender.scope().wireName());
        }
        ensureDirectory();
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(epicLock);
            transaction.acquire(storeFile.lockKey());
            return log.appendMessage(transaction, auditSink, at, sender, kind, summary, body, payload);
        }
    }

    /**
     * Appends the plan's {@code consumed} event for a message: the transaction takes the mailbox leaf lock alone.
     *
     * @param auditSink where the record of a tail repair is handed over
     * @param event     the {@code consumed} event; its {@code message_id} names the message
     * @throws IllegalArgumentException if the event is not a {@code consumed} event or references no readable message
     * @throws IllegalStateException    if the message's fold is terminal
     * @throws UncheckedIOException     if the mailbox cannot be created, read or appended to
     * @throws InternalFaultException   if the lock of the mailbox must not be acquired by the transaction
     */
    public void appendConsumed(AuditSink auditSink, MessageEvent event) {
        Objects.requireNonNull(event, "event");
        if (event.event() != MessageEvent.Event.CONSUMED) {
            throw new IllegalArgumentException("The plan appends a consumed event: " + event.event().wireName());
        }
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
            throw new UncheckedIOException("Mailbox directory cannot be created: " + directory, e);
        }
    }
}
