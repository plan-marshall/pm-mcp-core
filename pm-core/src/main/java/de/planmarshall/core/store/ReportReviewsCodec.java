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
import static de.planmarshall.core.store.QualityReportCodec.FINDINGS;
import static de.planmarshall.core.store.QualityReportCodec.PLAN_ID;
import static de.planmarshall.core.store.QualityReportCodec.count;
import static de.planmarshall.core.store.QualityReportCodec.list;
import static de.planmarshall.core.store.QualityReportCodec.members;
import static de.planmarshall.core.store.QualityReportCodec.wire;

import java.util.Map;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ReportReviews.Bypass;
import de.planmarshall.core.store.ReportReviews.BypassKind;
import de.planmarshall.core.store.ReportReviews.Deficit;
import de.planmarshall.core.store.ReportReviews.GateVerdict;
import de.planmarshall.core.store.ReportReviews.Participation;
import de.planmarshall.core.store.ReportReviews.PlanRow;
import de.planmarshall.core.store.ReportReviews.PullRequestRow;
import de.planmarshall.core.store.ReportReviews.Reviewed;
import de.planmarshall.core.store.ReportReviews.ReviewedTree;
import de.planmarshall.core.store.ReportReviews.ReviewerRow;

/** The member {@code review_retrospective} of a quality report, for {@link QualityReportCodec}. */
@UtilityClass
class ReportReviewsCodec {

    private static final String PULL_REQUESTS = "pull_requests";
    private static final String BOT_KIND = "bot_kind";

    static Map<String, @Nullable Object> write(ReportReviews reviews) {
        return members("plans", list(reviews.plans(), ReportReviewsCodec::plan),
                PULL_REQUESTS, list(reviews.pullRequests(), ReportReviewsCodec::pullRequest),
                "reviewers", list(reviews.reviewers(), ReportReviewsCodec::reviewer),
                COVERAGE, count(reviews.coverage()),
                "gate_escapes", count(reviews.gateEscapes()),
                "not_escapes", count(reviews.notEscapes()));
    }

    static ReportReviews read(JsonFields fields) {
        return ReportReviews.builder()
                .plans(fields.objects("plans", ReportReviewsCodec::plan))
                .pullRequests(fields.objects(PULL_REQUESTS, ReportReviewsCodec::pullRequest))
                .reviewers(fields.objects("reviewers", ReportReviewsCodec::reviewer))
                .coverage(count(fields, COVERAGE))
                .gateEscapes(count(fields, "gate_escapes"))
                .notEscapes(count(fields, "not_escapes"))
                .build();
    }

    private static Map<String, @Nullable Object> plan(PlanRow row) {
        return members(PLAN_ID, row.planId(),
                "review_deficit", row.deficit().wireName(),
                "actionable", count(row.actionable()),
                COVERAGE, count(row.coverage()),
                "gate_verdict", row.gateVerdict().wireName());
    }

    private static PlanRow plan(JsonFields fields) {
        return PlanRow.builder().planId(fields.text(PLAN_ID))
                .deficit(wire(fields, "review_deficit", name -> WireNamed.of(Deficit.values(), name)))
                .actionable(count(fields, "actionable"))
                .coverage(count(fields, COVERAGE))
                .gateVerdict(wire(fields, "gate_verdict", name -> WireNamed.of(GateVerdict.values(), name)))
                .build();
    }

    private static Map<String, @Nullable Object> pullRequest(PullRequestRow row) {
        return members(PLAN_ID, row.planId(),
                "pr_number", row.prNumber(),
                "reviewed_tree", row.reviewedTree().wireName(),
                "reviews", list(row.reviews(), each -> members("round", each.round(), BOT_KIND, each.botKind(),
                "reviewed_commit_sha", each.commit())),
                "merged_head_sha", row.mergedHead(),
                "bypasses", list(row.bypasses(), each -> members(BOT_KIND, each.botKind(), "kind",
                each.kind().wireName(), "waiver_id", each.waiverId())));
    }

    private static PullRequestRow pullRequest(JsonFields fields) {
        return PullRequestRow.builder().planId(fields.text(PLAN_ID))
                .prNumber(fields.number("pr_number"))
                .reviewedTree(wire(fields, "reviewed_tree", name -> WireNamed.of(ReviewedTree.values(), name)))
                .reviews(fields.objects("reviews", each -> new Reviewed(each.number("round"), each.text(BOT_KIND),
                        each.textOrNull("reviewed_commit_sha").orElse(null))))
                .mergedHead(fields.textOrNull("merged_head_sha").orElse(null))
                .bypasses(fields.objects("bypasses", each -> new Bypass(each.text(BOT_KIND),
                        wire(each, "kind", name -> WireNamed.of(BypassKind.values(), name)),
                        each.textOrNull("waiver_id").orElse(null))))
                .build();
    }

    private static Map<String, @Nullable Object> reviewer(ReviewerRow row) {
        return members(PLAN_ID, row.planId(),
                BOT_KIND, row.botKind(),
                "required", row.required(),
                "participation", row.participation().wireName(),
                PULL_REQUESTS, row.pullRequests(),
                FINDINGS, count(row.findings()),
                "false_positives", count(row.falsePositives()),
                "contradictions", row.contradictions());
    }

    private static ReviewerRow reviewer(JsonFields fields) {
        return ReviewerRow.builder().planId(fields.text(PLAN_ID))
                .botKind(fields.text(BOT_KIND))
                .required(fields.bool("required"))
                .participation(wire(fields, "participation", name -> WireNamed.of(Participation.values(), name)))
                .pullRequests(fields.numbers(PULL_REQUESTS))
                .findings(count(fields, FINDINGS))
                .falsePositives(count(fields, "false_positives"))
                .contradictions(fields.texts("contradictions"))
                .build();
    }
}
