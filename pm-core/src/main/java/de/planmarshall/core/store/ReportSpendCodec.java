/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static de.planmarshall.core.store.QualityReportCodec.count;
import static de.planmarshall.core.store.QualityReportCodec.list;
import static de.planmarshall.core.store.QualityReportCodec.members;
import static de.planmarshall.core.store.QualityReportCodec.wire;

import java.util.Map;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.Firing.Cause;
import de.planmarshall.core.store.MetricsRow.Outcome;
import de.planmarshall.core.store.MetricsRow.Phase;
import de.planmarshall.core.store.MetricsRow.Population;
import de.planmarshall.core.store.MetricsRow.SpendClass;
import de.planmarshall.core.store.ReportSpend.Boundary;
import de.planmarshall.core.store.ReportSpend.CauseRow;
import de.planmarshall.core.store.ReportSpend.PhaseRow;
import de.planmarshall.core.store.ReportSpend.SpendClassRow;
import de.planmarshall.core.store.ReportSpend.StepRow;

/** The member {@code spend} of a quality report, for {@link QualityReportCodec}. */
@UtilityClass
class ReportSpendCodec {

    private static final String USAGE_POPULATION = "usage_population";
    private static final String TOTAL = "total_tokens";

    static Map<String, @Nullable Object> write(ReportSpend spend) {
        return members("measured_until", spend.measuredUntil(),
                "excluded_steps", spend.excludedSteps(),
                "per_phase", list(spend.perPhase(), row -> members(USAGE_POPULATION, row.population().wireName(),
                "phase", row.phase().wireName(),
                TOTAL, count(row.totalTokens()),
                "tokens_in", count(row.tokensIn()),
                "tokens_out", count(row.tokensOut()),
                "boundary", row.boundary().wireName())),
                "per_spend_class", list(spend.perSpendClass(), row -> members(
                USAGE_POPULATION, row.population().wireName(),
                "spend_class", row.spendClass().wireName(),
                "outcome", row.outcome().wireName(),
                TOTAL, count(row.totalTokens()))),
                "per_step", list(spend.perStep(), ReportSpendCodec::step));
    }

    private static Map<String, @Nullable Object> step(StepRow row) {
        var committed = row.committed();
        return members("step_id", row.stepId(),
                "committed", committed == null ? null : count(committed),
                "causes", list(row.causes(), each -> members(USAGE_POPULATION, each.population().wireName(),
                "cause", each.cause().wireName(),
                TOTAL, count(each.totalTokens()))));
    }

    static ReportSpend read(JsonFields fields) {
        return ReportSpend.builder()
                .measuredUntil(fields.instant("measured_until"))
                .excludedSteps(fields.texts("excluded_steps"))
                .perPhase(fields.objects("per_phase", ReportSpendCodec::phase))
                .perSpendClass(fields.objects("per_spend_class", ReportSpendCodec::spendClass))
                .perStep(fields.objects("per_step", ReportSpendCodec::step))
                .build();
    }

    private static PhaseRow phase(JsonFields fields) {
        return PhaseRow.builder().population(population(fields))
                .phase(wire(fields, "phase", Phase::fromWireName))
                .totalTokens(count(fields, TOTAL))
                .tokensIn(count(fields, "tokens_in"))
                .tokensOut(count(fields, "tokens_out"))
                .boundary(wire(fields, "boundary", name -> WireNamed.of(Boundary.values(), name)))
                .build();
    }

    private static SpendClassRow spendClass(JsonFields fields) {
        return SpendClassRow.builder().population(population(fields))
                .spendClass(wire(fields, "spend_class", SpendClass::fromWireName))
                .outcome(wire(fields, "outcome", Outcome::fromWireName))
                .totalTokens(count(fields, TOTAL))
                .build();
    }

    private static StepRow step(JsonFields fields) {
        return new StepRow(fields.text("step_id"),
                fields.objectOrNull("committed", QualityReportCodec::count).orElse(null),
                fields.objects("causes", each -> new CauseRow(population(each),
                        wire(each, "cause", Cause::fromWireName), count(each, TOTAL))));
    }

    private static Population population(JsonFields fields) {
        return wire(fields, USAGE_POPULATION, Population::fromWireName);
    }
}
