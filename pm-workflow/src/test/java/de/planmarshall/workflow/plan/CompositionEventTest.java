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

import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.workflow.engine.CompositionEvent;

/**
 * Proves which composition events compose a post-run-only form.
 */
@DisplayName("Composition event")
class CompositionEventTest {

    // The two events are the contract of the State Catalogue: a fallback and an empty harvest leave the run.
    @ParameterizedTest
    @EnumSource(CompositionEvent.class)
    @DisplayName("only a fallback and an empty harvest compose a post-run-only form")
    void postRunOnly(CompositionEvent event) {
        var expected = Set.of(CompositionEvent.FALLBACK, CompositionEvent.EMPTY_HARVEST).contains(event);

        assertEquals(expected, event.postRunOnly(), "the event says whether its form is post-run only");
    }
}
