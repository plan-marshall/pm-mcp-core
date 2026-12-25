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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * Scans a project for its {@code marshall-plugin} modules (Domain Extensions § Server-Owned Module Discovery, Plugin
 * bundles row; mirrors {@code pm-plugin-development} {@code plugin_discover.py}): one module per bundle of
 * {@code marketplace/.claude-plugin/marketplace.json}, active only when the marketplace is named {@code plan-marshall}.
 * <p>
 * Skills, agents and commands are discovered as packages with their frontmatter descriptions, and the outbound
 * {@code component_refs} name the bundles a bundle declares as its dependencies. The scan reads descriptor files and
 * frontmatter only and issues no child process.
 *
 * @since 0.1
 */
@UtilityClass
public final class MarshallPluginScan {

    private static final String MARKETPLACE = "marketplace";
    private static final String CLAUDE_PLUGIN = ".claude-plugin";
    private static final String MARKER = "---";
    private static final String PLAN_MARSHALL = "plan-marshall";
    private static final String SKILL = "SKILL.md";
    private static final String MARKDOWN = ".md";
    private static final String SOURCE = "source";
    private static final String NAME = "name";
    private static final String DESCRIPTION = "description";
    private static final String PLUGIN_MANIFEST = "plugin.json";
    private static final String MARKETPLACE_DESCRIPTOR = "marketplace/.claude-plugin/marketplace.json";
    private static final String NOT_READABLE = "%s: not readable: %s";
    private static final String NOT_A_JSON_OBJECT = "%s: the document is not a JSON object";
    private static final long MAX_FRONTMATTER_BYTES = 64L * 1024;

    /**
     * One skill, agent or command package with its frontmatter description.
     *
     * @param name        the package name
     * @param description the frontmatter description, {@code null} where the package declares none
     * @since 0.1
     */
    public record PluginPackage(String name, @Nullable String description) {
    }

    /**
     * One {@code marshall-plugin} bundle module.
     *
     * @param bundleId      the bundle id
     * @param path          the repository-relative bundle directory
     * @param description   the bundle description, {@code null} where none is declared
     * @param skills        the skill packages
     * @param agents        the agent packages
     * @param commands      the command packages
     * @param componentRefs the bundles this bundle declares as its dependencies
     * @since 0.1
     */
    @Builder
    public record PluginBundle(String bundleId, String path, @Nullable String description, List<PluginPackage> skills,
    List<PluginPackage> agents, List<PluginPackage> commands, List<String> componentRefs) {

        /**
         * @param bundleId      the bundle id
         * @param path          the bundle directory
         * @param description   the bundle description
         * @param skills        the skill packages
         * @param agents        the agent packages
         * @param commands      the command packages
         * @param componentRefs the declared dependency bundles
         */
        public PluginBundle {
            skills = List.copyOf(skills);
            agents = List.copyOf(agents);
            commands = List.copyOf(commands);
            componentRefs = List.copyOf(componentRefs);
        }
    }

    /**
     * The result of a scan: the bundles and the per-bundle manifest failures.
     *
     * @param bundles     the discovered bundles
     * @param diagnostics the per-manifest parse failures
     * @since 0.1
     */
    public record ScanResult(List<PluginBundle> bundles, List<DiscoveryDiagnostic> diagnostics) {

        /**
         * @param bundles     the discovered bundles
         * @param diagnostics the per-manifest parse failures
         */
        public ScanResult {
            bundles = List.copyOf(bundles);
            diagnostics = List.copyOf(diagnostics);
        }
    }

    /**
     * Scans a project root. A malformed marketplace or bundle manifest is a diagnostic and never aborts the remaining
     * bundles (ADR core-discovery/003). A bundle manifest a confined read refuses yields the bundle from its marketplace
     * entry — its name, path, description and its on-disk packages — with no references, and the crawl reports the
     * refused file through its own {@code ConfinedFiles} read.
     *
     * @param projectRoot the project root, canonical or not
     * @return the bundles and the per-manifest failures
     */
    public static ScanResult scan(Path projectRoot) {
        var root = ConfinedFiles.canonicalRoot(projectRoot);
        var marketplaceRoot = root.resolve(MARKETPLACE);
        var marketplaceJson = marketplaceRoot.resolve(CLAUDE_PLUGIN).resolve("marketplace.json");
        if (!Files.exists(marketplaceJson, LinkOption.NOFOLLOW_LINKS)) {
            return new ScanResult(List.of(), List.of());
        }
        var descriptor = MARKETPLACE_DESCRIPTOR;
        var content = ConfinedFiles.readBounded(root, marketplaceJson, ModuleDiscovery.MAX_DESCRIPTOR_BYTES);
        if (content.isEmpty()) {
            return new ScanResult(List.of(), List.of(new DiscoveryDiagnostic(descriptor,
                    "the marketplace descriptor is not a confined regular file, or is larger than %d bytes"
                            .formatted(ModuleDiscovery.MAX_DESCRIPTOR_BYTES))));
        }
        Map<?, ?> document;
        try {
            if (!(JsonTreeReader.read(content.get(), descriptor) instanceof Map<?, ?> read)) {
                throw new DescriptorParseException(NOT_A_JSON_OBJECT.formatted(descriptor));
            }
            document = read;
        } catch (DescriptorParseException e) {
            return new ScanResult(List.of(), List.of(new DiscoveryDiagnostic(descriptor, e.getMessage())));
        }
        if (!PLAN_MARSHALL.equals(text(document.get(NAME)))
                || !(document.get("plugins") instanceof List<?> plugins)) {
            return new ScanResult(List.of(), List.of());
        }
        var bundles = new ArrayList<PluginBundle>();
        var diagnostics = new ArrayList<DiscoveryDiagnostic>();
        for (var element : plugins) {
            if (element instanceof Map<?, ?> plugin) {
                try {
                    bundle(root, marketplaceRoot, plugin, diagnostics).ifPresent(bundles::add);
                } catch (DescriptorParseException e) {
                    diagnostics.add(new DiscoveryDiagnostic(
                            manifest(root, marketplaceRoot, plugin), e.getMessage()));
                    skeleton(root, marketplaceRoot, plugin, diagnostics).ifPresent(bundles::add);
                }
            }
        }
        return new ScanResult(bundles, diagnostics);
    }

    /**
     * One bundle as the marketplace names it, before any link is followed.
     *
     * @param name the bundle name
     * @param path the project-relative path of its source
     */
    record BundleSource(String name, String path) {
    }

    /**
     * The bundles the marketplace of a project names, whether their directories exist or not.
     *
     * @param projectRoot the project root, canonical or not
     * @return the bundles whose source is a path inside the project root; empty for a project without a marketplace
     *         and for one whose manifest {@link #scan(Path)} reports
     */
    static List<BundleSource> sources(Path projectRoot) {
        var root = ConfinedFiles.canonicalRoot(projectRoot);
        var content = ConfinedFiles.readBounded(root, root.resolve(MARKETPLACE_DESCRIPTOR),
                ModuleDiscovery.MAX_DESCRIPTOR_BYTES);
        if (content.isEmpty()) {
            return List.of();
        }
        Object document;
        try {
            document = JsonTreeReader.read(content.get(), MARKETPLACE_DESCRIPTOR);
        } catch (DescriptorParseException _) {
            return List.of();
        }
        if (!(document instanceof Map<?, ?> marketplace) || !PLAN_MARSHALL.equals(text(marketplace.get(NAME)))
                || !(marketplace.get("plugins") instanceof List<?> plugins)) {
            return List.of();
        }
        var sources = new ArrayList<BundleSource>();
        for (var element : plugins) {
            if (element instanceof Map<?, ?> plugin) {
                source(root, plugin).ifPresent(sources::add);
            }
        }
        return List.copyOf(sources);
    }

    private static Optional<BundleSource> source(Path root, Map<?, ?> plugin) {
        var name = text(plugin.get(NAME));
        var source = text(plugin.get(SOURCE));
        if (name == null || source == null) {
            return Optional.empty();
        }
        try {
            var directory = root.resolve(MARKETPLACE).resolve(source).normalize();
            return directory.startsWith(root) && !directory.equals(root)
                    ? Optional.of(new BundleSource(name, repositoryPath(root, directory)))
                    : Optional.empty();
        } catch (InvalidPathException _) {
            return Optional.empty();
        }
    }

    private static String manifest(Path projectRoot, Path marketplaceRoot, Map<?, ?> plugin) {
        var source = text(plugin.get(SOURCE));
        if (source == null) {
            return MARKETPLACE_DESCRIPTOR;
        }
        return ConfinedFiles.canonicalUnder(projectRoot, marketplaceRoot, source)
                .map(directory -> repositoryPath(projectRoot,
                        directory.resolve(CLAUDE_PLUGIN).resolve(PLUGIN_MANIFEST)))
                .orElse(MARKETPLACE_DESCRIPTOR);
    }

    private static Optional<PluginBundle> skeleton(Path projectRoot, Path marketplaceRoot, Map<?, ?> plugin,
            List<DiscoveryDiagnostic> diagnostics) {
        var name = text(plugin.get(NAME));
        var source = text(plugin.get(SOURCE));
        if (name == null || source == null) {
            return Optional.empty();
        }
        var bundleDir = ConfinedFiles.canonicalUnder(projectRoot, marketplaceRoot, source);
        if (bundleDir.isEmpty() || !Files.isDirectory(bundleDir.get())) {
            return Optional.empty();
        }
        return Optional.of(PluginBundle.builder()
                .bundleId(name)
                .path(repositoryPath(projectRoot, bundleDir.get()))
                .description(text(plugin.get(DESCRIPTION)))
                .skills(nestedPackages(projectRoot, bundleDir.get().resolve("skills"), diagnostics))
                .agents(markdownPackages(projectRoot, bundleDir.get().resolve("agents"), diagnostics))
                .commands(markdownPackages(projectRoot, bundleDir.get().resolve("commands"), diagnostics))
                .componentRefs(List.of())
                .build());
    }

    private static Optional<PluginBundle> bundle(Path projectRoot, Path marketplaceRoot,
            Map<?, ?> plugin, List<DiscoveryDiagnostic> diagnostics) {
        var name = text(plugin.get(NAME));
        var source = text(plugin.get(SOURCE));
        if (name == null || source == null) {
            return Optional.empty();
        }
        var bundleDir = ConfinedFiles.canonicalUnder(projectRoot, marketplaceRoot, source);
        if (bundleDir.isEmpty() || !Files.isDirectory(bundleDir.get())) {
            throw new DescriptorParseException(
                    "%s: the bundle source is not a directory inside the project root".formatted(source));
        }
        var directory = bundleDir.get();
        var pluginJson = directory.resolve(CLAUDE_PLUGIN).resolve(PLUGIN_MANIFEST);
        var description = text(plugin.get(DESCRIPTION));
        var componentRefs = new TreeSet<String>();
        var manifestContent = ConfinedFiles.readBounded(projectRoot, pluginJson, ModuleDiscovery.MAX_DESCRIPTOR_BYTES);
        if (manifestContent.isEmpty() && Files.exists(pluginJson, LinkOption.NOFOLLOW_LINKS)) {
            diagnostics.add(new DiscoveryDiagnostic(repositoryPath(projectRoot, pluginJson),
                    "the bundle manifest is not a readable regular file inside the project root, or is larger than %d bytes"
                            .formatted(ModuleDiscovery.MAX_DESCRIPTOR_BYTES)));
        }
        if (manifestContent.isPresent()) {
            if (!(JsonTreeReader.read(manifestContent.get(), repositoryPath(projectRoot, pluginJson))
                    instanceof Map<?, ?> manifest)) {
                throw new DescriptorParseException(NOT_A_JSON_OBJECT
                        .formatted(repositoryPath(projectRoot, pluginJson)));
            }
            description = firstNonNull(text(manifest.get(DESCRIPTION)), description);
            componentRefs.addAll(strings(manifest.get("dependencies")));
            componentRefs.addAll(strings(manifest.get("component_refs")));
            componentRefs.addAll(strings(manifest.get("componentRefs")));
        }
        return Optional.of(PluginBundle.builder()
                .bundleId(name)
                .path(repositoryPath(projectRoot, directory))
                .description(description)
                .skills(nestedPackages(projectRoot, directory.resolve("skills"), diagnostics))
                .agents(markdownPackages(projectRoot, directory.resolve("agents"), diagnostics))
                .commands(markdownPackages(projectRoot, directory.resolve("commands"), diagnostics))
                .componentRefs(List.copyOf(componentRefs))
                .build());
    }

    private static List<PluginPackage> nestedPackages(Path root, Path directory,
            List<DiscoveryDiagnostic> diagnostics) {
        var confined = ConfinedFiles.canonicalUnder(root, directory);
        if (confined.isEmpty() || !Files.isDirectory(confined.get())) {
            reportRefusedDirectory(root, directory, diagnostics);
            return List.of();
        }
        try (Stream<Path> children = Files.list(confined.get())) {
            var packages = new ArrayList<PluginPackage>();
            children.filter(Files::isDirectory)
                    .sorted()
                    .forEach(child -> {
                        var canonical = ConfinedFiles.canonicalUnder(root, child);
                        if (canonical.isPresent() && Files.isDirectory(canonical.get())) {
                            var name = child.getFileName().toString();
                            var rawSkill = canonical.get().resolve(SKILL);
                            var skill = ConfinedFiles.canonicalUnder(root, rawSkill);
                            if (skill.isEmpty() && Files.exists(rawSkill, LinkOption.NOFOLLOW_LINKS)) {
                                diagnostics.add(new DiscoveryDiagnostic(repositoryPath(root, rawSkill),
                                        "the package file does not resolve inside the project root"));
                            }
                            packages.add(new PluginPackage(name, skill.filter(Files::isRegularFile)
                                    .map(file -> frontmatter(root, file, diagnostics))
                                    .orElse(null)));
                        }
                    });
            return List.copyOf(packages);
        } catch (IOException | UncheckedIOException e) {
            throw new DescriptorParseException(NOT_READABLE.formatted(directory, e.getMessage()), e);
        }
    }

    private static List<PluginPackage> markdownPackages(Path root, Path directory,
            List<DiscoveryDiagnostic> diagnostics) {
        var confined = ConfinedFiles.canonicalUnder(root, directory);
        if (confined.isEmpty() || !Files.isDirectory(confined.get())) {
            reportRefusedDirectory(root, directory, diagnostics);
            return List.of();
        }
        try (Stream<Path> children = Files.list(confined.get())) {
            var packages = new ArrayList<PluginPackage>();
            children.filter(child -> child.getFileName().toString().endsWith(MARKDOWN))
                    .filter(child -> Files.isRegularFile(child) || Files.isSymbolicLink(child))
                    .sorted()
                    .forEach(child -> {
                        var name = child.getFileName().toString();
                        var canonical = ConfinedFiles.canonicalUnder(root, child);
                        if (canonical.isPresent() && Files.isRegularFile(canonical.get())) {
                            packages.add(new PluginPackage(stripMarkdown(name),
                                    frontmatter(root, canonical.get(), diagnostics)));
                        } else if (Files.exists(child, LinkOption.NOFOLLOW_LINKS)) {
                            diagnostics.add(new DiscoveryDiagnostic(repositoryPath(root, child),
                                    "the package file does not resolve inside the project root"));
                        }
                    });
            return List.copyOf(packages);
        } catch (IOException | UncheckedIOException e) {
            throw new DescriptorParseException(NOT_READABLE.formatted(directory, e.getMessage()), e);
        }
    }

    private static void reportRefusedDirectory(Path root, Path directory, List<DiscoveryDiagnostic> diagnostics) {
        if (Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) {
            diagnostics.add(new DiscoveryDiagnostic(repositoryPath(root, directory),
                    "the package directory does not resolve inside the project root"));
        }
    }

    private static @Nullable String frontmatter(Path root, Path file, List<DiscoveryDiagnostic> diagnostics) {
        var content = ConfinedFiles.readBounded(root, file, MAX_FRONTMATTER_BYTES);
        if (content.isEmpty()) {
            diagnostics.add(new DiscoveryDiagnostic(repositoryPath(root, file),
                    "the package file is not a readable regular file inside the project root, or is larger than %d bytes"
                            .formatted(MAX_FRONTMATTER_BYTES)));
            return null;
        }
        var lines = new String(content.get(), StandardCharsets.UTF_8).split("\\R");
        if (lines.length == 0 || !MARKER.equals(lines[0].strip())) {
            return null;
        }
        for (int index = 1; index < lines.length; index++) {
            var line = lines[index];
            if (MARKER.equals(line.strip())) {
                return null;
            }
            if (line.strip().startsWith("description:")) {
                return unquote(line.substring(line.indexOf(':') + 1).strip());
            }
        }
        return null;
    }

    private static String unquote(String value) {
        if (value.length() >= 2 && (value.startsWith("\"") && value.endsWith("\"")
                || value.startsWith("'") && value.endsWith("'"))) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }

    private static String stripMarkdown(String name) {
        return name.substring(0, name.length() - MARKDOWN.length());
    }

    private static List<String> strings(Object value) {
        if (!(value instanceof List<?> list)) {
            return List.of();
        }
        return list.stream().filter(String.class::isInstance).map(String.class::cast).toList();
    }

    private static @Nullable String firstNonNull(@Nullable String first, @Nullable String second) {
        return first != null ? first : second;
    }

    private static @Nullable String text(Object value) {
        return value instanceof String text ? text : null;
    }

    private static String repositoryPath(Path projectRoot, Path path) {
        return projectRoot.relativize(path).toString().replace('\\', '/');
    }
}
