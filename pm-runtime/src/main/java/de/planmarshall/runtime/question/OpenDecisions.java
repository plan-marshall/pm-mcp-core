/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.question;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import de.planmarshall.core.store.ConfinementOutcome.Confined;
import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.DecisionAddress;
import de.planmarshall.core.store.DecisionBlocks;
import de.planmarshall.core.store.DecisionBlocks.ScopeKind;
import de.planmarshall.core.store.DecisionLog;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.DecisionRecord.SubjectKind;
import de.planmarshall.core.store.DecisionStructure;
import de.planmarshall.core.store.DecisionVote;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.WorkspaceRoots;
import de.planmarshall.runtime.workspace.WorkspaceConfinement;

/**
 * Lists the open decisions of every scope of a project (Model Work Specification, Delivery to the Operator: "the open
 * decisions across all scopes, each with since when it waits, are part of what needs the operator"): the plans, the
 * epics, the pending entries of the project store, and the workspace scope of a project, whose setup choices are
 * decisions too.
 * <p>
 * A decision is open when the current line of its first question is no closing line. It waits since the moment its
 * revision in force was delivered; a decision that was asked but never delivered is not among the open decisions the
 * operator meets, because no client showed it. What each decision blocks is derived per scope from the runtime's answer
 * ({@link ScopeActivity}), and the support per option is derived from the votes of the last {@code question.adjudicate}
 * record of each question in the scope's decision log; a scope whose decision log is absent, unreadable or refused
 * contributes no support rather than failing the listing.
 * <p>
 * The listing is a read: it takes no lock and writes nothing. A scope whose log cannot be read contributes nothing rather
 * than failing the whole list, so the operator still sees the other scopes' decisions; a scope whose log holds a line
 * refused when read contributes none of its decisions.
 *
 * @since 0.1
 */
public final class OpenDecisions {

    private final Path base;
    private final String projectId;
    private final WorkspaceConfinement confinement;

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project whose scopes are read
     * @throws NullPointerException if a component is {@code null}
     */
    public OpenDecisions(Path base, String projectId) {
        this.base = canonical(base);
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.confinement = new WorkspaceConfinement(new WorkspaceRoots(this.base, Set.of()));
    }

    /** The base is canonicalized where it exists, as the reader of the question log canonicalizes it. */
    private static Path canonical(Path base) {
        var absolute = Objects.requireNonNull(base, "base").toAbsolutePath().normalize();
        try {
            return absolute.toRealPath();
        } catch (IOException _) {
            return absolute;
        }
    }

    /**
     * @param activity the runtime's answer about the scopes' current work
     * @return the open decisions of every scope, the earliest waiting first
     */
    public List<OpenDecision> list(ScopeActivity activity) {
        Objects.requireNonNull(activity, "activity");
        var decisions = new ArrayList<OpenDecision>();
        for (var scope : scopes()) {
            decisions.addAll(ofScope(scope, activity));
        }
        decisions.sort(Comparator.comparing(OpenDecision::since));
        return List.copyOf(decisions);
    }

    /** The scopes of the project store: the workspace, every live plan, every epic and every pending entry. */
    private List<QuestionScope> scopes() {
        var projectStore = LockKey.projectStore(base, projectId);
        var scopes = new ArrayList<QuestionScope>();
        scopes.add(new QuestionScope(JournalScope.workspace(base, projectId), null));
        for (var planId : directories(projectStore.resolve("plans"))) {
            if (livePlan(projectStore.resolve("plans").resolve(planId))) {
                addPlan(planId, scopes);
            }
        }
        for (var epicId : directories(projectStore.resolve("epics"))) {
            addEpic(epicId, scopes);
        }
        for (var name : directories(projectStore.resolve("pending"))) {
            var entryId = EntryId.parse(name);
            entryId.ifPresent(id -> scopes.add(new QuestionScope(JournalScope.workspace(base, projectId), id)));
        }
        return scopes;
    }

    /** A plan is live when its workflow state exists; every enumeration of live plans lists only such directories. */
    private static boolean livePlan(Path planDirectory) {
        return Files.exists(planDirectory.resolve("mcp").resolve("status.json"));
    }

    /** A directory whose name is no plan id is no scope: a stray directory is skipped, never failing the listing. */
    private void addPlan(String planId, List<QuestionScope> scopes) {
        try {
            scopes.add(new QuestionScope(JournalScope.plan(base, projectId, planId), null));
        } catch (IllegalArgumentException _) {
            // a directory of plans/ that names no plan
        }
    }

    private void addEpic(String epicId, List<QuestionScope> scopes) {
        try {
            scopes.add(new QuestionScope(JournalScope.epic(base, projectId, epicId), null));
        } catch (IllegalArgumentException _) {
            // a directory of epics/ that names no epic
        }
    }

    private static List<String> directories(Path parent) {
        if (!Files.isDirectory(parent)) {
            return List.of();
        }
        try (Stream<Path> children = Files.list(parent)) {
            return children.filter(Files::isDirectory).map(path -> path.getFileName().toString()).sorted().toList();
        } catch (IOException _) {
            return List.of();
        }
    }

    private List<OpenDecision> ofScope(QuestionScope scope, ScopeActivity activity) {
        var log = scope.log();
        if (!confined(log.store())) {
            return List.of();
        }
        List<QuestionRecord> records;
        try {
            var lines = log.read();
            if (!lines.refused().isEmpty() || lines.tornTailOffset() != null) {
                return List.of();
            }
            records = lines.records();
        } catch (UncheckedIOException _) {
            return List.of();
        }
        var votes = votesByQuestion(scope);
        var decisions = new ArrayList<OpenDecision>();
        for (var set : sets(records).values()) {
            openDecision(scope, records, set.getFirst(), activity, votes).ifPresent(decisions::add);
        }
        return decisions;
    }

    /**
     * The votes of every adjudicated question in the scope's decision log, from the last {@code question.adjudicate}
     * record of each question whatever its decider: a quorum record contributes its votes, and a record without votes
     * clears the question's support rather than retaining an older quorum's. A log that is absent contributes none;
     * one that is unreadable, refused or torn contributes none of its votes rather than failing the listing.
     */
    private Map<String, List<DecisionVote>> votesByQuestion(QuestionScope scope) {
        var log = scope.entryId() == null ? new DecisionLog(scope.scope())
                : DecisionLog.ofEntry(scope.scope(), scope.entryId());
        if (!confined(log.store())) {
            return Map.of();
        }
        try {
            var lines = log.read();
            if (!lines.refused().isEmpty() || lines.tornTailOffset() != null) {
                return Map.of();
            }
            var byQuestion = new LinkedHashMap<String, List<DecisionVote>>();
            for (var line : lines.records()) {
                if (line.event() == DecisionRecord.Event.DECIDED
                        && "question.adjudicate".equals(line.decisionPoint())
                        && line.subject() != null && line.subject().kind() == SubjectKind.QUESTION
                        && line.subject().ref() != null) {
                    var recorded = line.decider().kind() == DeciderKind.QUORUM
                            && line.decider().votes() != null
                            ? line.decider().votes() : List.<DecisionVote>of();
                    byQuestion.put(line.subject().ref(), recorded);
                }
            }
            return byQuestion;
        } catch (UncheckedIOException _) {
            return Map.of();
        }
    }

    /** A log reached through a symbolic link, or outside the runtime base, is not read into the listing. */
    private boolean confined(Path store) {
        return confinement.confine(store.toString()) instanceof Confined(Path canonical)
                && canonical.equals(store);
    }

    /** The open decision whose first question is the given asked line; empty when it is no open decision. */
    private static Optional<OpenDecision> openDecision(QuestionScope scope, List<QuestionRecord> records,
            QuestionRecord first, ScopeActivity activity, Map<String, List<DecisionVote>> votes) {
        if (first.decision() == null || closes(records, first.questionId())) {
            return Optional.empty();
        }
        var since = deliveredAt(records, first.questionId());
        if (since.isEmpty()) {
            return Optional.empty();
        }
        var work = activity.of(scope.scope().type(), scope.scopeId(), first);
        var blocks = DecisionBlocks.derive(kind(scope), work.otherRunnableWork(), work.askingTaskWaits(),
                work.declared());
        var structure = DecisionStructure.read(new DecisionAddress(scope.scopeId(), first.questionId()), records,
                blocks, votes);
        return structure.map(value -> new OpenDecision(value, scope.scope().type(), since.get()));
    }

    /** The asked lines of every decision of a log, grouped by the set's first question, in the log's order. */
    private static Map<String, List<QuestionRecord>> sets(List<QuestionRecord> records) {
        var sets = new LinkedHashMap<String, List<QuestionRecord>>();
        records.stream().filter(line -> line.event() == QuestionEvent.ASKED)
                .forEach(line -> sets.computeIfAbsent(Objects.requireNonNull(line.questionSet()), key -> new ArrayList<>())
                        .add(line));
        return sets;
    }

    /** Whether the first question of a decision has a readable closing line. */
    private static boolean closes(List<QuestionRecord> records, String questionId) {
        return records.stream().anyMatch(line -> line.questionId().equals(questionId) && line.closes());
    }

    /** When the revision in force of the first question was delivered; empty if no delivered line is readable. */
    private static Optional<Instant> deliveredAt(List<QuestionRecord> records, String questionId) {
        var revision = records.stream()
                .filter(line -> line.questionId().equals(questionId) && (line.event() == QuestionEvent.ASKED
                        || line.event() == QuestionEvent.REVISED))
                .map(QuestionRecord::revision).reduce((first, second) -> second);
        if (revision.isEmpty()) {
            return Optional.empty();
        }
        return records.stream()
                .filter(line -> line.questionId().equals(questionId) && line.event() == QuestionEvent.DELIVERED
                        && revision.get().equals(line.revision()))
                .map(QuestionRecord::at).reduce((first, second) -> second);
    }

    private static ScopeKind kind(QuestionScope scope) {
        if (scope.entryId() != null) {
            return ScopeKind.ENTRY;
        }
        return switch (scope.scope().type()) {
            case PLAN -> ScopeKind.PLAN;
            case EPIC -> ScopeKind.EPIC;
            case WORKSPACE -> ScopeKind.SETUP;
            case MACHINE, LESSONS -> throw new IllegalStateException("A question log of no operator scope");
        };
    }
}
