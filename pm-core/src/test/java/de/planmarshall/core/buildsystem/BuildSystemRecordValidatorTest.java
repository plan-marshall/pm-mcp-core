/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.buildsystem;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.buildsystem.BuildSystemRecordRefusal.Outcome;
import de.planmarshall.core.buildsystem.BuildSystemRecordValidator.Registries;
import de.planmarshall.core.domain.BuildClass;
import de.planmarshall.core.domain.BuildMapRole;
import de.planmarshall.core.store.ProjectEnrolment.Argv;

/**
 * {@link BuildSystemRecordValidator} keeps parity with the closed build-system record schema and refuses every rule
 * violation with its code and pointer (Domain Extensions § Catalogues as Data, Build Systems; § Validation).
 * <p>
 * The fixture document is a golden file written for the test, and the member names, the enumerations and the id
 * grammars are the wire format.
 */
@DisplayName("Build-system record validation")
class BuildSystemRecordValidatorTest {

    private static final String SCHEMA = "de/planmarshall/core/buildsystem/build-system-v1.schema.json";
    private static final String FIXTURE = "build-system.json";

    private static final Registries REGISTRIES = new Registries(Set.of("maven", "gradle", "npm", "pyproject"),
            Set.of("maven", "gradle", "npm", "pyproject"),
            Set.of("jacoco", "cobertura", "lcov", "istanbul"));

    private static String fixture() {
        return SchemaResource.text("buildsystem/" + FIXTURE);
    }

    private static BuildSystemRecord validate(String document) {
        return BuildSystemRecordValidator.validate(document.getBytes(UTF_8), FIXTURE, REGISTRIES);
    }

    private static String mutated(String from, String to) {
        var text = fixture();
        assertTrue(text.contains(from), "The fixture carries the mutated text");
        return text.replace(from, to);
    }

    private static BuildSystemRecordRefusal refused(String document) {
        return assertThrows(BuildSystemRecordRefusal.class, () -> validate(document),
                "The record is refused as a whole");
    }

    private static void assertRefused(BuildSystemRecordRefusal refusal, String key, Outcome outcome) {
        assertAll(
                () -> assertEquals(outcome, refusal.outcome(), "The refusal carries the expected outcome"),
                () -> assertTrue(refusal.getMessage().contains(FIXTURE), "The refusal names the file"),
                () -> assertTrue(refusal.getMessage().contains(key), "The refusal names the key"),
                () -> assertTrue(refusal.pointer().contains("/" + key), "The refusal points at the key"));
    }

    @Nested
    @DisplayName("accepted shapes")
    class Accepted {

        @Test
        @DisplayName("the clean fixture validates into its members")
        void cleanFixtureValidates() {
            var buildSystem = validate(mutated(",\n  \"enabled\": true", ""));

            assertAll(
                    () -> assertEquals("maven", buildSystem.buildSystemId(), "The build system id is the record's"),
                    () -> assertEquals("maven", buildSystem.servedDomain(), "The served domain is the record's"),
                    () -> assertEquals(1, buildSystem.classifyGlobs().size(), "The one glob is carried"),
                    () -> assertEquals(BuildMapRole.CONFIG, buildSystem.classifyGlobs().getFirst().role(),
                            "The glob role is carried"),
                    () -> assertEquals(BuildClass.VERIFY, buildSystem.classifyGlobs().getFirst().buildClass(),
                            "The glob build class is carried"),
                    () -> assertEquals(List.of("mvnw"), buildSystem.wrappers(), "The wrapper is carried"),
                    () -> assertEquals(Argv.of("verify"), buildSystem.canonicalTemplates().get("verify"),
                            "The literal template is carried"),
                    () -> assertTrue(buildSystem.enabled(), "The switch defaults to true when absent"));
        }

        @Test
        @DisplayName("log_parser may name project-script and a null coverage parser is carried")
        void operatorRecordShapeValidates() {
            var document = mutated("\"log_parser\": \"maven\"", "\"log_parser\": \"project-script\"")
                    .replace("\"coverage_parser\": \"jacoco\"", "\"coverage_parser\": null");

            var buildSystem = validate(document);

            assertAll(
                    () -> assertEquals("project-script", buildSystem.logParser(), "project-script is admitted"),
                    () -> assertNull(buildSystem.coverageParser(), "A null coverage parser is carried as null"));
        }

        @Test
        @DisplayName("an enabled false switch is carried")
        void disabledSwitchIsCarried() {
            var buildSystem = validate(mutated("\"enabled\": true", "\"enabled\": false"));

            assertFalse(buildSystem.enabled(), "The disabled switch is carried");
        }
    }

    @Nested
    @DisplayName("refusals")
    class Refusals {

        @Test
        @DisplayName("an unknown member is refused with its name")
        void unknownMemberRefused() {
            assertRefused(refused(mutated("\"enabled\": true", "\"extra\": true, \"enabled\": true")), "extra",
                    Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("a missing required member is refused")
        void missingRequiredMemberRefused() {
            var document = mutated("\"discovery\": \"maven\",\n", "");
            assertRefused(refused(document), "discovery", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("a build system id outside the grammar is refused")
        void malformedBuildSystemIdRefused() {
            assertRefused(refused(mutated("\"build_system_id\": \"maven\"", "\"build_system_id\": \"Maven!\"")),
                    "build_system_id", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("a served domain outside the grammar is refused")
        void malformedServedDomainRefused() {
            assertRefused(refused(mutated("\"served_domain\": \"maven\"", "\"served_domain\": \"Bad!_domain\"")),
                    "served_domain", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("an unknown classify role is refused")
        void unknownClassifyRoleRefused() {
            assertRefused(refused(mutated("\"role\": \"config\"", "\"role\": \"docs\"")), "classify_globs",
                    Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("an unknown build class is refused")
        void unknownBuildClassRefused() {
            assertRefused(refused(mutated("\"build_class\": \"verify\"", "\"build_class\": \"deploy\"")),
                    "classify_globs", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("a duplicate wrapper is refused")
        void duplicateWrapperRefused() {
            assertRefused(refused(mutated("[\"mvnw\"]", "[\"mvnw\", \"mvnw\"]")), "wrappers",
                    Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("a wrapper outside the wrapper grammar is refused")
        void malformedWrapperRefused() {
            assertRefused(refused(mutated("[\"mvnw\"]", "[\"Mvnw!\"]")), "wrappers",
                    Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("an unknown discovery template name is refused")
        void malformedDiscoveryTemplateNameRefused() {
            assertRefused(refused(mutated("\"modules\": [", "\"Bad_name\": [")), "discovery_templates",
                    Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("an empty template is refused")
        void emptyTemplateRefused() {
            assertRefused(refused(mutated("\"verify\": [\"verify\"]", "\"verify\": []")), "canonical_templates",
                    Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("an empty module-argument group is refused")
        void emptyModuleGroupRefused() {
            var document = mutated("[\"test\", [\"-pl\", \"{module}\"]]", "[\"test\", []]");
            assertRefused(refused(document), "canonical_templates", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("an unknown classify glob member is refused")
        void unknownClassifyMemberRefused() {
            var document = mutated("\"role\": \"config\",", "\"role\": \"config\", \"extra\": true,");
            assertRefused(refused(document), "classify_globs", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("a non-string template element is refused")
        void nonStringTemplateElementRefused() {
            assertRefused(refused(mutated("\"verify\": [\"verify\"]", "\"verify\": [1]")), "canonical_templates",
                    Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("an unknown canonical verb is refused")
        void unknownCanonicalVerbRefused() {
            assertRefused(refused(mutated("\"verify\": [\"verify\"]", "\"deploy\": [\"verify\"]")),
                    "canonical_templates", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("a template with module outside the group is refused")
        void moduleOutsideGroupRefused() {
            assertRefused(refused(mutated("[\"verify\"]", "[\"verify\", \"{module}\"]")), "canonical_templates",
                    Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("a template with two module groups is refused")
        void twoModuleGroupsRefused() {
            var document = mutated("[\"test\", [\"-pl\", \"{module}\"]]",
                    "[\"test\", [\"-pl\", \"{module}\"], [\"-am\", \"{module}\"]]");
            assertRefused(refused(document), "canonical_templates", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("an empty literal template argument is refused")
        void emptyLiteralArgumentRefused() {
            var refusal = refused(mutated("\"verify\": [\"verify\"]", "\"verify\": [\"\"]"));

            assertAll(
                    () -> assertRefused(refusal, "canonical_templates", Outcome.BUILD_SYSTEM_RECORD_INVALID),
                    () -> assertTrue(refusal.pointer().endsWith("/verify/0"),
                            "The refusal points at the empty literal"));
        }

        @Test
        @DisplayName("an empty module-argument string is refused")
        void emptyModuleArgumentRefused() {
            var refusal = refused(mutated("[\"test\", [\"-pl\", \"{module}\"]]",
                    "[\"test\", [\"-pl\", \"\"]]"));

            assertAll(
                    () -> assertRefused(refusal, "canonical_templates", Outcome.BUILD_SYSTEM_RECORD_INVALID),
                    () -> assertTrue(refusal.pointer().endsWith("/module-tests/1/1"),
                            "The refusal points at the empty module argument"));
        }

        @Test
        @DisplayName("an unknown placeholder in a literal argument is refused")
        void unknownPlaceholderInLiteralRefused() {
            assertRefused(refused(mutated("\"verify\": [\"verify\"]", "\"verify\": [\"{other}\"]")),
                    "canonical_templates", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("an unknown placeholder in a module-argument group is refused")
        void unknownPlaceholderInModuleGroupRefused() {
            assertRefused(refused(mutated("[\"test\", [\"-pl\", \"{module}\"]]",
                    "[\"test\", [\"-pl\", \"{other}\"]]")),
                    "canonical_templates", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("a module-argument group without {module} is refused")
        void moduleGroupWithoutModuleSlotRefused() {
            assertRefused(refused(mutated("[\"test\", [\"-pl\", \"{module}\"]]",
                    "[\"test\", [\"-pl\", \"fixed\"]]")),
                    "canonical_templates", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("a template without a literal outside the module group is refused")
        void templateWithoutLiteralOutsideGroupRefused() {
            assertRefused(refused(mutated("[\"test\", [\"-pl\", \"{module}\"]]",
                    "[[\"-pl\", \"{module}\"]]")),
                    "canonical_templates", Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("an unknown discovery implementation is refused naming it")
        void unknownDiscoveryRefused() {
            var refusal = refused(mutated("\"discovery\": \"maven\"", "\"discovery\": \"ant\""));
            assertAll(
                    () -> assertRefused(refusal, "discovery", Outcome.UNKNOWN_IMPLEMENTATION),
                    () -> assertTrue(refusal.getMessage().contains("ant"), "The refusal names the unknown id"));
        }

        @Test
        @DisplayName("an unknown log parser is refused naming it")
        void unknownLogParserRefused() {
            var refusal = refused(mutated("\"log_parser\": \"maven\"", "\"log_parser\": \"ant\""));
            assertAll(
                    () -> assertRefused(refusal, "log_parser", Outcome.UNKNOWN_IMPLEMENTATION),
                    () -> assertTrue(refusal.getMessage().contains("ant"), "The refusal names the unknown id"));
        }

        @Test
        @DisplayName("an unknown coverage parser is refused naming it")
        void unknownCoverageParserRefused() {
            var refusal = refused(mutated("\"coverage_parser\": \"jacoco\"", "\"coverage_parser\": \"clover\""));
            assertAll(
                    () -> assertRefused(refusal, "coverage_parser", Outcome.UNKNOWN_IMPLEMENTATION),
                    () -> assertTrue(refusal.getMessage().contains("clover"), "The refusal names the unknown id"));
        }

        @Test
        @DisplayName("a non-boolean enabled switch is refused")
        void nonBooleanEnabledRefused() {
            assertRefused(refused(mutated("\"enabled\": true", "\"enabled\": \"yes\"")), "enabled",
                    Outcome.BUILD_SYSTEM_RECORD_INVALID);
        }

        @Test
        @DisplayName("an unparsable document is refused as unreadable")
        void unparsableDocumentRefused() {
            assertEquals(Outcome.BUILD_SYSTEM_RECORD_UNREADABLE, refused("{\"build_system_id\":").outcome(),
                    "The document is not readable as JSON");
        }
    }

    @Nested
    @DisplayName("schema parity")
    class SchemaParity {

        @Test
        @DisplayName("the fixture validates against the schema")
        void fixtureValidatesAgainstSchema() {
            var compiled = SchemaValidation.compile(SchemaResource.text(SCHEMA));

            assertEquals(List.of(), SchemaValidation.validate(compiled, fixture()),
                    "The fixture record validates against the schema");
        }

        @Test
        @DisplayName("the schema enforces the template constraints the loader checks")
        void schemaEnforcesTemplateConstraints() {
            var compiled = SchemaValidation.compile(SchemaResource.text(SCHEMA));
            var invalid = List.of(
                    mutated("\"verify\": [\"verify\"]", "\"verify\": [\"\"]"),
                    mutated("\"verify\": [\"verify\"]", "\"verify\": [\"{other}\"]"),
                    mutated("[\"test\", [\"-pl\", \"{module}\"]]",
                            "[\"test\", [\"-pl\", \"fixed\"]]"),
                    mutated("[\"test\", [\"-pl\", \"{module}\"]]",
                            "[[\"-pl\", \"{module}\"]]"),
                    mutated("[\"test\", [\"-pl\", \"{module}\"]]",
                            "[\"test\", [\"-pl\", \"{module}\"], [\"-am\", \"{module}\"]]"));

            assertAll(
                    () -> assertFalse(SchemaValidation.validate(compiled, invalid.get(0)).isEmpty(),
                            "The schema refuses an empty literal argument"),
                    () -> assertFalse(SchemaValidation.validate(compiled, invalid.get(1)).isEmpty(),
                            "The schema refuses an unknown literal placeholder"),
                    () -> assertFalse(SchemaValidation.validate(compiled, invalid.get(2)).isEmpty(),
                            "The schema refuses a group without {module}"),
                    () -> assertFalse(SchemaValidation.validate(compiled, invalid.get(3)).isEmpty(),
                            "The schema refuses a template without a literal"),
                    () -> assertFalse(SchemaValidation.validate(compiled, invalid.get(4)).isEmpty(),
                            "The schema refuses two module-argument groups"));
        }

        @Test
        @DisplayName("the validator's members and required set are the schema's")
        void membersAreTheSchemas() {
            var schema = SchemaResource.load(SCHEMA);
            var properties = SchemaResource.object(schema.get("properties"));

            assertAll(
                    () -> assertEquals(BuildSystemRecordValidator.MEMBERS, properties.keySet(),
                            "The members are the schema's properties"),
                    () -> assertEquals(BuildSystemRecordValidator.REQUIRED,
                            Set.copyOf(SchemaResource.array(schema.get("required")).stream().map(String::valueOf)
                                    .toList()), "The required members are the schema's"));
        }

        @Test
        @DisplayName("the grammars and enumerations are the schema's")
        void grammarsAreTheSchemas() {
            var properties = SchemaResource.object(SchemaResource.load(SCHEMA).get("properties"));
            var defs = SchemaResource.object(SchemaResource.object(SchemaResource.load(SCHEMA).get("$defs")));
            var id = SchemaResource.object(defs.get("id"));
            var classify = SchemaResource.object(SchemaResource.object(properties.get("classify_globs")).get("items"));
            var classifyProperties = SchemaResource.object(classify.get("properties"));
            var canonicalVerbs = SchemaResource.object(properties.get("canonical_templates"));

            assertAll(
                    () -> assertEquals(BuildSystemRecordValidator.BUILD_SYSTEM_ID_PATTERN,
                            SchemaResource.object(properties.get("build_system_id")).get("pattern"),
                            "The build system id grammar is the schema's"),
                    () -> assertEquals(BuildSystemRecordValidator.SERVED_DOMAIN_PATTERN,
                            SchemaResource.object(properties.get("served_domain")).get("pattern"),
                            "The served domain grammar is the schema's"),
                    () -> assertEquals(BuildSystemRecordValidator.IMPLEMENTATION_ID_PATTERN, id.get("pattern"),
                            "The implementation id grammar is the schema's"),
                    () -> assertEquals(BuildSystemRecordValidator.WRAPPER_PATTERN,
                            SchemaResource.object(SchemaResource.object(properties.get("wrappers")).get("items"))
                                    .get("pattern"), "The wrapper grammar is the schema's"),
                    () -> assertEquals(BuildSystemRecordValidator.TEMPLATE_NAME_PATTERN,
                            SchemaResource.object(SchemaResource.object(properties.get("discovery_templates"))
                                    .get("propertyNames")).get("pattern"),
                            "The template name grammar is the schema's"),
                    () -> assertEquals(BuildSystemRecordValidator.CANONICAL_VERBS,
                            Set.copyOf(SchemaResource.array(SchemaResource.object(canonicalVerbs.get("propertyNames"))
                                    .get("enum")).stream().map(String::valueOf).toList()),
                            "The canonical verbs are the schema's enum"),
                    () -> assertEquals(Set.copyOf(Arrays.stream(BuildMapRole.values()).map(BuildMapRole::wire).toList()),
                            Set.copyOf(SchemaResource.array(SchemaResource.object(classifyProperties.get("role"))
                                    .get("enum")).stream().map(String::valueOf).toList()),
                            "The classify roles are the runtime enum's"),
                    () -> assertEquals(Set.copyOf(Arrays.stream(BuildClass.values()).map(BuildClass::wire).toList()),
                            Set.copyOf(SchemaResource.array(SchemaResource.object(classifyProperties.get("build_class"))
                                    .get("enum")).stream().map(String::valueOf).toList()),
                            "The build classes are the runtime enum's"));
        }

        @Test
        @DisplayName("the schema is a file of the module's own resources")
        void schemaIsTheModulesOwnFile() {
            var resource = BuildSystemRecordValidatorTest.class.getClassLoader().getResource(SCHEMA);

            assertTrue(resource != null && "file".equals(resource.getProtocol()),
                    "The schema file resolves from the module's resources");
        }
    }
}
