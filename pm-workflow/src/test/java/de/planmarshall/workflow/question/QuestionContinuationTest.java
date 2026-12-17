/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.question;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.queue.QueueTaskRecord.FallbackReason;
import de.planmarshall.core.role.RoleArtifact;
import de.planmarshall.workflow.ast.StateBehavior;

/**
 * The server's choice of the form of a continuation (Model Work § Continuing after a Question): the state, the role
 * artifact and the harness decide it, and the model never does.
 */
@EnableGeneratorController
@DisplayName("Question continuation forms")
class QuestionContinuationTest {

    private static final Instant AT = Instant.parse("2026-10-27T10:00:00Z");

    private static RoleArtifact.Questions bounds(int hold, int resume) {
        return new RoleArtifact.Questions(hold, resume);
    }

    @Test
    @DisplayName("an ask state of a role that may hold holds, with the hold limit of the role")
    void holds() {
        var holdSeconds = Generators.integers(1, 3600).next();
        var resumeSeconds = Generators.integers(1, 7200).next();
        var decision = QuestionContinuation.decide(StateBehavior.AskForm.ASK, false,
                bounds(holdSeconds, resumeSeconds), AT);

        assertAll(
                () -> assertEquals(QuestionContinuation.Form.HOLD, decision.form(), "a role that may hold holds"),
                () -> assertTrue(decision.holds(), "the decision holds the task"),
                () -> assertEquals(AT.plusSeconds(holdSeconds), decision.holdUntil(),
                        "the hold ends at the role's hold limit"),
                () -> assertNull(decision.resumeUntil(), "a hold names no resume deadline"),
                () -> assertNull(decision.fallbackReason(), "a hold names no fallback reason"));
    }

    @Test
    @DisplayName("the hold precedes the resume where the role allows both")
    void holdPrecedesResume() {
        var decision = QuestionContinuation.decide(StateBehavior.AskForm.ASK, false,
                bounds(Generators.integers(1, 3600).next(), Generators.integers(1, 7200).next()), AT);

        assertEquals(QuestionContinuation.Form.HOLD, decision.form(), "the hold precedes the resume");
    }

    @Test
    @DisplayName("a role that may only resume suspends the task, with the resume limit of the role")
    void resumes() {
        var resumeSeconds = Generators.integers(1, 7200).next();
        var decision = QuestionContinuation.decide(StateBehavior.AskForm.ASK, false, bounds(0, resumeSeconds), AT);

        assertAll(
                () -> assertEquals(QuestionContinuation.Form.RESUME, decision.form(),
                        "a role that may only resume suspends"),
                () -> assertTrue(decision.resumes(), "the decision resumes the task"),
                () -> assertEquals(AT.plusSeconds(resumeSeconds), decision.resumeUntil(),
                        "the resume ends at the role's resume limit"),
                () -> assertNull(decision.holdUntil(), "a resume names no hold deadline"));
    }

    @Test
    @DisplayName("an ask fresh state never continues")
    void askFreshFallsBack() {
        var decision = QuestionContinuation.decide(StateBehavior.AskForm.ASK_FRESH, false,
                bounds(Generators.integers(1, 3600).next(), Generators.integers(1, 7200).next()), AT);

        assertAll(
                () -> assertEquals(QuestionContinuation.Form.FALLBACK, decision.form(),
                        "an ask fresh state falls back"),
                () -> assertEquals(FallbackReason.NOT_ALLOWED, decision.fallbackReason(),
                        "the fallback is not allowed"));
    }

    @Test
    @DisplayName("an envelope task continues whichever form its state declares")
    void envelopeTaskAlwaysContinues() {
        var decision = QuestionContinuation.decide(StateBehavior.AskForm.ASK_FRESH, true,
                bounds(Generators.integers(1, 3600).next(), Generators.integers(1, 7200).next()), AT);

        assertEquals(QuestionContinuation.Form.HOLD, decision.form(),
                "an envelope task holds whatever it declares");
    }

    @Test
    @DisplayName("a role without questions never continues, and so does one whose harness verified no form")
    void noRoleBoundsFallsBack() {
        var withoutQuestions = QuestionContinuation.decide(StateBehavior.AskForm.ASK, true, bounds(0, 0), AT);
        var unverifiedHarness = QuestionContinuation.decide(StateBehavior.AskForm.ASK, false, bounds(0, 0), AT);

        assertAll(
                () -> assertEquals(FallbackReason.NOT_ALLOWED, withoutQuestions.fallbackReason(),
                        "a role without questions falls back"),
                () -> assertEquals(FallbackReason.NOT_ALLOWED, unverifiedHarness.fallbackReason(),
                        "an unverified harness falls back"));
    }

    @Test
    @DisplayName("after a hold the task suspends where it may resume and falls back otherwise")
    void afterHold() {
        var holdSeconds = Generators.integers(1, 3600).next();
        var resumed = QuestionContinuation.afterHold(StateBehavior.AskForm.ASK, false,
                bounds(holdSeconds, Generators.integers(1, 7200).next()), AT.plusSeconds(holdSeconds));
        var expired = QuestionContinuation.afterHold(StateBehavior.AskForm.ASK, false, bounds(holdSeconds, 0),
                AT.plusSeconds(holdSeconds));

        assertAll(
                () -> assertEquals(QuestionContinuation.Form.RESUME, resumed.form(),
                        "after a hold the task resumes"),
                () -> assertEquals(FallbackReason.HOLD_EXPIRED, expired.fallbackReason(),
                        "an expired hold reports HOLD_EXPIRED"));
    }

    @Test
    @DisplayName("a hold that reaches the token budget suspends where it may resume and falls back not_allowed otherwise")
    void afterBudget() {
        var bounded = bounds(Generators.integers(1, 3600).next(), Generators.integers(1, 7200).next());
        var noResume = bounds(Generators.integers(1, 3600).next(), 0);
        var resumed = QuestionContinuation.afterBudget(StateBehavior.AskForm.ASK, false, bounded, AT);
        var refused = QuestionContinuation.afterBudget(StateBehavior.AskForm.ASK, false, noResume, AT);

        assertAll(
                () -> assertEquals(QuestionContinuation.Form.RESUME, resumed.form(),
                        "a budget-ended hold suspends where it may resume"),
                () -> assertEquals(FallbackReason.NOT_ALLOWED, refused.fallbackReason(),
                        "without a resume the budget fallback is not_allowed"));
    }

    @Test
    @DisplayName("a state without an ask link files no question to continue")
    void withoutAsk() {
        var bounds = bounds(Generators.integers(1, 3600).next(), 0);

        assertThrows(IllegalArgumentException.class,
                () -> QuestionContinuation.decide(StateBehavior.AskForm.NONE, false, bounds, AT),
                "a state without an ask link is refused");
    }

    @Test
    @DisplayName("a fallback records no continuation form")
    void fallbackHasNoRecordForm() {
        var decision = QuestionContinuation.fallback(FallbackReason.RESUME_EXPIRED);

        assertAll(
                () -> assertTrue(decision.recordForm().isEmpty(), "a fallback names no record form"),
                () -> assertEquals(FallbackReason.RESUME_EXPIRED, decision.fallbackReason(),
                        "the fallback names RESUME_EXPIRED"));
    }

    @Test
    @DisplayName("a hold and a resume name their queue-record form, a fallback names none")
    void recordForms() {
        var hold = QuestionContinuation.decide(StateBehavior.AskForm.ASK, false,
                bounds(Generators.integers(1, 3600).next(), 0), AT);
        var resume = QuestionContinuation.decide(StateBehavior.AskForm.ASK, false,
                bounds(0, Generators.integers(1, 7200).next()), AT);

        assertAll(
                () -> assertEquals(QueueTaskRecord.ContinuationForm.HOLD, hold.recordForm().orElseThrow(),
                        "a hold names the HOLD record form"),
                () -> assertEquals(QueueTaskRecord.ContinuationForm.RESUME, resume.recordForm().orElseThrow(),
                        "a resume names the RESUME record form"));
    }
}
