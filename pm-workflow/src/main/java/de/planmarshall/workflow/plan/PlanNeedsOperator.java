/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

import de.planmarshall.core.service.NeedsOperatorSource;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionLog;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.WaiverRequest;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;

/**
 * The {@link NeedsOperatorSource} of a plan (Runtime &amp; Interaction Model § What Needs the Operator, at a Glance):
 * it answers the kinds {@code decision}, {@code waiver_request} and {@code operator_wait} from the plan's own
 * question and decision records, and {@code setup} where the workspace scope's question log holds an open setup
 * question. Nothing is stored; every contribution is derived on read.
 * <p>
 * A question is open while its last readable record does not close it ({@link QuestionRecord#closes()}). An open
 * question of class {@link QuestionRecord.QuestionClass#ASK} is the kind {@code operator_wait}; an open question of
 * class {@link QuestionRecord.QuestionClass#SETUP} is the kind {@code setup}; every other open question is the kind
 * {@code decision}. A waiver request without an {@code outcome} is the kind {@code waiver_request}.
 *
 * @since 0.1
 */
public final class PlanNeedsOperator implements NeedsOperatorSource {

    /**
     * The records a plan's summary is derived from: its question log, its waiver requests and the workspace scope's
     * setup questions. A read that fails throws, so the composer marks the summary unavailable instead of counting
     * {@code 0}.
     *
     * @since 0.1
     */
    public interface Records {

        /** @return the local-API path of the scope, without a trailing slash */
        String scopePath();

        /** @return the local-API path of the workspace scope, without a trailing slash */
        String workspacePath();

        /** @return every readable record of the plan's question log, in log order */
        List<QuestionRecord> planQuestions();

        /** @return the plan's waiver requests, in the order the status lists them */
        List<WaiverRequest> waiverRequests();

        /** @return every readable record of the workspace scope's question log, in log order */
        List<QuestionRecord> workspaceQuestions();
    }

    private final String planId;
    private final Records records;

    /**
     * @param planId  the plan id
     * @param records the records the summary is derived from
     * @throws NullPointerException if a value is {@code null}
     */
    public PlanNeedsOperator(String planId, Records records) {
        this.planId = Objects.requireNonNull(planId, "planId");
        this.records = Objects.requireNonNull(records, "records");
    }

    /**
     * @param planScope      the plan scope
     * @param workspaceScope the workspace scope of the plan's project
     * @return the records read from the two scopes' stores
     * @throws NullPointerException if a scope is {@code null}
     */
    public static Records storeRecords(JournalScope planScope, JournalScope workspaceScope) {
        Objects.requireNonNull(planScope, "planScope");
        Objects.requireNonNull(workspaceScope, "workspaceScope");
        return new Records() {
            @Override
            public String scopePath() {
                return "/api/v1/plans/" + planIdOf(planScope);
            }

            @Override
            public String workspacePath() {
                return "/api/v1/projects/" + projectIdOf(workspaceScope) + "/workspace";
            }

            @Override
            public List<QuestionRecord> planQuestions() {
                return readableRecords(planScope);
            }

            @Override
            public List<WaiverRequest> waiverRequests() {
                return new WorkflowStatusStore(planScope).read()
                        .map(WorkflowStatus::waiverRequests)
                        .orElse(List.of());
            }

            @Override
            public List<QuestionRecord> workspaceQuestions() {
                return readableRecords(workspaceScope);
            }
        };
    }

    private static List<QuestionRecord> readableRecords(JournalScope scope) {
        var lines = new QuestionLog(scope).read();
        if (!lines.refused().isEmpty()) {
            throw new UncheckedIOException(
                    new IOException("The question log holds refused lines: " + lines.store()));
        }
        return lines.records();
    }

    private static String planIdOf(JournalScope scope) {
        return Objects.requireNonNull(scope.scopeId(), "scopeId");
    }

    private static String projectIdOf(JournalScope workspaceScope) {
        return Objects.requireNonNull(workspaceScope.pathBase().getFileName(), "workspace project id").toString();
    }

    @Override
    public List<Kind> ownedKinds() {
        return List.of(Kind.DECISION, Kind.WAIVER_REQUEST, Kind.OPERATOR_WAIT, Kind.SETUP);
    }

    @Override
    public List<Entry> contributions() {
        var path = records.scopePath();
        var decisions = new ArrayList<String>();
        var operatorWaits = new ArrayList<String>();
        var setups = new ArrayList<String>();
        classifyPlan(records.planQuestions(), path, decisions, operatorWaits, setups);
        classifyWorkspace(records.workspaceQuestions(), records.workspacePath(), setups);
        var waivers = new ArrayList<String>();
        for (var request : records.waiverRequests()) {
            if (request.outcome() == null) {
                waivers.add(path + "/waiver-requests/" + request.requestId());
            }
        }
        var entries = new ArrayList<Entry>();
        if (!decisions.isEmpty()) {
            entries.add(new Entry(Kind.DECISION, decisions.size(), decisions.getFirst()));
        }
        if (!waivers.isEmpty()) {
            entries.add(new Entry(Kind.WAIVER_REQUEST, waivers.size(), waivers.getFirst()));
        }
        if (!operatorWaits.isEmpty()) {
            entries.add(new Entry(Kind.OPERATOR_WAIT, operatorWaits.size(), operatorWaits.getFirst()));
        }
        if (!setups.isEmpty()) {
            entries.add(new Entry(Kind.SETUP, setups.size(), setups.getFirst()));
        }
        normalize(entries);
        return List.copyOf(entries);
    }

    private static void classifyPlan(List<QuestionRecord> records, String path, List<String> decisions,
            List<String> operatorWaits, List<String> setups) {
        var current = currentQuestions(records);
        var asked = askedClasses(records);
        for (var entry : current.entrySet()) {
            if (entry.getValue().closes()) {
                continue;
            }
            var questionClass = asked.get(entry.getKey());
            switch (questionClass) {
                case SETUP -> setups.add(path + "/setup/" + entry.getKey());
                case ASK -> operatorWaits.add(path + "/operator-waits/" + entry.getKey());
                case null, default -> decisions.add(path + "/decisions/" + entry.getKey());
            }
        }
    }

    private static void classifyWorkspace(List<QuestionRecord> records, String workspacePath, List<String> setups) {
        var current = currentQuestions(records);
        var asked = askedClasses(records);
        for (var entry : current.entrySet()) {
            if (!entry.getValue().closes() && asked.get(entry.getKey()) == QuestionRecord.QuestionClass.SETUP) {
                setups.add(workspacePath + "/setup/" + entry.getKey());
            }
        }
    }

    private static LinkedHashMap<String, QuestionRecord> currentQuestions(List<QuestionRecord> records) {
        var current = new LinkedHashMap<String, QuestionRecord>();
        for (var line : records) {
            current.put(Objects.requireNonNull(line, "question record").questionId(), line);
        }
        return current;
    }

    private static LinkedHashMap<String, QuestionRecord.QuestionClass> askedClasses(List<QuestionRecord> records) {
        var asked = new LinkedHashMap<String, QuestionRecord.QuestionClass>();
        for (var line : records) {
            if (line.event() == QuestionEvent.ASKED && line.questionClass() != null) {
                asked.putIfAbsent(line.questionId(), line.questionClass());
            }
        }
        return asked;
    }

    private static void normalize(List<Entry> entries) {
        entries.sort((a, b) -> Integer.compare(a.kind().ordinal(), b.kind().ordinal()));
    }

    /** @return the plan id this source answers for */
    public String planId() {
        return planId;
    }
}
