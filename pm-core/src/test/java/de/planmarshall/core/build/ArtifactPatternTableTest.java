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

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The compiled artifact pattern table of the gate's untracked side state (Job Runtime § Gate Honesty Verification, item
 * 5): every entry is pinned by a case derived from the table itself, {@code build} and {@code dist} are anchored to
 * module directories, a file named {@code target} and a capitalised name are recorded, and the refused names match no
 * entry.
 *
 * <p>The literals are the contract: the table's entries, the anchored segments {@code build} and {@code dist}, the
 * lookalike suffixes, the capitalised probes and the refused names. A module directory and a worker's path are drawn,
 * behind a prefix no entry and no refused name begins with.
 *
 * @since 0.1
 */
@EnableGeneratorController
@DisplayName("The artifact pattern table")
class ArtifactPatternTableTest {

    private String module;

    private String nestedModule;

    private List<String> modules;

    @BeforeEach
    void drawTheModules() {
        module = name("qm");
        nestedModule = name("qn") + "/" + name("qo");
        modules = List.of(module, nestedModule);
    }

    private static String name(String prefix) {
        return prefix + CoreGenerators.lowerCaseWords(4, 8).next();
    }

    static Stream<String> entries() {
        return ArtifactPatternTable.entries().stream();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("entries")
    @DisplayName("every entry names the directory of it and no lookalike")
    void everyEntryMatches(String entry) {
        var file = name("qf") + ".bin";

        assertAll("the table entry " + entry,
                () -> assertTrue(ArtifactPatternTable.matches(entry + "/" + file, modules),
                        "a file below the entry is build output"),
                () -> assertTrue(ArtifactPatternTable.matches(module + "/" + entry + "/", modules),
                        "a collapsed directory below a module matches"),
                () -> assertTrue(ArtifactPatternTable.matches(entry + "/", modules),
                        "the directory names itself"),
                () -> assertFalse(ArtifactPatternTable.matches(module + "/" + entry + "s/" + file, modules),
                        "a longer name is no table entry"),
                () -> assertFalse(ArtifactPatternTable.matches(entry + "-like/" + file, modules),
                        "a suffixed name is no table entry"));
    }

    @Test
    @DisplayName("build and dist are anchored to module directories and a worker path stays recorded")
    void buildAndDistAreAnchored() {
        var workerBuild = name("qa") + "/build/" + name("qc") + ".cfg";
        var workerDist = name("qb") + "/" + name("qd") + "/dist/" + name("qe") + ".json";
        var moduleBuild = module + "/build/" + name("qf");
        var moduleDist = nestedModule + "/dist/" + name("qg") + ".js";
        var rootBuild = "build/" + name("qh") + ".txt";
        var state = SideStateFilter.filter(
                List.of(workerBuild, workerDist, moduleBuild, moduleDist, rootBuild, "target/"), modules);

        assertAll("anchoring",
                () -> assertEqualsList(List.of(workerBuild, workerDist), state),
                () -> assertFalse(ArtifactPatternTable.matches(workerBuild, modules),
                        "a build segment below a non-module directory is recorded"),
                () -> assertFalse(ArtifactPatternTable.matches(workerDist, modules),
                        "a dist segment below a nested directory is recorded"),
                () -> assertTrue(ArtifactPatternTable.matches(moduleBuild, modules),
                        "build below a module directory is dropped"),
                () -> assertTrue(ArtifactPatternTable.matches(moduleDist, modules),
                        "dist below a nested module directory is dropped"),
                () -> assertTrue(ArtifactPatternTable.matches(rootBuild, List.of()),
                        "build as the first segment is dropped without module facts"));
    }

    private static void assertEqualsList(List<String> expected, GateFacts.SideState state) {
        assertAll("recorded paths",
                () -> assertEquals(expected, state.paths(),
                        "only the worker-created paths are recorded"),
                () -> assertEquals(expected.size(), state.total(),
                        "the total counts the recorded paths"));
    }

    @Test
    @DisplayName("a file named target is recorded while a target directory is dropped, also capitalised")
    void targetFileAndCase() {
        var state = SideStateFilter.filter(List.of("target", "target/", "Target/", "Node_Modules/"), modules);

        assertAll("target and case",
                () -> assertFalse(ArtifactPatternTable.matches("target", modules),
                        "a file named target is no directory entry"),
                () -> assertTrue(ArtifactPatternTable.matches("target/", modules),
                        "target as a directory is dropped at any depth"),
                () -> assertFalse(ArtifactPatternTable.matches("Target/", modules),
                        "Target/ is recorded: the match is case-sensitive"),
                () -> assertFalse(ArtifactPatternTable.matches("Node_Modules/", modules),
                        "Node_Modules/ is recorded: the match is case-sensitive"),
                () -> assertEqualsList(List.of("Node_Modules", "Target", "target"), state));
    }

    @Test
    @DisplayName("the refused names tmp, out, bin, logs and coverage match no entry")
    @SuppressWarnings("java:S5778")
    // the parameterized-free loop keeps the refused-name contract list in one place
    void refusedNamesDoNotMatch() {
        for (String name : List.of("tmp", "out", "bin", "logs", "coverage")) {
            assertAll("refused name " + name,
                    () -> assertFalse(ArtifactPatternTable.matches(name + "/x", modules),
                            name + " at the start matches nothing"),
                    () -> assertFalse(ArtifactPatternTable.matches(module + "/" + name + "/x", modules),
                            name + " below a module matches nothing"));
        }
    }

    @Test
    @DisplayName("a worker-created fixture below an ignored path matches no entry")
    void workerFixtureIsNoEntry() {
        var fixture = name("qa") + "/" + name("qb") + "/" + name("qc") + "/" + name("qd") + ".properties";
        var configuration = name("qe") + "/" + name("qf") + ".yaml";
        var data = name("qg") + "/" + name("qh") + ".json";

        assertAll("the worker fixture",
                () -> assertFalse(ArtifactPatternTable.matches(fixture, modules),
                        "a test fixture is no build output"),
                () -> assertFalse(ArtifactPatternTable.matches(configuration, modules),
                        "a worker configuration file is no build output"),
                () -> assertFalse(ArtifactPatternTable.matches(data, modules),
                        "a worker data file is no build output"));
    }

    @Test
    @DisplayName("the table names each of the three families")
    void tableSpansTheFamilies() {
        assertAll("the table families",
                () -> assertTrue(ArtifactPatternTable.entries().contains("target"),
                        "Maven's build output is an entry"),
                () -> assertTrue(ArtifactPatternTable.entries().contains("node_modules"),
                        "npm's dependency cache is an entry"),
                () -> assertTrue(ArtifactPatternTable.entries().contains("__pycache__"),
                        "Python's bytecode cache is an entry"));
    }
}
