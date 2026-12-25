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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The gap records in {@code gaps[]} of a plan's status document (Store Schemas § Gap Record): read strictly, refused
 * with their member named, and refused outside a plan scope.
 */
// The contract of this class is the wire form of the member: the documents are golden documents of gap-record.schema.json.
@DisplayName("Gap records of the status document")
class GapRecordTest {

    /** The gap of a spent budget with every member, an unset one as null (golden document). */
    static final String GAP = "{\"cause\":\"exhausted\",\"gate\":null,\"policy\":\"ci-failure\",\"budget\":\"fix_budget\","
            + "\"replan_id\":\"RP-1\",\"follow_up_id\":null,\"queue_task_id\":\"qt-0123456789abcdef\","
            + "\"task_reason\":\"attempts_spent\",\"condition\":null,\"step_out_cause\":null,\"question_id\":null,"
            + "\"deliverable_id\":null,\"request_id\":null,\"evidence_uri\":null,\"phase\":\"phase-6-finalize\","
            + "\"state_id\":\"replan.conservative\",\"recorded_at\":\"2026-10-12T10:03:00Z\"}";

    static String document(String gap) {
        return WorkflowStatusCodecTest.DOCUMENT.replace("\"waiver_requests\":[],",
                "\"waiver_requests\":[],\"gaps\":[" + gap + "],");
    }

    static Stream<Arguments> refusals() {
        return Stream.of(
                Arguments.of("a cause outside the closed set", GAP.replace("exhausted", "gave_up"), "'cause'"),
                Arguments.of("a budget beside another cause", GAP.replace("exhausted", "decided"), "'budget'"),
                Arguments.of("a step-out cause beside another cause",
                        GAP.replace("\"step_out_cause\":null", "\"step_out_cause\":\"oracle_failed\""),
                        "'step_out_cause'"),
                Arguments.of("a follow-up beside another cause",
                        GAP.replace("\"follow_up_id\":null", "\"follow_up_id\":\"FU-1\""), "'follow_up_id'"),
                Arguments.of("a task reason without its task",
                        GAP.replace("\"qt-0123456789abcdef\"", "null"), "'task_reason'"),
                Arguments.of("a task reason outside the closed set",
                        GAP.replace("attempts_spent", "tired"), "'task_reason'"),
                Arguments.of("a re-planning id outside its grammar", GAP.replace("RP-1", "R-1"), "'replan_id'"),
                Arguments.of("a question id outside its grammar",
                        GAP.replace("\"question_id\":null", "\"question_id\":\"Q-1\""), "'question_id'"),
                Arguments.of("a waiver request id outside its grammar",
                        GAP.replace("\"request_id\":null", "\"request_id\":\"W-1\""), "'request_id'"),
                Arguments.of("a missing state", GAP.replace("\"state_id\":\"replan.conservative\",", ""),
                        "'state_id'"),
                Arguments.of("an undeclared member", GAP.replace("\"gate\":null", "\"gate\":null,\"lane\":1"),
                        "'lane'"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusals")
    @DisplayName("a gap record outside its schema is refused with the member named")
    void refusesOutsideTheSchema(String name, String gap, String member) {
        var document = document(gap);

        var refusal = assertThrows(StoreRefusal.class, () -> ReplanRecordTest.read(document),
                "the document should be refused");

        assertTrue(refusal.getMessage().contains(member), "the refusal should name the member");
    }

    @Test
    @DisplayName("a document with gap records round-trips byte for byte")
    void roundTripsByteForByte() {
        var document = document(GAP + "," + GAP.replace("RP-1", "RP-2"));

        assertEquals(document, ReplanRecordTest.written(ReplanRecordTest.read(document)),
                "the document should be written as it was read");
    }

    @Test
    @DisplayName("gap records are refused outside a plan scope, and an empty list is no gap")
    void planScopeOnly() {
        var workspace = WorkflowStatusCodecTest.WORKSPACE.replace("\"active_jobs\":{}",
                "\"gaps\":[" + GAP + "],\"active_jobs\":{}");
        var none = document("");

        assertAll(
                () -> assertThrows(StoreRefusal.class, () -> ReplanRecordTest.read(workspace),
                        "a workspace document with a gap is refused"),
                () -> assertEquals(ReplanRecordTest.read(WorkflowStatusCodecTest.DOCUMENT),
                        ReplanRecordTest.read(none), "an empty list should read as no gap"));
    }
}
