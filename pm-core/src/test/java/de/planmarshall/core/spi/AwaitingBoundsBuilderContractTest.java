/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The builder of {@link AwaitingBounds} builds the value the canonical constructor builds, and a missing group is
 * refused with the same refusal; a {@link AwaitingBound} refuses an absent source.
 */
@EnableGeneratorController
@DisplayName("Awaiting bounds builder")
class AwaitingBoundsBuilderContractTest {

    @Test
    @DisplayName("the bound reference refuses an absent source")
    void shouldRefuseAnAbsentBoundSource() {
        assertThrows(NullPointerException.class, () -> new AwaitingBound(null),
                "the reference refuses an absent source");
    }

    @Test
    @DisplayName("the row builder builds the constructor's value and refuses an absent group alike")
    void shouldBuildTheRowLikeTheConstructorAndRefuseAnAbsentGroupAlike() {
        var group = Generators.letterStrings(3, 12).next();
        var atBound = Generators.letterStrings(20, 40).next();
        var hold = Generators.letterStrings(3, 12).next();
        var bounds = List.of(new AwaitingBound(BoundSource.COUNTER, Generators.letterStrings(3, 12).next()));
        var awaitedEvents = Set.of(AwaitedEvent.TIME);
        var canonical = new AwaitingBounds(group, awaitedEvents, bounds, hold, atBound);
        var built = AwaitingBounds.builder().group(canonical.group()).awaitedEvents(canonical.awaitedEvents())
                .bounds(canonical.bounds()).hold(canonical.hold()).atBound(canonical.atBound()).build();

        assertAll("row builder",
                () -> assertEquals(canonical, built, "the builder builds the constructor's value"),
                () -> {
                    var fromConstructor = assertThrows(NullPointerException.class,
                            () -> new AwaitingBounds(null, awaitedEvents, bounds, hold, atBound),
                            "the constructor refuses a null group");
                    var incomplete = AwaitingBounds.builder().awaitedEvents(awaitedEvents).bounds(bounds)
                            .hold(hold).atBound(atBound);
                    var fromBuilder = assertThrows(NullPointerException.class, incomplete::build,
                            "the builder refuses a missing group");
                    assertEquals(fromConstructor.getMessage(), fromBuilder.getMessage(),
                            "both refuse an absent group with the same message");
                });
    }

    @Test
    @DisplayName("the row refuses an absent events set, bounds list or at-bound text")
    void shouldRefuseAnAbsentEventsSetBoundsListOrAtBoundText() {
        var group = Generators.letterStrings(3, 12).next();
        var atBound = Generators.letterStrings(20, 40).next();
        var bounds = List.of(new AwaitingBound(BoundSource.JOB_BUDGET));
        var awaitedEvents = Set.of(AwaitedEvent.TIME);

        assertAll("row components",
                () -> assertEquals("awaitedEvents", assertThrows(NullPointerException.class,
                                () -> new AwaitingBounds(group, null, bounds, null, atBound),
                                "the constructor refuses an absent events set").getMessage(),
                        "the refusal names the events set"),
                () -> assertEquals("bounds", assertThrows(NullPointerException.class,
                                () -> new AwaitingBounds(group, awaitedEvents, null, null, atBound),
                                "the constructor refuses an absent bounds list").getMessage(),
                        "the refusal names the bounds list"),
                () -> assertEquals("atBound", assertThrows(NullPointerException.class,
                                () -> new AwaitingBounds(group, awaitedEvents, bounds, null, null),
                                "the constructor refuses an absent at-bound text").getMessage(),
                        "the refusal names the at-bound text"));
    }

    @Test
    @DisplayName("a blank group and a blank at-bound text are accepted today")
    void shouldAcceptABlankGroupAndABlankAtBoundText() {
        var blankGroup = " ";
        var blankAtBound = " ";

        var canonical = new AwaitingBounds(blankGroup, Set.of(AwaitedEvent.TIME),
                List.of(new AwaitingBound(BoundSource.JOB_BUDGET)), null, blankAtBound);

        assertAll("blank text of the free columns",
                () -> assertEquals(blankGroup, canonical.group(), "a blank group is kept as it is handed"),
                () -> assertEquals(blankAtBound, canonical.atBound(), "a blank at-bound is kept as it is handed"));
    }
}
