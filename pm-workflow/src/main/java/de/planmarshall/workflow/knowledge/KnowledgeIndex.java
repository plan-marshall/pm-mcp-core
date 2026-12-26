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
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;


import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.knowledge.KnowledgeAnswer.NotSearched;
import de.planmarshall.workflow.knowledge.KnowledgeAnswer.Searched;
import de.planmarshall.workflow.knowledge.KnowledgeSource.Reading;

/**
 * The index of the knowledge search of one project (PM-TOOL-3): kept in memory, never on disk, and brought up to
 * date before every query.
 * <p>
 * {@link #current()} lists every source and reads the units whose stamp differs from the one the index kept; a unit
 * with the same stamp is not read again, and a unit that is no longer listed leaves the index. The answer is a
 * {@link Snapshot} that never changes: a query works on the snapshot it was given, so two queries at once see one
 * consistent index each. The method is the one place the kept state changes, it is synchronized, and it replaces the
 * state only after every source was listed and read: a call that ends early leaves the state of the call before.
 *
 * @since 0.1
 */
final class KnowledgeIndex {

    private final List<KnowledgeSource> sources;
    private List<Map<String, Kept>> kept;

    KnowledgeIndex(List<KnowledgeSource> sources) {
        this.sources = List.copyOf(Objects.requireNonNull(sources, "sources"));
        var empty = new ArrayList<Map<String, Kept>>();
        this.sources.forEach(_ -> empty.add(Map.of()));
        this.kept = empty;
    }

    /** What the index kept of one unit: the stamp it was read at and what it held. */
    private record Kept(@Nullable String stamp, List<Indexed> entries, Reading reading) {
    }

    /**
     * One record of the index with the words the ranking compares.
     *
     * @param entry      the record
     * @param titleWords the words of its title and of its own id, the identifier without its scope or directory
     * @param textCounts the occurrences of the words of its text
     * @since 0.1
     */
    record Indexed(KnowledgeEntry entry, Set<String> titleWords, Map<String, Integer> textCounts) {

        static Indexed of(KnowledgeEntry entry) {
            var identifier = entry.identifier();
            var ownId = identifier.substring(identifier.lastIndexOf('/') + 1);
            return new Indexed(entry, Set.copyOf(KnowledgeRanking.words(ownId + " " + entry.title())),
                    Map.copyOf(KnowledgeRanking.counts(entry.text())));
        }
    }

    /**
     * The index as one query sees it.
     *
     * @param entries     every record, by its key, in the order of the sources
     * @param searched    what was searched, one entry per kind
     * @param notSearched the sources that were not searched or searched only in part
     * @since 0.1
     */
    record Snapshot(Map<String, Indexed> entries, List<Searched> searched, List<NotSearched> notSearched) {

        Snapshot {
            entries = Collections.unmodifiableMap(new LinkedHashMap<>(entries));
            searched = List.copyOf(searched);
            notSearched = List.copyOf(notSearched);
        }
    }

    /** @return the index, brought up to date from the sources that changed since the call before */
    synchronized Snapshot current() {
        var entries = new LinkedHashMap<String, Indexed>();
        var notSearched = new ArrayList<NotSearched>();
        var sourceCounts = new EnumMap<KnowledgeKind, Integer>(KnowledgeKind.class);
        var recordCounts = new EnumMap<KnowledgeKind, Integer>(KnowledgeKind.class);
        var next = new ArrayList<Map<String, Kept>>();
        for (var index = 0; index < sources.size(); index++) {
            var source = sources.get(index);
            var before = kept.get(index);
            var listing = source.list();
            notSearched.addAll(listing.notSearched());
            var now = new LinkedHashMap<String, Kept>();
            for (var unit : listing.units()) {
                var unitKept = before.get(unit.key());
                if (unitKept == null || unit.stamp() == null || !unit.stamp().equals(unitKept.stamp())) {
                    var reading = source.read(unit, listing);
                    // A reading that could not search something at all is not kept: the cause may lie outside the
                    // unit. One searched in part is: the damage is in the content the stamp stands for.
                    var keptStamp = reading.notSearched().stream().allMatch(NotSearched::partial) ? unit.stamp() : null;
                    unitKept = new Kept(keptStamp, reading.entries().stream().map(Indexed::of).toList(), reading);
                }
                now.put(unit.key(), unitKept);
                unitKept.entries().forEach(indexed -> entries.putIfAbsent(indexed.entry().key(), indexed));
                notSearched.addAll(unitKept.reading().notSearched());
                sourceCounts.merge(source.kind(), unitKept.reading().sources(), Integer::sum);
                recordCounts.merge(source.kind(), unitKept.entries().size(), Integer::sum);
            }
            sourceCounts.putIfAbsent(source.kind(), 0);
            recordCounts.putIfAbsent(source.kind(), 0);
            next.add(now);
        }
        kept = next;
        var searched = sourceCounts.keySet().stream()
                .map(kind -> new Searched(kind, sourceCounts.get(kind), recordCounts.get(kind))).toList();
        return new Snapshot(entries, searched, notSearched);
    }
}
