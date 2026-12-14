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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;

/**
 * Tests of {@link PositionedLayout} and {@link DiagramFormWriter}: the golden files of the fixture graphs, the
 * determinism guard (twice in one JVM and once in a fresh JVM under another default locale), the tie broken by
 * declaration order, the back edge, the bound of 200 nodes, and the wrapping of a wide label.
 */
@EnableGeneratorController
@DisplayName("Positioned Layout")
class PositionedLayoutTest {

    @TempDir
    Path tempDir;

    static Stream<String> fixtures() {
        return LayoutFixtures.NAMES.stream();
    }

    static Stream<String> selfLoops() {
        return Stream.of(LayoutFixtures.SELF_LOOP, LayoutFixtures.RIGHT_SELF_LOOP);
    }

    @ParameterizedTest
    @MethodSource("fixtures")
    @DisplayName("lays every fixture out to its golden file")
    void laysEveryFixtureOut(String name) {
        LayoutFixtures.assertGolden(name, LayoutFixtures.json(LayoutFixtures.graph(name)));
    }

    @ParameterizedTest
    @MethodSource("fixtures")
    @DisplayName("lays one input out to identical bytes twice and in a fresh JVM")
    void isDeterministic(String name) throws Exception {
        var first = LayoutFixtures.json(LayoutFixtures.graph(name));

        var second = LayoutFixtures.json(LayoutFixtures.graph(name));
        var foreign = freshJvm(name);

        assertAll("The bytes of the layout",
                () -> assertEquals(first, second, "two layouts in one JVM are identical"),
                () -> assertEquals(first, foreign, "a layout under tr-TR is identical"));
    }

    @Nested
    @DisplayName("Layer order")
    class LayerOrder {

        @Test
        @DisplayName("breaks an equal barycentre by declaration order")
        void breaksEqualBarycentreByDeclarationOrder() {
            var order = nodeOrder(LayoutFixtures.TIE);

            assertTrue(order.indexOf("zeta") < order.indexOf("alpha"), "zeta is laid out before alpha");
        }

        @Test
        @DisplayName("breaks a non-alphabetical declaration order by declaration order")
        void breaksNonAlphabeticalOrderByDeclarationOrder() {
            var order = nodeOrder(LayoutFixtures.TIE);

            assertTrue(order.indexOf("y-two") < order.indexOf("b-two"), "y-two is laid out before b-two");
        }

        @Test
        @DisplayName("does not sort the nodes of a layer by their identifier")
        void doesNotSortByIdentifier() {
            var order = nodeOrder(LayoutFixtures.TIE);

            assertNotEquals(order.stream().sorted().toList(), order, "the layout order is not the sorted one");
        }

        @Test
        @DisplayName("emits the boxes in layout order, layer by layer")
        void emitsTheBoxesInLayoutOrder() {
            var order = nodeOrder(LayoutFixtures.TIE);

            assertEquals(List.of("p", "zeta", "alpha", "y-two", "b-two"), order,
                    "the boxes follow the layout order of the layers");
        }

        @Test
        @DisplayName("emits the boxes in layout order, not in declaration order")
        void emitsLayoutOrderNotDeclarationOrder() {
            var order = nodeOrder(LayoutFixtures.LAYER_ORDER);

            assertEquals(List.of("p", "mid", "deep"), order,
                    "the boxes follow the layers, not the declaration");
        }

        @Test
        @DisplayName("averages only the neighbours of the adjacent layer")
        void averagesOnlyAdjacentNeighbours() {
            var order = nodeOrder(LayoutFixtures.LONG_EDGE);

            assertEquals(List.of("a", "b", "c", "d", "e"), order,
                    "an edge across a layer does not reach the barycentre");
        }
    }

    @Nested
    @DisplayName("Back edge")
    class BackEdge {

        @Test
        @DisplayName("marks the edge the depth-first search reverses and draws it in its own direction")
        void marksTheReversedEdge() {
            var form = form(LayoutFixtures.graph(LayoutFixtures.BACK_EDGE));

            var back = form.edges().stream().filter(LayoutForm.Edge::back).toList();

            assertEquals(1, back.size(), "exactly one edge closes the cycle");
            var edge = back.get(0);
            var boxes = boxes(form);
            assertAll("The reversed edge",
                    () -> assertEquals("gamma", edge.from(), "the back edge leaves gamma"),
                    () -> assertEquals("beta", edge.to(), "the back edge returns to beta"),
                    () -> assertEquals("again", edge.kind(), "the back edge keeps its own kind"),
                    () -> assertTrue(boxes.get("gamma").y() > boxes.get("beta").y(), "gamma is layered below beta"),
                    () -> assertEquals(boxes.get("gamma").y(), edge.points().get(0).y(),
                            "the polyline starts at the top border of gamma"),
                    () -> assertEquals(boxes.get("beta").y() + boxes.get("beta").h(),
                            edge.points().get(edge.points().size() - 1).y(),
                            "the polyline ends at the bottom border of beta"));
        }
    }

    @Nested
    @DisplayName("Routing")
    class Routing {

        @ParameterizedTest
        @MethodSource("de.planmarshall.workflow.diagram.PositionedLayoutTest#fixtures")
        @DisplayName("routes every edge clear of every box it passes")
        void routesEveryEdgeClearOfTheBoxes(String name) {
            var form = form(LayoutFixtures.graph(name));

            assertEquals(List.of(), crossings(form), "no segment of %s crosses a box".formatted(name));
        }

        @ParameterizedTest
        @MethodSource("de.planmarshall.workflow.diagram.PositionedLayoutTest#fixtures")
        @DisplayName("routes every segment along one axis")
        void routesEverySegmentAlongOneAxis(String name) {
            var form = form(LayoutFixtures.graph(name));

            var diagonals = new ArrayList<String>();
            for (var edge : form.edges()) {
                for (var index = 1; index < edge.points().size(); index++) {
                    var from = edge.points().get(index - 1);
                    var to = edge.points().get(index);
                    if (from.x() != to.x() && from.y() != to.y()) {
                        diagonals.add("%s->%s (%d,%d)-(%d,%d)".formatted(edge.from(), edge.to(), from.x(), from.y(),
                                to.x(), to.y()));
                    }
                }
            }

            assertEquals(List.of(), diagonals, "no segment of %s is diagonal".formatted(name));
        }

        @Test
        @DisplayName("draws the back edge of a right-going chain against its direction")
        void drawsTheBackEdgeAgainstItsDirection() {
            var form = form(LayoutFixtures.graph(LayoutFixtures.RIGHT_BACK_EDGE));

            var back = form.edges().stream().filter(LayoutForm.Edge::back).toList();
            var forward = form.edges().stream().filter(edge -> !edge.back()).toList();

            assertAll("The edges of the right-going chain",
                    () -> assertEquals(1, back.size(), "exactly one edge closes the cycle"),
                    () -> assertEquals("r-four", back.get(0).from(), "the back edge leaves the last module"),
                    () -> assertEquals("r-two", back.get(0).to(), "the back edge returns to the second"),
                    () -> assertTrue(lastX(back.get(0)) < firstX(back.get(0)), "the back edge runs leftwards"),
                    () -> assertTrue(forward.stream().allMatch(edge -> lastX(edge) > firstX(edge)),
                            "every forward edge runs rightwards"));
        }

        @ParameterizedTest
        @MethodSource("de.planmarshall.workflow.diagram.PositionedLayoutTest#selfLoops")
        @DisplayName("draws a self-loop beside its box and marks it as a cycle")
        void drawsASelfLoopBesideItsBox(String name) {
            var form = form(LayoutFixtures.graph(name));

            var loop = form.edges().get(0);
            var box = form.nodes().stream().filter(node -> node.nodeId().equals(loop.from())).findFirst().orElseThrow();

            assertAll("The self-loop of the first node",
                    () -> assertEquals(loop.from(), loop.to(), "the self-loop returns to its own node"),
                    () -> assertTrue(loop.back(), "the self-loop is marked as a cycle"),
                    () -> assertTrue(loop.points().size() > 2, "the self-loop is a polyline, not a line"),
                    () -> assertTrue(loop.points().stream().anyMatch(point -> point.x() > box.x() + box.w()
                            || point.y() > box.y() + box.h()), "the self-loop leaves its box"));
        }
    }

    @Nested
    @DisplayName("Bound")
    class Bound {

        @Test
        @DisplayName("lays out 200 nodes and refuses 201 with the node count")
        void appliesTheBound() {
            assertInstanceOf(LayoutResult.Laid.class, PositionedLayout.layout(LayoutFixtures.chain(200)),
                    "a graph of 200 nodes is laid out");

            var refused = PositionedLayout.layout(LayoutFixtures.chain(201));

            assertAll("The refusal of a graph above the bound",
                    () -> assertEquals(new LayoutResult.TooLarge(201), refused, "the refusal carries the node count"),
                    // The document is the wire format the client reads: it is the contract, not test data.
                    () -> assertEquals("{\"status\":\"too_large\",\"node_count\":201}",
                            DiagramFormWriter.write(refused), "the answer is the too_large document"));
        }
    }

    @Nested
    @DisplayName("Text")
    class Text {

        @Test
        @DisplayName("wraps a long label and cuts a too-long word with an ellipsis")
        void wrapsAndCuts() {
            var boxes = boxes(form(LayoutFixtures.graph(LayoutFixtures.WIDE_LABEL)));

            assertAll("The boxes of the wide labels",
                    () -> assertTrue(boxes.get("long").labelLines().size() > 1,
                            "the long label wraps to several lines"),
                    () -> assertEquals(1, boxes.get("word").labelLines().size(),
                            "the single word stays on one line"),
                    () -> assertTrue(boxes.get("word").labelLines().get(0).endsWith("\u2026"),
                            "the cut word ends with an ellipsis"),
                    () -> assertTrue(boxes.get("word").w() <= TextWidth.MAX_BOX_WIDTH_PX,
                            "the cut box fits the maximum width"),
                    () -> assertTrue(boxes.get("long").w() <= TextWidth.MAX_BOX_WIDTH_PX,
                            "the wrapped box fits the maximum width"));
        }

        @Test
        @DisplayName("keeps every generated label inside the maximum box width")
        void keepsEveryLabelInsideTheMaximum() {
            var label = Generators.nonBlankStrings().next();
            var graph = new LayoutGraph(
                    List.of(new LayoutGraph.Node("a", "auto", label),
                            new LayoutGraph.Node("b", "auto", null)),
                    List.of(new LayoutGraph.Edge("a", "b", "done", null)),
                    LayoutDirection.DOWN);

            var first = form(graph).nodes().get(0);

            assertAll("The box of a generated label",
                    () -> assertTrue(first.w() <= TextWidth.MAX_BOX_WIDTH_PX, "the box fits the maximum width"),
                    () -> assertFalse(first.labelLines().isEmpty(), "the label keeps at least one line"));
        }
    }

    @Nested
    @DisplayName("Refusals")
    class Refusals {

        @Test
        @DisplayName("lays an empty graph out to an empty form")
        void laysEmptyGraphOut() {
            var form = form(new LayoutGraph(List.of(), List.of(), LayoutDirection.DOWN));

            assertAll("The empty form",
                    () -> assertEquals(0, form.width(), "the empty form has no width"),
                    () -> assertEquals(0, form.height(), "the empty form has no height"),
                    () -> assertTrue(form.nodes().isEmpty(), "the empty form has no box"),
                    () -> assertTrue(form.edges().isEmpty(), "the empty form has no edge"));
        }

        @Test
        @DisplayName("refuses an edge that names a node the graph does not declare")
        void refusesAnUnknownNode() {
            var graph = new LayoutGraph(
                    List.of(new LayoutGraph.Node("a", "auto", "a")),
                    List.of(new LayoutGraph.Edge("a", "b", "done", null)),
                    LayoutDirection.DOWN);

            var exception = assertThrows(IllegalArgumentException.class, () -> PositionedLayout.layout(graph),
                    "an edge to an undeclared node is refused");

            assertTrue(exception.getMessage().contains("'b'"), "the refusal names the undeclared node");
        }

        @Test
        @DisplayName("refuses two nodes of one identifier")
        void refusesADuplicateIdentifier() {
            var nodes = List.of(new LayoutGraph.Node("a", "auto", "a"), new LayoutGraph.Node("a", "job", "b"));

            var exception = assertThrows(IllegalArgumentException.class,
                    () -> new LayoutGraph(nodes, List.of(), LayoutDirection.DOWN),
                    "a duplicate node identifier is refused");

            assertTrue(exception.getMessage().contains("'a'"), "the refusal names the duplicated identifier");
        }
    }

    private static LayoutForm form(LayoutGraph graph) {
        return assertInstanceOf(LayoutResult.Laid.class, PositionedLayout.layout(graph), "the graph is laid out")
                .form();
    }

    private static List<String> nodeOrder(String name) {
        return form(LayoutFixtures.graph(name)).nodes().stream().map(LayoutForm.Node::nodeId).toList();
    }

    private static Map<String, LayoutForm.Node> boxes(LayoutForm form) {
        var byId = new LinkedHashMap<String, LayoutForm.Node>();
        form.nodes().forEach(node -> byId.put(node.nodeId(), node));
        return byId;
    }

    private static int firstX(LayoutForm.Edge edge) {
        return edge.points().get(0).x();
    }

    private static int lastX(LayoutForm.Edge edge) {
        return edge.points().get(edge.points().size() - 1).x();
    }

    /**
     * Reports every segment of every routed edge that runs through the interior of a box.
     *
     * @param form the positioned form
     * @return one text per crossing, naming the edge and the box
     */
    private static List<String> crossings(LayoutForm form) {
        var crossings = new ArrayList<String>();
        for (var edge : form.edges()) {
            for (var index = 1; index < edge.points().size(); index++) {
                for (var box : form.nodes()) {
                    if (crossesInterior(edge.points().get(index - 1), edge.points().get(index), box)) {
                        crossings.add("%s->%s crosses %s".formatted(edge.from(), edge.to(), box.nodeId()));
                    }
                }
            }
        }
        return crossings;
    }

    /**
     * Tells whether a segment runs through the interior of a box, by clipping it against the box with a small margin,
     * so that a segment that only touches a border — the border its own end starts on — is no crossing.
     */
    private static boolean crossesInterior(LayoutForm.Point from, LayoutForm.Point to, LayoutForm.Node box) {
        var margin = 0.5;
        var startX = from.x();
        var startY = from.y();
        var deltaX = (double) to.x() - startX;
        var deltaY = (double) to.y() - startY;
        if (deltaX == 0.0 && deltaY == 0.0) {
            return false;
        }
        var bounds = new double[][]{
                {-deltaX, startX - (box.x() + margin)}, {deltaX, box.x() + box.w() - margin - startX},
                {-deltaY, startY - (box.y() + margin)}, {deltaY, box.y() + box.h() - margin - startY}};
        var lower = 0.0;
        var upper = 1.0;
        for (var bound : bounds) {
            if (bound[0] == 0.0) {
                if (bound[1] < 0.0) {
                    return false;
                }
            } else {
                var crossing = bound[1] / bound[0];
                if (bound[0] < 0.0) {
                    lower = Math.max(lower, crossing);
                } else {
                    upper = Math.min(upper, crossing);
                }
                if (lower > upper) {
                    return false;
                }
            }
        }
        return upper - lower > 0.0;
    }

    private String freshJvm(String name) throws IOException, InterruptedException {
        var output = tempDir.resolve("%s.json".formatted(name));
        var java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        var process = new ProcessBuilder(java,
                "-Duser.language=tr", "-Duser.country=TR", "-Dfile.encoding=UTF-8",
                "-cp", System.getProperty("java.class.path"),
                LocaleFork.class.getName(), name, output.toString())
                .redirectErrorStream(true)
                .start();

        var exited = process.waitFor();
        var document = Files.exists(output) ? Files.readString(output, StandardCharsets.UTF_8) : "";

        assertEquals(0, exited, "the fresh JVM lays the fixture out");
        return document;
    }
}
