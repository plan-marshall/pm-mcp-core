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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.MessageEvent.Event;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The builder of {@link MessageEvent} builds the value the canonical constructor builds, and a missing required member
 * is refused with the constructor's refusal.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Message event builder")
class MessageEventBuilderContractTest {

    @Test
    @DisplayName("the builder builds the constructor's value and refuses a missing message id")
    void shouldBuildLikeTheConstructorAndRefuseAMissingMessageId() {
        var canonical = CoreGenerators.messageEvents().next();
        var built = MessageEvent.builder().formatVersion(canonical.formatVersion()).event(canonical.event())
                .messageId(canonical.messageId()).at(canonical.at()).sender(canonical.sender())
                .kind(canonical.kind()).summary(canonical.summary()).body(canonical.body())
                .payload(canonical.payload()).build();

        assertAll(
                () -> assertEquals(canonical, built, "the builder builds the constructor's value"),
                () -> {
                    var fromConstructor = assertThrows(NullPointerException.class,
                            () -> new MessageEvent(1, Event.MESSAGE, null, canonical.at(), null, null, null, null, null,
                                    null, null, null),
                            "the constructor refuses a null message id");
                    var incomplete = MessageEvent.builder().formatVersion(1).event(Event.MESSAGE)
                            .at(canonical.at());
                    var fromBuilder = assertThrows(NullPointerException.class, incomplete::build,
                            "the builder refuses a missing message id");
                    assertEquals(fromConstructor.getMessage(), fromBuilder.getMessage(),
                            "both refuse a missing message id with one message");
                });
    }
}
