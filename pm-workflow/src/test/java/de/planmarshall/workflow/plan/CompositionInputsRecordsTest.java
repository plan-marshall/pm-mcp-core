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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * Proves that the builder of {@link CompositionInputs} builds the value of its canonical constructor.
 */
@EnableGeneratorController
@DisplayName("CompositionInputs builder")
class CompositionInputsRecordsTest {

    @Test
    @DisplayName("the builder builds the composition inputs the constructor builds")
    void compositionInputsBuilderEqualsConstructor() {
        var configHash = WorkflowGenerators.identifiers(1, 40).next();
        var templates = List.of(WorkflowGenerators.unitReferences().next());
        var subUnits = List.of(WorkflowGenerators.unitReferences().next());
        var rulesRevision = WorkflowGenerators.identifiers(1, 20).next();
        var rulesDigest = WorkflowGenerators.identifiers(1, 64).next();
        var planFactsDigest = WorkflowGenerators.identifiers(1, 64).next();
        var realizedFootprintDigest = WorkflowGenerators.identifiers(1, 64).next();
        var providersDigest = WorkflowGenerators.identifiers(1, 64).next();

        var constructed = new CompositionInputs(configHash, templates, subUnits, rulesRevision, rulesDigest,
                planFactsDigest, realizedFootprintDigest, providersDigest);
        var built = CompositionInputs.builder()
                .configHash(configHash)
                .templates(templates)
                .subUnits(subUnits)
                .compositionRulesRevision(rulesRevision)
                .compositionRulesDigest(rulesDigest)
                .planFactsDigest(planFactsDigest)
                .realizedFootprintDigest(realizedFootprintDigest)
                .providersDigest(providersDigest)
                .build();

        assertEquals(constructed, built, "the builder builds the same composition inputs");
    }

    @Test
    @DisplayName("the builder refuses a missing configuration hash")
    void compositionInputsBuilderRefusesMissingConfigHash() {
        var builder = CompositionInputs.builder()
                .templates(List.of())
                .subUnits(List.of())
                .compositionRulesRevision(WorkflowGenerators.identifiers(1, 20).next())
                .compositionRulesDigest(WorkflowGenerators.identifiers(1, 64).next())
                .planFactsDigest(WorkflowGenerators.identifiers(1, 64).next());
        var exception = assertThrows(NullPointerException.class, builder::build,
                "the builder refuses a missing configHash");

        assertEquals("configHash", exception.getMessage(), "the refusal names the component configHash");
    }
}
