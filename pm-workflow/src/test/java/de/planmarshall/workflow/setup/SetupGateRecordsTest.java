/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.setup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * Proves that the builder of {@link SetupGate.Refused} builds the value of its canonical constructor.
 */
@EnableGeneratorController
@DisplayName("Setup gate refusal record builder")
class SetupGateRecordsTest {

    @Test
    @DisplayName("the builder builds the refusal the constructor builds")
    void refusedBuilderEqualsConstructor() {
        var reason = SetupGate.MACHINE_NOT_ONBOARDED;
        var httpStatus = SetupGate.CONFLICT;
        var missingStep = WorkflowGenerators.identifiers(1, 20).next();
        var clients = List.of(WorkflowGenerators.identifiers(1, 8).next());
        var constructed = new SetupGate.Refused(reason, httpStatus, missingStep, clients);
        var built = SetupGate.Refused.builder()
                .reason(reason)
                .httpStatus(httpStatus)
                .missingStep(missingStep)
                .clients(clients)
                .build();

        assertEquals(constructed, built, "the builder builds the same refusal");
    }

    @Test
    @DisplayName("the builder refuses a missing reason like the constructor")
    void refusedBuilderRefusesMissingReason() {
        var builder = SetupGate.Refused.builder()
                .httpStatus(SetupGate.CONFLICT)
                .missingStep(WorkflowGenerators.identifiers(1, 20).next())
                .clients(List.of());
        var exception = assertThrows(NullPointerException.class, builder::build,
                "the builder names the missing reason");

        assertEquals("reason", exception.getMessage(), "the builder names the missing reason");
    }
}
