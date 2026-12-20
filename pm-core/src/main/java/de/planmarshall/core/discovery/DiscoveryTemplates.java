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

import java.util.Optional;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.buildsystem.BuildSystemRecord;
import de.planmarshall.core.buildsystem.BuildSystemRecords;
import de.planmarshall.core.store.ProjectEnrolment;

/**
 * The default discovery job templates of the build-system records and their resolution against the enrolment (Domain
 * Extensions § Server-Owned Module Discovery; § Catalogues as Data, Build Systems).
 * <p>
 * The defaults are the {@code discovery_templates} of {@link BuildSystemRecords#compiled()}: Maven declares
 * {@code help:all-profiles}, {@code dependency:tree} and {@code -DoutputType=text}, Gradle {@code properties},
 * {@code dependencies} and {@code tasks} with {@code --console=plain}; npm and {@code pyproject} own no template. A
 * project's enrolment overrides a template under {@code build.discovery_templates.<build_system>.<name>}; the
 * resolution answers the enrolled argument vector or the record's one, never an empty vector. The name is
 * {@link #TEMPLATE} — one template per build system is what the specification's table declares, and an entry of the
 * enrolment under another name belongs to no job of this specification.
 *
 * @since 0.1
 */
@UtilityClass
public final class DiscoveryTemplates {

    /** The name of a discovery template inside {@code build.discovery_templates} and inside a module's job facts. */
    public static final String TEMPLATE = "modules";

    private static final BuildSystemRecords RECORDS = BuildSystemRecords.compiled();

    /**
     * @param buildSystem the build system of the job
     * @return the record's default template of the build system; empty for a build system without a discovery job
     */
    public static Optional<ProjectEnrolment.Argv> compiledDefault(ProjectEnrolment.BuildSystem buildSystem) {
        return compiledDefault(RECORDS, buildSystem);
    }

    static Optional<ProjectEnrolment.Argv> compiledDefault(BuildSystemRecords records,
            ProjectEnrolment.BuildSystem buildSystem) {
        return records.find(buildSystem.wireName())
                .map(BuildSystemRecord::discoveryTemplates)
                .map(templates -> templates.get(TEMPLATE));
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
