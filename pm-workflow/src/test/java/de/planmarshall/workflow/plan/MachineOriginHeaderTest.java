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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.workflow.ast.UnitOrigin;

/**
 * The unit level in the instance header: a template from the machine level is composed with {@code origin: machine}
 * and the header round-trips that origin through its canonical JSON codec.
 */
@DisplayName("Machine origin in the instance header")
class MachineOriginHeaderTest {

    @Test
    @DisplayName("a machine-level template composes origin machine and the header round-trips")
    void machineOriginRoundTrip() {
        var base = PlanFixtures.start(PlanFixtures.facts().build());
        var machineReference = new UnitReference("plan", PlanFixtures.TEMPLATE_FILE,
                base.templates().getFirst().digest(), UnitOrigin.MACHINE);
        var request = new CompositionRequest(base.planId(), base.event(), base.template(), List.of(machineReference),
                base.subUnits(), base.facts(), base.configHash(), base.providersDigest(), base.waivers(),
                base.position(), base.previous(), base.verificationSteps(), base.finalizeSteps());
        var instance = assertInstanceOf(CompositionResult.Composed.class,
                PlanFixtures.composer().compose(request), "the machine template composes a version").instance();
        var header = instance.header();
        var json = HeaderJson.write(header);

        assertAll(
                () -> assertTrue(json.contains("\"origin\":\"machine\""), "the header writes origin machine"),
                () -> assertEquals(UnitOrigin.MACHINE, header.inputs().templates().getFirst().origin(),
                        "the plan template carries the machine origin"),
                () -> assertEquals(header, HeaderJson.read(json), "the header round-trips through its codec"),
                () -> assertEquals(List.of(), HeaderSchemaCheck.check(header),
                        "the header passes the schema check"));
    }
}
