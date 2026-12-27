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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.store.LifecycleGate.Decision;
import de.planmarshall.core.store.ProjectEnrolment.Build;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The lifecycle gate (PM-MIG-1): a constant compiled into the release, never a setting. While it is closed only a
 * pilot project may create a plan or an epic and every other project is refused {@code lifecycle_closed}; once open,
 * {@code pilot} has no effect; a released project is refused whatever the gate. The hazard guarded here is a gate that
 * a key, an environment variable or an edited file could open: the release position is asserted as a constant, and
 * the only other position exists for this test.
 */
@EnableGeneratorController
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@DisplayName("Lifecycle gate")
class LifecycleGateTest {

    private static ProjectEnrolment enrolment(boolean pilot, Instant releasedAt) {
        var projectId = "project-" + CoreGenerators.lowerCaseWords(3, 20).next();
        var projectRoot = "/home/dev/git/" + CoreGenerators.lowerCaseWords(3, 20).next();
        var enrolledAt = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
        return new ProjectEnrolment(projectId, projectRoot, enrolledAt, pilot, null, releasedAt, List.of(), List.of(),
                Build.defaults(), Map.of(), new TreeMap<>(), new TreeMap<>(), new TreeMap<>(), List.of(), List.of(),
                null, List.of(), new TreeMap<>(), null, null);
    }

    private static Decision landing(LifecycleGate gate, ProjectEnrolment enrolment) {
        return gate.decideLanding(enrolment.projectId(), () -> enrolment);
    }

    @Test
    @DisplayName("the gate compiled into this release is closed")
    void releasePosition() {
        assertFalse(LifecycleGate.RELEASE.isOpen(), "The released gate is closed");
    }

    Stream<Arguments> decisions() {
        var releasedAt = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
        return Stream.of(
                Arguments.of("closed, not a pilot", false, false, null, Decision.LIFECYCLE_CLOSED),
                Arguments.of("closed, pilot", false, true, null, Decision.ADMITTED),
                Arguments.of("closed, released pilot", false, true, releasedAt, Decision.LIFECYCLE_CLOSED),
                Arguments.of("open, not a pilot", true, false, null, Decision.ADMITTED),
                Arguments.of("open, pilot", true, true, null, Decision.ADMITTED),
                Arguments.of("open, released", true, false, releasedAt, Decision.LIFECYCLE_CLOSED));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("decisions")
    @DisplayName("the gate admits a project or refuses it with lifecycle_closed")
    void decide(String name, boolean open, boolean pilot, Instant releasedAt, Decision expected) {
        var gate = new LifecycleGate(open);

        assertEquals(expected, gate.decide(enrolment(pilot, releasedAt)),
                "The gate decides the expected outcome");
    }

    @Test
    @DisplayName("the release gate refuses a non-pilot project and admits a pilot one")
    void releaseGate() {
        assertAll("The released gate decides by pilot and release",
                () -> assertEquals(Decision.LIFECYCLE_CLOSED, LifecycleGate.RELEASE.decide(enrolment(false, null)),
                        "A non-pilot project is refused while closed"),
                () -> assertEquals(Decision.ADMITTED, LifecycleGate.RELEASE.decide(enrolment(true, null)),
                        "A pilot project is admitted while closed"),
                () -> assertEquals("lifecycle_closed", Decision.LIFECYCLE_CLOSED.code(),
                        "The refusal carries its wire name"),
                () -> assertEquals("admitted", Decision.ADMITTED.code(),
                        "The admission carries its wire name"),
                () -> assertThrows(NullPointerException.class, () -> LifecycleGate.RELEASE.decide(null),
                        "A missing enrolment is refused"));
    }

    @Test
    @DisplayName("a project whose release runs admits no start and no landing until the hold ends")
    void releasing() {
        var gate = new LifecycleGate(true);
        var released = enrolment(true, null);
        var neighbour = enrolment(true, null);

        var hold = gate.startReleasing(released.projectId());
        var startWhileHeld = gate.decide(released);
        var landingWhileHeld = landing(gate, released);
        var neighbourWhileHeld = gate.decide(neighbour);
        hold.close();

        assertAll("the releasing state",
                () -> assertEquals(Decision.LIFECYCLE_CLOSED, startWhileHeld, "A releasing project admits no start"),
                () -> assertEquals(Decision.LIFECYCLE_CLOSED, landingWhileHeld,
                        "A releasing project admits no landing"),
                () -> assertEquals(Decision.ADMITTED, neighbourWhileHeld, "Another project is not closed by it"),
                () -> assertEquals(Decision.ADMITTED, gate.decide(released), "The project admits starts again"),
                () -> assertEquals(Decision.ADMITTED, landing(gate, released),
                        "The project admits landings again"));
    }

    @Test
    @DisplayName("a project held twice stays releasing until both holds ended, and a hold ends once")
    void releasingTwice() {
        var gate = new LifecycleGate(true);
        var project = enrolment(false, null);
        var first = gate.startReleasing(project.projectId());
        var second = gate.startReleasing(project.projectId());

        first.close();
        first.close();
        var afterFirst = gate.decide(project);
        second.close();

        assertAll("the two holds",
                () -> assertEquals(Decision.LIFECYCLE_CLOSED, afterFirst, "The second hold keeps the project closed"),
                () -> assertEquals(Decision.ADMITTED, gate.decide(project), "The last hold opens the project"));
    }

    @Test
    @DisplayName("a landing is refused by the release of the project only, never by the position of the gate")
    void landingIgnoresThePosition() {
        var releasedAt = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());

        assertAll("the landings of the released gate",
                () -> assertEquals(Decision.ADMITTED, landing(LifecycleGate.RELEASE, enrolment(false, null)),
                        "A project that is no pilot lands its setup"),
                () -> assertEquals(Decision.LIFECYCLE_CLOSED,
                        landing(LifecycleGate.RELEASE, enrolment(true, releasedAt)),
                        "A released project lands nothing"));
    }

    @Test
    @DisplayName("a landing whose enrolment is read while a release runs is refused, also when the release ends then")
    void landingLooksAtTheReleaseFirst() {
        var gate = new LifecycleGate(true);
        var before = enrolment(true, null);
        var hold = gate.startReleasing(before.projectId());
        var reads = new AtomicInteger();

        // the read answers the copy from before the release, and the release ends while it is made
        var decision = gate.decideLanding(before.projectId(), () -> {
            reads.incrementAndGet();
            hold.close();
            return before;
        });
        hold.close();

        assertAll("the landing beside a release",
                () -> assertEquals(Decision.LIFECYCLE_CLOSED, decision, "The landing is not admitted"),
                () -> assertEquals(0, reads.get(), "No enrolment is read while the release holds"));
    }

    @Test
    @DisplayName("a landing reads the enrolment behind the look at the release, and only that of its own project")
    void landingReadsTheEnrolmentBehindTheLook() {
        var gate = new LifecycleGate(false);
        var releasedAt = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
        var released = enrolment(false, releasedAt);
        var other = enrolment(true, null);
        gate.startReleasing(released.projectId()).close();
        var projectId = released.projectId();

        assertAll("the read behind the look",
                () -> assertEquals(Decision.LIFECYCLE_CLOSED, gate.decideLanding(projectId, () -> released),
                        "A release that ended is in the read"),
                () -> assertThrows(IllegalArgumentException.class, () -> gate.decideLanding(projectId, () -> other),
                        "Another project's enrolment is no answer"),
                () -> assertThrows(NullPointerException.class, () -> gate.decideLanding(projectId, () -> null),
                        "A read without an enrolment is refused"),
                () -> assertThrows(NullPointerException.class, () -> gate.decideLanding(null, () -> released),
                        "A landing names its project"));
    }
}
