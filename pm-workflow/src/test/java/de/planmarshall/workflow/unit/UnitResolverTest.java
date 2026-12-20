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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.MachineUnitStore;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;
import de.planmarshall.workflow.verify.InvariantFixtures;

/**
 * The level resolution of the units: a project copy over a machine copy over the compiled default, only an absent copy
 * deferring, the resolution in the loader and in the prepared composition reference, and the configuration rows with
 * the level in force.
 */
@EnableGeneratorController
@DisplayName("UnitResolver")
class UnitResolverTest {

    @TempDir
    Path temp;

    private Path project;

    private Path machineBase;

    private String projectId;

    private Object seed;

    @BeforeEach
    void setUp() throws IOException {
        seed = UnitFixtures.reseed();
        project = Files.createDirectories(temp.toRealPath().resolve("project"));
        machineBase = Files.createDirectories(temp.toRealPath().resolve("machine"));
        projectId = WorkflowGenerators.identifiers(4, 12).next();
    }

    private String personAuthored(String file) {
        return InvariantFixtures.read(file).replace("\nauthor: " + UnitFixtures.DEFAULT_AUTHOR + "\n",
                "\n" + UnitFixtures.projectAuthorLine(seed) + "\n");
    }

    private void writeProject(String file) throws IOException {
        var config = Files.createDirectories(project.resolve(ProjectUnitLoader.CONFIG_DIRECTORY));
        Files.writeString(config.resolve(file), personAuthored(file), StandardCharsets.UTF_8);
    }

    private void writeMachine(String file) throws IOException {
        var workflows = Files.createDirectories(machineBase.resolve(MachineUnitStore.DIRECTORY));
        Files.writeString(workflows.resolve(file), personAuthored(file), StandardCharsets.UTF_8);
    }

    private UnitLoadResult projectLoad() {
        return UnitFixtures.projectLoader().load(projectId, UnitFixtures.roots(project), List.of(), Set.of());
    }

    private UnitLoadResult machineLoad() {
        return new MachineUnitLoader(UnitFixtures.context(), UnitFixtures.defaultUnits(),
                InvariantFixtures.defaultRoster(), UnitFixtures.UNIT_FILES, new MachineUnitStore(machineBase)).load();
    }

    private UnitResolver resolver() {
        var projectResult = projectLoad();
        var machineResult = machineLoad();
        assertAll(
                () -> assertTrue(projectResult.isVerified(), "the project load is verified"),
                () -> assertTrue(machineResult.isVerified(), "the machine load is verified"));
        return assertInstanceOf(UnitResolver.Accepted.class,
                UnitResolver.of(UnitFixtures.defaultUnits(), machineResult, projectResult),
                "the verified loads build a resolver").resolver();
    }

    @Test
    @DisplayName("the project loader verifies against the machine units of the next level")
    void projectLoaderWithMachineUnits() throws Exception {
        writeMachine(InvariantFixtures.REPLAN_FILE);
        var machine = machineLoad();
        var result = new ProjectUnitLoader(UnitFixtures.context(), UnitFixtures.defaultUnits(),
                InvariantFixtures.defaultRoster(), UnitFixtures.UNIT_FILES, machine)
                .load(projectId, UnitFixtures.roots(project), List.of(), Set.of());

        assertAll(
                () -> assertTrue(machine.isVerified(), "the machine fixture loads verified"),
                () -> assertTrue(result.isVerified(), "the project load with machine units is verified"),
                () -> assertEquals(0, result.units().size(), "no project copy stands in for the machine copy"));
    }

    @Test
    @DisplayName("resolves project over machine over compiled and returns on removing a copy")
    void precedenceAndFallback() throws Exception {
        writeProject(InvariantFixtures.REPLAN_FILE);
        writeMachine(InvariantFixtures.REPLAN_FILE);

        var projectWins = resolver().resolve("replan").orElseThrow();
        Files.delete(project.resolve(ProjectUnitLoader.CONFIG_DIRECTORY + InvariantFixtures.REPLAN_FILE));
        var machineWins = resolver().resolve("replan").orElseThrow();
        Files.delete(machineBase.resolve(MachineUnitStore.DIRECTORY).resolve(InvariantFixtures.REPLAN_FILE));
        var compiled = resolver().resolve("replan").orElseThrow();

        assertAll(
                () -> assertEquals(UnitResolver.Level.PROJECT, projectWins.level(),
                        "the project copy wins over the machine and compiled"),
                () -> assertEquals(UnitOrigin.PROJECT, projectWins.unit().origin(),
                        "the project copy carries the project origin"),
                () -> assertEquals(UnitResolver.Level.MACHINE, machineWins.level(),
                        "removing the project copy falls back to the machine copy"),
                () -> assertEquals(UnitOrigin.MACHINE, machineWins.unit().origin(),
                        "the machine copy carries the machine origin"),
                () -> assertEquals(UnitOrigin.MACHINE, machineWins.reference().origin(),
                        "the composition reference carries the machine origin"),
                () -> assertEquals(UnitResolver.Level.COMPILED, compiled.level(),
                        "removing the machine copy falls back to compiled"),
                () -> assertEquals(UnitOrigin.DEFAULT, compiled.unit().origin(),
                        "the compiled unit carries the default origin"));
    }

    @Test
    @DisplayName("loads a project without config units clean and resolves every unit to machine or compiled")
    void projectWithoutConfigLoadsClean() throws Exception {
        writeMachine(InvariantFixtures.REPLAN_FILE);

        var projectResult = projectLoad();
        var resolver = resolver();

        assertAll(
                () -> assertTrue(projectResult.isVerified(), "a project with no config units loads clean"),
                () -> assertEquals(0, projectResult.units().size(), "the project result holds no unit"),
                () -> assertTrue(resolver.resolve("replan").isPresent(), "the machine-copied unit resolves"),
                () -> assertEquals(UnitResolver.Level.MACHINE, resolver.resolve("replan").orElseThrow().level(),
                        "the machine copy is in force for replan"),
                () -> assertEquals(UnitResolver.Level.COMPILED,
                        resolver.resolve("adjudicate.decisions").orElseThrow().level(),
                        "a unit without machine copy resolves to compiled"));
    }

    @Test
    @DisplayName("publishes the resolved units with the level in force")
    void publishesConfigUnits() throws Exception {
        writeProject(InvariantFixtures.REPLAN_FILE);
        writeMachine(InvariantFixtures.GIT_FILE);
        var resolver = resolver();
        var rows = resolver.configUnits();

        assertAll(
                () -> assertEquals("project", rows.stream().filter(row -> "replan".equals(row.unit()))
                        .findFirst().orElseThrow().origin(), "the replan row names the project level"),
                () -> assertEquals("machine", rows.stream().filter(row -> "git.commit_and_push".equals(row.unit()))
                        .findFirst().orElseThrow().origin(), "the git row names the machine level"),
                () -> assertEquals("default", rows.stream()
                                .filter(row -> "adjudicate.decisions".equals(row.unit())).findFirst().orElseThrow().origin(),
                        "a compiled unit row names the default level"),
                () -> assertTrue(rows.stream().allMatch(row -> row.digest().length() == 64),
                        "every published unit row carries its SHA-256 digest"),
                () -> assertTrue(resolver.resolved().containsKey("replan"),
                        "the resolved map names every resolved unit"));
    }

    @Test
    @DisplayName("refuses a refused project load as a typed value and a null unit identifier")
    void refusesRefusedProjectLoadAndNullId() throws Exception {
        writeMachine(InvariantFixtures.REPLAN_FILE);
        var config = Files.createDirectories(project.resolve(ProjectUnitLoader.CONFIG_DIRECTORY));
        var projectFile = config.resolve(InvariantFixtures.REPLAN_FILE);
        Files.writeString(projectFile, "not a workflow", StandardCharsets.UTF_8);
        var projectResult = projectLoad();
        var machineResult = machineLoad();
        var compiled = UnitFixtures.defaultUnits();
        var projectRefusal = assertInstanceOf(UnitResolver.Refused.class,
                UnitResolver.of(compiled, machineResult, projectResult),
                "a refused project load is a typed refusal");
        Files.delete(projectFile);
        var verifiedProject = projectLoad();
        var resolved = assertInstanceOf(UnitResolver.Accepted.class,
                UnitResolver.of(compiled, machineResult, verifiedProject),
                "the verified loads build a resolver").resolver();
        var nullIdUnits = new HashMap<String, WorkflowDefinition>();
        nullIdUnits.put(null, compiled.values().iterator().next());
        var empty = Map.<String, WorkflowDefinition>of();
        var verifiedEmpty = UnitLoadResult.verified(empty);
        var nullIdRefusal = assertThrows(NullPointerException.class,
                () -> UnitResolver.of(nullIdUnits, verifiedEmpty, verifiedEmpty),
                "a null unit identifier is refused by the resolver");

        assertAll(
                () -> assertEquals(UnitResolver.Level.PROJECT, projectRefusal.level(),
                        "the typed refusal names the project level"),
                () -> assertTrue(projectRefusal.refusal().file().contains("replan.pmwf"),
                        "the typed refusal names the refused file"),
                () -> assertTrue(nullIdRefusal.getMessage().contains("unit id"),
                        "the null identifier refusal names the identifier"),
                () -> assertEquals(UnitResolver.Level.MACHINE,
                        resolved.resolve("replan").orElseThrow().level(),
                        "the verified resolver resolves the machine copy"));
    }

    @Test
    @DisplayName("a refused machine load refuses every project load and never falls back to compiled")
    void refusedMachineLoadRefusesProject() throws Exception {
        writeMachine(InvariantFixtures.REPLAN_FILE);
        var workflows = Files.createDirectories(machineBase.resolve(MachineUnitStore.DIRECTORY));
        Files.writeString(workflows.resolve(InvariantFixtures.REPLAN_FILE), "not a workflow", StandardCharsets.UTF_8);
        var machine = machineLoad();
        var loader = new ProjectUnitLoader(UnitFixtures.context(), UnitFixtures.defaultUnits(),
                InvariantFixtures.defaultRoster(), UnitFixtures.UNIT_FILES, machine);

        var result = loader.load(projectId, UnitFixtures.roots(project), List.of(), Set.of());

        assertAll(
                () -> assertFalse(machine.isVerified(), "the machine fixture load is refused"),
                () -> assertFalse(result.isVerified(), "the project load with a refused machine level is refused"),
                () -> assertEquals(machine.findings(), result.findings(),
                        "the project load carries the machine refusal unchanged"));
    }
}
