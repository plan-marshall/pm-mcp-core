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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * Lays a neutral graph out as the data a client draws: the layered layout of Workflow DSL Specification, Positioned
 * Layout.
 * <p>
 * The layout assigns the nodes to layers along the edge direction, breaks every cycle by reversing each back edge a
 * depth-first search from the first node finds in declaration order, orders the nodes within a layer by
 * {@link #BARYCENTRE_SWEEPS} barycentre sweeps and routes each edge as an axis-aligned polyline from the border of its
 * source box to the border of its target box. An edge runs out of its source border into the empty gap beside its layer,
 * one run along the edge direction through a free corridor of every crossed layer — the middle of the interval between
 * two of that layer's boxes, or half the node gap ({@link #NODE_GAP_PX} / 2) outside its outermost box, whichever lies
 * nearest to the place the straight line would take — joined by a run in the empty gap beside each layer, and into the
 * target border on the side it comes from, so no segment of a route crosses a box; a back edge is drawn against the
 * direction of its layers and marked {@link LayoutForm.Edge#back() back}.
 * <p>
 * The layout is deterministic, which is the property the guard of its watch item names: no map is iterated in hash
 * order, every barycentre is compared as an integer ratio instead of a floating-point value, every tie is broken by
 * declaration order, and no number is formatted. The same graph therefore always gives the same form.
 * <p>
 * A graph of more than {@link #MAX_NODES} nodes is not laid out; the answer is then a {@link LayoutResult.TooLarge}
 * carrying the node count.
 *
 * @since 0.1
 */
@UtilityClass
final class PositionedLayout {

    /** The largest number of nodes the layout accepts; a larger graph answers {@code too_large}. */
    static final int MAX_NODES = 200;

    /** The number of barycentre sweeps the layout runs before it routes the edges. */
    static final int BARYCENTRE_SWEEPS = 4;

    /** The distance between two layers along the edge direction, in pixels. */
    static final int LAYER_GAP_PX = 48;

    /** The distance between two boxes of one layer, in pixels. */
    static final int NODE_GAP_PX = 32;

    /** The distance a self-loop leaves its box by, in pixels. */
    static final int SELF_LOOP_PX = 16;

    private static final int WHITE = 0;
    private static final int GREY = 1;
    private static final int BLACK = 2;

    /**
     * Lays a graph out, or refuses it when it is too large.
     *
     * @param graph the neutral graph
     * @return the positioned form, or the refusal naming the node count
     * @throws IllegalArgumentException if an edge names a node the graph does not declare
     */
    static LayoutResult layout(LayoutGraph graph) {
        Objects.requireNonNull(graph, "graph");
        var nodes = graph.nodes();
        if (nodes.size() > MAX_NODES) {
            return new LayoutResult.TooLarge(nodes.size());
        }
        var geometry = new Geometry(nodes, graph.direction());
        var edges = geometry.resolve(graph.edges());
        var back = geometry.markBackEdges(edges);
        geometry.assignLayers(edges, back);
        var layers = geometry.orderLayers(edges, back);
        geometry.placeBoxes(layers);
        return new LayoutResult.Laid(geometry.toForm(geometry.routeEdges(layers, edges, back)));
    }

    /**
     * One declared edge with the indices of its nodes.
     */
    private record RoutedEdge(LayoutGraph.Edge declared, int from, int to) {
    }

    /**
     * One node and the barycentre of its neighbours, held as the ratio {@code sum / count} so that it compares without
     * a floating-point value.
     */
    private record Key(int node, long sum, int count) {
    }

    /**
     * The mutable state of one layout: the nodes, the layer of each of them, their neighbours in both directions, and
     * the boxes and routed edges as they are produced.
     */
    private static final class Geometry {

        private final int size;
        private final boolean down;
        private final List<String> nodeIds = new ArrayList<>();
        private final List<String> kinds = new ArrayList<>();
        private final List<@Nullable String> labels = new ArrayList<>();
        private final List<List<String>> labelLines = new ArrayList<>();
        private final int[] layer;
        private final int[] x;
        private final int[] y;
        private final int[] w;
        private final int[] h;
        private final int[] layerWidth;
        private final int[] layerHeight;
        private final int[] layerStart;
        private final List<List<Integer>> outgoing = new ArrayList<>();
        private final List<List<Integer>> predecessors = new ArrayList<>();
        private final List<List<Integer>> successors = new ArrayList<>();
        private final List<Integer> layoutOrder = new ArrayList<>();

        Geometry(List<LayoutGraph.Node> nodes, LayoutDirection direction) {
            this.size = nodes.size();
            this.down = direction == LayoutDirection.DOWN;
            this.layer = new int[size];
            this.x = new int[size];
            this.y = new int[size];
            this.w = new int[size];
            this.h = new int[size];
            this.layerWidth = new int[size];
            this.layerHeight = new int[size];
            this.layerStart = new int[size];
            for (var node = 0; node < size; node++) {
                nodeIds.add(nodes.get(node).id());
                kinds.add(nodes.get(node).kind());
                labels.add(nodes.get(node).label());
                outgoing.add(new ArrayList<>());
                predecessors.add(new ArrayList<>());
                successors.add(new ArrayList<>());
            }
        }

        List<RoutedEdge> resolve(List<LayoutGraph.Edge> declared) {
            var index = new LinkedHashMap<String, Integer>();
            for (var node = 0; node < size; node++) {
                index.put(nodeIds.get(node), node);
            }
            var edges = new ArrayList<RoutedEdge>(declared.size());
            for (var edge : declared) {
                edges.add(new RoutedEdge(edge, required(index, edge.from()), required(index, edge.to())));
            }
            for (var edgeIndex = 0; edgeIndex < edges.size(); edgeIndex++) {
                outgoing.get(edges.get(edgeIndex).from).add(edgeIndex);
            }
            return edges;
        }

        private int required(LinkedHashMap<String, Integer> index, String id) {
            var node = index.get(id);
            if (node == null) {
                throw new IllegalArgumentException("the edge names the unknown node '%s'".formatted(id));
            }
            return node;
        }

        /**
         * Marks every edge the depth-first search finds into a node of the current stack as a back edge.
         */
        boolean[] markBackEdges(List<RoutedEdge> edges) {
            var back = new boolean[edges.size()];
            var colour = new int[size];
            for (var root = 0; root < size; root++) {
                if (colour[root] == WHITE) {
                    search(edges, root, colour, back);
                }
            }
            return back;
        }

        private void search(List<RoutedEdge> edges, int node, int[] colour, boolean[] back) {
            colour[node] = GREY;
            for (var edgeIndex : outgoing.get(node)) {
                var target = edges.get(edgeIndex).to;
                if (colour[target] == GREY) {
                    back[edgeIndex] = true;
                } else if (colour[target] == WHITE) {
                    search(edges, target, colour, back);
                }
            }
            colour[node] = BLACK;
        }

        /**
         * Assigns the layer of every node by longest path over the edges the search did not reverse.
         */
        void assignLayers(List<RoutedEdge> edges, boolean[] back) {
            var indegree = new int[size];
            for (var edgeIndex = 0; edgeIndex < edges.size(); edgeIndex++) {
                if (!back[edgeIndex]) {
                    indegree[edges.get(edgeIndex).to]++;
                }
            }
            var done = new boolean[size];
            for (var step = 0; step < size; step++) {
                var next = lowestPending(indegree, done);
                done[next] = true;
                for (var edgeIndex : outgoing.get(next)) {
                    if (!back[edgeIndex]) {
                        var target = edges.get(edgeIndex).to;
                        layer[target] = Math.max(layer[target], layer[next] + 1);
                        indegree[target]--;
                    }
                }
            }
        }

        /**
         * @return the lowest node not yet placed whose indegree is zero, or the lowest node not yet placed when the
         *         graph holds a cycle the search did not reverse
         */
        private int lowestPending(int[] indegree, boolean[] done) {
            var fallback = -1;
            for (var node = 0; node < size; node++) {
                if (done[node]) {
                    continue;
                }
                if (indegree[node] <= 0) {
                    return node;
                }
                if (fallback < 0) {
                    fallback = node;
                }
            }
            return fallback;
        }

        /**
         * Orders the nodes of every layer by barycentre sweeps and returns the layers in their order.
         */
        List<List<Integer>> orderLayers(List<RoutedEdge> edges, boolean[] back) {
            collectDagNeighbours(edges, back);
            var depth = 0;
            for (var node = 0; node < size; node++) {
                depth = Math.max(depth, layer[node] + 1);
            }
            var layers = new ArrayList<List<Integer>>(depth);
            for (var index = 0; index < depth; index++) {
                layers.add(new ArrayList<>());
            }
            for (var node = 0; node < size; node++) {
                layers.get(layer[node]).add(node);
            }
            for (var sweep = 0; sweep < BARYCENTRE_SWEEPS; sweep++) {
                if (sweep % 2 == 0) {
                    for (var index = 1; index < layers.size(); index++) {
                        reorder(layers, index, predecessors, index - 1);
                    }
                } else {
                    for (var index = layers.size() - 2; index >= 0; index--) {
                        reorder(layers, index, successors, index + 1);
                    }
                }
            }
            return layers;
        }

        private void collectDagNeighbours(List<RoutedEdge> edges, boolean[] back) {
            for (var edgeIndex = 0; edgeIndex < edges.size(); edgeIndex++) {
                var edge = edges.get(edgeIndex);
                if (back[edgeIndex]) {
                    successors.get(edge.to).add(edge.from);
                    predecessors.get(edge.from).add(edge.to);
                } else {
                    successors.get(edge.from).add(edge.to);
                    predecessors.get(edge.to).add(edge.from);
                }
            }
        }

        /**
         * Reorders one layer by the barycentre of each node's neighbours in the adjacent layer, comparing the
         * barycentres as integer ratios and breaking every tie by declaration order. A neighbour outside that layer —
         * the far end of an edge that crosses several layers, or a self-loop — is left out, so the sweep averages only
         * the layer the nodes are ordered against.
         */
        private void reorder(List<List<Integer>> layers, int index, List<List<Integer>> adjacency, int neighbourLayer) {
            var positions = new int[size];
            for (var nodes : layers) {
                for (var position = 0; position < nodes.size(); position++) {
                    positions[nodes.get(position)] = position;
                }
            }
            var keys = new ArrayList<Key>(layers.get(index).size());
            for (var node : layers.get(index)) {
                long sum = 0;
                var count = 0;
                for (var neighbour : adjacency.get(node)) {
                    if (layer[neighbour] != neighbourLayer) {
                        continue;
                    }
                    sum += positions[neighbour];
                    count++;
                }
                keys.add(count == 0 ? new Key(node, positions[node], 1) : new Key(node, sum, count));
            }
            keys.sort(Geometry::compare);
            var reordered = new ArrayList<Integer>(keys.size());
            keys.forEach(key -> reordered.add(key.node));
            layers.set(index, reordered);
        }

        private static int compare(Key left, Key right) {
            var byBarycentre = Long.compare(left.sum * right.count, right.sum * left.count);
            return byBarycentre == 0 ? Integer.compare(left.node, right.node) : byBarycentre;
        }

        void placeBoxes(List<List<Integer>> layers) {
            for (var node = 0; node < size; node++) {
                var label = labels.get(node);
                var lines = TextWidth.wrap(label == null ? "" : label, false);
                labelLines.add(lines);
                w[node] = TextWidth.boxWidth(lines, false);
                h[node] = TextWidth.boxHeight(lines);
            }
            var acrossExtent = 0;
            for (var index = 0; index < layers.size(); index++) {
                var nodes = layers.get(index);
                var sumAcross = 0;
                var widest = 0;
                var highest = 0;
                for (var node : nodes) {
                    sumAcross += down ? w[node] : h[node];
                    widest = Math.max(widest, w[node]);
                    highest = Math.max(highest, h[node]);
                }
                var gaps = NODE_GAP_PX * Math.max(0, nodes.size() - 1);
                layerWidth[index] = down ? sumAcross + gaps : widest;
                layerHeight[index] = down ? highest : sumAcross + gaps;
                acrossExtent = Math.max(acrossExtent, down ? layerWidth[index] : layerHeight[index]);
            }
            placeWithin(layers, acrossExtent);
        }

        private void placeWithin(List<List<Integer>> layers, int acrossExtent) {
            var cursor = 0;
            for (var index = 0; index < layers.size(); index++) {
                layerStart[index] = cursor;
                var nodes = layers.get(index);
                var along = 0;
                for (var node : nodes) {
                    layoutOrder.add(node);
                    if (down) {
                        x[node] = (acrossExtent - layerWidth[index]) / 2 + along;
                        y[node] = cursor + (layerHeight[index] - h[node]) / 2;
                        along += w[node] + NODE_GAP_PX;
                    } else {
                        y[node] = (acrossExtent - layerHeight[index]) / 2 + along;
                        x[node] = cursor + (layerWidth[index] - w[node]) / 2;
                        along += h[node] + NODE_GAP_PX;
                    }
                }
                cursor += (down ? layerHeight[index] : layerWidth[index]) + LAYER_GAP_PX;
            }
        }

        List<LayoutForm.Edge> routeEdges(List<List<Integer>> layers, List<RoutedEdge> edges, boolean[] back) {
            var routed = new ArrayList<LayoutForm.Edge>(edges.size());
            for (var edgeIndex = 0; edgeIndex < edges.size(); edgeIndex++) {
                var edge = edges.get(edgeIndex);
                routed.add(LayoutForm.Edge.builder()
                        .from(edge.declared().from())
                        .to(edge.declared().to())
                        .kind(edge.declared().kind())
                        .label(edge.declared().label() == null ? "" : edge.declared().label())
                        .back(back[edgeIndex])
                        .points(route(layers, edge))
                        .build());
            }
            return routed;
        }

        /**
         * Routes one edge as an axis-aligned polyline: a run from the source border into the empty gap beside its
         * layer, one run per crossed layer along the edge direction — vertical for a DOWN graph and horizontal for a
         * RIGHT graph — through a free corridor of that layer, and a run from the last gap into the target border on
         * the side the route comes from. No segment is diagonal, so no segment can enter a box: the gap runs lie between
         * two layers and the corridor runs lie between the boxes of one layer.
         */
        private List<LayoutForm.Point> route(List<List<Integer>> layers, RoutedEdge edge) {
            var source = layer[edge.from()];
            var target = layer[edge.to()];
            if (source == target) {
                return selfLoop(edge.from());
            }
            var forward = target > source;
            var span = Math.abs(target - source);
            var start = centreAcross(edge.from());
            var end = centreAcross(edge.to());
            var points = new ArrayList<LayoutForm.Point>();
            appendPoint(points, forward ? borderAfter(edge.from()) : borderBefore(edge.from()));
            appendPoint(points, point(start, entryBoundary(forward ? source + 1 : source - 1, forward)));
            for (var step = 1; step < span; step++) {
                var crossed = forward ? source + step : source - step;
                var desired = start + Math.floorDiv((end - start) * step, span);
                var corridor = corridor(layers, crossed, desired);
                appendPoint(points, point(corridor, entryBoundary(crossed, forward)));
                appendPoint(points, point(corridor, exitBoundary(crossed, forward)));
            }
            appendPoint(points, point(end, entryBoundary(target, forward)));
            appendPoint(points, forward ? borderBefore(edge.to()) : borderAfter(edge.to()));
            return points;
        }

        /**
         * Chooses the place across the edge direction at which a route passes one layer: the middle of the free
         * interval between that layer's boxes nearest to the place the straight line would take, so the run through the
         * layer meets no box.
         */
        private int corridor(List<List<Integer>> layers, int layerIndex, int desired) {
            var nodes = layers.get(layerIndex);
            if (nodes.isEmpty()) {
                return desired;
            }
            var candidates = new ArrayList<Integer>(nodes.size() + 1);
            var left = acrossStart(nodes.get(0)) - NODE_GAP_PX / 2;
            if (left >= 0) {
                candidates.add(left);
            }
            for (var index = 1; index < nodes.size(); index++) {
                candidates.add((acrossEnd(nodes.get(index - 1)) + acrossStart(nodes.get(index))) / 2);
            }
            candidates.add(acrossEnd(nodes.get(nodes.size() - 1)) + NODE_GAP_PX / 2);
            var nearest = desired;
            var nearestDistance = Integer.MAX_VALUE;
            for (var candidate : candidates) {
                var distance = Math.abs(candidate - desired);
                if (distance < nearestDistance) {
                    nearestDistance = distance;
                    nearest = candidate;
                }
            }
            return nearest;
        }

        private LayoutForm.Point point(int across, int along) {
            return down ? new LayoutForm.Point(across, along) : new LayoutForm.Point(along, across);
        }

        private void appendPoint(List<LayoutForm.Point> points, LayoutForm.Point point) {
            if (points.isEmpty() || !points.get(points.size() - 1).equals(point)) {
                points.add(point);
            }
        }

        private int entryBoundary(int layerIndex, boolean forward) {
            return forward
                    ? layerStart[layerIndex] - LAYER_GAP_PX / 2
                    : layerStart[layerIndex] + layerExtent(layerIndex) + LAYER_GAP_PX / 2;
        }

        private int exitBoundary(int layerIndex, boolean forward) {
            return forward
                    ? layerStart[layerIndex] + layerExtent(layerIndex) + LAYER_GAP_PX / 2
                    : layerStart[layerIndex] - LAYER_GAP_PX / 2;
        }

        private int layerExtent(int layerIndex) {
            return down ? layerHeight[layerIndex] : layerWidth[layerIndex];
        }

        private int acrossStart(int node) {
            return down ? x[node] : y[node];
        }

        private int acrossEnd(int node) {
            return acrossStart(node) + (down ? w[node] : h[node]);
        }

        private LayoutForm.Point borderAfter(int node) {
            return down
                    ? new LayoutForm.Point(centreAcross(node), y[node] + h[node])
                    : new LayoutForm.Point(x[node] + w[node], centreAcross(node));
        }

        private LayoutForm.Point borderBefore(int node) {
            return down
                    ? new LayoutForm.Point(centreAcross(node), y[node])
                    : new LayoutForm.Point(x[node], centreAcross(node));
        }

        private List<LayoutForm.Point> selfLoop(int node) {
            var across = centreAcross(node);
            var along = centreAlong(node);
            var right = x[node] + w[node];
            var bottom = y[node] + h[node];
            return down
                    ? List.of(new LayoutForm.Point(right, along),
                    new LayoutForm.Point(right + SELF_LOOP_PX, along),
                    new LayoutForm.Point(right + SELF_LOOP_PX, bottom + SELF_LOOP_PX),
                    new LayoutForm.Point(across, bottom + SELF_LOOP_PX),
                    new LayoutForm.Point(across, bottom))
                    : List.of(new LayoutForm.Point(right, across),
                    new LayoutForm.Point(right + SELF_LOOP_PX, across),
                    new LayoutForm.Point(right + SELF_LOOP_PX, bottom + SELF_LOOP_PX),
                    new LayoutForm.Point(along, bottom + SELF_LOOP_PX),
                    new LayoutForm.Point(along, bottom));
        }

        private int centreAcross(int node) {
            return down ? x[node] + w[node] / 2 : y[node] + h[node] / 2;
        }

        private int centreAlong(int node) {
            return down ? y[node] + h[node] / 2 : x[node] + w[node] / 2;
        }

        LayoutForm toForm(List<LayoutForm.Edge> edges) {
            var boxes = new ArrayList<LayoutForm.Node>(size);
            var width = 0;
            var height = 0;
            for (var node = 0; node < size; node++) {
                width = Math.max(width, x[node] + w[node]);
                height = Math.max(height, y[node] + h[node]);
            }
            for (var edge : edges) {
                for (var point : edge.points()) {
                    width = Math.max(width, point.x());
                    height = Math.max(height, point.y());
                }
            }
            for (var node : layoutOrder) {
                boxes.add(LayoutForm.Node.builder()
                        .nodeId(nodeIds.get(node))
                        .kind(kinds.get(node))
                        .labelLines(labelLines.get(node))
                        .x(x[node])
                        .y(y[node])
                        .w(w[node])
                        .h(h[node])
                        .build());
            }
            return LayoutForm.builder()
                    .width(width)
                    .height(height)
                    .direction(down ? LayoutDirection.DOWN : LayoutDirection.RIGHT)
                    .nodes(boxes)
                    .edges(edges)
                    .build();
        }
    }
}
