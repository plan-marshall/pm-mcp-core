/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.architecture;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;

/**
 * The closed schema and the degrading reader of the architecture enrichment file
 * {@code .marshall/project-architecture/<module>/enriched.json} (Domain Extensions § Configuration File Kinds,
 * Architecture enrichment; PM-WATCH-EXT-43): the schema is closed at every level, a valid document is returned as
 * present, an absent file is no refusal, and one refusing fixture per rule answers a refusal naming the file.
 */
@EnableGeneratorController
@DisplayName("The architecture enrichment file")
class EnrichmentFileTest {

    private static String module() {
        return Generators.letterStrings(6, 10).next().toLowerCase(Locale.ROOT);
    }

    private static String document(String module, String extra) {
        var prefix = "{\"format_version\": 1, \"module_path\": \"" + module + "\"";
        return extra.isEmpty() ? prefix + "}" : prefix + ", " + extra + "}";
    }

    private static Path write(Path root, String module, String content) throws IOException {
        var file = root.resolve(EnrichmentFile.relativePath(module));
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file;
    }

    private static EnrichmentFile.Refusal refusalOf(Path root, String module, String content) throws IOException {
        write(root, module, content);
        var reading = EnrichmentFile.read(root, module, module);
        var refused = assertInstanceOf(EnrichmentFile.Reading.Refused.class, reading,
                "The invalid document is refused");
        return refused.refusal();
    }

    private static void assertRefusal(Path root, String module, String content, String rule) throws IOException {
        var refusal = refusalOf(root, module, content);
        assertAll("The refusal names file and rule",
                () -> assertEquals(EnrichmentFile.relativePath(module), refusal.file(),
                        "The refusal names the refused file"),
                () -> assertEquals(rule, refusal.rule(), "The refusal names the schema rule"),
                () -> assertFalse(refusal.detail().isBlank(), "The refusal carries its detail"));
    }

    @Nested
    @DisplayName("of the closed schema")
    class Schema {

        @Test
        @DisplayName("is closed at every level and validates the document")
        void isClosedAtEveryLevel() {
            var schema = SchemaResource.load(EnrichmentFile.SCHEMA);
            var keyPackages = SchemaResource.object(
                    SchemaResource.object(schema.get("properties")).get("key_packages"));
            var item = SchemaResource.object(keyPackages.get("items"));

            assertAll("The schema file is closed at every level",
                    () -> assertEquals(Boolean.FALSE, schema.get("additionalProperties"),
                            "The document level is closed"),
                    () -> assertEquals(List.of("format_version", "module_path"),
                            SchemaResource.array(schema.get("required")).stream()
                                    .filter(required -> !"responsibility".equals(required))
                                    .map(String::valueOf).toList(),
                            "format_version and module_path are required"),
                    () -> assertEquals(Boolean.FALSE, item.get("additionalProperties"),
                            "A key_packages entry is closed"));
        }

        @Test
        @DisplayName("compiles as a JSON Schema and refuses an undeclared member")
        void compilesAndRefusesAnUndeclaredMember() {
            var module = module();
            var compiled = SchemaValidation.compile(SchemaResource.text(EnrichmentFile.SCHEMA));
            var valid = SchemaValidation.validate(compiled, document(module, "\"responsibility\": \"does things\""));
            var undeclared = SchemaValidation.validate(compiled,
                    document(module, "\"responsibility\": \"x\", \"unexpected\": true"));

            assertAll("The schema validates the document",
                    () -> assertTrue(valid.isEmpty(), "The valid document satisfies the schema"),
                    () -> assertFalse(undeclared.isEmpty(), "The undeclared member breaks the schema"));
        }
    }

    @Nested
    @DisplayName("of a readable file")
    class Readings {

        @Test
        @DisplayName("returns the enrichment on a valid file and tells absent from refused")
        void returnsPresentAndAbsent(@TempDir Path root) throws Exception {
            var validModule = module();
            var absentModule = module();
            var invalidModule = module();
            write(root, validModule, document(validModule, "\"responsibility\": \"does things\", "
                    + "\"purpose\": \"library\", \"key_packages\": [{\"package\": \"src/main/java\", "
                    + "\"description\": \"the package\", \"components\": [\"Type\"]}]"));
            write(root, invalidModule, document(invalidModule,
                    "\"responsibility\": \"x\", \"unexpected\": true"));

            var present = EnrichmentFile.read(root, validModule, validModule);
            var absent = EnrichmentFile.read(root, absentModule, absentModule);
            var invalid = EnrichmentFile.read(root, invalidModule, invalidModule);

            assertAll("Present, absent and refused are told apart",
                    () -> assertInstanceOf(EnrichmentFile.Reading.Present.class, present,
                            "The valid file is present"),
                    () -> assertEquals(EnrichmentFile.relativePath(validModule),
                            ((EnrichmentFile.Reading.Present) present).file(),
                            "The present reading names the file"),
                    () -> assertInstanceOf(JsonObject.class,
                            ((EnrichmentFile.Reading.Present) present).enrichment(),
                            "The enrichment is an opaque JSON object"),
                    () -> assertInstanceOf(EnrichmentFile.Reading.Absent.class, absent,
                            "An absent file is absent, not refused"),
                    () -> assertInstanceOf(EnrichmentFile.Reading.Refused.class, invalid,
                            "An invalid file is refused"));
        }
    }

    @Nested
    @DisplayName("of a refusing fixture per rule")
    class Refusals {

        @Test
        @DisplayName("refuses an undeclared member")
        void refusesAnUndeclaredMember(@TempDir Path root) throws Exception {
            var module = module();
            assertRefusal(root, module, document(module, "\"responsibility\": \"x\", \"unexpected\": true"),
                    EnrichmentFile.Refusal.UNDECLARED_MEMBER);
        }

        @Test
        @DisplayName("refuses a missing format_version")
        void refusesAMissingFormatVersion(@TempDir Path root) throws Exception {
            var module = module();
            assertRefusal(root, module, "{\"module_path\": \"" + module + "\", \"responsibility\": \"x\"}",
                    EnrichmentFile.Refusal.MISSING_FORMAT_VERSION);
        }

        @Test
        @DisplayName("refuses an unknown format_version")
        void refusesAnUnknownFormatVersion(@TempDir Path root) throws Exception {
            var module = module();
            assertRefusal(root, module,
                    "{\"format_version\": 2, \"module_path\": \"" + module + "\", \"responsibility\": \"x\"}",
                    EnrichmentFile.Refusal.UNKNOWN_FORMAT_VERSION);
        }

        @ParameterizedTest(name = "refuses a wrong member type: {0}")
        @ValueSource(strings = {"\"responsibility\": 42", "\"responsibility\": \"x\", \"purpose\": 42",
                "\"responsibility\": \"x\", \"repository_wide_test_module\": \"yes\""})
        void refusesAWrongMemberType(String extra, @TempDir Path root) throws Exception {
            var module = module();
            assertRefusal(root, module, document(module, extra), EnrichmentFile.Refusal.WRONG_MEMBER_TYPE);
        }

        @Test
        @DisplayName("refuses a missing required member")
        void refusesAMissingRequiredMember(@TempDir Path root) throws Exception {
            var module = module();
            assertRefusal(root, module, document(module, ""), EnrichmentFile.Refusal.MISSING_MEMBER);
        }

        @Test
        @DisplayName("refuses a missing module_path identity")
        void refusesAMissingModulePath(@TempDir Path root) throws Exception {
            assertRefusal(root, module(), "{\"format_version\": 1, \"responsibility\": \"x\"}",
                    EnrichmentFile.Refusal.MISSING_MEMBER);
        }

        @Test
        @DisplayName("refuses a module_path that names another module")
        void refusesASubjectMismatch(@TempDir Path root) throws Exception {
            var module = module();
            assertRefusal(root, module, document(module() + "/other", "\"responsibility\": \"x\""),
                    EnrichmentFile.Refusal.SUBJECT_MISMATCH);
        }

        @Test
        @DisplayName("refuses a value outside the closed enumeration")
        void refusesAnInvalidEnumValue(@TempDir Path root) throws Exception {
            var module = module();
            assertRefusal(root, module, document(module, "\"responsibility\": \"x\", \"purpose\": \"unknown\""),
                    EnrichmentFile.Refusal.INVALID_VALUE);
        }

        @Test
        @DisplayName("refuses an empty document")
        void refusesAnEmptyDocument(@TempDir Path root) throws Exception {
            assertRefusal(root, module(), "", EnrichmentFile.Refusal.EMPTY_DOCUMENT);
        }

        @Test
        @DisplayName("refuses an oversized document")
        void refusesAnOversizedDocument(@TempDir Path root) throws Exception {
            var module = module();
            var oversized = document(module,
                    "\"responsibility\": \"" + "a".repeat((int) EnrichmentFile.MAX_BYTES) + "\"");
            assertRefusal(root, module, oversized, EnrichmentFile.Refusal.OVERSIZED_DOCUMENT);
        }

        @Test
        @DisplayName("refuses a malformed document")
        void refusesAMalformedDocument(@TempDir Path root) throws Exception {
            assertRefusal(root, module(), "{", EnrichmentFile.Refusal.MALFORMED_DOCUMENT);
        }

        @Test
        @DisplayName("refuses a 1 MiB deeply nested document by Jackson's default nesting limit")
        void refusesADeeplyNestedDocument(@TempDir Path root) throws Exception {
            var nested = "[".repeat((int) EnrichmentFile.MAX_BYTES);

            var refusal = refusalOf(root, module(), nested);

            assertAll("The nesting limit answers malformed_document",
                    () -> assertEquals(EnrichmentFile.Refusal.MALFORMED_DOCUMENT, refusal.rule(),
                            "The refusal names malformed_document"),
                    () -> assertTrue(refusal.detail().contains("nesting depth")
                                    && refusal.detail().contains("1000"),
                            "The detail names the 1000-level nesting limit: " + refusal.detail()));
        }

        @Test
        @DisplayName("refuses a file that is not regular")
        void refusesANonRegularFile(@TempDir Path root) throws Exception {
            var module = module();
            var file = root.resolve(EnrichmentFile.relativePath(module));
            Files.createDirectories(file);

            var refused = assertInstanceOf(EnrichmentFile.Reading.Refused.class,
                    EnrichmentFile.read(root, module, module), "A directory is refused");
            assertAll("The non-regular file refusal",
                    () -> assertEquals(EnrichmentFile.Refusal.NOT_REGULAR_FILE, refused.refusal().rule(),
                            "The rule is not a regular file"),
                    () -> assertEquals(EnrichmentFile.relativePath(module), refused.refusal().file(),
                            "The refusal names the file"));
        }

        @Test
        @DisplayName("refuses a key_packages entry with an undeclared member")
        void refusesAKeyPackagesEntryWithAnUndeclaredMember(@TempDir Path root) throws Exception {
            var module = module();
            assertRefusal(root, module, document(module, "\"responsibility\": \"x\", \"key_packages\": ["
                    + "{\"package\": \"p\", \"description\": \"d\", \"unexpected\": true}]"),
                    EnrichmentFile.Refusal.UNDECLARED_MEMBER);
        }

        @Test
        @DisplayName("refuses a key_packages entry without its package")
        void refusesAKeyPackagesEntryWithoutPackage(@TempDir Path root) throws Exception {
            var module = module();
            assertRefusal(root, module, document(module, "\"responsibility\": \"x\", \"key_packages\": ["
                    + "{\"description\": \"d\"}]"),
                    EnrichmentFile.Refusal.MISSING_MEMBER);
        }

        @Test
        @DisplayName("refuses a key_packages entry without its description")
        void refusesAKeyPackagesEntryWithoutDescription(@TempDir Path root) throws Exception {
            var module = module();
            assertRefusal(root, module, document(module, "\"responsibility\": \"x\", \"key_packages\": ["
                    + "{\"package\": \"p\"}]"),
                    EnrichmentFile.Refusal.MISSING_MEMBER);
        }

        @Test
        @DisplayName("refuses a non-string key_packages component")
        void refusesANonStringKeyPackagesComponent(@TempDir Path root) throws Exception {
            var module = module();
            assertRefusal(root, module, document(module, "\"responsibility\": \"x\", \"key_packages\": ["
                    + "{\"package\": \"p\", \"description\": \"d\", \"components\": [42]}]"),
                    EnrichmentFile.Refusal.WRONG_MEMBER_TYPE);
        }

        @Test
        @DisplayName("refuses a top level that is not an object")
        void refusesANonObjectTopLevel(@TempDir Path root) throws Exception {
            assertRefusal(root, module(), "[]", EnrichmentFile.Refusal.WRONG_MEMBER_TYPE);
        }
    }
}
