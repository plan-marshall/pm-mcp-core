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
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.EpicRegisterItem.Origin;
import de.planmarshall.core.store.EpicRegisterItem.Register;
import de.planmarshall.core.store.EpicRegisterItem.State;
import de.planmarshall.core.store.EpicRegisterItem.Trigger;
import de.planmarshall.core.store.JsonlStoreFile.Accepted;
import de.planmarshall.core.store.JsonlStoreFile.Refused;

/**
 * The writer and reader of an epic's findings and watches registers {@code register.jsonl} of the git-tracked epic ledger
 * (Store Schemas § Findings and Watches Registers, § Epic Ledger Records).
 * <p>
 * The store takes the epic's ledger directory — the directory {@code epics/<epic_id>/} of the shared epic worktree — and
 * the epic's lock ({@link LockKey#epic}); resolving the directory is the epic ledger resolution seam, which is the
 * consumer's. An append is one transaction on the epic lock that writes one line through {@link JsonlStoreFile}:
 * {@link #open} allocates the next {@code item_id} through {@link EpicLedgerIds}, and {@link #change} appends the full
 * record of an existing item again. The current record of an item is the last readable line with its {@code item_id};
 * {@link #current()} and {@link #openFindings()} take no lock.
 * <p>
 * The writer refuses a change of an unknown {@code item_id}, a change that does not keep the item's identity (its
 * {@code item_id} and {@code opened_at}), and a record whose state the register's rules forbid; the record's own
 * constructor holds those rules, so no such record exists to append. Keeping an item as a finding or moving it to the
 * watches is a new record with the other {@code register} (ADR {@code doc/adr/core-store/103}).
 *
 * @since 0.1
 */
public final class EpicRegisterStore {

    /** The name of the register log below the epic's ledger directory. */
    public static final String FILE_NAME = "register.jsonl";

    private final JsonlStoreFile storeFile;
    private final LockManager lockManager;

    /**
     * @param ledgerDirectory the epic's ledger directory, {@code epics/<epic_id>/} of the shared epic worktree
     * @param epicLock        the epic's lock key
     * @param lockManager     the lock manager of the runtime
     * @throws IllegalArgumentException if the key is not an epic lock
     */
    public EpicRegisterStore(Path ledgerDirectory, LockKey epicLock, LockManager lockManager) {
        Objects.requireNonNull(ledgerDirectory, "ledgerDirectory");
        Objects.requireNonNull(epicLock, "epicLock");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        if (epicLock.level() != LockLevel.EPIC) {
            throw new IllegalArgumentException("The register is guarded by the epic lock: " + epicLock.lockFile());
        }
        this.storeFile = new JsonlStoreFile(ledgerDirectory.resolve(FILE_NAME), epicLock);
    }

    /** @return the register file, absolute and normalized */
    public Path store() {
        return storeFile.store();
    }

    /**
     * Opens an item in the state {@code open} under the epic lock. The store allocates the {@code item_id}; the caller
     * supplies none.
     *
     * @param register  the register the item is kept in
     * @param statement the item's statement, 1 to 2000 characters
     * @param rules     the rules the item bears on, each 1 to 512 characters
     * @param origin    what opened the item
     * @param trigger   the watch's trigger; {@code null} for a finding and set for a watch
     * @param at        when the item was opened
     * @param auditSink where the record of a tail repair is handed over
     * @return the item as it was written, with the allocated {@code item_id}
     * @throws IllegalArgumentException if the record's cross-member rules are broken
     * @throws IllegalStateException    if the register holds an id too large for the next identity
     * @throws UncheckedIOException     if the register cannot be created, read or appended to
     * @throws InternalFaultException   if the lock of the register must not be acquired by the transaction
     */
    public EpicRegisterItem open(Register register, String statement, List<String> rules, Origin origin,
            @Nullable Trigger trigger, Instant at, AuditSink auditSink) {
        Objects.requireNonNull(at, "at");
        ensureDirectory();
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(storeFile.lockKey());
            var item = EpicRegisterItem.builder()
                    .formatVersion(EpicRegisterItem.FORMAT_VERSION)
                    .itemId(EpicLedgerIds.nextItemId(storeFile))
                    .register(register)
                    .statement(statement)
                    .rules(rules)
                    .origin(origin)
                    .state(State.OPEN)
                    .trigger(trigger)
                    .openedAt(at)
                    .updatedAt(at)
                    .build();
            storeFile.append(transaction, WaiverLog.line(EpicRegisterItemCodec.write(item)), auditSink);
            return item;
        }
    }

    /**
     * Appends the full record of an existing item again under the epic lock.
     *
     * @param item      the item's new current record
     * @param auditSink where the record of a tail repair is handed over
     * @throws IllegalArgumentException if the item is unknown, or the change does not keep its identity
     * @throws UncheckedIOException     if the register cannot be read or appended to
     * @throws InternalFaultException   if the lock of the register must not be acquired by the transaction
     */
    public void change(EpicRegisterItem item, AuditSink auditSink) {
        Objects.requireNonNull(item, "item");
        ensureDirectory();
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(storeFile.lockKey());
            var current = current(storeFile.read(transaction)).current(item.itemId())
                    .orElseThrow(() -> new IllegalArgumentException("The register item is unknown: " + item.itemId()));
            requireIdentity(current, item);
            storeFile.append(transaction, WaiverLog.line(EpicRegisterItemCodec.write(item)), auditSink);
        }
    }

    /**
     * Reads the registers without a lock: every item at its last readable line, in the order of its first line, and the
     * refused lines with their line numbers. Nothing is repaired.
     *
     * @return the current records and the refused lines
     * @throws UncheckedIOException if the register exists and cannot be read
     */
    public Listing current() {
        if (!Files.exists(storeFile.store(), LinkOption.NOFOLLOW_LINKS)) {
            return new Listing(List.of(), List.of());
        }
        return current(storeFile.snapshot());
    }

    /**
     * @return the open findings, in the order of their first line; every kept, dropped and promoted item and every watch
     *         is not among them
     * @throws UncheckedIOException if the register exists and cannot be read
     */
    public List<EpicRegisterItem> openFindings() {
        return current().openFindings();
    }

    /**
     * @param itemId an item
     * @return the item's current record; empty if the register holds no readable line with its id
     * @throws UncheckedIOException if the register exists and cannot be read
     */
    public Optional<EpicRegisterItem> item(String itemId) {
        return current().current(itemId);
    }

    private static void requireIdentity(EpicRegisterItem current, EpicRegisterItem change) {
        if (!current.itemId().equals(change.itemId()) || !current.openedAt().equals(change.openedAt())) {
            throw new IllegalArgumentException("A change keeps the item's identity: " + change.itemId());
        }
    }

    private Listing current(JsonlStoreFile.Content content) {
        var entries = content.decode(EpicRegisterItem.FORMAT_VERSION,
                line -> EpicRegisterItemCodec.read(storeFile.store(), line));
        var items = new LinkedHashMap<String, EpicRegisterItem>();
        var refused = new ArrayList<Refused<EpicRegisterItem>>();
        for (var entry : entries) {
            if (entry instanceof Refused<EpicRegisterItem> refusedLine) {
                refused.add(refusedLine);
            } else {
                var item = ((Accepted<EpicRegisterItem>) entry).value();
                items.put(item.itemId(), item);
            }
        }
        return new Listing(List.copyOf(items.values()), refused);
    }

    private void ensureDirectory() {
        var directory = storeFile.store().getParent();
        try {
            Files.createDirectories(directory);
        } catch (IOException e) {
            throw new UncheckedIOException("Epic ledger directory cannot be created: " + directory, e);
        }
    }

    /**
     * What a read of the registers found.
     *
     * @param items   every item at its last readable line, in the order of its first line
     * @param refused the refused lines, in the order of the log
     * @since 0.1
     */
    public record Listing(List<EpicRegisterItem> items, List<Refused<EpicRegisterItem>> refused) {

        /** @throws NullPointerException if a value is {@code null} */
        public Listing {
            items = List.copyOf(Objects.requireNonNull(items, "items"));
            refused = List.copyOf(Objects.requireNonNull(refused, "refused"));
        }

        /**
         * @param itemId an item
         * @return the item's current record; empty if the register holds no readable line with its id
         */
        public Optional<EpicRegisterItem> current(String itemId) {
            Objects.requireNonNull(itemId, "itemId");
            return items.stream().filter(item -> item.itemId().equals(itemId)).findFirst();
        }

        /**
         * @return the open findings of this snapshot, in the order of their first line; every kept, dropped and
         *         promoted item and every watch is not among them
         */
        public List<EpicRegisterItem> openFindings() {
            return items.stream()
                    .filter(item -> item.register() == Register.FINDINGS && item.state() == State.OPEN).toList();
        }
    }
}
