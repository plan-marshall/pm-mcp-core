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

import static de.planmarshall.runtime.kit.KitItemFixtures.commit;
import static de.planmarshall.runtime.kit.KitItemFixtures.id;
import static de.planmarshall.runtime.kit.KitItemFixtures.item;
import static de.planmarshall.runtime.kit.KitItemFixtures.server;
import static de.planmarshall.runtime.kit.KitItemFixtures.skill;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.kit.LicenceReadFrom;
import de.planmarshall.core.store.StoreRefusal;

/**
 * The closed document {@code kit/registry.json} (PM-SKILL-6): every item, status, verdict and shipped entry is read
 * back as it was written, and a document that breaks a rule is refused whole. The member names and the refused texts
 * are the document's contract; the values of the records are generated.
 */
@EnableGeneratorController
@DisplayName("Kit registry codec")
class KitRegistryCodecTest {

    private static final Path FILE = Path.of("registry.json");

    private static KitRegistryCodec.Document document(KitItemRecord... items) {
        return KitRegistryCodec.Document.of(List.of(items), List.of(), Generators.longs(1, 1_000_000).next());
    }

    private static String text(KitRegistryCodec.Document document) {
        return new String(KitRegistryCodec.write(document), UTF_8);
    }

    private static KitRegistryCodec.Document read(String document) {
        return KitRegistryCodec.read(FILE, document.getBytes(UTF_8));
    }

    private static void assertRoundTrip(KitRegistryCodec.Document document) {
        var written = KitRegistryCodec.write(document);
        var read = KitRegistryCodec.read(FILE, written);

        assertAll(
                () -> assertEquals(document, read, "the document is read back as it was"),
                () -> assertArrayEquals(written, KitRegistryCodec.write(read),
                        "a second write changes no byte"));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(KitSourceKind.class)
    @DisplayName("an item of every source kind survives a round trip")
    void sourceKindsRoundTrip(KitSourceKind kind) {
        assertRoundTrip(document(item(id("a"), kind)));
    }

    @Test
    @DisplayName("every status, an untrusted verdict, a project's origin and a reference item survive a round trip")
    void statesRoundTrip() {
        var update = skill(id("b"));
        var newPin = new KitSource(KitSourceKind.GIT, update.source().location(), update.source().subpath(),
                commit(), null);

        assertRoundTrip(document(
                skill(id("a")).toBuilder().status(KitStatus.refused("rule: \"frontmatter\"")).build(),
                update.toBuilder().status(KitStatus.updateAvailable(newPin)).build(),
                skill(id("c")).toBuilder().verdicts(KitVerdicts.acceptedAsUntrusted("read by hand")).build(),
                skill(id("d")).toBuilder().origin(KitOrigin.project("my-project")).reference(true)
                        .refines("practice:testing").licence(new KitLicence("MIT", "notice", "Brand",
                                LicenceReadFrom.SOURCE_REPOSITORY)).build(),
                server(id("e"), KitSourceKind.TEMPLATE).toBuilder()
                        .server(new KitServer(false, null, 30, List.of())).build()));
    }

    @Test
    @DisplayName("a switched off and a replaced shipped item are kept as entries of origin shipped")
    void shippedEntriesRoundTrip() {
        var replacing = skill(id("a"));
        var document = KitRegistryCodec.Document.of(List.of(replacing),
                List.of(ShippedOverride.switchedOff(id("x")), ShippedOverride.replacedBy(id("y"), replacing.id())),
                7L);

        assertRoundTrip(document);
        assertTrue(text(document).contains("\"origin\":\"shipped\",\"replaced_by\":\"" + replacing.id() + "\""),
                "the entry names its replacement");
    }

    static Stream<Arguments> refusedDocuments() {
        return Stream.of(
                Arguments.of("an undeclared member of the document", "\"revision\":", "\"extra\":1,\"revision\":",
                        "undeclared field 'extra'"),
                Arguments.of("an undeclared member of an item", "\"kind\":\"skill\"",
                        "\"kind\":\"skill\",\"extra\":1", "undeclared field 'extra'"),
                Arguments.of("an undeclared member of a source", "\"location\":", "\"extra\":1,\"location\":",
                        "undeclared field 'extra'"),
                Arguments.of("an undeclared member of the verdicts", "\"level_1\":", "\"extra\":1,\"level_1\":",
                        "undeclared field 'extra'"),
                Arguments.of("an undeclared member of the labels", "\"ecosystem\":", "\"extra\":1,\"ecosystem\":",
                        "undeclared field 'extra'"),
                Arguments.of("an undeclared member of the licence", "\"notice\":", "\"extra\":1,\"notice\":",
                        "undeclared field 'extra'"),
                Arguments.of("an undeclared member of the status", "\"state\":", "\"extra\":1,\"state\":",
                        "undeclared field 'extra'"),
                Arguments.of("an unknown kind", "\"kind\":\"skill\"", "\"kind\":\"plugin\"", "plugin"),
                Arguments.of("an unknown source kind", "\"kind\":\"archive\"", "\"kind\":\"tarball\"", "tarball"),
                Arguments.of("an unknown status", "\"state\":\"active\"", "\"state\":\"paused\"", "paused"),
                Arguments.of("an unknown level 1 verdict", "\"level_1\":\"passed\"", "\"level_1\":\"maybe\"",
                        "maybe"),
                Arguments.of("an unknown screener verdict", "\"screener\":\"clean\"", "\"screener\":\"odd\"", "odd"),
                Arguments.of("a label named twice", "\"technologies\":[\"quarkus\"",
                        "\"technologies\":[\"quarkus\",\"quarkus\"", "twice"),
                Arguments.of("an unknown use", "\"use\":null", "\"use\":\"rule\"", "rule"),
                Arguments.of("an untrusted mark without its verdict", "\"untrusted\":false", "\"untrusted\":true",
                        "untrusted"),
                Arguments.of("a missing release URL", ",\"release_url\":null", "", "release_url_missing"),
                Arguments.of("a release URL that is not HTTPS", "\"release_url\":null",
                        "\"release_url\":\"http://host.example/latest\"", "'release_url'"),
                Arguments.of("a missing member of an item", ",\"provides\":null", "", "'provides'"),
                Arguments.of("a negative revision", "\"revision\":3", "\"revision\":-3", "revision"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedDocuments")
    @DisplayName("a document that breaks its closed shape is refused, naming what breaks it")
    void refused(String name, String member, String replacement, String named) {
        var item = skill(id("a"), KitSourceKind.ARCHIVE).toBuilder().provides(null).build();
        var stated = item.toBuilder().source(new KitSource(KitSourceKind.ARCHIVE, item.source().location(), null,
                item.source().pin(), KitReleaseUrl.none())).build();
        var valid = text(KitRegistryCodec.Document.of(List.of(stated), List.of(), 3L));
        var broken = valid.replaceFirst(Pattern.quote(member),
                Matcher.quoteReplacement(replacement));
        assertNotEquals(valid, broken, "the case must change the valid document");

        var refusal = assertThrows(StoreRefusal.class, () -> read(broken), "the document should be refused");

        assertAll(
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, refusal.outcome(),
                        "the document is unreadable"),
                () -> assertTrue(refusal.getMessage().contains(named), "the refusal names what breaks it"));
    }

    @Test
    @DisplayName("a licence without read_from or with another read_from is refused")
    void licenceReadFromRequired() {
        var valid = text(document(skill(id("a"))));
        var absent = valid.replace(",\"read_from\":\"artefact\"", "");
        var unknown = valid.replace("\"read_from\":\"artefact\"", "\"read_from\":\"readme\"");

        assertAll(
                () -> assertNotEquals(valid, absent, "the case must change the valid document"),
                () -> assertThrows(StoreRefusal.class, () -> read(absent),
                        "a stated licence without read_from is refused"),
                () -> assertThrows(StoreRefusal.class, () -> read(unknown),
                        "a licence with another read_from is refused"));
    }

    @Test
    @DisplayName("a licence of each read_from survives a round trip")
    void licenceReadFromRoundTrip() {
        assertRoundTrip(document(
                skill(id("a")).toBuilder().licence(new KitLicence("MIT", null, null,
                        LicenceReadFrom.ARTEFACT)).build(),
                skill(id("b")).toBuilder().licence(new KitLicence("MIT", null, null,
                        LicenceReadFrom.SOURCE_REPOSITORY)).build()));
    }

    @Test
    @DisplayName("a source whose pin is missing or null is refused as pin_missing on read")
    void pinMissingOnRead() {
        var item = skill(id("a"));
        var pin = "\"pin\":\"" + item.source().pin() + "\"";
        var valid = text(document(item));

        var withoutPin = valid.replace("," + pin, "");
        var nullPin = valid.replace(pin, "\"pin\":null");

        var absent = assertThrows(StoreRefusal.class, () -> read(withoutPin),
                "an absent pin should be refused");
        var none = assertThrows(StoreRefusal.class, () -> read(nullPin),
                "a null pin should be refused");

        assertAll(
                () -> assertTrue(absent.getMessage().contains("pin_missing"), "an absent pin is pin_missing"),
                () -> assertTrue(none.getMessage().contains("pin_missing"), "a null pin is pin_missing"));
    }

    @Test
    @DisplayName("a shipped entry carries its switch-off or replacement alone")
    void shippedEntryIsClosed() {
        var shipped = id("x");
        var valid = text(KitRegistryCodec.Document.of(List.of(), List.of(ShippedOverride.switchedOff(shipped)), 1L));
        var itemMember = valid.replace("\"replaced_by\":null", "\"replaced_by\":null,\"provides\":null");
        var absentItem = valid.replace("\"replaced_by\":null", "\"replaced_by\":\"absent-item\"");
        var otherOrigin = valid.replace("\"origin\":\"shipped\"", "\"origin\":\"machine\"");

        assertAll(
                () -> assertThrows(StoreRefusal.class, () -> read(itemMember),
                        "a shipped entry holds no item member"),
                () -> assertThrows(StoreRefusal.class, () -> read(absentItem),
                        "a replacement must be a registered item"),
                () -> assertThrows(StoreRefusal.class, () -> read(otherOrigin),
                        "only a shipped entry names a replacement"));
    }

    @Test
    @DisplayName("a server entry is read with its tool schemas as they were fetched and refuses another credential key")
    void serverEntry() {
        var server = server(id("s"), KitSourceKind.REMOTE);
        var valid = text(document(server));
        var foreignKey = valid.replace("\"mcp-" + server.id() + "\"", "\"mcp-other\"");
        var memberTwice = valid.replace("\"input_schema\":{", "\"input_schema\":{\"type\":1,");
        var toolMember = valid.replace("\"tools\":[{", "\"tools\":[{\"extra\":1,");
        var serverMember = valid.replace("\"server\":{", "\"server\":{\"extra\":1,");

        assertAll(
                () -> assertEquals(server.server(), read(valid).items().get(server.id()).server(),
                        "the tool list is read back unchanged"),
                () -> assertThrows(StoreRefusal.class, () -> read(foreignKey),
                        "a foreign credential key is refused"),
                () -> assertThrows(StoreRefusal.class, () -> read(memberTwice),
                        "a schema member named twice is refused"),
                () -> assertThrows(StoreRefusal.class, () -> read(toolMember),
                        "an undeclared tool member is refused"),
                () -> assertThrows(StoreRefusal.class, () -> read(serverMember),
                        "an undeclared server member is refused"));
    }

    @ParameterizedTest(name = "{0} seconds")
    @ValueSource(longs = {0L, Integer.MAX_VALUE + 1L})
    @DisplayName("a call timeout out of its range is refused on read")
    void timeoutOnRead(long seconds) {
        var valid = text(document(server(id("s"), KitSourceKind.REMOTE)));
        var broken = valid.replace("\"connect_timeout_seconds\":5", "\"connect_timeout_seconds\":" + seconds);
        assertNotEquals(valid, broken, "the case must change the valid document");

        assertThrows(StoreRefusal.class, () -> read(broken), "the timeout should be refused");
    }

    @Test
    @DisplayName("an id has one entry, and a shipped entry names ids of the grammar and never itself")
    void oneEntryPerId() {
        var item = skill(id("a"));
        var twice = List.of(item, item);
        var off = List.of(ShippedOverride.switchedOff(item.id()));
        var itemList = List.of(item);

        assertAll(
                () -> assertThrows(KitRefusal.class, () -> KitRegistryCodec.Document.of(twice, List.of(), 1L),
                        "an id used twice should be refused"),
                () -> assertThrows(KitRefusal.class, () -> KitRegistryCodec.Document.of(itemList, off, 1L),
                        "an id has no entry of both forms"),
                () -> assertThrows(KitRefusal.class, () -> ShippedOverride.switchedOff("Not-An-Id"),
                        "a shipped id outside its grammar is refused"),
                () -> assertThrows(KitRefusal.class, () -> ShippedOverride.replacedBy("shipped-item", "Not-An-Id"),
                        "a replacement outside its grammar is refused"),
                () -> assertThrows(KitRefusal.class,
                        () -> ShippedOverride.replacedBy("shipped-item", "shipped-item"),
                        "an item never replaces itself"));
    }

    @Test
    @DisplayName("another format version is refused before any member is read")
    void formatVersion() {
        var refusal = assertThrows(StoreRefusal.class,
                () -> read("{\"format_version\":2,\"revision\":1,\"unknown\":{}}"),
                "a newer format version is refused");

        assertEquals(StoreRefusal.Outcome.FORMAT_NEWER, refusal.outcome(), "the refusal names the version");
    }
}
