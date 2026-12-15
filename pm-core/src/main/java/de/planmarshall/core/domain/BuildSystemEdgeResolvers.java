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
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import lombok.experimental.UtilityClass;

/**
 * The two joins shared by the four build-system resolvers: the discovery-job join of {@code maven} and {@code gradle},
 * and the declared-name join of {@code npm} and {@code pyproject}.
 */
@UtilityClass
final class BuildSystemEdgeResolvers {

    private static final String SETTINGS_GRADLE = "settings.gradle";
    private static final String SETTINGS_GRADLE_KTS = "settings.gradle.kts";

    /**
     * Derives edges from the modules' parsed discovery job outputs.
     *
     * @param context       the workspace context
     * @param resolverId    the resolver id
     * @param buildSystem   the build system whose modules and job facts are read
     * @param coordinateOf  the module's own identity key in that build system
     * @param dependencyKey the identity key a module dependency names, or empty when unreadable
     * @return the resolver result
     */
    static ResolverExecutionResult deriveFromJobOutput(WorkspaceDiscoveryContext context, String resolverId,
            String buildSystem, Function<DiscoveredModuleFacts, Optional<String>> coordinateOf,
            BiFunction<DiscoveredModuleFacts, String, Optional<String>> dependencyKey) {
        var modules = context.modules().stream().filter(module -> module.hasBuildSystem(buildSystem)).toList();
        if (modules.isEmpty()) {
            return ResolverSupport.notRun(resolverId, NonRunReason.ABSENT,
                    DiagnosticText.sanitize("no module is attributed the " + buildSystem + " build system"));
        }
        var outputs = new TreeMap<String, DiscoveryJobOutput>();
        var modulesById = new TreeMap<String, DiscoveredModuleFacts>();
        for (var module : modules) {
            var output = context.discoveryOutput(module.moduleId(), buildSystem);
            if (output.isEmpty()) {
                return ResolverSupport.notRun(resolverId, NonRunReason.ABSENT,
                        DiagnosticText.sanitize("no " + buildSystem + " discovery output for module "
                                + module.moduleId()));
            }
            var reason = ResolverSupport.nonRunReason(output.get().outcome()).orElse(null);
            if (reason != null) {
                return ResolverSupport.notRun(resolverId, reason, DiagnosticText.sanitize("the " + buildSystem
                        + " discovery job of " + module.moduleId() + " ended "
                        + output.get().outcome().wireName()));
            }
            if (!output.get().reported()) {
                return ResolverSupport.notRun(resolverId, NonRunReason.ABSENT,
                        DiagnosticText.sanitize("no " + buildSystem + " discovery output for module "
                                + module.moduleId()));
            }
            outputs.put(module.moduleId(), output.get());
            modulesById.put(module.moduleId(), module);
        }
        var claimants = new TreeMap<String, TreeSet<String>>();
        for (var module : modules) {
            coordinateOf.apply(module).filter(coordinate -> !coordinate.isBlank())
                    .ifPresent(coordinate -> claimants.computeIfAbsent(coordinate, ignored -> new TreeSet<>())
                            .add(module.moduleId()));
        }
        var owners = ResolverSupport.owners(claimants, "coordinate");
        var edges = new TreeMap<String, TreeSet<String>>();
        outputs.forEach((moduleId, output) -> {
            var source = modulesById.get(moduleId);
            for (var dependency : output.moduleDependencies()) {
                dependencyKey.apply(source, dependency).filter(key -> !key.isBlank())
                        .flatMap(owners::owner).filter(target -> !target.equals(moduleId))
                        .ifPresent(target -> edges.computeIfAbsent(moduleId, ignored -> new TreeSet<>()).add(target));
            }
        });
        return ResolverSupport.ran(resolverId, ResolverSupport.rawEdges(edges), owners.notes());
    }

    /**
     * Derives edges by joining the declared dependency names of the modules' descriptors against the modules' published
     * names.
     *
     * @param context          the workspace context
     * @param resolverId       the resolver id
     * @param buildSystem      the build system whose modules are in scope
     * @param normalize        the ecosystem's name normalizer
     * @param dependencyNameOf the dependency name stated by a declared dependency string, or empty
     * @return the resolver result
     */
    static ResolverExecutionResult deriveFromDeclaredNames(WorkspaceDiscoveryContext context, String resolverId,
            String buildSystem, UnaryOperator<String> normalize, Function<String, Optional<String>> dependencyNameOf) {
        var modules = context.modules().stream().filter(module -> module.hasBuildSystem(buildSystem)).toList();
        if (modules.isEmpty()) {
            return ResolverSupport.notRun(resolverId, NonRunReason.ABSENT,
                    DiagnosticText.sanitize("no module is attributed the " + buildSystem + " build system"));
        }
        var claimants = new TreeMap<String, TreeSet<String>>();
        for (var module : modules) {
            module.coordinate(buildSystem).map(normalize).filter(name -> !name.isBlank())
                    .ifPresent(key -> claimants.computeIfAbsent(key, ignored -> new TreeSet<>())
                            .add(module.moduleId()));
        }
        var owners = ResolverSupport.owners(claimants, "name");
        var edges = new TreeMap<String, TreeSet<String>>();
        for (var module : modules) {
            for (var dependency : module.declaredDependencies()) {
                dependencyNameOf.apply(dependency).filter(name -> !name.isBlank()).map(normalize)
                        .flatMap(owners::owner).filter(target -> !target.equals(module.moduleId()))
                        .ifPresent(target -> edges.computeIfAbsent(module.moduleId(), ignored -> new TreeSet<>())
                                .add(target));
            }
        }
        return ResolverSupport.ran(resolverId, ResolverSupport.rawEdges(edges), owners.notes());
    }

    /**
     * @param module      the Gradle module
     * @param modules     the discovered modules
     * @param buildSystem the Gradle build-system name
     * @return the module's build-scoped project key
     */
    static Optional<String> gradleCoordinateKey(DiscoveredModuleFacts module, List<DiscoveredModuleFacts> modules,
            String buildSystem) {
        var buildRoot = gradleBuildRoot(module, modules, buildSystem);
        var coordinate = normalizePath(module.coordinate(buildSystem).orElse(module.path()));
        var relative = relativeToBuildRoot(coordinate, buildRoot);
        return Optional.of(gradleScopedKey(buildRoot, gradleProjectPath(relative)));
    }

    /**
     * @param source      the module whose discovery output states the dependency
     * @param dependency  a Gradle project reference from the job output
     * @param modules     the discovered modules
     * @param buildSystem the Gradle build-system name
     * @return the build-scoped project key, or empty when the dependency is blank
     */
    static Optional<String> gradleDependencyKey(DiscoveredModuleFacts source, String dependency,
            List<DiscoveredModuleFacts> modules, String buildSystem) {
        var trimmed = dependency.strip();
        if (trimmed.isEmpty()) {
            return Optional.empty();
        }
        var path = trimmed.startsWith(":") ? trimmed : ":" + trimmed.replace('/', ':');
        return Optional.of(gradleScopedKey(gradleBuildRoot(source, modules, buildSystem), path));
    }

    /**
     * @param dependency a Maven dependency coordinate as the job output states it
     * @return its {@code groupId:artifactId} key, or empty when it carries fewer than two parts
     */
    static Optional<String> mavenDependencyKey(String dependency) {
        var parts = dependency.split(":", -1);
        if (parts.length < 2 || parts[0].isBlank() || parts[1].isBlank()) {
            return Optional.empty();
        }
        return Optional.of(parts[0] + ":" + parts[1]);
    }

    /**
     * @param coordinate the repository-relative Gradle module coordinate from discovery
     * @return its Gradle project path, {@code :} for the root project and {@code :app} for {@code app}
     */
    static String gradleProjectPath(String coordinate) {
        var path = coordinate;
        while (path.startsWith("./")) {
            path = path.substring(2);
        }
        if (path.isEmpty() || ".".equals(path)) {
            return ":";
        }
        return path.startsWith(":") ? path : ":" + path.replace('/', ':');
    }

    private static String gradleBuildRoot(DiscoveredModuleFacts module, List<DiscoveredModuleFacts> modules,
            String buildSystem) {
        var modulePath = normalizePath(module.path());
        var selected = ".";
        var selectedLength = -1;
        for (var candidate : modules) {
            if (isBuildRootCandidate(candidate, modulePath, buildSystem)) {
                var candidatePath = normalizePath(candidate.path());
                var length = ".".equals(candidatePath) ? 0 : candidatePath.length();
                if (length > selectedLength) {
                    selected = candidatePath;
                    selectedLength = length;
                }
            }
        }
        return selected;
    }

    private static boolean isBuildRootCandidate(DiscoveredModuleFacts candidate, String modulePath,
            String buildSystem) {
        if (!candidate.hasBuildSystem(buildSystem) || !hasSettingsDescriptor(candidate.files())) {
            return false;
        }
        var candidatePath = normalizePath(candidate.path());
        return ".".equals(candidatePath) || modulePath.equals(candidatePath)
                || modulePath.startsWith(candidatePath + "/");
    }

    private static boolean hasSettingsDescriptor(Set<String> files) {
        return files.contains(SETTINGS_GRADLE) || files.contains(SETTINGS_GRADLE_KTS);
    }

    private static String normalizePath(String path) {
        var normalized = path.replace('\\', '/');
        while (normalized.startsWith("./")) {
            normalized = normalized.substring(2);
        }
        return normalized.isEmpty() ? "." : normalized;
    }

    private static String relativeToBuildRoot(String path, String buildRoot) {
        if (".".equals(buildRoot)) {
            return path;
        }
        if (path.equals(buildRoot)) {
            return ".";
        }
        return path.startsWith(buildRoot + "/") ? path.substring(buildRoot.length() + 1) : path;
    }

    private static String gradleScopedKey(String buildRoot, String projectPath) {
        return ".".equals(buildRoot) ? projectPath : buildRoot + "|" + projectPath;
    }

    /**
     * @param dependency an npm declared dependency as {@code name@range} or a bare name
     * @return the package name the dependency states, or empty
     */
    static Optional<String> npmDependencyName(String dependency) {
        var trimmed = dependency.strip();
        if (trimmed.isEmpty()) {
            return Optional.empty();
        }
        var separator = trimmed.startsWith("@") ? trimmed.indexOf('@', 1) : trimmed.indexOf('@');
        var name = separator > 0 ? trimmed.substring(0, separator) : trimmed;
        return name.isBlank() ? Optional.empty() : Optional.of(name);
    }

    /**
     * @param dependency a PEP 508 declared dependency
     * @return the distribution name it starts with, or empty
     */
    static Optional<String> pyprojectDependencyName(String dependency) {
        var trimmed = dependency.strip();
        var end = 0;
        while (end < trimmed.length()) {
            var character = trimmed.charAt(end);
            if (Character.isLetterOrDigit(character) || character == '.' || character == '_' || character == '-') {
                end++;
            } else {
                break;
            }
        }
        return end == 0 ? Optional.empty() : Optional.of(trimmed.substring(0, end));
    }
}
