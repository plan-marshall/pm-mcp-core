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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.store.BuildTimings.Baseline;
import de.planmarshall.core.store.BuildTimings.KeyTimings;
import de.planmarshall.core.store.BuildTimings.Residue;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The learned budgets of a project (Store Schemas § Build Timings Store): the max-biased blend of a finished run, the
 * one-shot escalation of a timed-out one, and the store that keeps them.
 */
@EnableGeneratorController
@DisplayName("Build timings")
class BuildTimingsStoreTest {

    private static final String KEY = "llm:writer";

    @TempDir
    Path base;

    private Path file;
    private BuildTimingsStore store;
    private Instant observedAt;
    /** The store scope: a generated slug no assertion compares. */
    private String project;

    @BeforeEach
    void createStore() {
        observedAt = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        project = "project-" + CoreGenerators.lowerCaseWords(3, 10).next();
        file = base.resolve("build-timings.json");
        store = new BuildTimingsStore(
                new AtomicStoreFile(file, LockKey.buildTimings(base, project)), new RecordingLockManager());
    }

    private KeyTimings observe(long seconds) {
        return store.observe(KEY, Duration.ofSeconds(seconds), Residue.CLEAN, observedAt);
    }

    @Test
    @DisplayName("a hyphenated build-system budget key is observed under its own key")
    void hyphenatedBudgetKey() {
        var timings = store.observe("mvnd-tool:compile", Duration.ofSeconds(45), Residue.CLEAN, observedAt);

        assertEquals(new Baseline(45L, 1), timings.clean(),
                "The hyphenated key's observation is stored");
    }

    @Nested
    @DisplayName("a finished run")
    class FinishedRun {

        @Test
        @DisplayName("is stored raw as the first observation of its baseline")
        void firstObservation() {
            var timings = observe(120);

            assertAll("The first observation seeds the clean baseline",
                    () -> assertEquals(new Baseline(120L, 1), timings.clean(),
                            "The clean baseline is the raw first run"),
                    () -> assertEquals(Baseline.empty(), timings.poisoned(),
                            "The poisoned baseline is still empty"),
                    () -> assertEquals(Baseline.empty(), timings.cold(),
                            "The cold baseline is still empty"),
                    () -> assertEquals(observedAt, timings.lastObservedAt(),
                            "The observation instant is recorded"),
                    () -> assertNull(timings.escalationSeconds(),
                            "No escalation is set by a finished run"));
        }

        @Test
        @DisplayName("feeds the max-biased blend floor(0.8 * max + 0.2 * min) into its own baseline only")
        void blend() {
            observe(120);
            var timings = observe(200);

            assertAll("The blend feeds the clean baseline only",
                    () -> assertEquals(new Baseline(184L, 2), timings.clean(),
                            "The blend floors 0.8 times the maximum"),
                    () -> assertEquals(Baseline.empty(), timings.poisoned(),
                            "The poisoned baseline is untouched"));

            var poisoned = store.observe(KEY, Duration.ofSeconds(900), Residue.POISONED, observedAt);

            assertAll("A poisoned run feeds the poisoned baseline only",
                    () -> assertEquals(new Baseline(184L, 2), poisoned.clean(),
                            "The clean baseline is untouched"),
                    () -> assertEquals(new Baseline(900L, 1), poisoned.poisoned(),
                            "The poisoned baseline is the raw first run"));
        }

        @Test
        @DisplayName("clears the one-shot escalation")
        void clearsEscalation() {
            var escalated = store.escalate(KEY, 300, 1800);
            assertAll("An escalation sets the one-shot budget",
                    () -> assertEquals(600L, escalated.escalationSeconds(),
                            "The escalation is twice the timed-out budget"),
                    () -> assertEquals(Baseline.empty(), escalated.clean(),
                            "An escalation never feeds a baseline"));

            var timings = observe(120);

            assertAll("A finished run clears the one-shot escalation",
                    () -> assertNull(timings.escalationSeconds(),
                            "The escalation is cleared"),
                    () -> assertEquals(new Baseline(120L, 1), timings.clean(),
                            "The clean baseline takes the finished run"));
        }

        @Test
        @DisplayName("clears the one-shot escalation without feeding a baseline")
        void clearsEscalationWithoutFeeding() {
            store.escalate(KEY, 300, 1800);

            var cleared = store.clearEscalation(KEY).orElseThrow();

            assertAll(
                    () -> assertNull(cleared.escalationSeconds(), "The escalation is cleared"),
                    () -> assertEquals(Baseline.empty(), cleared.clean(), "No baseline is fed by a clear"),
                    () -> assertNull(cleared.lastObservedAt(), "No observation instant is written"));
        }

        @Test
        @DisplayName("leaves a key that owes no escalation untouched")
        void leavesAKeyWithoutEscalationUntouched() {
            assertAll(
                    () -> assertTrue(store.clearEscalation(KEY).isEmpty(),
                            "A key without an escalation owes no clear"),
                    () -> assertTrue(store.timings(KEY).isEmpty(),
                            "The store gains no entry for the key"));
        }
    }

    @Nested
    @DisplayName("a timed-out run")
    class TimedOutRun {

        @Test
        @DisplayName("sets E = max(t, min(2 * t, C)) and never feeds a baseline")
        void escalation() {
            observe(100);

            var capped = store.escalate(KEY, 1200, 1800);

            assertAll("The escalation doubles the budget up to the ceiling",
                    () -> assertEquals(1800L, capped.escalationSeconds(),
                            "the doubled budget is capped at the ceiling"),
                    () -> assertEquals(new Baseline(100L, 1), capped.clean(), "a timeout never feeds L"));

            var belowTheCap = store.escalate(KEY, 300, 1800);
            assertEquals(600L, belowTheCap.escalationSeconds(),
                    "Twice the timed-out budget stays below the cap");
        }

        @Test
        @DisplayName("a budget above the cap stays its own escalation, and 2t is capped at C")
        void escalationAboveTheCap() {
            var aboveTheCap = store.escalate(KEY, 2000, 1800);
            var halfTheCap = store.escalate(KEY, 900, 1800);
            var justAboveHalf = store.escalate(KEY, 901, 1800);

            assertAll("The escalation is capped at the ceiling",
                    () -> assertEquals(2000L, aboveTheCap.escalationSeconds(),
                            "A budget above the cap is its own escalation"),
                    () -> assertEquals(1800L, halfTheCap.escalationSeconds(),
                            "Twice the budget is capped at the ceiling"),
                    () -> assertEquals(1800L, justAboveHalf.escalationSeconds(),
                            "A doubled budget above half is capped"));
        }
    }

    @Nested
    @DisplayName("the store")
    class Store {

        @Test
        @DisplayName("reads back what it wrote, and a second instance sees it")
        void roundTrip() {
            observe(120);

            var restarted = new BuildTimingsStore(
                    new AtomicStoreFile(file, LockKey.buildTimings(base, project)),
                    new RecordingLockManager());

            assertAll("A restarted store reads what was written",
                    () -> assertEquals(store.snapshot(), restarted.snapshot(),
                            "The snapshot is read back from the file"),
                    () -> assertTrue(restarted.timings(KEY).isPresent(),
                            "The key is present after the restart"),
                    () -> assertEquals(new Baseline(120L, 1), restarted.timings(KEY).orElseThrow().clean(),
                            "The clean baseline is read back"));
        }

        @Test
        @DisplayName("refuses a document in another format version and leaves it byte-identical")
        void newerFormat() throws Exception {
            Files.writeString(file, "{\"format_version\":2,\"keys\":{}}");

            assertThrows(StoreRefusal.class, () -> store.snapshot(),
                    "Another format version is refused");
            assertEquals("{\"format_version\":2,\"keys\":{}}", Files.readString(file),
                    "The refused document is left byte-identical");
        }

        @Test
        @DisplayName("refuses a baseline whose observations and value disagree")
        void inconsistentBaseline() throws Exception {
            Files.writeString(file, """
                    {"format_version":1,"keys":{"llm:writer":{"clean":{"learned_seconds":null,"observations":3},
                     "poisoned":{"learned_seconds":null,"observations":0},
                     "cold":{"learned_seconds":null,"observations":0},"escalation_seconds":null,
                     "last_observed_at":null}}}""");

            assertThrows(StoreRefusal.class, () -> store.snapshot(),
                    "A baseline whose count and value disagree is refused");
        }

        @Test
        @DisplayName("refuses a baseline with a negative count")
        void negativeObservations() throws Exception {
            Files.writeString(file, """
                    {"format_version":1,"keys":{"llm:writer":{"clean":{"learned_seconds":5,"observations":-1},
                     "poisoned":{"learned_seconds":null,"observations":0},
                     "cold":{"learned_seconds":null,"observations":0},"escalation_seconds":null,
                     "last_observed_at":null}}}""");

            assertThrows(StoreRefusal.class, () -> store.snapshot(),
                    "A baseline with a negative observation count is refused");
        }
    }
}
