/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.unit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.unit.UnitNames.Accepted;
import de.planmarshall.workflow.unit.UnitNames.Kind;
import de.planmarshall.workflow.unit.UnitNames.Outcome;
import de.planmarshall.workflow.unit.UnitNames.Refused;

/**
 * The canonical unit-name grammar, the designable-set refusal and the path confinement of a unit name: malformed
 * names, names whose path leaves the target directory through a link and non-designable names (chat, the plan unit, a
 * new axis variant, a built-in recipe key) are refused before anything is touched, at the machine and the project
 * level for placing and removing; designable names pass.
 */
@EnableGeneratorController
@DisplayName("Unit names")
class UnitNamesTest {

    private static final Set<String> COMPILED_RECIPE_KEYS = Set.of("simplify-codebase", "lesson-cleanup");

    @TempDir
    Path temp;

    private Path machineBase;
    private Path projectRoot;

    @BeforeEach
    void createRoots() throws IOException {
        machineBase = Files.createDirectories(temp.resolve("machine"));
        projectRoot = Files.createDirectories(temp.resolve("project"));
    }

    private static Map<String, String> snapshot(Path root) throws IOException {
        var snapshot = new TreeMap<String, String>();
        if (!Files.exists(root)) {
            return snapshot;
        }
        try (Stream<Path> paths = Files.walk(root)) {
            paths.forEach(path -> {
                try {
                    var key = root.relativize(path).toString();
                    snapshot.put(key, Files.isRegularFile(path)
                            ? Files.readString(path, StandardCharsets.UTF_8)
                            : Files.isSymbolicLink(path) ? "link:" + Files.readSymbolicLink(path) : "dir");
                } catch (IOException exception) {
                    throw new IllegalStateException(exception);
                }
            });
        }
        return snapshot;
    }

    private Outcome place(UnitResolver.Level level, Kind kind, String name, String text) {
        return UnitNames.place(level, kind, name, text, machineBase, projectRoot, COMPILED_RECIPE_KEYS);
    }

    private Outcome remove(UnitResolver.Level level, Kind kind, String name) {
        return UnitNames.remove(level, kind, name, machineBase, projectRoot, COMPILED_RECIPE_KEYS);
    }

    private static Refused refusalOf(Outcome outcome) {
        return assertInstanceOf(Refused.class, outcome, "the outcome is a refusal");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"", "bad/name", "..", "../evil", "/absolute", "bad\\name", "bad..name", ".leading",
            "trailing.", "UPPER"})
    @DisplayName("a workflow name outside the state_id grammar is refused unit_name_invalid without touching files")
    void malformedWorkflowNames(String name) throws Exception {
        var before = snapshot(temp);

        assertAll(
                () -> assertEquals(UnitNames.UNIT_NAME_INVALID,
                        refusalOf(place(UnitResolver.Level.MACHINE, Kind.WORKFLOW, name, "text")).code(),
                        "the malformed machine workflow name is refused"),
                () -> assertEquals(UnitNames.UNIT_NAME_INVALID,
                        refusalOf(remove(UnitResolver.Level.MACHINE, Kind.WORKFLOW, name)).code(),
                        "the malformed machine removal is refused"),
                () -> assertEquals(UnitNames.UNIT_NAME_INVALID,
                        refusalOf(place(UnitResolver.Level.PROJECT, Kind.WORKFLOW, name, "text")).code(),
                        "the malformed project workflow name is refused"),
                () -> assertEquals(UnitNames.UNIT_NAME_INVALID,
                        refusalOf(remove(UnitResolver.Level.PROJECT, Kind.WORKFLOW, name)).code(),
                        "the malformed project removal is refused"),
                () -> assertEquals(before, snapshot(temp), "a refused name touches nothing"));
    }

    @Test
    @DisplayName("a workflow name of 65 characters and a malformed recipe key are refused unit_name_invalid")
    void overlongAndRecipeNames() throws Exception {
        var longName = "a".repeat(UnitNames.MAX_STATE_ID_LENGTH + 1);
        var before = snapshot(temp);

        assertAll(
                () -> assertEquals(UnitNames.UNIT_NAME_INVALID,
                        refusalOf(place(UnitResolver.Level.PROJECT, Kind.WORKFLOW, longName, "text")).code(),
                        "a 65-character workflow name is refused"),
                () -> assertEquals(UnitNames.UNIT_NAME_INVALID,
                        refusalOf(remove(UnitResolver.Level.MACHINE, Kind.WORKFLOW, longName)).code(),
                        "a 65-character removal is refused"),
                () -> assertEquals(UnitNames.UNIT_NAME_INVALID,
                        refusalOf(place(UnitResolver.Level.MACHINE, Kind.RECIPE, "bad/key", "text")).code(),
                        "a malformed recipe key is refused for placing"),
                () -> assertEquals(UnitNames.UNIT_NAME_INVALID,
                        refusalOf(remove(UnitResolver.Level.PROJECT, Kind.RECIPE, "trailing-")).code(),
                        "a malformed recipe key is refused for removing"),
                () -> assertEquals(before, snapshot(temp), "nothing is touched by a refused name"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"chat", "plan", "landing.draft", "method.other", "ask.other", "worker-task"})
    @DisplayName("a non-designable workflow name is refused unit_not_designable without touching files")
    void nonDesignableWorkflowNames(String name) throws Exception {
        var before = snapshot(temp);

        assertAll(
                () -> assertEquals(UnitNames.UNIT_NOT_DESIGNABLE,
                        refusalOf(place(UnitResolver.Level.MACHINE, Kind.WORKFLOW, name, "text")).code(),
                        "the non-designable machine workflow name is refused"),
                () -> assertEquals(UnitNames.UNIT_NOT_DESIGNABLE,
                        refusalOf(remove(UnitResolver.Level.MACHINE, Kind.WORKFLOW, name)).code(),
                        "the non-designable machine removal is refused"),
                () -> assertEquals(UnitNames.UNIT_NOT_DESIGNABLE,
                        refusalOf(place(UnitResolver.Level.PROJECT, Kind.WORKFLOW, name, "text")).code(),
                        "the non-designable project workflow name is refused"),
                () -> assertEquals(UnitNames.UNIT_NOT_DESIGNABLE,
                        refusalOf(remove(UnitResolver.Level.PROJECT, Kind.WORKFLOW, name)).code(),
                        "the non-designable project removal is refused"),
                () -> assertEquals(before, snapshot(temp), "a non-designable name touches nothing"));
    }

    @Test
    @DisplayName("a built-in recipe key is refused unit_not_designable at both levels, a project recipe key passes")
    void recipeKeyDesignability() throws Exception {
        var before = snapshot(temp);

        assertAll(
                () -> assertEquals(UnitNames.UNIT_NOT_DESIGNABLE,
                        refusalOf(place(UnitResolver.Level.MACHINE, Kind.RECIPE, "simplify-codebase", "text")).code(),
                        "a built-in recipe key is refused at machine level"),
                () -> assertEquals(UnitNames.UNIT_NOT_DESIGNABLE,
                        refusalOf(remove(UnitResolver.Level.PROJECT, Kind.RECIPE, "lesson-cleanup")).code(),
                        "a compiled recipe key is refused at project level"),
                () -> assertEquals(before, snapshot(temp), "a compiled recipe key touches nothing"));

        var placed = assertInstanceOf(Accepted.class,
                place(UnitResolver.Level.MACHINE, Kind.RECIPE, "project-recipe", "recipe workflow"),
                "a new machine recipe key is designable");
        var projectPlaced = assertInstanceOf(Accepted.class,
                place(UnitResolver.Level.PROJECT, Kind.RECIPE, "project-recipe", "project recipe workflow"),
                "a new project recipe key is designable");
        assertAll(
                () -> assertTrue(placed.file().endsWith(Path.of("recipes", "project-recipe.pmwf")),
                        "the machine recipe is placed under recipes"),
                () -> assertEquals("recipe workflow", Files.readString(placed.file(), StandardCharsets.UTF_8),
                        "the recipe workflow text is written"),
                () -> assertEquals(projectRoot.toRealPath().resolve(".marshall/recipes/project-recipe.pmwf"),
                        projectPlaced.file(), "the project recipe is placed under its directory"),
                () -> assertEquals("project recipe workflow",
                        Files.readString(projectPlaced.file(), StandardCharsets.UTF_8),
                        "the project recipe workflow text is written"),
                () -> assertInstanceOf(Accepted.class,
                        remove(UnitResolver.Level.MACHINE, Kind.RECIPE, "project-recipe"),
                        "the machine recipe is removed"),
                () -> assertInstanceOf(Accepted.class,
                        remove(UnitResolver.Level.PROJECT, Kind.RECIPE, "project-recipe"),
                        "the project recipe is removed"),
                () -> assertFalse(Files.exists(placed.file()), "the removed recipe file is gone"),
                () -> assertFalse(Files.exists(projectPlaced.file()), "the removed project recipe file is gone"));
    }

    @Test
    @DisplayName("a symlinked unit file that leaves the checkout through a link is refused for placing and removing")
    void symlinkedUnitFileLeavesCheckout() throws Exception {
        var outside = Files.createDirectories(temp.resolve("outside"));
        var outsideFile = Files.writeString(outside.resolve("evil.pmwf"), "outside content", StandardCharsets.UTF_8);
        var projectConfig = Files.createDirectories(projectRoot.resolve(".marshall/config"));
        Files.createSymbolicLink(projectConfig.resolve("replan.pmwf"), outsideFile);
        var machineWorkflows = Files.createDirectories(machineBase.resolve("workflows"));
        Files.createSymbolicLink(machineWorkflows.resolve("replan.pmwf"), outsideFile);
        var before = snapshot(temp);

        assertAll(
                () -> assertEquals(UnitNames.UNIT_NAME_INVALID,
                        refusalOf(place(UnitResolver.Level.PROJECT, Kind.WORKFLOW, "replan", "new text")).code(),
                        "the project linked path is refused for placing"),
                () -> assertEquals(UnitNames.UNIT_NAME_INVALID,
                        refusalOf(remove(UnitResolver.Level.PROJECT, Kind.WORKFLOW, "replan")).code(),
                        "the project linked path is refused for removing"),
                () -> assertEquals(UnitNames.UNIT_NAME_INVALID,
                        refusalOf(place(UnitResolver.Level.MACHINE, Kind.WORKFLOW, "replan", "new text")).code(),
                        "the machine linked path is refused for placing"),
                () -> assertEquals(UnitNames.UNIT_NAME_INVALID,
                        refusalOf(remove(UnitResolver.Level.MACHINE, Kind.WORKFLOW, "replan")).code(),
                        "the machine linked path is refused for removing"),
                () -> assertEquals("outside content", Files.readString(outsideFile, StandardCharsets.UTF_8),
                        "the linked outside file is untouched"),
                () -> assertEquals(before, snapshot(temp), "a refused linked path touches nothing"));
    }

    @Test
    @DisplayName("a symlinked .marshall, config or recipes directory that leaves the checkout or machine base is refused")
    void symlinkedDirectoriesLeaveRoots() throws Exception {
        var outside = Files.createDirectories(temp.resolve("outside"));
        var outsideFile = Files.writeString(outside.resolve("replan.pmwf"), "outside content", StandardCharsets.UTF_8);
        var outsideMachine = Files.createDirectories(temp.resolve("outside-machine"));
        Files.writeString(outsideMachine.resolve("replan.pmwf"), "outside content", StandardCharsets.UTF_8);

        var linkedMarshallProject = Files.createDirectories(temp.resolve("linked-marshall"));
        Files.createSymbolicLink(linkedMarshallProject.resolve(".marshall"), outside);
        var linkedConfigProject = Files.createDirectories(temp.resolve("linked-config"));
        Files.createDirectories(linkedConfigProject.resolve(".marshall"));
        Files.createSymbolicLink(linkedConfigProject.resolve(".marshall/config"), outside);
        var linkedWorkflowsBase = Files.createDirectories(temp.resolve("linked-workflows"));
        Files.createSymbolicLink(linkedWorkflowsBase.resolve("workflows"), outsideMachine);

        assertAll(
                () -> assertEquals(UnitNames.UNIT_NAME_INVALID,
                        refusalOf(UnitNames.place(UnitResolver.Level.PROJECT, Kind.WORKFLOW, "replan", "text",
                                machineBase, linkedMarshallProject, COMPILED_RECIPE_KEYS)).code(),
                        "a symlinked .marshall leaving the checkout is refused"),
                () -> assertEquals(UnitNames.UNIT_NAME_INVALID,
                        refusalOf(UnitNames.remove(UnitResolver.Level.PROJECT, Kind.WORKFLOW, "replan", machineBase,
                                linkedMarshallProject, COMPILED_RECIPE_KEYS)).code(),
                        "a symlinked .marshall is refused for removing"),
                () -> assertEquals(UnitNames.UNIT_NAME_INVALID,
                        refusalOf(UnitNames.place(UnitResolver.Level.PROJECT, Kind.WORKFLOW, "replan", "text",
                                machineBase, linkedConfigProject, COMPILED_RECIPE_KEYS)).code(),
                        "a symlinked config directory leaving the checkout is refused"),
                () -> assertEquals(UnitNames.UNIT_NAME_INVALID,
                        refusalOf(UnitNames.remove(UnitResolver.Level.MACHINE, Kind.WORKFLOW, "replan",
                                linkedWorkflowsBase, projectRoot, COMPILED_RECIPE_KEYS)).code(),
                        "a symlinked machine workflows directory is refused"),
                () -> assertEquals("outside content", Files.readString(outsideFile, StandardCharsets.UTF_8),
                        "the outside project file is untouched"),
                () -> assertEquals("outside content", Files.readString(outsideMachine.resolve("replan.pmwf"),
                                StandardCharsets.UTF_8),
                        "the outside machine file is untouched"));
    }

    @Test
    @DisplayName("a designable workflow name passes and maps to its canonical file at both levels")
    void designableWorkflowPasses() {
        var machine = assertInstanceOf(Accepted.class,
                place(UnitResolver.Level.MACHINE, Kind.WORKFLOW, "replan", "machine replan"),
                "the machine placement succeeds");
        var dotted = assertInstanceOf(Accepted.class,
                place(UnitResolver.Level.MACHINE, Kind.WORKFLOW, "git.commit_and_push", "machine commit"),
                "a dotted machine identifier is accepted");
        var project = assertInstanceOf(Accepted.class,
                place(UnitResolver.Level.PROJECT, Kind.WORKFLOW, "landing.pull-request", "project landing"),
                "the project placement succeeds");

        assertAll(
                () -> assertEquals(machineBase.toRealPath().resolve("workflows/replan.pmwf"), machine.file(),
                        "the machine unit lands under workflows"),
                () -> assertEquals(machineBase.toRealPath().resolve("workflows/git-commit-and-push.pmwf"),
                        dotted.file(), "the dotted unit id maps to its hyphenated file name"),
                () -> assertEquals(projectRoot.toRealPath().resolve(".marshall/config/landing-pull-request.pmwf"),
                        project.file(), "the project unit lands under .marshall/config"),
                () -> assertEquals("machine replan", Files.readString(machine.file(), StandardCharsets.UTF_8),
                        "the machine text is written"),
                () -> assertEquals("project landing", Files.readString(project.file(), StandardCharsets.UTF_8),
                        "the project text is written"),
                () -> assertInstanceOf(Accepted.class,
                        remove(UnitResolver.Level.MACHINE, Kind.WORKFLOW, "replan"),
                        "the machine unit is removed"),
                () -> assertInstanceOf(Accepted.class,
                        remove(UnitResolver.Level.MACHINE, Kind.WORKFLOW, "git.commit_and_push"),
                        "the dotted machine unit is removed"),
                () -> assertInstanceOf(Accepted.class,
                        remove(UnitResolver.Level.PROJECT, Kind.WORKFLOW, "landing.pull-request"),
                        "the project unit is removed"),
                () -> assertFalse(Files.exists(machine.file()), "the machine file is gone"),
                () -> assertFalse(Files.exists(dotted.file()), "the dotted machine file is gone"),
                () -> assertFalse(Files.exists(project.file()), "the project file is gone"));
    }

    @Test
    @DisplayName("a symbolic-link unit file inside the store is refused before placing or removing")
    void symlinkedUnitFileInsideStoreRefused() throws Exception {
        var projectConfig = Files.createDirectories(projectRoot.resolve(".marshall/config"));
        var target = Files.writeString(projectConfig.resolve("land.pmwf"), "land content",
                StandardCharsets.UTF_8);
        Files.createSymbolicLink(projectConfig.resolve("replan.pmwf"), target.getFileName());
        var before = snapshot(temp);

        assertAll(
                () -> assertEquals(UnitNames.UNIT_NAME_INVALID,
                        refusalOf(place(UnitResolver.Level.PROJECT, Kind.WORKFLOW, "replan", "new")).code(),
                        "placing through an in-store file link is refused"),
                () -> assertEquals(UnitNames.UNIT_NAME_INVALID,
                        refusalOf(remove(UnitResolver.Level.PROJECT, Kind.WORKFLOW, "replan")).code(),
                        "removing through an in-store file link is refused"),
                () -> assertEquals(before, snapshot(temp), "an in-store file link is untouched"));
    }

    @Test
    @DisplayName("a failed placement preserves the existing target and leaves no staging file")
    void failedPlacementPreservesTarget() throws Exception {
        var workflows = Files.createDirectories(machineBase.resolve("workflows"));
        var target = Files.createDirectories(workflows.resolve("replan.pmwf"));
        Files.writeString(target.resolve("marker"), "keep", StandardCharsets.UTF_8);

        var refused = refusalOf(place(UnitResolver.Level.MACHINE, Kind.WORKFLOW, "replan", "new text"));

        assertAll(
                () -> assertEquals(UnitNames.UNIT_STORE_IO_FAILED, refused.code(),
                        "the failed placement is a store I/O refusal"),
                () -> assertTrue(Files.isDirectory(target), "the existing target is preserved"),
                () -> assertEquals("keep", Files.readString(target.resolve("marker"), StandardCharsets.UTF_8),
                        "the existing target content survives"),
                () -> {
                    try (var listing = Files.list(workflows)) {
                        assertEquals(List.of(target), listing.toList(), "no staging file is left behind");
                    }
                });
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a staging failure preserves an existing regular unit file")
    void failedStagingPreservesExistingFile() throws Exception {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"),
                "POSIX file attributes are required");
        var workflows = Files.createDirectories(machineBase.resolve("workflows"));
        var existing = Files.writeString(workflows.resolve("replan.pmwf"), "old text", StandardCharsets.UTF_8);
        Files.setPosixFilePermissions(workflows, PosixFilePermissions.fromString("r-x------"));
        try {
            assumeFalse(Files.isWritable(workflows), "directory write permission is required for staging");
            var refused = refusalOf(place(UnitResolver.Level.MACHINE, Kind.WORKFLOW, "replan", "new text"));

            assertAll(
                    () -> assertEquals(UnitNames.UNIT_STORE_IO_FAILED, refused.code(),
                            "the staging failure is a store refusal"),
                    () -> assertEquals("old text", Files.readString(existing, StandardCharsets.UTF_8),
                            "the existing file survives the staging failure"));
        } finally {
            Files.setPosixFilePermissions(workflows, PosixFilePermissions.fromString("rwx------"));
        }
    }
}
