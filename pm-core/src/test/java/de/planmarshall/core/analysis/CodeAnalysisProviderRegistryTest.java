/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.analysis;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingScope;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The registry of code analysis providers (PM-IMPL-1): members passed to its constructor, found by their id.
 */
@EnableGeneratorController
@DisplayName("Code analysis provider registry")
class CodeAnalysisProviderRegistryTest {

    // static: an arbitrary provider id, only ever looked up by that same value.
    private static final String PROVIDER = "p" + CoreGenerators.lowerCaseWords(3, 10).next();
    // Derived from PROVIDER: the unregistered case needs the two ids to be different by construction.
    private static final String OTHER = PROVIDER + "-other";
    // Derived from PROVIDER: the third id must stay distinct from the other two by construction.
    private static final String THIRD = PROVIDER + "-third";

    /** A provider that only names itself; its operations are never called by the registry. */
    private record NamedProvider(String id) implements CodeAnalysisProvider {

        @Override
        public AnalysisCallResult<AnalysisResult> status(FindingScope target) {
            return AnalysisCallResult.status(AnalysisOutcome.PROVIDER_UNAVAILABLE, null);
        }

        @Override
        public AnalysisCallResult<List<Finding>> issues(FindingScope target) {
            return AnalysisCallResult.issues(AnalysisOutcome.PROVIDER_UNAVAILABLE, null, null);
        }
    }

    @Test
    @DisplayName("a provider registered under its id is found")
    void found() {
        var provider = new NamedProvider(PROVIDER);
        var registry = new CodeAnalysisProviderRegistry(List.of(provider, new NamedProvider(OTHER)));

        assertSame(provider, registry.find(PROVIDER).orElseThrow(),
                "the found provider is the same instance");
    }

    @Test
    @DisplayName("an unregistered id answers empty")
    void unregistered() {
        var registry = new CodeAnalysisProviderRegistry(List.of(new NamedProvider(PROVIDER)));

        assertAll(
                () -> assertEquals(Optional.empty(), registry.find(OTHER), "an unregistered id answers empty"),
                () -> assertEquals(Optional.empty(), registry.find(null), "a null id answers empty"),
                () -> assertEquals(Optional.empty(),
                        new CodeAnalysisProviderRegistry(List.of()).find(PROVIDER),
                        "an empty registry answers empty"));
    }

    @Test
    @DisplayName("ids lists the registered ids in the order the providers were passed, and cannot be changed")
    void ids() {
        var registry = new CodeAnalysisProviderRegistry(
                List.of(new NamedProvider(THIRD), new NamedProvider(PROVIDER), new NamedProvider(OTHER)));
        var ids = registry.ids();
        var added = Generators.letterStrings(3, 10).next();

        assertAll(
                () -> assertEquals(List.of(THIRD, PROVIDER, OTHER), new ArrayList<>(ids),
                        "the ids keep the order the providers were passed in"),
                () -> assertThrows(UnsupportedOperationException.class,
                        () -> ids.add(added), "the ids cannot be changed by a caller"));
    }

    @Test
    @DisplayName("the registry keeps its members when the passed collection changes")
    void immutable() {
        var providers = new ArrayList<CodeAnalysisProvider>(List.of(new NamedProvider(PROVIDER)));
        var registry = new CodeAnalysisProviderRegistry(providers);
        providers.add(new NamedProvider(OTHER));

        assertEquals(Optional.empty(), registry.find(OTHER),
                "the registry does not hold the later provider");
    }

    @Test
    @DisplayName("a second provider under the same id is refused")
    void duplicate() {
        var providers = List.of(new NamedProvider(PROVIDER), new NamedProvider(PROVIDER));

        assertThrows(IllegalArgumentException.class, () -> new CodeAnalysisProviderRegistry(providers),
                "a duplicate provider id is refused");
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"", "so", "Sonar", "-sonar", "sonar-", "son_ar", "sonar.cloud"})
    @DisplayName("an id outside the provider id pattern is refused")
    void invalidId(String id) {
        var providers = List.of(new NamedProvider(id));

        assertThrows(IllegalArgumentException.class, () -> new CodeAnalysisProviderRegistry(providers),
                "an id outside the pattern is refused");
    }

    @ParameterizedTest
    @EnumSource(FindingSourceKind.class)
    @DisplayName("an id that is the wire name of a finding source is refused by that name")
    void nameOfAFindingSource(FindingSourceKind kind) {
        var providers = List.of(new NamedProvider(PROVIDER), new NamedProvider(kind.wireName()));

        var refused = assertThrows(IllegalArgumentException.class, () -> new CodeAnalysisProviderRegistry(providers),
                "the name of a finding source is refused");

        assertAll(
                () -> assertTrue(refused.getMessage().contains("'" + kind.wireName() + "'"),
                        "the refusal names the refused id"),
                () -> assertTrue(refused.getMessage().contains("the name of a finding source"),
                        "the refusal says what the id is taken by"));
    }

    @Test
    @DisplayName("the ids of the shipped providers, and one that only begins with a source's name, are registered")
    void idsBesideTheFindingSources() {
        // the ids of pm-provider-sonar and pm-provider-github are the contract of their catalogue entries
        var ids = List.of("sonar", "github-code-scanning", FindingSourceKind.REVIEW.wireName() + "-" + PROVIDER);

        var registry = new CodeAnalysisProviderRegistry(ids.stream().map(NamedProvider::new).toList());

        assertEquals(ids, new ArrayList<>(registry.ids()), "each of these ids is registered as it is");
    }

    @Test
    @DisplayName("a missing collection, provider or id is refused")
    void missing() {
        var withNullProvider = Arrays.asList(new NamedProvider("sonar"), null);
        var withNullId = List.of(new NamedProvider(null));

        assertAll(
                () -> assertThrows(NullPointerException.class,
                        () -> new CodeAnalysisProviderRegistry(null), "a missing collection is refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> new CodeAnalysisProviderRegistry(withNullProvider),
                        "a null provider in the list is refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> new CodeAnalysisProviderRegistry(withNullId), "a null provider id is refused"));
    }
}
