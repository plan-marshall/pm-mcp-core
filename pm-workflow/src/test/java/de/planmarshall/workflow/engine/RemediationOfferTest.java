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

import static org.easymock.EasyMock.capture;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.Set;


import org.easymock.Capture;
import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.findings.FixBalance;
import de.planmarshall.core.findings.RemediationClass;
import de.planmarshall.core.findings.RemediationRound;
import de.planmarshall.workflow.engine.RemediationOffer.CeilingSource;
import de.planmarshall.workflow.engine.RemediationOffer.Conservative;
import de.planmarshall.workflow.engine.RemediationOffer.Counter;
import de.planmarshall.workflow.engine.RemediationOffer.DecisionLog;
import de.planmarshall.workflow.engine.RemediationOffer.DecisionRecord;
import de.planmarshall.workflow.verify.RemediationAction;

/**
 * The server's offered remedies and the conservative fallback (Workflow DSL Specification § Unit Template items 4 to
 * 9). The decision-log port is an EasyMock double; the unit id, call site and task reason are contract values.
 */
@EnableGeneratorController
@DisplayName("RemediationOffer")
class RemediationOfferTest {

    private static final String UNIT = "remediation.ci-failure";
    private static final String CALL_SITE = "finalize.remediate-ci";

    private static Counter counter(String source) {
        return new Counter(0, 2, CeilingSource.valueOf(source));
    }

    @Test
    @DisplayName("one offered remedy is taken without a task")
    void oneRemedyTakenWithoutTask() {
        var outcome = RemediationOffer.offer(Set.of(RemediationAction.RETRY),
                Map.of(RemediationAction.RETRY, counter("CALL_ARGUMENT")), true, false, false);

        assertAll("the single remedy",
                () -> assertEquals(Set.of(RemediationAction.RETRY), outcome.offered(),
                        "the retry remedy is offered here"),
                () -> assertEquals(RemediationAction.RETRY, outcome.single(),
                        "the single remedy is taken without a task"),
                () -> assertFalse(outcome.createsTask(), "no decision task is created"),
                () -> assertFalse(outcome.exhausted(), "the unit is not exhausted"));
    }

    @Test
    @DisplayName("several offered remedies create the decision task")
    void severalRemediesCreateTask() {
        var outcome = RemediationOffer.offer(Set.of(RemediationAction.RETRY, RemediationAction.FIX),
                Map.of(RemediationAction.RETRY, counter("CALL_ARGUMENT"),
                        RemediationAction.FIX, counter("CALL_ARGUMENT")), true, false, false);

        assertAll("the decision task",
                () -> assertEquals(Set.of(RemediationAction.RETRY, RemediationAction.FIX), outcome.offered(),
                        "both remedies are offered"),
                () -> assertNull(outcome.single(), "no remedy is taken without a task"),
                () -> assertTrue(outcome.createsTask(), "a decision task is created"));
    }

    @Test
    @DisplayName("loop_back is offered only in the worktree and request_waiver only beside a bound remedy")
    void offerGuards() {
        var loopBackOutside = RemediationOffer.offer(Set.of(RemediationAction.LOOP_BACK),
                Map.of(RemediationAction.LOOP_BACK, counter("CALL_ARGUMENT")), false, false, false);
        var waiverAlone = RemediationOffer.offer(Set.of(RemediationAction.RETRY),
                Map.of(RemediationAction.RETRY, new Counter(2, 2, CeilingSource.WAIVER)), true, true, false);
        var waiverBeside = RemediationOffer.offer(Set.of(RemediationAction.RETRY),
                Map.of(RemediationAction.RETRY, counter("CALL_ARGUMENT")), true, true, false);

        assertAll("the offer guards",
                () -> assertTrue(loopBackOutside.exhausted(), "loop_back outside the worktree is not offered"),
                () -> assertTrue(waiverAlone.exhausted(), "request_waiver is never the only remedy"),
                () -> assertEquals(Set.of(RemediationAction.RETRY, RemediationAction.REQUEST_WAIVER),
                        waiverBeside.offered(), "request_waiver is offered beside a bound remedy"));
    }

    @Test
    @DisplayName("decide records each bound counter against its ceiling and the chosen remedy")
    void decideRecordsTheCounters() {
        DecisionLog log = createMock(DecisionLog.class);
        Capture<DecisionRecord> decisionRecord = newCapture();
        log.append(capture(decisionRecord));
        expectLastCall().once();
        replay(log);

        var outcome = RemediationOffer.decide(UNIT, CALL_SITE, RemediationOffer.DecisionRequest.builder()
                .boundActions(Set.of(RemediationAction.RETRY))
                .counters(Map.of(RemediationAction.RETRY, new Counter(1, 2, CeilingSource.WAIVER)))
                .inWorktree(true).gateWaivable(false).waiverPendingOrDeclined(false).build(), log);

        verify(log);
        assertAll("the decide record",
                () -> assertEquals(RemediationAction.RETRY, outcome.single(), "the single remedy is taken"),
                () -> assertEquals("remediation.decide", decisionRecord.getValue().point(),
                        "the decision point is decide"),
                () -> assertEquals(UNIT, decisionRecord.getValue().unitId(), "the unit is recorded"),
                () -> assertEquals("retry", decisionRecord.getValue().chosen(), "the chosen remedy is recorded"),
                () -> assertEquals(1, decisionRecord.getValue().counters().get("retry").used(),
                        "the used counter is kept"),
                () -> assertEquals(2, decisionRecord.getValue().counters().get("retry").ceiling(),
                        "the counter ceiling is kept in the record"),
                () -> assertEquals(CeilingSource.WAIVER, decisionRecord.getValue().counters().get("retry").source(),
                        "the ceiling source is kept in the record"));
    }

    @Test
    @DisplayName("the choose record carries the accepted action, detail, confidence and facts")
    void chooseRecordCarriesConfidence() {
        var balance = FixBalanceFacts.builder().round(FixBalance.Round.builder()
                .remediation(new RemediationRound(RemediationClass.CI_FAILURE, 1)).commitSha("1".repeat(40)).build())
                .complete(true).build();
        DecisionLog log = createMock(DecisionLog.class);
        Capture<DecisionRecord> decisionRecord = newCapture();
        log.append(capture(decisionRecord));
        expectLastCall().once();
        replay(log);

        RemediationOffer.appendChoose(UNIT, CALL_SITE, RemediationAction.FIX, "a summary",
                new RemediationOffer.ChoiceBasis(85, Map.of("failure", "compile"), balance), log);

        verify(log);
        assertAll("the choose record",
                () -> assertEquals("remediation.choose", decisionRecord.getValue().point(),
                        "the decision point is choose"),
                () -> assertEquals("fix", decisionRecord.getValue().chosen(), "the accepted action is recorded"),
                () -> assertEquals("a summary", decisionRecord.getValue().reason(), "the accepted detail is recorded"),
                () -> assertEquals(85, decisionRecord.getValue().confidence(), "the decision confidence is recorded"),
                () -> assertEquals("compile", decisionRecord.getValue().facts().get("failure"),
                        "the facts snapshot is kept"),
                () -> assertEquals(balance, decisionRecord.getValue().fixBalance(),
                        "what the choice was told of the last fix is kept"));
    }

    @Test
    @DisplayName("the conservative fallback takes the bound retry once per unit instance with its reason")
    void conservativeRetryOnceWithReason() {
        DecisionLog log = createMock(DecisionLog.class);
        Capture<DecisionRecord> first = newCapture();
        Capture<DecisionRecord> second = newCapture();
        log.append(capture(first));
        expectLastCall().once();
        log.append(capture(second));
        expectLastCall().once();
        replay(log);

        var outcome = RemediationOffer.conservative(UNIT, CALL_SITE, Set.of(RemediationAction.RETRY),
                counter("CALL_ARGUMENT"), false, "role_unqualified", log);
        var again = RemediationOffer.conservative(UNIT, CALL_SITE, Set.of(RemediationAction.RETRY),
                counter("CALL_ARGUMENT"), true, "role_unqualified", log);

        verify(log);
        assertAll("the conservative fallback",
                () -> assertEquals(Conservative.RETRY, outcome, "the first fallback takes the retry"),
                () -> assertEquals(Conservative.EXHAUSTED, again, "the second fallback ends exhausted"),
                () -> assertEquals("role_unqualified", first.getValue().reason(), "the task's reason is recorded"),
                () -> assertEquals("remediation.conservative", first.getValue().point(), "the point is conservative"),
                () -> assertEquals("exhausted", second.getValue().chosen(), "the second record names exhaustion"));
    }

    @Test
    @DisplayName("a unit without the retry action ends exhausted in the conservative fallback")
    void conservativeWithoutRetry() {
        DecisionLog log = createMock(DecisionLog.class);
        log.append(EasyMock.anyObject(DecisionRecord.class));
        expectLastCall().once();
        replay(log);

        var outcome = RemediationOffer.conservative("remediation.qgate-findings", "outline.remediate-qgate",
                Set.of(RemediationAction.FIX), counter("CALL_ARGUMENT"), false, "role_unqualified", log);

        verify(log);
        assertEquals(Conservative.EXHAUSTED, outcome, "a unit without retry ends exhausted");
    }
}
