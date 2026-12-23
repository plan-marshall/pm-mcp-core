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

import de.planmarshall.core.architecture.DerivationMerge.MergedDependencyEdge;
import de.planmarshall.core.architecture.PathAttributionMerge;
import de.planmarshall.core.discovery.ModuleCrawl;
import de.planmarshall.core.discovery.ModuleCrawl.CrawledTree;
import de.planmarshall.core.discovery.ModuleEdge;
import de.planmarshall.core.discovery.ModuleGraph;
import de.planmarshall.core.discovery.OwningModule;
import de.planmarshall.core.discovery.QueryResult;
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
 * {@link #compute(Input)} is the callable step. It is computed at Phase 6 entry and again after every
 * {@code finalize.settle-commit}; each call crawls both trees, runs the offline dependency listing and reads the
 * footprint it is handed anew, so a dependency a finalize commit removes is in the map of the next call. The engine
 * of this repository has no hook at either point: the caller that owns the finalize unit makes the call.
 * <p>
 * The state is {@code indeterminate} when the realized footprint is not {@code measured} or a tree could not be read
 * at all, {@code partial} when a descriptor failed to parse on either side, the module edges were not derived or the
 * third-party coordinates were not read, and {@code complete} otherwise. Only a complete map computes its reach; a
 * partial or indeterminate map names the reach as not computed, never as empty. The map is review context: it blocks
 * nothing, and no gate or step reads its state.
 *
 * @param state      the state of the map
 * @param delta      the delta between the base and the head
 * @param reach      how far the change reaches
 * @param hardToUndo the hard-to-undo decisions of the plan, {@code irreversible} first
 * @param cause      why the map is not complete; {@code null} for a complete map
 * @since 0.1
 */
@Builder
public record ChangeMap(State state, ChangeMapDelta delta, Reach reach, List<HardToUndo.Entry> hardToUndo,
@Nullable String cause) {

    /** The name of the result in the finalize facts. */
    public static final String FACT_NAME = "change_map";

    /** The most module names a reach list carries. */
    public static final int MAX_REACH_NAMES = 20;

    private static final String RESOLVER_ID = "change-map";
    private static final String FROM = "from";
    private static final String TO = "to";
    private static final String MODULE = "module";

    /**
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if a complete map carries a cause, another map carries none, or a map that is
     *                                  not complete carries a computed reach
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
     *                              the edges of a touched module are not all known; {@code null} otherwise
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
     * @param baseline          the dependencies baseline of the project
     * @param planId            the plan
     * @param questions         the question records of the plan
     * @param decisionLog       the decision-log records of the plan
     * @since 0.1
     */
    @Builder
    public record Input(ModuleCrawl.Request crawl, FootprintResolver.Resolution footprint,
    SanityRun.@Nullable DependencyListing dependencyListing, SanityTeamFiles.Dependencies baseline,
    String planId, List<QuestionRecord> questions, List<DecisionRecord> decisionLog) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public Input {
            Objects.requireNonNull(crawl, "crawl");
            Objects.requireNonNull(footprint, "footprint");
            Objects.requireNonNull(baseline, "baseline");
            Objects.requireNonNull(planId, "planId");
            questions = List.copyOf(Objects.requireNonNull(questions, "questions"));
            decisionLog = List.copyOf(Objects.requireNonNull(decisionLog, "decisionLog"));
        }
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
        var hardToUndo = HardToUndo.of(input.planId(), input.questions(), input.decisionLog());
        return switch (ModuleCrawl.crawl(input.crawl())) {
            case ModuleCrawl.Unreadable(var side, var reason) -> {
                var cause = "the tree at %s could not be read: %s".formatted(side, reason);
                yield new ChangeMap(State.INDETERMINATE, ChangeMapDelta.withoutTrees(thirdParty),
                        Reach.notComputed(cause), hardToUndo, cause);
            }
            case ModuleCrawl.TwoTrees trees -> overTrees(trees, thirdParty, hardToUndo, input);
        };
    }

    private static ChangeMap overTrees(ModuleCrawl.TwoTrees trees, ThirdParty thirdParty,
            List<HardToUndo.Entry> hardToUndo, Input input) {
        var delta = ChangeMapDelta.of(trees, thirdParty);
        if (!input.footprint().measured()) {
            var cause = "the realized footprint is not measured: " + input.footprint().reason();
            return new ChangeMap(State.INDETERMINATE, delta, Reach.notComputed(cause), hardToUndo, cause);
        }
        var partialCause = delta.partialCause();
        if (partialCause.isPresent()) {
            return new ChangeMap(State.PARTIAL, delta, Reach.notComputed("the map is partial"), hardToUndo,
                    partialCause.get());
        }
        return new ChangeMap(State.COMPLETE, delta,
                reach(trees.head(), input.footprint(), Objects.requireNonNullElse(input.crawl().projectPath(), "")),
                hardToUndo, null);
    }

    private static Reach reach(CrawledTree head, FootprintResolver.Resolution footprint, String projectPath) {
        var roots = new LinkedHashMap<String, String>();
        var ids = new TreeSet<String>();
        for (var module : head.snapshot().modules()) {
            roots.put(module.path(), module.moduleId());
            ids.add(module.moduleId());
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
        if (touched.stream().anyMatch(head.edgesPartial()::contains)) {
            return builder.dependentsNotComputed(ModuleGraph.GRAPH_EDGES_UNKNOWN_REASON).build();
        }
        var graph = ModuleGraph.of(ids, head.edges().stream().map(ChangeMap::merged).toList(), List.of());
        if (graph.isEmptyOverMultipleModules()) {
            return builder.dependentsNotComputed(ModuleGraph.EMPTY_GRAPH_REASON).build();
        }
        var dependents = new TreeSet<String>();
        for (var module : touched) {
            if (graph.neighbours(module) instanceof QueryResult.Answered<ModuleGraph.NeighboursView>(var view, _)) {
                view.downstream().forEach(neighbour -> dependents.add(neighbour.moduleId()));
            }
        }
        dependents.removeAll(touched);
        return builder.dependentsTotal(dependents.size()).dependents(capped(dependents)).build();
    }

    private static MergedDependencyEdge merged(ModuleEdge edge) {
        return new MergedDependencyEdge(edge.from(), edge.to(), List.of(RESOLVER_ID), Map.of());
    }

    private static List<String> capped(Set<String> names) {
        return names.stream().limit(MAX_REACH_NAMES).toList();
    }

    /**
     * @return the result as the finalize facts carry it: the one member {@value #FACT_NAME} with {@code state},
     *         {@code modules_added}, {@code modules_removed}, {@code edges_added}, {@code edges_removed},
     *         {@code replaced}, {@code reach}, {@code hard_to_undo} and, for a map that is not complete,
     *         {@code cause}
     */
    public Map<String, Object> asFacts() {
        var map = new LinkedHashMap<String, Object>();
        map.put("state", state.wireName());
        map.put("modules_added", delta.modulesAdded());
        map.put("modules_removed", delta.modulesRemoved());
        map.put("edges_added", edgeFacts(delta.edgesAdded()));
        map.put("edges_removed", edgeFacts(delta.edgesRemoved()));
        map.put("replaced", delta.replaced().stream().map(ChangeMap::replacedFacts).toList());
        map.put("reach", reachFacts());
        map.put("hard_to_undo", hardToUndo.stream().map(ChangeMap::decisionFacts).toList());
        if (cause != null) {
            map.put("cause", cause);
        }
        var facts = new LinkedHashMap<String, Object>();
        facts.put(FACT_NAME, map);
        return facts;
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
        fact.put("scope", replaced.scope());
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
