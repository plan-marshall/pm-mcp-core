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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.networknt.schema.Schema;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.store.QualificationSettings;
import de.planmarshall.core.store.SchemaParity;

/**
 * The project-configuration schema files of {@code store-schemas/07} and {@code store-schemas/08} are the files of
 * {@code de.planmarshall.core.config}, and the one configuration codec that exists — {@link QualificationSettings} for
 * {@code local-config.json}'s {@code settings.qualification} — keeps parity with the file: its members and its bounds
 * are the file's. The four other configuration files have no codec yet; their tests are the task of the package that
 * builds it.
 */
@EnableGeneratorController
@DisplayName("Project configuration schema parity")
class ProjectConfigurationSchemaParityTest {

    private static final String DIRECTORY = "de/planmarshall/core/config/";
    private static final List<String> FILES = List.of("config-project.schema.json",
            "config-workflow.schema.json", "config-domains.schema.json", "config-build-map.schema.json",
            "local-config.schema.json");
    private static final String LOCAL_CONFIG = DIRECTORY + "local-config.schema.json";

    private static Map<?, ?> object(Object value) {
        return (Map<?, ?>) value;
    }

    private static Map<?, ?> qualification() {
        var local = object(SchemaResource.parse(SchemaResource.text(LOCAL_CONFIG)));
        var settings = object(object(local.get("$defs")).get("settings"));
        return object(object(settings.get("properties")).get("qualification"));
    }

    private static List<String> componentNames() {
        return Arrays.stream(QualificationSettings.class.getRecordComponents()).map(RecordComponent::getName)
                .map(ProjectConfigurationSchemaParityTest::snake).toList();
    }

    private static String snake(String name) {
        return name.replaceAll("([A-Z])", "_$1").toLowerCase(Locale.ROOT);
    }

    @Test
    @DisplayName("every configuration schema file is a JSON object with its id and format version 1")
    void filesAreSchemas() {
        assertAll(FILES.stream().map(file -> (Executable) () -> {
            var schema = object(SchemaResource.parse(SchemaResource.text(DIRECTORY + file)));

            assertAll(
                    () -> assertInstanceOf(String.class, schema.get("$id"), file + " should carry its id"),
                    () -> assertEquals(1, ((Number) object(object(schema.get("properties")).get("format_version"))
                            .get("const")).intValue(), file + " should stay at format version 1"));
        }));
    }

    @Test
    @DisplayName("the qualification settings keep parity with the local-config file")
    void qualificationParity() {
        var qualification = qualification();
        var properties = object(qualification.get("properties"));

        assertAll(
                () -> assertEquals(componentNames(), properties.keySet().stream().map(String::valueOf).toList(),
                        "the settings components should equal the schema"),
                () -> assertNull(qualification.get("required"),
                        "the file declares no required settings member"),
                () -> assertEquals(100, ((Number) object(properties.get("agreement_level")).get("maximum")).intValue(),
                        "the agreement level maximum stays 100"),
                () -> assertEquals(QualificationSettings.DEFAULT_AGREEMENT_LEVEL,
                        ((Number) object(properties.get("agreement_level")).get("default")).intValue(),
                        "the compiled default should equal the file's"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new QualificationSettings(101, QualificationSettings.DEFAULT_ALLOWED_GAP, List.of(),
                                false),
                        "the settings refuse a level above the maximum"));
    }

    @Nested
    @DisplayName("The GitHub code scanning integration")
    class CodeScanningIntegration {

        private static Schema projectSchema() {
            return SchemaValidation.compile(SchemaResource.text(DIRECTORY + "config-project.schema.json"));
        }

        private static String projectConfig(String toolsJson) {
            return "{\"format_version\":1,\"integrations\":{\"github-code-scanning\":{\"tools\":" + toolsJson + "}}}";
        }

        @Test
        @DisplayName("accepts the integration with a non-empty tools list")
        void acceptsNonEmptyTools() {
            String tool = Generators.letterStrings(3, 12).next();
            var schema = projectSchema();
            var document = projectConfig("[\"" + tool + "\"]");
            var errors = SchemaValidation.validate(schema, document);
            var reading = ConfigFileReader.read(ConfigFileReader.Kind.PROJECT, document);

            assertAll("The valid code scanning configuration",
                    () -> assertTrue(errors.isEmpty(), "a non-empty tools list should validate"),
                    () -> assertTrue(reading.usable(), "the closed reader should accept the key"));
        }

        @Test
        @DisplayName("accepts 64 tool names and refuses 65 in the schema and the reader")
        void boundsTheToolListAtSixtyFour() {
            var names = new ArrayList<String>();
            for (int index = 0; index < 65; index++) {
                names.add("\"" + Generators.letterStrings(3, 12).next() + index + "\"");
            }
            String accepted = projectConfig("[" + String.join(",", names.subList(0, 64)) + "]");
            String refused = projectConfig("[" + String.join(",", names) + "]");
            var schema = projectSchema();

            assertAll("The 64-item tool list bound",
                    () -> assertTrue(SchemaValidation.validate(schema, accepted).isEmpty(),
                            "64 tool names are schema valid"),
                    () -> assertTrue(ConfigFileReader.read(ConfigFileReader.Kind.PROJECT, accepted).usable(),
                            "the closed reader accepts 64 tool names"),
                    () -> assertFalse(SchemaValidation.validate(schema, refused).isEmpty(),
                            "65 tool names are refused by the schema"),
                    () -> assertFalse(ConfigFileReader.read(ConfigFileReader.Kind.PROJECT, refused).usable(),
                            "the closed reader refuses 65 tool names"));
        }

        @Test
        @DisplayName("refuses an empty tool name in the schema and the reader")
        void refusesEmptyToolName() {
            String document = projectConfig("[\"\"]");
            var schema = projectSchema();

            assertAll("The empty tool-name refusal",
                    () -> assertFalse(SchemaValidation.validate(schema, document).isEmpty(),
                            "an empty tool name is refused by the schema"),
                    () -> assertFalse(ConfigFileReader.read(ConfigFileReader.Kind.PROJECT, document).usable(),
                            "the closed reader refuses an empty tool name"));
        }

        @Test
        @DisplayName("counts the tool-name limit in Unicode code points")
        void countsToolNameLimitInCodePoints() {
            String emoji = new String(Character.toChars(0x1F600));
            String acceptedDocument = projectConfig("[\"" + emoji.repeat(128) + "\"]");
            String refusedDocument = projectConfig("[\"" + emoji.repeat(129) + "\"]");
            var schema = projectSchema();

            assertAll("The code point tool-name bound",
                    () -> assertTrue(SchemaValidation.validate(schema, acceptedDocument).isEmpty(),
                            "128 emoji code points are schema valid"),
                    () -> assertTrue(ConfigFileReader.read(ConfigFileReader.Kind.PROJECT, acceptedDocument).usable(),
                            "the closed reader accepts 128 emoji code points"),
                    () -> assertFalse(SchemaValidation.validate(schema, refusedDocument).isEmpty(),
                            "129 emoji code points are refused by the schema"),
                    () -> assertFalse(ConfigFileReader.read(ConfigFileReader.Kind.PROJECT, refusedDocument).usable(),
                            "the closed reader refuses 129 emoji code points"));
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "{\"format_version\":1,\"integrations\":{\"github-code-scanning\":{\"tools\":[]}}}",
                "{\"format_version\":1,\"integrations\":{\"github-code-scanning\":{}}}",
                "{\"format_version\":1,\"integrations\":{\"github-code-scanning\":{\"tools\":[\"CodeQL\"],"
                        + "\"unknown\":true}}}",
                "{\"format_version\":1,\"integrations\":{\"github-code-scanning\":{\"tools\":[42]}}}"})
        @DisplayName("refuses an invalid shape and accepts the matched control")
        void refusesInvalidShape(String invalid) {
            String tool = Generators.letterStrings(3, 12).next();
            var schema = projectSchema();
            var invalidErrors = SchemaValidation.validate(schema, invalid);
            var controlDocument = projectConfig("[\"" + tool + "\"]");
            var controlErrors = SchemaValidation.validate(schema, controlDocument);
            var invalidReading = ConfigFileReader.read(ConfigFileReader.Kind.PROJECT, invalid);
            var controlReading = ConfigFileReader.read(ConfigFileReader.Kind.PROJECT, controlDocument);

            assertAll("The invalid code scanning configuration",
                    () -> assertFalse(invalidErrors.isEmpty(), "the invalid document should be refused"),
                    () -> assertFalse(invalidReading.usable(), "the closed reader should refuse the shape"),
                    () -> assertTrue(controlErrors.isEmpty(), "the matched valid document should validate"),
                    () -> assertTrue(controlReading.usable(), "the closed reader accepts the control"));
        }
    }

    @Test
    @DisplayName("the settings comparison reports a one-sided member")
    void settingsNegativeControls() {
        var qualification = qualification();
        var members = componentNames();

        assertAll(
                () -> assertEquals(List.of(), SchemaParity.memberDiffs(members, qualification),
                        "the unchanged file should equal the settings"),
                () -> assertEquals(List.of("file-only:synthetic_member"),
                        SchemaParity.withFileOnly(members, qualification, "synthetic_member"),
                        "a file-only member should be reported"),
                () -> assertEquals(List.of("record-only:agreement_level"),
                        SchemaParity.withRecordOnly(members, qualification, "agreement_level"),
                        "a record-only member should be reported"));
    }
}
