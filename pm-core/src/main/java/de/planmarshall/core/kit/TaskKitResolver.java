/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.kit;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * Selects the kit of a task from the plan's bound set by labels (PM-SKILL-6). It is pure: the same labels and the same
 * set give the same kit, in the same order.
 * <p>
 * The task's labels are its deliverable's, closed over parents and implied concerns, with the activity of its work; an
 * item is selected by {@link TaskLabels#matches(ItemLabels)}. A server gives the allowed tools that pass its labels and
 * their own, so a tool narrows its server and never widens it. A verification has no activity and gets no item at all,
 * a universal one included: it runs with the worker-protocol skills alone.
 *
 * @param vocabulary the vocabulary the labels are closed over
 * @param bound      the set the plan bound at its start
 * @since 0.1
 */
public record TaskKitResolver(KitVocabulary vocabulary, BoundSet bound) {

    private static final TaskLabels NO_LABELS = new TaskLabels(Set.of(), Set.of(), Set.of(), Set.of());

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public TaskKitResolver {
        Objects.requireNonNull(vocabulary, "vocabulary");
        Objects.requireNonNull(bound, "bound");
    }

    /**
     * @param task the task
     * @return the task's kit with the explanation of every item
     * @throws IllegalArgumentException if a label of the deliverable is not one of the vocabulary, or the matched items
     *                                  refine each other in a cycle
     */
    public TaskKit resolve(KitTask task) {
        Objects.requireNonNull(task, "task");
        var kit = TaskKit.builder().deliverable(task.labels().deliverable()).taskId(task.taskId());
        var activity = task.activity().label().orElse(null);
        if (activity == null) {
            return kit.labels(NO_LABELS).skills(List.of()).tools(List.of()).build();
        }
        var labels = task.labels();
        var closed = TaskLabels.close(vocabulary, labels.on(KitAxis.ECOSYSTEM), labels.on(KitAxis.TECHNOLOGY),
                labels.on(KitAxis.CONCERN), Set.of(activity));
        var sources = sources(task, activity);
        var skills = new ArrayList<SelectedSkill>();
        var tools = new ArrayList<SelectedTool>();
        for (var item : ordered(bound.items().stream().filter(item -> closed.matches(item.item().labels())).toList())) {
            switch (item) {
                case BoundSkill skill -> skills.add(
                        new SelectedSkill(skill, matches(skill.item().labels(), closed, sources)));
                case BoundServer server -> tools.addAll(tools(server, closed, sources));
            }
        }
        return kit.labels(closed).skills(skills).tools(tools).build();
    }

    /**
     * Resolves the kits of a plan's tasks and writes nothing, as the outline gate's derivation dry-run does.
     *
     * @param tasks the tasks of the plan
     * @return the kit of each task, their union with each item's digest, and a finding for each kit above the bound
     * @throws IllegalArgumentException if two tasks have one id, or a task cannot be resolved
     */
    public PlanKit dryRun(List<KitTask> tasks) {
        var ids = new HashSet<String>();
        var kits = new ArrayList<TaskKit>();
        for (var task : Objects.requireNonNull(tasks, "tasks")) {
            if (!ids.add(task.taskId())) {
                throw new IllegalArgumentException("Two tasks have the id '%s'".formatted(task.taskId()));
            }
            kits.add(resolve(task));
        }
        return new PlanKit(kits, union(kits), kits.stream().map(TaskKitBound::check).flatMap(Optional::stream).toList());
    }

    private static List<PlanKit.Item> union(List<TaskKit> kits) {
        var toolsOfItem = new TreeMap<String, Set<String>>();
        var items = new LinkedHashSet<BoundItem>();
        for (var kit : kits) {
            for (var selected : kit.skills()) {
                items.add(selected.skill());
            }
            for (var selected : kit.tools()) {
                items.add(selected.server());
                toolsOfItem.computeIfAbsent(selected.server().item().id(), _ -> new TreeSet<>()).add(selected.id());
            }
        }
        return ordered(items).stream().map(item -> new PlanKit.Item(item.item().id(), item.digest(),
                toolsOfItem.getOrDefault(item.item().id(), Set.of()))).toList();
    }

    private static List<BoundItem> ordered(Collection<BoundItem> items) {
        Map<String, BoundItem> byId = items.stream()
                .collect(Collectors.toMap(item -> item.item().id(), Function.identity()));
        return KitOrder.order(items.stream().map(BoundItem::item).toList()).stream()
                .map(item -> byId.get(item.id())).toList();
    }

    private static List<SelectedTool> tools(BoundServer server, TaskLabels closed, List<SourcedLabel> sources) {
        var selected = new ArrayList<SelectedTool>();
        for (var tool : server.tools()) {
            var narrowing = tool.narrowing().orElse(null);
            if (narrowing == null || passes(narrowing, closed)) {
                selected.add(new SelectedTool(server, tool,
                        matches(effective(server.item().labels(), narrowing), closed, sources)));
            }
        }
        selected.sort(Comparator.comparing(SelectedTool::id));
        return selected;
    }

    /** Whether a tool's own labels pass every axis; a tool without any has its server's and passes. */
    private static boolean passes(ItemLabels narrowing, TaskLabels closed) {
        for (var axis : KitAxis.values()) {
            if (!closed.matchesOn(axis, narrowing)) {
                return false;
            }
        }
        return true;
    }

    private static ItemLabels effective(ItemLabels server, @Nullable ItemLabels tool) {
        if (tool == null) {
            return server;
        }
        // 'general' passes for every task, so it narrows nothing and the server's ecosystem is the one that decided.
        var ecosystem = tool.ecosystemLabel().filter(label -> !KitVocabulary.GENERAL.equals(label))
                .or(server::ecosystemLabel).or(tool::ecosystemLabel).orElse(null);
        return ItemLabels.builder().ecosystem(ecosystem)
                .technologies(narrowed(tool.technologies(), server.technologies()))
                .concerns(narrowed(tool.concerns(), server.concerns()))
                .activities(narrowed(tool.activities(), server.activities())).build();
    }

    private static Set<String> narrowed(Set<String> tool, Set<String> server) {
        return tool.isEmpty() ? server : tool;
    }

    private List<SourcedLabel> sources(KitTask task, String activity) {
        var sources = new LinkedHashSet<SourcedLabel>();
        task.labels().labels().forEach(label -> sources.add(canonical(label)));
        for (var technology : task.labels().on(KitAxis.TECHNOLOGY)) {
            var child = canonical(technology);
            for (var parent = vocabulary.parentOf(child); parent.isPresent(); parent = vocabulary.parentOf(child)) {
                sources.add(new SourcedLabel(KitAxis.TECHNOLOGY, parent.get(), new LabelSource.ParentOf(child)));
                child = parent.get();
            }
        }
        sources.add(new SourcedLabel(KitAxis.ACTIVITY, activity, new LabelSource.TaskWork(task.activity())));
        return List.copyOf(sources);
    }

    /** The label under the name the closure matches it by, so that one given by an alias is found by its match. */
    private SourcedLabel canonical(SourcedLabel label) {
        var source = switch (label.source()) {
            case LabelSource.ImpliedBy(var technology) -> new LabelSource.ImpliedBy(canonical(technology));
            case LabelSource.ParentOf(var technology) -> new LabelSource.ParentOf(canonical(technology));
            default -> label.source();
        };
        return new SourcedLabel(label.axis(), canonical(label.label()), source);
    }

    private String canonical(String label) {
        return vocabulary.canonical(label).orElse(label);
    }

    private static List<LabelMatch> matches(ItemLabels item, TaskLabels closed, List<SourcedLabel> sources) {
        var matches = new ArrayList<LabelMatch>();
        item.ecosystemLabel().ifPresent(ecosystem -> matches.add(KitVocabulary.GENERAL.equals(ecosystem)
                ? new LabelMatch(KitAxis.ECOSYSTEM, ecosystem,
                List.of(new SourcedLabel(KitAxis.ECOSYSTEM, ecosystem, new LabelSource.EveryTask())))
                : new LabelMatch(KitAxis.ECOSYSTEM, ecosystem, trace(KitAxis.ECOSYSTEM, ecosystem, sources))));
        matches.addAll(shared(KitAxis.TECHNOLOGY, item.technologies(), closed.technologies(), sources));
        matches.addAll(shared(KitAxis.CONCERN, item.concerns(), closed.concerns(), sources));
        matches.addAll(shared(KitAxis.ACTIVITY, item.activities(), closed.activities(), sources));
        return matches;
    }

    private static List<LabelMatch> shared(KitAxis axis, Set<String> item, Set<String> task,
            List<SourcedLabel> sources) {
        return item.stream().filter(task::contains).sorted()
                .map(label -> new LabelMatch(axis, label, trace(axis, label, sources))).toList();
    }

    private static List<SourcedLabel> trace(KitAxis axis, String label, List<SourcedLabel> sources) {
        var trace = new LinkedHashSet<SourcedLabel>();
        var pending = new ArrayDeque<SourcedLabel>(of(axis, label, sources));
        while (!pending.isEmpty()) {
            var next = pending.poll();
            if (trace.add(next)) {
                switch (next.source()) {
                    case LabelSource.ImpliedBy(var technology) ->
                        pending.addAll(of(KitAxis.TECHNOLOGY, technology, sources));
                    case LabelSource.ParentOf(var technology) ->
                        pending.addAll(of(KitAxis.TECHNOLOGY, technology, sources));
                    case LabelSource.ModuleRecord _, LabelSource.Detected _, LabelSource.ChangedFile _,
                        LabelSource.AddedByOutline _, LabelSource.TaskWork _, LabelSource.EveryTask _ -> {
                        // a source of its own, which leads to no other label
                    }
                }
            }
        }
        return List.copyOf(trace);
    }

    private static List<SourcedLabel> of(KitAxis axis, String label, List<SourcedLabel> sources) {
        return sources.stream().filter(source -> source.axis() == axis && source.label().equals(label)).toList();
    }
}
