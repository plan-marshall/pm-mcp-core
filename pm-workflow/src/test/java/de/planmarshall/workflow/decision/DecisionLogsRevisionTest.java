/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.decision;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Optional;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The revision of a project's decision logs: a value that differs whenever a log was appended to, added or removed,
 * read from the file attributes alone, so a reader that kept the logs knows whether to read them again.
 */
@EnableGeneratorController
@DisplayName("Decision logs revision")
class DecisionLogsRevisionTest {

    // The project id is a fixture value; the directories are the layout of the per-project machine store.
    private static final String PROJECT = "project-a";

    @TempDir
    Path base;

    private Path log(String scopeDirectory) {
        return base.resolve("projects").resolve(PROJECT).resolve(scopeDirectory).resolve("decision-log.jsonl");
    }

    private void append(String scopeDirectory) throws IOException {
        var file = log(scopeDirectory);
        Files.createDirectories(file.getParent());
        Files.writeString(file, CoreGenerators.lowerCaseWords(5, 20).next() + "\n", UTF_8, StandardOpenOption.CREATE,
                StandardOpenOption.APPEND);
    }

    @ParameterizedTest
    @DisplayName("an append to a log of any scope changes the revision")
    @ValueSource(strings = {"workspace", "plans/plan-a", "archive/plan-b", "epics/epic-c"})
    void appendChangesTheRevision(String scopeDirectory) throws Exception {
        var logs = DecisionLogs.project(base, PROJECT);
        append(scopeDirectory);
        var before = logs.revision();
        var again = logs.revision();

        append(scopeDirectory);
        var after = logs.revision();

        assertAll("the revision around an append",
                () -> assertTrue(before.isPresent(), "a readable project has a revision"),
                () -> assertEquals(before, again, "an unchanged log keeps the revision"),
                () -> assertNotEquals(before, after, "an appended log changes the revision"));
    }

    @Test
    @DisplayName("a new log and a removed log change the revision, and a project without logs has one")
    void addedAndRemovedLogsChangeTheRevision() throws Exception {
        var logs = DecisionLogs.project(base, PROJECT);
        var empty = logs.revision();
        append("plans/plan-a");
        var one = logs.revision();
        append("plans/plan-b");
        var two = logs.revision();
        Files.delete(log("plans/plan-b"));
        Files.createFile(log("plans/plan-b").getParent().resolveSibling("a-file"));
        var removed = logs.revision();

        assertAll("the revision around added and removed logs",
                () -> assertTrue(empty.isPresent(), "a project without logs has a revision"),
                () -> assertNotEquals(empty, one, "the first log changes the revision"),
                () -> assertNotEquals(one, two, "a second log changes the revision"),
                () -> assertNotEquals(two, removed, "a removed log changes the revision"));
    }

    @ParameterizedTest
    @DisplayName("a directory whose name is no identifier is passed over by the revision and by the logs")
    // A name with a period is outside the identifier grammar of the stores.
    @ValueSource(strings = {"plans/plan-x.bak", "archive/plan-x.bak", "epics/epic-x.bak"})
    void strayDirectoryIsPassedOver(String scopeDirectory) throws Exception {
        var logs = DecisionLogs.project(base, PROJECT);
        var before = logs.revision();
        append(scopeDirectory);

        assertAll("a project with a stray directory",
                () -> assertTrue(before.isPresent(), "a project without logs has a revision"),
                () -> assertEquals(before, logs.revision(), "a stray directory changes no revision"),
                () -> assertEquals(List.of(), logs.logs(), "a stray directory holds no log"));
    }

    @ParameterizedTest
    @DisplayName("a directory that cannot be listed is named, the others are read, and the project has no revision")
    // The scope of the entry is the contract of the answer's not-searched list.
    @CsvSource({"plans, plan", "archive, archive", "epics, epic"})
    void unlistableDirectoryIsNamed(String directory, String prefix) throws Exception {
        append("workspace");
        var link = base.resolve("projects").resolve(PROJECT).resolve(directory);
        Files.createSymbolicLink(link, link);
        var logs = DecisionLogs.project(base, PROJECT);

        assertAll("a directory whose listing fails",
                () -> assertEquals(List.of("workspace", prefix + ":<unreadable>"),
                        logs.logs().stream().map(DecisionLogs.Log::scope).toList(), "the directory is named"),
                () -> assertEquals(Optional.empty(), logs.revision(), "the project has no revision"));
    }

    @Test
    @DisplayName("a store directory that is a file is no log, and a fixed port cannot tell")
    void directoriesThatAreNoDirectory() throws Exception {
        Files.createDirectories(base.resolve("projects").resolve(PROJECT));
        Files.createFile(base.resolve("projects").resolve(PROJECT).resolve("plans"));

        assertAll("ports that hold no listing",
                () -> assertTrue(DecisionLogs.project(base, PROJECT).revision().isPresent(),
                        "a file in place of a directory holds no log"),
                () -> assertEquals(Optional.empty(), DecisionLogs.of().revision(),
                        "a fixed port answers no revision"));
    }
}
