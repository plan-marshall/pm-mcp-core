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
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The side state of a worktree's ignored listing (Job Runtime § Gate Honesty Verification, item 5): a worker-created file
 * below an ignored path is recorded, the artifact table's directories and the runtime's own store are not, and the record
 * is bounded at 100 paths while the total count names the rest. The record blocks nothing and changes no
 * {@code gate_coverage}.
 *
 * @since 0.1
 */
@EnableGeneratorController
@DisplayName("The untracked side state filter")
class SideStateFilterTest {

    @Test
    @DisplayName("a worker-created fixture is recorded while build output is dropped")
    void workerFixtureIsRecorded() {
        var state = SideStateFilter.filter(List.of("src/test/resources/local.properties", "target/",
                "node_modules/", "app/node_modules/leaf/index.js", "pm-core/target/classes/App.class"));

        assertAll("the recorded side state",
                () -> assertEquals(List.of("src/test/resources/local.properties"), state.paths(),
                        "only the worker-created fixture is recorded"),
                () -> assertEquals(1, state.total(), "the total counts the recorded path alone"));
    }

    @Test
    @DisplayName("a path under the runtime's own store is dropped")
    void marshallPathIsDropped() {
        var state = SideStateFilter.filter(
                List.of(".marshall/local/plans/x/work", ".marshall/", ".marshall-backup/kept"));

        assertAll("the runtime store",
                () -> assertEquals(List.of(".marshall-backup/kept"), state.paths(),
                        "the store is dropped, a prefixed name is kept"),
                () -> assertEquals(1, state.total(), "the total counts the kept path only"));
    }

    @Test
    @DisplayName("150 ignored paths give 100 recorded paths and a total of 150")
    void listingIsBoundedAtOneHundred() {
        var ignored = new ArrayList<String>();
        for (int index = 0; index < 150; index++) {
            ignored.add("local/" + index + "-" + Generators.letterStrings(3, 8).next() + ".bin");
        }

        var state = SideStateFilter.filter(ignored);

        assertAll("the bounded record",
                () -> assertEquals(GateFacts.SideState.MAX_PATHS, state.paths().size(),
                        "the record is bounded at the schema's 100 paths"),
                () -> assertEquals(150, state.total(), "the total names every path beyond the bound"),
                () -> assertEquals(ignored.getFirst(), state.paths().getFirst(),
                        "the listing's order is kept up to the bound"));
    }

    @Test
    @DisplayName("a null element is dropped like a blank path")
    void nullElementIsDropped() {
        var ignored = new ArrayList<String>();
        ignored.add(null);
        ignored.add("conf/application.yaml");

        var state = SideStateFilter.filter(ignored);

        assertEquals(List.of("conf/application.yaml"), state.paths(), "the null element names no path");
    }

    @Test
    @DisplayName("a path beyond the schema's bound is cut, never thrown")
    void longPathIsCut() {
        var state = SideStateFilter.filter(List.of("deep/" + "a".repeat(GateFacts.SideState.MAX_PATH)));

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
                List.of("a".repeat(GateFacts.SideState.MAX_PATH - 1) + "\uD83D\uDE00tail"));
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
        var kept = SideStateFilter.filter(List.of(prefix + "target-extra"));
        var control = SideStateFilter.filter(List.of(prefix + "target/x"));

        assertAll("the classification order",
                () -> assertEquals(1, kept.total(), "the complete path matches no artifact entry"),
                () -> assertEquals(0, control.total(), "the complete control path is build output"));
    }

    @Test
    @DisplayName("two long paths are two distinct records with two in the total")
    void distinctLongPathsStayDistinct() {
        var prefix = "a/".repeat(GateFacts.SideState.MAX_PATH / 2);

        var state = SideStateFilter.filter(List.of(prefix + "q123456A", prefix + "q123456B"));

        assertAll("the distinct long paths",
                () -> assertEquals(2, state.total(), "the total counts the complete paths"),
                () -> assertEquals(2, state.paths().size(), "each complete path is recorded"));
    }

    @Test
    @DisplayName("a path that normalises to blank is dropped, never thrown")
    void normalisedBlankIsDropped() {
        var state = SideStateFilter.filter(List.of(" /", "conf/application.yaml"));

        assertEquals(List.of("conf/application.yaml"), state.paths(),
                "the separator-only path names nothing after normalisation");
    }

    @Test
    @DisplayName("a path that begins with a space keeps it")
    void leadingWhitespaceIsPreserved() {
        var state = SideStateFilter.filter(List.of(" .marshall/"));

        assertEquals(List.of(" .marshall"), state.paths(),
                "a space-led directory is outside the runtime store");
    }

    @Test
    @DisplayName("a collapsed directory and a prefixed path are normalised, blank paths dropped")
    void pathsAreNormalised() {
        var state = SideStateFilter.filter(List.of("./conf/", "data/local.bin", " ", "data/local.bin"));

        assertEquals(List.of("conf", "data/local.bin"), state.paths(),
                "the separator, the prefix and the duplicate are removed");
    }

    @Test
    @DisplayName("the record changes no gate_coverage")
    void coverageIsUnchanged() {
        var facts = GateFacts.derive(List.of("mypy(production)"), List.of(), List.of(), null, null);
        var withState = facts.withSideState(SideStateFilter.filter(List.of("conf/application.yaml")));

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
        var state = SideStateFilter.filter(List.of("conf/application.yaml"));

        var withState = facts.withSideState(state);

        assertTrue(withState.sideState().paths().contains("conf/application.yaml"),
                "the attached state keeps the recorded path");
    }
}
