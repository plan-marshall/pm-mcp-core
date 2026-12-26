/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.knowledge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.queue.SecretRedactor;
import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.DecisionLog;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.workflow.decision.DecisionLogs;
import de.planmarshall.workflow.knowledge.KnowledgeAnswer.NotSearched;

/**
 * The decision logs of the project as a source of the knowledge index (PM-TOOL-3): the logs of its plans, live and
 * archived, its epics and its workspace, read through {@link DecisionLogs} and no second reader.
 * <p>
 * The logs are one unit, whose stamp is {@link DecisionLogs#revision()}: a port reads every log in one call. A
 * {@code decided} line is one record; a {@code corrected} line is none of its own and gives the decision it corrects
 * the status that it was corrected later. Title and text of a record are redacted here, whole, so that an excerpt
 * never cuts through a secret. A log that was read in part is named as searched in part, and one that could not be read
 * as not searched.
 *
 * @since 0.1
 */
final class DecisionSource implements KnowledgeSource {

    /** The status of a decision no later line corrected. */
    static final String DECIDED = "decided";

    private static final String UNIT = "decision-logs";
    private static final String KEY_PREFIX = "decision:";
    private static final String ARCHIVE_PREFIX = "archive:";
    private static final String PLAN_PREFIX = "plan:";
    private static final String EPIC_PREFIX = "epic:";
    private static final String WORKSPACE = "workspace";

    private final DecisionLogs logs;

    DecisionSource(DecisionLogs logs) {
        this.logs = Objects.requireNonNull(logs, "logs");
    }

    @Override
    public KnowledgeKind kind() {
        return KnowledgeKind.DECISION;
    }

    @Override
    public Listing list() {
        return new Listing(List.of(new Unit(UNIT, logs.revision().orElse(null))), List.of());
    }

    @Override
    public Reading read(Unit unit, Listing listing) {
        var entries = new ArrayList<KnowledgeEntry>();
        var notSearched = new ArrayList<NotSearched>();
        var read = logs.logs();
        for (var log : read) {
            entries.addAll(entries(log));
            if (log.incomplete()) {
                var partial = log.completeness() == DecisionLogs.Completeness.PARTIAL;
                notSearched.add(NotSearched.builder().kind(KnowledgeKind.DECISION).source(log.scope())
                        .reason(partial ? "incomplete" : "unreadable").partial(partial).build());
            }
        }
        return new Reading(entries, notSearched, read.size());
    }

    private static List<KnowledgeEntry> entries(DecisionLogs.Log log) {
        var decided = new LinkedHashMap<String, DecisionRecord>();
        var corrections = new LinkedHashMap<String, List<String>>();
        for (var line : log.records()) {
            if (line.event() == DecisionRecord.Event.DECIDED) {
                decided.putIfAbsent(line.decisionId(), line);
            } else {
                var cause = line.cause();
                corrections.computeIfAbsent(line.decisionId(), _ -> new ArrayList<>())
                        .add(cause == null ? "corrected" : cause.wireName());
            }
        }
        return decided.values().stream().map(line -> entry(log.scope(), line, corrections)).toList();
    }

    private static KnowledgeEntry entry(String scope, DecisionRecord line, Map<String, List<String>> corrections) {
        var identifier = scope + "/" + line.decisionId();
        var causes = corrections.get(line.decisionId());
        var status = causes == null ? DECIDED : "corrected later (%s)".formatted(String.join(", ", causes));
        var subject = line.subject();
        var choice = line.choice();
        var title = Stream.of(line.decisionPoint(), choice).filter(Objects::nonNull)
                .collect(Collectors.joining(": "));
        var text = Stream.of(line.rationale(), line.reason(), subject == null ? null : subject.ref())
                .filter(Objects::nonNull).collect(Collectors.joining("\n"));
        return KnowledgeEntry.builder().key(KEY_PREFIX + identifier).kind(KnowledgeKind.DECISION)
                .identifier(identifier).title(redacted(title)).status(status).text(redacted(text)).at(line.at())
                .link(link(scope)).trust(trust(scope, line)).build();
    }

    /** A decision of a role or a quorum is model-authored: its mark is the one of the facts it was given. */
    private static KnowledgeEntry.Trust trust(String scope, DecisionRecord line) {
        var kind = line.decider().kind();
        if (kind != DeciderKind.ROLE && kind != DeciderKind.QUORUM) {
            return new KnowledgeEntry.Marked(false);
        }
        var evidence = line.evidence();
        return new KnowledgeEntry.ByFacts(scope, evidence == null ? null : evidence.factsDigest());
    }

    private static String redacted(@Nullable String text) {
        return SecretRedactor.redactText(text).orElse("");
    }

    /** The resource that reads the log of a scope; an archived plan has none, so its link is the path of the log. */
    static String link(String scope) {
        if (WORKSPACE.equals(scope)) {
            return "pm://workspace/decision-log";
        }
        if (scope.startsWith(PLAN_PREFIX)) {
            return "pm://plan/%s/decision-log".formatted(scope.substring(PLAN_PREFIX.length()));
        }
        if (scope.startsWith(EPIC_PREFIX)) {
            return "pm://epic/%s/decision-log".formatted(scope.substring(EPIC_PREFIX.length()));
        }
        if (scope.startsWith(ARCHIVE_PREFIX)) {
            return "archive/%s/%s".formatted(scope.substring(ARCHIVE_PREFIX.length()), DecisionLog.FILE_NAME);
        }
        return scope;
    }
}
