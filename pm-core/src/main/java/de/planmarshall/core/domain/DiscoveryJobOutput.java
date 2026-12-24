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

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The parsed output of one discovery job for one module (Domain Extensions § Server-Owned Module Discovery).
 * <p>
 * The value lives in {@code core.domain}, not in {@code core.discovery}, because the resolvers of {@code core.domain}
 * read it: a resolver of the {@code maven} or {@code gradle} domain derives its edges from this value and never parses
 * the job's text again. The closed {@link Outcome} states whether the job ran at all; the facts of a job that did not
 * run are empty by construction, so a module whose job could not run is never mistaken for a module without
 * dependencies.
 * <p>
 * A module whose dependencies the parser did not read completely is not reported: {@code reported} is {@code false}, the
 * diagnostics say why, and no fact is stated, so a part of a dependency list never poses as the whole one. The
 * diagnostics of a reported module name lines that cost no dependency, and its list is complete.
 *
 * @param outcome              whether the job ran
 * @param reported             whether the job's output reported this module; a module the job's output did not report
 *                             or whose dependencies the parser did not read completely is {@code reported: false}
 *                             with no facts but its diagnostics, so a resolver reads it as an absent entry
 *                             ({@code NOT_RUN}/{@code ABSENT}) and never as a clean scan with zero edges
 * @param activeProfiles       the module's active build profiles (Maven: the {@code help:all-profiles} entries with
 *                             {@code Active: true})
 * @param optionalProfiles     the module's inactive build profiles
 * @param plugins              the build plugins the job's output states as applied
 * @param sourceSets           the module's source sets (Gradle: {@code main}, {@code test}, {@code integrationTest} and
 *                             every other source set the output names)
 * @param moduleDependencies   the coordinates of the module's dependencies on other modules of the same project
 * @param externalDependencies the module's dependencies outside the project, with the scope or configuration they are
 *                             resolved in
 * @param diagnostics          the sections of the output the parser could not read; the one list an output that did not
 *                             report the module can hold, where it says why
 * @since 0.1
 */
@Builder
public record DiscoveryJobOutput(Outcome outcome, boolean reported, List<String> activeProfiles,
List<String> optionalProfiles, List<String> plugins, List<String> sourceSets, List<String> moduleDependencies,
List<ExternalDependency> externalDependencies, List<String> diagnostics) {

    /** Whether a discovery job ran, and the reason it did not. */
    public enum Outcome {
        /** The job ran; its facts are the parsed sections of its output. */
        RAN("ran"),
        /** The job never started: the project enrolled no wrapper the job could run. */
        FAILED_TO_START("failed_to_start"),
        /** The job started and was stopped at its timeout. */
        TIMEOUT("timeout"),
        /** The job was refused before it started: its confinement or egress refused it. */
        REFUSED("refused");

        private final String wireName;

        Outcome(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the outcome in the stored fact */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of an outcome in the stored fact
         * @return the outcome of that name; empty if no outcome has it
         */
        public static Optional<Outcome> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(outcome -> outcome.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * One dependency outside the project with the scope or configuration it is resolved in.
     *
     * @param coordinate the dependency coordinate, for example {@code org.slf4j:slf4j-api}
     * @param scope      the scope or configuration of the dependency, for example {@code compile} or
     *                   {@code testImplementation}
     * @since 0.1
     */
    public record ExternalDependency(String coordinate, String scope) {

        /**
         * @throws NullPointerException     if a value is {@code null}
         * @throws IllegalArgumentException if the coordinate or the scope is blank
         */
        public ExternalDependency {
            requireText(coordinate, "coordinate");
            requireText(scope, "scope");
        }

        private static void requireText(String value, String name) {
            Objects.requireNonNull(value, name);
            if (value.isBlank()) {
                throw new IllegalArgumentException("A value of a discovery job output is not blank: " + name);
            }
        }
    }

    /**
     * @throws NullPointerException     if the outcome is {@code null}; a list the caller states neither way is the empty
     *                                  one, because an absent entry and an empty one are the same fact here
     * @throws IllegalArgumentException if a job that did not run reports a module, or an output that did not report the
     *                                  module states a fact; a diagnostic is no fact
     */
    public DiscoveryJobOutput {
        Objects.requireNonNull(outcome, "outcome");
        activeProfiles = copy(activeProfiles);
        optionalProfiles = copy(optionalProfiles);
        plugins = copy(plugins);
        sourceSets = copy(sourceSets);
        moduleDependencies = copy(moduleDependencies);
        externalDependencies = copy(externalDependencies);
        diagnostics = copy(diagnostics);
        var hasFacts = !activeProfiles.isEmpty() || !optionalProfiles.isEmpty()
                || !plugins.isEmpty() || !sourceSets.isEmpty() || !moduleDependencies.isEmpty()
                || !externalDependencies.isEmpty();
        if (outcome != Outcome.RAN && reported) {
            throw new IllegalArgumentException("A job that did not run reports no module: " + outcome.wireName());
        }
        if (!reported && hasFacts) {
            throw new IllegalArgumentException("An output that did not report the module states no fact but its diagnostics");
        }
    }

    /** @return whether the job ran, so that the facts of this value are the parsed output */
    public boolean ran() {
        return outcome == Outcome.RAN;
    }

    private static <T> List<T> copy(@Nullable List<T> values) {
        return values == null ? List.of() : List.copyOf(values);
    }
}
