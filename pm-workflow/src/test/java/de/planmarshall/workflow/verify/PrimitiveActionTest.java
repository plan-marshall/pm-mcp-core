/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.verify;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.List;
import java.util.Map;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.workflow.model.Bounds;
import de.cuioss.workflow.model.Instance;
import de.cuioss.workflow.model.ParameterDeclaration;
import de.cuioss.workflow.model.ParameterType;
import de.cuioss.workflow.model.UnitRef;
import de.cuioss.workflow.spi.Arguments;
import de.cuioss.workflow.spi.Parameters;
import de.planmarshall.core.spi.PrimitiveRegistry;
import de.planmarshall.workflow.dialect.PrimitiveAction;

// The parameter names, bounds and ids are the contract of the fixture primitives of this package.
@DisplayName("A registered primitive as a declared action of the plan dialect")
class PrimitiveActionTest {

    private static final String ENTER = "test.enter";

    private static List<PrimitiveAction> actions() {
        return PrimitiveAction.of(new PrimitiveRegistry(List.of(
                new TestPrimitives.Fixed<>(ENTER, SecretParameterRulesTest.EnterParams.class,
                        TestPrimitives.ChooseOutcome.class),
                new TestPrimitives.Fixed<>(TestPrimitives.CHOOSE, TestPrimitives.ChooseParams.class,
                        TestPrimitives.ChooseOutcome.class),
                new TestPrimitives.Fixed<>(TestPrimitives.PROCEED, TestPrimitives.NoParams.class,
                        TestPrimitives.DoneOutcome.class))));
    }

    private static PrimitiveAction action(String id) {
        return actions().stream().filter(action -> action.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("declares the free parameters of its primitive: a bounded text, an unbounded text and a secret")
    void declaresTheFreeParameters() {
        assertAll(
                () -> assertEquals(List.of(
                                new ParameterDeclaration("note", new ParameterType.TextType(new Bounds(1, 80)), false),
                                new ParameterDeclaration("comment", new ParameterType.TextType(null), false)),
                        action(TestPrimitives.CHOOSE).parameters(), "the free parameters of test.choose"),
                () -> assertEquals(List.of(
                                new ParameterDeclaration("token", new ParameterType.OfDialect("secret", "8..64"), false)),
                        action(ENTER).parameters(), "a secret keeps its bounds as written"),
                () -> assertEquals(List.of(), action(TestPrimitives.PROCEED).parameters(),
                        "a primitive without free parameters"));
    }

    @Test
    @DisplayName("is one action per primitive, in the order of the registry, and is never run")
    void isNeverRun() {
        var action = action(TestPrimitives.PROCEED);
        var instance = new Instance(new UnitRef("plan", 1), "init.begin", List.of());
        var arguments = Arguments.none();
        var parameters = new Parameters(Map.of());
        var now = Instant.EPOCH;
        var state = new Object();

        assertAll(
                () -> assertEquals(List.of(ENTER, TestPrimitives.CHOOSE, TestPrimitives.PROCEED),
                        actions().stream().map(PrimitiveAction::id).toList(), "one action per primitive"),
                () -> assertEquals(List.of(), action.arguments(), "an action takes no written argument"),
                () -> assertThrows(UnsupportedOperationException.class,
                        () -> action.run(state, arguments, parameters, instance, now),
                        "running an action is not offered"));
    }
}
