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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.BudgetDerivation;
import de.planmarshall.core.store.JobRecord.Confinement;
import de.planmarshall.core.store.JobRecord.Execution;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.JobRecord.Scope;
import de.planmarshall.core.store.JobRecord.Status;

/**
 * The fixed speech budget (Timeouts &amp; Budgets Specification § Speech Jobs): the one key {@code speech:transcribe}
 * at the transcription timeout of 60 s, never learned or escalated; a test may lower it and the clear restores the
 * compiled value.
 */
// Every datum here is a contract literal: the budget key and seconds are the specification's values.
@DisplayName("Speech budget")
class SpeechBudgetTest {

    @AfterEach
    void clearOverride() {
        SpeechBudget.clearOverride();
    }

    @Test
    @DisplayName("the speech budget is fixed at 60 seconds under speech:transcribe")
    void fixedBudget() {
        var budget = SpeechBudget.of();

        assertAll(
                () -> assertEquals("speech:transcribe", budget.key(), "the budget key is speech:transcribe"),
                () -> assertEquals(60L, budget.seconds(), "the budget is the transcription timeout"),
                () -> assertEquals(BudgetDerivation.Kind.FLOOR_DEFAULT, budget.derivation().kind(),
                        "the budget is recorded as floor_default"),
                () -> assertNull(budget.derivation().observations(), "a fixed budget has no observations"));
    }

    @Test
    @DisplayName("a speech job's budget is fixed and never learned or escalated")
    void fixedByKind() {
        var job = JobRecord.builder().jobId(new JobId("s-0123456789abcdef")).execution(Execution.PROCESS)
                .scope(new Scope(Scope.Type.MACHINE, null)).budgetKey("speech:transcribe").budgetSeconds(60)
                .budgetDerivation(new BudgetDerivation(BudgetDerivation.Kind.FLOOR_DEFAULT, null))
                .status(Status.ENDED).fate(Fate.TIMED_OUT).outcomeRow(3).confinement(Confinement.UNAVAILABLE)
                .createdAt(Instant.EPOCH).endedAt(Instant.EPOCH.plusSeconds(60)).clampedValues(List.of()).build();

        var decision = TimingFeedRule.decide(job, TimingFeedFacts.of(Duration.ofSeconds(60)));

        assertAll(
                () -> assertTrue(TimingFeedRule.hasFixedBudget(job), "the speech budget is fixed by its kind"),
                () -> assertInstanceOf(TimingFeedDecision.Ignore.class, decision,
                        "a fixed budget is never learned or escalated"));
    }

    @Test
    @DisplayName("an override only lowers the speech budget and the clear restores the compiled value")
    void overrideLowersOnly() {
        SpeechBudget.override(1L);
        var lowered = SpeechBudget.of();
        SpeechBudget.clearOverride();
        var restored = SpeechBudget.of();

        assertAll(
                () -> assertEquals(1L, lowered.seconds(), "the seam lowers the speech budget"),
                () -> assertEquals(SpeechBudget.TRANSCRIBE_SECONDS, restored.seconds(),
                        "the clear restores the compiled budget"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> SpeechBudget.override(SpeechBudget.TRANSCRIBE_SECONDS + 1),
                        "the seam refuses to raise the budget"),
                () -> assertThrows(IllegalArgumentException.class, () -> SpeechBudget.override(0L),
                        "the seam refuses a non-positive budget"));
    }
}
