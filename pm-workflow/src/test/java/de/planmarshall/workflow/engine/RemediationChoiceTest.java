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

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.WorkflowStatus.LastRetry;
import de.planmarshall.workflow.engine.RemediationChoice.Accepted;
import de.planmarshall.workflow.engine.RemediationChoice.ArtifactComparison;
import de.planmarshall.workflow.engine.RemediationChoice.Refused;
import de.planmarshall.workflow.engine.RemediationOffer.CeilingSource;
import de.planmarshall.workflow.engine.RemediationOffer.Counter;
import de.planmarshall.workflow.verify.RemediationAction;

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
                context(ArtifactComparison.CHANGED, null, Set.of(FINGERPRINT)));
        var fix = RemediationChoice.validate(RemediationAction.FIX, null, "change the code", null, null,
                context(ArtifactComparison.CHANGED, null, Set.of()));
        var loopBack = RemediationChoice.validate(RemediationAction.LOOP_BACK, null, null, "enter Phase 5", null,
                context(ArtifactComparison.CHANGED, null, Set.of()));
        var waiver = RemediationChoice.validate(RemediationAction.REQUEST_WAIVER, null, null, null, "waive the gate",
                context(ArtifactComparison.CHANGED, null, Set.of()));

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
                context(ArtifactComparison.CHANGED, null, Set.of()));
        var summary = RemediationChoice.validate(RemediationAction.FIX, null, "", null, null,
                context(ArtifactComparison.CHANGED, null, Set.of()));
        var longSummary = RemediationChoice.validate(RemediationAction.FIX, null, "x".repeat(501), null, null,
                context(ArtifactComparison.CHANGED, null, Set.of()));
        var rationale = RemediationChoice.validate(RemediationAction.REQUEST_WAIVER, null, null, null, null,
                context(ArtifactComparison.CHANGED, null, Set.of()));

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

    @ParameterizedTest
    @EnumSource(value = ArtifactComparison.class, names = {"UNCHANGED", "NOT_COMPARED"})
    @DisplayName("an artifact that is unchanged or was not compared is refused fix_unchanged for fix and loop_back")
    void artifactWithoutAChangeRefusedFixUnchanged(ArtifactComparison artifact) {
        var fix = RemediationChoice.validate(RemediationAction.FIX, null, "change", null, null,
                context(artifact, null, Set.of()));
        var loopBack = RemediationChoice.validate(RemediationAction.LOOP_BACK, null, null, "loop", null,
                context(artifact, null, Set.of()));
        var retry = RemediationChoice.validate(RemediationAction.RETRY, "flaky", null, null, null,
                context(artifact, null, Set.of()));

        assertAll("the refusals without a shown change",
                () -> assertEquals(RemediationChoice.FIX_UNCHANGED,
                        assertInstanceOf(Refused.class, fix, "the fix without a change is refused").code(),
                        "a fix without a shown change is fix_unchanged"),
                () -> assertEquals(RemediationChoice.FIX_UNCHANGED,
                        assertInstanceOf(Refused.class, loopBack, "the loop-back without a change is refused").code(),
                        "a loop_back without a change is fix_unchanged"),
                () -> assertInstanceOf(Accepted.class, retry, "a retry changes no artifact and is accepted"));
    }

    @Test
    @DisplayName("a retry over the same fingerprints with the same reason is not applicable")
    void retryNotApplicableOverSameFingerprints() {
        var lastRetry = new LastRetry("flaky", List.of(FINGERPRINT));
        var refused = RemediationChoice.validate(RemediationAction.RETRY, "flaky", null, null, null,
                context(ArtifactComparison.CHANGED, lastRetry, Set.of(FINGERPRINT)));
        var otherReason = RemediationChoice.validate(RemediationAction.RETRY, "timeout", null, null, null,
                context(ArtifactComparison.CHANGED, lastRetry, Set.of(FINGERPRINT)));

        assertAll("the retry refusal",
                () -> assertEquals(RemediationChoice.RETRY_NOT_APPLICABLE,
                        assertInstanceOf(Refused.class, refused, "the repeated retry is refused").code(),
                        "the same fingerprints after the same reason are refused"),
                () -> assertInstanceOf(Accepted.class, otherReason,
                        "another reason over the same fingerprints is accepted"));
    }

    @ParameterizedTest
    @EnumSource(RemediationAction.class)
    @DisplayName("an action the decision did not offer is refused with a valid text, and accepted once it is offered")
    void onlyAnOfferedActionIsAccepted(RemediationAction action) {
        var others = EnumSet.complementOf(EnumSet.of(action));

        var refused = assertInstanceOf(Refused.class, valid(action, others), "the action not offered is refused");
        var accepted = assertInstanceOf(Accepted.class, valid(action, EnumSet.of(action)),
                "the offered action is accepted");

        assertAll("the offered set",
                () -> assertEquals(RemediationChoice.ACTION_NOT_OFFERED, refused.code(),
                        "the refusal has a code of its own"),
                () -> assertEquals("action", refused.field(), "the refusal names the action field"),
                () -> assertEquals(action, accepted.action(), "the offered action is the accepted one"));
    }

    @Test
    @DisplayName("an action whose budget is spent and one the call does not bind are refused against the offer")
    void spentAndUnboundActionsAreRefused() {
        var ceiling = Generators.integers(1, 5).next();
        var offered = RemediationOffer.offer(Set.of(RemediationAction.RETRY, RemediationAction.FIX),
                Map.of(RemediationAction.RETRY, new Counter(0, ceiling, CeilingSource.CALL_ARGUMENT),
                        RemediationAction.FIX, new Counter(ceiling, ceiling, CeilingSource.CALL_ARGUMENT)),
                true, false, false).offered();

        assertAll("the offer of the unit",
                () -> assertInstanceOf(Accepted.class, valid(RemediationAction.RETRY, offered),
                        "the action with budget left is accepted"),
                () -> assertInstanceOf(Refused.class, valid(RemediationAction.FIX, offered),
                        "the action with a spent budget is refused"),
                () -> assertInstanceOf(Refused.class, valid(RemediationAction.LOOP_BACK, offered),
                        "the action the call does not bind is refused"));
    }

    private static RemediationChoice.Validation valid(RemediationAction action, Set<RemediationAction> offered) {
        return RemediationChoice.validate(action, "flaky", "change the code", "enter Phase 5", "waive the gate",
                RemediationChoice.AttemptContext.builder().offered(offered).artifact(ArtifactComparison.CHANGED)
                        .currentFingerprints(Set.of()).build());
    }

    private static RemediationChoice.AttemptContext context(ArtifactComparison artifact, LastRetry lastRetry,
            Set<String> fingerprints) {
        return RemediationChoice.AttemptContext.builder().offered(EnumSet.allOf(RemediationAction.class))
                .artifact(artifact).lastRetry(lastRetry).currentFingerprints(fingerprints).build();
    }
}
