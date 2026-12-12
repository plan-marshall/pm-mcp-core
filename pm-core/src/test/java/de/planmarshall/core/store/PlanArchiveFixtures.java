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

import de.cuioss.test.generator.Generators;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The plan directories and status documents the plan-archive tests build: one status of a chosen phase and outcome and
 * the parts of a plan directory the archive must carry along. The phase and outcome values are the closed schema
 * values; the content of a part and the write instant are generated.
 */
@UtilityClass
class PlanArchiveFixtures {

    /**
     * The parts of a plan directory the archive carries, at the paths the layout gives them: its history, its sources,
     * its decision log, its chat transcripts and its tasks' activity journals.
     */
    static final List<String> PARTS = List.of("mcp/history.jsonl", "sources/request.md", "decision-log.jsonl",
            "chat/chat.jsonl", tasksActivity());

    /**
     * Writes the status document of a plan.
     *
     * @param store   the project store of the plan
     * @param planId  the plan
     * @param phase   the phase of the closed schema
     * @param outcome the outcome of the closed plan outcome list; {@code null} when the status has none
     * @throws IOException if the store cannot be written
     */
    static void writeStatus(ProjectStore store, String planId, String phase, @Nullable String outcome)
            throws IOException {
        var file = new WorkflowStatusStore(store.planScope(planId)).store();
        Files.createDirectories(file.getParent());
        Files.write(file, WorkflowStatusCodec.write(status(planId, phase, outcome)));
    }

    /**
     * Writes an archived plan's status at the path the archive holds it, as the archive a finished move leaves it.
     *
     * @param store  the project store of the plan
     * @param planId the plan
     * @throws IOException if the store cannot be written
     */
    static void writeArchivedStatus(ProjectStore store, String planId) throws IOException {
        var file = store.directory(ProjectStore.Directory.ARCHIVE).resolve(planId).resolve("mcp/status.json");
        Files.createDirectories(file.getParent());
        Files.write(file, WorkflowStatusCodec.write(status(planId, "completed", "merged")));
    }

    private static WorkflowStatus status(String planId, String phase, @Nullable String outcome) {
        return statusWithRetained(planId, phase, outcome == null ? Map.of() : Map.of("outcome", "\"" + outcome + "\""));
    }

    /**
     * @param planId the plan
     * @param phase  the phase of the closed schema
     * @param outcome the outcome of the closed plan outcome list; {@code null} when the status has none
     * @return the status document of a plan
     */
    static WorkflowStatus statusOf(String planId, String phase, @Nullable String outcome) {
        return status(planId, phase, outcome);
    }

    /**
     * A status whose retained {@code outcome} is the raw JSON text given, so a test can write a malformed member.
     *
     * @param planId     the plan
     * @param rawOutcome the raw JSON text of the outcome member
     * @return the status document of a plan
     */
    static WorkflowStatus statusWithRawOutcome(String planId, String rawOutcome) {
        return statusWithRetained(planId, "completed", Map.of("outcome", rawOutcome));
    }

    private static WorkflowStatus statusWithRetained(String planId, String phase, Map<String, String> retained) {
        var at = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        return WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN)
                .scopeId(planId)
                .phase(phase)
                .state("finalize.done")
                .callStack(List.of())
                .policyCounters(Map.of())
                .waiverRequests(List.of())
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .createdAt(at)
                .phaseEnteredAt(at)
                .updatedAt(at)
                .retained(retained)
                .build();
    }

    /**
     * Writes every part of a plan directory beside its ended status.
     *
     * @param store  the project store of the plan
     * @param planId the plan
     * @throws IOException if a part cannot be written
     */
    static void writeEndedPlan(ProjectStore store, String planId) throws IOException {
        writeStatus(store, planId, "completed", "merged");
        var planDirectory = store.planScope(planId).pathBase();
        for (var part : PARTS) {
            var file = planDirectory.resolve(part);
            Files.createDirectories(file.getParent());
            Files.writeString(file, Generators.letterStrings(3, 30).next(), StandardCharsets.UTF_8);
        }
    }

    /** @return the relative path of one task activity journal, its name the specified queue task id shape */
    private static String tasksActivity() {
        var digits = new StringBuilder();
        for (var i = 0; i < 16; i++) {
            digits.append(Integer.toHexString(Generators.integers(0, 15).next()));
        }
        return "tasks/activity/qt-" + digits + ".jsonl";
    }
}
