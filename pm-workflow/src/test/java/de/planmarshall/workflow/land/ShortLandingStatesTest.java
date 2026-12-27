/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.land;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.InFlightLandingStatePort.InFlightLanding;

/**
 * The in-flight view of the short landings (PM-WF-16): every landing has its own identity, is listed from its
 * prepare until one of its four ends, and is never brought back by a late report.
 */
@EnableGeneratorController
@DisplayName("ShortLandingStates")
class ShortLandingStatesTest {

    private static final Instant STARTED = Instant.parse("2026-12-21T10:00:00Z");
    // the kind is one of the three unit ids of the closed set
    private static final String UNIT = "git.land-unit";

    private static InFlightLanding landing(String project, String kind, Instant startedAt) {
        return InFlightLanding.builder().landingId("landing-" + Generators.letterStrings(6, 12).next())
                .projectId(project).kind(kind).state(kind + ".prepare").startedAt(startedAt).build();
    }

    private static String project() {
        return "project-" + Generators.letterStrings(4, 8).next();
    }

    @Test
    @DisplayName("two unit landings of one project are listed side by side and the end of one leaves the other")
    void twoLandingsOfOneKind() {
        var states = new ShortLandingStates();
        var project = project();
        var first = landing(project, UNIT, STARTED);
        var second = landing(project, UNIT, STARTED.plusSeconds(60));
        states.started(first);
        states.started(second);
        var both = states.inFlight();

        states.ended(first.landingId(), ShortLandingWait.Exit.LANDED);

        assertAll("two landings of one kind",
                () -> assertEquals(List.of(first, second), both, "both are listed, in the order they started"),
                () -> assertEquals(List.of(second), states.inFlight(), "the end of one leaves the other"));
    }

    @Test
    // the exit names are the closed ends of State Catalogue, Short Landings
    @DisplayName("a refused landing leaves the view under its own exit, which is not the hold's")
    void refusedIsAnExitOfItsOwn() {
        var states = new ShortLandingStates();
        var landing = landing(project(), UNIT, STARTED);
        states.started(landing);

        states.ended(landing.landingId(), ShortLandingWait.Exit.valueOf("REFUSED"));

        assertAll("the refused end",
                () -> assertEquals(List.of("LANDED", "FAILED", "LEFT", "GIVEN_UP", "REFUSED"),
                        Arrays.stream(ShortLandingWait.Exit.values()).map(Enum::name).toList(),
                        "the exits are the five closed ends"),
                () -> assertEquals(List.of(), states.inFlight(), "a refused landing is not in flight"));
    }

    @ParameterizedTest
    @EnumSource(ShortLandingWait.Exit.class)
    @DisplayName("each of the five ends takes the landing out of the view")
    void everyEndLeavesTheView(ShortLandingWait.Exit exit) {
        var states = new ShortLandingStates();
        var landing = landing(project(), UNIT, STARTED);
        states.started(landing);
        var whileRunning = states.inFlight();

        states.ended(landing.landingId(), exit);

        assertAll("the end " + exit,
                () -> assertEquals(List.of(landing), whileRunning, "the landing is listed from its prepare"),
                () -> assertEquals(List.of(), states.inFlight(), "it is not listed after its end"));
    }

    @Test
    @DisplayName("a pull request reported after the end lists nothing")
    void latePullRequestBringsNothingBack() {
        var states = new ShortLandingStates();
        var landing = landing(project(), UNIT, STARTED);
        states.started(landing);
        states.ended(landing.landingId(), ShortLandingWait.Exit.FAILED);

        states.pullRequest(landing.landingId(), Generators.integers(1, 9999).next(), UNIT + ".await-merge");

        assertEquals(List.of(), states.inFlight(), "an ended landing is not brought back");
    }

    @Test
    @DisplayName("the pull request of a landing in flight is shown with its state")
    void pullRequestIsShownWhileInFlight() {
        var states = new ShortLandingStates();
        var landing = landing(project(), UNIT, STARTED);
        var number = Generators.integers(1, 9999).next();
        states.started(landing);

        states.pullRequest(landing.landingId(), number, UNIT + ".await-merge");
        var shown = states.inFlight().getFirst();

        assertAll("the landing with its pull request",
                () -> assertEquals(number, shown.pullRequest(), "the pull request is shown"),
                () -> assertEquals(UNIT + ".await-merge", shown.state(), "the state follows the report"),
                () -> assertEquals(landing.startedAt(), shown.startedAt(), "the start time is kept"));
    }

    @Test
    @DisplayName("a retry after a failed end lists the landing again")
    void retryListsAgain() {
        var states = new ShortLandingStates();
        var landing = landing(project(), UNIT, STARTED);
        states.started(landing);
        states.ended(landing.landingId(), ShortLandingWait.Exit.FAILED);

        states.started(landing);

        assertEquals(List.of(landing), states.inFlight(), "the retried landing is in flight again");
    }

    @Test
    @DisplayName("a landing without an identity is no landing of the view")
    void blankIdentityIsRefused() {
        var builder = InFlightLanding.builder().landingId(" ").projectId(project()).kind(UNIT)
                .state(UNIT + ".prepare").startedAt(STARTED);

        assertThrows(IllegalArgumentException.class, builder::build, "a blank identity is refused");
    }
}
