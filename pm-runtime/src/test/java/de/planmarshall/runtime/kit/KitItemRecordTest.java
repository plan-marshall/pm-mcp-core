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

import static de.planmarshall.runtime.kit.KitItemFixtures.digest;
import static de.planmarshall.runtime.kit.KitItemFixtures.id;
import static de.planmarshall.runtime.kit.KitItemFixtures.server;
import static de.planmarshall.runtime.kit.KitItemFixtures.skill;
import static de.planmarshall.runtime.kit.KitItemFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.kit.ItemLabels;

/**
 * The record of one registered kit item (PM-SKILL-6): the rules between its members that no single member states. The
 * grammars, the origins and the reason codes are contracts; ids, digests and texts are generated.
 */
@EnableGeneratorController
@DisplayName("Kit item record")
class KitItemRecordTest {

    static Stream<Arguments> brokenItems() {
        return Stream.of(
                broken("an id outside its grammar", item -> item.id("Not-An-Id")),
                broken("a server's source under a skill", item -> item.source(
                        server(id("s"), KitSourceKind.REMOTE).source())),
                broken("the origin shipped", item -> item.origin(KitOrigin.SHIPPED)),
                broken("a skill without SKILL.md", item -> item.digests(Map.of("notes.md", digest()))),
                broken("a file path that leaves the skill",
                        item -> item.digests(Map.of("SKILL.md", digest(), "../x", digest()))),
                broken("a digest that is no SHA-256", item -> item.digests(Map.of("SKILL.md", "abc"))),
                broken("a provides outside its grammar", item -> item.provides("testing")),
                broken("a refines outside its grammar", item -> item.refines("Testing:Java")),
                broken("a label outside its grammar", item -> item.labels(
                        new ItemLabels("java", Set.of("Quarkus!"), Set.of(),
                                Set.of()))),
                broken("technologies without an ecosystem", item -> item.labels(
                        new ItemLabels(null, Set.of("quarkus"), Set.of(),
                                Set.of()))),
                broken("the server member under a skill", item -> item.server(
                        server(id("s"), KitSourceKind.REMOTE).server())),
                broken("an active item whose level 1 was refused", item -> item.verdicts(
                        new KitVerdicts(KitVerdicts.LevelOne.REFUSED, IntakeVerdict.CLEAN, null))),
                broken("an active item without a screener's verdict", item -> item.verdicts(
                        new KitVerdicts(KitVerdicts.LevelOne.PASSED, null, null))),
                broken("an active suspicious item nobody accepted", item -> item.verdicts(
                        new KitVerdicts(KitVerdicts.LevelOne.PASSED, IntakeVerdict.SUSPICIOUS, null))),
                broken("a new pin of another kind", item -> item.status(KitStatus.updateAvailable(
                        skill(id("o"), KitSourceKind.ARCHIVE).source()))),
                broken("a new source at the recorded pin", item -> item.status(
                        KitStatus.updateAvailable(item.build().source()))),
                broken("sends_confirmed on a skill", item -> item.sendsConfirmed(digest())));
    }

    private static Arguments broken(String name, UnaryOperator<KitItemRecord.KitItemRecordBuilder> change) {
        return Arguments.of(name, change);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("brokenItems")
    @DisplayName("an item that breaks a rule between its members is refused")
    void itemRefused(String name, UnaryOperator<KitItemRecord.KitItemRecordBuilder> change) {
        var changed = change.apply(skill(id("a")).toBuilder());

        var refusal = assertThrows(KitRefusal.class, changed::build, "the broken item should be refused");

        assertEquals(KitRefusal.Reason.ITEM_INVALID, refusal.reason(), "the reason names the item");
    }

    @Test
    @DisplayName("a directory source and a remote source are pinned by the digest of the item's own content")
    void contentPins() {
        var directory = skill(id("a"), KitSourceKind.DIRECTORY).toBuilder()
                .digests(KitItemFixtures.skillDigests());
        var replacement = digest();
        var remote = server(id("s"), KitSourceKind.REMOTE).toBuilder()
                .digests(Map.of(KitDigests.TOOL_LIST, replacement)).sendsConfirmed(replacement);

        assertAll(
                () -> assertThrows(KitRefusal.class, directory::build,
                        "another file set does not fit the pin"),
                () -> assertThrows(KitRefusal.class, remote::build,
                        "another tool list does not fit the pin"));
    }

    @Test
    @DisplayName("only a remote server has sends_confirmed, and a local server or skill with one is refused")
    void sendsConfirmedOnlyForRemoteServer() {
        var remote = server(id("r"), KitSourceKind.REMOTE);
        var local = server(id("l"), KitSourceKind.TEMPLATE);
        var localWithDigest = local.toBuilder().sendsConfirmed(digest());
        var skillWithDigest = skill(id("a")).toBuilder().sendsConfirmed(digest());
        var remoteWithOtherDigest = remote.toBuilder().sendsConfirmed(digest());

        assertAll(
                () -> assertEquals(remote.digests().get(KitDigests.TOOL_LIST), remote.sendsConfirmed(),
                        "a remote server holds the digest of its tool list"),
                () -> assertNull(local.sendsConfirmed(),
                        "a local server has no sends_confirmed"),
                () -> assertNull(skill(id("b")).sendsConfirmed(),
                        "a skill has no sends_confirmed"),
                () -> assertThrows(KitRefusal.class, localWithDigest::build,
                        "a local server with sends_confirmed is refused"),
                () -> assertThrows(KitRefusal.class, skillWithDigest::build,
                        "a skill with sends_confirmed is refused"),
                () -> assertThrows(KitRefusal.class, remoteWithOtherDigest::build,
                        "sends_confirmed for another tool list is refused"));
    }

    @Test
    @DisplayName("a server id has 2 to 16 characters")
    void serverIdBounds() {
        var shortest = "ab";
        var longest = "a" + "b".repeat(15);

        assertAll(
                () -> assertFalse(KitGrammar.SERVER_ID.matcher("a").matches(),
                        "the server_id grammar refuses one character"),
                () -> assertTrue(KitGrammar.SERVER_ID.matcher(shortest).matches(),
                        "the server_id grammar admits two characters"),
                () -> assertTrue(KitGrammar.SERVER_ID.matcher(longest).matches(),
                        "the server_id grammar admits sixteen characters"),
                () -> assertThrows(KitRefusal.class, () -> server("a", KitSourceKind.TEMPLATE),
                        "a server id of one character is refused"),
                () -> assertEquals(shortest, server(shortest, KitSourceKind.TEMPLATE).id(),
                        "an id of two characters passes"),
                () -> assertEquals(longest, server(longest, KitSourceKind.TEMPLATE).id(),
                        "an id of sixteen characters passes"));
    }

    @Test
    @DisplayName("a server has its members and exactly the digest of its tool list, and its tools have a name")
    void serverContent() {
        var withoutMembers = server(id("t"), KitSourceKind.TEMPLATE).toBuilder().server(null);
        var withFiles = server(id("s"), KitSourceKind.TEMPLATE).toBuilder().digests(KitItemFixtures.skillDigests());

        assertAll(
                () -> assertThrows(KitRefusal.class, withoutMembers::build, "a server without members is refused"),
                () -> assertThrows(KitRefusal.class, withFiles::build, "a server without its tool list is refused"),
                () -> assertThrows(KitRefusal.class, () -> KitItemFixtures.tool(" "),
                        "a tool without a name is refused"));
    }

    static Stream<Arguments> brokenStates() {
        var source = skill(id("a")).source();
        return Stream.of(
                Arguments.of(KitStatus.State.REFUSED, null, null),
                Arguments.of(KitStatus.State.REFUSED, " ", null),
                Arguments.of(KitStatus.State.REFUSED, "level_1", source),
                Arguments.of(KitStatus.State.ACTIVE, "level_1", null),
                Arguments.of(KitStatus.State.ACTIVE, null, source),
                Arguments.of(KitStatus.State.UPDATE_AVAILABLE, null, null),
                Arguments.of(KitStatus.State.UPDATE_AVAILABLE, "level_1", source));
    }

    @ParameterizedTest(name = "{0}, reason {1}")
    @MethodSource("brokenStates")
    @DisplayName("a reason belongs to a refused item alone, and a new source to an available update alone")
    void statusRefused(KitStatus.State state, String reason, KitSource newSource) {
        assertThrows(KitRefusal.class, () -> new KitStatus(state, reason, newSource),
                "the contradicting status is refused");
    }

    @Test
    @DisplayName("the digest of a file set ignores its order and sees every change")
    void treeDigest() {
        var first = digest();
        var second = digest();
        var ordered = new LinkedHashMap<String, String>();
        ordered.put("SKILL.md", first);
        ordered.put("a.md", second);
        var reversed = new LinkedHashMap<String, String>();
        reversed.put("a.md", second);
        reversed.put("SKILL.md", first);

        assertAll(
                () -> assertEquals(KitDigests.treeDigest(ordered), KitDigests.treeDigest(reversed),
                        "the order of the files does not matter"),
                () -> assertNotEquals(KitDigests.treeDigest(ordered),
                        KitDigests.treeDigest(Map.of("SKILL.md", second, "a.md", first)),
                        "swapped contents change the digest"),
                () -> assertNotEquals(KitDigests.treeDigest(ordered), KitDigests.treeDigest(Map.of("SKILL.md", first)),
                        "a removed file changes the digest"));
    }

    @Test
    @DisplayName("only an accepted suspicious verdict sets untrusted")
    void untrusted() {
        var accepted = KitVerdicts.acceptedAsUntrusted("reviewed by hand: " + word());

        assertAll(
                () -> assertTrue(accepted.untrusted(), "an accepted item stays marked untrusted"),
                () -> assertFalse(KitVerdicts.clean().untrusted(), "a clean item is not marked"),
                () -> assertTrue(accepted.passed(), "an accepted item may be active"),
                () -> assertDoesNotThrow(() -> skill(id("a")).toBuilder().verdicts(accepted).build(),
                        "an accepted item may be recorded active"),
                () -> assertThrows(KitRefusal.class, () -> new KitVerdicts(KitVerdicts.LevelOne.PASSED,
                        IntakeVerdict.CLEAN, "why"), "a clean verdict needs no acceptance"),
                () -> assertThrows(KitRefusal.class, () -> KitVerdicts.acceptedAsUntrusted(" "),
                        "an acceptance states its reason"));
    }

    @Test
    @DisplayName("a server's credential key is mcp-<server_id>, and only where it is authenticated")
    void credentialKey() {
        var serverId = id("s");
        var authenticated = server(serverId, KitSourceKind.TEMPLATE);
        var hyphenated = authenticated.toBuilder().id("my-server");
        var open = authenticated.toBuilder().server(new KitServer(false, null, null, List.of())).build();

        assertAll(
                () -> assertEquals(Optional.of("mcp-" + serverId), authenticated.credentialKey(),
                        "an authenticated server names its key"),
                () -> assertEquals(Optional.empty(), open.credentialKey(), "an open server has no key"),
                () -> assertEquals(Optional.empty(), skill(id("a")).credentialKey(), "a skill has no credential key"),
                () -> assertThrows(KitRefusal.class, hyphenated::build,
                        "a server id carries no hyphen"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(ints = {0, -1})
    @DisplayName("a call timeout below one second is refused")
    void timeoutRefused(int seconds) {
        assertAll(
                () -> assertThrows(KitRefusal.class, () -> new KitServer(false, seconds, null, List.of()),
                        "the connect timeout has a minimum"),
                () -> assertThrows(KitRefusal.class, () -> new KitServer(false, null, seconds, List.of()),
                        "the read timeout has a minimum"));
    }

    @Test
    @DisplayName("a tool list names every tool once")
    void toolsOnce() {
        var tools = List.of(KitItemFixtures.tool("open"), KitItemFixtures.tool("open"));

        assertThrows(KitRefusal.class, () -> new KitServer(false, null, null, tools),
                "a repeated tool name should be refused");
    }

    @Test
    @DisplayName("an origin is machine, shipped or one project")
    void origins() {
        assertAll(
                () -> assertEquals("project:my-project", KitOrigin.project("my-project").value(),
                        "a project's origin names the project"),
                () -> assertEquals(Optional.of("my-project"), KitOrigin.project("my-project").projectId(),
                        "the project id is read back"),
                () -> assertEquals(Optional.empty(), KitOrigin.MACHINE.projectId(),
                        "the machine's origin names no project"),
                () -> assertThrows(KitRefusal.class, () -> new KitOrigin("team"),
                        "another origin should be refused"),
                () -> assertThrows(KitRefusal.class, () -> new KitOrigin("project:Not An Id"),
                        "a project origin names a project id"));
    }
}
