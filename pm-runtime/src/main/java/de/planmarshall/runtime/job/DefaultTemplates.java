/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.store.JobRecord.TemplateSource;
import de.planmarshall.core.store.ProjectEnrolment.Argv;
import de.planmarshall.core.store.ProjectEnrolment.BuildSystem;

/**
 * The default templates of the canonical build verbs, which the caller of the pipeline supplies (PM-EXEC-2): the
 * argument check uses the default of a build system and verb only when the project's enrolment holds no template for
 * it, and records the level the port reports beside the template — {@code release} for the shipped catalogue,
 * {@code machine} for a machine-level record. {@link RecordDefaultTemplates} reads the defaults from the {@code
 * canonical_templates} of the build-system records.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface DefaultTemplates {

    /**
     * One default template together with the catalogue level that supplied it.
     *
     * @param template the default template of the verb, the arguments after the executable
     * @param source   the level the template came from: {@code release} or {@code machine}
     * @since 0.1
     */
    record DefaultTemplate(Argv template, TemplateSource source) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the source is not a default-template level
         */
        public DefaultTemplate {
            Objects.requireNonNull(template, "template");
            Objects.requireNonNull(source, "source");
            if (source != TemplateSource.RELEASE && source != TemplateSource.MACHINE) {
                throw new IllegalArgumentException(
                        "a default template comes from release or machine, not: " + source.wireName());
            }
        }
    }

    /**
     * @param buildSystem the build system of the job
     * @param verb        the canonical verb of the job
     * @return the default template of the verb and the level that supplied it; empty if the build system has no
     *         default for it
     */
    Optional<DefaultTemplate> template(BuildSystem buildSystem, String verb);
}
