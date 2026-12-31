/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.buildsystem;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.domain.BuildClass;
import de.planmarshall.core.domain.BuildMapRole;
import de.planmarshall.core.store.ProjectEnrolment.Argv;

/**
 * One validated build-system record of the build-system catalogue, {@code build-system-v1} (Domain Extensions §
 * Catalogues as Data, Build Systems).
 * <p>
 * The record is the closed schema as values: its id, the domain its routes are filed under, the {@code classify_globs}
 * routes, the wrapper names an enrolment may pin, the default canonical and discovery templates, the command names a
 * project may give each canonical verb, the implementation ids of the compiled parsers, and the reserved
 * {@code enabled} switch.
 *
 * @param buildSystemId      the key; the wire name of {@code build_systems} and of the build-map domain key
 * @param servedDomain       the domain key its routes are filed under in {@code build-map.json}
 * @param classifyGlobs      the routes the build map is seeded from
 * @param wrappers           the wrapper names an enrolment may pin at the tree's root
 * @param canonicalTemplates the default argument template per canonical verb
 * @param commandNames       per canonical verb the names a project may give it, in the order they are looked for
 * @param discoveryTemplates the default discovery job templates by name
 * @param discovery          the implementation id of the descriptor parser
 * @param logParser          the implementation id of the build-log parser, or {@code project-script}
 * @param coverageParser     the implementation id of the coverage report parser; {@code null} when none applies
 * @param mutationParser     the implementation id of the mutation report parser; {@code null} when none applies,
 *                           required when the record carries a {@code mutation} template
 * @param enabled            the reserved catalogue switch
 * @since 0.1
 */
@Builder
public record BuildSystemRecord(String buildSystemId, String servedDomain, List<ClassifyGlob> classifyGlobs,
List<String> wrappers, Map<String, Argv> canonicalTemplates, Map<String, List<String>> commandNames,
Map<String, Argv> discoveryTemplates, String discovery, String logParser, @Nullable String coverageParser,
@Nullable String mutationParser, boolean enabled) {

    /**
     * @throws NullPointerException if a required component is {@code null}
     */
    public BuildSystemRecord {
        Objects.requireNonNull(buildSystemId, "buildSystemId");
        Objects.requireNonNull(servedDomain, "servedDomain");
        classifyGlobs = List.copyOf(Objects.requireNonNull(classifyGlobs, "classifyGlobs"));
        wrappers = List.copyOf(Objects.requireNonNull(wrappers, "wrappers"));
        canonicalTemplates = Collections.unmodifiableMap(new TreeMap<>(Objects.requireNonNull(canonicalTemplates,
                "canonicalTemplates")));
        var names = new TreeMap<String, List<String>>();
        Objects.requireNonNull(commandNames, "commandNames")
                .forEach((verb, values) -> names.put(verb, List.copyOf(Objects.requireNonNull(values, verb))));
        commandNames = Collections.unmodifiableMap(names);
        discoveryTemplates = Collections.unmodifiableMap(new TreeMap<>(Objects.requireNonNull(discoveryTemplates,
                "discoveryTemplates")));
        Objects.requireNonNull(discovery, "discovery");
        Objects.requireNonNull(logParser, "logParser");
    }

    /**
     * One {@code classify_globs} route: the glob, the role of the paths it claims and the build class it resolves to.
     *
     * @param glob       the route's build-map glob
     * @param role       the role of the paths the glob claims
     * @param buildClass the build class the entry resolves to
     * @since 0.1
     */
    public record ClassifyGlob(String glob, BuildMapRole role, BuildClass buildClass) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public ClassifyGlob {
            Objects.requireNonNull(glob, "glob");
            Objects.requireNonNull(role, "role");
            Objects.requireNonNull(buildClass, "buildClass");
        }
    }
}
