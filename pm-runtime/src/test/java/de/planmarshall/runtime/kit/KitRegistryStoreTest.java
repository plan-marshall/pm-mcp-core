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

import static de.planmarshall.runtime.kit.KitItemFixtures.id;
import static de.planmarshall.runtime.kit.KitItemFixtures.server;
import static de.planmarshall.runtime.kit.KitItemFixtures.shipped;
import static de.planmarshall.runtime.kit.KitItemFixtures.skill;
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.reset;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.config.SettingsConflict;
import de.planmarshall.core.store.AtomicStoreFile;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.runtime.lock.FileLockManager;

/**
 * The machine's kit registry as a store (PM-SKILL-6): every change names the revision it was made against and the first
 * one wins, a taken name is refused, a shipped item is only switched off or replaced, and an item in use is not
 * removed. The file, the lock and the refusal codes are contracts; the items are generated.
 */
@EnableGeneratorController
@DisplayName("Kit registry store")
class KitRegistryStoreTest {

    private static final String JOB = "standards:java-testing";

    @TempDir
    Path base;

    private final ShippedItem shipped = shipped(id("a"), JOB);
    private final KitItemUsers users = createMock(KitItemUsers.class);
    /** One per process, as in the runtime. */
    private final FileLockManager locks = new FileLockManager(_ -> {
    });
    private KitRegistryStore store;

    @BeforeEach
    void createStore() {
        expect(users.usersOf(anyString())).andStubReturn(List.of());
        replay(users);
        store = store(shipped);
    }

    private KitRegistryStore store(ShippedItem... release) {
        return new KitRegistryStore(KitRegistryStore.file(base), locks, () -> List.of(release), users);
    }

    private byte[] document() throws Exception {
        return Files.readAllBytes(base.resolve("kit/registry.json"));
    }

    private static KitStoreRefusal.Reason refused(Executable change) {
        return assertThrows(KitStoreRefusal.class, change, "the change should be refused").reason();
    }

    @Nested
    @DisplayName("reads")
    class Reads {

        @Test
        @DisplayName("a machine without a document has the shipped items at revision 0")
        void absent() {
            var registry = store.read();

            assertAll(
                    () -> assertEquals(0L, registry.revision(), "no document reads as revision 0"),
                    () -> assertEquals(List.of(shipped.item()), registry.available(),
                            "the shipped items are present"),
                    () -> assertFalse(Files.exists(base.resolve("kit")), "a read creates no directory"));
        }

        @Test
        @DisplayName("the store file is kit/registry.json under locks/kit.lock, and no other lock guards it")
        void fileAndLock() {
            var file = KitRegistryStore.file(base);
            var foreign = new AtomicStoreFile(file.store(), LockKey.icons(base));
            var otherBase = new AtomicStoreFile(file.store(), LockKey.kit(base.resolve("other")));

            assertAll(
                    () -> assertEquals(base.resolve("kit/registry.json"), file.store(), "the store has its path"),
                    () -> assertEquals(base.resolve("locks/kit.lock"), file.lockKey().lockFile(),
                            "the store has the kit's lock"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new KitRegistryStore(foreign, locks, List::of, users),
                            "another lock should be refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new KitRegistryStore(otherBase, locks, List::of, users),
                            "the kit's lock of another base is refused"));
        }

        @Test
        @DisplayName("an unreadable document is refused by a read and by a change, and stays as it is")
        void unreadable() throws Exception {
            store.add(skill(id("b")), 0L);
            Files.writeString(base.resolve("kit/registry.json"), "{\"format_version\":1,\"broken\":true}");
            var before = document();
            var item = skill(id("c"));

            assertAll(
                    () -> assertThrows(StoreRefusal.class, store::read, "a read refuses a broken document"),
                    () -> assertThrows(StoreRefusal.class, () -> store.add(item, 1L),
                            "a change refuses a broken document"),
                    () -> assertArrayEquals(before, document(), "the broken document is not replaced"));
        }
    }

    @Nested
    @DisplayName("records")
    class Records {

        @Test
        @DisplayName("a confirmed item is recorded at the next revision in an owner-only directory")
        void add() {
            var item = skill(id("b"));

            var written = store.add(item, 0L);

            assertAll(
                    () -> assertEquals(1L, written.revision(), "the write bumps the revision by one"),
                    () -> assertEquals(item, store(shipped).read().registered().get(item.id()),
                            "another store reads the item"),
                    () -> assertEquals(PosixFilePermissions.fromString("rwx------"),
                            Files.getPosixFilePermissions(base.resolve("kit")),
                            "the kit directory is the owner's alone"));
        }

        @Test
        @DisplayName("a name that a registered or a shipped item holds is refused as name_taken")
        void nameTaken() {
            var item = skill(id("b"));
            store.add(item, 0L);
            var second = skill(item.id());
            var asShipped = skill(shipped.id());

            assertAll(
                    () -> assertEquals(KitStoreRefusal.Reason.NAME_TAKEN, refused(() -> store.add(second, 1L)),
                            "a registered name is taken"),
                    () -> assertEquals(KitStoreRefusal.Reason.NAME_TAKEN, refused(() -> store.add(asShipped, 1L)),
                            "a shipped name is taken"),
                    () -> assertEquals("name_taken", KitStoreRefusal.Reason.NAME_TAKEN.wire(),
                            "the wire code is the specified one"),
                    () -> assertEquals(item, store.read().registered().get(item.id()),
                            "the first item stays recorded"));
        }

        @Test
        @DisplayName("an update replaces a registered item of the same kind only")
        void update() {
            var item = skill(id("b"));
            store.add(item, 0L);
            var updated = skill(item.id());
            var other = server(id("s"), KitSourceKind.REMOTE);
            var sameName = server(item.id(), KitSourceKind.REMOTE);

            var written = store.update(updated, 1L);

            assertAll(
                    () -> assertEquals(updated, written.registered().get(item.id()), "the item is replaced"),
                    () -> assertEquals(KitStoreRefusal.Reason.ITEM_UNKNOWN, refused(() -> store.update(other, 2L)),
                            "an unregistered item is unknown"),
                    () -> assertEquals(KitStoreRefusal.Reason.NAME_TAKEN, refused(() -> store.update(sameName, 2L)),
                            "a skill never becomes a server"));
        }

        @Test
        @DisplayName("a restore brings back a refused replacing entry without the replacement check")
        void restoreRefusedReplacement() {
            var fitting = skill(id("b")).toBuilder().provides(JOB).build();
            store.add(fitting, 0L);
            store.replace(shipped.id(), fitting.id(), 1L);
            store.refuse(fitting.id(), "level_1", entry -> true);
            var refused = store.read().registered().get(fitting.id());
            var active = refused.toBuilder().status(KitStatus.active()).build();
            var revision = store.read().revision();
            store.restoreEntry(active, revision);
            revision = store.read().revision();

            var restored = store.restoreEntry(refused, revision);

            assertAll("The restored refused replacement",
                    () -> assertEquals(refused, restored.registered().get(fitting.id()),
                            "the refused replacement is restored"),
                    () -> assertEquals(List.of(shipped.item()), restored.available(),
                            "the shipped item is available again"));
        }

        @Test
        @DisplayName("a restore puts back the previous override of a refused replacement")
        void restoreOverrideOfRefusedReplacement() {
            var fitting = skill(id("b")).toBuilder().provides(JOB).build();
            store.add(fitting, 0L);
            store.replace(shipped.id(), fitting.id(), 1L);
            store.refuse(fitting.id(), "level_1", entry -> true);
            var previous = ShippedOverride.replacedBy(shipped.id(), fitting.id());
            var revision = store.read().revision();
            store.restore(shipped.id(), revision);
            revision = store.read().revision();

            var restored = store.restoreOverride(previous, revision);

            assertAll("The restored refused override",
                    () -> assertEquals(previous, restored.document().shipped().get(shipped.id()),
                            "the previous override is restored"),
                    () -> assertEquals(KitStatus.refused("level_1"), restored.registered().get(fitting.id()).status(),
                            "the replacement stays refused"));
        }

        @Test
        @DisplayName("a status change refuses the status refused, which only refuse writes")
        void changeStatusRefusesRefused() {
            var item = skill(id("b"));
            store.add(item, 0L);
            var id = item.id();
            var refusal = KitStatus.refused("level_1");

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> store.changeStatus(id, refusal, 1L),
                            "changeStatus rejects the refused status"),
                    () -> assertEquals(1L, store.read().revision(), "no status is written"),
                    () -> assertEquals(item.status(), store.read().registered().get(item.id()).status(),
                            "the status stays active"));
        }

        @Test
        @DisplayName("a status change keeps every other member and never applies the new pin")
        void status() {
            var item = skill(id("b"));
            store.add(item, 0L);
            var newer = new KitSource(KitSourceKind.GIT, item.source().location(), item.source().subpath(),
                    KitItemFixtures.commit(), null);

            var written = store.changeStatus(item.id(), KitStatus.updateAvailable(newer), 1L);

            var recorded = written.registered().get(item.id());
            assertAll(
                    () -> assertEquals(newer, recorded.status().newSource(), "the status names the new pin"),
                    () -> assertEquals(item.source(), recorded.source(), "the recorded pin stays in use"),
                    () -> assertEquals(item, recorded.toBuilder().status(item.status()).build(),
                            "no other member changes"),
                    () -> assertEquals(KitStoreRefusal.Reason.ITEM_UNKNOWN,
                            refused(() -> store.changeStatus(shipped.id(), KitStatus.active(), 2L)),
                            "a shipped item has no recorded status"));
        }
    }

    @Nested
    @DisplayName("concurrent changes")
    class ConcurrentChanges {

        @Test
        @DisplayName("a change against an older revision is refused with the current value")
        void stale() throws Exception {
            var first = skill(id("b"));
            store.add(first, 0L);
            var before = document();
            var late = skill(id("c"));
            var other = store(shipped);

            var conflict = assertThrows(SettingsConflict.class, () -> other.add(late, 0L),
                    "a stale write should be refused");

            assertAll(
                    () -> assertEquals(1L, conflict.currentRevision(), "the conflict names the current revision"),
                    () -> assertEquals(KitRegistryCodec.Document.of(List.of(first), List.of(), 1L),
                            conflict.currentValue().orElseThrow(), "the conflict carries the current value"),
                    () -> assertArrayEquals(before, document(), "a refused write leaves the document"));
        }

        @Test
        @DisplayName("of two writers of one revision exactly one wins")
        void race() throws Exception {
            var barrier = new CyclicBarrier(2);
            var writers = new ArrayList<Callable<Optional<String>>>();
            for (var prefix : List.of("b", "c")) {
                var item = skill(id(prefix));
                var own = store(shipped);
                writers.add(() -> {
                    barrier.await();
                    try {
                        own.add(item, 0L);
                        return Optional.of(item.id());
                    } catch (SettingsConflict _) {
                        return Optional.empty();
                    }
                });
            }

            var winners = new ArrayList<String>();
            try (var executor = Executors.newFixedThreadPool(2)) {
                for (var writer : executor.invokeAll(writers)) {
                    writer.get().ifPresent(winners::add);
                }
            }

            var registry = store.read();
            assertAll(
                    () -> assertEquals(1, winners.size(), "exactly one writer should win"),
                    () -> assertEquals(Set.copyOf(winners), registry.registered().keySet(),
                            "only the winner's item is recorded"),
                    () -> assertEquals(1L, registry.revision(), "the revision moved once"));
        }
    }

    @Nested
    @DisplayName("shipped items")
    class ShippedItems {

        @Test
        @DisplayName("a switch-off is kept as an entry and taken back without a trace")
        void switchOff() {
            var off = store.switchOff(shipped.id(), 0L);
            var on = store.restore(shipped.id(), 1L);

            assertAll(
                    () -> assertEquals(KitRegistry.ShippedState.SWITCHED_OFF,
                            off.shippedState(shipped.id()).orElseThrow(), "the shipped item is switched off"),
                    () -> assertEquals(KitRegistry.ShippedState.ACTIVE,
                            on.shippedState(shipped.id()).orElseThrow(), "the shipped item is back"),
                    () -> assertTrue(on.document().shipped().isEmpty(), "no entry is left behind"));
        }

        @Test
        @DisplayName("a replacement needs a usable registered item that does the same job")
        void replace() {
            var fitting = skill(id("b")).toBuilder().provides(JOB).build();
            var other = skill(id("c")).toBuilder().provides("standards:css").build();
            var refused = skill(id("d")).toBuilder().provides(JOB).status(KitStatus.refused("level_1")).build();
            store.add(fitting, 0L);
            store.add(other, 1L);
            store.add(refused, 2L);

            assertAll(
                    () -> assertEquals(KitStoreRefusal.Reason.REPLACEMENT_INVALID,
                            refused(() -> store.replace(shipped.id(), other.id(), 3L)),
                            "an item of another job is refused"),
                    () -> assertEquals(KitStoreRefusal.Reason.REPLACEMENT_INVALID,
                            refused(() -> store.replace(shipped.id(), refused.id(), 3L)),
                            "a refused item replaces nothing"),
                    () -> assertEquals(KitStoreRefusal.Reason.ITEM_UNKNOWN,
                            refused(() -> store.replace(shipped.id(), "absent-item", 3L)),
                            "an unregistered item is unknown"),
                    () -> assertEquals(List.of(fitting.item(), other.item()),
                            store.replace(shipped.id(), fitting.id(), 3L).available(),
                            "the replacing item takes the place"));
        }

        @Test
        @DisplayName("a replacing item keeps its job and can be refused like every other")
        void replacingItemStaysValid() {
            var fitting = skill(id("b")).toBuilder().provides(JOB).build();
            store.add(fitting, 0L);
            store.replace(shipped.id(), fitting.id(), 1L);
            var otherJob = fitting.toBuilder().provides("standards:css").build();
            var refusal = refused(() -> store.update(otherJob, 2L));
            var written = store.refuse(fitting.id(), "level_1", entry -> entry.digests().equals(fitting.digests()));
            var refusedRegistry = store.read();

            assertAll(
                    () -> assertEquals(KitStoreRefusal.Reason.REPLACEMENT_INVALID, refusal,
                            "another job is refused"),
                    () -> assertTrue(written, "the refusal is written"),
                    () -> assertEquals(KitStatus.refused("level_1"),
                            refusedRegistry.registered().get(fitting.id()).status(),
                            "the item records the refusal status"),
                    () -> assertEquals(List.of(shipped.item()), refusedRegistry.available(),
                            "the shipped item is in force again"));
        }

        @Test
        @DisplayName("a refusal of an already refused item writes nothing")
        void secondRefusalLeavesRevision() throws Exception {
            var item = skill(id("b"));
            store.add(item, 0L);
            var first = store.refuse(item.id(), "content_refused", entry -> entry.digests().equals(item.digests()));
            var before = document();
            var second = store.refuse(item.id(), "other", entry -> true);

            assertAll(
                    () -> assertTrue(first, "the first refusal writes the status"),
                    () -> assertFalse(second, "the second refusal writes nothing"),
                    () -> assertEquals(2L, store.read().revision(), "the revision stays after the second refusal"),
                    () -> assertArrayEquals(before, document(), "the document stays after the second refusal"));
        }

        @Test
        @DisplayName("a refusal after another writer changed the entry keeps that writer's entry")
        void refusalKeepsTheOtherWritersEntry() {
            var item = skill(id("b"));
            store.add(item, 0L);
            var changed = item.toBuilder().digests(KitItemFixtures.skillDigests()).build();
            store.update(changed, 1L);

            var written = store.refuse(item.id(), "content_refused", entry -> entry.digests().equals(item.digests()));

            assertAll(
                    () -> assertFalse(written, "the refusal does not write against the changed digests"),
                    () -> assertEquals(changed, store.read().registered().get(item.id()),
                            "the other writer's entry stands"),
                    () -> assertEquals(2L, store.read().revision(), "the other writer's revision stands"));
        }

        @Test
        @DisplayName("a refusal loses the pin an update_available item held")
        void refusalLosesTheNewPin() {
            var item = skill(id("b"));
            store.add(item, 0L);
            var newer = new KitSource(KitSourceKind.GIT, item.source().location(), item.source().subpath(),
                    KitItemFixtures.commit(), null);
            store.changeStatus(item.id(), KitStatus.updateAvailable(newer), 1L);

            var written = store.refuse(item.id(), "content_refused", entry -> true);

            assertAll(
                    () -> assertTrue(written, "the refusal is written"),
                    () -> assertEquals(KitStatus.refused("content_refused"),
                            store.read().registered().get(item.id()).status(), "the status is refused alone"),
                    () -> assertNull(store.read().registered().get(item.id()).status().newSource(),
                            "the new pin is gone after refusal"));
        }

        @Test
        @DisplayName("an item the release does not ship is neither switched off nor replaced")
        void unknownShipped() {
            assertAll(
                    () -> assertEquals(KitStoreRefusal.Reason.ITEM_UNKNOWN,
                            refused(() -> store.switchOff("absent-item", 0L)), "no switch-off of an unknown item"),
                    () -> assertEquals(KitStoreRefusal.Reason.ITEM_UNKNOWN,
                            refused(() -> store.restore("absent-item", 0L)), "no restore of an unknown item"));
        }
    }

    @Nested
    @DisplayName("a decision about a shipped item that a later release changes")
    class OutlivedDecision {

        @Test
        @DisplayName("a replacement of another job binds the replacing item no longer")
        void changedJob() {
            var replacing = skill(id("b")).toBuilder().provides(JOB).build();
            store.add(replacing, 0L);
            store.replace(shipped.id(), replacing.id(), 1L);
            var upgraded = store(shipped(shipped.id(), "standards:css"));

            upgraded.refuse(replacing.id(), "level_1", entry -> true);

            assertEquals(1, upgraded.read().available().size(), "only the shipped item is available");
        }

        @Test
        @DisplayName("a switch-off of an item the release dropped gives its name free")
        void droppedItem() {
            store.switchOff(shipped.id(), 0L);
            var item = skill(shipped.id());

            var written = store(new ShippedItem[0]).add(item, 1L);

            assertAll(
                    () -> assertEquals(List.of(item.item()), written.available(), "the operator's item is recorded"),
                    () -> assertTrue(written.document().shipped().isEmpty(), "the outlived decision is dropped"));
        }
    }

    @Nested
    @DisplayName("a registered item whose id a later release ships")
    class HiddenItem {

        private final KitItemRecord hidden = skill(id("b")).toBuilder().provides(JOB).build();
        private KitRegistryStore upgraded;

        @BeforeEach
        void upgrade() {
            store.add(hidden, 0L);
            upgraded = store(shipped, shipped(hidden.id(), "standards:css"));
        }

        @Test
        @DisplayName("replaces nothing, and the shipped item of its id is not changed before it is removed")
        void changesRefused() {
            var other = skill(id("c")).toBuilder().provides("standards:css").build();
            upgraded.add(other, 1L);

            assertAll(
                    () -> assertEquals(KitStoreRefusal.Reason.REPLACEMENT_INVALID,
                            refused(() -> upgraded.replace(shipped.id(), hidden.id(), 2L)),
                            "a hidden item takes no other place"),
                    () -> assertEquals(KitStoreRefusal.Reason.NAME_TAKEN,
                            refused(() -> upgraded.switchOff(hidden.id(), 2L)), "the hidden entry holds the name"),
                    () -> assertEquals(KitStoreRefusal.Reason.NAME_TAKEN,
                            refused(() -> upgraded.replace(hidden.id(), other.id(), 2L)),
                            "the hidden entry still holds the name"));
        }

        @Test
        @DisplayName("is removed although projects use the shipped item of its id, which can then be switched off")
        void removed() {
            reset(users);
            expect(users.usersOf(hidden.id())).andStubReturn(List.of(KitItemUser.project("my-project")));
            replay(users);

            var removed = upgraded.remove(hidden.id(), 1L);
            var off = upgraded.switchOff(hidden.id(), 2L);

            assertAll(
                    () -> assertEquals(hidden, removed.item(), "the hidden item is removed"),
                    () -> assertEquals(KitRegistry.ShippedState.SWITCHED_OFF,
                            off.shippedState(hidden.id()).orElseThrow(), "the shipped item is free to change"));
        }
    }

    @Nested
    @DisplayName("removal")
    class Removal {

        @Test
        @DisplayName("an item in use is refused as item_in_use, naming its projects and epics")
        void inUse() throws Exception {
            var item = skill(id("b"));
            store.add(item, 0L);
            var before = document();
            var using = List.of(KitItemUser.project("my-project"), KitItemUser.epic("my-project", "my-epic"));
            reset(users);
            expect(users.usersOf(item.id())).andReturn(using);
            replay(users);

            var used = item.id();
            var refusal = assertThrows(KitStoreRefusal.class, () -> store.remove(used, 1L),
                    "a used item should not be removed");

            verify(users);
            assertAll(
                    () -> assertEquals("item_in_use", refusal.reason().wire(), "the wire code is the specified one"),
                    () -> assertEquals(using, refusal.users(), "the refusal carries the users"),
                    () -> assertTrue(refusal.getMessage().contains("project 'my-project'")
                            && refusal.getMessage().contains("epic 'my-epic'"), "the message names the users"),
                    () -> assertArrayEquals(before, document(), "a refused removal leaves the document"));
        }

        @Test
        @DisplayName("removing an unused server returns its credential key, also after it lost its credential")
        void credentialKey() {
            var authenticated = server(id("s"), KitSourceKind.REMOTE);
            var open = server(id("t"), KitSourceKind.TEMPLATE).toBuilder()
                    .server(new KitServer(false, null, null, List.of())).build();
            var skill = skill(id("b"));
            store.add(authenticated, 0L);
            store.add(open, 1L);
            store.add(skill, 2L);

            var removed = store.remove(authenticated.id(), 3L);

            assertAll(
                    () -> assertEquals(authenticated, removed.item(), "the removed item is returned"),
                    () -> assertEquals(Optional.of("mcp-" + authenticated.id()), removed.credentialKey(),
                            "the key to delete is returned"),
                    () -> assertEquals(Set.of(open.id(), skill.id()), removed.registry().registered().keySet(),
                            "only the server is removed"),
                    () -> assertEquals(Optional.of("mcp-" + open.id()), store.remove(open.id(), 4L).credentialKey(),
                            "no secret of an earlier entry is left"),
                    () -> assertEquals(Optional.empty(), store.remove(skill.id(), 5L).credentialKey(),
                            "a skill has no key to delete"));
        }

        @Test
        @DisplayName("removing a replacing item brings the shipped item back")
        void replacingItem() {
            var fitting = skill(id("b")).toBuilder().provides(JOB).build();
            store.add(fitting, 0L);
            store.replace(shipped.id(), fitting.id(), 1L);

            var removed = store.remove(fitting.id(), 2L);

            assertEquals(List.of(shipped.item()), removed.registry().available(),
                    "the shipped item is available again");
        }

        @Test
        @DisplayName("a stale removal is a conflict before its users are asked, and a shipped item is never removed")
        void staleOrShipped() {
            var item = skill(id("b"));
            store.add(item, 0L);
            reset(users);
            replay(users);

            var registered = item.id();
            assertAll(
                    () -> assertThrows(SettingsConflict.class, () -> store.remove(registered, 0L),
                            "a stale removal should be refused"),
                    () -> assertEquals(KitStoreRefusal.Reason.ITEM_UNKNOWN,
                            refused(() -> store.remove(shipped.id(), 1L)), "a shipped item is not registered"),
                    () -> verify(users));
        }
    }
}
