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

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import lombok.Builder;

import de.planmarshall.core.domain.DiscoveredModuleFacts;

/**
 * The impact closure of a set of modules (Domain Extensions § Architecture Query Resources,
 * {@code impact?modules={csv}}): the given modules, their transitive reverse dependents, every repository-wide test
 * module and the {@code derive-verification} set those modules resolve.
 * <p>
 * A repository-wide test module is a module that carries at least one test source whose class name states a whole-tree
 * check: a file under a test source root whose simple name ends with {@code ArchTest.java},
 * {@code ArchitectureTest.java}, {@code NamingTest.java}, {@code WholeTreeTest.java} or {@code RepositoryTest.java}.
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

    private static final List<String> WHOLE_TREE_TEST_SUFFIXES = List.of("ArchTest.java", "ArchitectureTest.java",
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
     * @param module the discovered module facts
     * @return whether the module carries a repository-wide test source
     */
    public static boolean isRepositoryWideTestModule(DiscoveredModuleFacts module) {
        Objects.requireNonNull(module, "module");
        return module.files().stream().anyMatch(ImpactClosure::isRepositoryWideTestFile);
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
     * @param modules the discovered modules
     * @return the ids of the repository-wide test modules, sorted
     */
    public static List<String> repositoryWideTestModules(List<DiscoveredModuleFacts> modules) {
        return repositoryWideTestModules(modules, Set.of());
    }

    /**
     * @param modules      the discovered modules
     * @param trackedPaths the tracked repository-relative paths behind the file-inventory seam
     * @return the ids of the repository-wide test modules whose discovered facts or tracked paths carry a matching test
     *         source, sorted
     */
    public static List<String> repositoryWideTestModules(List<DiscoveredModuleFacts> modules,
            Set<String> trackedPaths) {
        Objects.requireNonNull(modules);
        Objects.requireNonNull(trackedPaths);
        var ids = new TreeSet<String>();
        for (var module : modules) {
            if (isRepositoryWideTestModule(module) || trackedTestUnder(module, trackedPaths)) {
                ids.add(module.moduleId());
            }
        }
        return List.copyOf(ids);
    }

    private static boolean trackedTestUnder(DiscoveredModuleFacts module, Set<String> trackedPaths) {
        var modulePath = module.path().replace('\\', '/');
        var prefix = modulePath.isBlank() || ".".equals(modulePath) ? "" : modulePath + "/";
        for (var path : trackedPaths) {
            var normalized = path.replace('\\', '/');
            if (!prefix.isEmpty() && !normalized.startsWith(prefix)) {
                continue;
            }
            var relative = prefix.isEmpty() ? normalized : normalized.substring(prefix.length());
            if (isRepositoryWideTestFile(relative)) {
                return true;
            }
        }
        return false;
    }
}
