/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.ci;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * The observation of the CI contract ({@code ci.pr-observe}). Every text, commit, instant and tri-state value is
 * generated; what stays literal is boundary and contract data, and each test says so: the blank text {@code " "} that
 * is refused, the {@code null} of an absent merge commit, and the enum names of the states and queue states.
 */
@EnableGeneratorController
@DisplayName("PullRequestObservation")
class PullRequestObservationTest {

    private static String text() {
        return Generators.letterStrings(1, 20).next();
    }

    private static Instant instant() {
        return Instant.ofEpochSecond(Generators.integers(0, 2_000_000_000).next());
    }

    private static PullRequestObservation.PullRequestObservationBuilder valid() {
        return PullRequestObservation.builder()
                .prState(Generators.enumValues(PullRequest.State.class).next())
                .baseBranch(text())
                .queueState(Generators.enumValues(PullRequestObservation.QueueState.class).next())
                .behind(Generators.booleans().next())
                .mergeQueueRequired(Generators.booleans().next())
                .mergeCommitSha(text())
                .headSha(text())
                .observedAt(instant());
    }

    @Test
    @DisplayName("carries every component it is built with")
    void carriesEveryComponent() {
        var state = Generators.enumValues(PullRequest.State.class).next();
        var baseBranch = text();
        var queueState = Generators.enumValues(PullRequestObservation.QueueState.class).next();
        var behind = Generators.booleans().next();
        var queueRequired = Generators.booleans().next();
        var mergeCommit = text();
        var headSha = text();
        var observedAt = instant();

        var observation = valid().prState(state).baseBranch(baseBranch).queueState(queueState).behind(behind)
                .mergeQueueRequired(queueRequired).mergeCommitSha(mergeCommit).headSha(headSha)
                .observedAt(observedAt).build();

        assertAll("the observation",
                () -> assertEquals(state, observation.prState(), "the pull-request state is carried"),
                () -> assertEquals(baseBranch, observation.baseBranch(), "the base branch is carried"),
                () -> assertEquals(queueState, observation.queueState(), "the queue state is carried"),
                () -> assertEquals(behind, observation.behind(), "the behind value is carried"),
                () -> assertEquals(queueRequired, observation.mergeQueueRequired(), "the queue requirement is kept"),
                () -> assertEquals(mergeCommit, observation.mergeCommitSha(), "the merge commit is carried"),
                () -> assertEquals(headSha, observation.headSha(), "the head commit is carried"),
                () -> assertEquals(observedAt, observation.observedAt(), "the read instant is carried"));
    }

    @Test
    @DisplayName("keeps the three-valued members absent when the forge reports none")
    void keepsAbsentValues() {
        var observation = valid().behind(null).mergeQueueRequired(null).mergeCommitSha(null).build();

        assertAll("the absent values",
                () -> assertNull(observation.behind(), "an unreported behind stays null"),
                () -> assertNull(observation.mergeQueueRequired(), "an unreported requirement stays null"),
                () -> assertTrue(observation.mergeCommit().isEmpty(), "an unmerged pull request has no commit"));
    }

    @Test
    @DisplayName("refuses a blank base branch, head commit or merge commit (the blank is the boundary)")
    void refusesBlankText() {
        var blankBase = valid().baseBranch(" ");
        var blankHead = valid().headSha(" ");
        var blankMerge = valid().mergeCommitSha(" ");

        assertAll("the blank text",
                () -> assertThrows(IllegalArgumentException.class, blankBase::build,
                        "a blank base branch is refused"),
                () -> assertThrows(IllegalArgumentException.class, blankHead::build,
                        "a blank head commit is refused"),
                () -> assertThrows(IllegalArgumentException.class, blankMerge::build,
                        "a blank merge commit is refused"));
    }

    @Test
    @DisplayName("refuses a null required component")
    void refusesNullComponents() {
        var nullState = valid().prState(null);
        var nullBase = valid().baseBranch(null);
        var nullQueue = valid().queueState(null);
        var nullHead = valid().headSha(null);
        var nullInstant = valid().observedAt(null);

        assertAll("the null components",
                () -> assertThrows(NullPointerException.class, nullState::build, "a null state is refused"),
                () -> assertThrows(NullPointerException.class, nullBase::build, "a null base branch is refused"),
                () -> assertThrows(NullPointerException.class, nullQueue::build, "a null queue state is refused"),
                () -> assertThrows(NullPointerException.class, nullHead::build, "a null head commit is refused"),
                () -> assertThrows(NullPointerException.class, nullInstant::build, "a null instant is refused"));
    }

    @Nested
    @DisplayName("the closed values")
    class ClosedValues {

        @Test
        @DisplayName("names the pull-request states as the contract literals")
        void namesPullRequestStates() {
            assertEquals(List.of("OPEN", "CLOSED", "MERGED"),
                    Arrays.stream(PullRequest.State.values()).map(Enum::name).toList(),
                    "the pull-request states are the contract values");
        }

        @Test
        @DisplayName("names the queue states as the contract literals")
        void namesQueueStates() {
            assertEquals(List.of("NOT_QUEUED", "QUEUED", "EJECTED", "UNOBSERVABLE"),
                    Arrays.stream(PullRequestObservation.QueueState.values()).map(Enum::name).toList(),
                    "the queue states are the contract values");
        }
    }
}
