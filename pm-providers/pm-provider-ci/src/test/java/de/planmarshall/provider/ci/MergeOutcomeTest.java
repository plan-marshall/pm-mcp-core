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

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The closed value types of the merge and enqueue path.
 * <p>
 * Contract literals, kept by design: the merge method wire names {@code squash}, {@code merge} and {@code rebase}, the
 * value domain of the project key {@code merge_method}. Every other value is generated.
 */
@EnableGeneratorController
@DisplayName("The merge outcome and its closed types")
class MergeOutcomeTest {

    /** @return a generated commit id */
    private static String sha() {
        return Generators.nonBlankStrings().next();
    }

    @Test
    @DisplayName("names every merge method by the project-key wire name and reads it back")
    void mergeMethods() {
        assertAll("the merge method wire names",
                () -> assertEquals("squash", MergeMethod.SQUASH.wireName(), "squash is the project-key name"),
                () -> assertEquals("merge", MergeMethod.MERGE.wireName(), "merge is the project-key name"),
                () -> assertEquals("rebase", MergeMethod.REBASE.wireName(), "rebase is the project-key name"));
        assertAll("the merge method lookup",
                () -> assertEquals(Optional.of(MergeMethod.MERGE), MergeMethod.fromWireName("merge"),
                        "a known name reads its method back"),
                () -> assertEquals(Optional.empty(), MergeMethod.fromWireName("fast-forward"),
                        "an unknown name reads no method"));
    }

    @Test
    @DisplayName("answers the accepted merge with and without its optional merge commit")
    void accepted() {
        String commit = sha();

        assertAll("the accepted merge",
                () -> assertEquals(MergeOutcome.Kind.ACCEPTED, MergeOutcome.accepted(commit).kind(),
                        "the accepted member is named"),
                () -> assertEquals(Optional.of(commit), MergeOutcome.accepted(commit).mergeCommit(),
                        "the commit the forge reported is read"),
                () -> assertEquals(Optional.empty(), MergeOutcome.accepted(null).mergeCommit(),
                        "a project that returns no commit reads an empty commit"),
                () -> assertNull(MergeOutcome.accepted(null).refusal(),
                        "an accepted merge carries no refusal"));
    }

    @Test
    @DisplayName("answers the enqueue, the moved head and the refusal as their own members")
    void otherMembers() {
        assertAll("the other members",
                () -> assertEquals(MergeOutcome.Kind.ENQUEUED, MergeOutcome.enqueued().kind(),
                        "the counted enqueue is enqueued"),
                () -> assertEquals(MergeOutcome.Kind.ENQUEUED_INDETERMINATE,
                        MergeOutcome.enqueuedIndeterminate().kind(),
                        "the uncounted enqueue is indeterminate"),
                () -> assertEquals(MergeOutcome.Kind.HEAD_MOVED, MergeOutcome.headMoved().kind(),
                        "the moved head is its own member"),
                () -> assertEquals(MergeOutcome.Kind.NOT_MERGEABLE,
                        MergeOutcome.notMergeable(MergeRefusal.BEHIND).kind(),
                        "the refusal is not mergeable"),
                () -> assertEquals(MergeRefusal.BEHIND,
                        MergeOutcome.notMergeable(MergeRefusal.BEHIND).refusal(),
                        "the refusal carries its closed class"),
                () -> assertNull(MergeOutcome.headMoved().refusal(),
                        "a moved head carries no refusal class"));
    }

    @Test
    @DisplayName("refuses a member that carries a value it does not own")
    void invariants() {
        String commit = sha();

        assertAll("the outcome invariants",
                () -> assertThrows(NullPointerException.class, () -> new MergeOutcome(null, null, null),
                        "a null member is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new MergeOutcome(MergeOutcome.Kind.ENQUEUED, commit, null),
                        "only an accepted merge carries a commit"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new MergeOutcome(MergeOutcome.Kind.ACCEPTED, " ", null),
                        "a blank commit id is refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> MergeOutcome.notMergeable(null),
                        "a not-mergeable outcome needs a refusal"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new MergeOutcome(MergeOutcome.Kind.ACCEPTED, null, MergeRefusal.UNKNOWN),
                        "only a not-mergeable outcome carries a refusal"));
    }

    @Test
    @DisplayName("names the queue membership and its completeness")
    void queueMembership() {
        assertAll("the queue membership",
                () -> assertEquals(new QueueMembership(true, true), QueueMembership.queued(true),
                        "a complete read that found the pull request is queued"),
                () -> assertEquals(new QueueMembership(true, false), QueueMembership.queued(false),
                        "a cut read that found the pull request is queued"),
                () -> assertEquals(new QueueMembership(false, true), QueueMembership.absent(true),
                        "a complete read without the pull request is absent"),
                () -> assertEquals(new QueueMembership(false, false), QueueMembership.absent(false),
                        "a cut read without the pull request is absent"));
    }
}
