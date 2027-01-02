/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import lombok.experimental.UtilityClass;

/**
 * The pure function that names the jobs of a gate: one per build system (Job Runtime § Gate Honesty Verification,
 * item 2). A required module carries its build system; a footprint with no required module is a whole tree, which asks
 * for one whole-tree job of every build system the caller names.
 * <p>
 * The gate ({@link FreshnessGate}) and its caller read this one function, so the jobs the gate expects and the jobs
 * the caller starts cannot drift apart.
 *
 * @since 0.1
 */
@UtilityClass
public class GateJobs {

    /**
     * One required module and the build system that owns it.
     *
     * @param module      the repository-relative module path
     * @param buildSystem the id of the module's build system
     * @since 0.1
     */
    public record RequiredModule(String module, String buildSystem) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the module or the build system is blank
         */
        public RequiredModule {
            Objects.requireNonNull(module, "module");
            Objects.requireNonNull(buildSystem, "buildSystem");
            if (module.isBlank()) {
                throw new IllegalArgumentException("a required module must not be blank");
            }
            if (buildSystem.isBlank()) {
                throw new IllegalArgumentException("a required build system must not be blank");
            }
        }
    }

    /**
     * One job of a gate: a build system and the required modules of that build system; an empty module set is the
     * whole tree of that build system.
     *
     * @param buildSystem the build system the job runs
     * @param modules     the required modules of that build system, empty for its whole tree
     * @since 0.1
     */
    public record Job(String buildSystem, Set<String> modules) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the build system is blank
         */
        public Job {
            Objects.requireNonNull(buildSystem, "buildSystem");
            modules = Set.copyOf(Objects.requireNonNull(modules, "modules"));
            if (buildSystem.isBlank()) {
                throw new IllegalArgumentException("a job's build system must not be blank");
            }
        }
    }

    /**
     * Answers the jobs of a gate from the required modules and the build systems: one per build system. A required
     * module set that is empty is a whole tree and asks for one whole-tree job of every build system the caller names;
     * an input that names no build system there answers no job.
     *
     * @param requiredModules the required modules with their build systems
     * @param buildSystems    the project's build systems
     * @return the jobs, sorted by build system
     * @throws NullPointerException if an argument or a required module is {@code null}
     */
    public static List<Job> jobs(Collection<RequiredModule> requiredModules, Set<String> buildSystems) {
        Objects.requireNonNull(requiredModules, "requiredModules");
        Objects.requireNonNull(buildSystems, "buildSystems");
        if (requiredModules.isEmpty()) {
            return buildSystems.stream().sorted()
                    .map(buildSystem -> new Job(buildSystem, Set.of()))
                    .toList();
        }
        var bySystem = new TreeMap<String, TreeSet<String>>();
        for (var required : requiredModules) {
            Objects.requireNonNull(required, "requiredModule");
            bySystem.computeIfAbsent(required.buildSystem(), _ -> new TreeSet<>()).add(required.module());
        }
        return bySystem.entrySet().stream()
                .map(entry -> new Job(entry.getKey(), Set.copyOf(entry.getValue())))
                .toList();
    }
}
