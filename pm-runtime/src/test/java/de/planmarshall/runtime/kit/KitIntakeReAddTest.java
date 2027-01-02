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
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.kit.ItemLabels;
import de.planmarshall.core.kit.LicenceReadFrom;
import de.planmarshall.runtime.credentials.CredentialAccount;
import de.planmarshall.runtime.kit.KitIntakePorts.Fetch;

/**
 * A registered item stated again with the same content (Kits § Intake, _An update at the recorded pin_): what the
 * request states differently reaches the confirmation, and only a request that states nothing new is
 * {@code pin_unchanged}. The tool list and the files never change in this class.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Kit intake: a registered item stated again with the same content")
class KitIntakeReAddTest {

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

    private static KitItemRecord recorded(KitIntakeStep step) {
        return assertInstanceOf(KitIntakeStep.Recorded.class, step, "the item should be recorded").item();
    }

    private static void assertPinUnchanged(KitIntakeStep step) {
        assertEquals(KitIntake.PIN_UNCHANGED, assertInstanceOf(KitIntakeStep.Refused.class, step,
                "the same statement is refused").reason(), "nothing differs from the record");
    }

    @Nested
    @DisplayName("A server")
    class Server {

        private static final ItemLabels LABELS = new ItemLabels("general", Set.of(), Set.of("ui"), Set.of());

        private final String serverId = id("s");
        private final String address = "https://" + word() + ".example/mcp";
        private final String secret = word() + word();
        private final String provides = "browser:" + word();
        /** The credentials the server was called with, {@code ""} for none. */
        private final List<String> calledWith = new ArrayList<>();
        private KitIntake intake;

        @BeforeEach
        void recordTheServer() {
            var tools = List.of(tool(id("t")));
            expect(fixture.connector.tools(eq(KitSourceKind.REMOTE), anyString(), anyObject())).andAnswer(() -> {
                String credential = getCurrentArgument(2);
                calledWith.add(credential == null ? "" : credential);
                return new Fetch.Done<>(tools);
            }).anyTimes();
            fixture.secrets.put(anyObject(), anyString());
            expectLastCall().andAnswer(() -> fixture.storedCredentials.put(getCurrentArgument(0),
                    getCurrentArgument(1))).anyTimes();
            intake = fixture.start();
            recorded(confirmed(proposed(intake.add(request(address, secret)))));
        }

        private KitIntakeRequest request(String location, String credential) {
            return KitIntakeRequest.builder().itemId(serverId).kind(KitItemKind.SERVER).origin(KitOrigin.MACHINE)
                    .sourceKind(KitSourceKind.REMOTE).location(location).credential(credential).build();
        }

        private KitIntakeStep confirmed(KitIntakeStep.Proposed waiting) {
            return intake.confirm(waiting, fixture.confirmation(LABELS, provides));
        }

        private Map<CredentialAccount, String> stored(String credential) {
            return Map.of(CredentialAccount.global("mcp-" + serverId), credential);
        }

        @Test
        @DisplayName("a new credential reaches the confirmation and is stored; no text or log shows a credential")
        void newCredential() {
            var next = word() + word();

            var waiting = proposed(intake.add(request(address, next)));
            var beforeConfirmation = Map.copyOf(fixture.storedCredentials);
            var step = confirmed(waiting);

            assertAll("the server with its new credential",
                    () -> assertEquals(stored(secret), beforeConfirmation, "nothing is stored before the confirmation"),
                    () -> assertTrue(recorded(step).server().authenticated(), "the server stays authenticated"),
                    () -> assertEquals(stored(next), fixture.storedCredentials, "the new credential is stored"),
                    () -> assertFalse((waiting + " " + step).contains(next), "no step shows the new credential"),
                    () -> assertFalse((waiting + " " + step).contains(secret), "no step shows the old credential"));
            for (var level : TestLogLevel.values()) {
                LogAsserts.assertNoLogMessagePresent(level, next);
                LogAsserts.assertNoLogMessagePresent(level, secret);
            }
        }

        @Test
        @DisplayName("a new address reaches the confirmation, is never called with the old credential and drops it")
        void newAddress() {
            var moved = "https://" + word() + ".example/moved";

            var waiting = proposed(intake.add(request(moved, null)));
            var item = recorded(confirmed(waiting));

            assertAll("the server at its new address",
                    () -> assertEquals(moved, item.source().location(), "the new address is recorded"),
                    () -> assertFalse(item.server().authenticated(), "the new address has no credential"),
                    () -> assertEquals(Map.of(), fixture.storedCredentials, "the old credential is deleted"),
                    () -> assertEquals(List.of(secret, ""), calledWith, "the new address never got the old one"));
        }

        @Test
        @DisplayName("a new address with a credential of its own is recorded with that credential")
        void newAddressWithItsCredential() {
            var moved = "https://" + word() + ".example/moved";
            var next = word() + word();

            var item = recorded(confirmed(proposed(intake.add(request(moved, next)))));

            assertAll("the server at its new address",
                    () -> assertTrue(item.server().authenticated(), "the stated credential is the address's own"),
                    () -> assertEquals(stored(next), fixture.storedCredentials, "only the new credential is stored"));
        }

        @Test
        @DisplayName("a request that states nothing new is refused, by adding it again and by updating it")
        void nothingNew() {
            var before = fixture.registry.read().document();

            assertPinUnchanged(intake.add(request(address, null)));
            assertPinUnchanged(intake.update(request(address, null)));

            assertAll("the refused requests",
                    () -> assertEquals(before, fixture.registry.read().document(), "the registry is unchanged"),
                    () -> assertEquals(stored(secret), fixture.storedCredentials, "the credential is unchanged"));
        }
    }

    @Nested
    @DisplayName("A skill")
    class Skill {

        private final String itemId = id("sk");
        private final Map<String, String> files = skillFiles();
        private final KitLicence licence = new KitLicence("Apache-2.0", "Copyright " + word(), null,
                LicenceReadFrom.ARTEFACT);
        private final String provides = "standards:" + word();
        private KitIntake intake;
        private Path directory;

        @BeforeEach
        void recordTheSkill() {
            intake = fixture.start();
            directory = write(outside.resolve(id("a")), files);
            confirmed(intake.add(request().toBuilder().licence(licence).build()));
        }

        private KitIntakeRequest request() {
            return directoryRequest(itemId, directory);
        }

        private KitItemRecord confirmed(KitIntakeStep step) {
            return recorded(intake.confirm(proposed(step), fixture.confirmation(QUARKUS_LABELS, provides)));
        }

        @Test
        @DisplayName("a corrected licence is recorded; one that is stated again or not at all changes nothing")
        void correctedLicence() {
            var corrected = new KitLicence("EUPL-1.2", "Copyright " + word(), word(), LicenceReadFrom.ARTEFACT);

            assertPinUnchanged(intake.update(request().toBuilder().licence(licence).build()));
            assertPinUnchanged(intake.update(request()));
            var item = confirmed(intake.update(request().toBuilder().licence(corrected).build()));

            assertEquals(corrected, item.licence(), "the corrected licence is recorded");
        }

        @Test
        @DisplayName("a request that states another read_from alone states something new and reaches confirmation")
        void anotherReadFrom() {
            var other = new KitLicence(licence.name(), licence.notice(), licence.reservedName(),
                    LicenceReadFrom.SOURCE_REPOSITORY);

            var waiting = proposed(intake.update(request().toBuilder().licence(other).build()));
            var item = confirmed(waiting);

            assertEquals(LicenceReadFrom.SOURCE_REPOSITORY, item.licence().readFrom(),
                    "the new read_from is recorded");
        }

        @Test
        @DisplayName("a moved directory is recorded and keeps the licence the request does not state")
        void movedDirectory() {
            var moved = write(outside.resolve(id("b")), files);

            var item = confirmed(intake.update(request().toBuilder().location(moved.toString()).build()));

            assertAll("the skill at its new place",
                    () -> assertEquals(moved.toString(), item.source().location(), "the new place is recorded"),
                    () -> assertEquals(licence, item.licence(), "the recorded licence is not lost"));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Again.class)
        @DisplayName("the same item stated for another origin does not change whom it is offered to")
        void anotherOrigin(Again again) {
            var foreign = request().toBuilder().origin(KitOrigin.project(id("p"))).build();

            var step = again == Again.UPDATED ? intake.update(foreign)
                    : intake.confirm(proposed(intake.add(foreign)), fixture.confirmation(QUARKUS_LABELS, provides));

            var reason = step instanceof KitIntakeStep.Refused refused ? Optional.of(refused.reason())
                    : proposed(step).refusalValue().map(KitIntakeStep.ConfirmationRefusal::reason);
            // Both are reason codes of the registry: its source rule and its name rule.
            assertAll("an item of another origin",
                    () -> assertEquals(Optional.of(again == Again.UPDATED ? "source_invalid" : "name_taken"), reason,
                            "the other origin is refused"),
                    () -> assertEquals(KitOrigin.MACHINE, fixture.registry.read().registered().get(itemId).origin(),
                            "the item keeps its origin"));
        }
    }

    @Nested
    @DisplayName("A refused item stated again unchanged")
    class Refused {

        private final String itemId = id("sk");
        private KitIntake intake;
        private Path directory;
        private final String provides = "standards:" + word();

        @BeforeEach
        void recordTheSkill() {
            intake = fixture.start();
            directory = write(outside.resolve(id("a")), skillFiles());
            var waiting = proposed(intake.add(directoryRequest(itemId, directory)));
            recorded(intake.confirm(waiting, fixture.confirmation(QUARKUS_LABELS, provides)));
            fixture.registry.refuse(itemId, "content_refused", entry -> true);
        }

        @Test
        @DisplayName("a refused skill added again reaches the confirmation and ends active")
        void refusedSkill() {
            var waiting = proposed(intake.add(directoryRequest(itemId, directory)));
            var item = recorded(intake.confirm(waiting, fixture.confirmation(QUARKUS_LABELS, provides)));

            assertEquals(KitStatus.active(), item.status(), "the confirmation makes the skill active");
        }

    }

    @Nested
    @DisplayName("A refused server stated again unchanged")
    class RefusedServer {

        private static final ItemLabels LABELS = new ItemLabels("general", Set.of(), Set.of("ui"), Set.of());

        private final String serverId = id("s");
        private final String address = "https://" + word() + ".example/mcp";
        private final String provides = "browser:" + word();
        private KitIntake intake;

        @BeforeEach
        void recordTheServer() {
            var tools = List.of(tool(id("t")));
            expect(fixture.connector.tools(eq(KitSourceKind.REMOTE), anyString(), anyObject()))
                    .andReturn(new Fetch.Done<>(tools)).anyTimes();
            intake = fixture.start();
            var server = KitIntakeRequest.builder().itemId(serverId).kind(KitItemKind.SERVER).origin(KitOrigin.MACHINE)
                    .sourceKind(KitSourceKind.REMOTE).location(address).build();
            recorded(intake.confirm(proposed(intake.add(server)), fixture.confirmation(LABELS, provides)));
            fixture.registry.refuse(serverId, "tools_changed", entry -> true);
        }

        @Test
        @DisplayName("a refused server added again reaches the confirmation and ends active")
        void refusedServer() {
            var server = KitIntakeRequest.builder().itemId(serverId).kind(KitItemKind.SERVER).origin(KitOrigin.MACHINE)
                    .sourceKind(KitSourceKind.REMOTE).location(address).build();
            var waiting = proposed(intake.add(server));
            var item = recorded(intake.confirm(waiting, fixture.confirmation(LABELS, provides)));

            assertEquals(KitStatus.active(), item.status(), "the confirmation makes the server active");
        }
    }

    /** How a registered item is stated again. */
    enum Again {
        ADDED, UPDATED
    }
}
