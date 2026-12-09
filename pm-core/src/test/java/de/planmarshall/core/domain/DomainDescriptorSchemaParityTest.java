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
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;

/**
 * {@link DomainDescriptorValidator} keeps parity with the descriptor schema (Domain Extensions § Declarative Domain
 * Descriptor Schema): the member set, the required members, the profile keys, the closed enumerations and the string
 * grammars are the schema file's, and a document the schema accepts is a document the validator accepts, while a
 * document that breaks the schema's shape is refused by both.
 * <p>
 * The schema is the file {@code de/planmarshall/core/domain/domain-descriptor-v1.schema.json} beside the code, the
 * block the specification includes. The fixture documents are the golden files of this package's tests; the member
 * names, the enumeration values and the URI grammars are the wire format.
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
    @DisplayName("the build-system axis is the schema's enum")
    void buildSystemsAreTheSchemaEnum() {
        var buildSystem = member(member(definition("when"), "properties"), "build_system");

        assertEquals(DomainDescriptorValidator.BUILD_SYSTEMS, new TreeSet<>(values(member(buildSystem, "enum"))),
                "The build-system values are the schema's");
    }

    @Test
    @DisplayName("the resolver ids are the schema's enum")
    void edgeResolversAreTheSchemaEnum() {
        var resolvers = member(properties(), "edge_resolvers");

        assertEquals(DomainDescriptorValidator.EDGE_RESOLVERS,
                new TreeSet<>(values(member(member(resolvers, "items"), "enum"))),
                "The resolver ids are the schema's");
    }

    @Test
    @DisplayName("the domain verbs are the schema's enum")
    void domainVerbsAreTheSchemaEnum() {
        var verbs = member(properties(), "domain_verbs");

        assertEquals(DomainDescriptorValidator.DOMAIN_VERBS,
                new TreeSet<>(values(member(member(verbs, "items"), "enum"))),
                "The domain verbs are the schema's");
    }

    @Test
    @DisplayName("the arch-gate engines are the schema's enum")
    void archGateEnginesAreTheSchemaEnum() {
        var engine = member(member(member(properties(), "arch_gate"), "properties"), "engine");
        var declared = new TreeSet<>(values(member(engine, "enum")));
        var compiledEngines = new TreeSet<String>();
        for (var value : ArchGateEngine.values()) {
            compiledEngines.add(value.wire());
        }

        assertEquals(compiledEngines, declared, "The arch-gate engines are the schema's");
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

        assertAll(
                () -> assertEquals(DomainDescriptorValidator.DOMAIN_ID_PATTERN,
                        member(member(properties(), "domain_id"), "pattern"), "The domain-id grammar is the schema's"),
                () -> assertEquals(DomainDescriptorValidator.SKILL_REF_PATTERN,
                        member(definition("skillRef"), "pattern"), "The skill grammar is the schema's"),
                () -> assertEquals(DomainDescriptorValidator.TRIAGE_SKILL_PATTERN,
                        member(member(properties(), "triage_skill"), "pattern"), "The triage grammar is the schema's"),
                () -> assertEquals(DomainDescriptorValidator.RULE_ID_PATTERN, member(rule, "pattern"),
                        "The rule-id grammar is the schema's"),
                () -> assertEquals(DomainDescriptorValidator.TECHNIQUE_PATTERN, member(technique, "pattern"),
                        "The technique grammar is the schema's"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"domains/java.json", "domains/java-cui.json", "domains/documentation.json",
            "domains/full.json"})
    @DisplayName("every fixture descriptor validates against the schema")
    void fixturesValidateAgainstTheSchema(String fixture) {
        assertTrue(SchemaValidation.validate(compiled, SchemaResource.text(fixture)).isEmpty(),
                "The fixture descriptor validates against the schema");
    }

    @Test
    @DisplayName("a document that breaks the schema's shape is refused by both")
    void shapeViolationsAreRefusedByBoth() {
        var fixture = SchemaResource.text("domains/java.json");
        var violations = List.of(
                fixture.replace("\"format_version\": 1", "\"format_version\": 2"),
                fixture.replace("\"build_system\": \"maven\"", "\"build_system\": \"python\""),
                fixture.replace("skill://pm/domain/java/java-core", "skill://pm/core/java-core"),
                fixture.replace("\"applicability_rules\": [", "\"rules_absent\": ["),
                fixture.replace("\"format_version\": 1,", "\"config_defaults\": {},"));

        for (var document : violations) {
            assertAll(
                    () -> assertFalse(SchemaValidation.validate(compiled, document).isEmpty(),
                            "The schema refuses the broken document"),
                    () -> assertThrows(DomainDescriptorRefusal.class,
                            () -> DomainDescriptorValidator.validate(document.getBytes(UTF_8), "java.json"),
                            "The validator refuses the broken document"));
        }
    }

    @Test
    @DisplayName("the schema is a file of the module's own resources")
    void schemaIsTheModulesOwnFile() {
        var resource = DomainDescriptorSchemaParityTest.class.getClassLoader().getResource(SCHEMA);

        assertTrue(resource != null && "file".equals(resource.getProtocol()),
                "The schema file resolves from the module's resources");
    }
}
