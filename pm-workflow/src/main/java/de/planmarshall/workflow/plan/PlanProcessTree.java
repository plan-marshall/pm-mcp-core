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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.UnaryOperator;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.PlanHistoryLine;
import de.planmarshall.core.store.ProjectStoreIdentity;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.workflow.ast.Phase;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateBehavior.SubWorkflowCall;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;

/**
 * The process of one plan as a tree derived on read from the instance in force, its history and its records
 * (Runtime &amp; Interaction Model Specification § The Plan's Process as a Structure).
 * <p>
 * The roots are the states of the plan unit in declaration order. A state that calls a sub-workflow is a
 * {@code phase} when its callee is a phase unit, otherwise a {@code sub_workflow}, and its children are the states of
 * the called unit; every other state is a {@code state} carrying its state kind. The {@code node_id} is the path of
 * state ids from the plan unit, built by {@link #nodeId(List, String)}, so a state repeated in two calls or two
 * versions has a distinct identity. The derived state, run count and entry and exit times come from the plan's
 * history; the job and task bindings, the pause-derived activity and the tokens come from the plan's records. Nothing
 * is stored and no DSL text is carried.
 *
 * @param nodes           the root nodes, in declaration order
 * @param path            the {@code node_id} path to the current position
 * @param context         the plan's context
 * @param instanceVersion the instance version in force
 * @since 0.1
 */
@Builder
public record PlanProcessTree(List<ProcessNode> nodes, List<String> path, ProcessContext context,
int instanceVersion) {

    /**
     * @throws NullPointerException if a required component is {@code null}
     */
    public PlanProcessTree {
        nodes = List.copyOf(Objects.requireNonNull(nodes, "nodes"));
        path = List.copyOf(Objects.requireNonNull(path, "path"));
        Objects.requireNonNull(context, "context");
    }

    /**
     * The node id of a state at a path of call-site state ids from the plan unit.
     *
     * @param callSitePath the call-site state ids from the plan unit; empty at the plan unit
     * @param stateId      the state id in the unit at that call site
     * @return the state's {@code node_id}
     */
    public static String nodeId(List<String> callSitePath, String stateId) {
        Objects.requireNonNull(callSitePath, "callSitePath");
        Objects.requireNonNull(stateId, "stateId");
        if (callSitePath.isEmpty()) {
            return stateId;
        }
        return String.join("/", callSitePath) + "/" + stateId;
    }

    /**
     * @param callSitePrefix the call-site state ids joined with {@code /}; empty at the plan unit
     * @param stateId        the state id in the unit at that call site
     * @return the state's {@code node_id}
     */
    public static String nodeId(String callSitePrefix, String stateId) {
        Objects.requireNonNull(callSitePrefix, "callSitePrefix");
        Objects.requireNonNull(stateId, "stateId");
        return callSitePrefix.isEmpty() ? stateId : callSitePrefix + "/" + stateId;
    }

    /**
     * The call-site prefix of the node ids of the unit a history line was written in. A line that names its calling
     * states carries the prefix itself; a line written before the member existed is resolved by its call path, under
     * the first call site of the unit.
     *
     * @param line     the history line
     * @param prefixes the prefix of the first call site of every call path of the version
     * @return the prefix, empty for the plan unit
     */
    static String callSitePrefix(PlanHistoryLine line, Map<List<String>, String> prefixes) {
        return line.callerPath().isEmpty() ? prefixes.getOrDefault(line.callPath(), "")
                : String.join("/", line.callerPath());
    }

    /**
     * @param callSitePrefix the call-site state ids joined with {@code /}
     * @return the identity function for the unit at that call site
     */
    public static UnaryOperator<String> nodeIds(String callSitePrefix) {
        return stateId -> nodeId(callSitePrefix, stateId);
    }

    /**
     * The records the tree reads: the status, the job records, the queue task records and the metrics rows.
     *
     * @param status      the workflow status of the plan
     * @param jobs        the job records of the plan
     * @param queueTasks  the queue task records of the plan
     * @param metricsRows the task rows of the plan's metrics store
     * @since 0.1
     */
    @Builder
    public record Records(WorkflowStatus status, List<JobRecord> jobs, List<QueueTaskRecord> queueTasks,
    List<MetricsRow> metricsRows) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public Records {
            Objects.requireNonNull(status, "status");
            jobs = List.copyOf(Objects.requireNonNull(jobs, "jobs"));
            queueTasks = List.copyOf(Objects.requireNonNull(queueTasks, "queueTasks"));
            metricsRows = List.copyOf(Objects.requireNonNull(metricsRows, "metricsRows"));
        }
    }

    /**
     * Builds the process tree of the instance in force.
     *
     * @param instance     the plan instance in force
     * @param history      the plan's history, in log order
     * @param records      the plan's records
     * @param project      the project's store identity
     * @param epic         the epic's header; {@code null} when the plan is not orchestrated by an epic
     * @param activityLink the function that answers the activity URI of a queue task
     * @return the tree
     */
    public static PlanProcessTree build(PlanInstance instance, List<PlanHistoryLine> history, Records records,
            ProjectStoreIdentity project, @Nullable EpicHeader epic, UnaryOperator<String> activityLink) {
        return build(instance, history, records, project, epic, activityLink, Map.of());
    }

    /**
     * Builds the process tree of the instance in force, expanding the digest-bound sub-units the caller resolved.
     *
     * @param instance     the plan instance in force
     * @param history      the plan's history, in log order
     * @param records      the plan's records
     * @param project      the project's store identity
     * @param epic         the epic's header; {@code null} when the plan is not orchestrated by an epic
     * @param activityLink the function that answers the activity URI of a queue task
     * @param subUnits     the resolved digest-bound sub-units by unit id
     * @return the tree
     */
    public static PlanProcessTree build(PlanInstance instance, List<PlanHistoryLine> history, Records records,
            ProjectStoreIdentity project, @Nullable EpicHeader epic, UnaryOperator<String> activityLink,
            Map<String, WorkflowDefinition> subUnits) {
        Objects.requireNonNull(instance, "instance");
        Objects.requireNonNull(history, "history");
        Objects.requireNonNull(records, "records");
        Objects.requireNonNull(project, "project");
        Objects.requireNonNull(activityLink, "activityLink");
        Objects.requireNonNull(subUnits, "subUnits");
        var status = records.status();
        var units = new LinkedHashMap<String, WorkflowDefinition>();
        units.put(instance.unit().id(), instance.unit());
        instance.units().forEach(composed -> units.put(composed.unit(), composed.definition()));
        units.putAll(subUnits);
        var origins = new LinkedHashMap<String, UnitOrigin>();
        instance.header().inputs().templates()
                .forEach(reference -> origins.putIfAbsent(reference.unit(), reference.origin()));
        instance.header().inputs().subUnits()
                .forEach(reference -> origins.putIfAbsent(reference.unit(), reference.origin()));
        var currentPath = currentPath(status);
        var treeBuilder = new TreeBuilder(instance, history, records, currentPath, units, origins, activityLink);
        var nodes = treeBuilder.roots();
        var version = status.instanceVersionInForce().orElse(instance.version());
        var context = ProcessContext.builder()
                .project(new ProcessContext.Project(project.projectId(), project.displayName()))
                .epic(epic == null ? null : new ProcessContext.Epic(epic.epicId(), epic.title()))
                .activity(status.activity().map(WorkflowStatus.Activity::wireName).orElse(null))
                .tokens(PlanTokens.of(instance.header().planId(), records.metricsRows()))
                .instanceVersion(version)
                .build();
        return new PlanProcessTree(nodes, currentPath, context, version);
    }

    private static List<String> currentPath(WorkflowStatus status) {
        var path = new ArrayList<String>();
        var prefix = "";
        for (var frame : status.callStack()) {
            prefix = PlanProcessTree.nodeId(prefix, frame.callerStateId());
            path.add(prefix);
        }
        path.add(PlanProcessTree.nodeId(prefix, status.state()));
        return List.copyOf(path);
    }

    /** Builds the nodes of one instance tree. */
    private static final class TreeBuilder {

        private final PlanInstance instance;
        private final List<PlanHistoryLine> history;
        private final Records records;
        private final List<String> currentPath;
        private final Map<String, WorkflowDefinition> units;
        private final Map<String, UnitOrigin> origins;
        private final UnaryOperator<String> activityLink;
        private final boolean ended;
        private final Set<String> nodeIds = new LinkedHashSet<>();

        private TreeBuilder(PlanInstance instance, List<PlanHistoryLine> history, Records records,
                List<String> currentPath, Map<String, WorkflowDefinition> units, Map<String, UnitOrigin> origins,
                UnaryOperator<String> activityLink) {
            this.instance = instance;
            this.history = history;
            this.records = records;
            this.currentPath = currentPath;
            this.units = units;
            this.origins = origins;
            this.activityLink = activityLink;
            this.ended = planEnded(instance, history);
        }

        /** Whether the root history reached a terminal state of the plan unit, so unvisited states are not taken. */
        private static boolean planEnded(PlanInstance instance, List<PlanHistoryLine> history) {
            var last = new LinkedHashMap<String, PlanHistoryLine.Event>();
            for (var line : history) {
                if (line.callPath().isEmpty()
                        && (line.event() == PlanHistoryLine.Event.ENTERED
                        || line.event() == PlanHistoryLine.Event.LEFT)) {
                    last.put(line.node(), line.event());
                }
            }
            return instance.unit().states().values().stream().anyMatch(state -> state.terminalOutcome() != null
                    && last.get(state.id()) == PlanHistoryLine.Event.ENTERED);
        }

        private ProcessNode.UnitLevel levelOf(String unitId) {
            var origin = origins.get(unitId);
            if (origin == null) {
                var definition = units.get(unitId);
                origin = definition != null ? definition.origin() : UnitOrigin.DEFAULT;
            }
            return ProcessNode.UnitLevel.ofOrigin(origin);
        }

        private WorkflowDefinition prunedUnit(PrunedElement pruned) {
            var candidate = switch (pruned.element()) {
                case STATE -> pruned.id();
                case CALL -> {
                    var slash = pruned.id().indexOf('/');
                    yield slash > 0 ? pruned.id().substring(0, slash) : pruned.id();
                }
                default -> null;
            };
            if (candidate != null) {
                for (var unit : units.values()) {
                    if (unit.states().containsKey(candidate)) {
                        return unit;
                    }
                }
            }
            return instance.unit();
        }

        private List<ProcessNode> roots() {
            var result = new ArrayList<ProcessNode>();
            result.addAll(expand(instance.unit(), List.of(), List.of(), true));
            for (var pruned : instance.header().pruned()) {
                var node = prunedNode(pruned);
                if (node != null && nodeIds.add(node.nodeId())) {
                    result.add(node);
                }
            }
            return List.copyOf(result);
        }

        private List<ProcessNode> expand(WorkflowDefinition unit, List<String> callSitePath,
                List<String> unitCallPath, boolean root) {
            var branchHistory = history.stream().filter(line -> line.writtenIn(unitCallPath, callSitePath)).toList();
            var derived = new LinkedHashMap<String, PlanProcessStates.NodeState>();
            for (var state : PlanProcessStates.deriveUnit(unit, branchHistory, root)) {
                derived.putIfAbsent(state.node(), state);
            }
            var nodes = new ArrayList<ProcessNode>();
            for (var state : unit.states().values()) {
                var nodeId = nodeId(callSitePath, state.id());
                if (nodeIds.add(nodeId)) {
                    nodes.add(expandState(unit, state, branchHistory, derived, callSitePath, unitCallPath, nodeId));
                }
            }
            return List.copyOf(nodes);
        }

        private ProcessNode expandState(WorkflowDefinition unit, StateNode state, List<PlanHistoryLine> branchHistory,
                Map<String, PlanProcessStates.NodeState> derived, List<String> callSitePath,
                List<String> unitCallPath, String nodeId) {
            var currentNodePath = nodePath(callSitePath, state.id());
            var nodeState = nodeStateFor(state, derived);
            if (ended && nodeState.state() == PlanProcessStates.State.PLANNED) {
                nodeState = notTaken(state.id());
            }
            var entered = historyLines(branchHistory, state.id(), PlanHistoryLine.Event.ENTERED);
            var left = historyLines(branchHistory, state.id(), PlanHistoryLine.Event.LEFT);
            var runs = entered.size();
            var current = isCurrent(currentNodePath);
            var call = callOf(state);
            var children = childrenOf(state, call, callSitePath, unitCallPath);
            return ProcessNode.builder()
                    .nodeId(nodeId)
                    .kind(kindOf(call))
                    .unit(unit.id())
                    .unitLevel(levelOf(unit.id()))
                    .stateKind(call == null ? stateKind(state) : null)
                    .state(nodeState.state())
                    .outcome(nodeState.outcome())
                    .reason(nodeState.reason())
                    .runCount(runs)
                    .currentRun(current ? runs : 0)
                    .firstEnteredAt(entered.isEmpty() ? null : entered.getFirst().at())
                    .lastEnteredAt(entered.isEmpty() ? null : entered.getLast().at())
                    .firstExitedAt(left.isEmpty() ? null : left.getFirst().at())
                    .lastExitedAt(left.isEmpty() ? null : left.getLast().at())
                    .jobId(leafJobId(state, currentNodePath))
                    .tasks(leafTasks(state, currentNodePath))
                    .children(children)
                    .build();
        }

        private static List<String> nodePath(List<String> callSitePath, String stateId) {
            var path = new ArrayList<String>();
            var prefix = "";
            for (var segment : callSitePath) {
                prefix = PlanProcessTree.nodeId(prefix, segment);
                path.add(prefix);
            }
            path.add(PlanProcessTree.nodeId(prefix, stateId));
            return List.copyOf(path);
        }

        private static PlanProcessStates.NodeState notTaken(String stateId) {
            return PlanProcessStates.NodeState.builder()
                    .node(stateId)
                    .state(PlanProcessStates.State.NOT_TAKEN)
                    .outcome(null)
                    .reason(null)
                    .build();
        }

        private static PlanProcessStates.NodeState nodeStateFor(StateNode state,
                Map<String, PlanProcessStates.NodeState> derived) {
            var nodeState = derived.get(state.id());
            if (nodeState != null) {
                return nodeState;
            }
            return PlanProcessStates.NodeState.builder()
                    .node(state.id())
                    .state(PlanProcessStates.State.PLANNED)
                    .outcome(null)
                    .reason(null)
                    .build();
        }

        private static List<PlanHistoryLine> historyLines(List<PlanHistoryLine> history, String stateId,
                PlanHistoryLine.Event event) {
            return history.stream()
                    .filter(line -> line.event() == event && line.node().equals(stateId))
                    .toList();
        }

        private boolean isCurrent(List<String> pathSegments) {
            return isPrefix(pathSegments, currentPath);
        }

        private static @Nullable SubWorkflowCall callOf(StateNode state) {
            return state.behavior() instanceof SubWorkflowCall call ? call : null;
        }

        private static ProcessNode.Kind kindOf(@Nullable SubWorkflowCall call) {
            if (call == null) {
                return ProcessNode.Kind.STATE;
            }
            return Phase.ofUnit(call.subWorkflowId()).isPresent() ? ProcessNode.Kind.PHASE
                    : ProcessNode.Kind.SUB_WORKFLOW;
        }

        private List<ProcessNode> childrenOf(StateNode state, @Nullable SubWorkflowCall call,
                List<String> callSitePath, List<String> unitCallPath) {
            if (call == null) {
                return List.of();
            }
            var callee = units.get(call.subWorkflowId());
            if (callee == null) {
                return List.of();
            }
            var calleeCallPath = new ArrayList<>(callSitePath);
            calleeCallPath.add(state.id());
            var calleeUnitPath = new ArrayList<>(unitCallPath);
            calleeUnitPath.add(call.subWorkflowId());
            return expand(callee, List.copyOf(calleeCallPath), List.copyOf(calleeUnitPath), false);
        }

        private @Nullable ProcessNode prunedNode(PrunedElement pruned) {
            var owner = prunedUnit(pruned);
            return switch (pruned.element()) {
                case STATE -> ProcessNode.builder()
                        .nodeId(pruned.id())
                        .kind(ProcessNode.Kind.STATE)
                        .unit(owner.id())
                        .unitLevel(levelOf(owner.id()))
                        .stateKind(null)
                        .state(PlanProcessStates.State.NOT_IN_PLAN)
                        .outcome(null)
                        .reason(pruned.reason().wireName())
                        .runCount(0)
                        .currentRun(0)
                        .jobId(null)
                        .tasks(List.of())
                        .children(List.of())
                        .build();
                case CALL -> {
                    var slash = pruned.id().indexOf('/');
                    var subWorkflow = slash > 0 ? pruned.id().substring(slash + 1) : pruned.id();
                    yield ProcessNode.builder()
                            .nodeId(pruned.id())
                            .kind(Phase.ofUnit(subWorkflow).isPresent() ? ProcessNode.Kind.PHASE
                                    : ProcessNode.Kind.SUB_WORKFLOW)
                            .unit(owner.id())
                            .unitLevel(levelOf(owner.id()))
                            .stateKind(null)
                            .state(PlanProcessStates.State.NOT_IN_PLAN)
                            .outcome(null)
                            .reason(pruned.reason().wireName())
                            .runCount(0)
                            .currentRun(0)
                            .jobId(null)
                            .tasks(List.of())
                            .children(List.of())
                            .build();
                }
                default -> null;
            };
        }

        private @Nullable String leafJobId(StateNode state, List<String> pathSegments) {
            if (!(state.behavior() instanceof StateBehavior.JobStep)
                    || !pathSegments.equals(currentPath)) {
                return null;
            }
            return records.status().activeJobBinding()
                    .filter(binding -> binding.stateId().equals(state.id()))
                    .map(WorkflowStatus.ActiveJob::jobId)
                    .orElse(null);
        }

        private List<ProcessNode.ActivityLink> leafTasks(StateNode state, List<String> pathSegments) {
            if (!(state.behavior() instanceof StateBehavior.ModelJob)) {
                return List.of();
            }
            var taskIds = new LinkedHashSet<String>();
            for (var task : records.queueTasks()) {
                if (task.stateId().equals(state.id())) {
                    taskIds.add(task.queueTaskId());
                }
            }
            if (pathSegments.equals(currentPath)) {
                records.status().activeTasks().values().forEach(entry -> taskIds.add(entry.queueTaskId()));
            }
            var links = new ArrayList<ProcessNode.ActivityLink>();
            for (var taskId : taskIds) {
                var link = Objects.requireNonNull(activityLink.apply(taskId),
                        () -> "the activity link function returned null for task '" + taskId + "'");
                links.add(new ProcessNode.ActivityLink(taskId, link));
            }
            return List.copyOf(links);
        }

        private static boolean isPrefix(List<String> prefix, List<String> value) {
            return value.size() >= prefix.size() && value.subList(0, prefix.size()).equals(prefix);
        }

        private static String stateKind(StateNode state) {
            return switch (state.behavior()) {
                case StateBehavior.InteractiveLinks _ -> "link";
                case StateBehavior.AutoStep _ -> "auto";
                case StateBehavior.JobStep job -> job.composite() ? "composite_job" : "job";
                case StateBehavior.ModelJob _ -> "job";
                case StateBehavior.SubWorkflowCall _ -> "call";
                case StateBehavior.QuestionWait _ -> "awaiting_user";
                case StateBehavior.TerminalState _ -> "terminal";
            };
        }
    }
}
