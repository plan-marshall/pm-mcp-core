/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.verify;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.WaiverRecord;
import de.planmarshall.core.store.WaiverRequest;
import de.planmarshall.core.store.WaiverRequestOutcome;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.dsl.ParseResult;
import de.planmarshall.workflow.dsl.WorkflowParser;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * A waiver request ends by the operator's act, and one of those acts is the decline (Workflow DSL, Waivers, Waiver
 * Requests): the waiver wait has no expiry by time, and its {@code declined} outcome leaves it on the unit's exhausted
 * transition.
 */
@EnableGeneratorController
@DisplayName("Waiver request decline")
class WaiverDeclineTest {

    @Test
    @DisplayName("Should route the declined waiver request out of the waiver wait")
    void declinedLeavesTheWaiverWait() {
        var parsed = WorkflowParser.parse("remediation-qgate-findings.pmwf",
                VerifyFixtures.read("unit-fixtures/defaults/remediation-qgate-findings.pmwf"), UnitOrigin.DEFAULT);
        var unit = assertInstanceOf(ParseResult.Parsed.class, parsed, "the remediation unit follows the grammar")
                .definition();
        var wait = unit.states().get("remediation-qgate.waiver-wait");

        var job = assertInstanceOf(StateBehavior.JobStep.class, wait.behavior(),
                "the waiver wait is a job step");
        var declined = job.transitions().stream().filter(transition -> "declined".equals(transition.outcomeName()))
                .toList();
        assertAll(
                () -> assertTrue(job.composite(), "the waiver wait is a composite job"),
                () -> assertEquals(1, declined.size(), "the waiver wait has one declined outcome"),
                () -> assertEquals("remediation-qgate.exhausted", declined.getFirst().targetStateId(),
                        "declined leaves on the exhausted transition"),
                () -> assertTrue(job.transitions().stream()
                                .noneMatch(transition -> "expired".equals(transition.outcomeName())),
                        "no waiver request ends by time"),
                () -> assertEquals("declined", WaiverRequestOutcome.DECLINED.wireName(),
                        "the declined outcome is named declined"),
                () -> assertEquals(List.of(WaiverRequestOutcome.WAIVED, WaiverRequestOutcome.RAISED,
                                WaiverRequestOutcome.DECLINED, WaiverRequestOutcome.CANCELLED),
                        List.of(WaiverRequestOutcome.values()),
                        "the outcome vocabulary is closed and ordered"));
    }

    @Test
    @DisplayName("Should keep a declined waiver request as the request's outcome in the status document")
    void declinedRequestRoundTrips() {
        var requested = Instant.parse("2026-10-26T10:00:00Z");
        var requestId = "WR-" + Generators.integers(1, 999_999).next();
        var gate = "gate-" + WorkflowGenerators.identifiers(1, 8).next();
        var policy = "remediation-" + WorkflowGenerators.identifiers(1, 8).next();
        var rationale = CoreGenerators.punctuatedTexts(1, 80).next();
        var answerReason = CoreGenerators.punctuatedTexts(1, 80).next();
        var declined = new WaiverRequest(requestId, gate, policy, rationale, null, requested,
                WaiverRequestOutcome.DECLINED, null,
                new WaiverRequest.Answered(WaiverRecord.Channel.WEB, "dev-0123456789ab", answerReason,
                        requested.plusSeconds(Generators.integers(1, 3600).next())),
                null);
        var status = WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN)
                .scopeId("waiver-" + Generators.integers(1, 999_999).next())
                .phase("phase-5-execute")
                .state("execute.wait")
                .callStack(List.of())
                .policyCounters(Map.of())
                .waiverRequests(List.of(declined))
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .createdAt(requested)
                .phaseEnteredAt(requested)
                .updatedAt(requested)
                .retained(Map.of())
                .build();

        var read = WorkflowStatusCodec.read(Path.of("status.json"), WorkflowStatusCodec.write(status));

        assertAll(
                () -> assertEquals(1, read.waiverRequests().size(), "the status keeps the one waiver request"),
                () -> assertEquals(WaiverRequestOutcome.DECLINED, read.waiverRequests().getFirst().outcome(),
                        "the request keeps its declined outcome"),
                () -> assertEquals(rationale, read.waiverRequests().getFirst().rationale(),
                        "the rationale survives the round trip"),
                () -> assertEquals(answerReason,
                        read.waiverRequests().getFirst().answered().reason(),
                        "the answer reason survives the round trip"));
    }
}
