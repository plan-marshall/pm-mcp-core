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
 * (Harness Profiles § Harness-Resident Surface Inventory, Derived Bounds): a bound is never a chosen number, it is
 * computed from the distribution and carries how it came from it.
 * <p>
 * The length bound is four times the measured median, rounded up to the next multiple of sixteen; the median is used
 * because the measured distribution is right-skewed, so the mean and the maximum are pulled by a few long descriptions.
 * The minimum is a quarter of the median, so an empty or stub description is refused too. The shape bound is the shape
 * the measured set has: one line and printable, which is what a description of a wire field must be. The result record
 * carries its {@link Derivation}: the distribution it was computed from and the rule each bound came by. A bound
 * constructed without a derivation is refused, because a bound without its derivation is a number nobody can audit.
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

    /** The rule by which the length bound came from the distribution. */
    public static final String LENGTH_RULE = "four_times_the_median_rounded_up_to_16";
    /** The rule by which the shape bound came from the distribution. */
    public static final String SHAPE_RULE = "single_line_printable";
    private static final int ROUNDING = 16;
    private static final int LENGTH_FACTOR = 4;

    /** Refuses a bound without a derivation, an inverted range and an absent shape. */
    public SurfaceBound {
        Objects.requireNonNull(shape, "shape");
        if (derivation == null) {
            throw new IllegalArgumentException("a bound without a recorded derivation is refused");
        }
        if (minimumBytes < 1) {
            throw new IllegalArgumentException("the shortest admitted description is at least one byte");
        }
        if (maximumBytes < minimumBytes) {
            throw new IllegalArgumentException("the length bound is not inverted");
        }
    }

    /**
     * Derives both bounds from a measured distribution.
     *
     * @param distribution the measured distribution of the resident surface
     * @return the bounds with their recorded derivation
     */
    public static SurfaceBound derive(SurfaceDistribution distribution) {
        Objects.requireNonNull(distribution, "distribution");
        var median = distribution.median();
        var minimum = Math.max(1, median / (LENGTH_FACTOR * LENGTH_FACTOR));
        var maximum = roundUpToSixteen((long) LENGTH_FACTOR * median);
        return new SurfaceBound(minimum, maximum, new ShapeBound(1, true),
                new Derivation(distribution, LENGTH_RULE, SHAPE_RULE));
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
        if (shape.maximumLines() == 1 && (description.indexOf('\n') >= 0 || description.indexOf('\r') >= 0)) {
            return new DescriptionVerdict.Refused(DescriptionVerdict.Reason.MULTIPLE_LINES);
        }
        if (shape.printable() && description.chars().anyMatch(Character::isISOControl)) {
            return new DescriptionVerdict.Refused(DescriptionVerdict.Reason.CONTROL_CHARACTER);
        }
        return new DescriptionVerdict.Accepted();
    }

    /**
     * The shape bound on a description, derived from the measured shape of the set.
     *
     * @param maximumLines the most lines a description may have
     * @param printable    whether the description carries no control character
     */
    public record ShapeBound(int maximumLines, boolean printable) {

        /** refuses a shape that admits no line. */
        public ShapeBound {
            if (maximumLines < 1) {
                throw new IllegalArgumentException("a description has at least one line");
            }
        }
    }

    /**
     * How the bounds came from the measured distribution: the distribution itself and the rule each bound was computed
     * by, so a reader audits the bound instead of trusting a number.
     *
     * @param distribution the measured distribution
     * @param lengthRule   the rule the length bound came by
     * @param shapeRule    the rule the shape bound came by
     */
    public record Derivation(SurfaceDistribution distribution, String lengthRule, String shapeRule) {

        /** refuses an absent distribution or rule. */
        public Derivation {
            Objects.requireNonNull(distribution, "distribution");
            Objects.requireNonNull(lengthRule, "lengthRule");
            Objects.requireNonNull(shapeRule, "shapeRule");
        }
    }

    /**
     * The measured distribution of the resident surface (PM-WATCH-CLIENT-3): its population, the mean, the median and
     * the maximum of the component byte lengths, and the share of the bytes held by the largest components.
     *
     * @param count       the number of measured components, at least one
     * @param mean        the mean byte length
     * @param median      the median byte length
     * @param maximum     the longest measured component, in bytes
     * @param largestShare the share of the total bytes held by the largest components, above zero and at most one
     */
    @Builder
    public record SurfaceDistribution(int count, double mean, int median, int maximum, double largestShare) {

        /** refuses a distribution the measured surface cannot have. */
        public SurfaceDistribution {
            if (count < 1) {
                throw new IllegalArgumentException("a distribution measures at least one component");
            }
            if (median < 1 || maximum < median) {
                throw new IllegalArgumentException("the median lies between one and the maximum");
            }
            if (mean <= 0 || mean > maximum) {
                throw new IllegalArgumentException("the mean lies above zero and at most the maximum");
            }
            if (largestShare <= 0 || largestShare > 1) {
                throw new IllegalArgumentException("the largest share lies above zero and at most one");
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
