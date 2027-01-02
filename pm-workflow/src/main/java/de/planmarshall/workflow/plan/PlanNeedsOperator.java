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
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import org.jspecify.annotations.Nullable;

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
 * <p>
 * A decision waits for the operator since the {@code delivered} line of its revision in force
 * ({@link QuestionLog#deliveredAt}), as the list of open decisions says it, and not since it was asked: until then it
 * is adjudicated or revised and is not the operator's. A decision that is not delivered is therefore no item, so the
 * summary and the list agree. The schema states a delivery for a decision alone (Store Schemas § Delivery), so a
 * question of the classes {@code setup} and {@code ask} waits since it was asked.
 * <p>
 * A paused plan contributes exactly as a running plan does: a pause adds no item of its own and shows by the plan's
 * activity (Runtime Lifecycle § Pausing and Starting a Plan). The plan's own setups are reported under the address of
 * its own first setup and the workspace setups once, under the workspace address, as separate {@code setup} entries,
 * so the composer's same-address merge counts a shared workspace setup once however many plans a project has.
 * <p>
 * The status is read once per {@link #contributions()} call, through {@link Records#status()}, the one member of the
 * seam that reaches the status document: everything the summary takes from the status is taken from that one value.
 * An absent status leaves the plan's questions contributing and its waiver requests empty, while an unreadable status
 * throws, so the composer marks the plan's kinds unavailable instead of counting {@code 0}.
 *
 * @since 0.1
 */
public final class PlanNeedsOperator implements NeedsOperatorSource {

    /**
     * The records a plan's summary is derived from: its question log, its status and the workspace scope's setup
     * questions. A read that fails throws, so the composer marks the summary unavailable instead of counting
     * {@code 0}.
     * <p>
     * {@link #status()} is the only member that reads the status document, and each call of it is one read of that
     * document: a source that needs a second value of the status takes it from the value it already holds.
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

        /** @return the plan's status as one read of the status document; empty when the plan has none yet */
        Optional<WorkflowStatus> status();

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
        return new StoredRecords(planScope, workspaceScope);
    }

    private record StoredRecords(JournalScope planScope, JournalScope workspaceScope) implements Records {

        @Override
        public String scopePath() {
            return PlanAddresses.plan(planIdOf(planScope));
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
        public Optional<WorkflowStatus> status() {
            return new WorkflowStatusStore(planScope).read();
        }

        @Override
        public List<QuestionRecord> workspaceQuestions() {
            return readableRecords(workspaceScope);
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
    }

    private static final List<Kind> OWNED_KINDS = List.of(Kind.DECISION, Kind.WAIVER_REQUEST, Kind.OPERATOR_WAIT,
            Kind.SETUP);

    @Override
    public List<Kind> ownedKinds() {
        return OWNED_KINDS;
    }

    @Override
    public List<Entry> contributions() {
        var path = records.scopePath();
        var grouped = new EnumMap<Kind, List<Item>>(Kind.class);
        classifyPlan(records.planQuestions(), path, grouped);
        var workspaceSetups = new ArrayList<Item>();
        classifyWorkspace(records.workspaceQuestions(), records.workspacePath(), workspaceSetups);
        var waiverRequests = records.status().map(WorkflowStatus::waiverRequests).orElse(List.<WaiverRequest>of());
        for (var request : waiverRequests) {
            if (request.outcome() == null) {
                add(grouped, Kind.WAIVER_REQUEST,
                        new Item(PlanAddresses.waiverRequest(path, request.requestId()), request.requestedAt()));
            }
        }
        var entries = new ArrayList<Entry>();
        for (var kind : OWNED_KINDS) {
            var items = grouped.get(kind);
            if (items != null && !items.isEmpty()) {
                entries.add(entry(kind, items));
            }
            if (kind == Kind.SETUP && !workspaceSetups.isEmpty()) {
                entries.add(entry(Kind.SETUP, workspaceSetups));
            }
        }
        return List.copyOf(entries);
    }

    /**
     * One item that waits for the operator.
     *
     * @param address the local-API address of the item
     * @param since   the instant from which it waits; {@code null} for a question whose asked line the log does not hold
     */
    private record Item(String address, @Nullable Instant since) {
    }

    private static Entry entry(Kind kind, List<Item> items) {
        return Entry.builder().kind(kind).count(items.size()).address(items.getFirst().address())
                .since(NeedsOperatorSource.oldest(items.stream().map(Item::since).toList()).orElse(null))
                .build();
    }

    private static void classifyPlan(List<QuestionRecord> records, String path, Map<Kind, List<Item>> grouped) {
        var current = currentQuestions(records);
        var asked = askedLines(records);
        for (var entry : current.entrySet()) {
            if (!entry.getValue().closes()) {
                classifyOpen(records, path, entry.getKey(), asked.get(entry.getKey()), grouped);
            }
        }
    }

    /**
     * One open question of the plan. A decision is an item from its delivery on; one whose asked line the log does not
     * hold cannot tell since when it waits and stays an item.
     */
    private static void classifyOpen(List<QuestionRecord> records, String path, String questionId,
            @Nullable QuestionRecord asked, Map<Kind, List<Item>> grouped) {
        var decision = path + "/decisions/" + questionId;
        if (asked == null) {
            add(grouped, Kind.DECISION, new Item(decision, null));
            return;
        }
        switch (asked.questionClass()) {
            case SETUP -> add(grouped, Kind.SETUP, new Item(path + "/setup/" + questionId, asked.at()));
            case ASK -> add(grouped, Kind.OPERATOR_WAIT,
                    new Item(path + "/operator-waits/" + questionId, asked.at()));
            default -> QuestionLog.deliveredAt(records, questionId)
                    .ifPresent(delivered -> add(grouped, Kind.DECISION, new Item(decision, delivered)));
        }
    }

    private static void classifyWorkspace(List<QuestionRecord> records, String workspacePath, List<Item> setups) {
        var current = currentQuestions(records);
        var asked = askedLines(records);
        for (var entry : current.entrySet()) {
            var line = asked.get(entry.getKey());
            if (!entry.getValue().closes() && line != null
                    && line.questionClass() == QuestionRecord.QuestionClass.SETUP) {
                setups.add(new Item(workspacePath + "/setup/" + entry.getKey(), line.at()));
            }
        }
    }

    private static void add(Map<Kind, List<Item>> grouped, Kind kind, Item item) {
        grouped.computeIfAbsent(kind, ignored -> new ArrayList<>()).add(item);
    }

    private static LinkedHashMap<String, QuestionRecord> currentQuestions(List<QuestionRecord> records) {
        var current = new LinkedHashMap<String, QuestionRecord>();
        for (var line : records) {
            current.put(Objects.requireNonNull(line, "question record").questionId(), line);
        }
        return current;
    }

    /** @return the first asked line of each question */
    private static LinkedHashMap<String, QuestionRecord> askedLines(List<QuestionRecord> records) {
        var asked = new LinkedHashMap<String, QuestionRecord>();
        for (var line : records) {
            if (line.event() == QuestionEvent.ASKED) {
                asked.putIfAbsent(line.questionId(), line);
            }
        }
        return asked;
    }

    /** @return the plan id this source answers for */
    public String planId() {
        return planId;
    }
}
