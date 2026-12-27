/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.setup;

import static org.easymock.EasyMock.createStrictControl;
import static org.easymock.EasyMock.expectLastCall;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;


import org.easymock.IMocksControl;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.AnnouncedMark;
import de.planmarshall.core.service.IdentityMarkAnnouncer;
import de.planmarshall.core.service.IdentityMarkEvent;
import de.planmarshall.core.store.IdentityColour;
import de.planmarshall.core.store.IdentityGlyph;
import de.planmarshall.core.store.IdentityMarkRefusal;
import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.core.store.ProjectMark;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.setup.ProjectMarkActs.Applied;
import de.planmarshall.workflow.setup.ProjectMarkActs.Refused;
import de.planmarshall.workflow.setup.ProjectMarkActs.Result;

/**
 * The project's identity mark acts (Provenance items 4 to 7): the proposal read, the acts at the onboarding, in the
 * settings, the one refusal of a pair another active project holds, and the announcement, which
 * follows the owning write. The write and the announcer share one strict control, so their order is asserted. The
 * project ids and pairs written as literals are the contract examples of the specification.
 */
@EnableGeneratorController
@DisplayName("Project mark acts")
class ProjectMarkActsTest {

    private static final Instant RELEASED = Instant.parse("2026-12-20T10:00:00Z");

    private final String project = CoreGenerators.projectEnrolments().next().projectId();
    private final ProjectMark requested = CoreGenerators.projectMarks().next();
    private final ProjectMark other = CoreGenerators.projectMarks().otherThan(requested);

    private IMocksControl control;
    private Consumer<ProjectMark> write;
    private IdentityMarkAnnouncer events;

    @BeforeEach
    void createDoubles() {
        control = createStrictControl();
        write = control.mock(Consumer.class);
        events = control.mock(IdentityMarkAnnouncer.class);
    }

    /** One act as the matrix of acts calls it. */
    @FunctionalInterface
    interface MarkAct {
        Result run(String projectId, ProjectMark mark, List<ProjectEnrolment> enrolments, Consumer<ProjectMark> write,
                IdentityMarkAnnouncer events);
    }

    /** The project's own enrolment an act finds. */
    enum Own {
        NONE, ACTIVE, RELEASED
    }

    /** An act and the project's own enrolment it finds. */
    record ActCase(String name, MarkAct act, Own own) {

        boolean enrolled() {
            return own != Own.NONE;
        }

        List<ProjectEnrolment> machine(String projectId, ProjectMark mark, ProjectEnrolment... others) {
            var enrolments = Stream.of(others);
            if (!enrolled()) {
                return enrolments.toList();
            }
            return Stream.concat(enrolments, Stream.of(enrolment(projectId, mark, own == Own.RELEASED))).toList();
        }

        @Override
        public String toString() {
            return name;
        }
    }

    static Stream<ActCase> acts() {
        return Stream.of(new ActCase("project.identity", ProjectMarkActs::setAtIdentity, Own.NONE),
                new ActCase("project.identity of a released project", ProjectMarkActs::setAtIdentity, Own.RELEASED),
                new ActCase("settings", ProjectMarkActs::changeInSettings, Own.ACTIVE));
    }

    private static ProjectEnrolment enrolment(String projectId, @Nullable ProjectMark mark, boolean released) {
        return CoreGenerators.projectEnrolments().next().toBuilder().projectId(projectId).mark(mark)
                .releasedAt(released ? RELEASED : null).build();
    }

    private static ProjectEnrolment active(String projectId, @Nullable ProjectMark mark) {
        return enrolment(projectId, mark, false);
    }

    private static ProjectEnrolment another(@Nullable ProjectMark mark, boolean released) {
        return enrolment(CoreGenerators.projectEnrolments().next().projectId(), mark, released);
    }

    private void expectWriteThenAnnouncement(@Nullable ProjectMark previous) {
        write.accept(requested);
        expectLastCall();
        events.announce(IdentityMarkEvent.PROJECT_MARK_CHANGED, project,
                previous == null ? null : AnnouncedMark.of(previous), AnnouncedMark.of(requested));
        expectLastCall();
        control.replay();
    }

    @Test
    @DisplayName("the proposal is a read over the active projects: the letters and the least-used colour")
    void proposalIsARead() {
        var clients = active("pm-mcp-clients", new ProjectMark("CL", IdentityColour.INDIGO, null));
        var own = active("pm-mcp-core", new ProjectMark("CR", IdentityColour.OCEAN, null));
        var archived = enrolment("pm-mcp-old", new ProjectMark("CR", IdentityColour.OCEAN, null), true);

        var proposed = ProjectMarkActs.propose("pm-mcp-core", List.of(clients, own, archived));

        assertAll("the proposal read",
                () -> assertEquals("CR", proposed.letters(), "Neither its own nor an archived pair counts"),
                () -> assertEquals(IdentityColour.OCEAN, proposed.colour(), "The least-used colour is ocean"),
                () -> assertNull(proposed.glyph(), "The proposal names no glyph"));
    }

    @ParameterizedTest
    @MethodSource("acts")
    @DisplayName("an accepted mark is written first and announced once with the whole old and new mark")
    void writesThenAnnounces(ActCase act) {
        var previous = act.enrolled() ? other : null;
        expectWriteThenAnnouncement(previous);

        var result = act.act().run(project, requested, act.machine(project, other), write, events);

        assertEquals(new Applied(requested, previous), result, "The free mark should be applied");
        control.verify();
    }

    @ParameterizedTest
    @MethodSource("acts")
    @DisplayName("a failing write ends the act and announces nothing")
    void failingWriteAnnouncesNothing(ActCase act) {
        var failure = new IllegalStateException("disk full");
        write.accept(requested);
        expectLastCall().andThrow(failure);
        control.replay();
        var machine = act.machine(project, other);
        var operation = act.act();

        var thrown = assertThrows(IllegalStateException.class,
                () -> operation.run(project, requested, machine, write, events), "The failure should propagate");

        assertEquals(failure, thrown, "The write's own failure should be thrown");
        control.verify();
    }

    @ParameterizedTest
    @MethodSource("acts")
    @DisplayName("a pair another active project holds is refused alike by every act, unwritten and unannounced")
    void usedPairRefused(ActCase act) {
        var holder = another(requested, false);
        control.replay();

        var refused = assertInstanceOf(Refused.class,
                act.act().run(project, requested, act.machine(project, other, holder), write, events),
                "The pair in use should be refused");

        var refusal = refused.refusal();
        assertAll("the refusal of the pair in use",
                () -> assertEquals(holder.projectId(), refusal.owner(), "The holder should be named"),
                () -> assertEquals(requested.letters(), refusal.letters(), "The used pair should be named"),
                () -> assertEquals(3, refusal.freePairs().size(), "Three free pairs should be offered"),
                () -> assertFalse(refusal.freePairs().contains(requested.letters()), "The used pair is not free"));
        control.verify();
    }

    @ParameterizedTest
    @MethodSource("acts")
    @DisplayName("the pair of an archived project is free although its enrolment is handed in")
    void archivedPairIsFreeAgain(ActCase act) {
        expectWriteThenAnnouncement(act.enrolled() ? other : null);

        var result = act.act().run(project, requested, act.machine(project, other, another(requested, true)), write,
                events);

        assertInstanceOf(Applied.class, result, "An archived project's pair should be free");
        control.verify();
    }

    @Test
    @DisplayName("the refusal reads as the specification's example")
    void refusalReadsAsTheExample() {
        control.replay();

        var refused = assertInstanceOf(Refused.class,
                ProjectMarkActs.setAtIdentity("pm-mcp-clients", new ProjectMark("CR", IdentityColour.OCEAN, null),
                        List.of(active("pm-mcp-core", new ProjectMark("CR", IdentityColour.INDIGO, null))), write,
                        events), "The pair in use should be refused");

        assertAll("the example of the specification",
                () -> assertEquals(IdentityMarkRefusal.REASON, refused.refusal().code(), "The code is the reason"),
                () -> assertEquals("pm-mcp-core uses CR. Free pairs: CL, CN, CT.", refused.refusal().message(),
                        "The refusal sentence follows the example"));
        control.verify();
    }

    @Test
    @DisplayName("the colour and the glyph need not be unique")
    void sameColourAndGlyphDifferentLettersAccepted() {
        expectWriteThenAnnouncement(null);
        var sameLook = new ProjectMark(other.letters(), requested.colour(), requested.glyph());

        var result = ProjectMarkActs.setAtIdentity(project, requested, List.of(another(sameLook, false)), write,
                events);

        assertInstanceOf(Applied.class, result, "Only the letters must be unique");
        control.verify();
    }

    @Test
    @DisplayName("a change of the colour or the glyph alone keeps the pair and announces both marks")
    void changeOfTheLookAlone() {
        var before = new ProjectMark("CR", IdentityColour.INDIGO, IdentityGlyph.ANCHOR);
        var after = new ProjectMark("CR", IdentityColour.INDIGO, IdentityGlyph.WAVE);
        write.accept(after);
        expectLastCall();
        events.announce(IdentityMarkEvent.PROJECT_MARK_CHANGED, project, new AnnouncedMark("CR", "indigo", "anchor"),
                new AnnouncedMark("CR", "indigo", "wave"));
        expectLastCall();
        control.replay();

        var result = ProjectMarkActs.changeInSettings(project, after, List.of(active(project, before)), write, events);

        assertEquals(new Applied(after, before), result, "The own pair should be no conflict");
        control.verify();
    }

    @Test
    @DisplayName("a settings change is for an active project")
    void settingsNeedAnActiveProject() {
        control.replay();
        var archived = List.of(enrolment(project, other, true));

        var settings = assertThrows(IllegalArgumentException.class,
                () -> ProjectMarkActs.changeInSettings(project, requested, archived, write, events),
                "A released project has no settings change");

        assertTrue(settings.getMessage().contains(project), "The refusal should name the project");
        control.verify();
    }

    @Test
    @DisplayName("the act keeps its wire name")
    void actName() {
        assertEquals("set_identity_mark", ProjectMarkActs.ACT_NAME, "The wire name is the contract");
    }
}
