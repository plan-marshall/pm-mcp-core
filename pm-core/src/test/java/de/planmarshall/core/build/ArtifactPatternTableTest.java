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

import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The compiled artifact pattern table of the gate's untracked side state (Job Runtime § Gate Honesty Verification, item
 * 5): every entry is pinned by a case derived from the table itself, so a new entry cannot be added without the test
 * covering it, and a worker-created file below a lookalike name is no build output.
 *
 * @since 0.1
 */
@DisplayName("The artifact pattern table")
class ArtifactPatternTableTest {

    static Stream<String> entries() {
        return ArtifactPatternTable.entries().stream();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("entries")
    @DisplayName("every entry names the files below it and no lookalike")
    void everyEntryMatches(String entry) {
        assertAll("the table entry " + entry,
                () -> assertTrue(ArtifactPatternTable.matches(entry + "/artifact.bin"),
                        "a file below the entry is build output"),
                () -> assertTrue(ArtifactPatternTable.matches("module/" + entry + "/"),
                        "a collapsed directory below a module matches"),
                () -> assertTrue(ArtifactPatternTable.matches(entry),
                        "the directory names itself"),
                () -> assertFalse(ArtifactPatternTable.matches("module/" + entry + "s/artifact.bin"),
                        "a longer name is no table entry"),
                () -> assertFalse(ArtifactPatternTable.matches(entry + "-like/artifact.bin"),
                        "a suffixed name is no table entry"));
    }

    @Test
    @DisplayName("a worker-created fixture below an ignored path matches no entry")
    void workerFixtureIsNoEntry() {
        assertAll("the worker fixture",
                () -> assertFalse(ArtifactPatternTable.matches("src/test/resources/local.properties"),
                        "a test fixture is no build output"),
                () -> assertFalse(ArtifactPatternTable.matches("conf/application.yaml"),
                        "a worker configuration file is no build output"),
                () -> assertFalse(ArtifactPatternTable.matches("data/fixture.json"),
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
