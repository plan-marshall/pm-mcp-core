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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import de.planmarshall.core.service.AuditEvent;

/**
 * The recurring-waiver count over the audit log (Timeouts &amp; Budgets § One Cleanup; Phase Workflows § Planning
 * Transition Guards, Recurring Waivers): per gate identifier, the project-scoped plans that waived it in the last 90
 * days, and the gates waived in three or more plans.
 * <p>
 * The reader reads the audit log only — the current {@code logs/audit.jsonl} and every rotated
 * {@code logs/audit-*.jsonl} file, the audit index excluded — never a plan's stores, so a plan the cleanup has deleted
 * still counts while its audit record is kept. Only {@code waiver_waived} records count; the record carries the
 * project, the plan and the gate in its details, and a plan is its project and its plan id together.
 *
 * @since 0.1
 */
public final class RecurringWaivers {

    /** The window of the count, in days. */
    public static final int WINDOW_DAYS = 90;

    /** The number of plans at which a waived gate is a recurring waiver. */
    public static final int RECURRING_PLANS = 3;

    private static final String LOGS = "logs";
    private static final String AUDIT_PREFIX = "audit-";
    private static final String AUDIT_SUFFIX = ".jsonl";
    private static final String AUDIT_INDEX = "audit-index.jsonl";

    private final Path base;
    private final Clock clock;

    /**
     * @param base  the base directory of the runtime
     * @param clock the clock of the window's end
     */
    public RecurringWaivers(Path base, Clock clock) {
        this.base = Objects.requireNonNull(base, "base").toAbsolutePath().normalize();
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /** @return the count at the current instant of the clock */
    public Report count() {
        return count(clock.instant());
    }

    /**
     * Counts the {@code waiver_waived} records of the last 90 days before {@code now}.
     *
     * @param now the end of the window
     * @return the plans per gate and the recurring gates
     */
    public Report count(Instant now) {
        Objects.requireNonNull(now, "now");
        var start = now.minus(WINDOW_DAYS, ChronoUnit.DAYS);
        var plansByGate = new LinkedHashMap<String, Set<Plan>>();
        var log = new AuditLog(base, AuditAnchor.NONE, clock, "recurring-waivers");
        collect(log.snapshot(), start, now, plansByGate);
        for (var file : rotatedFiles()) {
            StoreSnapshot.read(file).content()
                    .ifPresent(bytes -> collectLines(file, completeLines(bytes), start, now, plansByGate));
        }
        return Report.of(plansByGate);
    }

    private void collect(JsonlStoreFile.Content content, Instant start, Instant now,
            Map<String, Set<Plan>> plansByGate) {
        for (var line : content.lines()) {
            try {
                accept(AuditCodec.readRecord(content.store(), line.content()), start, now, plansByGate);
            } catch (StoreRefusal _) {
                // an unreadable line is no waiver record
            }
        }
    }

    private void collectLines(Path file, List<byte[]> lines, Instant start, Instant now,
            Map<String, Set<Plan>> plansByGate) {
        for (var line : lines) {
            try {
                accept(AuditCodec.readRecord(file, line), start, now, plansByGate);
            } catch (StoreRefusal _) {
                // an unreadable line is no waiver record
            }
        }
    }

    private static List<byte[]> completeLines(byte[] content) {
        var lines = new ArrayList<byte[]>();
        var start = 0;
        for (var index = 0; index < content.length; index++) {
            if (content[index] == '\n') {
                lines.add(Arrays.copyOfRange(content, start, index));
                start = index + 1;
            }
        }
        return lines;
    }

    private void accept(AuditRecord auditRecord, Instant start, Instant now,
            Map<String, Set<Plan>> plansByGate) {
        if (!AuditEvent.WAIVER_WAIVED.equals(auditRecord.event())) {
            return;
        }
        var timestamp = auditRecord.timestamp();
        if (timestamp.isBefore(start) || timestamp.isAfter(now)) {
            return;
        }
        var projectId = stringDetail(auditRecord, AuditEvent.DETAIL_PROJECT_ID);
        var planId = stringDetail(auditRecord, AuditEvent.DETAIL_PLAN_ID);
        var gate = stringDetail(auditRecord, AuditEvent.DETAIL_GATE);
        if (projectId.isEmpty() || planId.isEmpty() || gate.isEmpty()) {
            return;
        }
        plansByGate.computeIfAbsent(gate.get(), ignored -> new LinkedHashSet<>())
                .add(new Plan(projectId.get(), planId.get()));
    }

    private static Optional<String> stringDetail(AuditRecord auditRecord, String key) {
        return auditRecord.details().get(key) instanceof String text ? Optional.of(text) : Optional.empty();
    }

    private List<Path> rotatedFiles() {
        var logs = base.resolve(LOGS);
        if (!Files.isDirectory(logs, LinkOption.NOFOLLOW_LINKS)) {
            return List.of();
        }
        try (Stream<Path> entries = Files.list(logs)) {
            return entries.filter(file -> {
                var name = file.getFileName().toString();
                return name.startsWith(AUDIT_PREFIX) && name.endsWith(AUDIT_SUFFIX)
                        && !AUDIT_INDEX.equals(name) && Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS);
            }).toList();
        } catch (IOException e) {
            throw new UncheckedIOException("The audit log directory cannot be listed: " + logs, e);
        }
    }

    /**
     * One plan that waived a gate: its project and its plan id, because a plan id is unique only within a project.
     *
     * @param projectId the project the plan belongs to
     * @param planId    the plan id within the project
     * @since 0.1
     */
    public record Plan(String projectId, String planId) {

        /** @throws NullPointerException if a component is {@code null} */
        public Plan {
            Objects.requireNonNull(projectId, "projectId");
            Objects.requireNonNull(planId, "planId");
        }
    }

    /**
     * The recurring-waiver count: the plans that waived each gate in the window, and the gates waived in three or more
     * plans.
     *
     * @param plansByGate the project-scoped plans per gate identifier, in the order the gates were first seen
     * @param recurring   the gate identifiers waived in three or more plans
     * @since 0.1
     */
    public record Report(Map<String, Set<Plan>> plansByGate, Set<String> recurring) {

        /** @throws NullPointerException if a component is {@code null} */
        public Report {
            var copied = new LinkedHashMap<String, Set<Plan>>();
            Objects.requireNonNull(plansByGate, "plansByGate")
                    .forEach((gate, plans) -> copied.put(gate, Set.copyOf(plans)));
            plansByGate = Collections.unmodifiableMap(copied);
            recurring = Set.copyOf(Objects.requireNonNull(recurring, "recurring"));
        }

        static Report of(Map<String, Set<Plan>> plansByGate) {
            var recurring = new LinkedHashSet<String>();
            plansByGate.forEach((gate, plans) -> {
                if (plans.size() >= RECURRING_PLANS) {
                    recurring.add(gate);
                }
            });
            return new Report(plansByGate, recurring);
        }

        /**
         * @param gate a gate identifier
         * @return the project-scoped plans that waived the gate in the window
         */
        public Set<Plan> plans(String gate) {
            return plansByGate.getOrDefault(Objects.requireNonNull(gate, "gate"), Set.of());
        }

        /**
         * @param gate a gate identifier
         * @return whether the gate was waived in three or more plans
         */
        public boolean isRecurring(String gate) {
            return recurring.contains(Objects.requireNonNull(gate, "gate"));
        }
    }
}
