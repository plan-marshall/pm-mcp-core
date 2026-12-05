/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static org.junit.jupiter.api.Assertions.assertFalse;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.valueobjects.junit5.contracts.ShouldHandleObjectContracts;
import java.io.Serializable;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The canonical object methods of a {@code served_models} value: the identifiers identify it, so a measured value and
 * {@code unmeasured} never compare equal.
 */
@EnableGeneratorController
@DisplayName("Contract of the served models")
class ServedModelsContractTest implements ShouldHandleObjectContracts<ServedModels> {

    @Override
    public ServedModels getUnderTest() {
        return ServedModels.of(List.of(Generators.letterStrings(1, 16).next()));
    }

    /** The value is a store datum, not a Java-serialized object. */
    @Override
    @Test
    @DisplayName("served models are deliberately not Serializable")
    public void shouldImplementSerializable() {
        assertFalse(Serializable.class.isAssignableFrom(ServedModels.class),
                "the served models value is not Java-serialized");
    }
}
