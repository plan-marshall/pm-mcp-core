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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Future;
import java.util.regex.Pattern;
import java.util.stream.Collectors;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.spi.ScopeEnd;
import de.planmarshall.workflow.plan.PlanSettingsChange;
import de.planmarshall.workflow.task.PlanActivityActs;
import de.planmarshall.workflow.task.PlanEndActs;

/**
 * Task 6 of the work package {@code plan-and-epic-control} (State Catalogue § Operator Flows That Are Not Workflow
 * Units): no act of the package is a workflow state, no step name the section maps from {@code plan.actions} to
 * {@code plan.inform-epic} is a state of a unit, and each act answers synchronously with a closed answer type, never
 * an asynchronous handle; the routes and the endpoints are owed to {@code plan-marshall-mcp}.
 */
@DisplayName("Operator flows are not workflow states")
class OperatorFlowsAreNotWorkflowStatesTest {

    private static final Path SPECIFICATION =
            Path.of("../doc/specification/state-catalogue/01-conventions-generic-conditions.adoc");

    private static final Pattern STEP_NAME = Pattern.compile("`([^`]+)`");

    private static List<String> planOperatorSteps() throws IOException {
        var row = Files.readAllLines(SPECIFICATION).stream()
                .filter(line -> line.startsWith("|`plan.actions`"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("the plan operator-flows row is absent"));
        return STEP_NAME.matcher(row).results().map(match -> match.group(1)).toList();
    }

    @Test
    @DisplayName("no step name the section maps from plan.actions to plan.inform-epic is a state of a unit")
    void planOperatorStepsAreNoUnitStates() throws Exception {
        // contract: the step names the State Catalogue maps as operator acts, none a workflow state
        var steps = planOperatorSteps();
        var states = UnitFixtures.defaultUnits().values().stream()
                .flatMap(unit -> unit.states().keySet().stream())
                .collect(Collectors.toSet());

        assertAll(
                () -> assertFalse(steps.isEmpty(), "the mapped step names are read from the section"),
                () -> assertTrue(steps.contains("plan.actions"), "the first mapped step is present"),
                () -> assertTrue(steps.contains("plan.inform-epic"), "the last mapped step is present"),
                () -> assertFalse(states.isEmpty(), "the fixture units declare states"),
                () -> assertTrue(steps.stream().noneMatch(states::contains),
                        "no mapped operator step is a state of a unit"));
    }

    @Test
    @DisplayName("each act answers synchronously with a closed resource answer, never an asynchronous handle")
    void actsAnswerSynchronously() {
        Set<Class<?>> resultTypes = Set.of(PlanActivityActs.Result.class, PlanEndActs.Decision.class,
                PlanEndActs.Ended.class, PlanSettingsChange.Result.class);
        var actTypes = List.of(PlanActivityActs.class, PlanEndActs.class, PlanSettingsChange.class);
        var methods = actTypes.stream()
                .flatMap(type -> Arrays.stream(type.getDeclaredMethods()))
                .filter(method -> Modifier.isPublic(method.getModifiers()) && !method.isSynthetic())
                .toList();
        var actNames = List.of("pause", "start", "prepare", "end", "change", "endPlan", "cancelPlan", "endEpic");
        var actMethods = methods.stream()
                .filter(method -> actNames.contains(method.getName()))
                .toList();

        assertAll(
                () -> assertTrue(actMethods.size() >= 9, "the package's acts are present"),
                () -> assertTrue(methods.stream().noneMatch(
                                method -> Future.class.isAssignableFrom(method.getReturnType())
                                        || method.getReturnType().getName().startsWith("java.util.concurrent.")),
                        "no act returns an asynchronous handle"),
                () -> assertTrue(methods.stream().allMatch(
                                method -> resultTypes.contains(method.getReturnType())
                                        || method.getReturnType().equals(ScopeEnd.Result.class)),
                        "each act returns a closed synchronous answer type"),
                () -> assertTrue(resultTypes.stream().allMatch(Class::isSealed),
                        "each answer type is a closed sealed type"),
                () -> assertTrue(resultTypes.stream()
                                .flatMap(type -> Arrays.stream(type.getPermittedSubclasses()))
                                .allMatch(Class::isRecord),
                        "every answer variant is a synchronous record"));
    }

    @Test
    @DisplayName("an act method never declares a checked exception")
    void actsDeclareNoCheckedException() {
        var methods = List.of(PlanActivityActs.class, PlanEndActs.class, PlanSettingsChange.class).stream()
                .flatMap(type -> Arrays.stream(type.getDeclaredMethods()))
                .filter(method -> Modifier.isPublic(method.getModifiers()) && !method.isSynthetic())
                .filter(method -> List.of("pause", "start", "prepare", "end", "change", "endPlan", "cancelPlan",
                        "endEpic").contains(method.getName()))
                .toList();

        assertTrue(methods.stream().flatMap(method -> Arrays.stream(method.getExceptionTypes()))
                        .allMatch(RuntimeException.class::isAssignableFrom),
                "acts answer synchronously without checked exceptions");
    }
}
