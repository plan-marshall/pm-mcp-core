/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.primitive;

import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.spi.EpicQueueRowPort;
import de.planmarshall.core.spi.PlanLocationPort;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.LessonCodec;
import de.planmarshall.core.store.LessonId;
import de.planmarshall.core.store.LessonResolution;
import de.planmarshall.core.store.LifecycleGate;
import de.planmarshall.core.store.SourceManifest;
import de.planmarshall.core.store.SourceManifest.Kind;
import de.planmarshall.core.store.SourceManifest.Source;
import de.planmarshall.core.store.SourceManifest.SourceFile;
import de.planmarshall.core.store.SourceManifest.Trust;
import de.planmarshall.core.store.StoreDigest;
import de.planmarshall.workflow.primitive.StartGate.Act;
import de.planmarshall.workflow.primitive.StartGate.ConfigFacts;
import de.planmarshall.workflow.primitive.StartGate.ConfigState;
import de.planmarshall.workflow.primitive.StartGate.Integration;
import de.planmarshall.workflow.primitive.StartGate.LifecycleState;
import de.planmarshall.workflow.primitive.StartGate.ProjectFacts;
import de.planmarshall.workflow.primitive.StartGate.RecheckInput;
import de.planmarshall.workflow.primitive.StartGate.Refused;
import de.planmarshall.workflow.setup.MachineOnboarding;
import de.planmarshall.workflow.testing.StartPortDoubles;

/**
 * The start gate of {@code start.open} / {@code start-epic.open} and the re-check of {@code start.create-scope}: the
 * machine's onboarding is decided through {@code SetupGate}, the project and configuration causes are reported in
 * order, and the re-check refuses each changed cause while writing nothing.
 */
@DisplayName("Start gate and creation re-check")
class StartGateTest {

    private static final String SHA = "a".repeat(64);

    private static MachineOnboarding incomplete() {
        return MachineOnboarding.builder().firstRunCompleted(false).state("onboard.harnesses")
                .pendingSteps(List.of("harnesses")).completedSteps(Set.of("language")).build();
    }

    private static MachineOnboarding complete() {
        return MachineOnboarding.builder().firstRunCompleted(true).state("onboard.completed")
                .pendingSteps(List.of()).completedSteps(Set.of("language", "harnesses")).build();
    }

    private static ProjectFacts readyProject() {
        return ProjectFacts.builder().enrolled(true).setupComplete(true)
                .integrations(List.of(new Integration("git", true))).build();
    }

    private static RecheckInput.RecheckInputBuilder recheck() {
        return RecheckInput.builder().act(Act.START_PLAN).onboarding(complete()).project(readyProject())
                .config(ConfigFacts.clean()).planId("plan-one").planLocation(StartPortDoubles.everyIdFree())
                .epicQueueRows(StartPortDoubles.noRows()).fromEpicRow(false)
                .mutability(StartGate.IdentifierMutability.CHANGEABLE).epicRowLaunchable(true)
                .lifecycle(LifecycleState.ADMITTED)
                .manifest(SourceManifest.empty()).missingSourceIds(Set.of()).localChangesEmpty(false)
                .landing("landing.pull-request");
    }

    private static Refused refused(StartGate.Decision decision) {
        return assertInstanceOf(Refused.class, decision, "The gate should refuse the start");
    }

    @Test
    @DisplayName("Should refuse a plan and an epic start until machine onboarding completes")
    void refusesWhileMachineOnboardingIncomplete() {
        var project = readyProject();
        var config = ConfigFacts.clean();

        var planRefused = refused(StartGate.open(Act.START_PLAN, incomplete(), project, config,
                LifecycleState.ADMITTED));
        var epicRefused = refused(StartGate.open(Act.START_EPIC, incomplete(), project, config,
                LifecycleState.ADMITTED));
        var admittedPlan = StartGate.open(Act.START_PLAN, complete(), project, config, LifecycleState.ADMITTED);
        var admittedEpic = StartGate.open(Act.START_EPIC, complete(), project, config, LifecycleState.ADMITTED);

        assertEquals(StartGate.MACHINE_NOT_ONBOARDED, planRefused.reason(),
                "An incomplete machine should refuse a plan start");
        assertEquals(StartGate.MACHINE_NOT_ONBOARDED, epicRefused.reason(),
                "An incomplete machine should refuse an epic start");
        assertInstanceOf(StartGate.Ready.class, admittedPlan, "A complete machine should admit a plan start");
        assertInstanceOf(StartGate.Ready.class, admittedEpic, "A complete machine should admit an epic start");
    }

    @Test
    @DisplayName("Should refuse an unready project and an invalid integration")
    void refusesProjectNotReady() {
        var notEnrolled = refused(StartGate.open(Act.START_PLAN, complete(),
                ProjectFacts.builder().enrolled(false).setupComplete(true).integrations(List.of()).build(),
                ConfigFacts.clean(), LifecycleState.ADMITTED));
        var invalidIntegration = refused(StartGate.open(Act.START_PLAN, complete(),
                ProjectFacts.builder().enrolled(true).setupComplete(true)
                        .integrations(List.of(new Integration("git", false))).build(),
                ConfigFacts.clean(), LifecycleState.ADMITTED));

        assertEquals(StartGate.PROJECT_NOT_READY, notEnrolled.reason(),
                "An unenrolled project should not be ready");
        assertEquals("git", invalidIntegration.detail(),
                "An invalid integration should be named in the refusal");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Act.class)
    @DisplayName("Should refuse the opening of a plan and of an epic while the lifecycle is closed")
    void refusesOpeningWhileLifecycleClosed(Act act) {
        var closed = refused(StartGate.open(act, complete(), readyProject(), ConfigFacts.clean(),
                LifecycleState.LIFECYCLE_CLOSED));
        var beforeTheConfiguration = refused(StartGate.open(act, complete(), readyProject(),
                ConfigFacts.of(ConfigState.DIRTY, ".marshall/config/project.json"), LifecycleState.LIFECYCLE_CLOSED));
        var notEnrolled = refused(StartGate.open(act, complete(),
                ProjectFacts.builder().enrolled(false).setupComplete(false).integrations(List.of()).build(),
                ConfigFacts.clean(), LifecycleState.LIFECYCLE_CLOSED));

        assertEquals("lifecycle_closed", closed.reason(), "A closed lifecycle should refuse the opening");
        assertEquals("lifecycle_closed", beforeTheConfiguration.reason(),
                "The lifecycle should be named before the configuration");
        assertEquals(StartGate.PROJECT_NOT_READY, notEnrolled.reason(),
                "An unenrolled project should not name its lifecycle");
    }

    @Test
    @DisplayName("Should refuse a follow-up while the lifecycle is closed")
    void refusesFollowUpWhileLifecycleClosed() {
        var refused = refused(StartGate.openFollowUp(EntryId.random(), complete(), readyProject(),
                ConfigFacts.clean(), LifecycleState.LIFECYCLE_CLOSED));

        assertEquals("lifecycle_closed", refused.reason(), "A closed lifecycle should refuse the follow-up");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(LifecycleGate.Decision.class)
    @DisplayName("Should map each decision of the lifecycle gate to one answer of the opening and the re-check")
    void mapsTheLifecycleDecisionOnce(LifecycleGate.Decision decision) {
        var lifecycle = StartGate.lifecycleOf(decision);

        var opened = StartGate.open(Act.START_PLAN, complete(), readyProject(), ConfigFacts.clean(), lifecycle);
        var rechecked = StartGate.recheck(recheck().lifecycle(lifecycle).build());

        assertEquals(decision.name(), lifecycle.name(), "The mapping should keep the gate's decision");
        assertEquals(opened, rechecked, "The opening and the re-check should answer alike");
    }

    @Test
    @DisplayName("Should name the configuration cause and its file")
    void refusesEachConfigurationCause() {
        var dirty = refused(StartGate.open(Act.START_PLAN, complete(), readyProject(),
                ConfigFacts.of(ConfigState.DIRTY, ".marshall/config/project.json"), LifecycleState.ADMITTED));
        var invalid = refused(StartGate.open(Act.START_PLAN, complete(), readyProject(),
                ConfigFacts.of(ConfigState.INVALID, ".marshall/config/workflow.json"), LifecycleState.ADMITTED));
        var outdated = refused(StartGate.open(Act.START_PLAN, complete(), readyProject(),
                ConfigFacts.of(ConfigState.FORMAT_OUTDATED, ".marshall/config/project.json"), LifecycleState.ADMITTED));
        var newer = refused(StartGate.open(Act.START_PLAN, complete(), readyProject(),
                ConfigFacts.of(ConfigState.FORMAT_NEWER, ".marshall/config/project.json"), LifecycleState.ADMITTED));

        assertEquals(StartGate.CONFIG_DIRTY, dirty.reason(), "A dirty configuration should refuse");
        assertEquals(StartGate.CONFIG_INVALID, invalid.reason(), "An invalid configuration should refuse");
        assertEquals(StartGate.FORMAT_OUTDATED, outdated.reason(), "An outdated format should refuse");
        assertEquals(StartGate.FORMAT_NEWER, newer.reason(), "A newer format should refuse");
        assertEquals(".marshall/config/workflow.json", invalid.file(),
                "The refusal should name the invalid file");
    }

    @Test
    @DisplayName("Should refuse dirty configuration for a description and admit local changes")
    void dirtyConfigurationExceptionForLocalChanges() {
        var dirty = ConfigFacts.of(ConfigState.DIRTY, ".marshall/config/project.json");
        var description = refused(StartGate.recheck(recheck().config(dirty).fromLocalChanges(false).build()));
        var localChanges = StartGate.recheck(recheck().config(dirty).fromLocalChanges(true)
                .landing("landing.pull-request").build());

        assertEquals(StartGate.CONFIG_DIRTY, description.reason(),
                "A description plan should refuse a dirty configuration");
        assertInstanceOf(StartGate.Ready.class, localChanges,
                "A local-changes plan should admit a dirty configuration");
    }

    @Test
    @DisplayName("Should refuse a non-terminal epic row and admit a terminal row")
    void refusesNonTerminalEpicRow() {
        EpicQueueRowPort rows = createMock(EpicQueueRowPort.class);
        expect(rows.nonTerminalPlanIds()).andReturn(Set.of("plan-taken"));
        replay(rows);
        var refusedMismatch = refused(StartGate.recheck(recheck().planId("plan-taken")
                .epicQueueRows(rows).build()));
        verify(rows);
        EpicQueueRowPort terminalRows = createMock(EpicQueueRowPort.class);
        expect(terminalRows.nonTerminalPlanIds()).andReturn(Set.of());
        replay(terminalRows);
        var admitted = StartGate.recheck(recheck().planId("plan-free").epicQueueRows(terminalRows).build());
        verify(terminalRows);

        assertEquals(StartGate.EPIC_POINTER_MISMATCH, refusedMismatch.reason(),
                "A non-terminal epic row should refuse the plan id");
        assertInstanceOf(StartGate.Ready.class, admitted,
                "A terminal row should leave the plan id free");
    }

    @Test
    @DisplayName("Should require a candidate plan id for a plan re-check")
    void requiresPlanIdForPlanRecheck() {
        var withoutId = recheck().planId(null);
        assertThrows(IllegalArgumentException.class, withoutId::build,
                "A plan re-check without a plan id should be rejected");
        var epic = StartGate.recheck(recheck().act(Act.START_EPIC).planId(null).build());

        assertInstanceOf(StartGate.Ready.class, epic,
                "An epic re-check has no candidate plan id");
    }

    @Test
    @DisplayName("Should refuse an epic-row re-check whose row is no longer launchable")
    void refusesEpicRowRecheckWhenNotLaunchable() {
        var refused = refused(StartGate.recheck(recheck().fromEpicRow(true).epicRowLaunchable(false).build()));
        var admitted = StartGate.recheck(recheck().fromEpicRow(true).epicRowLaunchable(true).build());

        assertEquals(StartGate.ROW_NOT_LAUNCHABLE, refused.reason(),
                "A non-launchable epic row should refuse the re-check");
        assertInstanceOf(StartGate.Ready.class, admitted,
                "A launchable epic row should leave the re-check ready");
    }

    @Test
    @DisplayName("Should refuse a re-check while machine onboarding is incomplete")
    void refusesRecheckWhileOnboardingIncomplete() {
        var refused = refused(StartGate.recheck(recheck().onboarding(incomplete()).build()));

        assertEquals(StartGate.MACHINE_NOT_ONBOARDED, refused.reason(),
                "An incomplete machine should refuse the re-check");
    }

    private static Stream<Arguments> unavailableLessons() {
        var id = new LessonId("2026-12-18-00-001");
        var file = Path.of("2026-12-18-00-001.md");
        var digest = new StoreDigest(1, SHA);
        // The state names are the contract of the refusal.
        return Stream.of(
                Arguments.of(new LessonResolution.Absent(id), "absent"),
                Arguments.of(new LessonResolution.PresentUnreadable(id, file, LessonCodec.UnreadableReason.values()[0],
                        "no front matter"), "present_unreadable"),
                Arguments.of(new LessonResolution.StoreTampered(id, file, digest, null), "store_tampered"),
                Arguments.of(new LessonResolution.DeletedOutOfBand(id), "deleted_out_of_band"),
                Arguments.of(new LessonResolution.Untracked(id, file), "untracked"));
    }

    @ParameterizedTest(name = "{1}")
    @MethodSource("unavailableLessons")
    @DisplayName("Should refuse a lesson in every state that is not found with the state's name")
    void mapsLessonResolutionRefusal(LessonResolution resolution, String state) {
        assertEquals(Optional.of(state), StartGate.lessonRefusal(resolution), "The refusal should name the state");
    }

    @ParameterizedTest
    @EnumSource(mode = EnumSource.Mode.EXCLUDE, names = "FREE")
    @DisplayName("Should refuse a taken plan id, name where it was found and offer a free alternative")
    void refusesTakenPlanId(PlanLocationPort.Location found) {
        PlanLocationPort location = createMock(PlanLocationPort.class);
        var offersAlternative = !found.unreadable() && !found.epic();
        expect(location.locate("plan-gone")).andReturn(found);
        if (offersAlternative) {
            expect(location.locate("plan-gone-1")).andReturn(PlanLocationPort.Location.FREE);
        }
        replay(location);

        var taken = refused(StartGate.recheck(recheck().planId("plan-gone").planLocation(location).build()));

        verify(location);
        assertAll("the taken id",
                () -> assertEquals(StartGate.PLAN_ID_TAKEN, taken.reason(), "An id that is not free is refused"),
                () -> assertEquals(offersAlternative ? "plan-gone-1" : null,
                        taken.alternative(), "A plan offers an alternative unless epic or unreadable"),
                () -> assertEquals(offersAlternative
                                ? "plan-gone: " + found.wireName() + "; free: plan-gone-1"
                                : "plan-gone: " + found.wireName(),
                        taken.detail(), "The refusal names the id, cause and alternative"));
    }

    @Test
    @DisplayName("A free alternative stays inside the identifier grammar for eight parts and 64 characters")
    void alternativeStaysInsideTheGrammar() {
        var eightParts = "a-b-c-d-e-f-g-h";
        var sixtyFour = "a".repeat(64);
        var trailingPart = "a".repeat(61) + "-b";
        PlanLocationPort eightLocation = createMock(PlanLocationPort.class);
        expect(eightLocation.locate(eightParts)).andReturn(PlanLocationPort.Location.LIVE);
        expect(eightLocation.locate("a-b-c-d-e-f-g-1")).andReturn(PlanLocationPort.Location.FREE);
        replay(eightLocation);
        PlanLocationPort longLocation = createMock(PlanLocationPort.class);
        expect(longLocation.locate(sixtyFour)).andReturn(PlanLocationPort.Location.ARCHIVED);
        expect(longLocation.locate("a".repeat(62) + "-1")).andReturn(PlanLocationPort.Location.FREE);
        replay(longLocation);
        PlanLocationPort trimmedLocation = createMock(PlanLocationPort.class);
        expect(trimmedLocation.locate(trailingPart)).andReturn(PlanLocationPort.Location.LIVE);
        expect(trimmedLocation.locate("a".repeat(61) + "-1")).andReturn(PlanLocationPort.Location.FREE);
        replay(trimmedLocation);

        var shortAlt = refused(StartGate.recheck(recheck().planId(eightParts)
                .planLocation(eightLocation).build())).alternative();
        var longAlt = refused(StartGate.recheck(recheck().planId(sixtyFour)
                .planLocation(longLocation).build())).alternative();
        var trimmedAlt = refused(StartGate.recheck(recheck().planId(trailingPart)
                .planLocation(trimmedLocation).build())).alternative();

        verify(eightLocation, longLocation, trimmedLocation);
        assertAll("the alternatives",
                () -> assertEquals("a-b-c-d-e-f-g-1", shortAlt, "the end of an eight-part name gives way"),
                () -> assertEquals("a".repeat(62) + "-1", longAlt, "the end of a 64-character name gives way"),
                () -> assertEquals("a".repeat(61) + "-1", trimmedAlt, "a trailing hyphen gives way before the number"));
    }

    @Test
    @DisplayName("A free alternative normalizes empty hyphen parts to the slug grammar")
    void alternativeNormalizesEmptyParts() {
        PlanLocationPort location = createMock(PlanLocationPort.class);
        expect(location.locate("abc--def")).andReturn(PlanLocationPort.Location.LIVE);
        expect(location.locate("abc-def-1")).andReturn(PlanLocationPort.Location.FREE);
        replay(location);

        var taken = refused(StartGate.recheck(recheck().planId("abc--def").planLocation(location).build()));

        verify(location);
        assertEquals("abc-def-1", taken.alternative(), "the alternative is a valid slug without empty parts");
    }

    @Test
    @DisplayName("A prohibited phantom alternative is not offered")
    void prohibitedAlternativeShapesGetNone() {
        PlanLocationPort location = createMock(PlanLocationPort.class);
        expect(location.locate("baseline")).andReturn(PlanLocationPort.Location.LIVE);
        expect(location.locate("agent")).andReturn(PlanLocationPort.Location.LIVE);
        replay(location);

        var baseline = refused(StartGate.recheck(recheck().planId("baseline").planLocation(location).build()));
        var agent = refused(StartGate.recheck(recheck().planId("agent").planLocation(location).build()));

        verify(location);
        assertAll("prohibited phantom alternatives",
                () -> assertNull(baseline.alternative(), "the baseline prefix offers no alternative"),
                () -> assertNull(agent.alternative(), "the agent prefix offers no alternative"));
    }

    @Test
    @DisplayName("A taken id with no derivable alternative gets none")
    void underivableAlternativeGetsNone() {
        PlanLocationPort location = createMock(PlanLocationPort.class);
        expect(location.locate("-")).andReturn(PlanLocationPort.Location.LIVE);
        expect(location.locate("Upper-Case")).andReturn(PlanLocationPort.Location.LIVE);
        replay(location);

        var emptyBase = refused(StartGate.recheck(recheck().planId("-").planLocation(location).build()));
        var invalidGrammar = refused(StartGate.recheck(recheck().planId("Upper-Case")
                .planLocation(location).build()));

        verify(location);
        assertAll("underivable alternatives",
                () -> assertNull(emptyBase.alternative(), "an empty base offers no alternative"),
                () -> assertNull(invalidGrammar.alternative(), "a candidate outside the grammar is no alternative"));
    }

    @Test
    @DisplayName("A free alternative skips one that is taken as well, by a plan or a waiting epic row")
    void alternativeSkipsTakenOnes() {
        PlanLocationPort location = createMock(PlanLocationPort.class);
        expect(location.locate("plan-taken")).andReturn(PlanLocationPort.Location.LIVE);
        expect(location.locate("plan-taken-1")).andReturn(PlanLocationPort.Location.DELETED);
        expect(location.locate("plan-taken-2")).andReturn(PlanLocationPort.Location.FREE);
        replay(location);
        EpicQueueRowPort rows = createMock(EpicQueueRowPort.class);
        expect(rows.nonTerminalPlanIds()).andStubReturn(Set.of("plan-taken-2", "plan-taken-3"));
        replay(rows);
        PlanLocationPort location2 = createMock(PlanLocationPort.class);
        expect(location2.locate("plan-taken")).andReturn(PlanLocationPort.Location.LIVE);
        expect(location2.locate("plan-taken-1")).andReturn(PlanLocationPort.Location.DELETED);
        expect(location2.locate("plan-taken-2")).andReturn(PlanLocationPort.Location.FREE);
        expect(location2.locate("plan-taken-3")).andReturn(PlanLocationPort.Location.FREE);
        expect(location2.locate("plan-taken-4")).andReturn(PlanLocationPort.Location.FREE);
        replay(location2);

        var first = refused(StartGate.recheck(recheck().planId("plan-taken").planLocation(location)
                .build())).alternative();
        var second = refused(StartGate.recheck(recheck().planId("plan-taken").planLocation(location2)
                .epicQueueRows(rows).build())).alternative();

        verify(location, rows, location2);
        assertAll("the skipped alternatives",
                () -> assertEquals("plan-taken-2", first, "a deleted plan is skipped as well"),
                () -> assertEquals("plan-taken-4", second, "a waiting epic row is skipped as well"));
    }

    @Test
    @DisplayName("An alternative search skips a name an epic has and offers the next free one")
    void alternativeSearchSkipsEpicOwnedName() {
        PlanLocationPort location = createMock(PlanLocationPort.class);
        expect(location.locate("plan-gone")).andReturn(PlanLocationPort.Location.LIVE);
        expect(location.locate("plan-gone-1")).andReturn(PlanLocationPort.Location.EPIC_LIVE);
        expect(location.locate("plan-gone-2")).andReturn(PlanLocationPort.Location.FREE);
        replay(location);

        var taken = refused(StartGate.recheck(recheck().planId("plan-gone").planLocation(location).build()));

        verify(location);
        assertAll("the alternative search",
                () -> assertEquals("plan-gone-2", taken.alternative(),
                        "an epic-owned candidate is skipped for the next free one"),
                () -> assertEquals("plan-gone: live; free: plan-gone-2", taken.detail(),
                        "the refusal names the first free candidate"));
    }

    @Test
    @DisplayName("An epic identifier is refused with a free alternative alike")
    void epicIdentifierGetsAlternative() {
        PlanLocationPort location = createMock(PlanLocationPort.class);
        expect(location.locate("epic-taken")).andReturn(PlanLocationPort.Location.LIVE);
        expect(location.locate("epic-taken-1")).andReturn(PlanLocationPort.Location.FREE);
        replay(location);

        var taken = refused(StartGate.recheck(recheck().act(Act.START_EPIC).epicId("epic-taken")
                .planLocation(location).build()));

        verify(location);
        assertAll("the epic identifier",
                () -> assertEquals(StartGate.PLAN_ID_TAKEN, taken.reason(), "the epic id refusal is plan_id_taken"),
                () -> assertEquals("epic-taken-1", taken.alternative(), "the epic id gets a free alternative"));
    }

    @Test
    @DisplayName("An epic identifier gets a free alternative for an epic place, and none when it is unreadable")
    void epicIdentifierEpicPlaceAndUnreadable() {
        PlanLocationPort live = createMock(PlanLocationPort.class);
        expect(live.locate("epic-taken")).andReturn(PlanLocationPort.Location.EPIC_LIVE);
        expect(live.locate("epic-taken-1")).andReturn(PlanLocationPort.Location.FREE);
        replay(live);
        PlanLocationPort unreadable = createMock(PlanLocationPort.class);
        expect(unreadable.locate("epic-gone")).andReturn(PlanLocationPort.Location.EPIC_UNREADABLE);
        replay(unreadable);

        var liveTaken = refused(StartGate.recheck(recheck().act(Act.START_EPIC).epicId("epic-taken")
                .planLocation(live).build()));
        var unreadableTaken = refused(StartGate.recheck(recheck().act(Act.START_EPIC).epicId("epic-gone")
                .planLocation(unreadable).build()));

        verify(live, unreadable);
        assertAll("the epic place",
                () -> assertEquals(StartGate.PLAN_ID_TAKEN, liveTaken.reason(),
                        "an epic place refuses the epic id as taken"),
                () -> assertEquals("epic-taken-1", liveTaken.alternative(), "an epic place offers an alternative"),
                () -> assertEquals(StartGate.PLAN_ID_TAKEN, unreadableTaken.reason(),
                        "an unreadable epic place is taken"),
                () -> assertNull(unreadableTaken.alternative(), "an unreadable epic place offers no alternative"),
                () -> assertEquals("epic-gone: unreadable", unreadableTaken.detail(),
                        "the refusal names the unreadable epic place"));
    }

    @Test
    @DisplayName("An epic identifier a waiting row holds is refused plan_id_taken with a free alternative")
    void epicIdentifierWaitingRowGetsAlternative() {
        EpicQueueRowPort rows = createMock(EpicQueueRowPort.class);
        expect(rows.nonTerminalPlanIds()).andReturn(Set.of("epic-row-taken"));
        replay(rows);
        PlanLocationPort location = createMock(PlanLocationPort.class);
        expect(location.locate("epic-row-taken")).andReturn(PlanLocationPort.Location.FREE);
        expect(location.locate("epic-row-taken-1")).andReturn(PlanLocationPort.Location.FREE);
        replay(location);

        var taken = refused(StartGate.recheck(recheck().act(Act.START_EPIC).epicId("epic-row-taken")
                .epicQueueRows(rows).planLocation(location).build()));

        verify(rows, location);
        assertAll("the waiting row of an epic start",
                () -> assertEquals(StartGate.PLAN_ID_TAKEN, taken.reason(),
                        "the waiting row refuses the epic identifier as taken"),
                () -> assertEquals("epic-row-taken-1", taken.alternative(),
                        "the waiting row epic identifier gets an alternative"),
                () -> assertEquals("epic-row-taken: staged; free: epic-row-taken-1", taken.detail(),
                        "the refusal names the staged location and alternative"));
    }

    @Test
    @DisplayName("An epic identifier a waiting row holds with an unreadable place offers no alternative")
    void epicIdentifierWaitingRowWithUnreadablePlaceGetsNoAlternative() {
        EpicQueueRowPort rows = createMock(EpicQueueRowPort.class);
        expect(rows.nonTerminalPlanIds()).andReturn(Set.of("epic-row-taken"));
        replay(rows);
        PlanLocationPort location = createMock(PlanLocationPort.class);
        expect(location.locate("epic-row-taken")).andReturn(PlanLocationPort.Location.EPIC_UNREADABLE);
        replay(location);

        var taken = refused(StartGate.recheck(recheck().act(Act.START_EPIC).epicId("epic-row-taken")
                .epicQueueRows(rows).planLocation(location).build()));

        verify(rows, location);
        assertAll("an unreadable place of a waiting row",
                () -> assertEquals(StartGate.PLAN_ID_TAKEN, taken.reason(),
                        "the waiting row still refuses the epic identifier"),
                () -> assertNull(taken.alternative(), "an unreadable place offers no alternative"),
                () -> assertEquals("epic-row-taken: unreadable", taken.detail(),
                        "the refusal names the unreadable epic place"));
    }

    @Test
    @DisplayName("An alternative that is unreadable half-way and an exhausted search offer no alternative")
    void unreadableHalfWayAndExhaustedSearchOfferNone() {
        PlanLocationPort halfWay = createMock(PlanLocationPort.class);
        expect(halfWay.locate("plan-taken")).andReturn(PlanLocationPort.Location.LIVE);
        expect(halfWay.locate("plan-taken-1")).andReturn(PlanLocationPort.Location.UNREADABLE);
        replay(halfWay);
        PlanLocationPort exhausted = createMock(PlanLocationPort.class);
        expect(exhausted.locate(anyString())).andAnswer(() -> PlanLocationPort.Location.LIVE).anyTimes();
        replay(exhausted);

        var halfWayTaken = refused(StartGate.recheck(recheck().planId("plan-taken")
                .planLocation(halfWay).build()));
        var exhaustedTaken = refused(StartGate.recheck(recheck().planId("plan-taken")
                .planLocation(exhausted).build()));

        assertAll("no alternative",
                () -> assertEquals(StartGate.PLAN_ID_TAKEN, halfWayTaken.reason(),
                        "an unreadable alternative refuses the plan id"),
                () -> assertNull(halfWayTaken.alternative(), "an unreadable alternative stops the search"),
                () -> assertNull(exhaustedTaken.alternative(), "999 taken candidates exhaust the search"),
                () -> assertEquals("plan-taken: live", exhaustedTaken.detail(),
                        "the exhausted search keeps the detail without an alternative"));
    }

    @Test
    @DisplayName("A fixed identifier and an epic row start offer no alternative")
    void fixedIdentifiersGetNoAlternative() {
        PlanLocationPort location = createMock(PlanLocationPort.class);
        expect(location.locate("plan-taken")).andReturn(PlanLocationPort.Location.LIVE).anyTimes();
        replay(location);

        var fixed = refused(StartGate.recheck(recheck().planId("plan-taken")
                .mutability(StartGate.IdentifierMutability.FIXED).planLocation(location).build()));
        var row = refused(StartGate.recheck(recheck().planId("plan-taken").fromEpicRow(true)
                .planLocation(location).build()));

        verify(location);
        assertAll("no alternative",
                () -> assertNull(fixed.alternative(), "a fixed identifier gets none"),
                () -> assertNull(row.alternative(), "an epic row start gets none"));
    }

    @Test
    @DisplayName("A changeable identifier with a recipe-like prefix still gets a free alternative")
    void recipePrefixedChangeableIdentifierGetsAlternative() {
        PlanLocationPort location = createMock(PlanLocationPort.class);
        expect(location.locate("recipe-docs")).andReturn(PlanLocationPort.Location.LIVE);
        expect(location.locate("recipe-docs-1")).andReturn(PlanLocationPort.Location.FREE);
        replay(location);

        var taken = refused(StartGate.recheck(recheck().planId("recipe-docs").planLocation(location).build()));

        verify(location);
        assertAll("the recipe-prefixed changeable identifier",
                () -> assertEquals(StartGate.PLAN_ID_TAKEN, taken.reason(), "the taken changeable id is refused"),
                () -> assertEquals("recipe-docs-1", taken.alternative(),
                        "the changeable recipe-prefixed id gets an alternative"));
    }

    @Test
    @DisplayName("Should start the plan of an epic's own row, whose id a plan outside the epic is refused")
    void epicRowStartsItsOwnRow() {
        EpicQueueRowPort rows = createMock(EpicQueueRowPort.class);
        expect(rows.nonTerminalPlanIds()).andStubReturn(Set.of("plan-taken"));
        replay(rows);
        var fromTheRow = recheck().planId("plan-taken").epicQueueRows(rows).fromEpicRow(true).build();
        var fromOutside = recheck().planId("plan-taken").epicQueueRows(rows).fromEpicRow(false).build();

        assertInstanceOf(StartGate.Ready.class, StartGate.recheck(fromTheRow),
                "The epic should start the plan of its own row");
        assertEquals(StartGate.EPIC_POINTER_MISMATCH, refused(StartGate.recheck(fromOutside)).reason(),
                "Control: another start should be refused the id");
    }

    @Test
    @DisplayName("Should refuse each remaining re-check cause")
    void refusesEachRecheckCause() {
        var manifest = new SourceManifest(1, List.of(new Source("description_1", Kind.DESCRIPTION,
                "description-1.md", "operator", Trust.TRUSTED,
                List.of(new SourceFile("description-1.md", 1, SHA)), Instant.EPOCH, null, null, null)));
        var configFile = ".marshall/config/project.json";

        var lifecycle = refused(StartGate.recheck(recheck().lifecycle(LifecycleState.LIFECYCLE_CLOSED).build()));
        var missingSource = refused(StartGate.recheck(recheck().manifest(manifest)
                .missingSourceIds(Set.of("description_1")).build()));
        var lesson = refused(StartGate.recheck(recheck().lessonRefusal("claimed").build()));
        var emptyChanges = refused(StartGate.recheck(recheck().fromLocalChanges(true).localChangesEmpty(true)
                .build()));
        var landingFiles = refused(StartGate.recheck(recheck().fromLocalChanges(true).landing("landing.files")
                .build()));
        var invalidConfig = refused(StartGate.recheck(recheck().config(ConfigFacts.of(ConfigState.INVALID,
                configFile)).build()));

        assertEquals(StartGate.LIFECYCLE_CLOSED, lifecycle.reason(), "A closed lifecycle should refuse");
        assertEquals(StartGate.SOURCE_MISSING, missingSource.reason(), "A missing source should refuse");
        assertEquals(StartGate.LESSON_UNAVAILABLE, lesson.reason(),
                "A lesson source should refuse as lesson_unavailable");
        assertEquals("claimed", lesson.detail(), "The lesson refusal should name the mapped cause");
        assertEquals(StartGate.NO_LOCAL_CHANGES, emptyChanges.reason(),
                "An empty local-changes capture should refuse");
        assertEquals(StartGate.LANDING_NOT_COMMITTING, landingFiles.reason(),
                "Landing files should refuse a local-changes plan");
        assertEquals(StartGate.CONFIG_INVALID, invalidConfig.reason(), "An invalid configuration should refuse");
        assertEquals(configFile, invalidConfig.file(), "The refusal should name the invalid file");
    }

    @Test
    @DisplayName("Should refuse a not-writable pull request head and admit a writable one")
    void refusesNotWritablePullRequestHead() {
        var refusedHead = refused(StartGate.recheck(recheck()
                .prHeadRefusal(StartGate.HEAD_NOT_WRITABLE).build()));
        var admitted = StartGate.recheck(recheck().build());

        assertEquals(StartGate.HEAD_NOT_WRITABLE, refusedHead.reason(),
                "A non-writable head should refuse with head_not_writable");
        assertInstanceOf(StartGate.Ready.class, admitted, "A writable head should leave the re-check ready");
    }

    @Test
    @DisplayName("Should refuse an unscreened or suspicious external source")
    void refusesUnscreenedOrSuspiciousSource() {
        var untrusted = new SourceManifest(1, List.of(new Source("issue_1", Kind.ISSUE,
                "https://github.com/o/r/issues/1", "https://github.com/o/r/issues/1",
                SourceManifest.Trust.UNTRUSTED,
                List.of(new SourceFile("issues/x/issue.md", 1, SHA)), Instant.EPOCH,
                SourceManifest.Verdict.UNSCREENED, null, null)));
        var suspicious = new SourceManifest(1, List.of(new Source("issue_1", Kind.ISSUE,
                "https://github.com/o/r/issues/1", "https://github.com/o/r/issues/1",
                SourceManifest.Trust.UNTRUSTED,
                List.of(new SourceFile("issues/x/issue.md", 1, SHA)), Instant.EPOCH,
                SourceManifest.Verdict.SUSPICIOUS, null, null)));

        assertEquals(StartGate.SOURCE_UNSCREENED,
                refused(StartGate.recheck(recheck().manifest(untrusted).build())).reason(),
                "An unscreened source should refuse");
        assertEquals(StartGate.SOURCE_SUSPICIOUS,
                refused(StartGate.recheck(recheck().manifest(suspicious).build())).reason(),
                "A suspicious source should refuse");
    }
}
