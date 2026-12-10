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

import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * Proves that the builders of {@link InstanceInputs} and its nested {@link InstanceInputs.UnitRef} build the values
 * their canonical constructors build. Every value is generated, and the unit origins are the specification's
 * {@code default} and {@code project} wire names. Kept beside the generated check: the template and sub-unit lists are
 * populated here, and the check's empty-list placeholder would not see a setter that swaps or drops them.
 */
@EnableGeneratorController
@DisplayName("InstanceInputs builders")
class InstanceInputsRecordsTest {

    @Test
    @DisplayName("the builder builds the instance inputs the constructor builds")
    void instanceInputsBuilderEqualsConstructor() {
        var configHash = WorkflowGenerators.identifiers(1, 40).next();
        var templates = List.of(new InstanceInputs.UnitRef(WorkflowGenerators.identifiers(1, 20).next(),
                WorkflowGenerators.identifiers(1, 20).next(), WorkflowGenerators.identifiers(1, 64).next(), "default"));
        var subUnits = List.of(new InstanceInputs.UnitRef(WorkflowGenerators.identifiers(1, 20).next(), null,
                WorkflowGenerators.identifiers(1, 64).next(), "project"));
        var compositionRules = new InstanceInputs.CompositionRules(WorkflowGenerators.identifiers(1, 20).next(),
                WorkflowGenerators.identifiers(1, 64).next());
        var planFactsDigest = WorkflowGenerators.identifiers(1, 64).next();
        var realizedFootprintDigest = WorkflowGenerators.identifiers(1, 64).next();
        var providersDigest = WorkflowGenerators.identifiers(1, 64).next();

        var constructed = new InstanceInputs(configHash, templates, subUnits, compositionRules, planFactsDigest,
                realizedFootprintDigest, providersDigest);
        var built = InstanceInputs.builder()
                .configHash(configHash)
                .templates(templates)
                .subUnits(subUnits)
                .compositionRules(compositionRules)
                .planFactsDigest(planFactsDigest)
                .realizedFootprintDigest(realizedFootprintDigest)
                .providersDigest(providersDigest)
                .build();

        assertEquals(constructed, built, "the builder builds the same instance inputs");
    }

    @Test
    @DisplayName("the builder builds the unit reference the constructor builds")
    void unitRefBuilderEqualsConstructor() {
        var unit = WorkflowGenerators.identifiers(1, 20).next();
        var file = WorkflowGenerators.identifiers(1, 20).next();
        var digest = WorkflowGenerators.identifiers(1, 64).next();
        var origin = "project";

        var constructed = new InstanceInputs.UnitRef(unit, file, digest, origin);
        var built = InstanceInputs.UnitRef.builder()
                .unit(unit)
                .file(file)
                .digest(digest)
                .origin(origin)
                .build();

        assertEquals(constructed, built, "the builder builds the same unit reference");
    }
}
