/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.workflow.epic.EpicBranchResync.Decision;
import de.planmarshall.workflow.epic.EpicBranchResync.Operation;
import de.planmarshall.workflow.epic.EpicBranchResync.PrimaryCheckoutBehind;
import de.planmarshall.workflow.epic.EpicBranchResync.PrimaryCheckoutObservation;

/**
 * The post-merge resync of the epic branch: fetch, then a merge commit of the new default branch into the epic branch
 * inside the worktree, keeping the worktree and the post-snapshot writes; a reset, a rebase and a recreation are refused
 * by construction; and the {@code primary_checkout_behind} fact naming {@code git pull} for the operator.
 */
@EnableGeneratorController
@DisplayName("EpicBranchResync")
class EpicBranchResyncTest {

    private static final String EPIC_HEAD = "%040x".formatted(Generators.longs().next());
    private static final String LANDED_HEAD = "%040x".formatted(Generators.longs().next());
    private static final String POST_SNAPSHOT_PATH = ".marshall/epics/epic-a/queue/plan-a.json";

    private static EpicBranchResync.Request request() {
        return new EpicBranchResync.Request("main", "pm-mcp/epics", LANDED_HEAD, EPIC_HEAD,
                List.of(POST_SNAPSHOT_PATH));
    }

    @Test
    @DisplayName("the resync fetches and merges the new default branch into the epic branch keeping post-snapshot writes")
    void resyncKeepsPostSnapshotWrites() {
        var plan = EpicBranchResync.plan(request());

        assertAll("the resync plan",
                () -> assertEquals(List.of(Operation.FETCH, Operation.MERGE_DEFAULT_INTO_EPIC), plan.steps(),
                        "the resync fetches and then merges the default branch"),
                () -> assertTrue(plan.keepsWorktree(), "the worktree is kept"),
                () -> assertTrue(plan.keepsPostSnapshotWrites(), "the post-snapshot writes are kept"),
                () -> assertEquals(List.of(POST_SNAPSHOT_PATH), plan.postSnapshotPaths(),
                        "the post-snapshot ledger write is kept"),
                () -> assertEquals(EPIC_HEAD, plan.mergeFirstParent(),
                        "the epic branch head stays the first parent"),
                () -> assertEquals(LANDED_HEAD, plan.mergeSecondParent(),
                        "the landed default branch head is the second parent"),
                () -> assertEquals("pm-mcp/epics", plan.epicBranch(), "the plan names the epic branch"),
                () -> assertEquals("main", plan.defaultBranch(), "the plan names the default branch"));
    }

    @Test
    @DisplayName("a reset, a rebase and a recreation are refused by construction")
    void resetRebaseAndRecreateRefused() {
        var reset = EpicBranchResync.decide(Operation.RESET);
        var rebase = EpicBranchResync.decide(Operation.REBASE);
        var recreate = EpicBranchResync.decide(Operation.RECREATE);
        var fetch = EpicBranchResync.decide(Operation.FETCH);

        assertAll("the refused operations",
                () -> assertEquals(EpicBranchResync.RESET_REFUSED, refusal(reset),
                        "the reset operation is refused"),
                () -> assertEquals(EpicBranchResync.REBASE_REFUSED, refusal(rebase),
                        "the rebase operation is refused"),
                () -> assertEquals(EpicBranchResync.RECREATE_REFUSED, refusal(recreate),
                        "the recreation operation is refused"),
                () -> assertInstanceOf(Decision.Allowed.class, fetch, "the fetch is allowed"));
    }

    private static String refusal(Decision decision) {
        return assertInstanceOf(Decision.Refused.class, decision, "the operation is refused").reason();
    }

    @Nested
    @DisplayName("primary checkout behind")
    class PrimaryCheckoutBehindFact {

        private static final String LOCAL_HEAD = "%040x".formatted(Generators.longs().next());

        @Test
        @DisplayName("is set when the primary checkout's default branch is checked out and behind the merged landing")
        void setWhenBehind() {
            var behind = EpicBranchResync.primaryCheckoutBehind(new PrimaryCheckoutObservation("main", "main",
                    LOCAL_HEAD, LANDED_HEAD, true));

            assertAll("the behind fact",
                    () -> assertTrue(behind.isPresent(), "the primary checkout behind fact is set"),
                    () -> assertEquals("main", behind.orElseThrow().branch(), "the fact names the default branch"),
                    () -> assertEquals(LOCAL_HEAD, behind.orElseThrow().localHead(), "the fact names the local head"),
                    () -> assertEquals(LANDED_HEAD, behind.orElseThrow().landedHead(),
                            "the fact names the landed head"),
                    () -> assertEquals("git pull", behind.orElseThrow().command(),
                            "the fact names git pull for the operator"));
        }

        @Test
        @DisplayName("is clear when the checkout is current, detached, on another branch or not behind")
        void clearControls() {
            var current = EpicBranchResync.primaryCheckoutBehind(new PrimaryCheckoutObservation("main", "main",
                    LANDED_HEAD, LANDED_HEAD, true));
            var detached = EpicBranchResync.primaryCheckoutBehind(new PrimaryCheckoutObservation(null, "main",
                    LOCAL_HEAD, LANDED_HEAD, true));
            var otherBranch = EpicBranchResync.primaryCheckoutBehind(new PrimaryCheckoutObservation("feature",
                    "main", LOCAL_HEAD, LANDED_HEAD, true));
            var notAncestor = EpicBranchResync.primaryCheckoutBehind(new PrimaryCheckoutObservation("main", "main",
                    LOCAL_HEAD, LANDED_HEAD, false));

            assertAll("the clear controls",
                    () -> assertEquals(Optional.empty(), current, "a current checkout is clear"),
                    () -> assertEquals(Optional.empty(), detached, "a detached checkout is clear"),
                    () -> assertEquals(Optional.empty(), otherBranch, "another checked-out branch is clear"),
                    () -> assertEquals(Optional.empty(), notAncestor, "a non-ancestor local head is clear"),
                    () -> assertFalse(notAncestor.isPresent(), "the non-ancestor case sets no fact"));
        }
    }
}
