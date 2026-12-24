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

import static de.planmarshall.workflow.finalize.ChangeMapFixtures.module;
import static de.planmarshall.workflow.finalize.ChangeMapFixtures.npm;
import static de.planmarshall.workflow.finalize.ChangeMapFixtures.tree;
import static de.planmarshall.workflow.finalize.ChangeMapFixtures.treeNotReading;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.discovery.DiscoveryDiagnostic;
import de.planmarshall.core.discovery.ModuleCrawl.TwoTrees;
import de.planmarshall.core.discovery.ModuleEdge;
import de.planmarshall.core.domain.DiscoveredModuleFacts;
import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.QuestionRecord.Reversibility;
import de.planmarshall.workflow.finalize.ChangeMap.Reach;
import de.planmarshall.workflow.finalize.ChangeMap.State;
import de.planmarshall.workflow.finalize.ChangeMapDelta.Coordinate;
import de.planmarshall.workflow.finalize.ChangeMapDelta.ThirdParty;

/**
 * The change map is rendered as fixed-width text that shows the shape of a change in one screen: boxes, the added
 * and the removed edges, the replaced dependencies, the reach and the hard-to-undo decisions (PM-WF-30). A rendering
 * that changed between two runs over the same map, or one that told the reader a change is safe to undo, would
 * mislead the review. The golden file {@code finalize/change-map-diagram.golden.txt} is the contract of the
 * diagram, written by hand from the fixture map of this test; the markers and headings asserted are the format.
 */
@EnableGeneratorController
@DisplayName("Rendering of the change map")
class ChangeMapRendererTest {

    private static final String GOLDEN = "finalize/change-map-diagram.golden.txt";
    private static final ThirdParty NO_THIRD_PARTY = new ThirdParty(List.of(), List.of(), null, null);

    private static String golden() throws IOException {
        try (var in = ChangeMapRendererTest.class.getClassLoader().getResourceAsStream(GOLDEN)) {
            return new String(Objects.requireNonNull(in, GOLDEN).readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static ChangeMap fixtureMap() {
        var base = tree(List.of(npm("app"), module("core", "core", "maven"), npm("legacy"), npm("lib"), npm("web"),
                        npm("other")),
                List.of(new ModuleEdge("app", "lib"), new ModuleEdge("app", "legacy"), new ModuleEdge("lib", "core"),
                        new ModuleEdge("web", "lib")),
                Set.of("core"), List.of(), null);
        var head = tree(List.of(npm("app"), module("core", "core", "maven"), npm("fresh"), npm("lib"), npm("web"),
                        npm("other")),
                List.of(new ModuleEdge("app", "lib"), new ModuleEdge("app", "fresh"), new ModuleEdge("lib", "core"),
                        new ModuleEdge("web", "lib")),
                Set.of("core"), List.of(), null);
        var thirdParty = new ThirdParty(
                List.of(new Coordinate("app", "org.new", "extra", "3.1", ""),
                        new Coordinate("lib", "org.a", "x", "2.0", "test")),
                List.of(new Coordinate("app", "org.old", "gone", "1.0", "compile"),
                        new Coordinate("lib", "org.a", "x", "1.0", "test")),
                null, null);
        var reach = Reach.builder().touchedTotal(2).touched(List.of("app", "lib")).dependentsTotal(1)
                .dependents(List.of("web")).build();
        var hardToUndo = List.of(
                new HardToUndo.Entry(Reversibility.IRREVERSIBLE, "Drop the legacy module", "drop",
                        DeciderKind.OPERATOR, "pm://plan/fixture-plan/questions#Q-002"),
                new HardToUndo.Entry(Reversibility.COSTLY, "Replace the JSON library", "replace",
                        DeciderKind.QUORUM, "pm://plan/fixture-plan/questions#Q-001"));
        return new ChangeMap(State.COMPLETE, ChangeMapDelta.of(new TwoTrees(base, head), thirdParty), reach,
                hardToUndo, null, null);
    }

    private static ChangeMap withoutDecisions(ChangeMap map) {
        return new ChangeMap(map.state(), map.delta(), map.reach(), List.of(), map.cause(), null);
    }

    @Test
    @DisplayName("renders the fixture map as the golden diagram, the same bytes on every run")
    void rendersTheGoldenDiagram() {
        var map = fixtureMap();

        var first = ChangeMapRenderer.render(map);
        var second = ChangeMapRenderer.render(fixtureMap());

        assertAll(
                () -> assertEquals(golden(), first, "The rendering should equal the golden file"),
                () -> assertEquals(first, second, "Two renderings should be byte-equal"),
                () -> assertFalse(first.contains("\r"), "The lines should end with a line feed"));
    }

    @Test
    @DisplayName("draws an added edge as +-->, a removed edge as --x and the removed dependency under its module")
    void drawsTheMarkers() {
        var lines = ChangeMapRenderer.render(fixtureMap()).lines().toList();
        var app = lines.indexOf("| app |");
        var nextBox = lines.indexOf("| core [edges_partial] |");

        assertAll(
                () -> assertTrue(lines.subList(app, nextBox).contains("    +--> fresh"),
                        "The added edge should be drawn as +-->"),
                () -> assertTrue(lines.subList(app, nextBox).contains("    --x  legacy"),
                        "The removed edge should be drawn as --x"),
                () -> assertTrue(lines.subList(app, nextBox).contains("    removed: org.old:gone:1.0 (compile)"),
                        "The removed dependency is under its module"),
                () -> assertFalse(lines.contains("| other |"), "An unrelated module has no box"));
    }

    @Test
    @DisplayName("renders no hard-to-undo section and no empty heading for a plan without such a decision")
    void rendersNoEmptySection() {
        var rendering = ChangeMapRenderer.render(withoutDecisions(fixtureMap()));

        assertAll(
                () -> assertFalse(rendering.contains("Hard to undo"), "The section should be absent"),
                () -> assertTrue(rendering.endsWith("directly: 1 (web)\n"),
                        "The reach should be the last line"));
    }

    @Test
    @DisplayName("never states that a change is safe to undo or reversible")
    void neverStatesAChangeIsSafe() {
        var renderings = List.of(ChangeMapRenderer.render(fixtureMap()),
                ChangeMapRenderer.render(withoutDecisions(fixtureMap())), ChangeMapRenderer.render(large()),
                ChangeMapRenderer.render(indeterminate("the footprint is pending")));

        for (var rendering : renderings) {
            var lower = rendering.toLowerCase(Locale.ROOT);
            assertAll(
                    () -> assertFalse(lower.contains("safe"), "No rendering names a change safe"),
                    () -> assertFalse(lower.replace("irreversible", "").contains("reversible"),
                            "No rendering names a change reversible"),
                    () -> assertFalse(lower.contains("can be undone"), "No rendering promises an undo"));
        }
    }

    private static ChangeMap large() {
        var modules = new ArrayList<DiscoveredModuleFacts>();
        var touched = new ArrayList<String>();
        for (var index = 10; index < 31; index++) {
            modules.add(npm("m" + index));
            touched.add("m" + index);
        }
        var base = tree(modules.subList(0, 20), List.of(new ModuleEdge("m10", "m11")));
        var head = tree(modules, List.of(new ModuleEdge("m10", "m30")), Set.of("m12"), List.of(), null);
        var thirdParty = new ThirdParty(List.of(new Coordinate("m10", "org.n", "one", "1", "compile"),
                        new Coordinate("m10", "org.n", "two", "1", "compile")),
                List.of(new Coordinate("m10", "org.o", "one", "1", "compile"),
                        new Coordinate("m10", "org.o", "two", "1", "compile"),
                        new Coordinate("m11", "org.a", "x", "1.0", "test")),
                null, null);
        var withReplaced = new ThirdParty(
                append(thirdParty.added(), new Coordinate("m11", "org.a", "x", "2.0", "test")),
                thirdParty.removed(), null, null);
        var reach = Reach.builder().touchedTotal(21).touched(touched.subList(0, 20)).dependentsTotal(0)
                .dependents(List.of()).build();
        return new ChangeMap(State.COMPLETE, ChangeMapDelta.of(new TwoTrees(base, head), withReplaced), reach,
                List.of(), null, null);
    }

    private static List<Coordinate> append(List<Coordinate> coordinates, Coordinate coordinate) {
        var all = new ArrayList<>(coordinates);
        all.add(coordinate);
        return all;
    }

    private static ChangeMap indeterminate(String cause) {
        return new ChangeMap(State.INDETERMINATE, ChangeMapDelta.withoutTrees(NO_THIRD_PARTY),
                Reach.notComputed(cause), List.of(), cause, null);
    }

    @Test
    @DisplayName("renders a map of more than 20 boxes as the lists alone")
    void rendersALargeMapAsLists() {
        var rendering = ChangeMapRenderer.render(large());
        var lines = rendering.lines().toList();

        assertAll(
                () -> assertTrue(lines.stream().noneMatch(line -> line.startsWith("+-")),
                        "A large map draws no box"),
                () -> assertTrue(lines.contains("More than 20 modules: the map is listed, not drawn."),
                        "The rendering should say it is a list"),
                () -> assertEquals("  m30", lines.get(lines.indexOf("Modules added") + 1),
                        "The added module should be listed"),
                () -> assertEquals("  m10 +--> m30", lines.get(lines.indexOf("Edges added") + 1),
                        "The added edge should be listed"),
                () -> assertEquals("  m10 --x m11", lines.get(lines.indexOf("Edges removed") + 1),
                        "The removed edge should be listed"),
                () -> assertEquals("  m10: org.o:one:1 (compile)", lines.get(lines.indexOf("Third-party removed") + 1),
                        "The removed dependency should be listed"),
                () -> assertEquals("  m11: org.a:x:1.0 by org.a:x:2.0 (test)",
                        lines.get(lines.indexOf("Third-party replaced") + 1),
                        "The replaced dependency should be listed"),
                () -> assertTrue(lines.contains("  m10: org.n:one:1 (compile)"),
                        "The added dependency should be listed"),
                () -> assertTrue(rendering.contains("modules with a changed path: 21 (m10, "),
                        "The reach should count every module"),
                () -> assertEquals("  m12", lines.get(lines.indexOf("Edges not all known") + 1),
                        "The partial module should be listed"),
                () -> assertTrue(rendering.contains(", m29, and 1 more)"), "The reach should name the rest"));
    }

    private static ChangeMap added(int modules) {
        var head = new ArrayList<DiscoveredModuleFacts>();
        for (var index = 0; index < modules; index++) {
            head.add(npm("m" + (10 + index)));
        }
        var reach = Reach.builder().touchedTotal(0).touched(List.of()).dependentsTotal(0).dependents(List.of())
                .build();
        return new ChangeMap(State.COMPLETE,
                ChangeMapDelta.of(new TwoTrees(tree(List.of(), List.of()), tree(head, List.of())), NO_THIRD_PARTY),
                reach, List.of(), null, null);
    }

    @Test
    @DisplayName("says that nothing changed only without an added coordinate and with every edge known")
    void saysNothingChangedOnlyWhenItIsKnown() {
        var reach = Reach.builder().touchedTotal(0).touched(List.of()).dependentsTotal(0).dependents(List.of())
                .build();
        var addition = new ThirdParty(List.of(new Coordinate("app", "org.x", "a", "1", "compile")), List.of(), null,
                null);
        var partial = tree(List.of(module("core", "core", "maven")), List.of(), Set.of("core"), List.of(), null);
        var same = tree(List.of(npm("app")), List.of());

        var added = ChangeMapRenderer.render(new ChangeMap(State.COMPLETE, ChangeMapDelta.withoutTrees(addition),
                reach, List.of(), null, null));
        var unknown = ChangeMapRenderer.render(new ChangeMap(State.COMPLETE,
                ChangeMapDelta.of(new TwoTrees(partial, partial), NO_THIRD_PARTY), reach, List.of(), null, null));
        var unchanged = ChangeMapRenderer.render(new ChangeMap(State.COMPLETE,
                ChangeMapDelta.of(new TwoTrees(same, same), NO_THIRD_PARTY), reach, List.of(), null, null));

        assertAll(
                () -> assertFalse(added.contains("No module"), "An added coordinate is a change"),
                () -> assertTrue(added.contains("Third-party added\n  app: org.x:a:1 (compile)\n"),
                        "The added coordinate should be listed"),
                () -> assertTrue(unknown.contains(ChangeMapRenderer.NO_CHANGE_EDGES_UNKNOWN),
                        "Unknown edges should be named"),
                () -> assertTrue(unknown.contains("Edges not all known\n  core\n"),
                        "The partial module should be listed"),
                () -> assertTrue(unchanged.contains(ChangeMapRenderer.NO_CHANGE),
                        "A measured absence is no change"));
    }

    @Test
    @DisplayName("names what is not compared and not computed instead of saying that nothing changed")
    void namesWhatIsNotComputed() {
        var reach = Reach.builder().touchedTotal(0).touched(List.of()).dependentsTotal(0).dependents(List.of())
                .build();
        var notCompared = new ThirdParty(List.of(), List.of(), null, ThirdParty.NO_BASELINE_AT_BASE);
        var base = treeNotReading(List.of(npm("app")), List.of(), List.of("vendor"));
        var head = tree(List.of(npm("app"), module("inner", "vendor/inner", "npm")), List.of());
        var cause = Generators.letterStrings(5, 30).next();

        var rendered = ChangeMapRenderer.render(new ChangeMap(State.COMPLETE,
                ChangeMapDelta.of(new TwoTrees(base, head), notCompared), reach, List.of(), null, cause));
        var notComparable = "Modules not comparable (below a submodule or a symbolic link one side does not read)";

        assertAll(
                () -> assertFalse(rendered.contains("No module"), "Nothing is said to be unchanged"),
                () -> assertTrue(rendered.contains("Third-party dependencies: not compared ("
                        + ThirdParty.NO_BASELINE_AT_BASE + ")\n"), "The uncompared part should be named"),
                () -> assertTrue(rendered.contains(String.join("\n", notComparable, "  inner", "")),
                        "The module should be listed as not comparable"),
                () -> assertTrue(rendered.endsWith("Hard to undo: not computed (" + cause + ")\n"),
                        "The decisions should be named as not computed"));
    }

    @Test
    @DisplayName("draws a map of exactly 20 boxes and lists one of 21 (the limit is the contract)")
    void drawsUpToTwentyBoxes() {
        var twenty = ChangeMapRenderer.render(added(ChangeMapRenderer.MAX_BOXES));
        var twentyOne = ChangeMapRenderer.render(added(ChangeMapRenderer.MAX_BOXES + 1));

        assertAll(
                () -> assertEquals(20, twenty.lines().filter(line -> line.startsWith("| m")).count(),
                        "Twenty modules are twenty boxes"),
                () -> assertFalse(twenty.contains("listed, not drawn"), "Twenty boxes are still drawn"),
                () -> assertTrue(twentyOne.lines().noneMatch(line -> line.startsWith("| m")),
                        "Twenty-one modules draw no box"),
                () -> assertTrue(twentyOne.contains("listed, not drawn"), "Twenty-one modules are listed"));
    }

    @Test
    @DisplayName("keeps a value with a line break or a line separator on its own line")
    void keepsEveryValueOnItsLine() {
        var thirdParty = new ThirdParty(List.of(),
                List.of(new Coordinate("app", "org.x", "a\nInjected: one", "1\u2028Injected: two", "compile")), null,
                null);
        var map = new ChangeMap(State.COMPLETE, ChangeMapDelta.withoutTrees(thirdParty),
                Reach.builder().touchedTotal(0).touched(List.of()).dependentsTotal(0).dependents(List.of()).build(),
                List.of(), null, null);

        var lines = ChangeMapRenderer.render(map).lines().toList();

        assertAll(
                () -> assertTrue(lines.contains("    removed: org.x:a Injected: one:1 Injected: two (compile)"),
                        "The value should stay on one line"),
                () -> assertTrue(lines.stream().noneMatch(line -> line.startsWith("Injected")),
                        "No value starts a line of its own"));
    }

    @Test
    @DisplayName("names the reach of an indeterminate map as not computed, never as empty")
    void rendersAnIndeterminateMap() {
        var cause = Generators.letterStrings(5, 30).next();

        var rendering = ChangeMapRenderer.render(indeterminate(cause + "\n\tsecond line"));

        assertEquals("""
                Change map: indeterminate
                Cause: %s second line

                Reach: not computed (%s second line)
                """.formatted(cause, cause), rendering, "The cause should be on one line");
    }

    @Test
    @DisplayName("names the failed descriptors of a partial map and the dependents it could not compute")
    void rendersAPartialMap() {
        var failed = List.of(new DiscoveryDiagnostic("core/pom.xml", "premature end\nof file"));
        var base = tree(List.of(module("core", "core", "maven"), npm("ui")), List.of(), Set.of("core"), failed,
                null);
        var head = tree(List.of(module("core", "core", "maven"), npm("ui"), npm("fresh")), List.of(),
                Set.of("core"), List.of(), null);
        var delta = ChangeMapDelta.of(new TwoTrees(base, head), NO_THIRD_PARTY);
        var partial = new ChangeMap(State.PARTIAL, delta, Reach.notComputed("the map is partial"), List.of(),
                delta.partialCause().orElseThrow(), null);
        var unknownDependents = new ChangeMap(State.COMPLETE,
                ChangeMapDelta.of(new TwoTrees(head, head), NO_THIRD_PARTY),
                Reach.builder().touchedTotal(0).touched(List.of()).dependentsTotal(0).dependents(List.of())
                        .dependentsNotComputed("edges unknown").build(),
                List.of(new HardToUndo.Entry(Reversibility.COSTLY, "Keep the schema", "keep", null,
                        "pm://plan/p/questions#Q-001")),
                null, null);

        var rendering = ChangeMapRenderer.render(partial);
        var second = ChangeMapRenderer.render(unknownDependents);

        assertAll(
                () -> assertTrue(rendering.contains("| fresh [added] |"), "The added module should have a box"),
                () -> assertTrue(rendering.contains("""
                        Descriptors not parsed
                          base_ref core/pom.xml: premature end of file
                        """), "The failed descriptor should be named"),
                () -> assertTrue(rendering.endsWith("Reach: not computed (the map is partial)\n"),
                        "The reach should be named not computed"),
                () -> assertTrue(second.contains(ChangeMapRenderer.NO_CHANGE_EDGES_UNKNOWN),
                        "Unknown edges are no measured absence"),
                () -> assertTrue(second.contains("modules with a changed path: 0\n"),
                        "A computed reach of none reads 0"),
                () -> assertTrue(second.contains("directly: not computed (edges unknown)"),
                        "Unknown dependents are named"),
                () -> assertTrue(second.contains("costly: Keep the schema -> keep (decider not recorded) pm://"),
                        "A missing decider should be named"));
    }
}
