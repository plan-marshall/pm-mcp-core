/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.config;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.config.ConfigValueDomain;
import de.planmarshall.core.config.EffectiveConfigKeys;

/**
 * The provider records and their carriers (Domain Extensions § Providers): the five shipped records name the providers
 * the earlier enum carried, and the configuration schemas no longer fix the five names, keying {@code providers} and
 * {@code integrations} by a {@code provider_id}.
 */
@SuppressWarnings("java:S6213")
// the specification calls every catalogue entry a record
@DisplayName("Provider records and their carriers")
class ProviderListsParityTest {

    private static final String CONFIG_PROJECT = "de/planmarshall/core/config/config-project.schema.json";
    private static final String LOCAL_CONFIG = "de/planmarshall/core/config/local-config.schema.json";
    private static final String MACHINE_CONFIG = "de/planmarshall/runtime/config/machine-config.schema.json";
    private static final String CREDENTIAL_FILE = "de/planmarshall/runtime/credentials/credential-file.schema.json";

    private static List<String> providerNames() {
        return ProviderCatalogue.shipped().keys();
    }

    private static Set<String> ciProviders() {
        var names = new TreeSet<String>();
        ProviderCatalogue.shipped().records().forEach(record -> {
            var implementation = record.members().get("implementation").text().orElseThrow();
            if (!Set.of("git", "sonar").contains(implementation)) {
                names.add(implementation);
            }
        });
        return names;
    }

    @Test
    @DisplayName("the five shipped records name the providers the enum carried")
    void fiveShippedRecords() {
        assertEquals(List.of("forgejo", "git", "github", "gitlab", "sonar"), providerNames(),
                "the five shipped provider records are present");
    }

    @Test
    @DisplayName("the ci_provider key is a provider_id text, not a fixed enumeration")
    void compiledCiProviderKey() {
        var domain = EffectiveConfigKeys.find("project.ci_provider").orElseThrow().domain();

        assertInstanceOf(ConfigValueDomain.Text.class, domain, "the ci_provider key accepts a provider_id");
    }

    @Test
    @DisplayName("the compiled integrations keys use a wildcard segment for the provider_id")
    void compiledIntegrationKeys() {
        var keys = EffectiveConfigKeys.all().stream().map(key -> key.key())
                .filter(key -> key.startsWith("local-config.integrations"))
                .filter(key -> key.contains("*")).toList();

        assertEquals(Set.of("local-config.integrations.*", "local-config.integrations.*.variant",
                        "local-config.integrations.*.credential_key"), new TreeSet<>(keys),
                "the compiled integrations keys use the wildcard segment");
    }

    @Test
    @DisplayName("the ci_provider property of the project schema carries a provider_id pattern")
    void projectSchemaCiProvider() {
        var schema = SchemaResource.load(CONFIG_PROJECT);
        var properties = SchemaResource.object(schema.get("properties"));
        var ciProvider = SchemaResource.object(properties.get("ci_provider"));

        assertAll("The ci_provider schema is a provider_id pattern",
                () -> assertFalse(ciProvider.containsKey("enum"), "the schema no longer fixes the list"),
                () -> assertTrue(ciProvider.containsKey("pattern"), "the schema carries a provider_id pattern"));
    }

    @Test
    @DisplayName("the integrations object of the local-config schema no longer fixes the providers")
    void localConfigSchemaIntegrations() {
        var schema = SchemaResource.load(LOCAL_CONFIG);
        var integrations = SchemaResource.object(SchemaResource.object(schema.get("properties"))
                .get("integrations"));
        var properties = SchemaResource.object(integrations.get("properties")).keySet().stream()
                .map(String::valueOf).toList();

        assertAll("The integrations schema is keyed by provider_id",
                () -> assertTrue(integrations.containsKey("propertyNames"),
                        "the integrations object declares provider_id property names"),
                () -> assertEquals(List.of("provenance"), List.copyOf(properties),
                        "only provenance stays a fixed property"),
                () -> assertInstanceOf(Map.class, integrations.get("additionalProperties"), "the other integration keys are validated by one schema"));
    }

    @Test
    @DisplayName("the providers object of the machine schema no longer fixes the providers")
    void machineSchemaProviders() {
        var schema = SchemaResource.load(MACHINE_CONFIG);
        var providers = SchemaResource.object(SchemaResource.object(schema.get("properties")).get("providers"));
        var propertyNames = SchemaResource.object(providers.get("propertyNames"));

        assertAll("The machine providers schema is keyed by provider_id",
                () -> assertFalse(propertyNames.containsKey("enum"), "the schema no longer fixes the five names"),
                () -> assertTrue(propertyNames.containsKey("pattern"), "the schema carries a provider_id pattern"));
    }

    @Test
    @DisplayName("the token kinds of the credential schema cover every CI provider implementation")
    void credentialSchemaTokenKinds() {
        var schema = SchemaResource.load(CREDENTIAL_FILE);
        var properties = SchemaResource.object(schema.get("properties"));
        var kinds = SchemaResource.array(SchemaResource.object(properties.get("token_kind")).get("enum")).stream()
                .map(String::valueOf).toList();
        var uncovered = new TreeSet<String>();
        for (String provider : ciProviders()) {
            if (kinds.stream().noneMatch(kind -> kind.startsWith(provider + "_"))) {
                uncovered.add(provider);
            }
        }

        assertAll("The token kinds",
                () -> assertFalse(kinds.isEmpty(), "the credential schema names token kinds"),
                () -> assertEquals(Set.of(), uncovered, "every CI provider has a token kind"));
    }

    @Test
    @DisplayName("a missing expected member is reported")
    void missingMemberIsReported() {
        var carrier = new ArrayList<>(providerNames());
        carrier.remove("forgejo");

        assertEquals(List.of("forgejo"), missing(carrier, providerNames()),
                "a carrier list without forgejo is reported");
    }

    private static List<String> missing(Collection<String> carrier, Collection<String> expected) {
        return expected.stream().filter(member -> !carrier.contains(member)).sorted().toList();
    }
}
