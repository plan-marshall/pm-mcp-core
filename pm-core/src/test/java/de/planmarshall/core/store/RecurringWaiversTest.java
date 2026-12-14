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

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditEvent;

/**
 * The recurring-waiver count over the audit log (Timeouts &amp; Budgets § One Cleanup; Phase Workflows § Recurring
 * Waivers): a gate waived in three plans in the last 90 days is recurring and one in two plans is not; a record older
 * than 90 days is not counted; rotated audit files contribute; and the count is the same after the waiving plans'
 * stores are deleted, because the reader reads the audit records alone.
 */
@EnableGeneratorController
@DisplayName("Recurring waivers")
class RecurringWaiversTest {

    private static final Instant NOW = Instant.parse("2026-12-14T12:00:00Z");
    private static final Instant OLD = NOW.minus(RecurringWaivers.WINDOW_DAYS + 1L, ChronoUnit.DAYS);

    @TempDir
    Path base;

    private Path logs;

    @BeforeEach
    void createLogs() throws IOException {
        logs = Files.createDirectories(base.resolve("logs"));
    }

    private static String eventId(int number) {
        return "00000000-0000-7000-8000-" + "%012x".formatted(number);
    }

    private static String waiverRecord(int number, String plan, String gate, Instant at) {
        var auditRecord = AuditRecord.builder()
                .eventId(eventId(number))
                .prevHash(AuditCodec.GENESIS_HASH)
                .timestamp(at)
                .category(AuditRecord.Category.OPERATOR)
                .event(AuditEvent.WAIVER_WAIVED)
                .actor("operator")
                .outcome(AuditRecord.Outcome.SUCCEEDED)
                .details(Map.of(AuditEvent.DETAIL_PLAN_ID, plan, AuditEvent.DETAIL_WAIVER_ID, "W-" + number,
                        AuditEvent.DETAIL_GATE, gate, AuditEvent.DETAIL_MODE, "once",
                        AuditEvent.DETAIL_REASON_CLASS, "timeout"))
                .build();
        return new String(AuditCodec.writeRecord(auditRecord), UTF_8);
    }

    private void writeLines(Path file, String... lines) throws IOException {
        Files.writeString(file, String.join("\n", lines) + "\n", UTF_8);
    }

    private RecurringWaivers reader() {
        return new RecurringWaivers(base, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("a gate waived in three plans is recurring and one in two plans is not")
    void recurringAndNonRecurring() throws Exception {
        writeLines(logs.resolve("audit.jsonl"),
                waiverRecord(1, "plan-alpha", "gate-a", NOW.minusSeconds(3600)),
                waiverRecord(2, "plan-beta", "gate-a", NOW.minusSeconds(3600)),
                waiverRecord(3, "plan-gamma", "gate-a", NOW.minusSeconds(3600)),
                waiverRecord(4, "plan-alpha", "gate-b", NOW.minusSeconds(3600)),
                waiverRecord(5, "plan-beta", "gate-b", NOW.minusSeconds(3600)));

        var report = reader().count();

        assertAll("the recurring count",
                () -> assertTrue(report.isRecurring("gate-a"), "the gate waived in three plans recurs"),
                () -> assertFalse(report.isRecurring("gate-b"), "the gate waived in two plans does not recur"),
                () -> assertEquals(Set.of("plan-alpha", "plan-beta", "plan-gamma"), report.plans("gate-a"),
                        "the plans that waived the gate are named"),
                () -> assertEquals(Set.of("plan-alpha", "plan-beta"), report.plans("gate-b"),
                        "the two plans of the second gate are named"));
    }

    @Test
    @DisplayName("a record older than 90 days is not counted")
    void oldRecordIsNotCounted() throws Exception {
        writeLines(logs.resolve("audit.jsonl"),
                waiverRecord(1, "plan-alpha", "gate-a", OLD),
                waiverRecord(2, "plan-beta", "gate-a", OLD),
                waiverRecord(3, "plan-gamma", "gate-a", OLD));

        var report = reader().count();

        assertAll("the old records",
                () -> assertFalse(report.isRecurring("gate-a"), "a gate waived only before the window does not recur"),
                () -> assertTrue(report.plans("gate-a").isEmpty(), "no old plan is counted"));
    }

    @Test
    @DisplayName("a rotated audit file contributes its records of the window")
    void rotatedAuditFilesContribute() throws Exception {
        writeLines(logs.resolve("audit.jsonl"),
                waiverRecord(1, "plan-alpha", "gate-a", NOW.minusSeconds(3600)),
                waiverRecord(2, "plan-beta", "gate-a", NOW.minusSeconds(3600)));
        writeLines(logs.resolve("audit-audit-0001.jsonl"),
                waiverRecord(3, "plan-gamma", "gate-a", NOW.minusSeconds(7200)));

        var report = reader().count();

        assertTrue(report.isRecurring("gate-a"), "the rotated record completes the three plans");
    }

    @Test
    @DisplayName("the count is the same after the waiving plans' stores are deleted")
    void countSameAfterStoresDeleted() throws Exception {
        writeLines(logs.resolve("audit.jsonl"),
                waiverRecord(1, "plan-alpha", "gate-a", NOW.minusSeconds(3600)),
                waiverRecord(2, "plan-beta", "gate-a", NOW.minusSeconds(3600)),
                waiverRecord(3, "plan-gamma", "gate-a", NOW.minusSeconds(3600)));
        var stores = new ArrayList<Path>();
        for (var plan : List.of("plan-alpha", "plan-beta", "plan-gamma")) {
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
        var waived = AuditEvent.waiverWaived("plan-alpha", "W-1", "gate-a", "once", "timeout");
        var revoked = AuditEvent.waiverRevoked("plan-alpha", "W-1", "gate-a", "once", "timeout");

        assertAll("the waiver audit events",
                () -> assertEquals(AuditEvent.WAIVER_WAIVED, waived.event(), "the waived event is named"),
                () -> assertEquals(AuditEvent.WAIVER_REVOKED, revoked.event(), "the revoked event is named"),
                () -> assertEquals(AuditEvent.CATEGORY_OPERATOR, waived.category(),
                        "a waiver event is an operator record"),
                () -> assertEquals(Map.of(AuditEvent.DETAIL_PLAN_ID, "plan-alpha", AuditEvent.DETAIL_WAIVER_ID, "W-1",
                                AuditEvent.DETAIL_GATE, "gate-a", AuditEvent.DETAIL_MODE, "once",
                                AuditEvent.DETAIL_REASON_CLASS, "timeout"), waived.details(),
                        "the waiver record carries the five details"));
    }
}
