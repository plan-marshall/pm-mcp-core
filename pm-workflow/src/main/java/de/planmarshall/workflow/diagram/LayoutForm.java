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

import java.util.List;


import lombok.Builder;

/**
 * The positioned form of a graph, the data a client draws (Workflow DSL Specification, Positioned Layout): the extent
 * of the whole diagram, the direction it grows in, and its boxes and routed edges.
 * <p>
 * Every coordinate and every size is an integer number of pixels at the font size of
 * {@link TextWidth#FONT_SIZE_PX}, which the client scales. The nodes are in layout order, layer by layer; the edges are
 * in the order they were routed.
 *
 * @param width     the horizontal extent of the diagram, in pixels
 * @param height    the vertical extent of the diagram, in pixels
 * @param direction the direction the graph grows in
 * @param nodes     the boxes, in layout order
 * @param edges     the routed edges, in routing order
 * @since 0.1
 */
@Builder
record LayoutForm(int width, int height, LayoutDirection direction, List<Node> nodes, List<Edge> edges) {

    /** Copies the lists so that no later change of them reaches the form. */
    LayoutForm {
        nodes = List.copyOf(nodes);
        edges = List.copyOf(edges);
    }

    /**
     * One positioned box: the node's data and the rectangle the client draws it in.
     *
     * @param nodeId     the identifier of the node the box shows
     * @param kind       the kind of the node, as the neutral graph names it
     * @param labelLines the lines of the label, already wrapped to the maximum box width; one empty line for a node
     *                   without a label
     * @param x          the left border of the box, in pixels
     * @param y          the top border of the box, in pixels
     * @param w          the width of the box, in pixels
     * @param h          the height of the box, in pixels
     */
    @Builder
    record Node(String nodeId, String kind, List<String> labelLines, int x, int y, int w, int h) {

        /** Copies the label lines so that no later change of them reaches the box. */
        Node {
            labelLines = List.copyOf(labelLines);
        }
    }

    /**
     * One routed edge: its data and the polyline the client draws.
     *
     * @param from   the identifier of the source node, as the neutral graph declares the edge
     * @param to     the identifier of the target node, as the neutral graph declares the edge
     * @param kind   the kind of the edge, as the neutral graph names it
     * @param label  the text of the edge; the empty string for an edge without a label
     * @param back   whether the edge closes a cycle: it is the edge the depth-first search found into a node of its own
     *               stack, so the layering leaves it out and the edge is drawn against the direction of its layers
     *               and marked; a self-loop closes a cycle over its own node and is drawn as a loop beside its box
     * @param points the corners of the axis-aligned polyline, from the source border to the target border: two points
     *               for the run out of the source layer, two for the run into the target layer and two per crossed
     *               layer's free corridor, adjacent equal points dropped and a point that lies on the line of its
     *               neighbours kept; a self-loop's corners replace this shape
     */
    @Builder
    record Edge(String from, String to, String kind, String label, boolean back, List<Point> points) {

        /** Copies the points so that no later change of them reaches the routed edge. */
        Edge {
            points = List.copyOf(points);
        }
    }

    /**
     * One corner of a routed polyline.
     *
     * @param x the horizontal coordinate, in pixels
     * @param y the vertical coordinate, in pixels
     */
    record Point(int x, int y) {
    }
}
