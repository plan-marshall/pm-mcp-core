/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.report;

import java.time.Instant;
import java.util.List;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ReportFootprint;

/**
 * What the engine found out about one plan, before it is put into a report (PM-WF-30, Phase Workflows § Corpus Mode).
 * The report of one plan and that of a corpus are derived from these by the same function.
 *
 * @param planId        the plan
 * @param noPresence    why the presence of its steps cannot be told; {@code null} when it can
 * @param measuredUntil when its stores were read
 * @param chain         its quality chain
 * @param reviews       its reviews; {@code null} without a pull request
 * @param noReviews     why it has none; {@code null} when it has
 * @param footprint     its footprint reconciliation
 * @param usage         its usage; {@code null} when the rows could not be read
 * @param usageMissing  why they could not be; {@code null} when they were
 * @param landing       whether it landed, and what it repairs
 * @param instruments   what each instrument did
 */
@Builder(toBuilder = true)
record PlanExamination(String planId, @Nullable String noPresence, Instant measuredUntil, QualityChain.Part chain,
ReviewRetrospective.@Nullable Part reviews, @Nullable String noReviews, ReportFootprint footprint,
UsageSection.@Nullable Part usage, @Nullable String usageMissing, QualityInputs.Landing landing,
List<InstrumentCensus.Reading> instruments) {

    PlanExamination {
        instruments = List.copyOf(instruments);
    }
}
