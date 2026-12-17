/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.util.Objects;
import lombok.Builder;

/**
 * The length and shape bounds of a description, derived from the measured distribution of the resident surface
 * (Harness Profiles § Harness-Resident Surface Inventory, Derived Bounds): a bound is never a chosen number — the
 * constants it chooses are named here, the factor four of the maximum, the quarter-of-the-median minimum and the
 * rounding up to the next multiple of sixteen — and the bound is computed from the distribution and carries how it
 * came from it.
 * <p>
 * {@link #derive(SurfaceDistribution, DescriptionShapeRule)} reads only the distribution's median, maximum line count
 * and control-character count: the median gives the length bounds and the measured shape gives the shape bound. The
 * count, mean, maximum and largest share are carried in the {@link Derivation} so a reader audits the whole measured
 * distribution, but they do not enter the arithmetic. The median is used because the measured distribution is
 * right-skewed, so the mean and the maximum are pulled by a few long descriptions. The minimum is a quarter of the
 * median, so an empty or stub description is refused too. The result record carries its {@link Derivation}: the
 * distribution it was computed from, the rule each bound came by, and the {@link DescriptionShapeRule} naming the
 * runtimes and models the shape bound was reasoned about. A bound or a shape bound constructed without a derivation or
 * a naming rule, a bound whose shape bound and derivation name different rules, or a bound with a blank rule, is
 * refused, because a bound without its derivation is a number nobody can audit.
 * <p>
 * {@link #check(String)} is the pure check: a description and its bound in, a verdict out, no I/O. It is the API a
 * build-time test runs over a served set; that test is owed to {@code plan-marshall-mcp} {@code worker-surface-tools},
 * which holds the served set, and this repository proves the check over a fixture set written for the test.
 *
 * @param minimumBytes the shortest description the bound admits, in UTF-8 bytes
 * @param maximumBytes the longest description the bound admits, in UTF-8 bytes
 * @param shape        the shape bound on a description
 * @param derivation   how the bounds came from the measured distribution
 * @since 0.1
 */
@Builder
public record SurfaceBound(int minimumBytes, int maximumBytes, ShapeBound shape, Derivation derivation) {

    /** The rule by which the length bounds came from the distribution. */
    public static final String LENGTH_RULE =
            "minimum_a_quarter_of_the_median_maximum_four_medians_rounded_up_to_16";
    /** The rule by which the shape bound came from the distribution. */
    public static final String SHAPE_RULE = "measured_maximum_lines_and_printable";
    private static final int ROUNDING = 16;
    private static final int LENGTH_FACTOR = 4;

    /** Refuses a bound without a derivation, an inverted range and an absent shape. */
    public SurfaceBound {
        Objects.requireNonNull(shape, "shape");
        if (derivation == null) {
            throw new IllegalArgumentException("a bound without a recorded derivation is refused");
        }
        if (!shape.rule().equals(derivation.rule())) {
            throw new IllegalArgumentException("the shape bound and derivation name the same rule");
        }
        if (minimumBytes < 1) {
            throw new IllegalArgumentException("the shortest admitted description is at least one byte");
        }
        if (maximumBytes < minimumBytes) {
            throw new IllegalArgumentException("the length bound is not inverted");
        }
    }

    /**
     * Derives both bounds from a measured distribution and the shape rule the bound is reasoned about.
     *
     * @param distribution the measured distribution of the resident surface
     * @param rule         the shape rule naming the runtimes and models the bound was reasoned about
     * @return the bounds with their recorded derivation
     */
    public static SurfaceBound derive(SurfaceDistribution distribution, DescriptionShapeRule rule) {
        Objects.requireNonNull(distribution, "distribution");
        Objects.requireNonNull(rule, "rule");
        var median = distribution.median();
        var minimum = Math.max(1, median / LENGTH_FACTOR);
        var maximum = roundUpToSixteen((long) LENGTH_FACTOR * median);
        var shape = new ShapeBound(distribution.maximumLines(), distribution.controlCharacters() == 0, rule);
        return new SurfaceBound(minimum, maximum, shape,
                new Derivation(distribution, LENGTH_RULE, SHAPE_RULE, rule));
    }

    private static int roundUpToSixteen(long value) {
        var rounded = Math.max(ROUNDING, ((value + ROUNDING - 1) / ROUNDING) * ROUNDING);
        return (int) Math.min(Integer.MAX_VALUE, rounded);
    }

    /**
     * Checks one description against this bound.
     *
     * @param description the description to check
     * @return the verdict: accepted, or refused with the closed reason
     */
    public DescriptionVerdict check(String description) {
        Objects.requireNonNull(description, "description");
        var bytes = description.getBytes(UTF_8).length;
        if (bytes < minimumBytes) {
            return new DescriptionVerdict.Refused(DescriptionVerdict.Reason.TOO_SHORT);
        }
        if (bytes > maximumBytes) {
            return new DescriptionVerdict.Refused(DescriptionVerdict.Reason.TOO_LONG);
        }
        if (lineCount(description) > shape.maximumLines()) {
            return new DescriptionVerdict.Refused(DescriptionVerdict.Reason.MULTIPLE_LINES);
        }
        if (shape.printable() && description.chars()
                .anyMatch(character -> Character.isISOControl(character) && character != '\n' && character != '\r')) {
            return new DescriptionVerdict.Refused(DescriptionVerdict.Reason.CONTROL_CHARACTER);
        }
        return new DescriptionVerdict.Accepted();
    }

    /** @return the lines of a description, counting every terminator, a trailing one included */
    private static int lineCount(String description) {
        var lines = 1;
        var afterCarriageReturn = false;
        for (var character : description.toCharArray()) {
            if (character == '\n') {
                if (!afterCarriageReturn) {
                    lines++;
                }
                afterCarriageReturn = false;
            } else {
                if (character == '\r') {
                    lines++;
                }
                afterCarriageReturn = character == '\r';
            }
        }
        return lines;
    }

    /**
     * The shape bound on a description, derived from the measured shape of the set and carrying the naming rule.
     *
     * @param maximumLines the most lines a description may have
     * @param printable    whether a description carrying a control character is refused
     * @param rule         the shape rule naming the runtimes and models the bound was reasoned about
     */
    public record ShapeBound(int maximumLines, boolean printable, DescriptionShapeRule rule) {

        /** refuses a shape that admits no line or carries no naming rule. */
        public ShapeBound {
            Objects.requireNonNull(rule, "rule");
            if (maximumLines < 1) {
                throw new IllegalArgumentException("a description has at least one line");
            }
        }
    }

    /**
     * How the bounds came from the measured distribution: the distribution itself, the rule each bound was computed
     * by, and the shape rule naming the runtimes and models the bound was reasoned about, so a reader audits the bound
     * instead of trusting a number.
     *
     * @param distribution the measured distribution
     * @param lengthRule   the rule the length bounds came by
     * @param shapeRule    the rule the shape bound came by
     * @param rule         the shape rule naming the runtimes and models the bound was reasoned about
     */
    @Builder
    public record Derivation(SurfaceDistribution distribution, String lengthRule, String shapeRule,
    DescriptionShapeRule rule) {

        /** refuses an absent distribution, naming rule or a blank rule. */
        public Derivation {
            Objects.requireNonNull(distribution, "distribution");
            Objects.requireNonNull(lengthRule, "lengthRule");
            Objects.requireNonNull(shapeRule, "shapeRule");
            Objects.requireNonNull(rule, "rule");
            if (lengthRule.isBlank() || shapeRule.isBlank()) {
                throw new IllegalArgumentException("a derivation names the rule each bound came by");
            }
        }
    }

    /**
     * The measured distribution of the resident surface (PM-WATCH-CLIENT-3): its population, the mean, the median and
     * the maximum of the component byte lengths, the share of the bytes held by the largest components, and the shape
     * the descriptions were measured to have.
     *
     * @param count             the number of measured components, at least one
     * @param mean              the mean byte length
     * @param median            the median byte length
     * @param maximum           the longest measured component, in bytes
     * @param largestShare      the share of the total bytes held by the largest components, above zero and at most one
     * @param maximumLines      the most lines any measured description carries, at least one
     * @param controlCharacters the number of measured descriptions that carry a control character
     */
    @Builder
    public record SurfaceDistribution(int count, double mean, int median, int maximum, double largestShare,
    int maximumLines, int controlCharacters) {

        /** refuses a distribution the measured surface cannot have. */
        public SurfaceDistribution {
            if (count < 1) {
                throw new IllegalArgumentException("a distribution measures at least one component");
            }
            if (median < 1 || maximum < median) {
                throw new IllegalArgumentException("the median lies between one and the maximum");
            }
            if (!Double.isFinite(mean) || mean <= 0 || mean > maximum) {
                throw new IllegalArgumentException("the mean lies above zero and at most the maximum");
            }
            if (!Double.isFinite(largestShare) || largestShare <= 0 || largestShare > 1) {
                throw new IllegalArgumentException("the largest share lies above zero and at most one");
            }
            if (maximumLines < 1) {
                throw new IllegalArgumentException("a measured description has at least one line");
            }
            if (controlCharacters < 0 || controlCharacters > count) {
                throw new IllegalArgumentException("the control-character count lies in the population");
            }
        }
    }

    /** What checking one description returns. The set is closed. */
    public sealed interface DescriptionVerdict
            permits DescriptionVerdict.Accepted, DescriptionVerdict.Refused {

        /** The description lies within its bounds. */
        record Accepted() implements DescriptionVerdict {
        }

        /**
         * The description is outside its bound.
         *
         * @param reason why the description is refused
         */
        record Refused(Reason reason) implements DescriptionVerdict {

            /** refuses an absent reason. */
            public Refused {
                Objects.requireNonNull(reason, "reason");
            }
        }

        /** Why a description is refused. The set is closed, and its code travels in a representation. */
        enum Reason {

            /** The description is shorter than its bound admits. */
            TOO_SHORT("too_short"),
            /** The description is longer than its bound admits. */
            TOO_LONG("too_long"),
            /** The description carries more lines than its shape bound admits. */
            MULTIPLE_LINES("multiple_lines"),
            /** The description carries a control character. */
            CONTROL_CHARACTER("control_character");

            private final String code;

            Reason(String code) {
                this.code = code;
            }

            /** @return the code of the reason in a representation */
            public String code() {
                return code;
            }
        }
    }
}
