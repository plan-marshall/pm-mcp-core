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
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.QualityReportRecord;
import de.planmarshall.core.store.QualityReportRecord.Missing;
import de.planmarshall.core.store.QualityReportRecord.Mode;
import de.planmarshall.core.store.QualityReportRecord.Populations;
import de.planmarshall.core.store.ReportCount;

/**
 * Puts the examinations of plans into one report (PM-WF-30, Phase Workflows § Corpus Mode). The rows of the plans stand
 * beside each other and every figure is derived from them, so the report of a corpus of one plan is the one of that
 * plan apart from its mode and the repaired landings, which only a corpus can count.
 */
@UtilityClass
class CorpusFold {

    static QualityReportRecord fold(Mode mode, List<PlanExamination> plans, Instant computedAt,
            String engineVersion) {
        var chains = plans.stream().map(PlanExamination::chain).toList();
        var instruments = InstrumentCensus.fold(plans);
        return QualityReportRecord.builder().mode(mode).plans(plans.stream().map(PlanExamination::planId).toList())
                .computedAt(computedAt).engineVersion(engineVersion).populations(populations(plans))
                .repairedLandings(mode == Mode.CORPUS ? repairedLandings(plans) : null)
                .qualityChain(QualityChain.derive(chains))
                .reviewRetrospective(ReviewRetrospective.derive(plans.stream().map(PlanExamination::reviews)
                        .filter(Objects::nonNull).toList(), unreadReviews(plans)).orElse(null))
                .reviewMissing(missing(plans, PlanExamination::noReviews))
                .footprint(plans.stream().map(PlanExamination::footprint).toList())
                .spend(UsageSection.derive(plans.stream().map(PlanExamination::usage).filter(Objects::nonNull)
                        .toList(), plans.size(), QualityChain.rows(chains)).orElse(null))
                .spendMissing(missing(plans, PlanExamination::usageMissing))
                .instruments(instruments).instrumentCensus(InstrumentCensus.count(instruments)).build();
    }

    private static List<Missing> missing(List<PlanExamination> plans,
            Function<PlanExamination, @Nullable String> reason) {
        return plans.stream().flatMap(plan -> Optional.ofNullable(reason.apply(plan))
                .map(why -> new Missing(plan.planId(), why)).stream()).toList();
    }

    /** How many plans may have reviews nobody could read; one that has no pull request has none. */
    private static int unreadReviews(List<PlanExamination> plans) {
        return (int) plans.stream().map(PlanExamination::noReviews).filter(Objects::nonNull)
                .filter(why -> !ReviewRetrospective.NO_PULL_REQUEST.equals(why)).count();
    }

    private static Populations populations(List<PlanExamination> plans) {
        var byInstance = plans.stream().collect(Collectors.partitioningBy(plan -> plan.noPresence() == null,
                Collectors.mapping(PlanExamination::planId, Collectors.toList())));
        return new Populations(byInstance.get(true), byInstance.get(false));
    }

    /**
     * The landed plans another plan of the corpus names as the one it repairs. A defect that was repaired without the
     * link is not counted, so the figure is a lower bound, and one without a value when no plan names any.
     */
    private static ReportCount repairedLandings(List<PlanExamination> plans) {
        if (plans.stream().anyMatch(plan -> plan.landing().landed().content() == null)) {
            return ReportCount.unmeasured(plans.size());
        }
        var landed = plans.stream().filter(plan -> Boolean.TRUE.equals(plan.landing().landed().content()))
                .map(PlanExamination::planId).toList();
        var repaired = plans.stream().filter(plan -> !plan.planId().equals(plan.landing().repairs()))
                .map(plan -> plan.landing().repairs()).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        return ReportCount.floor(landed.stream().filter(repaired::contains).count(), landed.size());
    }
}
