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

import static de.planmarshall.runtime.kit.KitRegistry.ShippedState.REPLACED;

import java.io.IOException;
import java.io.Serial;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.SettingsConflict;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.AtomicStoreFile;
import de.planmarshall.core.store.StoreRefusal;

/**
 * The machine's kit registry, {@code kit/registry.json} under {@code locks/kit.lock} (PM-SKILL-6). An operator's
 * confirmed act changes most of it, {@code kit check} writes {@code update_available} for a newer release with a pin
 * through {@link #changeStatus}, and a read, comparison or start that refuses an item writes the status {@code
 * refused} through {@link #refuse}. A change that names a {@code revision} keeps the first one winning: a later one
 * against an older revision is refused with a {@link SettingsConflict} carrying the current document; a refusal
 * re-reads after a conflict and writes only while its predicate accepts the entry.
 * <p>
 * The store knows neither the projects nor the credentials. Who uses an item comes from {@link KitItemUsers}, and a
 * removal returns the key of the server's credential, which its caller deletes; the files of a skill are its caller's too.
 *
 * @since 0.1
 */
public final class KitRegistryStore {

    /** The name of the file in the kit directory. */
    public static final String FILE_NAME = "registry.json";

    private final KitDocumentFile<KitRegistryCodec.Document> file;
    private final ShippedItems shippedItems;
    private final KitItemUsers users;

    /**
     * What a removal did.
     *
     * @param item     the removed item
     * @param registry the registry after the removal
     * @since 0.1
     */
    public record Removed(KitItemRecord item, KitRegistry registry) {

        /**
         * @return the credential key that belongs to the removed server and that the caller deletes, also where the
         *         server is called without a credential now and an earlier entry left one; empty for a skill
         */
        public Optional<String> credentialKey() {
            return item.ownedCredentialKey();
        }
    }

    /**
     * @param storeFile    the registry's file with the key of the kit's lock
     * @param lockManager  the lock manager of the runtime
     * @param shippedItems the items of the release
     * @param users        the projects and epics that have an item switched on
     * @throws IllegalArgumentException if another lock guards the file
     */
    public KitRegistryStore(AtomicStoreFile storeFile, LockManager lockManager, ShippedItems shippedItems,
            KitItemUsers users) {
        this.file = new KitDocumentFile<>(storeFile, lockManager, new KitDocumentFile.Format<>(KitRegistryCodec::read,
                KitRegistryCodec::write, KitRegistryCodec.Document::revision), KitRegistryCodec.Document.empty());
        this.shippedItems = Objects.requireNonNull(shippedItems, "shippedItems");
        this.users = Objects.requireNonNull(users, "users");
    }

    /**
     * @param base the base directory of the runtime
     * @return the registry's file with the key of the kit's lock
     */
    public static AtomicStoreFile file(Path base) {
        return KitDocumentFile.file(base, FILE_NAME);
    }

    /**
     * Reads the registry without a lock and lays the items of the release over it.
     *
     * @return the registry; at revision 0 with the shipped items alone if there is no document
     * @throws StoreRefusal         if the document is unreadable, in another format version or holds a broken item
     * @throws UncheckedIOException if the document exists and cannot be read
     */
    public KitRegistry read() {
        return KitRegistry.of(file.read(), shippedItems.items());
    }

    /**
     * Records an item the operator confirmed. A decision about a shipped item of the id that the release no longer has is
     * dropped with it.
     *
     * @param item     the item
     * @param revision the revision the operator saw
     * @return the registry as it was written
     * @throws KitStoreRefusal  {@code name_taken} if a shipped or a registered item has the id
     * @throws SettingsConflict if the document holds another revision
     */
    public KitRegistry add(KitItemRecord item, long revision) {
        Objects.requireNonNull(item, "item");
        return change(revision, registry -> {
            if (registry.isShipped(item.id()) || registry.registered().containsKey(item.id())) {
                throw nameTaken(item.id());
            }
            // An entry of the id that is left here belongs to an item the release no longer ships.
            var shipped = new HashMap<>(registry.document().shipped());
            shipped.remove(item.id());
            var items = new HashMap<>(registry.registered());
            items.put(item.id(), item);
            return next(registry, items, shipped);
        });
    }

    /**
     * Replaces a registered item by the one the operator confirmed on its update.
     *
     * @param item     the item at its new pin
     * @param revision the revision the operator saw
     * @return the registry as it was written
     * @throws KitStoreRefusal  {@code item_unknown} if the id is not registered, {@code name_taken} if an item of
     *                          another kind has it, {@code replacement_invalid} if the item replaces a shipped one and
     *                          no longer can
     * @throws SettingsConflict if the document holds another revision
     */
    public KitRegistry update(KitItemRecord item, long revision) {
        Objects.requireNonNull(item, "item");
        return change(revision, registry -> {
            if (registered(registry, item.id()).kind() != item.kind()) {
                throw nameTaken(item.id());
            }
            return withReplacing(registry, item);
        });
    }

    /**
     * Changes the status of a registered item and nothing else.
     *
     * @param id       the item
     * @param status   its new status
     * @param revision the revision the operator saw
     * @return the registry as it was written
     * @throws KitStoreRefusal     {@code item_unknown} if the id is not registered
     * @throws KitRefusal          if the item cannot have the status
     * @throws SettingsConflict    if the document holds another revision
     * @throws IllegalArgumentException if the status is {@code refused}; a refusal is written through
     *                             {@link #refuse(String, String, Predicate)}
     */
    public KitRegistry changeStatus(String id, KitStatus status, long revision) {
        // The status-only operator path: a refusal is written through refuse(id, reason, stillChecked).
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(status, "status");
        if (status.state() == KitStatus.State.REFUSED) {
            throw new IllegalArgumentException("a refusal is written through refuse(id, reason, stillChecked)");
        }
        return change(revision, registry -> withReplacing(registry,
                registered(registry, id).toBuilder().status(status).build()));
    }

    /**
     * Restores an entry a failed confirmation wrote over, keeping the revision check and skipping the replacement
     * check: the entry restored may be a refused replacement that no ordinary update may write.
     *
     * @param item     the entry to restore
     * @param revision the revision the confirmation left
     * @return the registry as it was written
     * @throws SettingsConflict if the document holds another revision
     */
    KitRegistry restoreEntry(KitItemRecord item, long revision) {
        Objects.requireNonNull(item, "item");
        return change(revision, registry -> with(registry, item));
    }

    /**
     * Restores a shipped item's override a failed confirmation replaced, keeping the revision check and skipping the
     * replacement check: the replacement may be a refused item that no ordinary replace may name.
     *
     * @param override the override to restore
     * @param revision the revision the confirmation left
     * @return the registry as it was written
     * @throws NullPointerException if the override is {@code null}
     * @throws SettingsConflict if the document holds another revision
     */
    KitRegistry restoreOverride(ShippedOverride override, long revision) {
        Objects.requireNonNull(override, "override");
        return change(revision, registry -> {
            var shipped = new HashMap<>(registry.document().shipped());
            shipped.put(override.id(), override);
            return next(registry, registry.registered(), shipped);
        });
    }

    /**
     * Marks a registered item refused with the reason when it is still the entry the caller checked. A write that
     * meets another revision reads the registry again and applies the condition to the entry as it stands then; an
     * item that is refused already is not written again, so the revision stays.
     *
     * @param id           the item
     * @param reason       why the item is refused
     * @param stillChecked whether the entry is still the one that was checked
     * @return whether this call wrote the refusal
     * @throws NullPointerException if an argument is {@code null}
     */
    public boolean refuse(String id, String reason, Predicate<KitItemRecord> stillChecked) {
        return refuse(id, reason, stillChecked, null);
    }

    /**
     * Marks a registered item refused and owes an audit record with the refusal, written under the registry's lock
     * before the registry is replaced.
     *
     * @param id           the item
     * @param reason       why the item is refused
     * @param stillChecked whether the entry is still the one that was checked
     * @param owed         the record owed with the refusal, or {@code null}
     * @return whether this call wrote the refusal
     * @throws NullPointerException if a required argument is {@code null}
     */
    boolean refuse(String id, String reason, Predicate<KitItemRecord> stillChecked, @Nullable AuditEvent owed) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(stillChecked, "stillChecked");
        while (true) {
            var registry = read();
            var item = registry.registered().get(id);
            if (item == null || item.status().state() == KitStatus.State.REFUSED || !stillChecked.test(item)) {
                return false;
            }
            try {
                refuseChange(registry.revision(), id, reason, stillChecked, owed);
                return true;
            } catch (SettingsConflict _) {
                // another writer changed the registry meanwhile: read it again and judge the entry as it stands
            } catch (Unchanged _) {
                return false;
            }
        }
    }

    private void refuseChange(long revision, String id, String reason, Predicate<KitItemRecord> stillChecked,
            @Nullable AuditEvent owed) {
        if (owed == null) {
            change(revision, current -> refusedChange(current, id, reason, stillChecked));
        } else {
            change(revision, current -> refusedChange(current, id, reason, stillChecked),
                    transaction -> oweAudit(transaction, owed), this::commitOwedAudit, _ -> discardPreparedAudit());
        }
    }

    private static KitRegistryCodec.Document refusedChange(KitRegistry current, String id, String reason,
            Predicate<KitItemRecord> stillChecked) {
        var entry = registered(current, id);
        if (entry.status().state() == KitStatus.State.REFUSED || !stillChecked.test(entry)) {
            throw new Unchanged();
        }
        return with(current, entry.toBuilder().status(KitStatus.refused(reason)).build());
    }

    private void oweAudit(LockTransaction transaction, AuditEvent event) {
        file.preparedAuditIntent().write(transaction, List.of(event));
    }

    private void commitOwedAudit(LockTransaction transaction) {
        var prepared = file.preparedAuditIntent();
        if (!Files.exists(prepared.file())) {
            return;
        }
        var intent = file.auditIntent();
        var owed = new ArrayList<>(intent.read());
        appendUnique(owed, prepared.read());
        try {
            intent.write(transaction, owed);
            Files.deleteIfExists(prepared.file());
        } catch (IOException e) {
            throw new UncheckedIOException("Prepared audit intent cannot be committed: " + prepared.file(), e);
        }
    }

    private void discardPreparedAudit() {
        try {
            Files.deleteIfExists(file.preparedAuditIntent().file());
        } catch (IOException e) {
            throw new UncheckedIOException("Prepared audit intent cannot be removed: " + file.preparedAuditIntent().file(),
                    e);
        }
    }

    private void promotePreparedAudit(LockTransaction transaction) {
        var prepared = file.preparedAuditIntent();
        if (!Files.exists(prepared.file())) {
            return;
        }
        var registry = read();
        var committed = prepared.read().stream().filter(event -> refusalCommitted(registry, event)).toList();
        if (!committed.isEmpty()) {
            var intent = file.auditIntent();
            var owed = new ArrayList<>(intent.read());
            appendUnique(owed, committed);
            intent.write(transaction, owed);
        }
        try {
            Files.deleteIfExists(prepared.file());
        } catch (IOException e) {
            throw new UncheckedIOException("Prepared audit intent cannot be removed: " + prepared.file(), e);
        }
    }

    private static void appendUnique(List<AuditEvent> owed, List<AuditEvent> events) {
        for (var event : events) {
            var transactionId = event.details().get(AuditEvent.DETAIL_TRANSACTION_ID);
            if (transactionId == null || owed.stream().noneMatch(other -> transactionId
                    .equals(other.details().get(AuditEvent.DETAIL_TRANSACTION_ID)))) {
                owed.add(event);
            }
        }
    }

    /**
     * @return the intent file beside the registry that holds the audit records its refusals owe
     */
    Path auditIntentFile() {
        return file.auditIntent().file();
    }

    /**
     * Hands the audit records the registry's intent file owes over to the sink under the registry's lock.
     *
     * @param sink the audit sink
     * @return the records that were handed over, in their order; empty if none was owed or the sink refused the first
     * @throws NullPointerException if the sink is {@code null}
     */
    List<AuditEvent> deliverOwedAudit(AuditSink sink) {
        Objects.requireNonNull(sink, "sink");
        var delivered = new ArrayList<AuditEvent>();
        file.locked(transaction -> {
            promotePreparedAudit(transaction);
            var intent = file.auditIntent();
            var owed = intent.read();
            try {
                if (owed.isEmpty()) {
                    Files.deleteIfExists(intent.file());
                    return;
                }
                delivered.addAll(intent.handOver(transaction, owed, sink));
            } catch (IOException e) {
                throw new UncheckedIOException("Audit intent cannot be removed: " + intent.file(), e);
            }
        });
        return delivered;
    }

    /** Whether a refusal owed in the intent stands in the registry, so a write that failed before reporting did not owe it. */
    private boolean refusalCommitted(KitRegistry registry, AuditEvent event) {
        if (!AuditEvent.KIT_TOOLS_CHANGED.equals(event.event())) {
            return true;
        }
        var itemId = event.details().get(AuditEvent.DETAIL_ITEM_ID);
        if (!(itemId instanceof String id)) {
            return false;
        }
        var item = registry.registered().get(id);
        return item != null && item.status().state() == KitStatus.State.REFUSED
                && KitToolComparison.TOOLS_CHANGED.equals(item.status().reason());
    }

    /** Stops a change without writing the document. */
    private static final class Unchanged extends RuntimeException {

        @Serial
        private static final long serialVersionUID = 1L;

        Unchanged() {
            super(null, null, false, false);
        }
    }

    /**
     * Switches a shipped item off for the machine.
     *
     * @param shippedId the shipped item
     * @param revision  the revision the operator saw
     * @return the registry as it was written
     * @throws KitStoreRefusal  {@code item_unknown} if the release ships no such item, {@code name_taken} while a
     *                          registered item of the id is hidden by it
     * @throws SettingsConflict if the document holds another revision
     */
    public KitRegistry switchOff(String shippedId, long revision) {
        return change(revision, registry -> with(registry,
                ShippedOverride.switchedOff(requireChangeable(registry, shippedId).id())));
    }

    /**
     * Replaces a shipped item by a registered one that does the same job.
     *
     * @param shippedId     the shipped item
     * @param replacementId the registered item
     * @param revision      the revision the operator saw
     * @return the registry as it was written
     * @throws KitStoreRefusal  {@code item_unknown} if either item is unknown, {@code name_taken} while a registered
     *                          item of the shipped id is hidden by it, {@code replacement_invalid} if the registered
     *                          one is hidden, is refused or has another {@code provides}
     * @throws SettingsConflict if the document holds another revision
     */
    public KitRegistry replace(String shippedId, String replacementId, long revision) {
        Objects.requireNonNull(replacementId, "replacementId");
        return change(revision, registry -> {
            var shipped = requireChangeable(registry, shippedId);
            requireReplaces(registry, registered(registry, replacementId), shipped);
            return with(registry, ShippedOverride.replacedBy(shippedId, replacementId));
        });
    }

    /**
     * Takes the switch-off or replacement of a shipped item back.
     *
     * @param shippedId the shipped item
     * @param revision  the revision the operator saw
     * @return the registry as it was written
     * @throws KitStoreRefusal  {@code item_unknown} if the operator decided nothing about such an item
     * @throws SettingsConflict if the document holds another revision
     */
    public KitRegistry restore(String shippedId, long revision) {
        Objects.requireNonNull(shippedId, "shippedId");
        return change(revision, registry -> {
            var shipped = new HashMap<>(registry.document().shipped());
            if (shipped.remove(shippedId) == null) {
                throw unknown(shippedId);
            }
            return next(registry, registry.registered(), shipped);
        });
    }

    /**
     * Removes a registered item. A shipped item it replaced is available again. An item hidden by a shipped one of its
     * id is in nobody's use, because the id names the shipped item.
     *
     * @param id       the item
     * @param revision the revision the operator saw
     * @return the removed item with the key of its credential, and the registry as it was written
     * @throws KitStoreRefusal  {@code item_unknown} if the id is not registered, {@code item_in_use} naming the
     *                          projects and epics that have the item switched on
     * @throws SettingsConflict if the document holds another revision
     */
    public Removed remove(String id, long revision) {
        Objects.requireNonNull(id, "id");
        var removed = new Object() {
            private KitItemRecord item;
        };
        var registry = change(revision, current -> {
            removed.item = registered(current, id);
            var using = current.isShipped(id) ? List.<KitItemUser>of() : users.usersOf(id);
            if (!using.isEmpty()) {
                throw KitStoreRefusal.inUse(id, using);
            }
            var items = new HashMap<>(current.registered());
            items.remove(id);
            var shipped = new HashMap<>(current.document().shipped());
            shipped.values().removeIf(override -> id.equals(override.replacement()));
            return next(current, items, shipped);
        });
        return new Removed(removed.item, registry);
    }

    private KitRegistry change(long revision, Function<KitRegistry, KitRegistryCodec.Document> change) {
        return change(revision, change, null, null, null);
    }

    private KitRegistry change(long revision, Function<KitRegistry, KitRegistryCodec.Document> change,
            @Nullable Consumer<LockTransaction> beforeWrite, @Nullable Consumer<LockTransaction> afterWrite,
            @Nullable Consumer<LockTransaction> onFailure) {
        var shipped = shippedItems.items();
        UnaryOperator<KitRegistryCodec.Document> step = document -> change.apply(KitRegistry.of(document, shipped));
        var next = file.change(revision, step, this::promotePreparedAudit, beforeWrite, afterWrite, onFailure);
        return KitRegistry.of(next, shipped);
    }

    private static KitRegistryCodec.Document with(KitRegistry registry, KitItemRecord item) {
        var items = new HashMap<>(registry.registered());
        items.put(item.id(), item);
        return next(registry, items, registry.document().shipped());
    }

    private static KitRegistryCodec.Document with(KitRegistry registry, ShippedOverride override) {
        var shipped = new HashMap<>(registry.document().shipped());
        shipped.put(override.id(), override);
        return next(registry, registry.registered(), shipped);
    }

    /** Records a changed item, which must still fit every shipped item it takes the place of now. */
    private static KitRegistryCodec.Document withReplacing(KitRegistry registry, KitItemRecord item) {
        for (var shipped : registry.shipped()) {
            var override = registry.document().shipped().get(shipped.id());
            if (override != null && item.id().equals(override.replacement())
                    && registry.shippedState(shipped.id()).filter(REPLACED::equals).isPresent()) {
                requireReplaces(registry, item, shipped);
            }
        }
        return with(registry, item);
    }

    private static KitRegistryCodec.Document next(KitRegistry registry, Map<String, KitItemRecord> items,
            Map<String, ShippedOverride> shipped) {
        return new KitRegistryCodec.Document(items, shipped, registry.revision() + 1);
    }

    private static KitItemRecord registered(KitRegistry registry, String id) {
        return Optional.ofNullable(registry.registered().get(id)).orElseThrow(() -> unknown(id));
    }

    /** An id has one entry, so a hidden registered item is removed before the shipped one gets an entry. */
    private static ShippedItem requireChangeable(KitRegistry registry, String id) {
        var shipped = registry.shipped().stream().filter(item -> item.id().equals(id)).findFirst()
                .orElseThrow(() -> unknown(id));
        if (registry.registered().containsKey(id)) {
            throw nameTaken(id);
        }
        return shipped;
    }

    private static void requireReplaces(KitRegistry registry, KitItemRecord item, ShippedItem shipped) {
        if (!registry.canReplace(item, shipped)) {
            throw KitStoreRefusal.of(KitStoreRefusal.Reason.REPLACEMENT_INVALID,
                    "'%s' is hidden, is refused or does not provide what '%s' provides".formatted(item.id(),
                            shipped.id()));
        }
    }

    private static KitStoreRefusal nameTaken(String id) {
        return KitStoreRefusal.of(KitStoreRefusal.Reason.NAME_TAKEN, "another item has the name '%s'".formatted(id));
    }

    private static KitStoreRefusal unknown(String id) {
        return KitStoreRefusal.of(KitStoreRefusal.Reason.ITEM_UNKNOWN, "no such item: '%s'".formatted(id));
    }
}
