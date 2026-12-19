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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
     * Answers whether the module carries a repository-wide test source in the tracked listing, without path claims: the
     * owning-module lookup is built from the module roots with an empty attribution table.
     *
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
        var owning = owningModuleOf(modules);
        var prefix = modulePathPrefix(module);
        for (var path : trackedPaths) {
            var normalized = PathAttributionMerge.normalizeSpelling(path);
            var owner = owning.owner(normalized);
            if (owner.isEmpty() || !owner.get().equals(module.moduleId())) {
                continue;
            }
            var relative = normalized.startsWith(prefix) ? normalized.substring(prefix.length()) : normalized;
            if (isRepositoryWideTestFile(relative)) {
                return true;
            }
        }
        return false;
    }

    private static OwningModule owningModuleOf(List<DiscoveredModuleFacts> modules) {
        var roots = new LinkedHashMap<String, String>();
        for (var module : modules) {
            roots.put(module.path(), module.moduleId());
        }
        return OwningModule.of(roots,
                new PathAttributionMerge.AttributionTable(List.of(), List.of(), List.of()));
    }

    private static String modulePathPrefix(DiscoveredModuleFacts module) {
        var modulePath = module.path().replace('\\', '/');
        return modulePath.isBlank() || ".".equals(modulePath) ? "" : modulePath + "/";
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
     * Answers the ids of the repository-wide test modules under the suffix convention alone, without path claims: the
     * owning-module lookup is built from the module roots with an empty attribution table.
     *
     * @param modules      the discovered modules
     * @param trackedPaths the tracked repository-relative paths behind the file-inventory seam
     * @return the ids of the repository-wide test modules under the suffix convention alone, sorted
     */
    public static List<String> repositoryWideTestModules(List<DiscoveredModuleFacts> modules,
            Set<String> trackedPaths) {
        return repositoryWideTestModules(modules, trackedPaths, null);
    }

    /**
     * Answers the ids of the repository-wide test modules with the persisted enrichment override, without path claims:
     * the owning-module lookup is built from the module roots with an empty attribution table.
     *
     * @param modules      the discovered modules
     * @param trackedPaths the tracked repository-relative paths behind the file-inventory seam
     * @param projectRoot  the project root whose persisted enrichment overrides the suffix convention, or
     *                     {@code null} to apply the convention alone
     * @return the ids of the repository-wide test modules, sorted
     */
    public static List<String> repositoryWideTestModules(List<DiscoveredModuleFacts> modules,
            Set<String> trackedPaths, @Nullable Path projectRoot) {
        return repositoryWideTestModules(modules, trackedPaths, projectRoot, owningModuleOf(modules));
    }

    /**
     * Answers the ids of the repository-wide test modules with the persisted enrichment override and the caller's
     * owning-module lookup, so a surviving path claim can move a whole-tree test to the claimed module.
     *
     * @param modules      the discovered modules
     * @param trackedPaths the tracked repository-relative paths behind the file-inventory seam
     * @param projectRoot  the project root whose persisted enrichment overrides the suffix convention, or
     *                     {@code null} to apply the convention alone
     * @param owningModule the owning-module lookup over the module roots and the surviving path claims
     * @return the ids of the repository-wide test modules, sorted
     * @throws NullPointerException if the modules, the tracked paths or the owning module is {@code null}
     */
    public static List<String> repositoryWideTestModules(List<DiscoveredModuleFacts> modules,
            Set<String> trackedPaths, @Nullable Path projectRoot, OwningModule owningModule) {
        Objects.requireNonNull(modules);
        Objects.requireNonNull(trackedPaths);
        Objects.requireNonNull(owningModule);
        var pathsByOwner = pathsByOwner(trackedPaths, owningModule);
        var ids = new TreeSet<String>();
        for (var module : modules) {
            if (selectsRepositoryWideTest(module, projectRoot, pathsByOwner)) {
                ids.add(module.moduleId());
            }
        }
        return List.copyOf(ids);
    }

    private static Map<String, List<String>> pathsByOwner(Set<String> trackedPaths, OwningModule owningModule) {
        var pathsByOwner = new HashMap<String, List<String>>();
        for (var tracked : trackedPaths) {
            var normalized = PathAttributionMerge.normalizeSpelling(tracked);
            owningModule.owner(normalized).ifPresent(owner ->
                    pathsByOwner.computeIfAbsent(owner, ignored -> new ArrayList<>()).add(normalized));
        }
        return pathsByOwner;
    }

    private static boolean selectsRepositoryWideTest(DiscoveredModuleFacts module, @Nullable Path projectRoot,
            Map<String, List<String>> pathsByOwner) {
        if (projectRoot != null) {
            var override = EnrichmentFile.repositoryWideTestModuleOverride(projectRoot, module.moduleId(),
                    module.path());
            if (override.isPresent()) {
                return Boolean.TRUE.equals(override.get());
            }
        }
        var prefix = modulePathPrefix(module);
        for (var path : pathsByOwner.getOrDefault(module.moduleId(), List.of())) {
            var relative = path.startsWith(prefix) ? path.substring(prefix.length()) : path;
            if (isRepositoryWideTestFile(relative)) {
                return true;
            }
        }
        return false;
    }
}
