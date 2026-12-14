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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.jspecify.annotations.Nullable;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The closed plan outcome and the one pure classification of a plan's end (State Catalogue § Plan Terminal States and
 * § Cancelling and Abandoning Archive).
 */
@EnableGeneratorController
@DisplayName("PlanOutcome")
class PlanOutcomeTest {

    private static final Instant AT = Instant.parse("2026-12-14T10:00:00Z");

    private static final String PLAN = CoreGenerators.lowerCaseWords(3, 20).next();

    @ParameterizedTest
    @EnumSource(PlanOutcome.class)
    @DisplayName("every outcome reports the phase the schema writes beside it")
    void everyOutcomeReportsItsPhase(PlanOutcome outcome) {
        var expected = switch (outcome) {
            case MERGED, HANDED_BACK, RETURNED, NO_CHANGE -> "completed";
            case CANCELLED, ABANDONED, RELEASED, ABORTED -> "aborted";
        };

        var phase = outcome.phase();

        assertEquals(expected, phase, "the phase follows the outcome's end");
    }

    @ParameterizedTest
    @EnumSource(PlanOutcome.class)
    @DisplayName("every outcome round-trips through its wire name")
    void everyOutcomeRoundTrips(PlanOutcome outcome) {
        var read = PlanOutcome.of(outcome.wireName());

        assertEquals(Optional.of(outcome), read, "the wire name reads back to its outcome");
    }

    @Test
    @DisplayName("an undeclared wire name reads as no outcome")
    void undeclaredWireNameHasNoOutcome() {
        var read = PlanOutcome.of("not_an_outcome");

        assertTrue(read.isEmpty(), "a value outside the closed list is no outcome");
    }

    @ParameterizedTest
    @MethodSource("cancelledCases")
    @DisplayName("a running, pausing, waiting or held plan is cancelled")
    void runningPausingWaitingOrHeldIsCancelled(String description, WorkflowStatus status) {
        var outcome = PlanOutcome.classify(status);

        assertEquals(PlanOutcome.CANCELLED, outcome, "the end of " + description + " is cancelled");
    }

    private static Stream<Arguments> cancelledCases() {
        return Stream.of(
                Arguments.of("a running plan", status("phase-5-execute", null, null)),
                Arguments.of("a pausing plan", status("phase-5-execute", pause(null), null)),
                Arguments.of("a plan waiting for the operator", status("phase-6-finalize", null, null)),
                Arguments.of("a held plan", status("phase-5-execute", null, condition("config_drift"))));
    }

    @Test
    @DisplayName("a paused plan is abandoned")
    void pausedIsAbandoned() {
        var outcome = PlanOutcome.classify(status("phase-5-execute", pause(AT), null));

        assertEquals(PlanOutcome.ABANDONED, outcome, "the end of a paused plan is abandoned");
    }

    @Test
    @DisplayName("a plan held by an integrity hold is aborted")
    void integrityHoldIsAborted() {
        var outcome = PlanOutcome.classify(status("phase-5-execute", pause(AT), condition("integrity_breach")));

        assertEquals(PlanOutcome.ABORTED, outcome, "the end of an integrity hold is aborted");
    }

    @Test
    @DisplayName("an ended plan has no end to classify")
    void endedPlanHasNoEnd() {
        var ended = status("aborted", null, null);

        var thrown = assertThrows(IllegalArgumentException.class, () -> PlanOutcome.classify(ended),
                "an ended plan has no end to classify");

        assertInstanceOf(String.class, thrown.getMessage(), "the refusal names why no end is classified");
    }

    @Test
    @DisplayName("an outcome set before the terminal is refused")
    void outcomeBeforeTheTerminalIsRefused() {
        var thrown = assertThrows(IllegalArgumentException.class,
                () -> status("phase-5-execute", null, null).toBuilder().outcome(PlanOutcome.MERGED).build(),
                "a non-null outcome before the terminal is refused");

        assertInstanceOf(String.class, thrown.getMessage(), "a non-null outcome before the terminal is refused");
    }

    @Test
    @DisplayName("an outcome on a scope that is not a plan is refused")
    void outcomeOffThePlanScopeIsRefused() {
        var thrown = assertThrows(IllegalArgumentException.class,
                () -> status("phase-5-execute", null, null).toBuilder()
                        .scopeType(JournalScopeType.EPIC)
                        .scopeId(PLAN)
                        .phase("epic")
                        .state("epic.next-work")
                        .outcome(PlanOutcome.MERGED)
                        .build(),
                "an outcome belongs to the plan scope alone");

        assertInstanceOf(String.class, thrown.getMessage(), "an outcome belongs to the plan scope alone");
    }

    private static PlanPauseRecord pause(@Nullable Instant reachedAt) {
        return PlanPauseRecord.builder()
                .point(PlanPauseRecord.NOW)
                .requestedAt(AT)
                .reachedAt(reachedAt)
                .channel(PlanPauseRecord.CLI)
                .build();
    }

    private static WorkflowStatus.PendingCondition condition(String kind) {
        var integrity = "integrity_breach".equals(kind)
                ? WorkflowStatus.Integrity.builder()
                        .kind("store_tampered")
                        .store("mcp/status.json")
                        .recordedDigest("0".repeat(64))
                        .currentDigest("1".repeat(64))
                        .build()
                : null;
        return WorkflowStatus.PendingCondition.builder()
                .kind(kind)
                .remedyAttempts(0)
                .integrity(integrity)
                .facts("{}")
                .raisedAt(AT)
                .build();
    }

    private static WorkflowStatus status(String phase, @Nullable PlanPauseRecord pause,
            WorkflowStatus.@Nullable PendingCondition condition) {
        return WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN)
                .scopeId(PLAN)
                .phase(phase)
                .state("finalize.merge-gate")
                .callStack(List.of())
                .policyCounters(Map.of())
                .waiverRequests(List.of())
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .slots(Map.of())
                .pause(pause)
                .pendingCondition(condition)
                .createdAt(AT)
                .phaseEnteredAt(AT)
                .updatedAt(AT)
                .retained(Map.of())
                .build();
    }
}
