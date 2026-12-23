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

import de.planmarshall.core.store.EpicRegisterItem.Register;
import de.planmarshall.core.store.EpicRegisterItem.State;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The builder of {@link EpicRegisterItem} builds the value the canonical constructor builds, and a missing identity is
 * refused with the constructor's refusal.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Epic register item builder")
class EpicRegisterItemBuilderContractTest {

    @Test
    @DisplayName("the builder builds the constructor's value and refuses a missing item id")
    void shouldBuildLikeTheConstructorAndRefuseAMissingItemId() {
        var canonical = CoreGenerators.epicRegisterItems().next();
        var built = EpicRegisterItem.builder().formatVersion(canonical.formatVersion()).itemId(canonical.itemId())
                .register(canonical.register()).statement(canonical.statement()).rules(canonical.rules())
                .origin(canonical.origin()).state(canonical.state()).dropReason(canonical.dropReason())
                .trigger(canonical.trigger()).promotedTo(canonical.promotedTo())
                .dispositionOrigin(canonical.dispositionOrigin()).openedAt(canonical.openedAt())
                .updatedAt(canonical.updatedAt()).build();

        assertAll(
                () -> assertEquals(canonical, built, "the builder builds the constructor's value"),
                () -> {
                    var fromConstructor = assertThrows(NullPointerException.class,
                            () -> new EpicRegisterItem(1, null, Register.FINDINGS, canonical.statement(),
                                    canonical.rules(), canonical.origin(), State.OPEN, null, null, null, null,
                                    canonical.openedAt(), canonical.updatedAt()),
                            "the constructor refuses a null item id");
                    var incomplete = EpicRegisterItem.builder().formatVersion(1).register(Register.FINDINGS)
                            .statement(canonical.statement()).rules(canonical.rules()).origin(canonical.origin())
                            .state(State.OPEN).openedAt(canonical.openedAt()).updatedAt(canonical.updatedAt());
                    var fromBuilder = assertThrows(NullPointerException.class, incomplete::build,
                            "the builder refuses a missing item id");
                    assertEquals(fromConstructor.getMessage(), fromBuilder.getMessage(),
                            "both refuse a missing item id with one message");
                });
    }
}
