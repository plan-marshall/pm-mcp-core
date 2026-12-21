/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.config;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.networknt.schema.Schema;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The project's kit ({@code kit} of {@code local-config.json}, Store Schemas § Operator Local Configuration): the
 * typed value read from a valid local-configuration reading, the absence that is not an empty whitelist, and the
 * closed schema and typed reader refusing each rule's fixture below {@code src/test/resources/de/planmarshall/core/
 * config/kit/}.
 */
@EnableGeneratorController
@DisplayName("Project kit")
class ProjectKitTest {

    private static final String SCHEMA = "de/planmarshall/core/config/local-config.schema.json";
    private static final String KIT_FIXTURES = "de/planmarshall/core/config/kit/";
    private static final String MACHINE_SCHEMA =
            "../pm-runtime/src/main/resources/de/planmarshall/runtime/config/machine-config.schema.json";
    private static final String MACHINE_SCHEMA_ID = "https://cuioss.de/planmarshall-mcp/schemas/machine-config.json";

    private static String localConfig(String kit) {
        return "{\"format_version\":1,\"revision\":0,\"kit\":" + kit + "}";
    }

    private static Schema schema() {
        try {
            var machine = Files.readString(Path.of(MACHINE_SCHEMA), UTF_8);
            return SchemaValidation.compileResolving(Map.of(MACHINE_SCHEMA_ID, machine),
                    SchemaResource.text(SCHEMA));
        } catch (IOException e) {
            throw new IllegalStateException("The machine-config schema is unreadable at " + MACHINE_SCHEMA, e);
        }
    }

    @Test
    @DisplayName("the reader returns the typed kit of a valid local configuration")
    void readsTypedKit() {
        var item = CoreGenerators.lowerCaseWords(2, 10).next();
        var server = CoreGenerators.lowerCaseWords(2, 10).next();
        var tool = CoreGenerators.lowerCaseWords(2, 10).next();
        var shippedOff = CoreGenerators.lowerCaseWords(2, 10).next();
        var shipped = CoreGenerators.lowerCaseWords(2, 10).next();
        var document = localConfig("""
                {"items":["%s","%s"],"tools":{"%s":["%s"]},"switched_off":["%s"],\
                "replacements":{"%s":"%s"}}""".formatted(item, server, server, tool, shippedOff, shipped, item));

        var reading = ConfigFileReader.read(ConfigFileReader.Kind.LOCAL_CONFIG, document);
        var kit = ConfigFileReader.projectKit(reading);

        assertAll("the typed kit of the reading",
                () -> assertTrue(reading.usable(), "the configuration file should be valid"),
                () -> assertTrue(kit.isPresent(), "the present kit should be answered"),
                () -> assertEquals(Set.of(item, server), kit.orElseThrow().items(),
                        "the switched-on items should be read"),
                () -> assertEquals(Map.of(server, Set.of(tool)), kit.orElseThrow().tools(),
                        "the server tools should be read"),
                () -> assertEquals(Set.of(shippedOff), kit.orElseThrow().switchedOff(),
                        "the switched-off shipped items should be read"),
                () -> assertEquals(Map.of(shipped, item), kit.orElseThrow().replacements(),
                        "the shipped replacements should be read"));
    }

    @Test
    @DisplayName("the typed member set is the schema's kit member set")
    void membersMatchSchema() {
        var schema = SchemaResource.load(SCHEMA);
        var kit = SchemaResource.object(SchemaResource.object(schema.get("properties")).get("kit"));
        var properties = SchemaResource.object(kit.get("properties"));
        var declared = new HashSet<String>();
        properties.keySet().forEach(name -> declared.add(String.valueOf(name)));

        assertEquals(declared, ProjectKit.members(),
                "the typed members should equal the schema kit members");
    }

    @Test
    @DisplayName("an absent kit is Optional.empty and not an empty whitelist")
    void absentKitIsEmptyOptional() {
        var document = "{\"format_version\":1,\"revision\":0}";

        var reading = ConfigFileReader.read(ConfigFileReader.Kind.LOCAL_CONFIG, document);
        var kit = ConfigFileReader.projectKit(reading);

        assertAll("the absent kit",
                () -> assertTrue(reading.usable(), "a file without a kit should be valid"),
                () -> assertTrue(kit.isEmpty(), "an absent kit should be Optional.empty"));
    }

    @Test
    @DisplayName("an empty whitelist is a present kit the operator chose nothing in")
    void emptyWhitelistIsPresent() {
        var reading = ConfigFileReader.read(ConfigFileReader.Kind.LOCAL_CONFIG, localConfig("{\"items\":[]}"));
        var kit = ConfigFileReader.projectKit(reading);

        assertAll("the empty whitelist",
                () -> assertTrue(kit.isPresent(), "an empty kit should not read as absent"),
                () -> assertTrue(kit.orElseThrow().items().isEmpty(),
                        "the operator chose no item in the empty whitelist"));
    }

    @Test
    @DisplayName("the closed schema accepts a valid kit and refuses an undeclared member")
    void schemaAcceptsTheValidKitAndRefusesAnUnknownMember() {
        var item = CoreGenerators.lowerCaseWords(2, 10).next();
        var valid = localConfig("{\"items\":[\"" + item + "\"]}");
        var unknown = localConfig("{\"items\":[\"" + item + "\"],\"mystery\":true}");

        var schema = schema();

        assertAll("the closed kit schema",
                () -> assertEquals(List.of(), SchemaValidation.validate(schema, valid),
                        "a valid kit validates against the schema"),
                () -> assertFalse(SchemaValidation.validate(schema, unknown).isEmpty(),
                        "an undeclared kit member is refused by the schema"));
    }

    static Stream<Arguments> kitFixtures() {
        return Stream.of(
                Arguments.of("item-id-invalid.json", true),
                Arguments.of("tool-name-invalid.json", true),
                Arguments.of("duplicate-id.json", true),
                Arguments.of("replacement-not-id.json", true),
                Arguments.of("unknown-member.json", true),
                Arguments.of("replacement-unknown.json", false),
                Arguments.of("server-not-switched-on.json", false),
                Arguments.of("switched-off-and-replaced.json", false));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("kitFixtures")
    @DisplayName("each refusing fixture is refused by the closed reader and by the schema where expressible")
    void refusingFixture(String name, boolean refusedBySchema) {
        var document = SchemaResource.text(KIT_FIXTURES + name);
        var reading = ConfigFileReader.read(ConfigFileReader.Kind.LOCAL_CONFIG, document);

        assertAll("the refusing fixture " + name,
                () -> assertEquals(ConfigFileReader.Status.INVALID, reading.status(),
                        "the closed reader should refuse the fixture"),
                () -> assertEquals(refusedBySchema,
                        !SchemaValidation.validate(schema(), document).isEmpty(),
                        "the schema should refuse exactly the expressible ones"));
    }

    @Test
    @DisplayName("a non-object kit is refused by the typed reader")
    void nonObjectKitRefused() {
        var json = "{\"format_version\":1,\"revision\":0,\"kit\":[]}";

        var reading = ConfigFileReader.read(ConfigFileReader.Kind.LOCAL_CONFIG, json);

        assertEquals(ConfigFileReader.Status.INVALID, reading.status(),
                "a non-object kit should make the file invalid");
    }

    @Test
    @DisplayName("the typed reader refuses an unknown kit member by itself")
    void typedReaderRefusesUnknownMember() {
        var node = JsonDocument.parse("{\"items\":[],\"mystery\":true}".getBytes(UTF_8), "kit.json");

        assertThrows(IllegalArgumentException.class, () -> ProjectKit.from(node),
                "an undeclared member should be refused by the typed reader");
    }

    @Test
    @DisplayName("an unknown kit member is reported as unknown_config_key at its pointer")
    void unknownKitMemberReportedAtPointer() {
        var reading = ConfigFileReader.read(ConfigFileReader.Kind.LOCAL_CONFIG,
                localConfig("{\"items\":[],\"mystery\":true}"));

        assertAll("the unknown kit member",
                () -> assertEquals(ConfigFileReader.Status.INVALID, reading.status(),
                        "an unknown kit member should invalidate the file"),
                () -> assertEquals(ConfigFinding.Code.UNKNOWN_CONFIG_KEY, reading.findings().getFirst().code(),
                        "the finding should be unknown_config_key"),
                () -> assertEquals("/kit/mystery", reading.findings().getFirst().pointer(),
                        "the finding should name the member's pointer"));
    }
}
