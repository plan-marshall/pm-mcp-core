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
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.LockManager;

/**
 * The landing store {@code landings.jsonl} of the git-tracked epic ledger (Store Schemas § Landing Record): one landing
 * record per {@code plan_id}, appended and never rewritten.
 * <p>
 * The store takes the epic's ledger directory — the directory {@code epics/<epic_id>/} of the shared epic worktree — and
 * the epic's lock ({@link LockKey#epic}); resolving the directory is the epic ledger resolution seam, which is the
 * consumer's. An append is one transaction on the epic lock: it refuses a plan the store already records, refuses a
 * record the strict codec ({@link LandingRecordCodec}) refuses, and appends the record's line through
 * {@link JsonlStoreFile}. {@link #find(String)} and {@link #contains(String)} take no lock and answer three-valued: a
 * readable record is found, no readable record with no unreadable complete line is absent, and a plan not found among
 * the readable records while the listing names an unreadable complete line is indeterminate, never absent.
 * {@link #list()} names an unreadable line with its number while the other records stay readable; a torn tail is
 * ignored.
 * <p>
 * Two landings of one plan are never two records: the second append is refused, because a correction is an
 * {@code annotation} event in the epic inbox, never a rewrite of the record. An append is refused as well when the
 * store cannot establish the plan's presence because it holds an unreadable line; nothing is written then.
 *
 * @since 0.1
 */
public final class LandingStore {

    /** The name of the landing store below the epic's ledger directory. */
    public static final String FILE_NAME = "landings.jsonl";

    private final JsonlStoreFile storeFile;
    private final LockManager lockManager;

    /**
     * @param ledgerDirectory the epic's ledger directory, {@code epics/<epic_id>/} of the shared epic worktree
     * @param epicLock        the epic's lock key
     * @param lockManager     the lock manager of the runtime
     * @throws IllegalArgumentException if the key is not an epic lock
     */
    public LandingStore(Path ledgerDirectory, LockKey epicLock, LockManager lockManager) {
        Objects.requireNonNull(ledgerDirectory, "ledgerDirectory");
        Objects.requireNonNull(epicLock, "epicLock");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        if (epicLock.level() != LockLevel.EPIC) {
            throw new IllegalArgumentException("The landing store is guarded by the epic lock: " + epicLock.lockFile());
        }
        this.storeFile = new JsonlStoreFile(ledgerDirectory.resolve(FILE_NAME), epicLock);
    }

    /** @return the store file, absolute and normalized */
    public Path store() {
        return storeFile.store();
    }

    /**
     * Appends one landing record under the epic lock.
     *
     * @param auditSink where the record of a tail repair is handed over
     * @param record    the record
     * @return the record as it was written
     * @throws IllegalStateException  if the store already records a landing of this plan, or cannot establish whether it
     *                                does because an unreadable complete line makes the presence indeterminate; nothing
     *                                is written then
     * @throws StoreRefusal           if the strict codec refuses the record; nothing is written then
     * @throws UncheckedIOException   if the store cannot be read or appended to
     * @throws InternalFaultException if the lock of the store must not be acquired by the transaction
     */
    public LandingRecord append(AuditSink auditSink, LandingRecord landing) {
        Objects.requireNonNull(landing, "landing");
        requireAcceptable(landing);
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(storeFile.lockKey());
            if (find(landing.planId()).isPresent()) {
                throw new IllegalStateException("The plan already has a landing record: " + landing.planId());
            }
            storeFile.append(transaction, WaiverLog.line(LandingRecordCodec.write(landing)), auditSink);
            return landing;
        }
    }

    /**
     * Answers whether the store records a landing of the plan, three-valued through the exception: {@code true} for a
     * readable record, {@code false} when the store holds no unreadable complete line and no readable record of the
     * plan, and {@link #find(String)}'s {@link IllegalStateException} when the presence is indeterminate; no lock is
     * taken.
     *
     * @param planId a plan
     * @return whether the store records a landing of the plan
     * @throws IllegalStateException if the store names an unreadable complete line and holds no readable record of the
     *                               plan; the refusal names the plan and the unreadable line
     */
    public boolean contains(String planId) {
        return find(planId).isPresent();
    }

    /**
     * Answers the plan's landing record three-valued through the exception: present for a readable record, empty when
     * the store holds no unreadable complete line and no readable record of the plan, and an
     * {@link IllegalStateException} naming the plan and the unreadable line when the listing names an unreadable
     * complete line and no readable record of the plan exists — the presence is indeterminate, never absent. A
     * readable record of the plan answers present even beside an unreadable line of another plan. No lock is taken.
     *
     * @param planId a plan
     * @return the plan's landing record; empty when the store holds no unreadable line and records no landing of the
     *         plan
     * @throws IllegalStateException if the store names an unreadable complete line and holds no readable record of the
     *                               plan; the refusal names the plan and the unreadable line
     */
    public Optional<LandingRecord> find(String planId) {
        Objects.requireNonNull(planId, "planId");
        var listing = list();
        var found = listing.records().stream().filter(landing -> landing.planId().equals(planId)).findFirst();
        if (found.isPresent()) {
            return found;
        }
        if (!listing.unreadable().isEmpty()) {
            var line = listing.unreadable().getFirst();
            throw new IllegalStateException(
                    "The landing presence of plan '%s' is indeterminate: unreadable line %d (%s)"
                            .formatted(planId, line.line(), line.reason()));
        }
        return Optional.empty();
    }

    /**
     * Lists the store without a lock. A torn tail is ignored; an unreadable complete line is named with its number and
     * the other records stay readable.
     *
     * @return the readable records in the order of the store, and the unreadable lines
     * @throws UncheckedIOException if the store exists and cannot be read
     */
    public Listing list() {
        var content = content();
        var records = new ArrayList<LandingRecord>();
        var unreadable = new ArrayList<Unreadable>();
        for (var line : content.lines()) {
            try {
                records.add(LandingRecordCodec.read(storeFile.store(), line.content()));
            } catch (StoreRefusal refusal) {
                unreadable.add(new Unreadable(line.number(), String.valueOf(refusal.getMessage())));
            }
        }
        return new Listing(records, unreadable);
    }

    /** The record must be one the strict codec accepts, so nothing the codec refuses reaches the store. */
    private void requireAcceptable(LandingRecord landing) {
        LandingRecordCodec.read(storeFile.store(), LandingRecordCodec.write(landing));
    }

    /**
     * @return the store's complete lines and a torn tail, read without a lock; the delivery's read-back decides on it
     */
    JsonlStoreFile.Content content() {
        return storeFile.snapshot();
    }

    /**
     * One unreadable line of the store.
     *
     * @param line   the line number, counted from 1
     * @param reason what the strict codec refused, naming the store
     * @since 0.1
     */
    public record Unreadable(long line, String reason) {

        /** @throws NullPointerException if the reason is {@code null} */
        public Unreadable {
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * What a lock-free listing found.
     *
     * @param records   the readable records, in the order of the store
     * @param unreadable the unreadable lines, in the order of the store
     * @since 0.1
     */
    public record Listing(List<LandingRecord> records, List<Unreadable> unreadable) {

        /** @throws NullPointerException if a value is {@code null} */
        public Listing {
            records = List.copyOf(Objects.requireNonNull(records, "records"));
            unreadable = List.copyOf(Objects.requireNonNull(unreadable, "unreadable"));
        }
    }
}
