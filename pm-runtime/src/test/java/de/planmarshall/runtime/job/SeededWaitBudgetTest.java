/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.TreeMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.store.AtomicStoreFile;
import de.planmarshall.core.store.BuildTimings.Residue;
import de.planmarshall.core.store.BuildTimingsStore;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.job.SeededWaitBudget.WaitKind;
import de.planmarshall.runtime.lock.FileLockManager;

/**
 * The seeded expected duration of a wait (Job Runtime § Adaptive Timeout Learning, Seeded Wait Budgets): the learned
 * figure of the CI key wins, the operator budget of the key seeds it when no learned figure exists, and the compiled
 * fallback {@value SeededWaitBudget#COMPILED_FALLBACK_SECONDS} seeds it without either; a review-bot wait has no
 * expected duration at all (matched control). Every case is read through the stores, so the order is pinned on the
 * source the CI wait would use.
 * <p>
 * Contract literals that stay: the CI key and the compiled fallback, and the value the review-bot wait answers with
 * (none). The learned and operator budgets, the project id and the observation instant are generated.
 */
@EnableGeneratorController
@DisplayName("Seeded wait budget")
class SeededWaitBudgetTest {

    /** The budget key of a CI wait: the operation key of the contract operation {@code checks}. */
    private static final String KEY = "ci:checks";

    @TempDir
    Path base;

    private BuildTimingsStore store;
    private Instant observedAt;

    @BeforeEach
    void createStore() {
        var lockManager = new FileLockManager(_ -> {
        });
        var project = CoreGenerators.projectEnrolments().next().projectId();
        observedAt = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        store = new BuildTimingsStore(
                new AtomicStoreFile(base.resolve("build-timings.json"), LockKey.buildTimings(base, project)),
                lockManager);
    }

    /** @return an enrolment whose operator budget for the CI key is that many seconds */
    private ProjectEnrolment enrolmentWithBudget(long seconds) {
        var budgets = new TreeMap<String, Long>();
        budgets.put(KEY, seconds);
        return CoreGenerators.projectEnrolments().next().toBuilder().commandBudgets(budgets).build();
    }

    @Test
    @DisplayName("the learned figure of the CI key wins over the operator budget")
    void learnedFigureWins() {
        var learned = Generators.longs(1000, 3000).next();
        var operator = Generators.longs(100, 999).next();
        store.observe(KEY, Duration.ofSeconds(learned), Residue.CLEAN, observedAt);

        var expected = SeededWaitBudget.expectedDuration(WaitKind.CI, KEY, store, enrolmentWithBudget(operator));

        assertAll(
                () -> assertEquals(Optional.of(Duration.ofSeconds(learned)), expected,
                        "the learned figure seeds the wait"),
                () -> assertTrue(expected.orElseThrow().isPositive(), "the figure is a positive duration"));
    }

    @Test
    @DisplayName("the operator budget seeds the wait when no learned figure exists")
    void operatorBudgetSeeds() {
        var operator = Generators.longs(100, 3000).next();

        var expected = SeededWaitBudget.expectedDuration(WaitKind.CI, KEY, store, enrolmentWithBudget(operator));

        assertEquals(Optional.of(Duration.ofSeconds(operator)), expected, "the operator budget seeds the wait");
    }

    @Test
    @DisplayName("the compiled fallback seeds the wait without either figure")
    void compiledFallbackSeeds() {
        var enrolment = CoreGenerators.projectEnrolments().next().toBuilder()
                .commandBudgets(new TreeMap<>()).build();

        var expected = SeededWaitBudget.expectedDuration(WaitKind.CI, KEY, store, enrolment);

        assertEquals(Optional.of(Duration.ofSeconds(3600)), expected,
                "the compiled fallback of 3600 seeds the wait");
    }

    @Test
    @DisplayName("a review-bot wait has no expected duration, even with both figures present")
    void reviewBotWaitHasNoExpectedDuration() {
        var learned = Generators.longs(1000, 3000).next();
        var operator = Generators.longs(100, 999).next();
        store.observe(KEY, Duration.ofSeconds(learned), Residue.CLEAN, observedAt);

        var expected = SeededWaitBudget.expectedDuration(WaitKind.REVIEW_BOT, KEY, store,
                enrolmentWithBudget(operator));

        assertEquals(Optional.empty(), expected, "a review-bot wait is never seeded");
    }

    @Test
    @DisplayName("the pure expected duration answers empty for a review-bot wait")
    void pureReviewBotWaitHasNoExpectedDuration() {
        var learned = Generators.longs(1000, 3000).next();
        var operator = Generators.longs(100, 999).next();
        var expected = SeededWaitBudget.expectedDuration(WaitKind.REVIEW_BOT, learned, operator);

        assertEquals(Optional.empty(), expected, "a pure review-bot wait is never seeded");
    }

    @Test
    @DisplayName("refuses a figure below one second")
    void refusesAShortFigure() {
        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> SeededWaitBudget.expectedDuration(WaitKind.CI, 0L, null),
                        "a learned figure of zero is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> SeededWaitBudget.expectedDuration(WaitKind.CI, null, 0L),
                        "an operator budget of zero is refused"));
    }
}
