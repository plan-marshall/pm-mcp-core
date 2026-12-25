/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.testing.generators;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.queue.QueueTaskRecord.Scope;
import de.planmarshall.core.queue.QueueTaskRecord.ScopeType;

@DisplayName("Queue task scope generator")
@EnableGeneratorController
class QueueTaskScopeGeneratorTest {

    @ParameterizedTest
    @EnumSource(ScopeType.class)
    @DisplayName("Should yield a valid scope of every type, with an id only where the type is named")
    void shouldYieldAValidScopeOfEveryType(ScopeType type) {
        var scope = QueueTaskScopeGenerator.scope(type);

        assertAll("the generated scope",
                () -> assertEquals(type, scope.type(), "The scope has the type the test chose"),
                () -> assertEquals(type.isNamed(), scope.id() != null, "Only a named type carries an id"));
    }

    @Test
    @DisplayName("Should be registered by the factory and report the generated type")
    void shouldBeRegisteredByTheFactory() {
        var generator = assertInstanceOf(QueueTaskScopeGenerator.class, CoreGenerators.queueTaskScopes(),
                "The factory yields the scope generator");

        assertAll("the registered generator",
                () -> assertNotNull(generator.next(), "The generator yields a scope"),
                () -> assertEquals(Scope.class, generator.getType(), "The generator names the scope type"));
    }
}
