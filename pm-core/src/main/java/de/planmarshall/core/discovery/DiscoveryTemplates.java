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

import java.util.Map;
import java.util.Optional;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.ProjectEnrolment;

/**
 * The compiled default templates of the Maven and Gradle discovery jobs and their resolution against the enrolment
 * (Domain Extensions § Server-Owned Module Discovery).
 * <p>
 * The specification table names one template per build system: Maven runs {@code help:all-profiles} and
 * {@code dependency:tree -DoutputType=text}, Gradle {@code properties}, {@code dependencies} and {@code tasks} with
 * {@code --console=plain}. A project's enrolment overrides a template under
 * {@code build.discovery_templates.<build_system>.<name>}; the resolution answers the enrolled argument vector or the
 * compiled one, never an empty vector. The name is {@link #TEMPLATE} — one template per build system is what the
 * specification's table declares, and an entry of the enrolment under another name belongs to no job of this
 * specification. npm and {@code pyproject} own no compiled template, so they resolve to one only when the enrolment
 * names it.
 *
 * @since 0.1
 */
@UtilityClass
public final class DiscoveryTemplates {

    /** The name of a discovery template inside {@code build.discovery_templates} and inside a module's job facts. */
    public static final String TEMPLATE = "modules";

    /** The compiled default templates, one per build system that owns a discovery job. */
    private static final Map<ProjectEnrolment.BuildSystem, ProjectEnrolment.Argv> COMPILED = Map.of(
            ProjectEnrolment.BuildSystem.MAVEN,
            ProjectEnrolment.Argv.of("help:all-profiles", "dependency:tree", "-DoutputType=text"),
            ProjectEnrolment.BuildSystem.GRADLE,
            ProjectEnrolment.Argv.of("properties", "dependencies", "tasks", "--console=plain"));

    /**
     * @param buildSystem the build system of the job
     * @return the compiled default template of the build system; empty for a build system without a discovery job
     */
    public static Optional<ProjectEnrolment.Argv> compiledDefault(ProjectEnrolment.BuildSystem buildSystem) {
        return Optional.ofNullable(COMPILED.get(buildSystem));
    }

    /**
     * Resolves the template of a discovery job: the enrolled argument vector of the build system's
     * {@link #TEMPLATE} entry when the enrolment carries one, the compiled default otherwise. The answer is never an
     * empty vector — the enrolment admits none and every compiled default carries at least one element.
     *
     * @param build       the enrolment's build templates
     * @param buildSystem the build system of the job
     * @return the argument vector the job runs; empty only for a build system without a discovery job and without an
     *         enrolled template
     */
    public static Optional<ProjectEnrolment.Argv> resolve(ProjectEnrolment.Build build,
            ProjectEnrolment.BuildSystem buildSystem) {
        return enrolled(build, buildSystem).or(() -> compiledDefault(buildSystem));
    }

    private static Optional<ProjectEnrolment.Argv> enrolled(ProjectEnrolment.Build build,
            ProjectEnrolment.BuildSystem buildSystem) {
        var templates = build.discoveryTemplates().get(buildSystem);
        return templates == null ? Optional.empty() : Optional.ofNullable(templates.get(TEMPLATE));
    }
}
