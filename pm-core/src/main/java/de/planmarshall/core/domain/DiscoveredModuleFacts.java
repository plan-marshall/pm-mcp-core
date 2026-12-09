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

import java.util.List;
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
 *
 * @param moduleId             the module id, as discovery named it
 * @param path                 the repository-relative module directory, {@code "."} for the root
 * @param packaging            the discovered packaging; {@code null} where discovery attributed none
 * @param declaredDependencies the dependency coordinates the module declares
 * @param buildSystems         the build systems discovery attributes to the module; empty means none
 * @param testDirectoryPresent whether the module carries a test directory
 * @param files                the module-relative paths that exist in the module
 * @since 0.1
 */
@Builder
public record DiscoveredModuleFacts(String moduleId, String path, @Nullable String packaging,
        List<String> declaredDependencies, Set<String> buildSystems, boolean testDirectoryPresent,
        Set<String> files) {

    /**
     * @throws NullPointerException     if the module id, the path, the dependencies, the build systems or the files are
     *                                  {@code null}
     * @throws IllegalArgumentException if the module id or the path is blank
     */
    public DiscoveredModuleFacts {
        moduleId = requireText(moduleId, "moduleId");
        path = requireText(path, "path");
        declaredDependencies = List.copyOf(Objects.requireNonNull(declaredDependencies, "declaredDependencies"));
        buildSystems = Set.copyOf(Objects.requireNonNull(buildSystems, "buildSystems"));
        files = Set.copyOf(Objects.requireNonNull(files, "files"));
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
     * @param coordinateFragment the value of a {@code dependency_contains} predicate
     * @return whether a declared dependency coordinate contains the fragment
     */
    public boolean declaresDependencyContaining(String coordinateFragment) {
        return declaredDependencies.stream().anyMatch(coordinate -> coordinate.contains(coordinateFragment));
    }

    /**
     * @param moduleRelativePath the value of a {@code file_exists} predicate
     * @return whether the module carries that path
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

    private static String requireText(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException("A module fact is not blank: " + name);
        }
        return value;
    }
}
