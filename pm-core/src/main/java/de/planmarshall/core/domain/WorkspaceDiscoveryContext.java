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

import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import lombok.Builder;

/**
 * What an Axis-C resolver reads of a workspace (Domain Extensions § Sealed Java Interfaces for Axes A–D; § Edge
 * Derivation Merge, rule 5).
 * <p>
 * The context is the repository root, the discovered facts of its modules, the parsed output of each module's discovery
 * jobs and the recorded outputs of the enrolled {@code edge_resolver} project-script jobs. It carries the facts of
 * {@link DiscoveredModuleFacts} and never the discovery snapshot of {@code core.discovery}: that package imports this
 * one, and the reverse import would make a cycle. A resolver reads the root when it has to reach the files the facts
 * only name, and the facts for the module identity, the declared dependencies and the discovery job output.
 * <p>
 * {@code jobFacts} maps a module id to that module's discovery job facts, keyed by the recorded key
 * {@code <build system>.<template>} (for example {@code maven.modules}); {@link #discoveryOutput(String, String)}
 * reads that one qualified key, so a Maven output is never read as Gradle's. A builder that omits {@code jobFacts} or
 * {@code edgeResolverJobs} answers empty collections, never a {@code NullPointerException}. {@code edgeResolverJobs}
 * carries one recorded output per enrolled {@code edge_resolver} script, in the order the caller recorded them.
 *
 * @param repositoryRoot   the absolute root of the workspace the resolvers read
 * @param modules          the discovered facts of the workspace's modules, in discovery order
 * @param jobFacts         per-module discovery job facts: module id to (job-fact key to parsed output)
 * @param edgeResolverJobs the recorded outputs of the enrolled {@code edge_resolver} project scripts
 * @since 0.1
 */
@Builder
public record WorkspaceDiscoveryContext(Path repositoryRoot, List<DiscoveredModuleFacts> modules,
Map<String, Map<String, DiscoveryJobOutput>> jobFacts, List<EdgeResolverJobOutput> edgeResolverJobs) {

    /**
     * A context without discovery job facts and without recorded edge-resolver outputs.
     *
     * @param repositoryRoot the absolute root of the workspace the resolvers read
     * @param modules        the discovered facts of the workspace's modules
     * @throws NullPointerException if the root or the modules are {@code null}
     */
    public WorkspaceDiscoveryContext(Path repositoryRoot, List<DiscoveredModuleFacts> modules) {
        this(repositoryRoot, modules, Map.of(), List.of());
    }

    /**
     * @throws NullPointerException if the root, the modules, the job facts, a job-fact key, an output or the
     *                              edge-resolver outputs are {@code null}
     */
    public WorkspaceDiscoveryContext {
        Objects.requireNonNull(repositoryRoot, "repositoryRoot");
        modules = List.copyOf(Objects.requireNonNull(modules, "modules"));
        var confirmed = new TreeMap<String, Map<String, DiscoveryJobOutput>>();
        var declaredFacts = jobFacts == null ? Map.<String, Map<String, DiscoveryJobOutput>>of() : jobFacts;
        declaredFacts.forEach((moduleId, facts) -> {
            var perModule = new TreeMap<String, DiscoveryJobOutput>();
            Objects.requireNonNull(facts, "jobFacts of " + moduleId).forEach((key, output) -> perModule
                    .put(Objects.requireNonNull(key, "job-fact key"),
                            Objects.requireNonNull(output, "job-fact output")));
            confirmed.put(Objects.requireNonNull(moduleId, "moduleId"), Collections.unmodifiableMap(perModule));
        });
        jobFacts = Collections.unmodifiableMap(confirmed);
        edgeResolverJobs = edgeResolverJobs == null ? List.of() : List.copyOf(edgeResolverJobs);
    }

    /**
     * Reads one module's parsed discovery job output.
     *
     * @param moduleId    the module whose job facts are read
     * @param buildSystem the build system whose discovery job output is read
     * @return the parsed output, or empty where the module carries no entry for that build system
     */
    public Optional<DiscoveryJobOutput> discoveryOutput(String moduleId, String buildSystem) {
        var perModule = jobFacts.get(moduleId);
        if (perModule == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(perModule.get(buildSystem + ".modules"));
    }
}
