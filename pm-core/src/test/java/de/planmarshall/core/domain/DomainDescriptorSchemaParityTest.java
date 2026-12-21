/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.networknt.schema.Schema;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.buildsystem.BuildSystemRecordValidator;
import de.planmarshall.core.buildsystem.BuildSystemRecords;
import de.planmarshall.core.discovery.DiscoveryParsers;

/**
 * {@link DomainDescriptorValidator} keeps parity with the descriptor schema (Domain Extensions § Declarative Domain
 * Descriptor Schema): the member set, the required members, the profile keys, the closed enumerations, the string
 * grammars, the non-empty values and the bounded lengths are the schema file's; every fixture descriptor validates
 * against the schema; and a document that breaks the schema's shape is refused by both. Where the validator is
 * deliberately stricter than the file — a duplicate in a closed array, a bounded array length, a repeated
 * {@code rule_id} — the stricter rule is the fail-closed loading's, recorded in ADR core-domain/002 and in the schema's
 * description where the shape carries it.
 * <p>
 * The schema is the file {@code de/planmarshall/core/domain/domain-descriptor-v1.schema.json} beside the code; it was
 * the block the specification included before this change, and the file stays the one normative statement of the shape.
 * The fixture documents are the golden files of this package's tests; the member names, the enumeration values and the
 * URI grammars are the wire format.
 */
@DisplayName("Domain descriptor schema parity")
class DomainDescriptorSchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/core/domain/domain-descriptor-v1.schema.json";

    private static Schema compiled;

    @BeforeAll
    static void compileSchema() {
        compiled = SchemaValidation.compile(SchemaResource.text(SCHEMA));
    }

    private static Object schema() {
        return SchemaResource.load(SCHEMA);
    }

    private static Object properties() {
        return SchemaResource.object(schema()).get("properties");
    }

    private static Object definition(String name) {
        return SchemaResource.object(SchemaResource.object(schema()).get("$defs")).get(name);
    }

    private static Object member(Object node, String name) {
        return SchemaResource.object(node).get(name);
    }

    private static Set<String> names(Object node) {
        return new TreeSet<>(SchemaResource.object(node).keySet().stream().map(String::valueOf).toList());
    }

    private static List<String> values(Object node) {
        return SchemaResource.array(node).stream().map(String::valueOf).toList();
    }

    @Test
    @DisplayName("the members are the schema's properties")
    void membersAreTheSchemaProperties() {
        assertEquals(DomainDescriptorValidator.MEMBERS, names(properties()),
                "The validator's members are the schema's");
    }

    @Test
    @DisplayName("the required members are the schema's")
    void requiredMembersAreTheSchemaRequired() {
        var required = new TreeSet<>(values(member(schema(), "required")));

        assertEquals(DomainDescriptorValidator.REQUIRED, required, "The required members are the schema's");
    }

    @Test
    @DisplayName("the profile keys are the schema's")
    void profileKeysAreTheSchemaProperties() {
        var profiles = member(properties(), "skills_by_profile");

        assertEquals(DomainDescriptorValidator.PROFILE_KEYS, names(member(profiles, "properties")),
                "The profile keys are the schema's");
    }

    @Test
    @DisplayName("the when members are the schema's")
    void whenMembersAreTheSchemaProperties() {
        assertEquals(DomainDescriptorValidator.WHEN_MEMBERS, names(member(definition("when"), "properties")),
                "The when members are the schema's");
    }

    @Test
    @DisplayName("the activatable profiles are the schema's enum")
    void activatableProfilesAreTheSchemaEnum() {
        var declared = new TreeSet<>(values(member(definition("activatableProfile"), "enum")));
        var compiledValues = new TreeSet<String>();
        for (var profile : ActivatableProfile.values()) {
            compiledValues.add(profile.wire());
        }

        assertEquals(compiledValues, declared, "The activatable profiles are the schema's");
    }

    @Test
    @DisplayName("the ecosystem enumeration is the kit declaration's closed set")
    void ecosystemEnumIsTheKitDeclarations() {
        var kit = member(properties(), "kit");
        var ecosystem = member(member(kit, "properties"), "ecosystem");

        assertEquals(new TreeSet<>(KitDeclaration.ECOSYSTEMS), new TreeSet<>(values(member(ecosystem, "enum"))),
                "The ecosystems are the kit declaration's set");
    }

    @Test
    @DisplayName("the implementation members carry the id grammar, not a closed enum")
    void implementationMembersCarryTheIdGrammar() {
        var id = definition("id");
        var buildSystemId = definition("buildSystemId");
        var when = definition("when");
        var buildSystem = member(member(when, "properties"), "build_system");
        var resolvers = member(properties(), "edge_resolvers");
        var verbs = member(properties(), "domain_verbs");
        var engine = member(member(member(properties(), "arch_gate"), "properties"), "engine");

        assertAll(
                () -> assertEquals(DomainDescriptorValidator.IMPLEMENTATION_ID_PATTERN,
                        member(id, "pattern"), "The id grammar is the schema's"),
                () -> assertEquals("^[a-z][a-z0-9_-]{0,31}$", member(buildSystemId, "pattern"),
                        "The build-system id grammar is the schema's"),
                () -> assertEquals("#/$defs/buildSystemId", member(buildSystem, "$ref"),
                        "build_system references the build-system grammar"),
                () -> assertEquals("#/$defs/id", member(member(resolvers, "items"), "$ref"),
                        "edge_resolvers references the id grammar"),
                () -> assertEquals("#/$defs/id", member(member(verbs, "items"), "$ref"),
                        "domain_verbs references the id grammar"),
                () -> assertEquals("#/$defs/id", member(engine, "$ref"),
                        "arch_gate.engine references the id grammar"));
    }

    @Test
    @DisplayName("the closed registries are tied to the compiled catalogues that define them")
    void registriesAgreeWithTheCompiledCatalogue() {
        var fixtureSkills = new TreeSet<String>();
        for (var fixture : List.of("domains/java.json", "domains/java-cui.json", "domains/documentation.json",
                "domains/full.json")) {
            var document = SchemaResource.text(fixture);
            fixtureSkills.addAll(skillUris(document));
        }
        var registry = DomainDescriptorValidatorTest.REGISTRIES;
        var expectedBuildSystems = new TreeSet<String>(BuildSystemRecords.compiled().ids());
        expectedBuildSystems.addAll(Set.of("documentation", "marshall-plugin", "none"));
        var expectedResolvers = new TreeSet<String>(DiscoveryParsers.compiled().ids());
        expectedResolvers.addAll(Set.of("markdown", "documentation", "lsp", "project-script"));

        assertAll(
                () -> assertTrue(registry.skills().containsAll(fixtureSkills),
                        "The handed skill registry covers the fixture catalogue"),
                () -> assertEquals(expectedBuildSystems, new TreeSet<>(DomainDescriptorValidator.BUILD_SYSTEMS),
                        "The build-system set is the catalogue plus file-tree systems"),
                () -> assertEquals(expectedResolvers, new TreeSet<>(DomainDescriptorValidator.EDGE_RESOLVERS),
                        "The resolver set is discovery plus compiled extras"),
                () -> assertEquals(Set.of("java", "javascript", "python"), registry.languageServers(),
                        "The language-server registry is the handed fixture set"),
                () -> assertEquals(expectedBuildSystems, new TreeSet<>(registry.buildSystems()),
                        "The handed build-system registry is the closed set"),
                () -> assertEquals(expectedResolvers, new TreeSet<>(registry.edgeResolvers()),
                        "The handed resolver registry is the closed set"));
    }

    @Test
    @DisplayName("the domain verbs are the schema description's list")
    void domainVerbsAreTheSchemaDescriptionList() {
        var verbs = member(properties(), "domain_verbs");
        var description = String.valueOf(member(verbs, "description"));

        assertEquals(DomainDescriptorValidator.DOMAIN_VERBS, verbsIn(description),
                "The domain verbs are the schema description's list");
    }

    private static Set<String> verbsIn(String description) {
        var verbs = new TreeSet<String>();
        var matcher = Pattern.compile("[a-z][a-z0-9]*(?:[.-][a-z0-9]+)+")
                .matcher(description.replaceAll("\\([^)]*\\)", " "));
        while (matcher.find()) {
            verbs.add(matcher.group());
        }
        return verbs;
    }

    @Test
    @DisplayName("the reserved file-tree ids and the catalogue ids complete the build-system set")
    void reservedIdsAndCatalogueIdsCompleteTheBuildSystemSet() {
        var expected = new TreeSet<String>(BuildSystemRecords.compiled().ids());
        expected.addAll(BuildSystemRecordValidator.RESERVED_IDS);

        assertEquals(new TreeSet<>(DomainDescriptorValidator.BUILD_SYSTEMS), expected,
                "Reserved ids and catalogue ids complete the build-system set");
    }

    private static List<String> skillUris(String document) {
        var matches = Pattern.compile("skill://pm/domain/[a-z][a-z0-9-]{1,31}/[a-z0-9][a-z0-9-]*")
                .matcher(document);
        var found = new ArrayList<String>();
        while (matches.find()) {
            found.add(matches.group());
        }
        return found;
    }

    @Test
    @DisplayName("the format version is the schema's constant")
    void formatVersionIsTheSchemaConstant() {
        var version = member(properties(), "format_version");

        assertEquals(DomainDescriptorValidator.FORMAT_VERSION,
                ((Number) SchemaResource.object(version).get("const")).intValue(),
                "The format version is the schema's");
    }

    @Test
    @DisplayName("the string grammars are the schema's patterns")
    void grammarsAreTheSchemaPatterns() {
        var rule = member(member(member(member(properties(), "applicability_rules"), "items"), "properties"),
                "rule_id");
        var technique = member(member(member(member(properties(), "technique_preconditions"), "items"), "properties"),
                "technique");
        var kitSkills = member(member(member(properties(), "kit"), "properties"), "skills");

        assertAll(
                () -> assertEquals(DomainDescriptorValidator.DOMAIN_ID_PATTERN,
                        member(member(properties(), "domain_id"), "pattern"), "The domain-id grammar is the schema's"),
                () -> assertEquals(DomainDescriptorValidator.DOMAIN_ID_PATTERN,
                        member(member(properties(), "additive_to"), "pattern"),
                        "The parent-id grammar is the domain's"),
                () -> assertEquals(DomainDescriptorValidator.SKILL_REF_PATTERN,
                        member(definition("skillRef"), "pattern"), "The skill grammar is the schema's"),
                () -> assertEquals("^" + DomainDescriptorValidator.SKILL_SHORT_NAME_PATTERN + "$",
                        member(member(kitSkills, "propertyNames"), "pattern"),
                        "The kit.skills key grammar is the skill short-name grammar"),
                () -> assertEquals(DomainDescriptorValidator.TRIAGE_SKILL_PATTERN,
                        member(member(properties(), "triage_skill"), "pattern"), "The triage grammar is the schema's"),
                () -> assertEquals(DomainDescriptorValidator.RULE_ID_PATTERN, member(rule, "pattern"),
                        "The rule-id grammar is the schema's"),
                () -> assertEquals(DomainDescriptorValidator.TECHNIQUE_PATTERN, member(technique, "pattern"),
                        "The technique grammar is the schema's"),
                () -> assertEquals(Boolean.TRUE, member(member(properties(), "edge_resolvers"), "uniqueItems"),
                        "The resolver ids are unique in the schema"),
                () -> assertEquals(Boolean.TRUE, member(member(properties(), "domain_verbs"), "uniqueItems"),
                        "The domain verbs are unique in the schema"));
    }

    @Test
    @DisplayName("the non-empty values are the schema's minimum lengths")
    void minimumLengthsAreTheSchemaValues() {
        var when = member(definition("when"), "properties");
        var claim = member(member(member(properties(), "claim_paths"), "items"), "properties");

        assertAll(
                () -> assertEquals(1, member(member(when, "packaging_equals"), "minLength"),
                        "packaging_equals is not empty in the schema"),
                () -> assertEquals(1, member(member(when, "packaging_not_equals"), "minLength"),
                        "packaging_not_equals is not empty in the schema"),
                () -> assertEquals(1, member(member(when, "dependency_contains"), "minLength"),
                        "dependency_contains is not empty in the schema"),
                () -> assertEquals(1, member(member(when, "path_matches"), "minLength"),
                        "path_matches is not empty in the schema"),
                () -> assertEquals(1, member(member(when, "file_exists"), "minLength"),
                        "file_exists is not empty in the schema"),
                () -> assertEquals(1, member(member(claim, "path_prefix"), "minLength"),
                        "A claim prefix is not empty in the schema"),
                () -> assertEquals(1, member(member(claim, "target_module"), "minLength"),
                        "A claim target is not empty in the schema"),
                () -> assertEquals(DomainDescriptorValidator.DISPLAY_NAME_MAX_LENGTH,
                        member(member(properties(), "display_name"), "maxLength"),
                        "The display-name bound is the schema's"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"domains/java.json", "domains/java-cui.json", "domains/documentation.json",
            "domains/full.json"})
    @DisplayName("every fixture descriptor validates against the schema")
    void fixturesValidateAgainstTheSchema(String fixture) {
        assertTrue(SchemaValidation.validate(compiled, SchemaResource.text(fixture)).isEmpty(),
                "The fixture descriptor validates against the schema");
    }

    @ParameterizedTest(name = "violation {index}")
    @MethodSource("shapeViolations")
    @DisplayName("a document that breaks the schema's shape is refused by both")
    void shapeViolationsAreRefusedByBoth(String document) {
        var bytes = document.getBytes(UTF_8);

        assertAll(
                () -> assertFalse(SchemaValidation.validate(compiled, document).isEmpty(),
                        "The schema refuses the broken document"),
                () -> assertThrows(DomainDescriptorRefusal.class,
                        () -> DomainDescriptorValidator.validate(bytes, "java.json",
                                DomainDescriptorValidatorTest.REGISTRIES),
                        "The validator refuses the broken document"));
    }

    static Stream<String> shapeViolations() {
        var fixture = SchemaResource.text("domains/java.json");
        return Stream.of(
                fixture.replace("\"format_version\": 1", "\"format_version\": 2"),
                fixture.replace("\"build_system\": \"maven\"", "\"build_system\": \"Python!\""),
                fixture.replace("skill://pm/domain/java/java-core", "skill://pm/core/java-core"),
                fixture.replace("\"applicability_rules\": [", "\"rules_absent\": ["),
                fixture.replace("\"format_version\": 1,", "\"config_defaults\": {},"),
                fixture.replace("\"build_system\": \"maven\"", "\"dependency_contains\": \"\""));
    }

    @Test
    @DisplayName("the schema is a file of the module's own resources")
    void schemaIsTheModulesOwnFile() {
        var resource = DomainDescriptorSchemaParityTest.class.getClassLoader().getResource(SCHEMA);

        assertTrue(resource != null && "file".equals(resource.getProtocol()),
                "The schema file resolves from the module's resources");
    }
}
