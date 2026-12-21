/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.decision;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;


import lombok.Builder;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.role.qualification.ConstantBaseline;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.DecisionRecord.Cause;
import de.planmarshall.workflow.verify.DeclarationBounds;

/**
 * The live corrections of a calibrated quorum declaration (Model Work § Live Corrections; ADR
 * {@code workflow-decision/010}): the window is the last {@value #WINDOW} (compiled) {@code question.adjudicate}
 * records of the declaration's digest decided with the reason {@code agreement}, in the project's plan, epic and
 * workspace decision logs, archived plans included, taken after the record's {@code graded_at}; all of them while
 * fewer were taken.
 * <p>
 * A record is corrected when the folded corrections of its own log include one of cause {@code reverted} or
 * {@code answered_differently}; {@code replanned} and {@code overridden} do not count, because they hold no other
 * choice, and an escalated record is outside the window. Corrections fold within one scope log: decision identifiers
 * repeat across scopes. When more records of the window are corrected than the calibration level, read at every check,
 * the declaration is demoted to {@code live_corrections}; a new calibration record lifts the demotion because the
 * window counts only the decisions after its {@code graded_at}. A log marked incomplete (refused lines, a torn tail or an
 * unreadable file) marks the result incomplete, and the calibration gate fails closed on it.
 *
 * @since 0.1
 */
@UtilityClass
public class LiveCorrections {

    /** The compiled size of the correction window: the last twenty decisions. */
    public static final int WINDOW = 20;

    private static final String DECISION_POINT = AdjudicationRecord.DECISION_POINT;
    private static final String AGREEMENT = QuorumRule.AGREEMENT;
    private static final Pattern DIGEST = Pattern.compile("[0-9a-f]{64}");

    /**
     * The corrected share of the window.
     *
     * @param windowSize     the decisions the window holds
     * @param corrected      how many of them are corrected
     * @param correctedShare the corrected share in percent, rounded to two decimals
     * @param demoted        whether the corrected share is above the calibration level
     * @param incomplete     whether a log was incomplete (refused lines, torn tail or an unreadable log)
     * @param reason         the corrected share with its window, stating the calibration level
     * @since 0.1
     */
    @Builder
    public record Result(int windowSize, int corrected, BigDecimal correctedShare, boolean demoted,
    boolean incomplete, String reason) {

        /**
         * @throws NullPointerException     if the share or the reason is {@code null}
         * @throws IllegalArgumentException if a count is negative, the corrected count exceeds the window, or the
         *                                  share lies outside 0 to 100
         */
        public Result {
            if (windowSize < 0 || corrected < 0 || corrected > windowSize) {
                throw new IllegalArgumentException("The corrected count lies between 0 and the window: "
                        + corrected + "/" + windowSize);
            }
            Objects.requireNonNull(correctedShare, "correctedShare");
            if (correctedShare.signum() < 0 || correctedShare.compareTo(BigDecimal.valueOf(100)) > 0) {
                throw new IllegalArgumentException("The corrected share lies outside 0 to 100: " + correctedShare);
            }
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * Measures the corrected share of the window at the current calibration level.
     *
     * @param logs                the decision logs of the project
     * @param declarationDigest   the declaration's digest
     * @param gradedAt            the calibration record's {@code graded_at}; decisions taken before or at it are
     *                            outside the window
     * @param maxFalseAutoPercent the calibration level read at this check
     * @return the corrected share with the window's size and whether it demotes the declaration
     * @throws IllegalArgumentException if the digest or the level is malformed
     */
    public static Result check(DecisionLogs logs, String declarationDigest, Instant gradedAt,
            int maxFalseAutoPercent) {
        Objects.requireNonNull(logs, "logs");
        Objects.requireNonNull(declarationDigest, "declarationDigest");
        if (!DIGEST.matcher(declarationDigest).matches()) {
            throw new IllegalArgumentException("Not a declaration digest: " + declarationDigest);
        }
        Objects.requireNonNull(gradedAt, "gradedAt");
        if (maxFalseAutoPercent < DeclarationBounds.MIN_MAX_FALSE_AUTO_PERCENT
                || maxFalseAutoPercent > DeclarationBounds.MAX_MAX_FALSE_AUTO_PERCENT) {
            throw new IllegalArgumentException("The calibration level lies between %d and %d: %d".formatted(
                    DeclarationBounds.MIN_MAX_FALSE_AUTO_PERCENT, DeclarationBounds.MAX_MAX_FALSE_AUTO_PERCENT,
                    maxFalseAutoPercent));
        }
        var candidates = new ArrayList<Candidate>();
        var incomplete = false;
        for (var log : logs.logs()) {
            Objects.requireNonNull(log, "log");
            incomplete |= log.incomplete();
            var corrected = correctedDecisions(log.records());
            for (var line : log.records()) {
                if (line.event() == DecisionRecord.Event.DECIDED
                        && AdjudicationUnit.DECIDED_STATE.equals(line.stateId())
                        && DECISION_POINT.equals(line.decisionPoint())
                        && AGREEMENT.equals(line.reason())
                        && declarationDigest.equals(line.declarationDigest())
                        && line.at().isAfter(gradedAt)) {
                    candidates.add(new Candidate(line.at(), corrected.contains(line.decisionId())));
                }
            }
        }
        candidates.sort(Comparator.comparing(Candidate::at));
        var from = Math.max(0, candidates.size() - WINDOW);
        var window = candidates.subList(from, candidates.size());
        var correctedCount = (int) window.stream().filter(Candidate::corrected).count();
        var windowSize = window.size();
        var share = windowSize == 0 ? BigDecimal.ZERO
                : ConstantBaseline.percent(correctedCount, windowSize);
        var demoted = correctedCount * 100L > (long) maxFalseAutoPercent * windowSize;
        var relation = demoted ? "above" : "at most";
        var reason = "%d of the last %d automatic decisions were corrected (%s%%), %s the level %d%%"
                .formatted(correctedCount, windowSize, share.toPlainString(), relation, maxFalseAutoPercent);
        return Result.builder().windowSize(windowSize).corrected(correctedCount).correctedShare(share)
                .demoted(demoted).incomplete(incomplete).reason(reason).build();
    }

    private static HashSet<String> correctedDecisions(List<DecisionRecord> records) {
        var corrected = new HashSet<String>();
        for (var line : records) {
            if (line.event() == DecisionRecord.Event.CORRECTED
                    && (line.cause() == Cause.REVERTED || line.cause() == Cause.ANSWERED_DIFFERENTLY)) {
                corrected.add(line.decisionId());
            }
        }
        return corrected;
    }

    private record Candidate(Instant at, boolean corrected) {
    }
}
