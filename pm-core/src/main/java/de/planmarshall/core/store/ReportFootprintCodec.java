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

import static de.planmarshall.core.store.QualityReportCodec.COVERAGE;
import static de.planmarshall.core.store.QualityReportCodec.PLAN_ID;
import static de.planmarshall.core.store.QualityReportCodec.count;
import static de.planmarshall.core.store.QualityReportCodec.list;
import static de.planmarshall.core.store.QualityReportCodec.members;

import java.util.Map;
import java.util.Optional;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ReportFootprint.Deliverable;
import de.planmarshall.core.store.ReportFootprint.Difference;

/** The member {@code footprint} of a quality report, for {@link QualityReportCodec}. */
@UtilityClass
class ReportFootprintCodec {

    private static final String SHORTFALL = "modify_shortfall";

    static Map<String, @Nullable Object> write(ReportFootprint footprint) {
        return members(PLAN_ID, footprint.planId(),
                "state", footprint.state(),
                "cause", footprint.cause(),
                "declared_vs_derived", difference(footprint.declaredDerived()).orElse(null),
                "declared_vs_realized", difference(footprint.declaredRealized()).orElse(null),
                "derived_vs_realized", difference(footprint.derivedRealized()).orElse(null),
                SHORTFALL, footprint.modifyShortfall(),
                "untouched_conditional", footprint.untouchedConditional(),
                "untouched_read_only", footprint.untouchedReadOnly(),
                COVERAGE, count(footprint.coverage()),
                "unplanned", footprint.unplanned(),
                "quality_gate_autofix_paths", footprint.autofixPaths(),
                "deliverables", list(footprint.deliverables(), each -> members("deliverable", each.deliverable(),
                COVERAGE, count(each.coverage()), SHORTFALL, each.modifyShortfall())),
                "deliverables_unread", footprint.deliverablesUnread());
    }

    static ReportFootprint read(JsonFields fields) {
        return ReportFootprint.builder()
                .planId(fields.text(PLAN_ID))
                .state(fields.text("state"))
                .cause(fields.textOrNull("cause").orElse(null))
                .declaredDerived(fields.objectOrNull("declared_vs_derived", ReportFootprintCodec::difference)
                        .orElse(null))
                .declaredRealized(fields.objectOrNull("declared_vs_realized", ReportFootprintCodec::difference)
                        .orElse(null))
                .derivedRealized(fields.objectOrNull("derived_vs_realized", ReportFootprintCodec::difference)
                        .orElse(null))
                .modifyShortfall(fields.texts(SHORTFALL))
                .untouchedConditional(fields.texts("untouched_conditional"))
                .untouchedReadOnly(fields.texts("untouched_read_only"))
                .coverage(count(fields, COVERAGE))
                .unplanned(fields.texts("unplanned"))
                .autofixPaths(fields.texts("quality_gate_autofix_paths"))
                .deliverables(fields.objects("deliverables", each -> new Deliverable(each.number("deliverable"),
                        count(each, COVERAGE), each.texts(SHORTFALL))))
                .deliverablesUnread(fields.textOrNull("deliverables_unread").orElse(null))
                .build();
    }

    private static Optional<Map<String, @Nullable Object>> difference(@Nullable Difference difference) {
        return Optional.ofNullable(difference).map(each -> members("first_only", each.firstOnly(), "second_only",
                each.secondOnly()));
    }

    private static Difference difference(JsonFields fields) {
        return new Difference(fields.texts("first_only"), fields.texts("second_only"));
    }
}
