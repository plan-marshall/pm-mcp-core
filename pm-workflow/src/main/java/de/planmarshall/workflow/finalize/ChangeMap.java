/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.architecture.PathAttributionMerge;
import de.planmarshall.core.discovery.ModuleCrawl;
import de.planmarshall.core.discovery.ModuleCrawl.CrawledTree;
import de.planmarshall.core.discovery.ModuleEdge;
import de.planmarshall.core.discovery.ModuleGraph;
import de.planmarshall.core.discovery.OwningModule;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.SanityTeamFiles;
import de.planmarshall.workflow.finalize.ChangeMapDelta.ThirdParty;
import de.planmarshall.workflow.sanity.SanityRun;

/**
 * The change map of a plan (PM-WF-30): the structure of a change, computed without a model — the modules and the
 * edges between modules it adds or removes, the third-party coordinates it replaces, how far it reaches and which of
 * the plan's decisions would be hard to undo.
 * <p>
 * {@link #compute(Input)} is the callable step. It is to be called at Phase 6 entry and again after every
 * {@code finalize.settle-commit}; each call crawls both trees, runs the offline dependency listing and reads the
 * footprint it is handed anew, so a dependency a finalize commit removes is in the map of the next call. The engine
 * of this repository has no hook at either point: the caller that owns the finalize unit makes the call.
 * <p>
 * The state is {@code indeterminate} when the realized footprint is not {@code measured} or a tree could not be read
 * at all, {@code partial} when a descriptor failed to parse on either side, the module edges were not derived or the
 * third-party coordinates were not read, and {@code complete} otherwise. Only a complete map computes its reach; a
 * partial or indeterminate map names the reach as not computed, never as empty. Two parts can be left out of a map
 * of any state, each with its reason and never as an empty list: the third-party coordinates of a project whose base
 * revision holds no dependencies baseline, and the hard-to-undo decisions of a plan whose question or decision log
 * could not be read. The map is review context: it blocks nothing, and no gate or step reads its state.
 *
 * @param state                 the state of the map
 * @param delta                 the delta between the base and the head
 * @param reach                 how far the change reaches
 * @param hardToUndo            the hard-to-undo decisions of the plan, {@code irreversible} first; empty when they
 *                              are not computed
 * @param cause                 why the map is not complete; {@code null} for a complete map
 * @param hardToUndoNotComputed why the hard-to-undo decisions are not computed; {@code null} when they are
 * @since 0.1
 */
@Builder
public record ChangeMap(State state, ChangeMapDelta delta, Reach reach, List<HardToUndo.Entry> hardToUndo,
@Nullable String cause, @Nullable String hardToUndoNotComputed) {

    /** The name of the result in the finalize facts. */
    public static final String FACT_NAME = "change_map";

    /** The most module names a reach list carries. */
    public static final int MAX_REACH_NAMES = 20;

    private static final String FROM = "from";
    private static final String TO = "to";
    private static final String MODULE = "module";
    private static final String SCOPE = "scope";

    /**
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if a complete map carries a cause, another map carries none, a map that is
     *                                  not complete carries a computed reach, or decisions stand beside the reason
     *                                  they are not computed
     */
    public ChangeMap {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(delta, "delta");
        Objects.requireNonNull(reach, "reach");
        hardToUndo = List.copyOf(Objects.requireNonNull(hardToUndo, "hardToUndo"));
        if ((state == State.COMPLETE) != (cause == null)) {
            throw new IllegalArgumentException("Exactly a map that is not complete carries a cause");
        }
        if (state != State.COMPLETE && reach.computed()) {
            throw new IllegalArgumentException("Only a complete map computes its reach");
        }
        if (hardToUndoNotComputed != null && !hardToUndo.isEmpty()) {
            throw new IllegalArgumentException("Decisions that are not computed are not listed");
        }
    }

    /** The state of a change map. */
    public enum State {
        /** Both trees were crawled cleanly and the footprint is measured. */
        COMPLETE("complete"),
        /** A descriptor, the module edges or the third-party coordinates could not be read. */
        PARTIAL("partial"),
        /** The realized footprint is not measured, or a tree could not be read at all. */
        INDETERMINATE("indeterminate");

        private final String wireName;

        State(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the state in the facts */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * How far a change reaches: the modules with a path in the realized footprint and the modules that depend on
     * them directly, both from the crawl at {@code HEAD}, each as a count and the names up to
     * {@value ChangeMap#MAX_REACH_NAMES}.
     *
     * @param notComputed           why the reach is not computed; {@code null} for a computed reach
     * @param touchedTotal          how many modules hold a path of the footprint
     * @param touched               their ids, ordered, at most {@value ChangeMap#MAX_REACH_NAMES}
     * @param dependentsTotal       how many other modules depend on a touched module directly
     * @param dependents            their ids, ordered, at most {@value ChangeMap#MAX_REACH_NAMES}
     * @param dependentsNotComputed why the dependents are not computed although the touched modules are, because
     *                              the edges of a module of the head are not all known and a dependent is the
     *                              source of an edge; {@code null} otherwise
     * @since 0.1
     */
    @Builder
    public record Reach(@Nullable String notComputed, int touchedTotal, List<String> touched, int dependentsTotal,
    List<String> dependents, @Nullable String dependentsNotComputed) {

        /**
         * @throws NullPointerException     if a list is {@code null}
         * @throws IllegalArgumentException if a list holds more names than its total or than the cap, or a reach
         *                                  that is not computed carries modules
         */
        public Reach {
            touched = List.copyOf(Objects.requireNonNull(touched, "touched"));
            dependents = List.copyOf(Objects.requireNonNull(dependents, "dependents"));
            if (touched.size() > Math.min(touchedTotal, MAX_REACH_NAMES)
                    || dependents.size() > Math.min(dependentsTotal, MAX_REACH_NAMES)) {
                throw new IllegalArgumentException("A reach list holds at most its total and at most the cap");
            }
            if (notComputed != null && touchedTotal + dependentsTotal > 0) {
                throw new IllegalArgumentException("A reach that is not computed names no module");
            }
        }

        /**
         * @param reason why the reach is not computed
         * @return the reach of a partial or an indeterminate map
         * @throws NullPointerException if the reason is {@code null}
         */
        public static Reach notComputed(String reason) {
            return new Reach(Objects.requireNonNull(reason, "reason"), 0, List.of(), 0, List.of(), null);
        }

        /** @return whether the reach is computed */
        public boolean computed() {
            return notComputed == null;
        }
    }

    /**
     * What one computation of the map reads.
     *
     * @param crawl             the two trees to crawl
     * @param footprint         the realized footprint, resolved through {@link FootprintResolver} after its
     *                          re-capture
     * @param dependencyListing the port of the offline dependency listing; {@code null} when none is configured
     * @param baseline          the reading of the dependencies baseline as it stands at the base revision of the
     *                          crawl ({@link ThirdParty#baselineAt}), never the baseline of the worktree: the
     *                          {@code dependencies} step compares the build with the worktree's baseline, into which
     *                          an accepted item is written in the plan's own commit, so that baseline shows no
     *                          change for what the plan brought and had accepted. An absent reading leaves the
     *                          third-party part not compared
     * @param planId            the plan
     * @param questions         the question records of the plan; empty when the logs are unreadable
     * @param decisionLog       the decision-log records of the plan; empty when the logs are unreadable
     * @param logsUnreadable    why the question or the decision log of the plan could not be read; {@code null} when
     *                          both were read
     * @since 0.1
     */
    @Builder
    public record Input(ModuleCrawl.Request crawl, FootprintResolver.Resolution footprint,
    SanityRun.@Nullable DependencyListing dependencyListing, SanityTeamFiles.DependenciesReading baseline,
    String planId, List<QuestionRecord> questions, List<DecisionRecord> decisionLog,
    @Nullable String logsUnreadable) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if records stand beside the reason the logs are unreadable
         */
        public Input {
            Objects.requireNonNull(crawl, "crawl");
            Objects.requireNonNull(footprint, "footprint");
            Objects.requireNonNull(baseline, "baseline");
            Objects.requireNonNull(planId, "planId");
            questions = List.copyOf(Objects.requireNonNull(questions, "questions"));
            decisionLog = List.copyOf(Objects.requireNonNull(decisionLog, "decisionLog"));
            if (logsUnreadable != null && !(questions.isEmpty() && decisionLog.isEmpty())) {
                throw new IllegalArgumentException("Unreadable logs carry no records");
            }
        }
    }

    /** The hard-to-undo decisions of one computation, or why they are not computed. */
    private record Decisions(List<HardToUndo.Entry> entries, @Nullable String notComputed) {
    }

    /**
     * Computes the change map. Every call reads its inputs anew.
     *
     * @param input what the computation reads
     * @return the map; a state that is not complete carries its cause, and no state is an error
     * @throws NullPointerException     if the input is {@code null}
     * @throws IllegalArgumentException if the scratch directory of the crawl is refused
     */
    public static ChangeMap compute(Input input) {
        Objects.requireNonNull(input, "input");
        var thirdParty = ThirdParty.read(input.dependencyListing(), input.baseline());
        var unreadable = input.logsUnreadable();
        var decisions = unreadable == null
                ? new Decisions(HardToUndo.of(input.planId(), input.questions(), input.decisionLog()), null)
                : new Decisions(List.of(), "the question or the decision log could not be read: " + unreadable);
        return switch (ModuleCrawl.crawl(input.crawl())) {
            case ModuleCrawl.Unreadable(var side, var reason) -> {
                var cause = "the tree at %s could not be read: %s".formatted(side, reason);
                yield map(State.INDETERMINATE, ChangeMapDelta.withoutTrees(thirdParty), Reach.notComputed(cause),
                        decisions, cause);
            }
            case ModuleCrawl.TwoTrees trees -> overTrees(trees, thirdParty, decisions, input);
        };
    }

    private static ChangeMap map(State state, ChangeMapDelta delta, Reach reach, Decisions decisions,
            @Nullable String cause) {
        return new ChangeMap(state, delta, reach, decisions.entries(), cause, decisions.notComputed());
    }

    private static ChangeMap overTrees(ModuleCrawl.TwoTrees trees, ThirdParty thirdParty, Decisions decisions,
            Input input) {
        var delta = ChangeMapDelta.of(trees, thirdParty);
        if (!input.footprint().measured()) {
            var cause = "the realized footprint is not measured: " + input.footprint().reason();
            return map(State.INDETERMINATE, delta, Reach.notComputed(cause), decisions, cause);
        }
        var partialCause = delta.partialCause();
        if (partialCause.isPresent()) {
            return map(State.PARTIAL, delta, Reach.notComputed("the map is partial"), decisions,
                    partialCause.get());
        }
        return map(State.COMPLETE, delta,
                reach(trees.head(), input.footprint(), Objects.requireNonNullElse(input.crawl().projectPath(), "")),
                decisions, null);
    }

    /**
     * @return whether the map has nothing to show: a complete map whose delta states nothing
     *         ({@link ChangeMapDelta#statesNothing()}) and whose plan took no hard-to-undo decision. A map that is
     *         not complete, or that leaves the third-party part or the decisions out with their reason, is never
     *         empty, because the reader must learn what was not computed. A module whose edges are not all known
     *         does not make a map without a change non-empty: for a Maven or a Gradle module that is always so
     */
    public boolean isEmpty() {
        return state == State.COMPLETE && delta.statesNothing() && hardToUndo.isEmpty()
                && hardToUndoNotComputed == null;
    }

    private static Reach reach(CrawledTree head, FootprintResolver.Resolution footprint, String projectPath) {
        var roots = new LinkedHashMap<String, String>();
        for (var module : head.snapshot().modules()) {
            roots.put(module.path(), module.moduleId());
        }
        var owning = OwningModule.of(roots,
                new PathAttributionMerge.AttributionTable(List.of(), List.of(), List.of()));
        var paths = new ArrayList<>(footprint.realizedFiles());
        footprint.realizedRenames().forEach(rename -> {
            paths.add(rename.from());
            paths.add(rename.to());
        });
        var touched = new TreeSet<String>();
        var prefix = projectPath.isEmpty() ? "" : projectPath + "/";
        for (var path : paths) {
            if (path.startsWith(prefix)) {
                owning.owner(path.substring(prefix.length())).ifPresent(touched::add);
            }
        }
        var builder = Reach.builder().touchedTotal(touched.size()).touched(capped(touched))
                .dependentsTotal(0).dependents(List.of());
        if (!head.edgesPartial().isEmpty()) {
            return builder.dependentsNotComputed(ModuleGraph.GRAPH_EDGES_UNKNOWN_REASON).build();
        }
        var dependents = new TreeSet<String>();
        for (var edge : head.edges()) {
            if (touched.contains(edge.to())) {
                dependents.add(edge.from());
            }
        }
        dependents.removeAll(touched);
        return builder.dependentsTotal(dependents.size()).dependents(capped(dependents)).build();
    }

    private static List<String> capped(Set<String> names) {
        return names.stream().limit(MAX_REACH_NAMES).toList();
    }

    /**
     * @return the result as the finalize facts carry it: the one member {@value #FACT_NAME} with {@code state},
     *         {@code modules_added}, {@code modules_removed}, {@code modules_not_comparable}, {@code edges_added},
     *         {@code edges_removed}, {@code edges_partial}, {@code reach}, the third-party part
     *         ({@code third_party_added}, {@code third_party_removed} and {@code replaced}, or
     *         {@code third_party_not_computed} with the reason in their place), the decisions ({@code hard_to_undo},
     *         or {@code hard_to_undo_not_computed} with the cause in its place) and, for a map that is not
     *         complete, {@code cause}
     */
    public Map<String, Object> asFacts() {
        var map = new LinkedHashMap<String, Object>();
        map.put("state", state.wireName());
        map.put("modules_added", delta.modulesAdded());
        map.put("modules_removed", delta.modulesRemoved());
        map.put("modules_not_comparable", delta.modulesNotComparable());
        map.put("edges_added", edgeFacts(delta.edgesAdded()));
        map.put("edges_removed", edgeFacts(delta.edgesRemoved()));
        map.put("edges_partial", List.copyOf(new TreeSet<>(delta.edgesPartial())));
        var thirdPartyNotComputed = delta.thirdPartyFailure() != null ? delta.thirdPartyFailure()
                : delta.thirdPartyNotCompared();
        if (thirdPartyNotComputed != null) {
            map.put("third_party_not_computed", thirdPartyNotComputed);
        } else {
            map.put("third_party_added", delta.thirdPartyAdded().stream().map(ChangeMap::coordinateFacts).toList());
            map.put("third_party_removed",
                    delta.thirdPartyRemoved().stream().map(ChangeMap::coordinateFacts).toList());
            map.put("replaced", delta.replaced().stream().map(ChangeMap::replacedFacts).toList());
        }
        map.put("reach", reachFacts());
        if (hardToUndoNotComputed != null) {
            map.put("hard_to_undo_not_computed", hardToUndoNotComputed);
        } else {
            map.put("hard_to_undo", hardToUndo.stream().map(ChangeMap::decisionFacts).toList());
        }
        if (cause != null) {
            map.put("cause", cause);
        }
        var facts = new LinkedHashMap<String, Object>();
        facts.put(FACT_NAME, map);
        return facts;
    }

    private static Map<String, Object> coordinateFacts(ChangeMapDelta.Coordinate coordinate) {
        var fact = new LinkedHashMap<String, Object>();
        fact.put(MODULE, coordinate.module());
        fact.put(SCOPE, coordinate.scope());
        fact.put("coordinate", coordinate.text());
        return fact;
    }

    private static List<Map<String, Object>> edgeFacts(List<ModuleEdge> edges) {
        return edges.stream().map(edge -> {
            var fact = new LinkedHashMap<String, Object>();
            fact.put(FROM, edge.from());
            fact.put(TO, edge.to());
            return (Map<String, Object>) fact;
        }).toList();
    }

    private static Map<String, Object> replacedFacts(ChangeMapDelta.Replaced replaced) {
        var fact = new LinkedHashMap<String, Object>();
        fact.put(MODULE, replaced.module());
        fact.put(SCOPE, replaced.scope());
        fact.put("removed", replaced.removed());
        fact.put("added", replaced.added());
        return fact;
    }

    private Map<String, Object> reachFacts() {
        var fact = new LinkedHashMap<String, Object>();
        fact.put("computed", reach.computed());
        if (reach.notComputed() != null) {
            fact.put("not_computed", reach.notComputed());
            return fact;
        }
        fact.put("touched_total", reach.touchedTotal());
        fact.put("touched", reach.touched());
        if (reach.dependentsNotComputed() != null) {
            fact.put("dependents_not_computed", reach.dependentsNotComputed());
        } else {
            fact.put("dependents_total", reach.dependentsTotal());
            fact.put("dependents", reach.dependents());
        }
        return fact;
    }

    private static Map<String, Object> decisionFacts(HardToUndo.Entry entry) {
        var fact = new LinkedHashMap<String, Object>();
        fact.put("reversibility", entry.reversibility().wireName());
        fact.put("title", entry.title());
        fact.put("option", entry.optionTaken());
        if (entry.decider() != null) {
            fact.put("decider", entry.decider().wireName());
        }
        fact.put("uri", entry.uri());
        return fact;
    }
}
