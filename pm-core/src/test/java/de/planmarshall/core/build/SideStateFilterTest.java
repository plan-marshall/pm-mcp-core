/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The side state of a worktree's ignored listing (Job Runtime § Gate Honesty Verification, item 5): a worker-created file
 * below an ignored path is recorded, the artifact table's directories and the runtime's own store are not, and the record
 * is sorted, bounded at 100 paths while the total count names the rest. The record blocks nothing and changes no
 * {@code gate_coverage}.
 *
 * <p>The literals are the contract: the table's directories ({@code target}, {@code node_modules}, {@code build},
 * {@code dist}), the store {@code .marshall} with its lookalikes, the separators, the filler of a long path and the
 * bounds. A module directory and a worker's path are drawn, behind a prefix no table entry begins with.
 *
 * @since 0.1
 */
@EnableGeneratorController
@DisplayName("The untracked side state filter")
class SideStateFilterTest {

    private String module;

    private List<String> modules;

    @BeforeEach
    void drawTheModule() {
        module = name("qm");
        modules = List.of(module);
    }

    private static String name(String prefix) {
        return prefix + CoreGenerators.lowerCaseWords(4, 8).next();
    }

    private static String workerFile() {
        return name("qw") + "/" + name("qx") + ".yaml";
    }

    @Test
    @DisplayName("a worker-created fixture is recorded while build output is dropped")
    void workerFixtureIsRecorded() {
        var fixture = name("qa") + "/" + name("qb") + ".properties";
        var state = SideStateFilter.filter(List.of(fixture, "target/", "node_modules/",
                name("qc") + "/node_modules/" + name("qd") + "/index.js",
                module + "/target/" + name("qe") + ".class"), modules);

        assertAll("the recorded side state",
                () -> assertEquals(List.of(fixture), state.paths(),
                        "only the worker-created fixture is recorded"),
                () -> assertEquals(1, state.total(), "the total counts the recorded path alone"));
    }

    @Test
    @DisplayName("a path under the runtime's own store is dropped, a nested .marshall is recorded")
    void marshallPathIsDropped() {
        var lookalike = ".marshall-backup/" + name("qa");
        var nested = name("qb") + "/.marshall/" + name("qc");
        var state = SideStateFilter.filter(
                List.of(".marshall/" + name("qd") + "/" + name("qe"), ".marshall/", lookalike, nested), modules);

        assertAll("the runtime store",
                () -> assertEquals(List.of(lookalike, nested), state.paths(),
                        "the root store is dropped, a nested one recorded"),
                () -> assertEquals(2, state.total(), "the total counts the kept paths only"));
    }

    @Test
    @DisplayName("150 ignored paths give the sorted first 100 and a total of 150 regardless of source order")
    void listingIsBoundedAndSorted() {
        var directory = name("qd") + "/";
        var ignored = new ArrayList<String>();
        for (int index = 0; index < 150; index++) {
            ignored.add(directory + "%03d".formatted(index) + "-" + Generators.letterStrings(3, 8).next() + ".bin");
        }
        var reversed = new ArrayList<>(ignored);
        Collections.reverse(reversed);
        var sorted = new ArrayList<>(ignored);
        Collections.sort(sorted);

        var forward = SideStateFilter.filter(ignored, modules);
        var backward = SideStateFilter.filter(reversed, modules);

        assertAll("the bounded record",
                () -> assertEquals(GateFacts.SideState.MAX_PATHS, forward.paths().size(),
                        "the record is bounded at the schema's 100 paths"),
                () -> assertEquals(150, forward.total(), "the total names every path beyond the bound"),
                () -> assertEquals(sorted.subList(0, GateFacts.SideState.MAX_PATHS), forward.paths(),
                        "the recorded first 100 are the sorted first 100"),
                () -> assertEquals(forward.paths(), backward.paths(),
                        "two source orders give the same recorded first 100"));
    }

    @Test
    @DisplayName("a null element is dropped like a blank path")
    void nullElementIsDropped() {
        var ignored = new ArrayList<String>();
        ignored.add(null);
        var worker = workerFile();
        ignored.add(worker);

        var state = SideStateFilter.filter(ignored, modules);

        assertEquals(List.of(worker), state.paths(), "the null element names no path");
    }

    @Test
    @DisplayName("a path beyond the schema's bound is cut, never thrown")
    void longPathIsCut() {
        var state = SideStateFilter.filter(List.of(name("qd") + "/" + "a".repeat(GateFacts.SideState.MAX_PATH)),
                modules);

        assertAll("the long path",
                () -> assertEquals(1, state.paths().size(), "the long path is recorded, not thrown"),
                () -> assertEquals(GateFacts.SideState.MAX_PATH,
                        state.paths().getFirst().codePointCount(0, state.paths().getFirst().length()),
                        "the recorded path is cut at the schema's bound"));
    }

    @Test
    @DisplayName("a supplementary character at the bound is dropped, never split")
    void surrogateAtTheBoundIsNotSplit() {
        var state = SideStateFilter.filter(
                List.of("a".repeat(GateFacts.SideState.MAX_PATH - 1) + "\uD83D\uDE00tail"), modules);
        var recorded = state.paths().getFirst();

        assertAll("the surrogate bound",
                () -> assertEquals(1, state.paths().size(), "the long path is recorded, not thrown"),
                () -> assertTrue(recorded.length() <= GateFacts.SideState.MAX_PATH,
                        "the record respects the schema's bound"),
                () -> assertFalse(Character.isHighSurrogate(recorded.charAt(recorded.length() - 1)),
                        "the cut splits no surrogate pair"));
    }

    @Test
    @DisplayName("a long path is classified and counted before it is cut")
    void longPathIsClassifiedBeforeTheCut() {
        var prefix = "a/".repeat(GateFacts.SideState.MAX_PATH / 2);
        var kept = SideStateFilter.filter(List.of(prefix + "target-extra"), modules);
        var control = SideStateFilter.filter(List.of(prefix + "target/x"), modules);

        assertAll("the classification order",
                () -> assertEquals(1, kept.total(), "the complete path matches no artifact entry"),
                () -> assertEquals(0, control.total(), "the complete control path is build output"));
    }

    @Test
    @DisplayName("two long paths are two distinct records with two in the total")
    void distinctLongPathsStayDistinct() {
        var prefix = "a/".repeat(GateFacts.SideState.MAX_PATH / 2);
        var tail = name("qt");

        var state = SideStateFilter.filter(List.of(prefix + tail + "A", prefix + tail + "B"), modules);

        assertAll("the distinct long paths",
                () -> assertEquals(2, state.total(), "the total counts the complete paths"),
                () -> assertEquals(2, state.paths().size(), "each complete path is recorded"));
    }

    @Test
    @DisplayName("a path that normalises to blank is dropped, never thrown")
    void normalisedBlankIsDropped() {
        var worker = workerFile();
        var state = SideStateFilter.filter(List.of(" /", worker), modules);

        assertEquals(List.of(worker), state.paths(),
                "the separator-only path names nothing after normalisation");
    }

    @Test
    @DisplayName("a path that begins with a space keeps it")
    void leadingWhitespaceIsPreserved() {
        var state = SideStateFilter.filter(List.of(" .marshall/"), modules);

        assertEquals(List.of(" .marshall"), state.paths(),
                "a space-led directory is outside the runtime store");
    }

    @Test
    @DisplayName("a collapsed directory and a prefixed path are normalised, blank paths dropped")
    void pathsAreNormalised() {
        var directory = name("qa");
        var file = name("qb") + "/" + name("qc") + ".bin";
        var state = SideStateFilter.filter(List.of("./" + directory + "/", file, " ", file), modules);

        assertEquals(List.of(directory, file), state.paths(),
                "the separator, the prefix and the duplicate are removed");
    }

    @Test
    @DisplayName("build and dist below a module directory are dropped while worker paths are recorded")
    void anchoredBuildAndDist() {
        var workerBuild = name("qa") + "/build/" + name("qc") + ".cfg";
        var workerDist = name("qb") + "/" + name("qd") + "/dist/" + name("qe") + ".json";
        var state = SideStateFilter.filter(List.of(workerBuild, workerDist, module + "/build/" + name("qf"),
                module + "/dist/" + name("qg") + ".js", "target", "target/"), modules);

        assertAll("anchored build and dist",
                () -> assertEquals(List.of(workerBuild, workerDist, "target"),
                        state.paths(), "worker paths and a file named target are recorded"),
                () -> assertEquals(3, state.total(), "the total counts the recorded paths"));
    }

    @Test
    @DisplayName("the record changes no gate_coverage")
    void coverageIsUnchanged() {
        var facts = GateFacts.derive(List.of("mypy(production)"), List.of(), List.of(), null, null);
        var withState = facts.withSideState(SideStateFilter.filter(List.of(workerFile()), modules));

        assertAll("the coverage verdict",
                () -> assertEquals(facts.gateCoverage(), withState.gateCoverage(),
                        "the side state changes no coverage verdict"),
                () -> assertEquals(GateCoverage.COMPLETE, withState.gateCoverage(),
                        "the checked dimension keeps its verdict"));
    }

    @Test
    @DisplayName("the record keeps its paths when the side state is attached")
    void sideStateIsAttached() {
        var facts = GateFacts.derive(List.of(), List.of(), List.of(), null, null);
        var worker = workerFile();
        var state = SideStateFilter.filter(List.of(worker), modules);

        var withState = facts.withSideState(state);

        assertTrue(withState.sideState().paths().contains(worker),
                "the attached state keeps the recorded path");
    }
}
