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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The Axis-C resolver list and its scope metadata (Domain Extensions § Sealed Java Interfaces for Axes A–D): {@code
 * EdgeDerivationAxis.all()} lists the eight sealed permits once and the test compares the list with the permits
 * clause, so a permitted resolver cannot be omitted, and each resolver states its own edge scope rather than assuming
 * its resolver id equals a build-system name. The build-system wire names are the specification's contract, so the
 * fixtures write them literally.
 */
@EnableGeneratorController
@DisplayName("The Axis-C resolver axis")
class EdgeDerivationAxisTest {

    private static DiscoveredModuleFacts module(String buildSystem) {
        var id = Generators.letterStrings(6, 10).next().toLowerCase(Locale.ROOT);
        return DiscoveredModuleFacts.builder()
                .moduleId(id)
                .path(id)
                .packaging("jar")
                .declaredDependencies(List.of())
                .buildSystems(Set.of(buildSystem))
                .testDirectoryPresent(false)
                .files(Set.of())
                .coordinates(Map.of())
                .parent(null)
                .componentRefs(List.of())
                .descriptorHash("a".repeat(64))
                .build();
    }

    @Test
    @DisplayName("lists every permitted resolver once and compares the list with the permits clause")
    void listsEveryPermittedResolver() {
        var permitted = Arrays.stream(EdgeDerivationAxis.class.getPermittedSubclasses())
                .map(Class::getName).collect(Collectors.toSet());
        var actual = EdgeDerivationAxis.all().stream()
                .map(resolver -> resolver.getClass().getName()).collect(Collectors.toSet());
        var ids = EdgeDerivationAxis.all().stream().map(EdgeDerivationAxis::resolverId).toList();

        assertAll("The resolver list is the sealed permit set",
                () -> assertEquals(permitted, actual,
                        "Every permitted resolver is listed and no other"),
                () -> assertEquals(permitted.size(), EdgeDerivationAxis.all().size(),
                        "No permitted resolver is listed twice"),
                () -> assertEquals(ids.size(), Set.copyOf(ids).size(),
                        "Every resolver has a unique resolver id"),
                () -> assertEquals(List.of("documentation", "gradle", "lsp", "markdown", "maven", "npm",
                        "project-script", "pyproject"), ids, "The list is ordered by resolver id"));
    }

    @Test
    @DisplayName("builds the resolver list once instead of constructing resolvers per module and query")
    void buildsTheResolverListOnce() {
        var first = EdgeDerivationAxis.all();
        var constructions = Collections.newSetFromMap(new IdentityHashMap<EdgeDerivationAxis, Boolean>());
        for (var module = 0; module < 12; module++) {
            constructions.addAll(EdgeDerivationAxis.all());
        }
        var observed = constructions.size();

        assertAll("The resolver list is built once for every module and query",
                () -> assertSame(first, EdgeDerivationAxis.all(),
                        "all() answers the same built list instance"),
                () -> assertEquals(first.size(), observed,
                        "Repeated all() calls construct no resolver again"));
    }

    @Test
    @DisplayName("each resolver states its own build-system scope")
    void statesItsOwnBuildSystemScope() {
        var mavenModule = module("maven");
        var npmModule = module("npm");

        assertAll("The scope is stated per resolver",
                () -> assertTrue(new MavenEdgeResolver().mayDeriveEdgesFor(mavenModule),
                        "The Maven resolver covers a Maven module"),
                () -> assertFalse(new MavenEdgeResolver().mayDeriveEdgesFor(npmModule),
                        "The Maven resolver does not cover an npm module"),
                () -> assertTrue(new NpmEdgeResolver().mayDeriveEdgesFor(npmModule),
                        "The npm resolver covers an npm module"),
                () -> assertTrue(new MarkdownCrossRefResolver().mayDeriveEdgesFor(mavenModule),
                        "The markdown resolver covers every module"),
                () -> assertTrue(new ProjectScriptEdgeResolver().mayDeriveEdgesFor(mavenModule),
                        "The project-script resolver covers every module"),
                () -> assertFalse(new LspSymbolEdgeResolver().mayDeriveEdgesFor(mavenModule),
                        "The lsp resolver covers no module until its milestone"));
    }
}
