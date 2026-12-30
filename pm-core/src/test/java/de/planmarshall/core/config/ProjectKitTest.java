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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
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
    /** The part of the machine-config schema the local-config schema refers to. */
    private static final String MACHINE_SCHEMA = "de/planmarshall/core/config/machine-config-reference.schema.json";

    private static String localConfig(String kit) {
        return "{\"format_version\":1,\"revision\":0,\"kit\":" + kit + "}";
    }

    private static Schema schema() {
        return SchemaValidation.compileResolving(
                Map.of(String.valueOf(SchemaResource.load(MACHINE_SCHEMA).get("$id")),
                        SchemaResource.text(MACHINE_SCHEMA)), SchemaResource.text(SCHEMA));
    }

    private static Map<?, ?> kitProperties() {
        var kit = SchemaResource.object(SchemaResource.object(SchemaResource.load(SCHEMA).get("properties")).get("kit"));
        return SchemaResource.object(kit.get("properties"));
    }

    private static Object pattern(Object node) {
        return SchemaResource.object(node).get("pattern");
    }

    private static int occurrences(String text, String needle) {
        var count = 0;
        var index = text.indexOf(needle);
        while (index >= 0) {
            count++;
            index = text.indexOf(needle, index + needle.length());
        }
        return count;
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
        var declared = new HashSet<String>();
        kitProperties().keySet().forEach(name -> declared.add(String.valueOf(name)));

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

    @Test
    @DisplayName("the item id and tool name grammars are the patterns of the schema")
    void grammarsAreTheSchemaPatterns() {
        var properties = kitProperties();
        var items = SchemaResource.object(properties.get("items"));
        var tools = SchemaResource.object(properties.get("tools"));
        var switchedOff = SchemaResource.object(properties.get("switched_off"));
        var replacements = SchemaResource.object(properties.get("replacements"));

        assertAll("the grammars of the kit",
                () -> assertEquals(ProjectKit.ITEM_ID_PATTERN, pattern(items.get("items")),
                        "an item is a kit item id"),
                () -> assertEquals(ProjectKit.ITEM_ID_PATTERN, pattern(tools.get("propertyNames")),
                        "a server of the tools is a kit item id"),
                () -> assertEquals(ProjectKit.TOOL_NAME_PATTERN,
                        pattern(SchemaResource.object(tools.get("additionalProperties")).get("items")),
                        "an allowed tool is a tool name"),
                () -> assertEquals(ProjectKit.ITEM_ID_PATTERN, pattern(switchedOff.get("items")),
                        "a switched-off item is a kit item id"),
                () -> assertEquals(ProjectKit.ITEM_ID_PATTERN, pattern(replacements.get("propertyNames")),
                        "a replaced item is a kit item id"),
                () -> assertEquals(ProjectKit.ITEM_ID_PATTERN, pattern(replacements.get("additionalProperties")),
                        "a replacement is a kit item id"));
    }

    @Test
    @DisplayName("the id grammar and the kit schema patterns are not widened")
    void grammarAndSchemaPatternsAreNotWidened() {
        var schema = SchemaResource.text(SCHEMA);

        // The two pattern texts are the wire format of the schema; a shipped skill's plain name is its id, so the
        // schema admits no shipped form.
        assertAll("the unchanged patterns",
                () -> assertEquals(5, occurrences(schema, "\"pattern\": \"^[a-z][a-z0-9-]{1,47}$\""),
                        "All five kit item id patterns stay unchanged"),
                () -> assertTrue(schema.contains("\"pattern\": \"^[A-Za-z][A-Za-z0-9_.-]{0,63}$\""),
                        "The tool name pattern stays unchanged"),
                () -> assertFalse(schema.contains("shipped:"),
                        "The kit schema does not admit the shipped form"));
    }

    @Test
    @DisplayName("the schema's reference to the machine configuration resolves to its cleanup duration")
    void machineReferenceResolves() {
        // 7 days is the least cleanup duration of the machine-config schema
        var schema = schema();

        assertAll("the referenced cleanup duration",
                () -> assertEquals(List.of(), SchemaValidation.validate(schema,
                                "{\"format_version\":1,\"revision\":0,\"cleanup\":{\"plans_after_days\":7}}"),
                        "the least duration is valid"),
                () -> assertFalse(SchemaValidation.validate(schema,
                                "{\"format_version\":1,\"revision\":0,\"cleanup\":{\"plans_after_days\":6}}").isEmpty(),
                        "a shorter duration is refused"));
    }

    static Stream<Arguments> kitFixtures() {
        return Stream.of(
                Arguments.of("item-id-invalid.json", true, "'kit.items' entry is no kit item id",
                        "{\"items\":[\"an-id\"]}"),
                Arguments.of("tool-name-invalid.json", true, "'kit.tools.server-a' entry is no tool name",
                        "{\"items\":[\"server-a\"],\"tools\":{\"server-a\":[\"a_tool\"]}}"),
                Arguments.of("duplicate-id.json", true, "'kit.items' lists 'item-a' more than once",
                        "{\"items\":[\"item-a\",\"item-b\"]}"),
                Arguments.of("replacement-not-id.json", true, "'kit.replacements.shipped-x' names no kit item id",
                        "{\"items\":[\"item-a\"],\"replacements\":{\"shipped-x\":\"item-a\"}}"),
                Arguments.of("replacement-unknown.json", false,
                        "'kit.replacements.shipped-x' names no switched-on item: item-b",
                        "{\"items\":[\"item-b\"],\"replacements\":{\"shipped-x\":\"item-b\"}}"),
                Arguments.of("server-not-switched-on.json", false,
                        "'kit.tools' names item 'server-b' that the project did not switch on",
                        "{\"items\":[\"server-b\"],\"tools\":{\"server-b\":[\"tool_one\"]}}"),
                Arguments.of("switched-off-and-replaced.json", false, "'kit' switches off and replaces 'shipped-x'",
                        "{\"items\":[\"item-a\"],\"switched_off\":[\"shipped-y\"],"
                                + "\"replacements\":{\"shipped-x\":\"item-a\"}}"),
                Arguments.of("item-and-switched-off.json", false, "'kit' switches on and switches off 'item-a'",
                        "{\"items\":[\"item-a\"],\"switched_off\":[\"item-b\"]}"),
                Arguments.of("replaced-by-itself.json", false, "'kit.replacements' replaces 'item-a' by itself",
                        "{\"items\":[\"item-a\"],\"replacements\":{\"item-b\":\"item-a\"}}"),
                Arguments.of("replacement-circle.json", false,
                        "'kit.replacements' replaces in a circle: item-a, item-b",
                        "{\"items\":[\"item-a\",\"item-b\"],"
                                + "\"replacements\":{\"item-a\":\"item-b\",\"shipped-x\":\"item-a\"}}"),
                Arguments.of("replacement-into-a-circle.json", false,
                        "'kit.replacements' replaces in a circle: item-a, item-b",
                        "{\"items\":[\"item-a\",\"item-b\"],"
                                + "\"replacements\":{\"shipped-x\":\"item-a\",\"shipped-y\":\"item-a\"}}"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("kitFixtures")
    @DisplayName("each refusing fixture is one value_out_of_domain at /kit naming its rule; its control is read")
    void refusingFixture(String name, boolean refusedBySchema, String rule, String control) {
        var document = SchemaResource.text(KIT_FIXTURES + name);
        var schema = schema();

        var reading = ConfigFileReader.read(ConfigFileReader.Kind.LOCAL_CONFIG, document);
        var controlReading = ConfigFileReader.read(ConfigFileReader.Kind.LOCAL_CONFIG, localConfig(control));

        assertAll("the refusing fixture " + name,
                () -> assertEquals(ConfigFileReader.Status.INVALID, reading.status(),
                        "the closed reader should refuse the fixture"),
                () -> assertEquals(List.of(ConfigFinding.Code.VALUE_OUT_OF_DOMAIN),
                        reading.findings().stream().map(ConfigFinding::code).toList(),
                        "the one finding is value_out_of_domain"),
                () -> assertEquals(List.of("/kit"), reading.findings().stream().map(ConfigFinding::pointer).toList(),
                        "the finding points at the kit"),
                () -> assertTrue(reading.findings().stream().allMatch(finding -> finding.reason().contains(rule)),
                        () -> "the reason names the broken rule: " + reading.findings()),
                () -> assertEquals(refusedBySchema, !SchemaValidation.validate(schema, document).isEmpty(),
                        "the schema should refuse exactly the expressible ones"),
                () -> assertTrue(ConfigFileReader.projectKit(controlReading).isPresent(),
                        "the matched control is read as a kit"),
                () -> assertEquals(List.of(), SchemaValidation.validate(schema, localConfig(control)),
                        "the matched control is valid for the schema"));
    }

    @ParameterizedTest
    @EnumSource(value = ConfigFileReader.Kind.class, names = "LOCAL_CONFIG", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("a reading of another configuration file is refused instead of answered as a project without a kit")
    void readingOfAnotherKindRefused(ConfigFileReader.Kind kind) {
        var reading = ConfigFileReader.read(kind, null);
        var control = ConfigFileReader.read(ConfigFileReader.Kind.LOCAL_CONFIG, null);

        var refusal = assertThrows(IllegalArgumentException.class, () -> ConfigFileReader.projectKit(reading),
                "a reading of another file carries no kit");

        assertAll("the wrong reading",
                () -> assertTrue(refusal.getMessage().contains(kind.fileName()), "the refusal names the file read"),
                () -> assertTrue(ConfigFileReader.projectKit(control).isEmpty(),
                        "an absent local configuration has no kit"));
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
        var document = SchemaResource.text(KIT_FIXTURES + "unknown-member.json");
        var schema = schema();

        var reading = ConfigFileReader.read(ConfigFileReader.Kind.LOCAL_CONFIG, document);

        assertAll("the unknown kit member",
                () -> assertEquals(ConfigFileReader.Status.INVALID, reading.status(),
                        "an unknown kit member should invalidate the file"),
                () -> assertEquals(ConfigFinding.Code.UNKNOWN_CONFIG_KEY, reading.findings().getFirst().code(),
                        "the finding should be unknown_config_key"),
                () -> assertEquals("/kit/mystery", reading.findings().getFirst().pointer(),
                        "the finding should name the member's pointer"),
                () -> assertTrue(reading.findings().getFirst().reason().contains("local-config.kit.mystery"),
                        "the reason should name the undeclared key"),
                () -> assertFalse(SchemaValidation.validate(schema, document).isEmpty(),
                        "the closed schema should refuse the member"));
    }

    @Test
    @DisplayName("Should write the member it reads back, with its items also where there is none")
    void roundTripsItsMember() {
        var server = "s" + CoreGenerators.lowerCaseWords(4, 10).next();
        var shipped = "shipped-" + CoreGenerators.lowerCaseWords(4, 10).next();
        var kit = new ProjectKit(Set.of(server), Map.of(server, Set.of("read.page", "Click_2")),
                Set.of("off-" + CoreGenerators.lowerCaseWords(4, 10).next()), Map.of(shipped, server));
        var empty = ProjectKit.ofItems(List.of());

        assertAll(
                () -> assertEquals(kit, ProjectKit.from(kit.toNode()), "Every member should be read back"),
                () -> assertEquals(empty, ProjectKit.from(empty.toNode()), "The empty choice should be read back"),
                () -> assertTrue(empty.toNode().member("items").isPresent(), "An empty choice should name its items"));
    }
}
