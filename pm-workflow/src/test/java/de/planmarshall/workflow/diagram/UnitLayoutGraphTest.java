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
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;

/**
 * Tests of {@link UnitLayoutGraph} and its facade entry {@link WorkflowDiagramGenerator#renderLayout}: the graph of the
 * fixture unit, its kinds, the pruned state, the caller's identity function, the label text of the edges, the JSON text
 * the facade writes, and the visibility of the layout types. The fixture unit and every expected list are contract
 * (see {@link UnitLayoutFixtures}), not sampled test data.
 *
 * @since 0.1
 */
@EnableGeneratorController
@DisplayName("Unit Layout Graph")
class UnitLayoutGraphTest {

    @Nested
    @DisplayName("Graph")
    class Graph {

        @Test
        @DisplayName("builds one node per state and one edge per transition")
        void buildsTheStatesAndTransitions() {
            var graph = UnitLayoutGraph.of(UnitLayoutFixtures.unit(), UnitLayoutFixtures.IDENTITY);

            assertAll("The graph of the fixture unit",
                    () -> assertEquals(UnitLayoutFixtures.STATE_IDS,
                            graph.nodes().stream().map(LayoutGraph.Node::id).toList(),
                            "the nodes are the states in declaration order"),
                    () -> assertEquals(UnitLayoutFixtures.EDGES, UnitLayoutFixtures.edgeKeys(graph),
                            "the edges are the outcome transitions in order"),
                    () -> assertEquals(LayoutDirection.DOWN, graph.direction(), "a unit grows downwards"));
        }

        @Test
        @DisplayName("gives every state its kind and the description as its label")
        void givesEveryStateItsKind() {
            var graph = UnitLayoutGraph.of(UnitLayoutFixtures.unit(), UnitLayoutFixtures.IDENTITY);

            assertAll("The kind and the label of every node",
                    () -> assertEquals(UnitLayoutFixtures.KINDS,
                            graph.nodes().stream().collect(Collectors.toMap(LayoutGraph.Node::id,
                                    LayoutGraph.Node::kind)),
                            "every node carries the kind of its state"),
                    () -> assertFalse(graph.nodes().stream().anyMatch(node -> node.label() == null),
                            "every node carries the description as its label"));
        }

        @Test
        @DisplayName("names the node of a sub-workflow call with the kind call")
        void namesTheCallNode() {
            var graph = UnitLayoutGraph.of(UnitLayoutFixtures.unit(), UnitLayoutFixtures.IDENTITY);

            var call = graph.nodes().stream().filter(node -> "build.commit".equals(node.id())).findFirst();

            assertAll("The node of the call state",
                    () -> assertTrue(call.isPresent(), "the call state has a node"),
                    () -> assertEquals("call", call.orElseThrow().kind(), "the node kind of a call is call"));
        }

        @Test
        @DisplayName("leaves a pruned state and its edges out of the graph")
        void leavesAPrunedStateOut() {
            var graph = UnitLayoutGraph.of(UnitLayoutFixtures.unit(), UnitLayoutFixtures.IDENTITY,
                    UnitLayoutFixtures.prunedStates());
            var ids = graph.nodes().stream().map(LayoutGraph.Node::id).toList();

            var expected = UnitLayoutFixtures.EDGES.stream()
                    .filter(key -> !key.contains(UnitLayoutFixtures.PRUNED))
                    .toList();

            assertAll("The graph without the pruned state",
                    () -> assertFalse(ids.contains(UnitLayoutFixtures.PRUNED), "the pruned state is absent, not hidden"),
                    () -> assertEquals(UnitLayoutFixtures.STATE_IDS.size() - 1, ids.size(),
                            "the graph holds one node per kept state"),
                    () -> assertEquals(expected, UnitLayoutFixtures.edgeKeys(graph),
                            "only the pruned state's edges are dropped"),
                    () -> assertFalse(UnitLayoutFixtures.edgeKeys(graph).stream()
                            .anyMatch(key -> key.contains(UnitLayoutFixtures.PRUNED_PREDECESSOR + "->"
                                    + UnitLayoutFixtures.PRUNED)), "no edge reaches the pruned state"),
                    () -> assertFalse(UnitLayoutFixtures.edgeKeys(graph).stream()
                            .anyMatch(key -> key.startsWith(UnitLayoutFixtures.PRUNED + "->"
                                    + UnitLayoutFixtures.PRUNED_SUCCESSOR)), "no edge leaves the pruned state"));
        }

        @Test
        @DisplayName("leaves an edge to an undeclared abort terminal out")
        void leavesAnUndeclaredAbortTerminalOut() {
            var unit = UnitLayoutFixtures.abortTerminal();

            var graph = UnitLayoutGraph.of(unit, UnitLayoutFixtures.IDENTITY);

            assertAll("The graph of a unit that ends aborted",
                    () -> assertFalse(graph.nodes().stream()
                                    .anyMatch(node -> UnitLayoutFixtures.ABORT_TERMINAL.equals(node.id())),
                            "the undeclared terminal is no node"),
                    () -> assertTrue(graph.edges().isEmpty(), "the edge to the undeclared terminal is absent"),
                    () -> assertDoesNotThrow(
                            () -> WorkflowDiagramGenerator.renderLayout(unit, UnitLayoutFixtures.IDENTITY, Set.of()),
                            "the facade lays a verifier-accepted unit out"));
        }

        @Test
        @DisplayName("builds equal graphs from equal inputs")
        void buildsEqualGraphs() {
            var first = UnitLayoutGraph.of(UnitLayoutFixtures.unit(), UnitLayoutFixtures.IDENTITY);
            var second = UnitLayoutGraph.of(UnitLayoutFixtures.unit(), UnitLayoutFixtures.IDENTITY);

            assertEquals(first, second, "two builds of one unit are equal graphs");
        }

        @Test
        @DisplayName("takes every identity from the caller's function alone")
        void takesEveryIdentityFromTheFunction() {
            var graph = UnitLayoutGraph.of(UnitLayoutFixtures.unit(), UnitLayoutFixtures.PREFIXED);

            var ids = graph.nodes().stream().map(LayoutGraph.Node::id).toList();
            var endpoints = graph.edges().stream()
                    .flatMap(edge -> List.of(edge.from(), edge.to()).stream())
                    .toList();

            assertAll("The identities of the prefixed graph",
                    () -> assertEquals(UnitLayoutFixtures.STATE_IDS.stream()
                                    .map(UnitLayoutFixtures.PREFIX::concat).toList(), ids,
                            "every node id is the function's result"),
                    () -> assertTrue(ids.stream().noneMatch(UnitLayoutFixtures.STATE_IDS::contains),
                            "no node id is a bare state identifier"),
                    () -> assertTrue(endpoints.stream().allMatch(id -> id.startsWith(UnitLayoutFixtures.PREFIX)),
                            "every edge endpoint is the function's result"));
        }

        @Test
        @DisplayName("carries the outcome as the label text of every edge")
        void carriesTheOutcomeAsTheLabelText() {
            var graph = UnitLayoutGraph.of(UnitLayoutFixtures.unit(), UnitLayoutFixtures.IDENTITY);

            assertTrue(graph.edges().stream().allMatch(edge -> edge.kind().equals(edge.label())),
                    "every edge labels itself with its outcome");
        }

        @Test
        @DisplayName("carries no label position on any edge")
        void carriesNoLabelPosition() {
            assertAll("The components of the edge records",
                    () -> assertEquals(List.of("from", "to", "kind", "label"), components(LayoutGraph.Edge.class),
                            "the neutral edge has a label text and no position"),
                    () -> assertEquals(List.of("from", "to", "kind", "label", "back", "points"),
                            components(LayoutForm.Edge.class), "the routed edge has no label position"));
        }
    }

    @Nested
    @DisplayName("Facade")
    class Facade {

        @Test
        @DisplayName("returns the JSON text the form writer gives for the same graph")
        void returnsTheFormWriterText() {
            var unit = UnitLayoutFixtures.unit();

            var facade = WorkflowDiagramGenerator.renderLayout(unit, UnitLayoutFixtures.IDENTITY, Set.of());
            var direct = DiagramFormWriter.write(
                    PositionedLayout.layout(UnitLayoutGraph.of(unit, UnitLayoutFixtures.IDENTITY)));

            var prunedFacade = WorkflowDiagramGenerator.renderLayout(unit, UnitLayoutFixtures.IDENTITY,
                    UnitLayoutFixtures.prunedStates());
            var prunedDirect = DiagramFormWriter.write(PositionedLayout.layout(
                    UnitLayoutGraph.of(unit, UnitLayoutFixtures.IDENTITY, UnitLayoutFixtures.prunedStates())));

            assertAll("The text of the facade entry",
                    () -> assertEquals(direct, facade, "the facade returns the form writer's text"),
                    () -> assertTrue(facade.startsWith("{\"width\":"), "the text is the positioned form"),
                    () -> assertEquals(prunedDirect, prunedFacade, "the pruned set reaches the adapter"),
                    () -> assertFalse(prunedFacade.contains(UnitLayoutFixtures.PRUNED), "the pruned state is absent"));
        }

        @Test
        @DisplayName("keeps every layout type as visible as it is at the head")
        void keepsLayoutTypesPackagePrivate() {
            var layoutTypes = List.of(LayoutGraph.class, LayoutResult.class, LayoutForm.class, PositionedLayout.class,
                    DiagramFormWriter.class, LayoutDirection.class, TextWidth.class, StateKind.class,
                    StateTransitions.class, UnitLayoutGraph.class);

            assertAll("The visibility of the layout types",
                    () -> assertEquals(List.of(), layoutTypes.stream()
                                    .filter(type -> Modifier.isPublic(type.getModifiers())).map(Class::getSimpleName).toList(),
                            "no layout type became public"),
                    () -> assertTrue(Modifier.isPublic(WorkflowDiagramGenerator.class.getModifiers()),
                            "the facade stays the public type"));
        }
    }

    @Nested
    @DisplayName("Order")
    class Order {

        @Test
        @DisplayName("puts the start state first, whatever its declaration position")
        void putsTheStartStateFirst() {
            var unit = UnitLayoutFixtures.startNotFirst();
            var declaration = List.copyOf(unit.states().keySet());

            var order = UnitLayoutGraph.of(unit, UnitLayoutFixtures.IDENTITY).nodes().stream()
                    .map(LayoutGraph.Node::id).toList();

            assertAll("The order of a unit whose start state is declared late",
                    () -> assertEquals(UnitLayoutFixtures.UNORDERED_IDS, declaration,
                            "the unit declares a non-start state first"),
                    () -> assertEquals(UnitLayoutFixtures.STATE_IDS, order, "the graph puts the start state first"),
                    () -> assertEquals("review.entry", order.get(0), "the start state is the first node"));
        }
    }

    private static List<String> components(Class<? extends Record> type) {
        return Arrays.stream(type.getRecordComponents()).map(RecordComponent::getName).toList();
    }
}
