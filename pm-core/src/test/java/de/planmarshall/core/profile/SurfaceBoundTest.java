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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.testing.generators.CoreGenerators;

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

    private static DescriptionShapeRule rule() {
        return DescriptionShapeRule.of(Set.of(CoreGenerators.lowerCaseWords(3, 12).next()),
                Set.of(CoreGenerators.lowerCaseWords(3, 12).next()));
    }

    @Test
    @DisplayName("the length bound is four times the median rounded up to sixteen")
    void derivesTheLengthBoundFromTheMedian() {
        var bound = SurfaceBound.derive(MEASURED, rule());

        assertAll(
                () -> assertEquals(MEASURED_MINIMUM, bound.minimumBytes(), "the minimum is a quarter of the median"),
                () -> assertEquals(MEASURED_MAXIMUM, bound.maximumBytes(), "the maximum rounds four medians up"));
    }

    static Stream<Arguments> shapeVariants() {
        return Stream.of(
                Arguments.of("one line, printable", MEASURED, 1, true),
                Arguments.of("two lines", new SurfaceBound.SurfaceDistribution(157, 174, 119, 721, 0.184, 2, 0),
                        2, true),
                Arguments.of("unprintable", new SurfaceBound.SurfaceDistribution(157, 174, 119, 721, 0.184, 1, 1),
                        1, false));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("shapeVariants")
    @DisplayName("the shape bound comes from the measured shape of the set")
    void derivesTheShapeBoundFromTheDistribution(String label, SurfaceBound.SurfaceDistribution distribution,
            int expectedLines, boolean expectedPrintable) {
        var bound = SurfaceBound.derive(distribution, rule());

        assertAll(
                () -> assertEquals(expectedLines, bound.shape().maximumLines(),
                        "the line bound is the measured maximum lines"),
                () -> assertEquals(expectedPrintable, bound.shape().printable(),
                        "the printable flag matches the measured shape"));
    }

    @Test
    @DisplayName("the bound carries the distribution and the rule it came by")
    void recordsTheDerivation() {
        var rule = rule();
        var bound = SurfaceBound.derive(MEASURED, rule);

        assertAll(
                () -> assertEquals(MEASURED, bound.derivation().distribution(),
                        "the derivation carries the measured set"),
                () -> assertEquals(SurfaceBound.LENGTH_RULE, bound.derivation().lengthRule(),
                        "the derivation names the length rule"),
                () -> assertEquals(SurfaceBound.SHAPE_RULE, bound.derivation().shapeRule(),
                        "the derivation names the shape rule"),
                () -> assertEquals(rule, bound.shape().rule(),
                        "the shape bound carries the naming rule"),
                () -> assertEquals(rule, bound.derivation().rule(),
                        "the derivation carries the naming rule"));
    }

    @Test
    @DisplayName("a shape bound or derivation without a naming rule is refused")
    void refusesARulelessShapeBoundOrDerivation() {
        var rule = rule();

        assertAll(
                () -> assertThrows(NullPointerException.class,
                        () -> new SurfaceBound.ShapeBound(1, true, null),
                        "a shape bound without a naming rule is refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> new SurfaceBound.Derivation(MEASURED, SurfaceBound.LENGTH_RULE,
                                SurfaceBound.SHAPE_RULE, null),
                        "a derivation without a naming rule is refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> SurfaceBound.derive(MEASURED, null),
                        "a derived bound without a naming rule is refused"),
                () -> assertEquals(rule, SurfaceBound.derive(MEASURED, rule).shape().rule(),
                        "a derived bound carries the naming rule"));
    }

    @Test
    @DisplayName("a bound whose shape bound and derivation name different rules is refused")
    void refusesABoundWithTwoNamingRules() {
        var rule = rule();
        var otherRule = rule();
        var shape = new SurfaceBound.ShapeBound(1, true, rule);
        var derivation = new SurfaceBound.Derivation(MEASURED, SurfaceBound.LENGTH_RULE, SurfaceBound.SHAPE_RULE,
                otherRule);

        assertThrows(IllegalArgumentException.class, () -> new SurfaceBound(1, 10, shape, derivation),
                "differing shape and derivation rules are refused");
    }

    @Test
    @DisplayName("a bound handed in without its derivation is refused")
    void refusesABoundWithoutItsDerivation() {
        var shape = new SurfaceBound.ShapeBound(1, true, rule());

        var thrown = assertThrows(IllegalArgumentException.class,
                () -> new SurfaceBound(1, 10, shape, null), "a bound without a derivation is refused");

        assertEquals("a bound without a recorded derivation is refused", thrown.getMessage(),
                "the refusal names the missing derivation");
    }

    @Test
    @DisplayName("a derivation with a blank rule is refused")
    void refusesADerivationWithABlankRule() {
        var rule = rule();

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new SurfaceBound.Derivation(MEASURED, "", SurfaceBound.SHAPE_RULE, rule),
                        "a blank length rule is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new SurfaceBound.Derivation(MEASURED, SurfaceBound.LENGTH_RULE, " ", rule),
                        "a blank shape rule is refused"));
    }

    static Stream<Arguments> boundVerdicts() {
        return Stream.of(
                Arguments.of("over the maximum", "a".repeat(MEASURED_MAXIMUM + 1),
                        new SurfaceBound.DescriptionVerdict.Refused(
                                SurfaceBound.DescriptionVerdict.Reason.TOO_LONG)),
                Arguments.of("at the maximum", "a".repeat(MEASURED_MAXIMUM),
                        new SurfaceBound.DescriptionVerdict.Accepted()),
                Arguments.of("at the minimum", "a".repeat(MEASURED_MINIMUM),
                        new SurfaceBound.DescriptionVerdict.Accepted()),
                Arguments.of("under the minimum", "a".repeat(MEASURED_MINIMUM - 1),
                        new SurfaceBound.DescriptionVerdict.Refused(
                                SurfaceBound.DescriptionVerdict.Reason.TOO_SHORT)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("boundVerdicts")
    @DisplayName("a description over its bound is refused and one under it is accepted")
    void checksAgainstTheDerivedBound(String label, String description, SurfaceBound.DescriptionVerdict expected) {
        var bound = SurfaceBound.derive(MEASURED, rule());

        assertEquals(expected, bound.check(description), "the description verdict matches the bound");
    }

    @Test
    @DisplayName("the distribution's own maximum exceeds the derived bound and is refused")
    void refusesTheDistributionsOwnMaximum() {
        var bound = SurfaceBound.derive(MEASURED, rule());

        assertEquals(SurfaceBound.DescriptionVerdict.Reason.TOO_LONG,
                refused(bound, "a".repeat(MEASURED.maximum())).reason(),
                "the distribution's own maximum is over the derived bound");
    }

    @Test
    @DisplayName("the shape bound refuses more than one line")
    void refusesMoreThanOneLine() {
        var bound = SurfaceBound.derive(MEASURED, rule());
        var twoLines = "first line of text\nsecond line of text";

        assertEquals(SurfaceBound.DescriptionVerdict.Reason.MULTIPLE_LINES, refused(bound, twoLines).reason(),
                "a multi-line description is refused");
    }

    @Test
    @DisplayName("a trailing line terminator exceeds a one-line bound")
    void refusesATrailingLineTerminator() {
        var bound = SurfaceBound.derive(MEASURED, rule());
        var trailing = "a".repeat(MEASURED_MINIMUM) + "\n";

        assertEquals(SurfaceBound.DescriptionVerdict.Reason.MULTIPLE_LINES, refused(bound, trailing).reason(),
                "a trailing terminator is a second line");
    }

    @Test
    @DisplayName("a two-line description is accepted where the measured shape admits two lines")
    void acceptsTwoLinesWithinTheMeasuredShape() {
        var bound = SurfaceBound.derive(new SurfaceBound.SurfaceDistribution(157, 174, 119, 721, 0.184, 2, 0),
                rule());

        assertInstanceOf(SurfaceBound.DescriptionVerdict.Accepted.class,
                bound.check("first line of text\nsecond line of text"),
                "the two-line bound admits a two-line description");
    }

    @Test
    @DisplayName("the shape bound refuses a control character")
    void refusesAControlCharacter() {
        var bound = SurfaceBound.derive(MEASURED, rule());
        var tabbed = "a\t" + "a".repeat(40);

        assertEquals(SurfaceBound.DescriptionVerdict.Reason.CONTROL_CHARACTER, refused(bound, tabbed).reason(),
                "a control character is refused");
    }

    @Test
    @DisplayName("every fixture description at the bound is accepted")
    void acceptsTheFixtureSetAtTheBound() {
        var bound = SurfaceBound.derive(MEASURED, rule());
        var checks = new ArrayList<Executable>();
        for (var length : fixtureLengths()) {
            checks.add(() -> assertInstanceOf(SurfaceBound.DescriptionVerdict.Accepted.class,
                    bound.check("a".repeat(length)), "a fixture description at the bound is accepted"));
        }
        assertAll(checks);
    }

    static Stream<Arguments> impossibleDistributions() {
        return Stream.of(
                Arguments.of("empty set", 0, 1.0, 1, 1, 0.5, 1, 0),
                Arguments.of("median above maximum", 1, 2.0, 5, 4, 0.5, 1, 0),
                Arguments.of("zero share", 1, 1.0, 1, 1, 0.0, 1, 0),
                Arguments.of("zero line", 1, 1.0, 1, 1, 0.5, 0, 0),
                Arguments.of("control count above population", 1, 1.0, 1, 1, 0.5, 1, 2),
                Arguments.of("NaN mean", 1, Double.NaN, 1, 1, 0.5, 1, 0),
                Arguments.of("NaN share", 1, 1.0, 1, 1, Double.NaN, 1, 0));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("impossibleDistributions")
    @DisplayName("a distribution the measured surface cannot have is refused")
    void refusesAnImpossibleDistribution(String label, int count, double mean, int median, int maximum,
            double largestShare, int maximumLines, int controlCharacters) {
        assertThrows(IllegalArgumentException.class,
                () -> new SurfaceBound.SurfaceDistribution(count, mean, median, maximum, largestShare, maximumLines,
                        controlCharacters),
                "the distribution is refused");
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
