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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The recurring-waiver count over the audit log (Timeouts &amp; Budgets § One Cleanup; Phase Workflows § Recurring
 * Waivers): a gate waived in three plans in the last 90 days is recurring and one in two plans is not; a record older
 * than 90 days is not counted; rotated audit files contribute; and the count is the same after the waiving plans'
 * stores are deleted, because the reader reads the audit records alone.
 */
@EnableGeneratorController
@DisplayName("Recurring waivers")
class RecurringWaiversTest {

    @TempDir
    Path base;

    private Path logs;
    private Instant now;
    private Instant old;
    private String actor;

    @BeforeEach
    void createLogs() throws IOException {
        logs = Files.createDirectories(base.resolve("logs"));
        now = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 2_000_000_000L).next());
        old = now.minus(RecurringWaivers.WINDOW_DAYS + 1L, ChronoUnit.DAYS);
        actor = Generators.letterStrings(3, 12).next();
    }

    private static String planId() {
        return "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
    }

    private static String gateId() {
        return "gate-" + CoreGenerators.lowerCaseWords(2, 8).next();
    }

    private static List<String> distinctPlanIds(int count) {
        var ids = new LinkedHashSet<String>();
        while (ids.size() < count) {
            ids.add(planId());
        }
        return List.copyOf(ids);
    }

    private static List<String> distinctGateIds(int count) {
        var ids = new LinkedHashSet<String>();
        while (ids.size() < count) {
            ids.add(gateId());
        }
        return List.copyOf(ids);
    }

    private static String eventId(int number) {
        return "00000000-0000-7000-8000-" + "%012x".formatted(number);
    }

    private String waiverRecord(int number, String plan, String gate, Instant at) {
        var auditRecord = AuditRecord.builder()
                .eventId(eventId(number))
                .prevHash(AuditCodec.GENESIS_HASH)
                .timestamp(at)
                .category(AuditRecord.Category.OPERATOR)
                .event(AuditEvent.WAIVER_WAIVED)
                .actor(actor)
                .outcome(AuditRecord.Outcome.SUCCEEDED)
                .details(Map.of(AuditEvent.DETAIL_PLAN_ID, plan,
                        AuditEvent.DETAIL_WAIVER_ID, "W-" + Generators.integers(1, 999_999).next(),
                        AuditEvent.DETAIL_GATE, gate, AuditEvent.DETAIL_MODE, "once",
                        AuditEvent.DETAIL_REASON_CLASS, "timeout"))
                .build();
        return new String(AuditCodec.writeRecord(auditRecord), UTF_8);
    }

    private static void writeLines(Path file, String... lines) throws IOException {
        Files.writeString(file, String.join("\n", lines) + "\n", UTF_8);
    }

    private RecurringWaivers reader() {
        return new RecurringWaivers(base, Clock.fixed(now, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("a gate waived in three plans is recurring and one in two plans is not")
    void recurringAndNonRecurring() throws Exception {
        var gates = distinctGateIds(2);
        var gateA = gates.get(0);
        var gateB = gates.get(1);
        var plansA = distinctPlanIds(3);
        var plansB = distinctPlanIds(2);
        var at = now.minusSeconds(Generators.longs(1, 3600).next());
        writeLines(logs.resolve("audit.jsonl"),
                waiverRecord(1, plansA.get(0), gateA, at),
                waiverRecord(2, plansA.get(1), gateA, at),
                waiverRecord(3, plansA.get(2), gateA, at),
                waiverRecord(4, plansB.get(0), gateB, at),
                waiverRecord(5, plansB.get(1), gateB, at));

        var report = reader().count();

        assertAll("the recurring count",
                () -> assertTrue(report.isRecurring(gateA), "the gate waived in three plans recurs"),
                () -> assertFalse(report.isRecurring(gateB), "the gate waived in two plans does not recur"),
                () -> assertEquals(Set.copyOf(plansA), report.plans(gateA),
                        "the plans that waived the gate are named"),
                () -> assertEquals(Set.copyOf(plansB), report.plans(gateB),
                        "the two plans of the second gate are named"));
    }

    @Test
    @DisplayName("a record older than 90 days is not counted")
    void oldRecordIsNotCounted() throws Exception {
        var gate = gateId();
        var plans = distinctPlanIds(3);
        writeLines(logs.resolve("audit.jsonl"),
                waiverRecord(1, plans.get(0), gate, old),
                waiverRecord(2, plans.get(1), gate, old),
                waiverRecord(3, plans.get(2), gate, old));

        var report = reader().count();

        assertAll("the old records",
                () -> assertFalse(report.isRecurring(gate), "a gate waived only before the window does not recur"),
                () -> assertTrue(report.plans(gate).isEmpty(), "no old plan is counted"));
    }

    @Test
    @DisplayName("a rotated audit file contributes its records of the window")
    void rotatedAuditFilesContribute() throws Exception {
        var gate = gateId();
        var plans = distinctPlanIds(3);
        writeLines(logs.resolve("audit.jsonl"),
                waiverRecord(1, plans.get(0), gate, now.minusSeconds(3600)),
                waiverRecord(2, plans.get(1), gate, now.minusSeconds(3600)));
        writeLines(logs.resolve("audit-audit-0001.jsonl"),
                waiverRecord(3, plans.get(2), gate, now.minusSeconds(7200)));

        var report = reader().count();

        assertTrue(report.isRecurring(gate), "the rotated record completes the three plans");
    }

    @Test
    @DisplayName("the count is the same after the waiving plans' stores are deleted")
    void countSameAfterStoresDeleted() throws Exception {
        var gate = gateId();
        var plans = distinctPlanIds(3);
        var at = now.minusSeconds(Generators.longs(1, 3600).next());
        writeLines(logs.resolve("audit.jsonl"),
                waiverRecord(1, plans.get(0), gate, at),
                waiverRecord(2, plans.get(1), gate, at),
                waiverRecord(3, plans.get(2), gate, at));
        var stores = new ArrayList<Path>();
        for (var plan : plans) {
            var file = base.resolve("projects").resolve(plan).resolve("status.json");
            Files.createDirectories(file.getParent());
            Files.writeString(file, "{}", UTF_8);
            stores.add(file);
        }
        var before = reader().count();

        for (var file : stores) {
            Files.delete(file);
        }
        var after = reader().count();

        assertEquals(before, after, "the count is the same after the stores are deleted");
    }

    @Test
    @DisplayName("the waiver audit events carry the operator category and the five details")
    void waiverAuditEvents() {
        var plan = planId();
        var waiverId = "W-" + Generators.integers(1, 999_999).next();
        var gate = gateId();
        var mode = Generators.letterStrings(3, 12).next();
        var reasonClass = Generators.letterStrings(3, 12).next();
        var waived = AuditEvent.waiverWaived(plan, waiverId, gate, mode, reasonClass);
        var revoked = AuditEvent.waiverRevoked(plan, waiverId, gate, mode, reasonClass);

        assertAll("the waiver audit events",
                () -> assertEquals(AuditEvent.WAIVER_WAIVED, waived.event(), "the waived event is named"),
                () -> assertEquals(AuditEvent.WAIVER_REVOKED, revoked.event(), "the revoked event is named"),
                () -> assertEquals(AuditEvent.CATEGORY_OPERATOR, waived.category(),
                        "a waiver event is an operator record"),
                () -> assertEquals(Map.of(AuditEvent.DETAIL_PLAN_ID, plan, AuditEvent.DETAIL_WAIVER_ID, waiverId,
                                AuditEvent.DETAIL_GATE, gate, AuditEvent.DETAIL_MODE, mode,
                                AuditEvent.DETAIL_REASON_CLASS, reasonClass), waived.details(),
                        "the waiver record carries the five details"));
    }
}
