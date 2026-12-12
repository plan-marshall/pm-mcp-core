/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/**
 * The marshall-plugin scan yields one module per bundle of a {@code plan-marshall} marketplace, with its skills,
 * agents and commands as packages with frontmatter descriptions and its outbound {@code component_refs} (Domain
 * Extensions § Server-Owned Module Discovery, Plugin bundles row). The fixture marketplace is the contract.
 */
@DisplayName("Marshall-plugin scan")
class MarshallPluginScanTest {

    private static void marketplace(Path root, String name) throws Exception {
        DiscoveryFixtures.file(root, "marketplace/.claude-plugin/marketplace.json", """
                { "name": "%s", "plugins": [ { "name": "bundle-one", "source": "./bundles/one" } ] }
                """.formatted(name));
        DiscoveryFixtures.file(root, "marketplace/bundles/one/.claude-plugin/plugin.json", """
                { "name": "bundle-one", "description": "the first bundle",
                  "dependencies": ["bundle-two"] }
                """);
        DiscoveryFixtures.file(root, "marketplace/bundles/one/skills/alpha/SKILL.md", """
                ---
                description: the alpha skill
                ---
                body
                """);
        DiscoveryFixtures.file(root, "marketplace/bundles/one/agents/reviewer.md", """
                ---
                description: the reviewer agent
                ---
                body
                """);
        DiscoveryFixtures.file(root, "marketplace/bundles/one/commands/ship.md", """
                ---
                description: the ship command
                ---
                body
                """);
    }

    @Test
    @DisplayName("yields one bundle with its packages and references")
    void yieldsBundle(@TempDir Path root) throws Exception {
        marketplace(root, "plan-marshall");

        var bundles = MarshallPluginScan.scan(root).bundles();

        assertEquals(1, bundles.size(), "The scan yields one bundle");
        var bundle = bundles.getFirst();
        assertAll(
                () -> assertEquals("bundle-one", bundle.bundleId(), "The bundle id is the plugin name"),
                () -> assertEquals("marketplace/bundles/one", bundle.path(), "The bundle path is relative"),
                () -> assertEquals(List.of(new MarshallPluginScan.PluginPackage("alpha", "the alpha skill")),
                        bundle.skills(), "The skill package carries its description"),
                () -> assertEquals(List.of(new MarshallPluginScan.PluginPackage("reviewer", "the reviewer agent")),
                        bundle.agents(), "The agent package carries its description"),
                () -> assertEquals(List.of(new MarshallPluginScan.PluginPackage("ship", "the ship command")),
                        bundle.commands(), "The command package carries its description"),
                () -> assertEquals(List.of("bundle-two"), bundle.componentRefs(),
                        "The declared dependency is a component reference"));
    }

    @Test
    @DisplayName("yields nothing for a marketplace of another name")
    void yieldsNothingForAnotherMarketplace(@TempDir Path root) throws Exception {
        marketplace(root, "another-marketplace");

        assertTrue(MarshallPluginScan.scan(root).bundles().isEmpty(),
                "A marketplace of another name is inactive");
    }

    @Test
    @DisplayName("reports a malformed bundle manifest and keeps the bundle")
    void reportsMalformedBundleManifest(@TempDir Path root) throws Exception {
        marketplace(root, "plan-marshall");
        DiscoveryFixtures.file(root, "marketplace/bundles/one/.claude-plugin/plugin.json", "{");

        var result = MarshallPluginScan.scan(root);

        assertAll(
                () -> assertEquals(1, result.diagnostics().size(), "The malformed manifest is reported"),
                () -> assertEquals(1, result.bundles().size(), "The bundle is still named"));
    }

    @Test
    @DisplayName("yields a package without a frontmatter description")
    void yieldsPackageWithoutFrontmatter(@TempDir Path root) throws Exception {
        marketplace(root, "plan-marshall");
        DiscoveryFixtures.file(root, "marketplace/bundles/one/commands/plain.md", "no frontmatter\n");

        var commands = MarshallPluginScan.scan(root).bundles().getFirst().commands();

        assertTrue(commands.contains(new MarshallPluginScan.PluginPackage("plain", null)),
                "A package without frontmatter carries no description");
    }

    @Test
    @DisplayName("yields nothing for a project without a marketplace")
    void yieldsNothingWithoutMarketplace(@TempDir Path root) {
        assertTrue(MarshallPluginScan.scan(root).bundles().isEmpty(),
                "A project without a marketplace carries no bundle");
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("scans a root reached through a symbolic link")
    void scansThroughASymbolicLink(@TempDir Path base) throws Exception {
        var real = DiscoveryFixtures.directory(base, "real");
        marketplace(real, "plan-marshall");
        var linked = DiscoveryFixtures.symlink(base, "linked", real);

        var bundles = MarshallPluginScan.scan(linked).bundles();

        assertEquals("marketplace/bundles/one", bundles.getFirst().path(),
                "The linked root yields repository-relative bundle paths");
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("refuses a symlinked marketplace descriptor")
    void refusesSymlinkedMarketplace(@TempDir Path root, @TempDir Path outside) throws Exception {
        DiscoveryFixtures.file(root, "marketplace/bundles/one/.claude-plugin/plugin.json",
                "{ \"name\": \"one\" }");
        var target = DiscoveryFixtures.file(outside, "marketplace.json", """
                { "name": "plan-marshall", "plugins": [ { "name": "outside", "source": "./bundles/one" } ] }
                """);
        DiscoveryFixtures.symlink(root, "marketplace/.claude-plugin/marketplace.json", target);

        var result = MarshallPluginScan.scan(root);

        assertAll(
                () -> assertEquals(1, result.diagnostics().size(), "The escaping descriptor is a diagnostic"),
                () -> assertTrue(result.bundles().isEmpty(), "No bundle is read from outside the root"));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("reports a dangling marketplace link")
    void reportsDanglingMarketplaceLink(@TempDir Path root) throws Exception {
        DiscoveryFixtures.symlink(root, "marketplace/.claude-plugin/marketplace.json", root.resolve("missing.json"));

        var result = MarshallPluginScan.scan(root);

        assertEquals(1, result.diagnostics().size(), "The dangling link is a diagnostic");
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("reports a dangling Markdown package link")
    void reportsDanglingMarkdownPackage(@TempDir Path root) throws Exception {
        marketplace(root, "plan-marshall");
        DiscoveryFixtures.symlink(root, "marketplace/bundles/one/commands/missing.md",
                root.resolve("missing.md"));

        var result = MarshallPluginScan.scan(root);

        assertTrue(result.diagnostics().stream()
                        .anyMatch(diagnostic -> diagnostic.path().endsWith("commands/missing.md")),
                "The dangling package link is a diagnostic");
    }

    @Test
    @DisplayName("reports a refused package file and keeps the package")
    void reportsRefusedPackageFile(@TempDir Path root) throws Exception {
        marketplace(root, "plan-marshall");
        DiscoveryFixtures.file(root, "marketplace/bundles/one/skills/alpha/SKILL.md", "a".repeat(64 * 1024 + 1));

        var result = MarshallPluginScan.scan(root);

        var bundle = result.bundles().getFirst();
        assertAll(
                () -> assertEquals(1, result.diagnostics().size(), "The oversized package file is a diagnostic"),
                () -> assertEquals(List.of(new MarshallPluginScan.PluginPackage("alpha", null)), bundle.skills(),
                        "The package is kept without a description"));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("refuses a symlinked bundle directory")
    void refusesSymlinkedBundleDirectory(@TempDir Path root, @TempDir Path outside) throws Exception {
        var outsideBundle = DiscoveryFixtures.directory(outside, "bundle");
        DiscoveryFixtures.file(outside, "bundle/.claude-plugin/plugin.json", "{ \"name\": \"outside\" }");
        DiscoveryFixtures.file(root, "marketplace/.claude-plugin/marketplace.json", """
                { "name": "plan-marshall", "plugins": [ { "name": "bundle", "source": "./bundles/b" } ] }
                """);
        DiscoveryFixtures.symlink(root, "marketplace/bundles/b", outsideBundle);

        var result = MarshallPluginScan.scan(root);

        assertAll(
                () -> assertEquals(1, result.diagnostics().size(), "The escaping bundle is a diagnostic"),
                () -> assertTrue(result.bundles().isEmpty(), "No bundle is read from outside the root"));
    }
}
