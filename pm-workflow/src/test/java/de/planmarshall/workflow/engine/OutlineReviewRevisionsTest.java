/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.engine;

import static de.planmarshall.workflow.engine.EngineFixtures.EXECUTE;
import static de.planmarshall.workflow.engine.EngineFixtures.planStatus;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.workflow.engine.LoopBackBudget.Charge;

/**
 * The outline review revisions of a light plan (Phase Workflows § Outline Review; Timeouts &amp; Budgets § Outline
 * Review Revisions): each {@code revise} answer is charged once to {@code outline_review_revisions}, never reset,
 * against the default budget 3 and hard cap 5; a spent budget takes the fallback {@code returned}; the count survives
 * a restart through the status codec.
 */
@EnableGeneratorController
@DisplayName("Outline review revisions")
class OutlineReviewRevisionsTest {

    private static final Path FILE = Path.of("/base/projects/p/plans/plan-outline-review/mcp/status.json");

    private final WorkflowStatus plan = planStatus(EXECUTE, "outline.gate");

    private static WorkflowStatus granted(Charge charge) {
        return assertInstanceOf(Charge.Granted.class, charge, "the revision should be charged").status();
    }

    @Nested
    @DisplayName("Charging")
    class Charging {

        @Test
        @DisplayName("Each revise answer is charged once and the counter is never reset")
        void eachReviseIsChargedOnce() {
            var first = granted(LoopBackBudget.outlineReviewRevision(plan));
            var second = granted(LoopBackBudget.outlineReviewRevision(first));

            assertAll(
                    () -> assertEquals(1, first.outlineReviewRevisions(),
                            "the first revise should charge the counter once"),
                    () -> assertEquals(2, second.outlineReviewRevisions(),
                            "the second revise should charge the counter once more"),
                    () -> assertEquals(0, plan.outlineReviewRevisions(),
                            "the original status should stay unchanged"));
        }

        @Test
        @DisplayName("The default budget is three and the hard cap is five")
        void budgetConstantsMatchTheSpecification() {
            assertAll(
                    () -> assertEquals(3, LoopBackBudget.OUTLINE_REVIEW_REVISIONS_DEFAULT,
                            "the default budget should be three"),
                    () -> assertEquals(5, LoopBackBudget.OUTLINE_REVIEW_REVISIONS_HARD_CAP,
                            "the hard cap should be five"));
        }

        @Test
        @DisplayName("A spent budget routes the fallback returned and keeps the count")
        void spentBudgetRoutesReturned() {
            var charged = plan;
            for (var index = 0; index < LoopBackBudget.OUTLINE_REVIEW_REVISIONS_DEFAULT; index++) {
                charged = granted(LoopBackBudget.outlineReviewRevision(charged));
            }
            var spent = charged;

            var exhausted = assertInstanceOf(Charge.Exhausted.class,
                    LoopBackBudget.outlineReviewRevision(spent), "the fourth revise should be exhausted");

            assertAll(
                    () -> assertEquals(3, spent.outlineReviewRevisions(),
                            "the third revise should reach the budget"),
                    () -> assertEquals(LoopBackBudget.RETURNED, exhausted.outcome(),
                            "the spent budget should take the returned fallback"),
                    () -> assertEquals(3, exhausted.used(), "the exhaustion should report the used count"),
                    () -> assertEquals(3, exhausted.budget(),
                            "the exhaustion should report the default budget"));
        }
    }

    @Nested
    @DisplayName("Restart and raised budget")
    class RestartAndRaisedBudget {

        @Test
        @DisplayName("A restart keeps the revision count through the status codec")
        void restartKeepsTheCount() {
            var charged = plan.toBuilder().outlineReviewRevisions(2).build();

            var read = WorkflowStatusCodec.read(FILE, WorkflowStatusCodec.write(charged));
            var next = granted(LoopBackBudget.outlineReviewRevision(read, 5));

            assertAll(
                    () -> assertEquals(2, read.outlineReviewRevisions(),
                            "the count should survive the codec round trip"),
                    () -> assertEquals(3, next.outlineReviewRevisions(),
                            "the next revise should continue from the restored count"));
        }

        @Test
        @DisplayName("A raised budget up to the hard cap grants more revisions")
        void raisedBudgetWithinTheCapIsGranted() {
            var charged = plan.toBuilder().outlineReviewRevisions(3).build();

            var next = granted(LoopBackBudget.outlineReviewRevision(charged, 5));

            assertEquals(4, next.outlineReviewRevisions(),
                    "a raised budget should grant a further revision");
        }
    }

    @Nested
    @DisplayName("Refusals")
    class Refusals {

        @Test
        @DisplayName("A budget above the hard cap, negative, or off a plan scope is refused")
        void invalidBudgetsAndScopesAreRefused() {
            var epic = plan.toBuilder().scopeType(JournalScopeType.EPIC).scopeId("epic-outline")
                    .phase("epic").outlineLoopBacks(0).outlineReviewRevisions(0).build();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> LoopBackBudget.outlineReviewRevision(plan, 6),
                            "a budget above the hard cap should be refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> LoopBackBudget.outlineReviewRevision(plan, -1),
                            "a negative budget should be refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> LoopBackBudget.outlineReviewRevision(epic),
                            "a non-plan status should be refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Charge.Exhausted(0, 0, "unknown"),
                            "an unknown exhaustion outcome should be refused"));
        }
    }
}
