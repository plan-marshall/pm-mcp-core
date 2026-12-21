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
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.role.qualification.DecisionCalibrationRecord;
import de.planmarshall.core.role.qualification.QualificationCheck;
import de.planmarshall.workflow.ast.CallValue;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.verify.DeclarationBounds;

/**
 * The validity of a decision calibration, read at every check (Model Work § Quorum Calibration; ADR
 * {@code workflow-decision/009}): a quorum declaration decides only while its record exists for the declaration's
 * digest, its corpus revision equals the current corpus revision, at least one item was graded and decided automatically,
 * its false automatic share is at most the calibration level and its agreement on the automatically decided items
 * ({@code 100} minus the false automatic share) reaches the record's constant baseline by the qualification margin.
 * <p>
 * The calibration level is read from the adjudication unit at every check, so a changed level applies to the existing
 * record at once; the record stores measurements and no pass flag. A changed declaration or a changed qualification
 * digest of a listed role has another declaration digest and therefore no record, reported as uncalibrated.
 * {@code qualification.skip_decisions} only excludes the calibration from the setup run and is never read here: it
 * does not make a declaration valid. Otherwise the adjudication escalates every question of the kind with the reason
 * {@code calibration_failed}.
 *
 * @since 0.1
 */
@UtilityClass
public class QuorumCalibrationValidity {

    /** The qualification margin of a calibration, in percentage points, from {@link QualificationCheck#MARGIN}. */
    public static final int MARGIN = QualificationCheck.MARGIN;

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final Pattern DIGEST = Pattern.compile("[0-9a-f]{64}");

    /**
     * Why a calibration is not valid.
     *
     * @since 0.1
     */
    public enum Reason {

        /** No record exists for the declaration digest, or the record names another digest. */
        UNCALIBRATED("uncalibrated"),
        /** The record was graded on another corpus revision. */
        STALE_CORPUS("stale_corpus"),
        /** The record graded no item. */
        NO_ITEMS_GRADED("no_items_graded"),
        /** The record observed no automatically decided item. */
        NO_AUTO_DECISIONS("no_auto_decisions"),
        /** The false automatic share exceeds the calibration level. */
        FALSE_AUTO_ABOVE_LEVEL("false_auto_above_level"),
        /** The agreement does not reach the constant baseline by the qualification margin. */
        BELOW_CONSTANT_BASELINE("below_constant_baseline");

        private final String wireName;

        Reason(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the reason in a report */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a reason in a report
         * @return the reason of that name; empty if no reason has it
         */
        public static Optional<Reason> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The verdict on one calibration record.
     *
     * @param reason why the record is not valid; {@code null} when it is valid
     * @param detail what was found
     * @since 0.1
     */
    public record Verdict(@Nullable Reason reason, String detail) {

        /** @throws NullPointerException if the detail is {@code null} */
        public Verdict {
            Objects.requireNonNull(detail, "detail");
        }

        /** @return {@code true} while the calibration is valid */
        public boolean valid() {
            return reason == null;
        }

        static Verdict calibrated() {
            return new Verdict(null, "the calibration record is valid");
        }

        static Verdict failed(Reason reason, String detail) {
            return new Verdict(Objects.requireNonNull(reason, "reason"), detail);
        }
    }

    /**
     * Checks whether a calibration record is valid for a declaration digest at the current corpus revision and level.
     *
     * @param calibration          the calibration record looked up for the declaration digest; {@code null} when none
     *                             exists
     * @param declarationDigest    the declaration digest in force
     * @param corpusRevision       the current corpus revision
     * @param maxFalseAutoPercent the calibration level, read from the adjudication unit at this check
     * @return the verdict
     * @throws IllegalArgumentException if the digest or the revision is malformed, or the level lies outside its
     *                                  compiled bounds
     */
    public static Verdict check(@Nullable DecisionCalibrationRecord calibration, String declarationDigest,
            String corpusRevision, int maxFalseAutoPercent) {
        Objects.requireNonNull(declarationDigest, "declarationDigest");
        if (!DIGEST.matcher(declarationDigest).matches()) {
            throw new IllegalArgumentException("Not a declaration digest: " + declarationDigest);
        }
        Objects.requireNonNull(corpusRevision, "corpusRevision");
        if (corpusRevision.isEmpty()) {
            throw new IllegalArgumentException("'corpusRevision' must not be empty");
        }
        requireLevel(maxFalseAutoPercent);
        if (calibration == null) {
            return Verdict.failed(Reason.UNCALIBRATED,
                    "no calibration record for the declaration digest " + declarationDigest);
        }
        if (!calibration.declarationDigest().equals(declarationDigest)) {
            return Verdict.failed(Reason.UNCALIBRATED,
                    "the calibration record names the declaration digest " + calibration.declarationDigest());
        }
        if (!calibration.corpusRevision().equals(corpusRevision)) {
            return Verdict.failed(Reason.STALE_CORPUS,
                    "the record was graded on corpus revision %s, the corpus is at %s"
                            .formatted(calibration.corpusRevision(), corpusRevision));
        }
        if (calibration.itemsGraded() < 1) {
            return Verdict.failed(Reason.NO_ITEMS_GRADED, "the record graded no item");
        }
        if (calibration.autoShare().signum() == 0
                && calibration.items().stream().noneMatch(DecisionCalibrationRecord.Item::decided)) {
            return Verdict.failed(Reason.NO_AUTO_DECISIONS, "the record observed no automatically decided item");
        }
        if (calibration.falseAutoShare().compareTo(BigDecimal.valueOf(maxFalseAutoPercent)) > 0) {
            return Verdict.failed(Reason.FALSE_AUTO_ABOVE_LEVEL,
                    "the false automatic share %s exceeds the calibration level %d"
                            .formatted(calibration.falseAutoShare(), maxFalseAutoPercent));
        }
        var agreement = HUNDRED.subtract(calibration.falseAutoShare());
        var required = calibration.constantBaseline().add(BigDecimal.valueOf(MARGIN));
        if (agreement.compareTo(required) < 0) {
            return Verdict.failed(Reason.BELOW_CONSTANT_BASELINE,
                    "the agreement %s on the automatically decided items does not reach the constant baseline %s by the margin %d"
                            .formatted(agreement, calibration.constantBaseline(), MARGIN));
        }
        return Verdict.calibrated();
    }

    /**
     * Reads the calibration level of an adjudication unit from its declaration, at every check.
     *
     * @param unit the adjudication unit
     * @return the declared {@code max_false_auto_percent}, within its compiled bounds
     * @throws IllegalArgumentException if the unit declares none, declares no integer, or declares a value outside
     *                                  its compiled bounds
     */
    public static int maxFalseAutoPercent(WorkflowDefinition unit) {
        Objects.requireNonNull(unit, "unit");
        var declared = unit.declarations().get(DeclarationBounds.MAX_FALSE_AUTO_PERCENT);
        if (declared == null) {
            throw new IllegalArgumentException("The unit '%s' declares no '%s'".formatted(unit.id(),
                    DeclarationBounds.MAX_FALSE_AUTO_PERCENT));
        }
        if (!(declared.value() instanceof CallValue.IntValue(var level))) {
            throw new IllegalArgumentException(
                    "The declaration '%s' is no integer".formatted(DeclarationBounds.MAX_FALSE_AUTO_PERCENT));
        }
        requireLevel(level);
        return level;
    }

    private static void requireLevel(int maxFalseAutoPercent) {
        if (maxFalseAutoPercent < DeclarationBounds.MIN_MAX_FALSE_AUTO_PERCENT
                || maxFalseAutoPercent > DeclarationBounds.MAX_MAX_FALSE_AUTO_PERCENT) {
            throw new IllegalArgumentException("The calibration level lies between %d and %d: %d".formatted(
                    DeclarationBounds.MIN_MAX_FALSE_AUTO_PERCENT, DeclarationBounds.MAX_MAX_FALSE_AUTO_PERCENT,
                    maxFalseAutoPercent));
        }
    }
}
