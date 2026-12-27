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

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;

/**
 * The parity of {@link WaitReason} with the {@code wait_reason} enum of {@code metrics.schema.json} (R15 item 4: a
 * completeness test over an enumeration derives the expected set at run time): the schema is the contract, the enum is
 * the code, and neither may carry a reason the other does not.
 * <p>
 * The schema's path and the enum it declares are wire contracts of this test.
 */
@DisplayName("Wait reason schema parity")
class WaitReasonSchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/core/store/metrics.schema.json";
    private static final int REASONS = 14;

    private static List<String> schemaReasons() {
        var defs = (Map<?, ?>) SchemaResource.load(SCHEMA).get("$defs");
        var waitRow = (Map<?, ?>) defs.get("waitRow");
        var properties = (Map<?, ?>) waitRow.get("properties");
        var waitReason = (Map<?, ?>) properties.get("wait_reason");
        var values = (List<?>) waitReason.get("enum");
        return values.stream().map(String::valueOf).toList();
    }

    private static List<String> enumReasons() {
        return Arrays.stream(WaitReason.values()).map(WaitReason::wireName).toList();
    }

    @Test
    @DisplayName("derives the fourteen reasons of the schema and equals the enum")
    void parityWithTheSchema() {
        var schema = schemaReasons();

        assertAll(
                () -> assertEquals(REASONS, schema.size(), "the schema should declare fourteen wait reasons"),
                () -> assertEquals(REASONS, WaitReason.values().length, "the enum should hold fourteen reasons"),
                () -> assertEquals(schema, enumReasons(), "the enum should hold the schema's reasons in its order"));
    }

    @Test
    @DisplayName("reads every reason back from its wire name and refuses a name it does not declare")
    void wireNames() {
        assertAll(
                () -> {
                    for (var reason : WaitReason.values()) {
                        assertEquals(reason, WaitReason.fromWireName(reason.wireName()).orElseThrow(),
                                "a reason should read back from its own wire name");
                    }
                },
                () -> assertEquals(Optional.empty(), WaitReason.fromWireName("catch_all"),
                        "an undeclared reason should read as empty"));
    }

    @Test
    @DisplayName("names the pause and the sleep apart with the schema's spelling (wire document)")
    void pausedAndAsleepAreWireValues() {
        assertAll(
                () -> assertEquals("paused", WaitReason.PAUSED.wireName(),
                        "the paused reason should be the schema's value"),
                () -> assertEquals(WaitReason.PAUSED, WaitReason.fromWireName("paused").orElseThrow(),
                        "the paused reason should read back from the schema's value"),
                () -> assertEquals("asleep", WaitReason.ASLEEP.wireName(),
                        "the asleep reason should be the schema's value"));
    }

    @Test
    @DisplayName("marks exactly the operator wait, pause, sleep, prerequisite and review window deliberate")
    void deliberateReasons() {
        var deliberate = Arrays.stream(WaitReason.values()).filter(WaitReason::deliberate).toList();

        assertEquals(List.of(WaitReason.REVIEW_BOT_WINDOW, WaitReason.OPERATOR_WAIT, WaitReason.PAUSED,
                        WaitReason.ASLEEP, WaitReason.PREREQUISITE), deliberate,
                "exactly the five deliberate reasons should be deliberate");
    }
}
