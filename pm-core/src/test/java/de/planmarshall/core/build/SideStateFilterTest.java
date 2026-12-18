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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The side state of a worktree's ignored listing (Job Runtime § Gate Honesty Verification, item 5): a worker-created file
 * below an ignored path is recorded, the artifact table's directories and the runtime's own store are not, and the record
 * is sorted, bounded at 100 paths while the total count names the rest. The record blocks nothing and changes no
 * {@code gate_coverage}.
 *
 * @since 0.1
 */
@EnableGeneratorController
@DisplayName("The untracked side state filter")
class SideStateFilterTest {

    private static final List<String> MODULES = List.of("pm-core");

    @Test
    @DisplayName("a worker-created fixture is recorded while build output is dropped")
    void workerFixtureIsRecorded() {
        var state = SideStateFilter.filter(List.of("src/test/resources/local.properties", "target/",
                "node_modules/", "app/node_modules/leaf/index.js", "pm-core/target/classes/App.class"), MODULES);

        assertAll("the recorded side state",
                () -> assertEquals(List.of("src/test/resources/local.properties"), state.paths(),
                        "only the worker-created fixture is recorded"),
                () -> assertEquals(1, state.total(), "the total counts the recorded path alone"));
    }

    @Test
    @DisplayName("a path under the runtime's own store is dropped, a nested .marshall is recorded")
    void marshallPathIsDropped() {
        var state = SideStateFilter.filter(
                List.of(".marshall/local/plans/x/work", ".marshall/", ".marshall-backup/kept", "sub/.marshall/x"),
                MODULES);

        assertAll("the runtime store",
                () -> assertEquals(List.of(".marshall-backup/kept", "sub/.marshall/x"), state.paths(),
                        "the root store is dropped, a nested one recorded"),
                () -> assertEquals(2, state.total(), "the total counts the kept paths only"));
    }

    @Test
    @DisplayName("150 ignored paths give the sorted first 100 and a total of 150 regardless of source order")
    void listingIsBoundedAndSorted() {
        var ignored = new ArrayList<String>();
        for (int index = 0; index < 150; index++) {
            ignored.add("local/" + "%03d".formatted(index) + "-" + Generators.letterStrings(3, 8).next() + ".bin");
        }
        var reversed = new ArrayList<>(ignored);
        Collections.reverse(reversed);
        var sorted = new ArrayList<>(ignored);
        Collections.sort(sorted);

        var forward = SideStateFilter.filter(ignored, MODULES);
        var backward = SideStateFilter.filter(reversed, MODULES);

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
        ignored.add("conf/application.yaml");

        var state = SideStateFilter.filter(ignored, MODULES);

        assertEquals(List.of("conf/application.yaml"), state.paths(), "the null element names no path");
    }

    @Test
    @DisplayName("a path beyond the schema's bound is cut, never thrown")
    void longPathIsCut() {
        var state = SideStateFilter.filter(List.of("deep/" + "a".repeat(GateFacts.SideState.MAX_PATH)), MODULES);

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
                List.of("a".repeat(GateFacts.SideState.MAX_PATH - 1) + "\uD83D\uDE00tail"), MODULES);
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
        var kept = SideStateFilter.filter(List.of(prefix + "target-extra"), MODULES);
        var control = SideStateFilter.filter(List.of(prefix + "target/x"), MODULES);

        assertAll("the classification order",
                () -> assertEquals(1, kept.total(), "the complete path matches no artifact entry"),
                () -> assertEquals(0, control.total(), "the complete control path is build output"));
    }

    @Test
    @DisplayName("two long paths are two distinct records with two in the total")
    void distinctLongPathsStayDistinct() {
        var prefix = "a/".repeat(GateFacts.SideState.MAX_PATH / 2);

        var state = SideStateFilter.filter(List.of(prefix + "q123456A", prefix + "q123456B"), MODULES);

        assertAll("the distinct long paths",
                () -> assertEquals(2, state.total(), "the total counts the complete paths"),
                () -> assertEquals(2, state.paths().size(), "each complete path is recorded"));
    }

    @Test
    @DisplayName("a path that normalises to blank is dropped, never thrown")
    void normalisedBlankIsDropped() {
        var state = SideStateFilter.filter(List.of(" /", "conf/application.yaml"), MODULES);

        assertEquals(List.of("conf/application.yaml"), state.paths(),
                "the separator-only path names nothing after normalisation");
    }

    @Test
    @DisplayName("a path that begins with a space keeps it")
    void leadingWhitespaceIsPreserved() {
        var state = SideStateFilter.filter(List.of(" .marshall/"), MODULES);

        assertEquals(List.of(" .marshall"), state.paths(),
                "a space-led directory is outside the runtime store");
    }

    @Test
    @DisplayName("a collapsed directory and a prefixed path are normalised, blank paths dropped")
    void pathsAreNormalised() {
        var state = SideStateFilter.filter(List.of("./conf/", "data/local.bin", " ", "data/local.bin"), MODULES);

        assertEquals(List.of("conf", "data/local.bin"), state.paths(),
                "the separator, the prefix and the duplicate are removed");
    }

    @Test
    @DisplayName("build and dist below a module directory are dropped while worker paths are recorded")
    void anchoredBuildAndDist() {
        var state = SideStateFilter.filter(List.of("docs/build/local.cfg", "src/main/dist/seed.json",
                "pm-core/build/classes", "pm-core/dist/app.js", "target", "target/"), MODULES);

        assertAll("anchored build and dist",
                () -> assertEquals(List.of("docs/build/local.cfg", "src/main/dist/seed.json", "target"),
                        state.paths(), "worker paths and a file named target are recorded"),
                () -> assertEquals(3, state.total(), "the total counts the recorded paths"));
    }

    @Test
    @DisplayName("the record changes no gate_coverage")
    void coverageIsUnchanged() {
        var facts = GateFacts.derive(List.of("mypy(production)"), List.of(), List.of(), null, null);
        var withState = facts.withSideState(SideStateFilter.filter(List.of("conf/application.yaml"), MODULES));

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
        var state = SideStateFilter.filter(List.of("conf/application.yaml"), MODULES);

        var withState = facts.withSideState(state);

        assertTrue(withState.sideState().paths().contains("conf/application.yaml"),
                "the attached state keeps the recorded path");
    }
}
