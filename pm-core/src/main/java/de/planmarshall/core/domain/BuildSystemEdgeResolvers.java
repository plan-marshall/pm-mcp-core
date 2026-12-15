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

import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The two joins shared by the four build-system resolvers: the discovery-job join of {@code maven} and {@code gradle},
 * and the declared-name join of {@code npm} and {@code pyproject}.
 */
@UtilityClass
final class BuildSystemEdgeResolvers {

    /**
     * Derives edges from the modules' parsed discovery job outputs.
     *
     * @param context        the workspace context
     * @param resolverId     the resolver id
     * @param buildSystem    the build system whose modules and job facts are read
     * @param coordinateOf   the module's own identity key in that build system
     * @param dependencyKey  the identity key a module dependency names, or {@code null} when unreadable
     * @return the resolver result
     */
    static ResolverExecutionResult deriveFromJobOutput(WorkspaceDiscoveryContext context, String resolverId,
            String buildSystem, Function<DiscoveredModuleFacts, String> coordinateOf,
            UnaryOperator<String> dependencyKey) {
        var modules = context.modules().stream().filter(module -> module.hasBuildSystem(buildSystem)).toList();
        if (modules.isEmpty()) {
            return ResolverSupport.notRun(resolverId, NonRunReason.ABSENT,
                    "no module is attributed the " + buildSystem + " build system");
        }
        var outputs = new TreeMap<String, DiscoveryJobOutput>();
        for (var module : modules) {
            var output = context.discoveryOutput(module.moduleId(), buildSystem);
            if (output.isEmpty()) {
                return ResolverSupport.notRun(resolverId, NonRunReason.ABSENT,
                        "no " + buildSystem + " discovery output for module " + module.moduleId());
            }
            var reason = ResolverSupport.nonRunReason(output.get().outcome()).orElse(null);
            if (reason != null) {
                return ResolverSupport.notRun(resolverId, reason, "the " + buildSystem + " discovery job of "
                        + module.moduleId() + " ended " + output.get().outcome().wireName());
            }
            outputs.put(module.moduleId(), output.get());
        }
        var claimants = new TreeMap<String, TreeSet<String>>();
        for (var module : modules) {
            var coordinate = coordinateOf.apply(module);
            if (coordinate != null && !coordinate.isBlank()) {
                claimants.computeIfAbsent(coordinate, ignored -> new TreeSet<>()).add(module.moduleId());
            }
        }
        var owners = ResolverSupport.owners(claimants, "coordinate");
        var edges = new TreeMap<String, TreeSet<String>>();
        outputs.forEach((moduleId, output) -> {
            for (var dependency : output.moduleDependencies()) {
                var key = dependencyKey.apply(dependency);
                if (key == null) {
                    continue;
                }
                owners.owner(key).filter(target -> !target.equals(moduleId))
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
     * @param dependencyNameOf the dependency name stated by a declared dependency string, or {@code null}
     * @return the resolver result
     */
    static ResolverExecutionResult deriveFromDeclaredNames(WorkspaceDiscoveryContext context, String resolverId,
            String buildSystem, UnaryOperator<String> normalize, UnaryOperator<String> dependencyNameOf) {
        var modules = context.modules().stream().filter(module -> module.hasBuildSystem(buildSystem)).toList();
        if (modules.isEmpty()) {
            return ResolverSupport.notRun(resolverId, NonRunReason.ABSENT,
                    "no module is attributed the " + buildSystem + " build system");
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
                var name = dependencyNameOf.apply(dependency);
                if (name == null || name.isBlank()) {
                    continue;
                }
                var key = normalize.apply(name);
                owners.owner(key).filter(target -> !target.equals(module.moduleId()))
                        .ifPresent(target -> edges.computeIfAbsent(module.moduleId(), ignored -> new TreeSet<>())
                                .add(target));
            }
        }
        return ResolverSupport.ran(resolverId, ResolverSupport.rawEdges(edges), owners.notes());
    }

    /**
     * @param dependency a Maven dependency coordinate as the job output states it
     * @return its {@code groupId:artifactId} key, or {@code null} when it carries fewer than two parts
     */
    static @Nullable String mavenDependencyKey(String dependency) {
        var parts = dependency.split(":", -1);
        if (parts.length < 2 || parts[0].isBlank() || parts[1].isBlank()) {
            return null;
        }
        return parts[0] + ":" + parts[1];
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

    /**
     * @param dependency a Gradle project reference from the job output
     * @return its normalized project path, or {@code null} when blank
     */
    static @Nullable String gradleDependencyKey(String dependency) {
        var trimmed = dependency.strip();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.startsWith(":") ? trimmed : ":" + trimmed.replace('/', ':');
    }

    /**
     * @param dependency an npm declared dependency as {@code name@range} or a bare name
     * @return the package name the dependency states, or {@code null}
     */
    static @Nullable String npmDependencyName(String dependency) {
        var trimmed = dependency.strip();
        if (trimmed.isEmpty()) {
            return null;
        }
        var separator = trimmed.startsWith("@") ? trimmed.indexOf('@', 1) : trimmed.indexOf('@');
        var name = separator > 0 ? trimmed.substring(0, separator) : trimmed;
        return name.isBlank() ? null : name;
    }

    /**
     * @param dependency a PEP 508 declared dependency
     * @return the distribution name it starts with, or {@code null}
     */
    static @Nullable String pyprojectDependencyName(String dependency) {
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
        return end == 0 ? null : trimmed.substring(0, end);
    }
}
