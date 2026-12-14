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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.config.ConfigValueDomain;
import de.planmarshall.core.config.EffectiveConfigKeys;

/**
 * The provider lists of the five code carriers name every member of {@link Provider} their domain covers.
 * <p>
 * The carriers are the compiled configuration table ({@code EffectiveConfigKeys}: {@code project.ci_provider} and the
 * {@code local-config.integrations} entries), the four schemas ({@code config-project.schema.json} {@code ci_provider},
 * {@code local-config.schema.json} {@code integrations}, {@code machine-config.schema.json} {@code providers} and
 * {@code credential-file.schema.json} {@code token_kind}), and {@link Provider} itself is the reference they are checked
 * against, not a sixth carrier.
 * <p>
 * Every expected member set is derived from {@link Provider#values()} at run time, and the one thing each carrier states
 * itself is which members its domain leaves out: the machine providers and the integrations name every provider, the CI
 * provider and the token kinds name every provider except {@code git} (a transport) and {@code sonar} (a code-analysis
 * adapter with no CI provider and no {@code token_kind}). A sixth provider is therefore expected in every carrier until
 * each of them is extended, and a carrier that lacks {@code forgejo} is reported (the matched negative control).
 * <p>
 * The test lives in {@code pm-runtime} because only there the {@link Provider} enum and the {@code pm-core} schemas are
 * both on the classpath.
 */
@DisplayName("Provider lists parity")
class ProviderListsParityTest {

    /** The project configuration schema (the {@code ci_provider} list). */
    private static final String CONFIG_PROJECT = "de/planmarshall/core/config/config-project.schema.json";
    /** The operator local configuration schema (the {@code integrations} list). */
    private static final String LOCAL_CONFIG = "de/planmarshall/core/config/local-config.schema.json";
    /** The machine configuration schema (the {@code providers} list). */
    private static final String MACHINE_CONFIG = "de/planmarshall/runtime/config/machine-config.schema.json";
    /** The credential file schema (the {@code token_kind} list). */
    private static final String CREDENTIAL_FILE = "de/planmarshall/runtime/credentials/credential-file.schema.json";

    /** The member of the integrations object that is no provider. */
    private static final String PROVENANCE = "provenance";

    /** @return every provider's wire name, sorted */
    private static List<String> providerNames() {
        return sorted(Arrays.stream(Provider.values()).map(Provider::wireName).toList());
    }

    /**
     * @return the providers the CI-carrier domain admits: every provider that is neither the git transport nor the
     *         code-analysis adapter
     */
    private static Set<String> ciProviders() {
        return Arrays.stream(Provider.values()).map(Provider::wireName)
                .filter(name -> !Set.of(Provider.GIT.wireName(), Provider.SONAR.wireName()).contains(name))
                .collect(Collectors.toCollection(TreeSet::new));
    }

    @Test
    @DisplayName("the compiled ci_provider key names every CI provider")
    void compiledCiProviderKey() {
        var domain = EffectiveConfigKeys.find("project.ci_provider").orElseThrow().domain();

        assertEquals(sorted(ciProviders()), sorted(((ConfigValueDomain.Enumeration) domain).values()),
                "the compiled ci_provider key names every CI provider");
    }

    @Test
    @DisplayName("the compiled integrations keys name every provider")
    void compiledIntegrationKeys() {
        var integrations = EffectiveConfigKeys.all().stream()
                .map(key -> key.key().split("\\.", -1))
                .filter(segments -> segments.length == 3 && "local-config".equals(segments[0])
                        && "integrations".equals(segments[1]))
                .map(segments -> segments[2]).toList();

        assertEquals(Set.of(), new TreeSet<>(missing(integrations, providerNames())),
                "the compiled integrations keys name every provider");
    }

    @Test
    @DisplayName("the ci_provider list of the project schema names every CI provider")
    void projectSchemaCiProvider() {
        var schema = SchemaResource.load(CONFIG_PROJECT);

        assertEquals(sorted(ciProviders()), sorted(enumeration(schema, "ci_provider")),
                "the project schema's ci_provider names every CI provider");
    }

    @Test
    @DisplayName("the integrations list of the local-config schema names every provider")
    void localConfigSchemaIntegrations() {
        var schema = SchemaResource.load(LOCAL_CONFIG);
        var integrations = SchemaResource.object(SchemaResource.object(
                SchemaResource.object(schema.get("properties")).get("integrations")).get("properties")).keySet()
                .stream().map(String::valueOf).filter(name -> !PROVENANCE.equals(name)).toList();

        assertEquals(Set.of(), new TreeSet<>(missing(integrations, providerNames())),
                "the local-config integrations name every provider");
    }

    @Test
    @DisplayName("the providers list of the machine schema names every provider")
    void machineSchemaProviders() {
        var schema = SchemaResource.load(MACHINE_CONFIG);
        var providers = SchemaResource.object(SchemaResource.object(schema.get("properties")).get("providers"));
        var names = SchemaResource.array(SchemaResource.object(providers.get("propertyNames")).get("enum")).stream()
                .map(String::valueOf).toList();

        assertEquals(providerNames(), sorted(names), "the machine providers list names every provider");
    }

    @Test
    @DisplayName("the token kinds of the credential schema cover every CI provider")
    void credentialSchemaTokenKinds() {
        var kinds = enumeration(SchemaResource.load(CREDENTIAL_FILE), "token_kind");

        var uncovered = new TreeSet<String>();
        for (String provider : ciProviders()) {
            if (kinds.stream().noneMatch(kind -> kind.startsWith(provider + "_"))) {
                uncovered.add(provider);
            }
        }
        assertAll("the token kinds",
                () -> assertFalse(kinds.isEmpty(), "the credential schema names token kinds"),
                () -> assertEquals(Set.of(), uncovered, "every CI provider has a token kind"));
    }

    /** @return the {@code enum} of one property of a schema, as strings */
    private static List<String> enumeration(Map<?, ?> schema, String property) {
        var properties = SchemaResource.object(schema.get("properties"));
        return SchemaResource.array(SchemaResource.object(properties.get(property)).get("enum")).stream()
                .map(String::valueOf).toList();
    }

    /**
     * @param carrier  a carrier's list
     * @param expected the expected members
     * @return the expected members the carrier lacks, sorted
     */
    static List<String> missing(Collection<String> carrier, Collection<String> expected) {
        return expected.stream().filter(member -> !carrier.contains(member)).sorted().toList();
    }

    /** @return the values of a list, sorted */
    private static List<String> sorted(Collection<String> values) {
        var sorted = new ArrayList<>(values);
        sorted.sort(String::compareTo);
        return List.copyOf(sorted);
    }

    /** The negative controls of the guard, over lists the test writes itself. */
    @Nested
    @DisplayName("negative controls")
    class NegativeControls {

        @Test
        @DisplayName("a carrier list without forgejo is reported")
        void carrierWithoutForgejoIsReported() {
            var carrier = List.of(Provider.GIT.wireName(), Provider.GITHUB.wireName(), Provider.GITLAB.wireName(),
                    Provider.SONAR.wireName());

            assertEquals(List.of(Provider.FORGEJO.wireName()), missing(carrier, providerNames()),
                    "a list without forgejo is reported");
        }

        @Test
        @DisplayName("a carrier list with every provider is accepted")
        void completeCarrierIsAccepted() {
            assertEquals(List.of(), missing(providerNames(), providerNames()),
                    "a complete list has nothing missing");
        }
    }
}
