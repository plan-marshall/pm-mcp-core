/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.envelope;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.config.CompiledDefaults;
import de.planmarshall.workflow.envelope.EnvelopeBudget.Resolution;
import de.planmarshall.workflow.envelope.EnvelopeBudget.Source;

/**
 * The resolution of the per-envelope budget: the precedence of its sources, the cap of the fallbacks at the
 * long-context threshold and the flag on kept values above it.
 *
 * @since 0.1
 */
@EnableGeneratorController
@DisplayName("EnvelopeBudget")
class EnvelopeBudgetTest {

    /** The compiled fallback of the specification, a contract value. */
    private static final long COMPILED_FALLBACK = 400_000L;

    private static long tokens() {
        return Generators.longs(1, 2_000_000).next();
    }

    private static long above(long threshold) {
        return threshold + Generators.longs(1, 1_000_000).next();
    }

    private static long atMost(long threshold) {
        return Generators.longs(1, threshold).next();
    }

    private static void assertResolution(Resolution resolution, long tokens, Source source, boolean capped,
            boolean aboveThreshold) {
        assertAll("The resolved budget is as expected",
                () -> assertEquals(tokens, resolution.tokens(), "The budget has the expected tokens"),
                () -> assertEquals(source, resolution.source(), "The budget comes from the expected source"),
                () -> assertEquals(capped, resolution.capped(), "The budget is capped only where expected"),
                () -> assertEquals(aboveThreshold, resolution.aboveThreshold(),
                        "The above-threshold flag is as expected"));
    }

    @Nested
    @DisplayName("the precedence")
    class Precedence {

        @Test
        @DisplayName("takes the operator value over the role and the profile")
        void takesTheOperatorValue() {
            long operator = tokens();

            var resolution = EnvelopeBudget.resolve(operator, tokens(), tokens(), null);

            assertResolution(resolution, operator, Source.OPERATOR, false, false);
        }

        @Test
        @DisplayName("takes the role value over the profile without an operator value")
        void takesTheRoleValue() {
            long role = tokens();

            var resolution = EnvelopeBudget.resolve(null, role, tokens(), null);

            assertResolution(resolution, role, Source.ROLE, false, false);
        }

        @Test
        @DisplayName("takes the profile value over the compiled fallback without operator and role")
        void takesTheProfileValue() {
            long profile = tokens();

            var resolution = EnvelopeBudget.resolve(null, null, profile, null);

            assertResolution(resolution, profile, Source.PROFILE, false, false);
        }

        @Test
        @DisplayName("the compiled fallback equals the compiled default table row")
        void compiledFallbackEqualsTheTableRow() {
            var row = CompiledDefaults.valueOf("local-config.envelope_budget_tokens").orElseThrow();

            assertEquals(EnvelopeBudget.COMPILED_FALLBACK_TOKENS, row.integerValue().orElseThrow(),
                    "The compiled fallback should equal the table row");
        }

        @Test
        @DisplayName("falls back to the compiled 400 000 tokens, contract value")
        void fallsBackToTheCompiledValue() {
            var resolution = EnvelopeBudget.resolve(null, null, null, null);

            assertAll("The compiled fallback",
                    () -> assertEquals(COMPILED_FALLBACK, EnvelopeBudget.COMPILED_FALLBACK_TOKENS,
                            "The compiled fallback is 400 000 tokens"),
                    () -> assertResolution(resolution, COMPILED_FALLBACK, Source.COMPILED, false, false));
        }
    }

    @Nested
    @DisplayName("the cap of the fallbacks")
    class Cap {

        @Test
        @DisplayName("caps a profile value above the threshold at the threshold")
        void capsTheProfileValue() {
            long threshold = tokens();

            var resolution = EnvelopeBudget.resolve(null, null, above(threshold), threshold);

            assertResolution(resolution, threshold, Source.PROFILE, true, false);
        }

        @Test
        @DisplayName("keeps a profile value up to the threshold")
        void keepsTheProfileValueUpToTheThreshold() {
            long threshold = tokens();
            long profile = atMost(threshold);

            var resolution = EnvelopeBudget.resolve(null, null, profile, threshold);

            assertResolution(resolution, profile, Source.PROFILE, false, false);
        }

        @Test
        @DisplayName("caps the compiled fallback at a threshold below it")
        void capsTheCompiledFallback() {
            long threshold = Generators.longs(1, COMPILED_FALLBACK - 1).next();

            var resolution = EnvelopeBudget.resolve(null, null, null, threshold);

            assertResolution(resolution, threshold, Source.COMPILED, true, false);
        }

        @Test
        @DisplayName("keeps the compiled fallback at a threshold not below it")
        void keepsTheCompiledFallback() {
            long threshold = COMPILED_FALLBACK + Generators.longs(0, 1_000_000).next();

            var resolution = EnvelopeBudget.resolve(null, null, null, threshold);

            assertResolution(resolution, COMPILED_FALLBACK, Source.COMPILED, false, false);
        }
    }

    @Nested
    @DisplayName("the exact equality at the threshold")
    class ExactEquality {

        /** A deterministic threshold and budget of the schema's range, a contract value of the cases below. */
        private static final long EQUAL = 400_000L;

        @Test
        @DisplayName("an operator and a role value equal to the threshold are kept and not flagged")
        void keptValuesAtTheThresholdNotFlagged() {
            var operator = EnvelopeBudget.resolve(EQUAL, null, null, EQUAL);
            var role = EnvelopeBudget.resolve(null, EQUAL, null, EQUAL);

            assertAll("Values equal to the threshold",
                    () -> assertResolution(operator, EQUAL, Source.OPERATOR, false, false),
                    () -> assertResolution(role, EQUAL, Source.ROLE, false, false));
        }

        @Test
        @DisplayName("a profile value and the compiled fallback equal to the threshold are not capped")
        void fallbacksAtTheThresholdNotCapped() {
            var profile = EnvelopeBudget.resolve(null, null, EQUAL, EQUAL);
            var compiled = EnvelopeBudget.resolve(null, null, null, EQUAL);

            assertAll("Fallbacks equal to the threshold",
                    () -> assertResolution(profile, EQUAL, Source.PROFILE, false, false),
                    () -> assertResolution(compiled, COMPILED_FALLBACK, Source.COMPILED, false, false));
        }
    }

    @Nested
    @DisplayName("the values above the threshold")
    class AboveThreshold {

        @Test
        @DisplayName("keeps an operator value above the threshold and flags it")
        void keepsAndFlagsTheOperatorValue() {
            long threshold = tokens();
            long operator = above(threshold);

            var resolution = EnvelopeBudget.resolve(operator, null, null, threshold);

            assertResolution(resolution, operator, Source.OPERATOR, false, true);
        }

        @Test
        @DisplayName("keeps a role value above the threshold and flags it")
        void keepsAndFlagsTheRoleValue() {
            long threshold = tokens();
            long role = above(threshold);

            var resolution = EnvelopeBudget.resolve(null, role, null, threshold);

            assertResolution(resolution, role, Source.ROLE, false, true);
        }

        @Test
        @DisplayName("does not flag an operator or role value up to the threshold")
        void doesNotFlagAValueUpToTheThreshold() {
            long threshold = tokens();

            var operator = EnvelopeBudget.resolve(atMost(threshold), null, null, threshold);
            var role = EnvelopeBudget.resolve(null, atMost(threshold), null, threshold);

            assertAll("Values up to the threshold",
                    () -> assertFalse(operator.aboveThreshold(), "An operator value in range is not flagged"),
                    () -> assertFalse(role.aboveThreshold(), "A role value in range is not flagged"));
        }

        @Test
        @DisplayName("neither caps nor flags any value without a threshold")
        void neitherCapsNorFlagsWithoutAThreshold() {
            long large = above(COMPILED_FALLBACK);

            var operator = EnvelopeBudget.resolve(large, null, null, null);
            var profile = EnvelopeBudget.resolve(null, null, large, null);

            assertAll("Values without a threshold",
                    () -> assertResolution(operator, large, Source.OPERATOR, false, false),
                    () -> assertResolution(profile, large, Source.PROFILE, false, false));
        }
    }

    @Nested
    @DisplayName("the refusal")
    class Refusal {

        /**
         * Resolves with {@code value} given for the chosen input alone and expects the refusal. The four arguments are
         * computed before the lambda, so the lambda holds the single call that may throw.
         *
         * @param input the input that receives the value: {@code operator}, {@code role}, {@code profile} or
         *              {@code threshold}
         * @param value the value given for that input
         * @return the refusal
         */
        private static IllegalArgumentException refusalOf(String input, long value) {
            Long operator = "operator".equals(input) ? value : null;
            Long role = "role".equals(input) ? value : null;
            Long profile = "profile".equals(input) ? value : null;
            Long threshold = "threshold".equals(input) ? value : null;

            return assertThrows(IllegalArgumentException.class,
                    () -> EnvelopeBudget.resolve(operator, role, profile, threshold),
                    "A value of zero or less is refused");
        }

        @ParameterizedTest
        @ValueSource(strings = {"operator", "role", "profile", "threshold"})
        @DisplayName("refuses a given negative value")
        void refusesANegativeValue(String input) {
            long negative = -Generators.longs(1, 1_000_000).next();

            var thrown = refusalOf(input, negative);

            assertTrue(thrown.getMessage().contains(String.valueOf(negative)),
                    "The refusal names the refused value");
        }

        @ParameterizedTest
        @ValueSource(strings = {"operator", "role", "profile", "threshold"})
        @DisplayName("refuses zero, the positivity boundary (contract literal 0)")
        void refusesZero(String input) {
            // 0 is the contract: the boundary below the smallest positive value
            var thrown = refusalOf(input, 0L);

            assertTrue(thrown.getMessage().contains("0"), "The refusal names the refused zero");
        }
    }
}
