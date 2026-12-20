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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.dsl.ParseResult;
import de.planmarshall.workflow.dsl.WorkflowParser;
import de.planmarshall.workflow.dsl.WorkflowPrinter;
import de.planmarshall.workflow.unit.InstalledUnits.InstalledUnit;
import de.planmarshall.workflow.verify.InvariantFixtures;

/**
 * The installed units read model (Workflow DSL § Designing a Process): per designable unit the copy at each level of
 * the scope and the level in force, read from the {@link UnitResolver}; compiled-only units are not listed and the
 * machine view has no project level.
 */
@EnableGeneratorController
@DisplayName("Installed units")
class InstalledUnitsTest {

    private static final String REPLAN_FILE = InvariantFixtures.REPLAN_FILE;

    private static WorkflowDefinition replanCopy(String description) {
        var source = InvariantFixtures.read(REPLAN_FILE).replace(
                "description: A unit written for the invariant and unit-loader tests.",
                "description: " + description);
        var parsed = WorkflowParser.parse(REPLAN_FILE, source, UnitOrigin.PROJECT);
        return assertInstanceOf(ParseResult.Parsed.class, parsed, "the re-planning fixture copy parses")
                .definition();
    }

    private static UnitResolver resolver(Map<String, WorkflowDefinition> machine,
            Map<String, WorkflowDefinition> project) {
        return assertInstanceOf(UnitResolver.Accepted.class, UnitResolver.of(UnitFixtures.defaultUnits(),
                        UnitLoadResult.verified(machine), UnitLoadResult.verified(project)),
                "the fixture levels build a resolver").resolver();
    }

    private static InstalledUnit row(InstalledUnits.View view, String unit) {
        return view.find(unit).orElseThrow(() -> new AssertionError("the view holds no row for " + unit));
    }

    @Test
    @DisplayName("a copy at one level (compiled) yields its row and the compiled level in force")
    void oneLevelCompiledOnly() {
        var resolver = resolver(Map.of(), Map.of());
        var view = InstalledUnits.project(resolver);
        var replan = row(view, "replan");

        assertAll(
                () -> assertEquals(UnitResolver.Level.COMPILED, replan.inForce(),
                        "the compiled copy is in force when no other level holds one"),
                () -> assertTrue(replan.hasCopyAt(UnitResolver.Level.COMPILED),
                        "the compiled level holds a copy"),
                () -> assertFalse(replan.hasCopyAt(UnitResolver.Level.MACHINE),
                        "the machine level holds no copy"),
                () -> assertFalse(replan.hasCopyAt(UnitResolver.Level.PROJECT),
                        "the project level holds no copy"),
                () -> assertTrue(replan.copyAt(UnitResolver.Level.COMPILED).isPresent(),
                        "the compiled copy carries its text and digest"),
                () -> assertEquals(64, replan.copyAt(UnitResolver.Level.COMPILED).orElseThrow().digest().length(),
                        "the copy digest is a SHA-256 hex string"));
    }

    @Test
    @DisplayName("a copy at two levels (machine and compiled) yields both rows and the machine level in force")
    void twoLevelsMachineAndCompiled() {
        var machineCopy = replanCopy("the machine copy of replan");
        var resolver = resolver(Map.of("replan", machineCopy), Map.of());
        var view = InstalledUnits.project(resolver);
        var replan = row(view, "replan");

        assertAll(
                () -> assertEquals(UnitResolver.Level.MACHINE, replan.inForce(),
                        "the machine copy wins over the compiled copy"),
                () -> assertTrue(replan.hasCopyAt(UnitResolver.Level.MACHINE), "the machine level holds a copy"),
                () -> assertTrue(replan.hasCopyAt(UnitResolver.Level.COMPILED),
                        "the compiled level holds a copy"),
                () -> assertFalse(replan.hasCopyAt(UnitResolver.Level.PROJECT), "the project level holds no copy"),
                () -> assertEquals(WorkflowPrinter.print(machineCopy),
                        replan.copyAt(UnitResolver.Level.MACHINE).orElseThrow().text(),
                        "the machine row carries the machine copy's text"),
                () -> assertEquals(resolver.resolvedAt(UnitResolver.Level.MACHINE).get("replan").digest(),
                        replan.copyAt(UnitResolver.Level.MACHINE).orElseThrow().digest(),
                        "the machine digest is the resolver digest the header records"));
    }

    @Test
    @DisplayName("a copy at three levels yields every row and the project level in force")
    void threeLevelsProjectMachineCompiled() {
        var machineCopy = replanCopy("the machine copy of replan");
        var projectCopy = replanCopy("the project copy of replan");
        var resolver = resolver(Map.of("replan", machineCopy), Map.of("replan", projectCopy));
        var view = InstalledUnits.project(resolver);
        var replan = row(view, "replan");

        assertAll(
                () -> assertEquals(UnitResolver.Level.PROJECT, replan.inForce(),
                        "the project copy wins over machine and compiled"),
                () -> assertTrue(replan.hasCopyAt(UnitResolver.Level.PROJECT), "the project row exists"),
                () -> assertTrue(replan.hasCopyAt(UnitResolver.Level.MACHINE), "the machine row exists"),
                () -> assertTrue(replan.hasCopyAt(UnitResolver.Level.COMPILED), "the compiled row exists"),
                () -> assertEquals(WorkflowPrinter.print(projectCopy),
                        replan.copyAt(UnitResolver.Level.PROJECT).orElseThrow().text(),
                        "the project row carries its own text"),
                () -> assertEquals(WorkflowPrinter.print(machineCopy),
                        replan.copyAt(UnitResolver.Level.MACHINE).orElseThrow().text(),
                        "the machine row carries its own text"),
                () -> assertNotEquals(replan.copyAt(UnitResolver.Level.PROJECT).orElseThrow().digest(),
                        replan.copyAt(UnitResolver.Level.MACHINE).orElseThrow().digest(),
                        "distinct copies have distinct digests"),
                () -> assertEquals(resolver.resolvedAt(UnitResolver.Level.PROJECT).get("replan").digest(),
                        replan.copyAt(UnitResolver.Level.PROJECT).orElseThrow().digest(),
                        "the project digest is the resolver digest the header records"),
                () -> assertEquals(resolver.resolve("replan").orElseThrow().reference().digest(),
                        replan.copyAt(UnitResolver.Level.PROJECT).orElseThrow().digest(),
                        "the installed digest equals the header reference digest"));
    }

    @Test
    @DisplayName("a compiled-only unit is not listed and the machine scope carries no project row")
    void compiledOnlyExcludedAndMachineScopeHasNoProjectLevel() {
        var machineCopy = replanCopy("the machine copy of replan");
        var projectCopy = replanCopy("the project copy of replan");
        var resolver = resolver(Map.of("replan", machineCopy), Map.of("replan", projectCopy));
        var project = InstalledUnits.project(resolver);
        var machine = InstalledUnits.machine(resolver);
        var machineReplan = row(machine, "replan");

        assertAll(
                () -> assertFalse(project.find("plan").isPresent(),
                        "the compiled-only plan unit is not a designable row"),
                () -> assertFalse(project.find("chat").isPresent(),
                        "the compiled-only chat unit is not a designable row"),
                () -> assertTrue(project.unitIds().stream().noneMatch("plan"::equals),
                        "the project view lists no compiled-only unit"),
                () -> assertEquals(UnitResolver.Level.MACHINE, machineReplan.inForce(),
                        "the machine scope resolves the machine copy"),
                () -> assertTrue(machineReplan.hasCopyAt(UnitResolver.Level.MACHINE),
                        "the machine view carries its machine copy"),
                () -> assertTrue(machineReplan.hasCopyAt(UnitResolver.Level.COMPILED),
                        "the machine view carries the compiled copy"),
                () -> assertFalse(machineReplan.hasCopyAt(UnitResolver.Level.PROJECT),
                        "the machine view carries no project copy"),
                () -> assertTrue(machine.unitIds().stream().noneMatch(unit ->
                                !resolver.resolvedAt(UnitResolver.Level.MACHINE).containsKey(unit)
                                        && !resolver.resolvedAt(UnitResolver.Level.COMPILED).containsKey(unit)),
                        "the machine view lists only machine or compiled units"));
    }

    @Test
    @DisplayName("a designable recipe workflow is a row when its recipe key is supplied")
    void recipeKeysIncludedWhenDesignable() {
        var recipe = replanCopy("the machine recipe workflow");
        var resolver = resolver(Map.of("project-recipe", recipe), Map.of());
        var unitOnly = InstalledUnits.project(resolver);
        var withRecipe = InstalledUnits.project(resolver, Set.of("project-recipe"));
        var machineRecipe = InstalledUnits.machine(resolver, Set.of("project-recipe"));

        assertAll(
                () -> assertFalse(unitOnly.find("project-recipe").isPresent(),
                        "a recipe key is no designable unit id by itself"),
                () -> assertTrue(withRecipe.find("project-recipe").isPresent(),
                        "a supplied designable recipe key is a project row"),
                () -> assertEquals(UnitResolver.Level.MACHINE,
                        row(withRecipe, "project-recipe").inForce(),
                        "the machine recipe copy is in force"),
                () -> assertEquals(WorkflowPrinter.print(recipe),
                        row(withRecipe, "project-recipe").copyAt(UnitResolver.Level.MACHINE).orElseThrow().text(),
                        "the recipe row carries its machine text"),
                () -> assertTrue(machineRecipe.find("project-recipe").isPresent(),
                        "a supplied designable recipe key is a machine row"));
    }

    @Test
    @DisplayName("refuses a null copy before freezing the copies map")
    void refusesNullCopy() {
        var copies = new LinkedHashMap<UnitResolver.Level, InstalledUnits.Copy>();
        copies.put(UnitResolver.Level.MACHINE, null);

        var refused = assertThrows(NullPointerException.class,
                () -> new InstalledUnit("replan", copies, UnitResolver.Level.MACHINE),
                "a null copy is refused by the constructor");

        assertTrue(refused.getMessage().contains("copy"), "the refusal names the null copy");
    }
}
