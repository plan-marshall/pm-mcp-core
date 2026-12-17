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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The compiled artifact pattern table of the gate's untracked side state (Job Runtime § Gate Honesty Verification, item
 * 5): every entry is pinned by a case derived from the table itself, {@code build} and {@code dist} are anchored to
 * module directories, a file named {@code target} and a capitalised name are recorded, and the refused names match no
 * entry.
 *
 * @since 0.1
 */
@DisplayName("The artifact pattern table")
class ArtifactPatternTableTest {

    private static final List<String> MODULES = List.of("module", "subprojects/app-core");

    static Stream<String> entries() {
        return ArtifactPatternTable.entries().stream();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("entries")
    @DisplayName("every entry names the directory of it and no lookalike")
    void everyEntryMatches(String entry) {
        assertAll("the table entry " + entry,
                () -> assertTrue(ArtifactPatternTable.matches(entry + "/artifact.bin", MODULES),
                        "a file below the entry is build output"),
                () -> assertTrue(ArtifactPatternTable.matches("module/" + entry + "/", MODULES),
                        "a collapsed directory below a module matches"),
                () -> assertTrue(ArtifactPatternTable.matches(entry + "/", MODULES),
                        "the directory names itself"),
                () -> assertFalse(ArtifactPatternTable.matches("module/" + entry + "s/artifact.bin", MODULES),
                        "a longer name is no table entry"),
                () -> assertFalse(ArtifactPatternTable.matches(entry + "-like/artifact.bin", MODULES),
                        "a suffixed name is no table entry"));
    }

    @Test
    @DisplayName("build and dist are anchored to module directories and a worker path stays recorded")
    void buildAndDistAreAnchored() {
        var state = SideStateFilter.filter(List.of("docs/build/local.cfg", "src/main/dist/seed.json",
                "module/build/classes", "subprojects/app-core/dist/app.js", "build/root.txt", "target/"),
                MODULES);

        assertAll("anchoring",
                () -> assertEqualsList(List.of("docs/build/local.cfg", "src/main/dist/seed.json"), state),
                () -> assertFalse(ArtifactPatternTable.matches("docs/build/local.cfg", MODULES),
                        "a build segment below a non-module directory is recorded"),
                () -> assertFalse(ArtifactPatternTable.matches("src/main/dist/seed.json", MODULES),
                        "a dist segment below src/main is recorded"),
                () -> assertTrue(ArtifactPatternTable.matches("module/build/classes", MODULES),
                        "build below a module directory is dropped"),
                () -> assertTrue(ArtifactPatternTable.matches("subprojects/app-core/dist/app.js", MODULES),
                        "dist below a nested module directory is dropped"),
                () -> assertTrue(ArtifactPatternTable.matches("build/root.txt", List.of()),
                        "build as the first segment is dropped without module facts"));
    }

    private static void assertEqualsList(List<String> expected, GateFacts.SideState state) {
        assertAll("recorded paths",
                () -> org.junit.jupiter.api.Assertions.assertEquals(expected, state.paths(),
                        "only the worker-created paths are recorded"),
                () -> org.junit.jupiter.api.Assertions.assertEquals(expected.size(), state.total(),
                        "the total counts the recorded paths"));
    }

    @Test
    @DisplayName("a file named target is recorded while a target directory is dropped, also capitalised")
    void targetFileAndCase() {
        var state = SideStateFilter.filter(List.of("target", "target/", "Target/", "Node_Modules/"), MODULES);

        assertAll("target and case",
                () -> assertFalse(ArtifactPatternTable.matches("target", MODULES),
                        "a file named target is no directory entry"),
                () -> assertTrue(ArtifactPatternTable.matches("target/", MODULES),
                        "target as a directory is dropped at any depth"),
                () -> assertFalse(ArtifactPatternTable.matches("Target/", MODULES),
                        "Target/ is a capitalised name, recorded by the case-sensitive match"),
                () -> assertFalse(ArtifactPatternTable.matches("Node_Modules/", MODULES),
                        "Node_Modules/ is a capitalised name, recorded by the case-sensitive match"),
                () -> assertEqualsList(List.of("Node_Modules", "Target", "target"), state));
    }

    @Test
    @DisplayName("the refused names tmp, out, bin, logs and coverage match no entry")
    @SuppressWarnings("java:S5778")
    // the parameterized-free loop keeps the refused-name contract list in one place
    void refusedNamesDoNotMatch() {
        for (String name : List.of("tmp", "out", "bin", "logs", "coverage")) {
            assertAll("refused name " + name,
                    () -> assertFalse(ArtifactPatternTable.matches(name + "/x", MODULES),
                            name + " at the start matches nothing"),
                    () -> assertFalse(ArtifactPatternTable.matches("module/" + name + "/x", MODULES),
                            name + " below a module matches nothing"));
        }
    }

    @Test
    @DisplayName("a worker-created fixture below an ignored path matches no entry")
    void workerFixtureIsNoEntry() {
        assertAll("the worker fixture",
                () -> assertFalse(ArtifactPatternTable.matches("src/test/resources/local.properties", MODULES),
                        "a test fixture is no build output"),
                () -> assertFalse(ArtifactPatternTable.matches("conf/application.yaml", MODULES),
                        "a worker configuration file is no build output"),
                () -> assertFalse(ArtifactPatternTable.matches("data/fixture.json", MODULES),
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
