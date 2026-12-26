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
import static de.planmarshall.workflow.engine.EngineFixtures.SUB_COMMIT;
import static de.planmarshall.workflow.engine.EngineFixtures.callingPlan;
import static de.planmarshall.workflow.engine.EngineFixtures.parse;
import static de.planmarshall.workflow.engine.EngineFixtures.planStatus;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.findings.RemediationClass;
import de.planmarshall.core.findings.RemediationRound;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.engine.LoopBackBudget.Charge;

/**
 * The loop-back accounting (PM-WF-7): {@code loop_back_iteration} is advanced by every loop-back begun and never reset,
 * the outline loop-back budget {@code 1} is exhausted on the second loop-back, and the policy counters are kept per
 * class and survive the engine re-entering a unit.
 */
@EnableGeneratorController
@DisplayName("LoopBackBudget")
class LoopBackBudgetTest {

    private static final String COMMIT = "0123456789abcdef0123456789abcdef01234567";
    private static final String OTHER_COMMIT = "f".repeat(40);
    private static final RemediationRound SECOND_ROUND = new RemediationRound(RemediationClass.CI_FAILURE, 2);

    private final WorkflowStatus plan = planStatus(EXECUTE, "execute.replan");

    private static WorkflowStatus granted(Charge charge) {
        return assertInstanceOf(Charge.Granted.class, charge, "the charge is granted").status();
    }

    @Nested
    @DisplayName("Iteration")
    class Iteration {

        @Test
        @DisplayName("Should advance the iteration for every loop-back begun and never for a retry")
        void shouldAdvanceIterationPerLoopBack() {
            var first = granted(LoopBackBudget.policyLoopBack(plan, "ci-failure", 5));
            var second = granted(LoopBackBudget.outlineLoopBack(first));
            var retried = granted(LoopBackBudget.policyRetry(second, "review-findings", 2));

            assertAll(
                    () -> assertEquals(1, first.loopBackIteration(), "the first loop-back advances to one"),
                    () -> assertEquals(2, second.loopBackIteration(), "the second loop-back advances to two"),
                    () -> assertEquals(2, retried.loopBackIteration(), "a retry keeps the iteration"));
        }

        @Test
        @DisplayName("Should keep the iteration when a budget is spent")
        void shouldKeepIterationWhenExhausted() {
            var spent = plan.toBuilder().loopBackIteration(4).outlineLoopBacks(1).build();

            var exhausted = assertInstanceOf(Charge.Exhausted.class, LoopBackBudget.outlineLoopBack(spent),
                    "a spent budget yields an exhausted charge");

            assertAll(
                    () -> assertEquals(LoopBackBudget.EXHAUSTED, exhausted.outcome(),
                            "the charge reports exhaustion"),
                    () -> assertEquals(1, exhausted.used(), "one outline loop-back was spent"),
                    () -> assertEquals(4, spent.loopBackIteration(), "a spent budget keeps the iteration"));
        }
    }

    @Nested
    @DisplayName("Outline budget")
    class OutlineBudget {

        @Test
        @DisplayName("Should grant the first outline loop-back and exhaust the second")
        void shouldExhaustOnSecondLoopBack() {
            var once = granted(LoopBackBudget.outlineLoopBack(plan));

            var second = LoopBackBudget.outlineLoopBack(once);

            assertAll(
                    () -> assertEquals(1, once.outlineLoopBacks(), "the first loop-back is counted"),
                    () -> assertEquals(new Charge.Exhausted(1, LoopBackBudget.OUTLINE_LOOP_BACK_BUDGET), second,
                            "the second loop-back is exhausted"));
        }

        @Test
        @DisplayName("Should grant a second outline loop-back under a raised budget")
        void shouldGrantUnderRaisedBudget() {
            var once = granted(LoopBackBudget.outlineLoopBack(plan));

            assertEquals(2, granted(LoopBackBudget.outlineLoopBack(once, 2)).outlineLoopBacks(),
                    "a raised budget grants a second loop-back");
        }
    }

    @Nested
    @DisplayName("Policy counters")
    class PolicyCounters {

        @Test
        @DisplayName("Should count fixes and retries per class and exhaust each budget on its own")
        void shouldCountPerClass() {
            var fixed = granted(LoopBackBudget.policyLoopBack(plan, "ci-failure", 1));
            var retried = granted(LoopBackBudget.policyRetry(fixed, "ci-failure", 1));
            var other = granted(LoopBackBudget.policyLoopBack(retried, "build-failure", 1));

            var ci = other.policyCounters().get("ci-failure");
            assertAll(
                    () -> assertEquals(1, ci.fixUsed(), "the policy fix is counted once"),
                    () -> assertEquals(1, ci.retryUsed(), "the policy retry is counted once"),
                    () -> assertEquals(1, other.policyCounters().get("build-failure").fixUsed(),
                            "the other class counts its own fix"),
                    () -> assertEquals(new Charge.Exhausted(1, 1),
                            LoopBackBudget.policyLoopBack(other, "ci-failure", 1),
                            "the exhausted policy refuses another loop-back"),
                    () -> assertEquals(new Charge.Exhausted(1, 1),
                            LoopBackBudget.policyRetry(other, "ci-failure", 1),
                            "the exhausted policy refuses another retry"));
        }

        @Test
        @DisplayName("Should append a round record per charged fix with its findings and their tests")
        void shouldAppendRoundRecordPerChargedFix() {
            var tests = Map.of("F-2", "src/AppTest.java:rejects");
            var charged = granted(LoopBackBudget.policyFix(plan, "review-findings", 3,
                    LoopBackBudget.FixAttempt.FIXED, List.of("F-1", "F-2"), tests));

            var rounds = charged.policyCounters().get("review-findings").rounds();
            assertAll(
                    () -> assertEquals(1, rounds.size(), "one charged fix appends one round record"),
                    () -> assertEquals(1, rounds.getFirst().round(), "the round is the fix_used value charged"),
                    () -> assertEquals(List.of("F-1", "F-2"), rounds.getFirst().findings(),
                            "the round carries the findings of its fix task"),
                    () -> assertEquals(tests, rounds.getFirst().reproducedTests(),
                            "the round carries the reproducing tests"),
                    () -> assertNull(rounds.getFirst().fixCommit(), "a charged fix has no commit yet"));
        }

        @Test
        @DisplayName("Should append no round record for a refused fix_unchanged")
        void shouldAppendNoRoundRecordForRefusedUnchanged() {
            var refused = granted(LoopBackBudget.policyFix(plan, "review-findings", 3,
                    LoopBackBudget.FixAttempt.REFUSED_UNCHANGED, List.of("F-1"), Map.of()));

            assertAll(
                    () -> assertEquals(0, refused.policyCounters().getOrDefault("review-findings",
                            WorkflowStatus.PolicyCounter.builder().retryUsed(0).fixUsed(0).rounds(List.of()).build())
                            .fixUsed(), "a refused fix_unchanged is not charged"),
                    () -> assertTrue(refused.policyCounters().getOrDefault("review-findings",
                            WorkflowStatus.PolicyCounter.builder().retryUsed(0).fixUsed(0).rounds(List.of()).build())
                            .rounds().isEmpty(), "a refused fix_unchanged appends no round record"));
        }

        @Test
        @DisplayName("Should keep the round records across a renewal and record an explicit empty list")
        void shouldKeepRoundsAcrossRenewalAndRecordEmptyList() {
            var charged = granted(LoopBackBudget.policyLoopBack(plan, "ci-failure", 3, List.of("F-1"),
                    Map.of("F-1", "src/AppTest.java:rejects")));
            var renewed = LoopBackBudget.renew(charged, "ci-failure", "RP-1");
            var empty = granted(LoopBackBudget.policyFix(renewed, "ci-failure", 3,
                    LoopBackBudget.FixAttempt.NO_CHANGE, List.of(), Map.of()));

            var counter = empty.policyCounters().get("ci-failure");
            assertAll("the round records across renewal",
                    () -> assertEquals(1, renewed.policyCounters().get("ci-failure").rounds().size(),
                            "a renewal keeps the round records"),
                    () -> assertEquals(charged.policyCounters().get("ci-failure").rounds(),
                            renewed.policyCounters().get("ci-failure").rounds(),
                            "the records are unchanged by the renewal"),
                    () -> assertEquals("RP-1", renewed.policyCounters().get("ci-failure").renewedFrom().replanId(),
                            "the renewal records renewed_from"),
                    () -> assertEquals(2, counter.rounds().size(), "the next charged fix appends another record"),
                    () -> assertEquals(List.of(), counter.rounds().get(1).findings(),
                            "a round with no findings records an explicit empty list"),
                    () -> assertNull(counter.rounds().get(1).fixCommit(), "a fix without a commit records null"));
        }

        @Test
        @DisplayName("Should attach the commit of a round once, and leave the other rounds and budgets as they are")
        void shouldAttachTheFixCommitOnce() {
            var tests = Map.of("F-1", "src/AppTest.java:rejects");
            var first = granted(LoopBackBudget.policyFix(plan, "ci-failure", 3, LoopBackBudget.FixAttempt.FIXED));
            var charged = granted(LoopBackBudget.policyFix(first, "ci-failure", 3, LoopBackBudget.FixAttempt.FIXED,
                    List.of("F-1"), tests));

            var attached = LoopBackBudget.attachFixCommit(charged, SECOND_ROUND, COMMIT);

            var counter = attached.policyCounters().get("ci-failure");
            assertAll("the attached commit",
                    () -> assertNull(charged.policyCounters().get("ci-failure").rounds().get(1).fixCommit(),
                            "the charge comes before the commit"),
                    () -> assertEquals(new WorkflowStatus.RoundRecord(2, List.of("F-1"), tests, COMMIT),
                            counter.rounds().get(1), "the round names its commit and keeps the rest"),
                    () -> assertNull(counter.rounds().getFirst().fixCommit(), "the earlier round is left as it was"),
                    () -> assertEquals(2, counter.fixUsed(), "the attachment charges no budget"),
                    () -> assertSame(attached, LoopBackBudget.attachFixCommit(attached, SECOND_ROUND, COMMIT),
                            "the same commit again changes nothing"),
                    () -> assertThrows(IllegalStateException.class,
                            () -> LoopBackBudget.attachFixCommit(attached, SECOND_ROUND, OTHER_COMMIT),
                            "a second commit of the round is refused"));
        }

        @Test
        @DisplayName("Should leave a status whose counters hold no such round as it is")
        void shouldAttachNothingWithoutTheRound() {
            var selfReview = new RemediationRound(RemediationClass.SELF_REVIEW, 1);

            assertAll("a round without a record",
                    () -> assertSame(plan, LoopBackBudget.attachFixCommit(plan, SECOND_ROUND, COMMIT),
                            "a class without a counter has no record"),
                    () -> assertSame(plan, LoopBackBudget.attachFixCommit(plan, selfReview, COMMIT),
                            "a self-review is no policy class"));
        }

        @Test
        @DisplayName("Should refuse a test of a finding the round does not carry, also when the budget is spent")
        void shouldRefuseATestOfAnotherFinding() {
            var findings = List.of("F-1");
            var tests = Map.of("F-2", "src/AppTest.java:rejects");

            assertAll("the malformed round",
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> LoopBackBudget.policyLoopBack(plan, "ci-failure", 0, findings, tests),
                            "a spent loop-back budget checks the round"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> LoopBackBudget.policyFix(plan, "ci-failure", 3,
                                    LoopBackBudget.FixAttempt.REFUSED_UNCHANGED, findings, tests),
                            "an uncharged fix checks the round"));
        }

        @Test
        @DisplayName("Should charge a no-change fix and leave a refused unchanged artifact uncharged")
        void shouldChargeNoChangeFix() {
            var noChange = granted(LoopBackBudget.policyFix(plan, "ci-failure", 3, LoopBackBudget.FixAttempt.NO_CHANGE));
            var refused = granted(LoopBackBudget.policyFix(noChange, "ci-failure", 3,
                    LoopBackBudget.FixAttempt.REFUSED_UNCHANGED));

            assertAll(
                    () -> assertEquals(1, noChange.policyCounters().get("ci-failure").fixUsed(),
                            "a fix that changes nothing still consumes its attempt"),
                    () -> assertEquals(1, refused.policyCounters().get("ci-failure").fixUsed(),
                            "a refused unchanged artifact appends no charge"));
        }

        @Test
        @DisplayName("Should keep the counters when the engine re-enters a unit")
        void shouldSurviveUnitReEntry() {
            var fixtures = new EngineFixtures();
            var engine = fixtures.engine(callingPlan("execute.commit", """
                    state execute.commit
                        call sub.commit
                            done -> execute.commit-again
                            stepped_out -> plan.return

                    state execute.commit-again
                        call sub.commit
                            done -> completed
                            stepped_out -> plan.return
                    """), parse("sub.pmwf", SUB_COMMIT));
            var charged = granted(LoopBackBudget.policyLoopBack(planStatus(EXECUTE, "execute.commit"),
                    "review-findings", 3));

            var ended = engine.advance(charged);

            assertAll(
                    () -> assertEquals("completed", ended.status().state(), "the re-entered call completes"),
                    () -> assertEquals(2, fixtures.mark.calls(), "the callee ran on both entries"),
                    () -> assertEquals(charged.policyCounters(), ended.status().policyCounters(),
                            "the counters survive the re-entry"),
                    () -> assertEquals(1, ended.status().loopBackIteration(),
                            "the iteration survives the re-entry"));
        }
    }

    @Nested
    @DisplayName("Refusals")
    class Refusals {

        @Test
        @DisplayName("Should refuse another scope than a plan, an unknown class and a negative budget")
        void shouldRefuseInvalidCharges() {
            var epic = plan.toBuilder().scopeType(JournalScopeType.EPIC)
                    .scopeId("scope-" + CoreGenerators.lowerCaseWords(3, 12).next())
                    .phase("epic").build();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> LoopBackBudget.outlineLoopBack(epic),
                            "another scope than a plan is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> LoopBackBudget.policyLoopBack(plan, "unknown-class", 1),
                            "an unknown policy class is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> LoopBackBudget.policyRetry(plan, "ci-failure", -1),
                            "a negative budget is refused"),
                    () -> assertThrows(NullPointerException.class, () -> new Charge.Granted(null),
                            "a grant without a status is refused"),
                    () -> assertEquals(Map.of(), plan.policyCounters(), "a refusal leaves the counters untouched"));
        }

        @Test
        @DisplayName("Should refuse the retired policy class spend for a loop-back, a retry and the counters")
        void shouldRefuseSpend() {
            var loopBack = assertThrows(IllegalArgumentException.class,
                    () -> LoopBackBudget.policyLoopBack(plan, "spend", 1), "the retired class is refused");
            var retry = assertThrows(IllegalArgumentException.class,
                    () -> LoopBackBudget.policyRetry(plan, "spend", 1), "the retired class is refused for a retry");
            var builder = plan.toBuilder()
                    .policyCounters(Map.of("spend", new WorkflowStatus.PolicyCounter(0, 0, null, null, List.of())));

            assertAll(
                    () -> assertTrue(loopBack.getMessage().contains("no remediation policy class"),
                            "the loop-back refusal names the retired class"),
                    () -> assertTrue(retry.getMessage().contains("no remediation policy class"),
                            "the retry refusal names the retired class"),
                    () -> assertThrows(IllegalArgumentException.class, builder::build,
                            "a stored spend counter is refused"));
        }
    }
}
