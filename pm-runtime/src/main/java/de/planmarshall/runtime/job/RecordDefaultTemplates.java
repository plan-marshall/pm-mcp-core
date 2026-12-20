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

import de.planmarshall.core.buildsystem.BuildSystemRecords;
import de.planmarshall.core.store.JobRecord.TemplateSource;
import de.planmarshall.core.store.ProjectEnrolment.BuildSystem;

/**
 * The default templates of the canonical build verbs, read from the {@code canonical_templates} of the build-system
 * records (Domain Extensions § Catalogues as Data, Build Systems; § Enrolled Argument Templates).
 * <p>
 * The enabled record of the build system supplies the default template of a verb; a verb the record does not declare,
 * or a record switched off, has no default and is answered as empty. The template's level is the level this port was
 * built for: {@code release} for the shipped catalogue and {@code machine} for a machine-level record the catalogue
 * mechanism supplies (the level merge itself is PLAN-CL-93's).
 *
 * @since 0.1
 */
public final class RecordDefaultTemplates implements DefaultTemplates {

    private final BuildSystemRecords records;
    private final TemplateSource level;

    /**
     * @param records the build-system records the defaults are read from
     * @param level   the catalogue level that supplied the records: {@code release} or {@code machine}
     * @throws NullPointerException     if a parameter is {@code null}
     * @throws IllegalArgumentException if the level is not {@code release} or {@code machine}
     */
    public RecordDefaultTemplates(BuildSystemRecords records, TemplateSource level) {
        this.records = Objects.requireNonNull(records, "records");
        this.level = Objects.requireNonNull(level, "level");
        if (level != TemplateSource.RELEASE && level != TemplateSource.MACHINE) {
            throw new IllegalArgumentException(
                    "the default templates come from release or machine, not: " + level.wireName());
        }
    }

    /** @param records the build-system records the defaults are read from, at the {@code release} level */
    public RecordDefaultTemplates(BuildSystemRecords records) {
        this(records, TemplateSource.RELEASE);
    }

    /** Uses the shipped build-system catalogue at the {@code release} level. */
    public RecordDefaultTemplates() {
        this(BuildSystemRecords.compiled(), TemplateSource.RELEASE);
    }

    @Override
    public Optional<DefaultTemplate> template(BuildSystem buildSystem, String verb) {
        Objects.requireNonNull(buildSystem, "buildSystem");
        Objects.requireNonNull(verb, "verb");
        return records.find(buildSystem.wireName())
                .map(buildSystemRecord -> buildSystemRecord.canonicalTemplates().get(verb))
                .map(template -> new DefaultTemplate(template, level));
    }
}
