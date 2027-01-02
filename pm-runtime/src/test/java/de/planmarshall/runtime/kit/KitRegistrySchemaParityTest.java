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
import static de.planmarshall.runtime.kit.KitItemFixtures.item;
import static de.planmarshall.runtime.kit.KitItemFixtures.newer;
import static de.planmarshall.runtime.kit.KitItemFixtures.server;
import static de.planmarshall.runtime.kit.KitItemFixtures.skill;
import static de.planmarshall.runtime.kit.KitSchemaCheck.member;
import static de.planmarshall.runtime.kit.KitSchemaCheck.violations;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.kit.LicenceReadFrom;
import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;
import de.planmarshall.core.store.StoreRefusal;

/**
 * {@link KitRegistryCodec} keeps parity with the schema {@code kit-registry.schema.json} beside it: what the codec
 * writes for every source kind, status and shipped entry is valid, the closed lists are those of the types, and what
 * the codec refuses by shape the schema refuses too.
 */
@EnableGeneratorController
@DisplayName("Kit registry schema parity")
class KitRegistrySchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/runtime/kit/kit-registry.schema.json";
    private static final String REGISTERED = "registeredItem";
    private static final String SHIPPED = "shippedEntry";
    private static final String PINNED = "pinnedSource";
    private static final String RELEASED = "releasedSource";

    private static JsonValue written(List<KitItemRecord> items, List<ShippedOverride> shipped) {
        return JsonValue.parse(KitRegistryCodec.write(KitRegistryCodec.Document.of(items, shipped, 4L)));
    }

    private static JsonValue entry(KitItemRecord item) {
        return member(written(List.of(item), List.of()), "items", item.id());
    }

    private static String sourceDefinition(KitSourceKind kind) {
        return kind.statesReleaseUrl() ? RELEASED : PINNED;
    }

    @Test
    @DisplayName("an empty registry has exactly the schema's members, every one required")
    void documentMembers() {
        var empty = written(List.of(), List.of());
        var names = List.copyOf(((JsonObject) empty).members().keySet());

        assertAll(
                () -> assertEquals(KitSchemaCheck.names(SCHEMA, "properties"), names,
                        "the registry members are the schema's"),
                () -> assertEquals(KitSchemaCheck.strings(SCHEMA, "required"), names,
                        "every registry member is required"),
                () -> assertEquals(List.of(), violations(SCHEMA, empty), "the empty registry is valid"));
    }

    @Test
    @DisplayName("the closed lists of the schema are those of the types")
    void closedLists() {
        assertAll(
                () -> assertEquals(Arrays.stream(KitItemKind.values()).map(KitItemKind::wire).toList(),
                        KitSchemaCheck.strings(SCHEMA, "$defs", REGISTERED, "properties", "kind", "enum"),
                        "the item kinds are the schema's"),
                () -> assertEquals(Arrays.stream(KitSourceKind.values()).filter(KitSourceKind::statesReleaseUrl)
                                .map(KitSourceKind::wire).toList(),
                        KitSchemaCheck.strings(SCHEMA, "$defs", RELEASED, "properties", "kind", "enum"),
                        "the released source kinds are the schema's"),
                () -> assertEquals(Arrays.stream(KitSourceKind.values()).filter(kind -> !kind.statesReleaseUrl())
                                .map(KitSourceKind::wire).toList(),
                        KitSchemaCheck.strings(SCHEMA, "$defs", PINNED, "properties", "kind", "enum"),
                        "the other source kinds are the schema's"),
                () -> assertEquals(Arrays.stream(KitStatus.State.values()).map(KitStatus.State::wire).toList(),
                        KitSchemaCheck.strings(SCHEMA, "$defs", REGISTERED, "properties", "status", "properties",
                                "state", "enum"), "the status states are the schema's"));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(KitSourceKind.class)
    @DisplayName("a written item of every source kind is valid and has every declared member")
    void itemsAreValid(KitSourceKind kind) {
        var entry = entry(item(id("a"), kind));

        assertAll(
                () -> assertEquals(List.of(), violations(SCHEMA, REGISTERED, entry), "the written item is valid"),
                () -> assertEquals(KitSchemaCheck.names(SCHEMA, "$defs", REGISTERED, "properties"),
                        List.copyOf(((JsonObject) entry).members().keySet()),
                        "the item has the schema's members in order"),
                () -> assertEquals(List.of(), violations(SCHEMA, sourceDefinition(kind), member(entry, "source")),
                        "the source is valid for its kind"));
    }

    @Test
    @DisplayName("every status, an untrusted verdict and both shipped entries are valid")
    void statesAreValid() {
        var updated = skill(id("u"));
        var update = entry(updated.toBuilder().status(KitStatus.updateAvailable(newer(updated))).build());
        var refused = entry(skill(id("r")).toBuilder().status(KitStatus.refused("level_1")).reference(true)
                .licence(null).verdicts(KitVerdicts.acceptedAsUntrusted("read by hand")).build());
        var off = id("x");
        var replaced = id("y");
        var document = written(List.of(updated), List.of(ShippedOverride.switchedOff(off),
                ShippedOverride.replacedBy(replaced, updated.id())));
        var shipped = member(document, "items");

        assertAll(
                () -> assertEquals(List.of(), violations(SCHEMA, document), "the whole registry is valid"),
                () -> assertEquals(List.of(), violations(SCHEMA, REGISTERED, update), "an updated item is valid"),
                () -> assertEquals(List.of(), violations(SCHEMA, PINNED, member(update, "status", "new_source")),
                        "the new source is a pinned source"),
                () -> assertEquals(List.of(), violations(SCHEMA, REGISTERED, refused), "a refused item is valid"),
                () -> assertEquals(List.of(), violations(SCHEMA, SHIPPED, member(shipped, off)),
                        "a switched off entry is valid"),
                () -> assertEquals(List.of(), violations(SCHEMA, SHIPPED, member(shipped, replaced)),
                        "a replaced entry is valid"));
    }

    static Stream<Arguments> refusedByTheSchema() {
        return Stream.of(
                Arguments.of("an undeclared item member", REGISTERED, "\"kind\": \"skill\"",
                        "\"extra\": 1, \"kind\": \"skill\""),
                Arguments.of("a missing item member", REGISTERED, "\"provides\": ", "\"provided\": "),
                Arguments.of("an undeclared verdict member", REGISTERED, "\"level_1\": ",
                        "\"extra\": 1, \"level_1\": "),
                Arguments.of("an undeclared source member", RELEASED, "\"pin\": ", "\"extra\": 1, \"pin\": "),
                Arguments.of("a missing pin", RELEASED, "\"pin\": ", "\"was\": "),
                Arguments.of("a missing release URL", RELEASED, "\"release_url\": ", "\"was\": "));
    }

    @Test
    @DisplayName("the schema refuses a credential key whose server id has one character")
    void schemaRefusesOneCharacterCredentialKey() {
        var server = server(id("s"), KitSourceKind.REMOTE);
        var valid = written(List.of(server), List.of()).toJson();
        var broken = valid.replace("\"mcp-" + server.id() + "\"", "\"mcp-a\"");
        assertNotEquals(valid, broken, "the case must change the valid registry");

        assertFalse(violations(SCHEMA, JsonValue.parse(broken.getBytes(UTF_8))).isEmpty(),
                "the schema refuses a one-character server id");
    }

    @Test
    @DisplayName("the schema requires read_from on a stated licence and sends_confirmed on an item")
    void licenceAndSendsConfirmedMembers() {
        assertAll(
                () -> assertEquals(List.of("name", "notice", "reserved_name", "read_from"),
                        KitSchemaCheck.strings(SCHEMA, "$defs", REGISTERED, "properties", "licence", "required"),
                        "the licence names read_from as a required member"),
                () -> assertTrue(KitSchemaCheck.strings(SCHEMA, "$defs", REGISTERED, "required")
                                .contains("sends_confirmed"),
                        "sends_confirmed is a required item member"),
                () -> assertEquals(java.util.Arrays.stream(LicenceReadFrom.values())
                                .map(LicenceReadFrom::wireName).toList(),
                        KitSchemaCheck.strings(SCHEMA, "$defs", REGISTERED, "properties", "licence", "properties",
                                "read_from", "enum"),
                        "the read_from enum is the licence read-from enum"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedByTheSchema")
    @DisplayName("what the codec refuses by shape the schema refuses too")
    void refused(String name, String definition, String member, String replacement) {
        var entry = entry(skill(id("a"), KitSourceKind.ARCHIVE));
        var valid = (RELEASED.equals(definition) ? member(entry, "source") : entry).toJson();
        var broken = valid.replace(member, replacement);
        assertNotEquals(valid, broken, "the case must change the valid value");

        assertFalse(violations(SCHEMA, definition, JsonValue.parse(broken.getBytes(UTF_8))).isEmpty(),
                "the broken value should be refused");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "an empty location        | \"location\": \"[^\"]*\"           | \"location\": \"\"",
            "no digest at all         | \"digests\": \\{[^}]*}            | \"digests\": {}",
            "a digest of another form | (\"digests\": \\{\"[^\"]+\": )\"[^\"]*\" | $1\"abc\"",
            "a concern listed twice   | \"concerns\": \\[[^]]*]           | \"concerns\": [\"data\", \"data\"]",
            "an id out of its grammar | \"items\": \\{\"[^\"]+\"          | \"items\": {\"No Id\""
    })
    @DisplayName("a registry that breaks a bound of the schema is refused by the codec and by the schema")
    void bounds(String name, String member, String replacement) {
        var valid = written(List.of(skill(id("a"))), List.of()).toJson();
        var broken = valid.replaceFirst(member, replacement).getBytes(UTF_8);
        var file = Path.of("registry.json");
        assertNotEquals(valid, new String(broken, UTF_8), "the case must change the valid registry");

        assertAll(
                () -> assertFalse(violations(SCHEMA, JsonValue.parse(broken)).isEmpty(),
                        "the schema should refuse the registry"),
                () -> assertThrows(StoreRefusal.class, () -> KitRegistryCodec.read(file, broken),
                        "the codec should refuse the registry"));
    }
}
