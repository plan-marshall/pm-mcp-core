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
import de.planmarshall.core.store.ProjectEnrolment.Argv;
import de.planmarshall.core.store.ProjectEnrolment.BuildSystem;

/**
 * The default templates of the canonical build verbs, read from the {@code canonical_templates} of the build-system
 * records (Domain Extensions § Catalogues as Data, Build Systems; § Enrolled Argument Templates).
 * <p>
 * The record of the build system supplies the default template of a verb; a verb the record does not declare has no
 * default and is answered as empty. The template's source is {@code release} for the shipped records; the level merge
 * of a machine record is the catalogue mechanism's, not this class's.
 *
 * @since 0.1
 */
public final class RecordDefaultTemplates implements DefaultTemplates {

    private final BuildSystemRecords records;

    /** @param records the build-system records the defaults are read from */
    public RecordDefaultTemplates(BuildSystemRecords records) {
        this.records = Objects.requireNonNull(records, "records");
    }

    /** Uses the shipped build-system catalogue. */
    public RecordDefaultTemplates() {
        this(BuildSystemRecords.compiled());
    }

    @Override
    public Optional<Argv> template(BuildSystem buildSystem, String verb) {
        Objects.requireNonNull(buildSystem, "buildSystem");
        Objects.requireNonNull(verb, "verb");
        return records.find(buildSystem.wireName())
                .flatMap(buildSystemRecord -> Optional.ofNullable(buildSystemRecord.canonicalTemplates().get(verb)));
    }
}
