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
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The parsed output of one discovery job for one module (Domain Extensions § Server-Owned Module Discovery): the facts of
 * a job that did not run are empty by construction, so a module whose job could not run is never mistaken for a module
 * without dependencies. The closed outcome's wire names are the contract, so they are written literally.
 */
@EnableGeneratorController
@DisplayName("The discovery job output")
class DiscoveryJobOutputTest {

    /** @return a generated Maven coordinate: its shape is the contract, the names are arbitrary */
    private static String coordinate() {
        return Generators.letterStrings(3, 8).next() + ":" + Generators.letterStrings(3, 8).next();
    }

    /** The seven members a job that did not run must not state, each as the only one stated. */
    /** The members this fixture can state alone; {@code none} states no member. */
    private static final Set<String> STATED_ALONE = Set.of("none", "reported", "activeProfiles", "optionalProfiles",
            "plugins", "sourceSets", "moduleDependencies", "externalDependencies", "diagnostics");

    private static DiscoveryJobOutput withOnly(DiscoveryJobOutput.Outcome outcome, String member) {
        if (!STATED_ALONE.contains(member)) {
            throw new IllegalStateException("the fixture cannot state the member alone: " + member);
        }
        var value = List.of(coordinate());
        return new DiscoveryJobOutput(outcome, "reported".equals(member),
                "activeProfiles".equals(member) ? value : null,
                "optionalProfiles".equals(member) ? value : null,
                "plugins".equals(member) ? value : null,
                "sourceSets".equals(member) ? value : null,
                "moduleDependencies".equals(member) ? value : null,
                "externalDependencies".equals(member)
                        ? List.of(new DiscoveryJobOutput.ExternalDependency(coordinate(), "compile")) : null,
                "diagnostics".equals(member) ? value : null);
    }

    static Stream<Arguments> membersOfAJobThatDidNotRun() {
        return Arrays.stream(DiscoveryJobOutput.Outcome.values())
                .filter(outcome -> outcome != DiscoveryJobOutput.Outcome.RAN)
                .flatMap(outcome -> Arrays.stream(DiscoveryJobOutput.class.getRecordComponents())
                        .map(RecordComponent::getName)
                        .filter(member -> !"outcome".equals(member) && !"diagnostics".equals(member))
                        .map(member -> Arguments.of(outcome, member)));
    }

    @ParameterizedTest(name = "{0}: {1}")
    @MethodSource("membersOfAJobThatDidNotRun")
    @DisplayName("refuses each fact list, and reported, on its own for a job that did not run")
    void refusesEachFactOnItsOwn(DiscoveryJobOutput.Outcome outcome, String member) {
        var exception = assertThrows(IllegalArgumentException.class, () -> withOnly(outcome, member),
                "A job that did not run carries no fact at all");

        assertFalse(exception.getMessage().isBlank(), "The refusal states why the fact is refused");
    }

    @ParameterizedTest
    @EnumSource(value = DiscoveryJobOutput.Outcome.class, names = "RAN", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("admits a job that did not run with no fact, and with a diagnostic alone")
    void admitsAJobThatDidNotRunWithoutFacts(DiscoveryJobOutput.Outcome outcome) {
        var bare = assertDoesNotThrow(() -> withOnly(outcome, "none"), "No stated member is admitted");
        var diagnosed = assertDoesNotThrow(() -> withOnly(outcome, "diagnostics"), "A diagnostic is no fact");

        assertAll("a job that did not run",
                () -> assertFalse(bare.ran(), "The output says that the job did not run"),
                () -> assertEquals(1, diagnosed.diagnostics().size(), "The diagnostic is kept"));
    }

    @Test
    @DisplayName("keeps the facts of a job that ran")
    void keepsTheFactsOfAJobThatRan() {
        var coordinate = coordinate();
        var output = assertDoesNotThrow(() -> DiscoveryJobOutput.builder()
                .outcome(DiscoveryJobOutput.Outcome.RAN)
                .reported(true)
                .moduleDependencies(List.of(coordinate))
                .build(), "A job that ran states its facts");

        assertEquals(List.of(coordinate), output.moduleDependencies(),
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
