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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The seven phases of a plan (PM-WF-16, PM-IMPL-5): their order, the one wire identifier each carries, the call state
 * the plan unit enters it through, and the refusal of a value the code does not know. The contract is the specification
 * table of {@code store-schemas/03}, which fixes the value {@code phase-sanity-check} between {@code phase-5-execute}
 * and {@code phase-6-finalize}.
 *
 * @since 0.1
 */
// Every datum in this class is a contract: the phase unit ids, the call-state names and the phase order.
@DisplayName("Phase")
class PhaseTest {

    /** The seven phase unit identifiers in the order the plan unit calls them. */
    private static final List<String> UNITS = List.of("phase-1-init", "phase-2-refine", "phase-3-outline",
            "phase-4-plan", "phase-5-execute", "phase-sanity-check", "phase-6-finalize");

    @Test
    @DisplayName("the seven phases keep their order with sanity-check between execute and finalize")
    void sevenPhasesInOrder() {
        assertAll(
                () -> assertEquals(UNITS, Phase.unitIds(), "the unit identifiers keep the phase order"),
                () -> assertEquals(7, Phase.values().length, "the phases are closed at seven"),
                () -> assertEquals(List.of(Phase.EXECUTE, Phase.SANITY_CHECK, Phase.FINALIZE),
                        List.of(Phase.values()[4], Phase.values()[5], Phase.values()[6]),
                        "sanity-check sits between execute and finalize"));
    }

    @ParameterizedTest
    @EnumSource(Phase.class)
    @DisplayName("a phase's wire identifier is its unit id and its call state is phases.<name>")
    void wireIdentifierAndCallState(Phase phase) {
        var expected = phase.unitId().startsWith("phase-")
                ? phase.unitId().substring("phase-".length()).replaceFirst("^[0-9]+-", "")
                : phase.unitId();

        assertAll(
                () -> assertEquals(phase.unitId(), phase.wireName(), "the wire name is the unit identifier"),
                () -> assertEquals("phases." + expected, phase.callStateId(),
                        "the call state is the plan unit's phases.<name>"));
    }

    @Test
    @DisplayName("sanity-check's call state is the hyphenated phases.sanity-check")
    void sanityCheckCallState() {
        assertEquals("phases.sanity-check", Phase.SANITY_CHECK.callStateId(),
                "the call state keeps the hyphen of the phase name");
    }

    @Test
    @DisplayName("every unit id resolves to its phase and an unknown unit is refused")
    void ofUnit() {
        assertAll(
                () -> assertTrue(UNITS.stream().allMatch(unit -> Phase.ofUnit(unit)
                                .map(phase -> phase.unitId().equals(unit)).orElse(false)),
                        "every phase unit id resolves to its phase"),
                () -> assertEquals(Optional.of(Phase.SANITY_CHECK), Phase.ofUnit("phase-sanity-check"),
                        "the sanity-check unit resolves"),
                () -> assertEquals(Optional.empty(), Phase.ofUnit("phase-7-unknown"),
                        "an unknown unit id resolves to no phase"),
                () -> assertEquals(Optional.empty(), Phase.ofUnit(Phase.PLAN_UNIT),
                        "the plan unit is no phase unit"));
    }

    @Test
    @DisplayName("every call state resolves to its phase and an unknown or misspelled one is refused")
    void ofCallState() {
        assertAll(
                () -> assertTrue(Arrays.stream(Phase.values()).allMatch(phase -> Phase
                                .ofCallState(phase.callStateId()).filter(phase::equals).isPresent()),
                        "every call state resolves to its phase"),
                () -> assertEquals(Optional.of(Phase.SANITY_CHECK), Phase.ofCallState("phases.sanity-check"),
                        "the sanity-check call state resolves"),
                () -> assertEquals(Optional.empty(), Phase.ofCallState("phases.sanity_check"),
                        "the underscore spelling is no call state"),
                () -> assertEquals(Optional.empty(), Phase.ofCallState("phases.unknown"),
                        "an unknown call state resolves to no phase"),
                () -> assertEquals(Optional.empty(), Phase.ofCallState(null),
                        "an absent state id resolves to no phase"),
                () -> assertEquals(Optional.empty(), Phase.ofCallState("execute.commit"),
                        "a phase-prefixed state is no call state"));
    }
}
