/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.id.CommandId;
import de.planmarshall.core.id.CorrelationId;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * Proves that the builder of {@link CallFrame} builds the value its canonical constructor builds. Every value is
 * generated, and the bound argument is a permitted record of the sealed {@link CallValue} interface.
 */
@EnableGeneratorController
@DisplayName("CallFrame builder")
class CallFrameRecordsTest {

    @Test
    @DisplayName("the builder builds the call frame the constructor builds")
    void callFrameBuilderEqualsConstructor() {
        var callerWorkflowId = WorkflowGenerators.identifiers(1, 20).next();
        var callerStateId = WorkflowGenerators.identifiers(1, 20).next();
        var subWorkflowId = WorkflowGenerators.identifiers(1, 20).next();
        var entry = WorkflowGenerators.identifiers(1, 20).next();
        var boundArgs = Map.<String, CallValue>of(WorkflowGenerators.identifiers(1, 20).next(),
                new CallValue.EnumValue(WorkflowGenerators.identifiers(1, 20).next()));
        var pushedAt = WorkflowGenerators.identifiers(1, 20).next();
        var commandId = CommandId.random();
        var correlationId = CorrelationId.random();

        var constructed = new CallFrame(callerWorkflowId, callerStateId, subWorkflowId, entry, boundArgs, Map.of(),
                commandId, correlationId, pushedAt);
        var built = CallFrame.builder()
                .callerWorkflowId(callerWorkflowId)
                .callerStateId(callerStateId)
                .subWorkflowId(subWorkflowId)
                .entry(entry)
                .boundArgs(boundArgs)
                .argSources(Map.of())
                .commandId(commandId)
                .correlationId(correlationId)
                .pushedAt(pushedAt)
                .build();

        assertEquals(constructed, built, "the builder builds the same call frame");
    }

    @Test
    @DisplayName("the AST provenance set is the store's closed set")
    void provenanceSetsAgree() {
        var ast = Set.of(ArgSource.LITERAL, ArgSource.CONFIG, ArgSource.DEFAULT, ArgSource.TASK_SUBMIT,
                ArgSource.OPERATOR_ANSWER);

        assertEquals(WorkflowStatus.CallFrame.ArgSource.SOURCES, ast,
                "the AST provenance set has the values the store admits");
    }
}
