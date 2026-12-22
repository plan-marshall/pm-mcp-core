/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.land;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.land.LandingOutcome.Exit;
import de.planmarshall.workflow.land.LandingOutcome.Observation;
import de.planmarshall.workflow.land.LandingOutcome.Observed;

/**
 * The landing outcome: a landing is stamped {@code landed} only from the provider's observed pull-request state, never
 * from a merge command's return value or exit code, and the four observed outcomes map to the exits of
 * {@code epic.landing}.
 */
@EnableGeneratorController
@DisplayName("LandingOutcome")
class LandingOutcomeTest {

    private static final String SHA = "%040x".formatted(Generators.longs().next());

    @Test
    @DisplayName("a merge command that returns success while the observation says open is not landed")
    void commandSuccessWithOpenObservationIsNotLanded() {
        var outcome = LandingOutcome.stamp(true, new Observation(Observed.OPEN, null));

        assertAll("the open observation",
                () -> assertFalse(outcome.landed(), "the open pull request is not landed"),
                () -> assertEquals(Observed.OPEN, outcome.observed(), "the outcome names the observation"),
                () -> assertNull(outcome.exit(), "an open pull request has no terminal exit"));
    }

    @Test
    @DisplayName("a merge command that fails while the observation says merged is landed")
    void observedMergedWinsOverTheCommandResult() {
        var outcome = LandingOutcome.stamp(false, new Observation(Observed.MERGED, SHA));

        assertAll("the merged observation",
                () -> assertTrue(outcome.landed(), "the observed merged pull request is landed"),
                () -> assertEquals(SHA, outcome.mergeCommitSha(), "the landing names the merge commit"),
                () -> assertEquals(Exit.SUCCEEDED, outcome.exit(), "merged maps to succeeded"));
    }

    @Test
    @DisplayName("a merged observation without a merge commit is refused instead of an exit-less outcome")
    void mergedWithoutCommitIsRefused() {
        var observation = new Observation(Observed.MERGED, null);
        var failure = assertThrows(IllegalArgumentException.class, () -> LandingOutcome.stamp(true, observation),
                "a merged observation must name its merge commit");
        assertTrue(failure.getMessage().contains("merge commit"), "the refusal names the missing merge commit");
    }

    @Test
    @DisplayName("a cancelled observation is modelled and fails with the failed exit")
    void cancelledObservationFails() {
        var outcome = LandingOutcome.stamp(true, new Observation(Observed.CANCELLED, null));
        assertAll("the cancelled observation",
                () -> assertFalse(outcome.landed(), "a cancelled landing is not landed"),
                () -> assertEquals(Observed.CANCELLED, outcome.observed(), "the observation is cancelled"),
                () -> assertEquals(Exit.FAILED, outcome.exit(), "cancelled maps to failed"));
    }

    @Test
    @DisplayName("ejected, closed and timed_out each fail with the failed exit")
    void theThreeFailures() {
        var ejected = LandingOutcome.stamp(true, new Observation(Observed.EJECTED, null));
        var closed = LandingOutcome.stamp(true, new Observation(Observed.CLOSED, null));
        var timedOut = LandingOutcome.stamp(true, new Observation(Observed.TIMED_OUT, null));

        assertAll("the three failed outcomes",
                () -> assertEquals(Exit.FAILED, ejected.exit(), "ejected maps to failed"),
                () -> assertEquals(Exit.FAILED, closed.exit(), "closed maps to failed"),
                () -> assertEquals(Exit.FAILED, timedOut.exit(), "timed_out maps to failed"),
                () -> assertFalse(ejected.landed(), "ejected is not landed"),
                () -> assertFalse(closed.landed(), "closed is not landed"),
                () -> assertFalse(timedOut.landed(), "timed_out is not landed"));
    }

    @Test
    @DisplayName("the wire names of the observed states and exits are the closed specification values")
    void wireNames() {
        assertAll("the wire names",
                () -> assertEquals("merged", Observed.MERGED.wireName(), "merged wire name matches the spec"),
                () -> assertEquals("ejected", Observed.EJECTED.wireName(), "ejected wire name matches the spec"),
                () -> assertEquals("closed", Observed.CLOSED.wireName(), "closed wire name matches the spec"),
                () -> assertEquals("timed_out", Observed.TIMED_OUT.wireName(),
                        "timed_out wire name matches the spec"),
                () -> assertEquals("succeeded", Exit.SUCCEEDED.wireName(),
                        "succeeded wire name matches the spec"),
                () -> assertEquals("failed", Exit.FAILED.wireName(), "failed wire name matches the spec"));
    }
}
