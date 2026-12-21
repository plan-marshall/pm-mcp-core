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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.util.List;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.WorkflowStatus.LastRetry;
import de.planmarshall.workflow.engine.RemediationChoice.Accepted;
import de.planmarshall.workflow.engine.RemediationChoice.Refused;

/**
 * The validation of the model's remediation choice (Workflow DSL Specification § Unit Template item 6). The wire names
 * of the reason enumeration and the fingerprint are contract values.
 */
@EnableGeneratorController
@DisplayName("RemediationChoice")
class RemediationChoiceTest {

    private static final String FINGERPRINT = "a".repeat(64);

    @Test
    @DisplayName("a valid choice of each action is accepted")
    void validChoicesAccepted() {
        var retry = RemediationChoice.validate(RemediationAction.RETRY, "flaky", null, null, null,
                context(false, null, Set.of(FINGERPRINT)));
        var fix = RemediationChoice.validate(RemediationAction.FIX, null, "change the code", null, null,
                context(false, null, Set.of()));
        var loopBack = RemediationChoice.validate(RemediationAction.LOOP_BACK, null, null, "enter Phase 5", null,
                context(false, null, Set.of()));
        var waiver = RemediationChoice.validate(RemediationAction.REQUEST_WAIVER, null, null, null, "waive the gate",
                context(false, null, Set.of()));

        assertAll("the accepted choices",
                () -> assertEquals(RemediationAction.RETRY,
                        assertInstanceOf(Accepted.class, retry, "the retry choice is accepted").action(),
                        "retry with a closed reason is accepted"),
                () -> assertEquals("flaky",
                        assertInstanceOf(Accepted.class, retry, "the retry choice is accepted").detail(),
                        "the retry reason is kept"),
                () -> assertEquals(RemediationAction.FIX,
                        assertInstanceOf(Accepted.class, fix, "the fix choice is accepted").action(),
                        "fix with a summary is accepted"),
                () -> assertEquals(RemediationAction.LOOP_BACK,
                        assertInstanceOf(Accepted.class, loopBack, "the loop-back is accepted").action(),
                        "loop_back with a summary is accepted"),
                () -> assertEquals(RemediationAction.REQUEST_WAIVER,
                        assertInstanceOf(Accepted.class, waiver, "the waiver choice is accepted").action(),
                        "request_waiver with a rationale is accepted"));
    }

    @Test
    @DisplayName("an invalid choice is refused with the field named")
    void invalidChoiceNamesField() {
        var reason = RemediationChoice.validate(RemediationAction.RETRY, "because", null, null, null,
                context(false, null, Set.of()));
        var summary = RemediationChoice.validate(RemediationAction.FIX, null, "", null, null,
                context(false, null, Set.of()));
        var longSummary = RemediationChoice.validate(RemediationAction.FIX, null, "x".repeat(501), null, null,
                context(false, null, Set.of()));
        var rationale = RemediationChoice.validate(RemediationAction.REQUEST_WAIVER, null, null, null, null,
                context(false, null, Set.of()));

        assertAll("the field-named refusals",
                () -> assertEquals("reason",
                        assertInstanceOf(Refused.class, reason, "the invalid reason is refused").field(),
                        "an invalid retry reason names the reason field"),
                () -> assertEquals("summary",
                        assertInstanceOf(Refused.class, summary, "the empty summary is refused").field(),
                        "an empty fix summary names the summary field"),
                () -> assertEquals("summary",
                        assertInstanceOf(Refused.class, longSummary, "the long summary is refused").field(),
                        "a summary over 500 characters names the summary field"),
                () -> assertEquals("rationale",
                        assertInstanceOf(Refused.class, rationale, "the missing rationale is refused").field(),
                        "a missing waiver rationale names the rationale field"));
    }

    @Test
    @DisplayName("an unchanged artifact is refused fix_unchanged for fix and loop_back")
    void unchangedArtifactRefusedFixUnchanged() {
        var fix = RemediationChoice.validate(RemediationAction.FIX, null, "change", null, null,
                context(true, null, Set.of()));
        var loopBack = RemediationChoice.validate(RemediationAction.LOOP_BACK, null, null, "loop", null,
                context(true, null, Set.of()));

        assertAll("the unchanged refusals",
                () -> assertEquals(RemediationChoice.FIX_UNCHANGED,
                        assertInstanceOf(Refused.class, fix, "the unchanged fix is refused").code(),
                        "fix of an unchanged artifact is fix_unchanged"),
                () -> assertEquals(RemediationChoice.FIX_UNCHANGED,
                        assertInstanceOf(Refused.class, loopBack, "the unchanged loop-back is refused").code(),
                        "loop_back of an unchanged artifact is fix_unchanged"));
    }

    @Test
    @DisplayName("a retry over the same fingerprints with the same reason is not applicable")
    void retryNotApplicableOverSameFingerprints() {
        var lastRetry = new LastRetry("flaky", List.of(FINGERPRINT));
        var refused = RemediationChoice.validate(RemediationAction.RETRY, "flaky", null, null, null,
                context(false, lastRetry, Set.of(FINGERPRINT)));
        var otherReason = RemediationChoice.validate(RemediationAction.RETRY, "timeout", null, null, null,
                context(false, lastRetry, Set.of(FINGERPRINT)));

        assertAll("the retry refusal",
                () -> assertEquals(RemediationChoice.RETRY_NOT_APPLICABLE,
                        assertInstanceOf(Refused.class, refused, "the repeated retry is refused").code(),
                        "the same fingerprints after the same reason are refused"),
                () -> assertInstanceOf(Accepted.class, otherReason,
                        "another reason over the same fingerprints is accepted"));
    }

    private static RemediationChoice.AttemptContext context(boolean unchanged, LastRetry lastRetry,
            Set<String> fingerprints) {
        return new RemediationChoice.AttemptContext(unchanged, lastRetry, fingerprints);
    }
}
