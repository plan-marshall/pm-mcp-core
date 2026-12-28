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

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The discovered facts of one module that Axis A evaluates its applicability rules against (Domain Extensions §
 * Declarative Domain Descriptor Schema, {@code when} predicates).
 * <p>
 * The facts are read from the module record of the {@code module_discovery} derived fact, not from the build files
 * themselves: the module id, its repository-relative path, its packaging, the dependency coordinates it declares, the
 * build systems discovery attributes to it, whether it carries a test directory, and the module-relative paths that
 * exist in it. A module without a packaging fact keeps {@link #packaging()} {@code null}; a module to which discovery
 * attributes no build system carries an empty {@link #buildSystems()} set, which is what the predicate value
 * {@code none} holds for (PM-WATCH-EXT-36, decided 2026-10-29: the module record carries a {@code build_systems} array
 * and an empty array means none).
 * <p>
 * The record also carries what the crawl reads and the fact value preserves: the module's coordinate per build system
 * (Maven {@code groupId:artifactId}, Gradle the project path, npm the package name, pyproject the {@code project.name}),
 * the module id of the Maven reactor parent when one is named, the outbound {@code component_refs} of a documentation or
 * plugin-bundle module, and the SHA-256 of the module's descriptor content. The coordinate lets the build-system
 * resolvers join a declared dependency to a module; the descriptor hash is the surface the drift report certifies (the
 * SHA-256 over the module's descriptor paths and content hashes, not the hash of any one descriptor file).
 * <p>
 * The last two members are the kit facts of the module (PM-SKILL-6): the ecosystems its build systems name and the
 * technologies whose detection rule held, each with its {@link TechnologyEvidence}. The crawl reads a module without
 * them and the detection rules add them, so a module built without them carries none: the builder leaves both
 * {@code null}, the constructor reads that as none, and the two accessors never answer {@code null}.
 *
 * @param moduleId             the module id, as discovery named it
 * @param path                 the repository-relative module directory, {@code "."} for the root
 * @param packaging            the discovered packaging; {@code null} where discovery attributed none
 * @param declaredDependencies the dependency coordinates the module declares
 * @param buildSystems         the build systems discovery attributes to the module; empty means none
 * @param testDirectoryPresent whether the module carries a test directory
 * @param files                the module-relative paths that exist in the module
 * @param coordinates          the module's coordinate per build system, keyed by the build-system value
 * @param parent               the module id of the Maven reactor parent; {@code null} where none is declared
 * @param componentRefs        the outbound component references of a documentation or plugin-bundle module
 * @param descriptorHash       the SHA-256 over the module's descriptor paths and content hashes, lowercase hexadecimal
 * @param ecosystems           the kit ecosystems of the module's build systems; {@code null} is read as none, which
 *                             is the state before the detection rules ran
 * @param technologies         the detected kit technologies with the evidence of each, keyed by the technology label;
 *                             {@code null} is read as none, which is the state before the detection rules ran
 * @since 0.1
 */
@Builder
public record DiscoveredModuleFacts(String moduleId, String path, @Nullable String packaging,
List<String> declaredDependencies, Set<String> buildSystems, boolean testDirectoryPresent,
Set<String> files, Map<String, String> coordinates, @Nullable String parent,
List<String> componentRefs, String descriptorHash, @Nullable Set<String> ecosystems,
@Nullable Map<String, TechnologyEvidence> technologies) {

    /**
     * @throws NullPointerException     if the module id, the path, the dependencies, the build systems, the files, the
     *                                  coordinates, the component references or the descriptor hash are {@code null}
     * @throws IllegalArgumentException if the module id or the path is blank
     */
    public DiscoveredModuleFacts {
        requireText(moduleId, "moduleId");
        requireText(path, "path");
        declaredDependencies = List.copyOf(Objects.requireNonNull(declaredDependencies, "declaredDependencies"));
        buildSystems = Set.copyOf(Objects.requireNonNull(buildSystems, "buildSystems"));
        files = Set.copyOf(Objects.requireNonNull(files, "files"));
        coordinates = Map.copyOf(Objects.requireNonNull(coordinates, "coordinates"));
        componentRefs = List.copyOf(Objects.requireNonNull(componentRefs, "componentRefs"));
        Objects.requireNonNull(descriptorHash, "descriptorHash");
        ecosystems = ecosystems == null ? Set.of() : Set.copyOf(ecosystems);
        technologies = technologies == null ? Map.of() : Map.copyOf(technologies);
    }

    /**
     * @return the kit ecosystems of the module; empty for a module the detection rules have not run on
     */
    public Set<String> ecosystems() {
        var value = ecosystems;
        return value == null ? Set.of() : value;
    }

    /**
     * @return the detected kit technologies with the evidence of each, keyed by the technology label; empty for a
     *         module the detection rules have not run on
     */
    public Map<String, TechnologyEvidence> technologies() {
        var value = technologies;
        return value == null ? Map.of() : value;
    }

    /**
     * @param ecosystems   the kit ecosystems of the module
     * @param technologies the detected kit technologies with their evidence
     * @return these facts with the kit facts replaced
     */
    public DiscoveredModuleFacts withKit(Set<String> ecosystems, Map<String, TechnologyEvidence> technologies) {
        return new DiscoveredModuleFacts(moduleId, path, packaging, declaredDependencies, buildSystems,
                testDirectoryPresent, files, coordinates, parent, componentRefs, descriptorHash, ecosystems,
                technologies);
    }

    /**
     * The facts a rule is evaluated against once the files it asks for were looked up. They are a view for that
     * evaluation: the stored record, its descriptor hash and the drift report keep the files the crawl stored.
     *
     * @param present module-relative paths that exist in the module beside the ones these facts hold
     * @return these facts with the paths added to {@link #files()}
     */
    public DiscoveredModuleFacts withFiles(Set<String> present) {
        var joined = new HashSet<>(files);
        joined.addAll(present);
        return new DiscoveredModuleFacts(moduleId, path, packaging, declaredDependencies, buildSystems,
                testDirectoryPresent, joined, coordinates, parent, componentRefs, descriptorHash, ecosystems,
                technologies);
    }

    /**
     * @param moduleRelativePath a path relative to the module directory
     * @return the repository-relative spelling of that path
     */
    public String repositoryPath(String moduleRelativePath) {
        return ".".equals(path) ? moduleRelativePath : path + "/" + moduleRelativePath;
    }

    /**
     * @param buildSystem the build-system fact of a {@code when} predicate
     * @return whether the module is attributed that build system; {@code none} holds only for a module with no build
     *         system
     */
    public boolean hasBuildSystem(String buildSystem) {
        return "none".equals(buildSystem) ? buildSystems.isEmpty() : buildSystems.contains(buildSystem);
    }

    /**
     * @param buildSystem the build system whose coordinate is read
     * @return the module's coordinate in that build system; empty where the descriptor declares none
     */
    public Optional<String> coordinate(String buildSystem) {
        return Optional.ofNullable(coordinates.get(buildSystem));
    }

    /**
     * @return the module id of the Maven reactor parent; empty where the module declares none
     */
    public Optional<String> parentModule() {
        return Optional.ofNullable(parent);
    }

    /**
     * @param coordinateFragment the value of a {@code dependency_contains} predicate
     * @return whether a declared dependency coordinate contains the fragment
     */
    public boolean declaresDependencyContaining(String coordinateFragment) {
        return declaredDependencies.stream().anyMatch(coordinate -> coordinate.contains(coordinateFragment));
    }

    /**
     * Answers from {@link #files()} alone. The stored record names the descriptors, the source and test directories,
     * the plugin names and the link targets the crawl keeps, so for another file the answer comes from the working
     * tree: the caller that evaluates a rule looks the file up in the module's directory and asks the facts it got from
     * {@link #withFiles(Set)}.
     *
     * @param moduleRelativePath the value of a {@code file_exists} predicate
     * @return whether these facts carry that path
     */
    public boolean fileExists(String moduleRelativePath) {
        return files.contains(moduleRelativePath);
    }

    /**
     * @return the packaging fact; empty where discovery attributed none
     */
    public Optional<String> packagingFact() {
        return Optional.ofNullable(packaging);
    }

    private static void requireText(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException("A module fact is not blank: " + name);
        }
    }
}
