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

import static de.planmarshall.runtime.kit.KitIntakeFixture.directoryRequest;
import static de.planmarshall.runtime.kit.KitIntakeFixture.skillFiles;
import static de.planmarshall.runtime.kit.KitIntakeFixture.write;
import static de.planmarshall.runtime.kit.KitItemFixtures.QUARKUS_LABELS;
import static de.planmarshall.runtime.kit.KitItemFixtures.id;
import static de.planmarshall.runtime.kit.KitItemFixtures.tool;
import static de.planmarshall.runtime.kit.KitItemFixtures.word;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.getCurrentArgument;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.kit.ItemLabels;
import de.planmarshall.runtime.credentials.CredentialAccount;
import de.planmarshall.runtime.credentials.SecretStoreException;
import de.planmarshall.runtime.kit.KitIntakePorts.Fetch;

/**
 * The take-back of a failed confirmation (ADR runtime-kit/017): it restores what it found at the commit, a step that
 * fails stops no other one, and the refusal names what was not taken back. The words of the refusal that name a part
 * ({@code entry}, {@code files}, {@code credential}) are its contract with the operator.
 */
@EnableGeneratorController
@DisplayName("Kit intake: the take-back of a failed confirmation")
class KitIntakeTakeBackTest {

    private KitIntakeFixture fixture;

    @TempDir
    Path base;

    @TempDir
    Path outside;

    @BeforeEach
    void createFixture() {
        fixture = new KitIntakeFixture(base).rulesAccept().screenerClean().labellerSilent();
    }

    private static KitIntakeStep.Proposed proposed(KitIntakeStep step) {
        return assertInstanceOf(KitIntakeStep.Proposed.class, step, "the item should wait for confirmation");
    }

    private static KitIntakeStep.ConfirmationRefusal refusal(KitIntakeStep step) {
        return proposed(step).refusalValue().orElseThrow();
    }

    @Nested
    @DisplayName("of a server")
    class Server {

        private static final ItemLabels LABELS = new ItemLabels("general", Set.of(), Set.of("ui"), Set.of());

        private final String serverId = id("s");
        private final String address = "https://" + word() + ".example/mcp";
        private final String old = "old" + word();
        private final String next = "next" + word();
        private final CredentialAccount account = CredentialAccount.global("mcp-" + serverId);
        /** The credentials the store refuses to write. */
        private final List<String> refused = new ArrayList<>(List.of(next));
        private KitItemRecord recorded;
        private KitIntake intake;

        @BeforeEach
        void recordTheServer() {
            var item = KitItemFixtures.server(serverId, KitSourceKind.REMOTE);
            recorded = item.toBuilder().source(new KitSource(KitSourceKind.REMOTE, address, null, item.source().pin(),
                    null)).build();
            fixture.registry.add(recorded, fixture.registry.read().revision());
            fixture.storedCredentials.put(account, old);
            expect(fixture.users.usersOf(serverId)).andReturn(List.of()).anyTimes();
            expect(fixture.connector.tools(eq(KitSourceKind.REMOTE), anyString(), anyObject()))
                    .andReturn(new Fetch.Done<>(List.of(tool(id("n"))))).anyTimes();
            fixture.secrets.put(anyObject(), anyString());
            expectLastCall().andAnswer(() -> {
                if (refused.contains((String) getCurrentArgument(1))) {
                    throw new SecretStoreException(SecretStoreException.Reason.FAILED, word());
                }
                return fixture.storedCredentials.put(getCurrentArgument(0), getCurrentArgument(1));
            }).anyTimes();
            intake = fixture.start();
        }

        private KitIntakeRequest at(String location) {
            return KitIntakeRequest.builder().itemId(serverId).kind(KitItemKind.SERVER).origin(KitOrigin.MACHINE)
                    .sourceKind(KitSourceKind.REMOTE).location(location).credential(next).build();
        }

        private String elsewhere() {
            return "https://" + word() + ".example/elsewhere";
        }

        private KitItemRecord entry() {
            return fixture.registry.read().registered().get(serverId);
        }

        @Test
        @DisplayName("a status another writer set since the start of the intake is there after the take-back")
        void anotherWritersStatusSurvives() {
            var waiting = proposed(intake.add(at(address)));
            var status = KitStatus.refused(word());
            fixture.registry.refuse(serverId, status.reason(), entry -> true);

            var step = intake.confirm(waiting, fixture.confirmation(recorded.labels(), recorded.provides()));

            assertAll("the entry of the other writer",
                    () -> assertEquals("credential_store_failed", refusal(step).reason(), "the store's reason is given"),
                    () -> assertEquals(recorded.toBuilder().status(status).build(), entry(),
                            "the entry is the one found at the commit"),
                    () -> assertEquals(old, fixture.storedCredentials.get(account), "the old credential is back"));
        }

        @Test
        @DisplayName("a credential store that fails on the take-back too is named alone, and the entry is back")
        void credentialAloneIsNamed() {
            refused.add(old);

            var step = intake.confirm(proposed(intake.add(at(address))),
                    fixture.confirmation(recorded.labels(), recorded.provides()));

            var refusal = refusal(step);
            assertAll("the refusal of a half take-back",
                    () -> assertEquals(KitIntakeRecorder.TAKE_BACK_FAILED, refusal.reason(), "a part stayed behind"),
                    () -> assertTrue(refusal.detail().contains("credential"), "the credential is named"),
                    () -> assertFalse(refusal.detail().contains("entry"), "the entry was taken back"),
                    () -> assertFalse(refusal.detail().contains("files"), "no file was left behind"),
                    () -> assertFalse(refusal.detail().contains(old) || refusal.detail().contains(next),
                            "the refusal holds no credential"),
                    () -> assertEquals(recorded, entry(), "the recorded entry is back in place"));
        }

        @Test
        @DisplayName("a failed update that newly replaces a shipped item restores that item and the entry")
        void newReplacementIsTakenBack() {
            var shippedId = id("sh");
            var job = "browser:" + word();
            fixture.shipped.add(KitItemFixtures.shipped(shippedId, job));

            var step = intake.confirm(proposed(intake.add(at(address))),
                    fixture.confirmation(LABELS, job).toBuilder().replaces(shippedId).build());

            assertAll("the registry after the take-back",
                    () -> assertEquals("credential_store_failed", refusal(step).reason(), "everything was taken back"),
                    () -> assertEquals(Map.of(), fixture.registry.read().document().shipped(),
                            "the shipped item is no longer replaced"),
                    () -> assertEquals(recorded, entry(), "the recorded entry is back in place"));
        }

        @Test
        @DisplayName("a failed replacement after a shipped override puts back the refused override")
        void refusedOverrideIsRestoredAfterFailedReplacement() {
            var shippedId = id("sh");
            var job = "browser:" + word();
            var fitting = recorded.toBuilder().provides(job).build();
            fixture.shipped.add(KitItemFixtures.shipped(shippedId, job));
            fixture.registry.update(fitting, fixture.registry.read().revision());
            fixture.registry.replace(shippedId, serverId, fixture.registry.read().revision());
            fixture.registry.refuse(serverId, "level_1", entry -> true);
            var zId = id("z");
            var zRequest = KitIntakeRequest.builder().itemId(zId).kind(KitItemKind.SERVER).origin(KitOrigin.MACHINE)
                    .sourceKind(KitSourceKind.REMOTE).location(address).credential(next).build();
            var waiting = proposed(intake.add(zRequest));
            var confirmation = fixture.confirmation(LABELS, job).toBuilder().replaces(shippedId).build();

            var step = intake.confirm(waiting, confirmation);

            assertAll("The refused override on the take-back",
                    () -> assertEquals("credential_store_failed", refusal(step).reason(),
                            "the credential failure is reported"),
                    () -> assertEquals(ShippedOverride.replacedBy(shippedId, serverId),
                            fixture.registry.read().document().shipped().get(shippedId),
                            "the previous override is restored"),
                    () -> assertFalse(fixture.registry.read().registered().containsKey(zId),
                            "the failed replacement is removed"),
                    () -> assertEquals(KitStatus.refused("level_1"), entry().status(),
                            "the refused replacement stays refused"));
        }

        @Test
        @DisplayName("the old credential is gone before the registry names another destination, and back if that fails")
        void oldCredentialNeverUnderANewDestination() {
            var waiting = proposed(intake.add(at(elsewhere())));
            var duringTheWrite = new ArrayList<Map<CredentialAccount, String>>();
            fixture.beforeStoreWriteFails = () -> duringTheWrite.add(Map.copyOf(fixture.storedCredentials));
            fixture.nextStoreWriteFails = true;

            var step = intake.confirm(waiting, fixture.confirmation(recorded.labels(), recorded.provides()));

            assertAll("a fault at the registry write",
                    () -> assertEquals(List.of(Map.of()), duringTheWrite, "no credential is stored at the write"),
                    () -> assertEquals(KitIntakeRecorder.REGISTRY_UNWRITABLE, refusal(step).reason(),
                            "the failed write is reported"),
                    () -> assertEquals(recorded, entry(), "the recorded entry is untouched"),
                    () -> assertEquals(old, fixture.storedCredentials.get(account), "the old credential is back"));
        }

        @Test
        @DisplayName("a server another writer removed before the registry write does not get the old credential back")
        void removedServerGetsNoOldCredential() {
            var waiting = proposed(intake.add(at(elsewhere())));
            fixture.afterCredentialDelete = () -> fixture.registry.remove(serverId, fixture.registry.read().revision());

            var step = intake.confirm(waiting, fixture.confirmation(recorded.labels(), recorded.provides()));

            assertAll("a registry that moved on after the credential was deleted",
                    () -> assertEquals(Map.of(), fixture.registry.read().registered(), "the server stays removed"),
                    () -> assertEquals(Map.of(), fixture.storedCredentials, "no credential is left without a server"),
                    () -> assertEquals("revision_conflict", refusal(step).reason(), "nothing is owed to the operator"));
        }

        @Test
        @DisplayName("an entry that stays at another destination does not get the old credential back")
        void entryThatStaysGetsNoOldCredential() {
            var elsewhere = elsewhere();
            var waiting = proposed(intake.add(at(elsewhere)));
            // The first write commits the entry; the second is its take-back, which fails.
            fixture.storeWritesBeforeTheFailure = 1;
            fixture.nextStoreWriteFails = true;

            var step = intake.confirm(waiting, fixture.confirmation(recorded.labels(), recorded.provides()));

            assertAll("an entry that could not be taken back",
                    () -> assertEquals(KitIntakeRecorder.TAKE_BACK_FAILED, refusal(step).reason(),
                            "the entry stayed behind"),
                    () -> assertTrue(refusal(step).detail().contains("entry"), "the entry should be named"),
                    () -> assertEquals(elsewhere, entry().source().location(), "the entry names the new destination"),
                    () -> assertEquals(Map.of(), fixture.storedCredentials, "the old credential is not under it"));
        }

        @Test
        @DisplayName("a credential store that cannot be read refuses before the registry is written")
        void lockedStoreRefusesBeforeTheCommit() {
            var waiting = proposed(intake.add(at(elsewhere())));
            var revision = fixture.registry.read().revision();
            fixture.credentialStoreLocked = true;

            var step = intake.confirm(waiting, fixture.confirmation(recorded.labels(), recorded.provides()));

            assertAll("a locked store",
                    () -> assertEquals("credential_store_locked", refusal(step).reason(), "the store's reason is given"),
                    () -> assertEquals(revision, fixture.registry.read().revision(), "the registry was never written"));
        }
    }

    @Nested
    @DisplayName("of a skill")
    class Skill {

        private final String itemId = id("sk");
        private final String provides = "standards:" + word();
        private final String shippedId = id("sh");
        private final Map<String, String> files = skillFiles();
        private KitItemRecord recorded;
        private KitIntakeStep.Proposed waiting;
        private KitIntake intake;

        @BeforeEach
        void recordTheSkill() throws Exception {
            fixture.shipped.add(KitItemFixtures.shipped(shippedId, provides + "-next"));
            intake = fixture.start();
            var directory = write(outside.resolve(word()), files);
            recorded = assertInstanceOf(KitIntakeStep.Recorded.class, intake.confirm(
                    proposed(intake.add(directoryRequest(itemId, directory))),
                    fixture.confirmation(QUARKUS_LABELS, provides)), "the skill should be recorded").item();
            Files.writeString(directory.resolve(KitDigests.SKILL_FILE), "# " + word() + "\n");
            waiting = proposed(intake.update(directoryRequest(itemId, directory)));
            // The entry is written and its files are moved in; the write that replaces the shipped item then fails.
            fixture.storeWritesBeforeTheFailure = 1;
            fixture.nextStoreWriteFails = true;
        }

        private KitIntakeStep confirmed() {
            return intake.confirm(waiting, fixture.confirmation(QUARKUS_LABELS, provides + "-next").toBuilder()
                    .replaces(shippedId).build());
        }

        @Test
        @DisplayName("a failed replacement puts the entry and its files back and says the registry failed")
        void entryAndFilesAreBack() {
            var refusal = refusal(confirmed());

            assertAll("the skill after the take-back",
                    () -> assertEquals(KitIntakeRecorder.REGISTRY_UNWRITABLE, refusal.reason(),
                            "the failed write is reported"),
                    () -> assertEquals(recorded, fixture.registry.read().registered().get(itemId),
                            "the recorded entry is back in place"),
                    () -> assertEquals(files.get(KitDigests.SKILL_FILE), Files.readString(
                                    fixture.skillDirectory(itemId).resolve(KitDigests.SKILL_FILE)),
                            "the recorded file is back in place"));
        }

        @Test
        @DisplayName("an entry that cannot be taken back keeps the files it was written with, and both are named")
        void newFilesStayWithTheirEntry() {
            // Every write of the registry fails from the replacement on, those of the take-back included.
            fixture.beforeStoreWriteFails = () -> fixture.nextStoreWriteFails = true;

            var refusal = refusal(confirmed());

            var standing = fixture.registry.read().registered().get(itemId);
            assertAll("the skill after the failed take-back",
                    () -> assertEquals(KitIntakeRecorder.TAKE_BACK_FAILED, refusal.reason(), "two parts stayed behind"),
                    () -> assertTrue(refusal.detail().contains("entry") && refusal.detail().contains("files"),
                            "the entry and the files are named"),
                    () -> assertEquals(standing.digests(),
                            KitLevelOne.read(fixture.skillDirectory(itemId)).digests(),
                            "the files are those of the entry that stands"),
                    () -> assertNotEquals(recorded.digests(), standing.digests(), "the entry is the new one"));
        }

        @Test
        @DisplayName("files that cannot be put back are named alone, and the entry is back")
        void filesAloneAreNamed() {
            var setAside = base.resolve("skills").resolve(".replaced-" + fixture.intakeId);
            fixture.beforeStoreWriteFails = () -> KitIntakeRecorder.delete(setAside);

            var refusal = refusal(confirmed());

            assertAll("the refusal of a half take-back",
                    () -> assertEquals(KitIntakeRecorder.TAKE_BACK_FAILED, refusal.reason(), "a part stayed behind"),
                    () -> assertTrue(refusal.detail().contains("files"), "the files should be named"),
                    () -> assertFalse(refusal.detail().contains("entry"), "the entry was taken back"),
                    () -> assertEquals(recorded, fixture.registry.read().registered().get(itemId),
                            "the recorded entry is back in place"));
        }
    }
}
