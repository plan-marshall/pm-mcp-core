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

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.architecture.EnrichmentFile;
import de.planmarshall.core.architecture.PathAttributionMerge;
import de.planmarshall.core.domain.DiscoveredModuleFacts;

/**
 * The impact closure of a set of modules (Domain Extensions § Architecture Query Resources,
 * {@code impact?modules={csv}}): the given modules, their transitive reverse dependents, every repository-wide test
 * module and the {@code derive-verification} set those modules resolve.
 * <p>
 * A repository-wide test module is, by the suffix convention, a module that carries at least one test source whose
 * class name states a whole-tree check: a file under a test source root whose simple name ends with
 * {@code ArchTest.java}, {@code ArchitectureTest.java}, {@code NamingTest.java}, {@code WholeTreeTest.java} or
 * {@code RepositoryTest.java}. A module's persisted enrichment may declare the boolean
 * {@code repository_wide_test_module} to override the convention in either direction: {@code true} selects the module
 * without such a test and {@code false} excludes a module that carries one; an absent member keeps the convention.
 * Such a module verifies the whole tree, so the closure includes it whether or not it depends on the given modules.
 *
 * @param modules                   the given modules, sorted
 * @param reverseDependents         the transitive reverse dependents, sorted
 * @param repositoryWideTestModules the repository-wide test modules, sorted
 * @param closure                   the sorted union of the three
 * @param verification              the derived verification plan over the closure's paths
 * @since 0.1
 */
@Builder
public record ImpactClosure(List<String> modules, List<String> reverseDependents,
List<String> repositoryWideTestModules, List<String> closure, VerificationPlan verification) {

    /** The default suffix convention of a repository-wide test source, in class-name ending order. */
    public static final List<String> WHOLE_TREE_TEST_SUFFIXES = List.of("ArchTest.java", "ArchitectureTest.java",
            "NamingTest.java", "WholeTreeTest.java", "RepositoryTest.java");

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public ImpactClosure {
        modules = List.copyOf(Objects.requireNonNull(modules, "modules"));
        reverseDependents = List.copyOf(Objects.requireNonNull(reverseDependents, "reverseDependents"));
        repositoryWideTestModules = List.copyOf(
                Objects.requireNonNull(repositoryWideTestModules, "repositoryWideTestModules"));
        closure = List.copyOf(Objects.requireNonNull(closure, "closure"));
        Objects.requireNonNull(verification, "verification");
    }

    /**
     * @param module       the discovered module facts
     * @param modules      all discovered modules, so a file below a nested module is attributed to the nested module
     * @param trackedPaths the tracked repository-relative paths behind the file-inventory seam
     * @return whether the module carries a repository-wide test source in the tracked listing
     */
    public static boolean isRepositoryWideTestModule(DiscoveredModuleFacts module, List<DiscoveredModuleFacts> modules,
            Set<String> trackedPaths) {
        Objects.requireNonNull(module, "module");
        Objects.requireNonNull(modules, "modules");
        Objects.requireNonNull(trackedPaths, "trackedPaths");
        for (var path : trackedPaths) {
            var normalized = path.replace('\\', '/');
            var owner = owningModule(modules, normalized);
            if (owner.isEmpty() || !owner.get().moduleId().equals(module.moduleId())) {
                continue;
            }
            var relative = relativeTo(module, normalized);
            if (isRepositoryWideTestFile(relative)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Finds the module that owns a repository-relative path: the module with the longest path prefix, the root module
     * ({@code .} or blank) carrying the empty prefix.
     *
     * @param modules the discovered modules
     * @param path    the repository-relative path or module path
     * @return the owning module; empty when no module bounds the path
     */
    static Optional<DiscoveredModuleFacts> owningModule(List<DiscoveredModuleFacts> modules, String path) {
        var normalized = path.replace('\\', '/');
        DiscoveredModuleFacts best = null;
        var bestLength = -1;
        for (var module : modules) {
            var prefix = modulePathPrefix(module);
            if (!prefix.isEmpty() && !normalized.startsWith(prefix)) {
                continue;
            }
            if (prefix.length() > bestLength) {
                best = module;
                bestLength = prefix.length();
            }
        }
        return Optional.ofNullable(best);
    }

    private static String modulePathPrefix(DiscoveredModuleFacts module) {
        var modulePath = module.path().replace('\\', '/');
        return modulePath.isBlank() || ".".equals(modulePath) ? "" : modulePath + "/";
    }

    private static String relativeTo(DiscoveredModuleFacts module, String normalized) {
        var prefix = modulePathPrefix(module);
        return prefix.isEmpty() ? normalized : normalized.substring(prefix.length());
    }

    /**
     * @param moduleRelativePath a module-relative file path
     * @return whether the path is a repository-wide test source
     */
    public static boolean isRepositoryWideTestFile(String moduleRelativePath) {
        Objects.requireNonNull(moduleRelativePath, "moduleRelativePath");
        if (!moduleRelativePath.contains("src/test/") && !moduleRelativePath.startsWith("test/")) {
            return false;
        }
        return WHOLE_TREE_TEST_SUFFIXES.stream().anyMatch(moduleRelativePath::endsWith);
    }

    /**
     * @param modules      the discovered modules
     * @param trackedPaths the tracked repository-relative paths behind the file-inventory seam
     * @return the ids of the repository-wide test modules under the suffix convention alone, sorted
     */
    public static List<String> repositoryWideTestModules(List<DiscoveredModuleFacts> modules,
            Set<String> trackedPaths) {
        return repositoryWideTestModules(modules, trackedPaths, null);
    }

    /**
     * @param modules      the discovered modules
     * @param trackedPaths the tracked repository-relative paths behind the file-inventory seam
     * @param projectRoot  the project root whose persisted enrichment overrides the suffix convention, or
     *                     {@code null} to apply the convention alone
     * @return the ids of the repository-wide test modules, sorted
     */
    public static List<String> repositoryWideTestModules(List<DiscoveredModuleFacts> modules,
            Set<String> trackedPaths, @Nullable Path projectRoot) {
        Objects.requireNonNull(modules);
        Objects.requireNonNull(trackedPaths);
        var prefixes = new HashMap<String, DiscoveredModuleFacts>();
        for (var module : modules) {
            prefixes.put(modulePathPrefix(module), module);
        }
        var pathsByPrefix = new HashMap<String, List<String>>();
        for (var tracked : trackedPaths) {
            var normalized = PathAttributionMerge.normalizeSpelling(tracked);
            var prefix = owningPrefix(prefixes, normalized);
            if (prefix != null) {
                pathsByPrefix.computeIfAbsent(prefix, ignored -> new ArrayList<>()).add(normalized);
            }
        }
        var ids = new TreeSet<String>();
        for (var module : modules) {
            var override = projectRoot == null ? Optional.<Boolean>empty()
                    : EnrichmentFile.repositoryWideTestModuleOverride(projectRoot, module.moduleId(), module.path());
            if (override.isPresent()) {
                if (override.get()) {
                    ids.add(module.moduleId());
                }
                continue;
            }
            var prefix = modulePathPrefix(module);
            for (var path : pathsByPrefix.getOrDefault(prefix, List.of())) {
                var relative = prefix.isEmpty() ? path : path.substring(prefix.length());
                if (isRepositoryWideTestFile(relative)) {
                    ids.add(module.moduleId());
                    break;
                }
            }
        }
        return List.copyOf(ids);
    }

    private static @Nullable String owningPrefix(Map<String, DiscoveredModuleFacts> prefixes, String normalized) {
        var slash = normalized.lastIndexOf('/');
        while (slash > 0) {
            var candidate = normalized.substring(0, slash + 1);
            if (prefixes.containsKey(candidate)) {
                return candidate;
            }
            slash = normalized.lastIndexOf('/', slash - 1);
        }
        return prefixes.containsKey("") ? "" : null;
    }
}
