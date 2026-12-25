/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.core.store.DecisionLog;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.DecisionVote;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.EpicHeaderStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionLog;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.chat.ChatContextSummary.Knows;

/**
 * Reads the core of a decision from the question log and the decision log of its scope (State Catalogue, the table of
 * the pushed core: a decision): the decision in full (title, header, description, evidence, reversibility, its parts
 * with their envelopes, which carry the options and the recommendation, and the votes and choices of its decision
 * records), who raised it, and its subject's title, phase and version.
 * <p>
 * The chat names its decision by the question that names the decision (the first of its set), by one of its
 * questions, or by the id of a decision record of it. A workspace decision is looked up in the workspace's log first
 * and then in the logs of the pending entries.
 * <p>
 * Left out, because no store holds it: what the decision blocks, which is derived on read from the runnable work of
 * its scope.
 *
 * @since 0.1
 */
final class DecisionCoreReader {

    private final ChatCore.Stores stores;

    DecisionCoreReader(ChatCore.Stores stores) {
        this.stores = stores;
    }

    /**
     * @param id    the id the chat names its decision by
     * @param scope the scope of the chat
     * @return the reading of the decision; one line if no log of the scope holds it
     */
    ChatCoreReading decision(String id, ChatRecord.Scope scope) {
        if (!namesAScope(scope)) {
            return missing(id);
        }
        for (var logs : logs(scope)) {
            var asked = logs.questions().read();
            var taken = logs.decisions().read();
            if (!asked.refused().isEmpty() || !taken.refused().isEmpty()) {
                // a refused line may be the decision's own or its closing line: its state is not known
                return ChatCoreReading.missing(
                        "The decision %s cannot be read: a log of its scope holds a line that was refused."
                                .formatted(id));
            }
            var questions = asked.records();
            var parts = parts(questions, id);
            var records = taken.records();
            if (!parts.isEmpty() || records.stream().anyMatch(decided -> decided.decisionId().equals(id))) {
                return decision(id, scope, new Found(questions, parts, records));
            }
        }
        return missing(id);
    }

    /** The id of a scope is the name of its directory, so its form is checked before a path is made of it. */
    private static boolean namesAScope(ChatRecord.Scope scope) {
        var id = scope.id();
        if (id == null) {
            return true;
        }
        return scope.type() == ChatRecord.ScopeType.ENTRY ? EntryId.parse(id).isPresent()
                : ChatCore.Stores.isScopeId(id);
    }

    /**
     * @param log the lines of a question log
     * @return the questions without a closing line, one line each: the id and what it asks
     */
    static List<String> openQuestions(QuestionLog.Lines log) {
        var open = new LinkedHashMap<String, String>();
        for (var line : log.records()) {
            if (line.closes()) {
                open.remove(line.questionId());
            } else if (line.event() == QuestionEvent.ASKED) {
                open.put(line.questionId(), "%s %s".formatted(line.questionId(), asked(line)));
            }
        }
        return List.copyOf(open.values());
    }

    private ChatCoreReading decision(String id, ChatRecord.Scope scope, Found found) {
        var draft = ChatCoreReading.draft().line("Decision " + id).knows(Knows.decision(id));
        found.parts().stream().map(QuestionRecord::decision).filter(Objects::nonNull).findFirst()
                .ifPresent(decision -> whole(decision, draft));
        found.parts().stream().findFirst().ifPresent(first -> draft.line(raisedBy(first)));
        for (var part : found.parts()) {
            draft.line(part(found.questions(), part));
        }
        var decisionIds = new LinkedHashSet<String>();
        decisionIds.add(id);
        found.questions().stream()
                .filter(line -> found.parts().stream().anyMatch(part -> part.questionId().equals(line.questionId())))
                .map(QuestionRecord::decisionId).filter(Objects::nonNull).forEach(decisionIds::add);
        found.records().stream().filter(taken -> decisionIds.contains(taken.decisionId()))
                .forEach(taken -> draft.line(taken(taken)));
        subject(scope, draft);
        return draft.build();
    }

    private static void whole(QuestionRecord.Decision decision, ChatCoreReading.Draft draft) {
        draft.member("Title", decision.title()).member("Why now", decision.header())
                .line("Description:\n" + decision.description())
                .member("Reversibility", decision.reversibility().wireName())
                .member("Revisits", decision.revisits());
        var evidence = new StringBuilder("Evidence (%d):".formatted(decision.evidence().size()));
        for (var piece : decision.evidence()) {
            evidence.append("\n- ").append(piece.kind().wireName()).append(' ').append(piece.ref());
            if (piece.label() != null) {
                evidence.append(" (").append(piece.label()).append(')');
            }
        }
        draft.line(evidence.toString());
    }

    private static String raisedBy(QuestionRecord asked) {
        var out = new StringBuilder("Raised by: ").append(wire(asked.origin())).append(", ")
                .append(asked.sourceEntity());
        if (asked.askingRole() != null) {
            out.append(", role ").append(asked.askingRole());
        }
        if (asked.planTaskId() != null) {
            out.append(", task ").append(asked.planTaskId());
        }
        return out.toString();
    }

    private static String part(List<QuestionRecord> questions, QuestionRecord asked) {
        var lines = questions.stream().filter(line -> line.questionId().equals(asked.questionId())).toList();
        var current = lines.getLast();
        var envelope = lines.stream().map(QuestionRecord::envelope).filter(Objects::nonNull)
                .reduce((_, later) -> later).orElse("{}");
        var out = new StringBuilder("Part %s [%s, %s]: %s".formatted(asked.questionId(),
                wire(asked.questionClass()), current.event().wireName(), envelope));
        var answer = current.answer();
        if (answer != null) {
            out.append("\nAnswer: ").append(answer.kind().wireName()).append(' ').append(answer.branchKeys());
            if (answer.ownWords() != null) {
                out.append(" — ").append(answer.ownWords());
            }
        }
        return out.toString();
    }

    private static String taken(DecisionRecord taken) {
        var out = new StringBuilder("Decision record %s [%s] by %s".formatted(taken.decisionId(),
                taken.event().wireName(), taken.decider().kind().wireName()));
        appendIfPresent(out, ", rule ", taken.decider().rule());
        appendIfPresent(out, ", role ", taken.decider().role());
        appendIfPresent(out, ", choice ", taken.choice());
        appendIfPresent(out, ", confidence ", taken.confidence());
        appendIfPresent(out, ", reason ", taken.reason());
        appendIfPresent(out, "\nRationale: ", taken.rationale());
        var votes = taken.decider().votes();
        if (votes != null) {
            votes.forEach(vote -> out.append('\n').append(vote(vote)));
        }
        return out.toString();
    }

    private static String vote(DecisionVote vote) {
        var out = new StringBuilder("- vote of ").append(vote.role()).append(vote.asker() ? " (asker)" : "");
        appendIfPresent(out, ": ", vote.branchKey());
        appendIfPresent(out, ", confidence ", vote.confidence());
        appendIfPresent(out, ", ", vote.rationale());
        return out.toString();
    }

    private static void appendIfPresent(StringBuilder out, String label, @Nullable Object value) {
        if (value != null) {
            out.append(label).append(value);
        }
    }

    private void subject(ChatRecord.Scope scope, ChatCoreReading.Draft draft) {
        var id = scope.id();
        if (id == null) {
            draft.line("Subject: the project's workspace");
        } else if (scope.type() == ChatRecord.ScopeType.ENTRY) {
            draft.line("Subject: the start of a plan or an epic, pending entry " + id);
        } else if (scope.type() == ChatRecord.ScopeType.PLAN) {
            new WorkflowStatusStore(stores.planScope(id)).read().ifPresent(status -> {
                draft.line("Subject: plan " + id).member("Subject title", status.title());
                PlanCoreReader.state(status, draft);
            });
            draft.line("Read by URI: the plan's core pm://plan/%s/state".formatted(id));
        } else {
            new EpicHeaderStore(stores.ledgers().ledgerDirectory(id), stores.epicLock(id), stores.locks()).read()
                    .ifPresent(header -> draft.line("Subject: epic " + id).member("Subject title", header.title()));
            draft.line("Read by URI: the epic's core pm://epic/%s/state".formatted(id));
        }
    }

    private List<Logs> logs(ChatRecord.Scope scope) {
        var id = scope.id();
        if (id == null) {
            var workspace = stores.workspaceScope();
            var logs = new ArrayList<Logs>();
            logs.add(logs(workspace));
            for (var entryId : new PendingEntryStore(workspace).entryIds()) {
                logs.add(new Logs(QuestionLog.ofEntry(workspace, entryId), DecisionLog.ofEntry(workspace, entryId)));
            }
            return logs;
        }
        if (scope.type() == ChatRecord.ScopeType.ENTRY) {
            var workspace = stores.workspaceScope();
            var entryId = new EntryId(id);
            return List.of(new Logs(QuestionLog.ofEntry(workspace, entryId), DecisionLog.ofEntry(workspace, entryId)));
        }
        return List.of(logs(scope.type() == ChatRecord.ScopeType.PLAN ? stores.planScope(id) : stores.epicScope(id)));
    }

    private static Logs logs(JournalScope scope) {
        return new Logs(new QuestionLog(scope), new DecisionLog(scope));
    }

    /** The asked lines of the decision the id names: the questions of the set it belongs to, in the log's order. */
    private static List<QuestionRecord> parts(List<QuestionRecord> questions, String id) {
        var named = questions.stream().filter(line -> line.questionId().equals(id) || id.equals(line.decisionId()))
                .map(QuestionRecord::questionId).distinct().toList();
        var sets = questions.stream().filter(line -> line.event() == QuestionEvent.ASKED)
                .filter(line -> named.contains(line.questionId()) || id.equals(line.questionSet()))
                .map(QuestionRecord::questionSet).distinct().toList();
        return questions.stream().filter(line -> line.event() == QuestionEvent.ASKED)
                .filter(line -> sets.contains(line.questionSet())).toList();
    }

    private static String asked(QuestionRecord line) {
        var decision = line.decision();
        return decision != null ? ChatCoreReading.oneLine(decision.title()) : "[%s]".formatted(
                wire(line.questionClass()));
    }

    private static String wire(QuestionRecord.@Nullable WireName value) {
        return Optional.ofNullable(value).map(QuestionRecord.WireName::wireName).orElse("unknown");
    }

    private static ChatCoreReading missing(String id) {
        return ChatCoreReading.missing("The decision %s is in no question log or decision log of its scope."
                .formatted(id));
    }

    /**
     * The two logs of one scope a decision may be in.
     *
     * @param questions the question log
     * @param decisions the decision log
     */
    private record Logs(QuestionLog questions, DecisionLog decisions) {
    }

    /**
     * A decision as the logs hold it.
     *
     * @param questions every line of the question log
     * @param parts     the asked lines of the decision's parts
     * @param records   every record of the decision log
     */
    private record Found(List<QuestionRecord> questions, List<QuestionRecord> parts, List<DecisionRecord> records) {
    }
}
