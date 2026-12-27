/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.service.NeedsOperatorSource.Entry;
import de.planmarshall.core.service.NeedsOperatorSource.Kind;
import de.planmarshall.core.store.AuditRecord;
import de.planmarshall.core.store.WorkflowStatus;

/**
 * The {@link HoldNeedsOperator} adapter: each of PLAN-CL-17's five hold kinds contributes one item per standing hold,
 * a cleared hold contributes none, and the {@code overdue} kind belongs to its own source.
 */
@DisplayName("Hold needs operator source")
class HoldNeedsOperatorTest {

    private static final Instant AT = Instant.parse("2026-10-29T08:00:00Z");
    private static final String PLAN_ID = "plan-fixture";

    private static Hold hold(HoldKind kind, Hold.Cause cause, String holdId) {
        return hold(kind, cause, holdId, AT);
    }

    private static Hold hold(HoldKind kind, Hold.Cause cause, String holdId, Instant since) {
        var builder = Hold.builder()
                .holdId(holdId)
                .kind(kind)
                .cause(cause)
                .since(since)
                .tried(List.of())
                .scopeType(AuditRecord.Scope.PLAN)
                .scopeId(PLAN_ID)
                .state("execute.task")
                .callPath(List.of());
        if (kind == HoldKind.INTEGRITY_HOLD) {
            builder.integrityCauses(List.of(
                    new WorkflowStatus.Integrity("store_tampered", "mcp/status.json", "a".repeat(64),
                            "b".repeat(64))));
        }
        return builder.build();
    }

    private static HoldNeedsOperator source(Hold... holds) {
        HoldNeedsOperator.HoldSource source = createMock(HoldNeedsOperator.HoldSource.class);
        expect(source.currentHolds()).andReturn(List.of(holds));
        replay(source);
        return new HoldNeedsOperator(source);
    }

    @Test
    @DisplayName("a hold of each of the five kinds yields one item of its kind")
    void fiveKindsYieldOneItemEach() {
        var integrity = hold(HoldKind.INTEGRITY_HOLD, Hold.Cause.STORE_TAMPERED, "hold-integrity");
        var stalled = hold(HoldKind.STALLED, Hold.Cause.NO_PROGRESS, "hold-stalled");
        var condition = hold(HoldKind.CONDITION, Hold.Cause.PRECONDITION_UNMET, "hold-condition");
        var held = hold(HoldKind.HELD, Hold.Cause.LOST, "hold-held");
        var landing = hold(HoldKind.LANDING_FAILED, Hold.Cause.EJECTED, "hold-landing");

        var entries = source(landing, held, condition, stalled, integrity).contributions();

        assertAll(
                () -> assertEquals(List.of(Kind.INTEGRITY_HOLD, Kind.STALLED, Kind.CONDITION, Kind.HELD,
                                Kind.LANDING_FAILED), entries.stream().map(Entry::kind).toList(),
                        "the five hold kinds come in closed order"),
                () -> assertEquals(List.of(1L, 1L, 1L, 1L, 1L), entries.stream().map(Entry::count).toList(),
                        "each standing hold yields one item"),
                () -> assertEquals("/api/v1/plans/" + PLAN_ID + "/holds/hold-stalled", entries.get(1).address(),
                        "the entry address names the first hold of its kind"));
    }

    @Test
    @DisplayName("a cleared hold contributes nothing and an overdue hold is ignored")
    void clearedAndOverdueContributeNothing() {
        var overdue = hold(HoldKind.OVERDUE, Hold.Cause.NO_CHANGE, "hold-overdue");

        var cleared = source();
        var onlyOverdue = source(overdue);

        assertAll(
                () -> assertTrue(cleared.contributions().isEmpty(), "a cleared source contributes no entry"),
                () -> assertTrue(onlyOverdue.contributions().isEmpty(), "the overdue kind belongs to its own source"));
    }

    @Test
    @DisplayName("two standing holds of one kind yield one entry with count two")
    void twoHoldsOfOneKindCountTwo() {
        var first = hold(HoldKind.STALLED, Hold.Cause.NO_PROGRESS, "hold-1", AT.plusSeconds(60));
        var second = hold(HoldKind.STALLED, Hold.Cause.NO_PROGRESS, "hold-2");

        var entries = source(first, second).contributions();

        assertAll(
                () -> assertEquals(1, entries.size(), "two holds of one kind form one entry"),
                () -> assertEquals(Kind.STALLED, entries.getFirst().kind(), "the entry is the stalled kind"),
                () -> assertEquals(2L, entries.getFirst().count(), "the entry counts both stalled holds"),
                () -> assertEquals("/api/v1/plans/" + PLAN_ID + "/holds/hold-1", entries.getFirst().address(),
                        "the address names the first stalled hold"),
                () -> assertEquals(AT, entries.getFirst().since(), "the entry waits since the older hold began"));
    }
}
