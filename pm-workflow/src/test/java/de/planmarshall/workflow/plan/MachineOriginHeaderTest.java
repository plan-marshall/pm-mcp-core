/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.dsl.WorkflowPrinter;
import de.planmarshall.workflow.plan.CompositionEvent;
import de.planmarshall.workflow.plan.CompositionResult;
import de.planmarshall.workflow.plan.InstancePosition;
import de.planmarshall.workflow.unit.UnitLoadResult;
import de.planmarshall.workflow.unit.UnitResolver;

/**
 * The unit level in the instance header: a template from the machine level is composed with {@code origin: machine}
 * and the header round-trips that origin through its canonical JSON codec.
 */
@DisplayName("Machine origin in the instance header")
class MachineOriginHeaderTest {

    @Test
    @DisplayName("a machine-level template composes origin machine and the header round-trips")
    void machineOriginRoundTrip() {
        var base = PlanFixtures.start(PlanFixtures.facts().build());
        var machineReference = new UnitReference("plan", PlanFixtures.TEMPLATE_FILE,
                base.templates().getFirst().digest(), UnitOrigin.MACHINE);
        var request = new CompositionRequest(base.planId(), base.event(), base.template(), List.of(machineReference),
                base.subUnits(), base.facts(), base.configHash(), base.providersDigest(), base.waivers(),
                base.position(), base.previous(), base.verificationSteps(), base.finalizeSteps());
        var instance = assertInstanceOf(CompositionResult.Composed.class,
                PlanFixtures.composer().compose(request), "the machine template composes a version").instance();
        var header = instance.header();
        var json = HeaderJson.write(header);

        assertAll(
                () -> assertTrue(json.contains("\"origin\":\"machine\""), "the header writes origin machine"),
                () -> assertEquals(UnitOrigin.MACHINE, header.inputs().templates().getFirst().origin(),
                        "the plan template carries the machine origin"),
                () -> assertEquals(header, HeaderJson.read(json), "the header round-trips through its codec"),
                () -> assertEquals(List.of(), HeaderSchemaCheck.check(header),
                        "the header passes the schema check"));
    }

    private static UnitResolver resolver(Map<String, WorkflowDefinition> compiled,
            Map<String, WorkflowDefinition> machine, Map<String, WorkflowDefinition> project) {
        return assertInstanceOf(UnitResolver.Accepted.class, UnitResolver.of(compiled,
                UnitLoadResult.verified(machine), UnitLoadResult.verified(project)), "the fixture levels verify").resolver();
    }

    @Test
    @DisplayName("the composition resolves a unit through the project, machine and compiled levels")
    void compositionResolvesByLevel() {
        var base = PlanFixtures.perLaneRequest(CompositionEvent.START, PlanFixtures.facts().build(), null,
                InstancePosition.at("init.ready"));
        var compiled = new LinkedHashMap<String, WorkflowDefinition>();
        compiled.put(base.template().id(), base.template());
        base.subUnits().forEach(subUnit -> compiled.put(subUnit.definition().id(), subUnit.definition()));
        var unit = compiled.get("phase-execute");
        var machineUnit = PlanFixtures.parse("phase-execute.pmwf",
                WorkflowPrinter.print(unit).replace("description: A phase call target written for the composer tests.",
                        "description: The machine copy of the phase write test."),
                UnitOrigin.MACHINE);
        var projectUnit = PlanFixtures.parse("phase-execute.pmwf",
                WorkflowPrinter.print(unit).replace("description: A phase call target written for the composer tests.",
                        "description: The project copy of the phase write test."),
                UnitOrigin.PROJECT);
        var machineUnits = new LinkedHashMap<String, WorkflowDefinition>();
        machineUnits.put(base.template().id(), base.template());
        machineUnits.put("phase-execute", machineUnit);
        var projectUnits = new LinkedHashMap<String, WorkflowDefinition>();
        projectUnits.put(base.template().id(), base.template());
        projectUnits.put("phase-execute", projectUnit);

        var projectResolver = resolver(compiled, machineUnits, projectUnits);
        var machineResolver = resolver(compiled, machineUnits, Map.of());
        var fallbackResolver = resolver(compiled, Map.of(), Map.of());
        var project = composed(PlanFixtures.perLaneComposer().compose(base, projectResolver));
        var machine = composed(PlanFixtures.perLaneComposer().compose(base, machineResolver));
        var fallback = composed(PlanFixtures.perLaneComposer().compose(base, fallbackResolver));

        assertAll(
                () -> assertEquals(UnitOrigin.PROJECT, origin(project, "phase-execute"),
                        "the project copy wins in the composition"),
                () -> assertEquals(UnitOrigin.MACHINE, origin(machine, "phase-execute"),
                        "without a project copy the machine copy composes"),
                () -> assertEquals(UnitOrigin.DEFAULT, origin(fallback, "phase-execute"),
                        "without a machine copy the compiled unit composes"),
                () -> assertEquals("The project copy of the phase write test.",
                        composedUnit(project, "phase-execute").definition().frontmatter().description(),
                        "the project unit composes from the project level"),
                () -> assertEquals("The machine copy of the phase write test.",
                        composedUnit(machine, "phase-execute").definition().frontmatter().description(),
                        "the machine unit composes from the machine level"),
                () -> assertEquals("A phase call target written for the composer tests.",
                        composedUnit(fallback, "phase-execute").definition().frontmatter().description(),
                        "the compiled unit composes from the compiled level"),
                () -> assertEquals(UnitOrigin.PROJECT, origin(project, "plan"),
                        "the project plan template carries the project origin"),
                () -> assertEquals(UnitOrigin.MACHINE, origin(machine, "plan"),
                        "the machine plan template carries the machine origin"),
                () -> assertEquals(UnitOrigin.DEFAULT, origin(fallback, "plan"),
                        "the compiled plan template carries the default origin"));
    }

    private static PlanInstance composed(CompositionResult result) {
        if (result instanceof CompositionResult.Refused refused) {
            throw new AssertionError("composition refused: " + String.join(" | ", refused.violations()));
        }
        return assertInstanceOf(CompositionResult.Composed.class, result,
                "the composition with resolved units keeps its invariants").instance();
    }

    private static ComposedUnit composedUnit(PlanInstance instance, String unit) {
        return instance.composed(unit).orElseThrow(() -> new AssertionError("no composed file for " + unit));
    }

    private static UnitReference reference(PlanInstance instance, String unit) {
        return instance.header().inputs().templates().stream().filter(reference -> unit.equals(reference.unit()))
                .findFirst().orElseThrow(() -> new AssertionError("no template reference for " + unit));
    }

    private static UnitOrigin origin(PlanInstance instance, String unit) {
        return reference(instance, unit).origin();
    }
}
