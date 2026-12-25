/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The parsed output of one discovery job for one module (Domain Extensions § Server-Owned Module Discovery): the facts of
 * a job that did not run are empty by construction, so a module whose job could not run is never mistaken for a module
 * without dependencies. The closed outcome's wire names are the contract, so they are written literally.
 */
@EnableGeneratorController
@DisplayName("The discovery job output")
class DiscoveryJobOutputTest {

    /** A generated Maven coordinate: its shape is the contract, the names are arbitrary. */
    private static final String COORDINATE =
            Generators.letterStrings(3, 8).next() + ":" + Generators.letterStrings(3, 8).next();

    @ParameterizedTest
    @EnumSource(value = DiscoveryJobOutput.Outcome.class, names = "RAN", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("refuses facts on a job that did not run")
    void refusesFactsOnAJobThatDidNotRun(DiscoveryJobOutput.Outcome outcome) {
        var builder = DiscoveryJobOutput.builder()
                .outcome(outcome)
                .reported(false)
                .moduleDependencies(List.of(COORDINATE));

        var exception = assertThrows(IllegalArgumentException.class, builder::build,
                "A job that did not run carries no facts at all");

        assertFalse(exception.getMessage().isBlank(), "The refusal states why the facts are refused");
    }

    @Test
    @DisplayName("keeps the facts of a job that ran")
    void keepsTheFactsOfAJobThatRan() {
        var output = assertDoesNotThrow(() -> DiscoveryJobOutput.builder()
                .outcome(DiscoveryJobOutput.Outcome.RAN)
                .reported(true)
                .moduleDependencies(List.of(COORDINATE))
                .build(), "A job that ran states its facts");

        assertEquals(List.of(COORDINATE), output.moduleDependencies(),
                "The ran job keeps its parsed dependency");
    }

    @Test
    @DisplayName("answers empty lists for a job output that states none")
    void answersEmptyListsForAbsentLists() {
        var output = new DiscoveryJobOutput(DiscoveryJobOutput.Outcome.TIMEOUT, false, null, null, null, null, null,
                null, null);

        assertEquals(List.of(), output.moduleDependencies(), "An absent list is the empty one");
    }

    @Test
    @DisplayName("keeps the diagnostics of an output that did not report the module, and refuses every fact beside them")
    void keepsTheDiagnosticsOfAnUnreportedModule() {
        var reason = Generators.letterStrings(5, 20).next();
        var builder = DiscoveryJobOutput.builder().outcome(DiscoveryJobOutput.Outcome.RAN).reported(false)
                .diagnostics(List.of(reason));

        var output = assertDoesNotThrow(builder::build, "the reason of an unread module is admitted");
        var withFact = builder.activeProfiles(List.of(reason));

        assertAll("an output that did not report the module",
                () -> assertEquals(List.of(reason), output.diagnostics(), "the reason is kept as a diagnostic"),
                () -> assertThrows(IllegalArgumentException.class, withFact::build,
                        "a fact beside the reason is refused"));
    }
}
