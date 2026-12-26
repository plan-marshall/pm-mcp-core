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

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.discovery.FileInventorySource;
import de.planmarshall.core.store.LessonStore;
import de.planmarshall.workflow.decision.DecisionLogs;
import de.planmarshall.workflow.knowledge.KnowledgeAnswer.Hit;
import de.planmarshall.workflow.knowledge.KnowledgeAnswer.Successor;
import de.planmarshall.workflow.knowledge.KnowledgeIndex.Indexed;

/**
 * The knowledge search of one project (PM-TOOL-3): a planning role asks what the project already knows and gets the
 * lessons, ADRs and decisions that match, the ruling in force ahead of the one it replaced.
 * <p>
 * The order is the text relevance ({@link KnowledgeRanking}), then a match on a module the query names, then the
 * later record, and last the key of the record, so that equal input gives equal output. A lesson names the module of
 * its component; an ADR and a decision name the module ids of the project's discovery that their text holds. A hit
 * whose record was replaced names the last record of its chain, and that record is listed ahead of it, once,
 * also where it matches neither the query nor the module, inside the bound of {@value #MAX_HITS}; where a hit and its
 * record in force no longer fit both, the list ends. A chain that ends in a circle, in a record the index does not
 * hold or in a record that was replaced by something the project does not hold names no successor.
 * <p>
 * One instance serves one project and keeps its index; it is safe for concurrent queries.
 *
 * @since 0.1
 */
public final class KnowledgeSearch {

    /** The most hits of an answer, the records in force listed ahead of their hits included. */
    public static final int MAX_HITS = 20;

    private static final Comparator<Ranked> ORDER = Comparator.comparingInt(Ranked::relevance).reversed()
            .thenComparing(Ranked::moduleMatch, Comparator.reverseOrder())
            .thenComparing(ranked -> ranked.indexed().entry().at(), Comparator.nullsLast(Comparator.<Instant>reverseOrder()))
            .thenComparing(ranked -> ranked.indexed().entry().key());

    private final KnowledgeIndex index;
    private final Supplier<List<String>> moduleIds;
    private final FactsTrust factsTrust;

    /**
     * What a search answers: the {@link KnowledgeAnswer}, or the refusal of a parameter outside its bounds.
     *
     * @since 0.1
     */
    public sealed interface Outcome permits KnowledgeAnswer, KnowledgeQuery.Refused {
    }

    /**
     * What the search of a project reads.
     *
     * @param lessons      the lesson store of the project
     * @param decisionLogs the decision logs of the project's plans, epics and workspace
     * @param checkout     the root of the project's main checkout, below which the ADR files lie
     * @param files        the tracked files of that checkout, asked before every query
     * @param moduleIds    the module ids the project's discovery knows, asked for every query
     * @param factsTrust   the reader of the untrusted mark of a decision's facts snapshot
     * @since 0.1
     */
    @Builder
    public record Sources(LessonStore lessons, DecisionLogs decisionLogs, Path checkout,
    Supplier<FileInventorySource> files, Supplier<List<String>> moduleIds, FactsTrust factsTrust) {

        /** @throws NullPointerException if a component is {@code null} */
        public Sources {
            Objects.requireNonNull(lessons, "lessons");
            Objects.requireNonNull(decisionLogs, "decisionLogs");
            Objects.requireNonNull(checkout, "checkout");
            Objects.requireNonNull(files, "files");
            Objects.requireNonNull(moduleIds, "moduleIds");
            Objects.requireNonNull(factsTrust, "factsTrust");
        }
    }

    KnowledgeSearch(List<KnowledgeSource> sources, Supplier<List<String>> moduleIds, FactsTrust factsTrust) {
        this.index = new KnowledgeIndex(sources);
        this.moduleIds = Objects.requireNonNull(moduleIds, "moduleIds");
        this.factsTrust = Objects.requireNonNull(factsTrust, "factsTrust");
    }

    /**
     * @param sources what the search of the project reads
     * @return the search of that project, with an empty index that the first query fills
     */
    public static KnowledgeSearch of(Sources sources) {
        Objects.requireNonNull(sources, "sources");
        return new KnowledgeSearch(List.of(new LessonSource(sources.lessons()),
                        new AdrSource(sources.checkout(), sources.files()), new DecisionSource(sources.decisionLogs())),
                sources.moduleIds(), sources.factsTrust());
    }

    /**
     * Searches with the raw parameters of a call. A parameter outside its bounds is refused before a source is
     * listed or read.
     *
     * @param q      the text; {@code null} when the caller gave none
     * @param module the module that narrows; {@code null} when the caller gave none
     * @param kind   the kind that narrows; {@code null} when the caller gave none
     * @return the answer, or the refusal
     */
    public Outcome search(@Nullable String q, @Nullable String module, @Nullable String kind) {
        return switch (KnowledgeQuery.parse(q, module, kind)) {
            case KnowledgeQuery.Accepted(KnowledgeQuery query) -> search(query);
            case KnowledgeQuery.Refused refused -> refused;
        };
    }

    /**
     * @param query the query
     * @return the hits in their order, the total, and what was and was not searched
     */
    public KnowledgeAnswer search(KnowledgeQuery query) {
        Objects.requireNonNull(query, "query");
        var snapshot = index.current();
        var modules = List.copyOf(moduleIds.get());
        var queryWords = KnowledgeRanking.words(query.q());
        var asked = new HashSet<>(ModuleMentions.in(query.q(), modules));
        if (query.module() != null) {
            asked.add(query.module());
        }
        var ranked = new ArrayList<Ranked>();
        for (var indexed : snapshot.entries().values()) {
            rank(indexed, query, queryWords, asked, modules).ifPresent(ranked::add);
        }
        ranked.sort(ORDER);
        return KnowledgeAnswer.builder().query(query).total(ranked.size())
                .hits(hits(ranked, snapshot.entries(), queryWords, modules)).searched(snapshot.searched())
                .notSearched(snapshot.notSearched()).build();
    }

    private record Ranked(Indexed indexed, int relevance, boolean moduleMatch) {
    }

    private static Optional<Ranked> rank(Indexed indexed, KnowledgeQuery query, Set<String> queryWords,
            Set<String> asked, List<String> modules) {
        var entry = indexed.entry();
        if (query.kind() != null && query.kind() != entry.kind()) {
            return Optional.empty();
        }
        var relevance = KnowledgeRanking.relevance(queryWords, indexed.titleWords(), indexed.textCounts());
        if (relevance == KnowledgeRanking.NO_MATCH) {
            return Optional.empty();
        }
        var named = modulesOf(entry, modules);
        if (query.module() != null && !named.contains(query.module())) {
            return Optional.empty();
        }
        return Optional.of(new Ranked(indexed, relevance, named.stream().anyMatch(asked::contains)));
    }

    private List<Hit> hits(List<Ranked> ranked, Map<String, Indexed> entries, Set<String> queryWords,
            List<String> modules) {
        var matching = ranked.stream().map(match -> match.indexed().entry().key()).collect(Collectors.toSet());
        var hits = new ArrayList<Hit>();
        var listed = new LinkedHashSet<String>();
        for (var candidate : ranked) {
            var entry = candidate.indexed().entry();
            if (!listed.contains(entry.key()) && !list(entry, entries, matching, queryWords, modules, hits, listed)) {
                break;
            }
        }
        return hits;
    }

    /**
     * Lists one match, with its record in force ahead of it when that is not listed yet.
     *
     * @return {@code false} when the match and what stands ahead of it no longer fit into the answer
     */
    private boolean list(KnowledgeEntry entry, Map<String, Indexed> entries, Set<String> matching,
            Set<String> queryWords, List<String> modules, List<Hit> hits, Set<String> listed) {
        var inForce = inForce(entry, entries);
        var ahead = inForce.filter(successor -> !listed.contains(successor.key()));
        if (hits.size() + 1 + (ahead.isPresent() ? 1 : 0) > MAX_HITS) {
            return false;
        }
        ahead.ifPresent(successor -> {
            // A record in force that is no match of the query is pulled in: its excerpt is the start of its text.
            hits.add(hit(successor, null, matching.contains(successor.key()) ? queryWords : Set.of(), modules));
            listed.add(successor.key());
        });
        hits.add(hit(entry, inForce.orElse(null), queryWords, modules));
        listed.add(entry.key());
        return true;
    }

    /**
     * The last record of the chain a replaced record starts; empty when it was not replaced, when the chain breaks, and
     * when its last record was replaced by something the project does not hold.
     */
    private static Optional<KnowledgeEntry> inForce(KnowledgeEntry entry, Map<String, Indexed> entries) {
        var seen = new HashSet<String>();
        seen.add(entry.key());
        var last = entry;
        while (last.successorKey() != null) {
            var next = entries.get(last.successorKey());
            if (next == null || !seen.add(next.entry().key())) {
                return Optional.empty();
            }
            last = next.entry();
        }
        return last == entry || last.successorUnknown() ? Optional.empty() : Optional.of(last);
    }

    private Hit hit(KnowledgeEntry entry, @Nullable KnowledgeEntry inForce, Set<String> queryWords,
            List<String> modules) {
        var successor = inForce == null ? null
                : new Successor(inForce.identifier(), inForce.title(), inForce.link());
        return Hit.builder().kind(entry.kind()).identifier(entry.identifier()).title(entry.title())
                .status(entry.status()).modules(modulesOf(entry, modules))
                .excerpt(KnowledgeRanking.excerpt(entry.text(), queryWords)).link(entry.link())
                .untrusted(untrusted(entry) || inForce != null && untrusted(inForce)).successor(successor).build();
    }

    private boolean untrusted(KnowledgeEntry entry) {
        return switch (entry.trust()) {
            case KnowledgeEntry.Marked(boolean untrusted) -> untrusted;
            case KnowledgeEntry.ByFacts(String scope, String factsDigest) -> factsDigest == null
                    || factsTrust.of(scope, factsDigest) != FactsTrust.Verdict.TRUSTED;
        };
    }

    private static List<String> modulesOf(KnowledgeEntry entry, List<String> modules) {
        var component = entry.component();
        return component != null ? List.of(component) : ModuleMentions.in(entry.title() + "\n" + entry.text(), modules);
    }
}
