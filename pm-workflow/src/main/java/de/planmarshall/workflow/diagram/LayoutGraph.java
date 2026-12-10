/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.diagram;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The neutral input of {@link PositionedLayout}: the nodes and the edges of a graph and the direction it grows in
 * (Workflow DSL Specification, Positioned Layout).
 * <p>
 * The neutral graph is the seam to the two graphs the specification names: the states of a unit of the plan instance,
 * whose nodes carry the {@code node_id} of the process tree and the kind of the state, and the modules of a plan's
 * change map, whose nodes carry the module name and whose edges are of kind {@code kept}, {@code added} or
 * {@code removed}. An adapter of the caller puts its own data into these records; the layout itself knows nothing of a
 * unit and of a change map.
 * <p>
 * The nodes are in <em>declaration order</em>, and the layering reads that order: it is the order the layout breaks
 * every tie in, so the same graph always gives the same form. The first node is the start of the depth-first search
 * that finds the back edges and is the unit's start state when the caller passes a unit's states; a caller whose graph
 * has no start state (the change map) passes its nodes ordered by node id, which makes the same tie-break rule the
 * order by name. The identifiers are unique: a duplicate is refused, because the edges address the nodes by it.
 * <p>
 * Example:
 * {@snippet :
 * var graph = new LayoutGraph(
 *         List.of(new LayoutGraph.Node("draft", "auto", "draft the plan"),
 *                 new LayoutGraph.Node("done", "terminal", "done")),
 *         List.of(new LayoutGraph.Edge("draft", "done", "done", "the plan is drafted")),
 *         LayoutDirection.DOWN);
 * }
 *
 * @param nodes     the nodes, in declaration order
 * @param edges     the edges, in declaration order
 * @param direction the direction the graph grows in
 * @since 0.1
 */
record LayoutGraph(List<Node> nodes, List<Edge> edges, LayoutDirection direction) {

    /**
     * Refuses a graph a component is absent from or whose node identifiers repeat, and copies the lists so that a
     * caller's later change of its own list does not reach the layout.
     */
    LayoutGraph {
        Objects.requireNonNull(nodes, "nodes");
        Objects.requireNonNull(edges, "edges");
        Objects.requireNonNull(direction, "direction");
        var seen = new LinkedHashMap<String, Node>();
        for (var node : nodes) {
            Objects.requireNonNull(node, "node");
            if (seen.putIfAbsent(node.id(), node) != null) {
                throw new IllegalArgumentException("the node id '%s' is declared twice".formatted(node.id()));
            }
        }
        nodes = List.copyOf(nodes);
        edges = List.copyOf(edges);
    }

    /**
     * @param nodes     the nodes, in declaration order
     * @param edges     the edges, in declaration order
     * @param direction the direction the graph grows in
     * @return a graph of these parts
     */
    static LayoutGraph of(List<Node> nodes, List<Edge> edges, LayoutDirection direction) {
        return new LayoutGraph(nodes, edges, direction);
    }

    /**
     * @return the nodes of the graph by their identifier, in declaration order
     */
    Map<String, Node> nodesById() {
        var byId = new LinkedHashMap<String, Node>();
        nodes.forEach(node -> byId.put(node.id(), node));
        return byId;
    }

    /**
     * One node of the neutral graph.
     *
     * @param id    the identifier the edges name; for a unit, the {@code node_id} of the process tree
     * @param kind  the kind of the node, written as it is: the kind of a state, or the role of a module
     * @param label the text the client draws in the box; {@code null} for a node without a label
     */
    record Node(String id, String kind, @Nullable String label) {

        /** Refuses a node without an identifier or a kind; the label may be absent. */
        Node {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(kind, "kind");
        }
    }

    /**
     * One directed edge of the neutral graph.
     *
     * @param from  the identifier of the source node
     * @param to    the identifier of the target node
     * @param kind  the kind of the edge, written as it is: the outcome of a unit's transition, or {@code kept},
     *              {@code added} or {@code removed} for a change map
     * @param label the text the client draws beside the edge; {@code null} for an edge without a label
     */
    @Builder
    record Edge(String from, String to, String kind, @Nullable String label) {

        /** Refuses an edge without a source, a target or a kind; the label may be absent. */
        Edge {
            Objects.requireNonNull(from, "from");
            Objects.requireNonNull(to, "to");
            Objects.requireNonNull(kind, "kind");
        }
    }
}
