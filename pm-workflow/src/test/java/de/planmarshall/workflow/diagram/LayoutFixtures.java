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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * The fixture graphs of the positioned-layout tests and the golden files they are laid out to.
 * <p>
 * Every graph is written for these tests, never copied from a unit or a change map of the product; the identifiers,
 * the kinds and the labels below are therefore contract, not arbitrary test data. The {@code unit} graph is derived
 * from the fixture unit {@code diagram/diagram-fixture.pmwf} the generator tests already use, by reading its states in
 * declaration order and its transitions, which is what an adapter of a caller does.
 * <p>
 * A golden file is refreshed by running the tests with the system property
 * {@code planmarshall.diagram.layout.regenerate=true} and committing the rewritten files, the way the log-message
 * listings are refreshed; a golden file is reviewed by hand before it is committed and never edited to make a test
 * pass.
 */
final class LayoutFixtures {

    /** The graph of the fixture unit, its states in declaration order and its transitions as edges. */
    static final String UNIT = "unit";

    /** A graph whose cycle closes a back edge. */
    static final String BACK_EDGE = "back-edge";

    /** A graph with two nodes of equal barycentre, declared in an order other than the alphabetical one. */
    static final String TIE = "tie";

    /** A graph the layout grows to the right, like a change map. */
    static final String RIGHT = "right";

    /** A graph with a label that wraps and a single word that is cut with an ellipsis. */
    static final String WIDE_LABEL = "wide-label";

    /** A graph declared in an order other than the order of its layers. */
    static final String LAYER_ORDER = "layer-order";

    /** A graph whose edge across a layer must not reach the barycentre of the layer it crosses. */
    static final String LONG_EDGE = "long-edge";

    /** A graph with an edge from a node to itself, which must be drawn as a loop beside its box. */
    static final String SELF_LOOP = "self-loop";

    /** A right-going graph whose cycle closes a back edge against the direction of its chain. */
    static final String RIGHT_BACK_EDGE = "right-back-edge";

    /** A graph whose layer holds boxes of two heights: the shorter box sits below the band top and its route clears it. */
    static final String MIXED_HEIGHT = "mixed-height";

    /** A right-going graph with an edge from a node to itself. */
    static final String RIGHT_SELF_LOOP = "right-self-loop";

    /** The one registry of the fixtures: their names and the graph each of them builds. */
    private static final List<Fixture> FIXTURES = List.of(
            new Fixture(UNIT, LayoutFixtures::unit),
            new Fixture(BACK_EDGE, LayoutFixtures::backEdge),
            new Fixture(TIE, LayoutFixtures::tie),
            new Fixture(RIGHT, LayoutFixtures::right),
            new Fixture(WIDE_LABEL, LayoutFixtures::wideLabel),
            new Fixture(LAYER_ORDER, LayoutFixtures::layerOrder),
            new Fixture(LONG_EDGE, LayoutFixtures::longEdge),
            new Fixture(SELF_LOOP, LayoutFixtures::selfLoop),
            new Fixture(RIGHT_BACK_EDGE, LayoutFixtures::rightBackEdge),
            new Fixture(MIXED_HEIGHT, LayoutFixtures::mixedHeight),
            new Fixture(RIGHT_SELF_LOOP, LayoutFixtures::rightSelfLoop));

    /** The fixtures every golden file and the determinism guard cover, derived from {@link #FIXTURES}. */
    static final List<String> NAMES = FIXTURES.stream().map(Fixture::name).toList();

    /** The system property that rewrites the golden files instead of comparing them. */
    static final String REGENERATE = "planmarshall.diagram.layout.regenerate";

    private LayoutFixtures() {
    }

    /**
     * @param name one of the fixture names, for example {@link #TIE}
     * @return that fixture graph
     * @throws IllegalArgumentException if no fixture carries the name
     */
    static LayoutGraph graph(String name) {
        return FIXTURES.stream()
                .filter(fixture -> fixture.name().equals(name))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("unknown layout fixture '%s'".formatted(name)))
                .graph()
                .get();
    }

    /**
     * @param name one of the fixture names
     * @return the classpath resource of its golden file
     */
    static String golden(String name) {
        return "diagram/layout-%s.json".formatted(name);
    }

    /**
     * Lays a graph out and returns the JSON document of the answer.
     *
     * @param graph the graph to lay out
     * @return the document the client reads
     */
    static String json(LayoutGraph graph) {
        return DiagramFormWriter.write(PositionedLayout.layout(graph));
    }

    /**
     * Compares a laid-out graph with its golden file, or rewrites the golden file when the regeneration property is
     * set.
     *
     * @param name   one of the fixture names
     * @param actual the document the layout produced
     */
    static void assertGolden(String name, String actual) {
        if (Boolean.getBoolean(REGENERATE)) {
            var source = Path.of("src", "test", "resources", "diagram", "layout-%s.json".formatted(name));
            try {
                Files.writeString(source, actual, StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException("the golden file '%s' could not be written".formatted(source), e);
            }
            return;
        }
        assertEquals(read(golden(name)), actual, "the layout matches the golden file");
    }

    /**
     * One fixture of the registry: its name and the graph it builds.
     *
     * @param name  the name the tests select it by
     * @param graph the supplier of its graph
     */
    private record Fixture(String name, Supplier<LayoutGraph> graph) {
    }

    /**
     * @param resource a classpath resource
     * @return its text, read as UTF-8
     */
    static String read(String resource) {
        try (var in = LayoutFixtures.class.getClassLoader().getResourceAsStream(resource)) {
            Objects.requireNonNull(in, () -> "missing fixture " + resource);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Builds a linear graph of {@code count} nodes, each the target of the one before it.
     *
     * @param count the number of nodes
     * @return the graph, grown downwards
     */
    static LayoutGraph chain(int count) {
        var nodes = new ArrayList<LayoutGraph.Node>(count);
        var edges = new ArrayList<LayoutGraph.Edge>(Math.max(0, count - 1));
        for (var index = 0; index < count; index++) {
            nodes.add(new LayoutGraph.Node("n%d".formatted(index), "auto", "node %d".formatted(index)));
            if (index > 0) {
                edges.add(new LayoutGraph.Edge("n%d".formatted(index - 1), "n%d".formatted(index), "done", null));
            }
        }
        return new LayoutGraph(nodes, edges, LayoutDirection.DOWN);
    }

    private static LayoutGraph unit() {
        return UnitLayoutGraph.of(DiagramFixtures.fixture(), id -> id);
    }

    private static LayoutGraph backEdge() {
        return new LayoutGraph(
                List.of(new LayoutGraph.Node("start", "entry", "begin the unit"),
                        new LayoutGraph.Node("beta", "auto", "the first step"),
                        new LayoutGraph.Node("alpha", "job", "the second step"),
                        new LayoutGraph.Node("gamma", "auto", "the third step"),
                        new LayoutGraph.Node("omega", "terminal", "the unit ends")),
                List.of(new LayoutGraph.Edge("start", "beta", "next", null),
                        new LayoutGraph.Edge("beta", "alpha", "done", null),
                        new LayoutGraph.Edge("alpha", "gamma", "succeeded", null),
                        new LayoutGraph.Edge("gamma", "beta", "again", null),
                        new LayoutGraph.Edge("gamma", "omega", "done", null)),
                LayoutDirection.DOWN);
    }

    private static LayoutGraph tie() {
        return new LayoutGraph(
                List.of(new LayoutGraph.Node("p", "entry", "the parent"),
                        new LayoutGraph.Node("zeta", "auto", "two children"),
                        new LayoutGraph.Node("alpha", "auto", "of equal barycentre"),
                        new LayoutGraph.Node("y-two", "job", "declared before b-two"),
                        new LayoutGraph.Node("b-two", "job", "declared after y-two")),
                List.of(new LayoutGraph.Edge("p", "zeta", "next", null),
                        new LayoutGraph.Edge("p", "alpha", "next", null),
                        new LayoutGraph.Edge("zeta", "y-two", "done", null),
                        new LayoutGraph.Edge("alpha", "b-two", "done", null)),
                LayoutDirection.DOWN);
    }

    private static LayoutGraph right() {
        return new LayoutGraph(
                List.of(new LayoutGraph.Node("mod-a", "module", "pm-core"),
                        new LayoutGraph.Node("mod-b", "module", "pm-workflow"),
                        new LayoutGraph.Node("mod-c", "module", "pm-runtime"),
                        new LayoutGraph.Node("mod-d", "module", "pm-provider-git")),
                List.of(new LayoutGraph.Edge("mod-a", "mod-b", "kept", null),
                        new LayoutGraph.Edge("mod-a", "mod-c", "kept", null),
                        new LayoutGraph.Edge("mod-b", "mod-d", "added", "org.example:lib:2.0"),
                        new LayoutGraph.Edge("mod-c", "mod-d", "removed", null)),
                LayoutDirection.RIGHT);
    }

    private static LayoutGraph wideLabel() {
        return new LayoutGraph(
                List.of(new LayoutGraph.Node("narrow", "auto", "i"),
                        new LayoutGraph.Node("wide", "auto", "WMM"),
                        new LayoutGraph.Node("long", "job",
                                "the quick brown fox jumps over the lazy dog and keeps on running"),
                        new LayoutGraph.Node("word", "terminal",
                                "SupercalifragilisticexpialidociousAndEvenLongerStillToOverflowTheBox")),
                List.of(new LayoutGraph.Edge("narrow", "long", "done", null),
                        new LayoutGraph.Edge("wide", "word", "done", null)),
                LayoutDirection.DOWN);
    }

    private static LayoutGraph layerOrder() {
        return new LayoutGraph(
                List.of(new LayoutGraph.Node("p", "entry", "the parent"),
                        new LayoutGraph.Node("deep", "terminal", "declared second, layered third"),
                        new LayoutGraph.Node("mid", "auto", "declared third, layered second")),
                List.of(new LayoutGraph.Edge("p", "mid", "next", null),
                        new LayoutGraph.Edge("mid", "deep", "done", null)),
                LayoutDirection.DOWN);
    }

    private static LayoutGraph longEdge() {
        return new LayoutGraph(
                List.of(new LayoutGraph.Node("a", "entry", "the root"),
                        new LayoutGraph.Node("b", "auto", "first of the middle layer"),
                        new LayoutGraph.Node("c", "auto", "second of the middle layer"),
                        new LayoutGraph.Node("d", "job", "reached only from c"),
                        new LayoutGraph.Node("e", "terminal", "reached from a and from c")),
                List.of(new LayoutGraph.Edge("a", "b", "next", null),
                        new LayoutGraph.Edge("a", "c", "next", null),
                        new LayoutGraph.Edge("a", "e", "skipped", null),
                        new LayoutGraph.Edge("c", "d", "done", null),
                        new LayoutGraph.Edge("c", "e", "done", null)),
                LayoutDirection.DOWN);
    }

    private static LayoutGraph selfLoop() {
        return new LayoutGraph(
                List.of(new LayoutGraph.Node("loop", "job", "the step that repeats"),
                        new LayoutGraph.Node("after", "terminal", "the unit ends")),
                List.of(new LayoutGraph.Edge("loop", "loop", "retry", null),
                        new LayoutGraph.Edge("loop", "after", "done", null)),
                LayoutDirection.DOWN);
    }

    private static LayoutGraph rightBackEdge() {
        return new LayoutGraph(
                List.of(new LayoutGraph.Node("r-one", "module", "pm-core"),
                        new LayoutGraph.Node("r-two", "module", "pm-workflow"),
                        new LayoutGraph.Node("r-three", "module", "pm-runtime"),
                        new LayoutGraph.Node("r-four", "module", "pm-provider-git")),
                List.of(new LayoutGraph.Edge("r-one", "r-two", "kept", null),
                        new LayoutGraph.Edge("r-two", "r-three", "kept", null),
                        new LayoutGraph.Edge("r-three", "r-four", "kept", null),
                        new LayoutGraph.Edge("r-four", "r-two", "again", null)),
                LayoutDirection.RIGHT);
    }

    private static LayoutGraph mixedHeight() {
        return new LayoutGraph(
                List.of(new LayoutGraph.Node("start", "entry", "the source"),
                        new LayoutGraph.Node("tall", "job",
                                "the quick brown fox jumps over the lazy dog and keeps on running"),
                        new LayoutGraph.Node("short", "terminal", "pm-runtime")),
                List.of(new LayoutGraph.Edge("start", "tall", "done", null),
                        new LayoutGraph.Edge("start", "short", "done", null)),
                LayoutDirection.DOWN);
    }

    private static LayoutGraph rightSelfLoop() {
        return new LayoutGraph(
                List.of(new LayoutGraph.Node("r-loop", "module", "pm-core"),
                        new LayoutGraph.Node("r-after", "module", "pm-workflow")),
                List.of(new LayoutGraph.Edge("r-loop", "r-loop", "repeated", null),
                        new LayoutGraph.Edge("r-loop", "r-after", "kept", null)),
                LayoutDirection.RIGHT);
    }
}
