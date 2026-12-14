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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * The derived-bound contract (Harness Profiles § Harness-Resident Surface Inventory, Derived Bounds): the length bound
 * and the shape bound come from the measured distribution and carry their derivation, a bound without one is refused,
 * and the pure check refuses a description over its bound and accepts one under it.
 * <p>
 * The distribution's byte figures are the PM-WATCH-CLIENT-3 fixture (157 components, mean 174, median 119, maximum 721,
 * largest share 0.184), which the test names as the contract; the descriptions are constructed to the bound's own byte
 * lengths, never taken from the product.
 */
@EnableGeneratorController
@DisplayName("SurfaceBound")
class SurfaceBoundTest {

    private static final SurfaceBound.SurfaceDistribution MEASURED = new SurfaceBound.SurfaceDistribution(157, 174,
            119, 721, 0.184, 1, 0);
    private static final int MEASURED_MINIMUM = 29;
    private static final int MEASURED_MAXIMUM = 480;

    @Test
    @DisplayName("the length bound is four times the median rounded up to sixteen")
    void derivesTheLengthBoundFromTheMedian() {
        var bound = SurfaceBound.derive(MEASURED);

        assertAll(
                () -> assertEquals(MEASURED_MINIMUM, bound.minimumBytes(), "the minimum is a quarter of the median"),
                () -> assertEquals(MEASURED_MAXIMUM, bound.maximumBytes(), "the maximum rounds four medians up"));
    }

    @Test
    @DisplayName("the shape bound comes from the measured shape of the set")
    void derivesTheShapeBoundFromTheDistribution() {
        var oneLine = SurfaceBound.derive(MEASURED);
        var twoLines = SurfaceBound.derive(new SurfaceBound.SurfaceDistribution(157, 174, 119, 721, 0.184, 2, 0));
        var unprintable = SurfaceBound.derive(new SurfaceBound.SurfaceDistribution(157, 174, 119, 721, 0.184, 1, 1));

        assertAll(
                () -> assertEquals(1, oneLine.shape().maximumLines(), "a single-line set yields a one-line bound"),
                () -> assertTrue(oneLine.shape().printable(), "a clean set yields a printable bound"),
                () -> assertEquals(2, twoLines.shape().maximumLines(), "a two-line set yields a two-line bound"),
                () -> assertFalse(unprintable.shape().printable(), "a control character makes it unprintable"));
    }

    @Test
    @DisplayName("the bound carries the distribution and the rule it came by")
    void recordsTheDerivation() {
        var bound = SurfaceBound.derive(MEASURED);

        assertAll(
                () -> assertEquals(MEASURED, bound.derivation().distribution(),
                        "the derivation carries the measured set"),
                () -> assertEquals(SurfaceBound.LENGTH_RULE, bound.derivation().lengthRule(),
                        "the derivation names the length rule"),
                () -> assertEquals(SurfaceBound.SHAPE_RULE, bound.derivation().shapeRule(),
                        "the derivation names the shape rule"));
    }

    @Test
    @DisplayName("a bound handed in without its derivation is refused")
    void refusesABoundWithoutItsDerivation() {
        var shape = new SurfaceBound.ShapeBound(1, true);

        var thrown = assertThrows(IllegalArgumentException.class,
                () -> new SurfaceBound(1, 10, shape, null), "a bound without a derivation is refused");

        assertEquals("a bound without a recorded derivation is refused", thrown.getMessage(),
                "the refusal names the missing derivation");
    }

    @Test
    @DisplayName("a derivation with a blank rule is refused")
    void refusesADerivationWithABlankRule() {
        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new SurfaceBound.Derivation(MEASURED, "", SurfaceBound.SHAPE_RULE),
                        "a blank length rule is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new SurfaceBound.Derivation(MEASURED, SurfaceBound.LENGTH_RULE, " "),
                        "a blank shape rule is refused"));
    }

    @Test
    @DisplayName("a description over its bound is refused and one under it is accepted")
    void checksAgainstTheDerivedBound() {
        var bound = SurfaceBound.derive(MEASURED);
        var over = "a".repeat(MEASURED_MAXIMUM + 1);
        var atMaximum = "a".repeat(MEASURED_MAXIMUM);
        var atMinimum = "a".repeat(MEASURED_MINIMUM);
        var under = "a".repeat(MEASURED_MINIMUM - 1);

        assertAll(
                () -> assertEquals(SurfaceBound.DescriptionVerdict.Reason.TOO_LONG, refused(bound, over).reason(),
                        "a description over the bound is refused"),
                () -> assertInstanceOf(SurfaceBound.DescriptionVerdict.Accepted.class, bound.check(atMaximum),
                        "a description at the bound is accepted"),
                () -> assertInstanceOf(SurfaceBound.DescriptionVerdict.Accepted.class, bound.check(atMinimum),
                        "a description at the minimum is accepted"),
                () -> assertEquals(SurfaceBound.DescriptionVerdict.Reason.TOO_SHORT, refused(bound, under).reason(),
                        "a description under the minimum is refused"));
    }

    @Test
    @DisplayName("the shape bound refuses more than one line")
    void refusesMoreThanOneLine() {
        var bound = SurfaceBound.derive(MEASURED);
        var twoLines = "first line of text\nsecond line of text";

        assertEquals(SurfaceBound.DescriptionVerdict.Reason.MULTIPLE_LINES, refused(bound, twoLines).reason(),
                "a multi-line description is refused");
    }

    @Test
    @DisplayName("a trailing line terminator exceeds a one-line bound")
    void refusesATrailingLineTerminator() {
        var bound = SurfaceBound.derive(MEASURED);
        var trailing = "a".repeat(MEASURED_MINIMUM) + "\n";

        assertEquals(SurfaceBound.DescriptionVerdict.Reason.MULTIPLE_LINES, refused(bound, trailing).reason(),
                "a trailing terminator is a second line");
    }

    @Test
    @DisplayName("a two-line description is accepted where the measured shape admits two lines")
    void acceptsTwoLinesWithinTheMeasuredShape() {
        var bound = SurfaceBound.derive(new SurfaceBound.SurfaceDistribution(157, 174, 119, 721, 0.184, 2, 0));

        assertInstanceOf(SurfaceBound.DescriptionVerdict.Accepted.class,
                bound.check("first line of text\nsecond line of text"),
                "the two-line bound admits a two-line description");
    }

    @Test
    @DisplayName("the shape bound refuses a control character")
    void refusesAControlCharacter() {
        var bound = SurfaceBound.derive(MEASURED);
        var tabbed = "a\t" + "a".repeat(40);

        assertEquals(SurfaceBound.DescriptionVerdict.Reason.CONTROL_CHARACTER, refused(bound, tabbed).reason(),
                "a control character is refused");
    }

    @Test
    @DisplayName("every fixture description at the bound is accepted")
    void acceptsTheFixtureSetAtTheBound() {
        var bound = SurfaceBound.derive(MEASURED);
        var checks = new ArrayList<Executable>();
        for (var length : fixtureLengths()) {
            checks.add(() -> assertInstanceOf(SurfaceBound.DescriptionVerdict.Accepted.class,
                    bound.check("a".repeat(length)), "a fixture description at the bound is accepted"));
        }
        assertAll(checks);
    }

    @Test
    @DisplayName("a distribution the measured surface cannot have is refused")
    void refusesAnImpossibleDistribution() {
        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new SurfaceBound.SurfaceDistribution(0, 1, 1, 1, 0.5, 1, 0), "an empty set is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new SurfaceBound.SurfaceDistribution(1, 2, 5, 4, 0.5, 1, 0),
                        "a median above the maximum is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new SurfaceBound.SurfaceDistribution(1, 1, 1, 1, 0, 1, 0), "a zero share is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new SurfaceBound.SurfaceDistribution(1, 1, 1, 1, 0.5, 0, 0), "a zero line is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new SurfaceBound.SurfaceDistribution(1, 1, 1, 1, 0.5, 1, 2),
                        "a control count above the population is refused"));
    }

    private static SurfaceBound.DescriptionVerdict.Refused refused(SurfaceBound bound, String description) {
        return assertInstanceOf(SurfaceBound.DescriptionVerdict.Refused.class, bound.check(description),
                "the description is refused");
    }

    private static List<Integer> fixtureLengths() {
        var lengths = new ArrayList<Integer>();
        for (var index = 0; index < 8; index++) {
            lengths.add(Generators.integers(MEASURED_MINIMUM, MEASURED_MAXIMUM).next());
        }
        return List.copyOf(lengths);
    }
}
