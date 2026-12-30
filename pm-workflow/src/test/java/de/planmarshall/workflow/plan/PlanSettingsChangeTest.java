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

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.isNull;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import de.planmarshall.core.config.SettingsConflict;
import de.planmarshall.core.log.CoreLogMessages;
import de.planmarshall.core.role.ModelCatalogue;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.spi.EpicToldPort;
import de.planmarshall.core.store.EpicLinkage;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.MessageEvent;
import de.planmarshall.core.store.PlanOverrides;
import de.planmarshall.core.store.PlanOverridesStore;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.engine.CompositionEvent;
import de.planmarshall.workflow.engine.InstancePosition;
import de.planmarshall.workflow.epic.EpicPlanFollow;
import de.planmarshall.workflow.epic.PlanFollow;
import de.planmarshall.workflow.plan.PlanInstanceHeader.Lane;
import de.planmarshall.workflow.plan.PlanSettingsChange.Composed;
import de.planmarshall.workflow.plan.PlanSettingsChange.InstanceComposition;
import de.planmarshall.workflow.plan.PlanSettingsChange.Refusal;
import de.planmarshall.workflow.plan.PlanSettingsChange.Result;
import de.planmarshall.workflow.task.TestLocks;
import de.planmarshall.workflow.verify.DeclarationBounds;

/**
 * A change of a plan's own settings (PM-WF-25; Store Schemas § Plan Overrides): the validation of the values, the
 * position rule before the write, the conflict against the revision the operator read, the composed version of the event
 * {@code override}, and the unchanged document after a refusal.
 * <p>
 * The project and plan ids, the channel and the values are the fixture's contract; the instants are fixed.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Plan settings change")
class PlanSettingsChangeTest {

    private static final String PROJECT = "project-" + CoreGenerators.lowerCaseWords(3, 10).next();
    private static final String PLAN = "plan-" + CoreGenerators.lowerCaseWords(3, 10).next();
    private static final String HARNESS = "opencode";
    private static final String MODEL = "model-" + CoreGenerators.lowerCaseWords(3, 10).next();
    private static final Instant AT = Instant.ofEpochSecond(
            Generators.longs(1_700_000_000L, 1_800_000_000L).next());
    private static final Clock CLOCK = Clock.fixed(AT, ZoneOffset.UTC);

    @TempDir
    Path base;

    private TestLocks locks;
    private JournalScope scope;
    private PlanOverridesStore store;
    private PlanInstanceStore instances;
    private List<AuditEvent> events;
    private PlanSettingsChange.Validation validation;

    @BeforeEach
    void setUp() {
        locks = new TestLocks();
        scope = JournalScope.plan(base, PROJECT, PLAN);
        store = new PlanOverridesStore(scope);
        instances = new PlanInstanceStore(scope);
        events = new ArrayList<>();
        validation = new PlanSettingsChange.Validation(LandingVariantValidation.Project.known(true, false),
                new ModelCatalogue(Map.of(HARNESS, Set.of(MODEL))), Set.of(HARNESS), Set.of("sonar"), false,
                Lane.DEEP);
        try {
            Files.createDirectories(scope.journalFile().getParent());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static PlanOverrides values(Map<String, PlanOverrides.Role> roles, Map<PlanOverrides.Axis, String> axes,
            PlanOverrides.Providers providers) {
        return PlanOverrides.builder()
                .roles(roles)
                .axes(axes)
                .integrations(Map.of())
                .providers(providers)
                .build();
    }

    private InstanceComposition composition(Composed answer) {
        InstanceComposition composition = createMock(InstanceComposition.class);
        expect(composition.compose(anyObject())).andReturn(answer);
        replay(composition);
        return composition;
    }

    private Result change(PlanOverrides values, long revision, InstanceComposition composition) {
        return change(values, revision, composition, validation);
    }

    private Result change(PlanOverrides values, long revision, InstanceComposition composition,
            PlanSettingsChange.Validation checked) {
        try (var lock = locks.openTransaction()) {
            lock.acquire(scope.lockKey());
            var transaction = ScopeTransaction.open(lock, scope, events::add, CLOCK);
            var result = PlanSettingsChange.change(store, transaction, PLAN, values, revision, "cli", null, AT,
                    composition, checked);
            if (result instanceof Result.Applied) {
                transaction.commit();
            }
            return result;
        }
    }

    private static PlanOverrides withRole(String harness, String model) {
        return values(Map.of("implement", new PlanOverrides.Role(harness, model, null)), Map.of(),
                PlanOverrides.Providers.none());
    }

    private static PlanOverrides withAxis(PlanOverrides.Axis axis, String variant) {
        return values(Map.of("implement", new PlanOverrides.Role(HARNESS, MODEL, null)), Map.of(axis, variant),
                PlanOverrides.Providers.none());
    }

    private static PlanInstance composed(CompositionResult result) {
        return assertInstanceOf(CompositionResult.Composed.class, result, "the composition yields an instance")
                .instance();
    }

    /**
     * Composes and stores versions 1 and 2 of the plan with the real composer, so the change composes after a stored
     * version 2 and answers version 3.
     *
     * @return the stored version 2
     */
    private PlanInstance storedVersionTwo() {
        return storedVersionTwo(Lane.DEEP);
    }

    private PlanInstance storedVersionTwo(Lane lane) {
        var composer = PlanFixtures.composer();
        var first = composed(composer.compose(PlanFixtures.request(PLAN, CompositionEvent.START,
                PlanFixtures.facts().lane(lane).build(), null, List.of(),
                InstancePosition.at("finalize.push-barrier"))));
        var second = composed(composer.compose(PlanFixtures.request(PLAN, CompositionEvent.OVERRIDE,
                PlanFixtures.asking(PlanFacts.Level.PLAN, PlanFixtures.QUESTIONS_ONLY).lane(lane).build(), first,
                List.of(), InstancePosition.at("finalize.push-barrier"))));
        storeInstance(first, null);
        storeInstance(second, first);
        return second;
    }

    private void storeInstance(PlanInstance instance, @Nullable PlanInstance previous) {
        var texts = PlanFixtures.subUnits().stream().map(subUnit -> new SubUnitText(subUnit.reference(),
                PlanFixtures.subUnitText(Objects.requireNonNull(subUnit.reference().file(), "file")))).toList();
        try (var lock = locks.openTransaction()) {
            lock.acquire(scope.lockKey());
            var transaction = ScopeTransaction.open(lock, scope, events::add, CLOCK);
            instances.recordComposed(transaction, instance, texts,
                    CompositionRecord.composed(instance, previous, AT));
            transaction.commit();
        }
    }

    private PlanSettingsChange.EngineComposition realComposition(PlanInstance previous) {
        return realComposition(previous, Lane.DEEP);
    }

    private PlanSettingsChange.EngineComposition realComposition(PlanInstance previous, Lane lane) {
        return new PlanSettingsChange.EngineComposition(PlanFixtures.composer().composer(), PlanFixtures.request(PLAN,
                CompositionEvent.OVERRIDE, PlanFixtures.facts().lane(lane).build(), previous, List.of(),
                InstancePosition.at("finalize.merge-queue-wait")), validation.project(), PlanInstanceHeader.Posture.FULL);
    }

    private PlanSettingsChange.Validation validationFor(Lane lane) {
        return new PlanSettingsChange.Validation(validation.project(), validation.catalogue(),
                validation.enrolledHarnesses(), validation.availableProviders(), validation.worktreeExists(), lane);
    }

    @Test
    @DisplayName("the composition takes the lower-level posture when the document sets none")
    void clearingPostureUsesLowerLevel() {
        var written = PlanOverrides.builder()
                .revision(1)
                .roles(Map.of())
                .axes(Map.of())
                .integrations(Map.of())
                .providers(PlanOverrides.Providers.none())
                .updatedAt(AT)
                .updatedBy(new PlanOverrides.UpdatedBy(PlanOverrides.Channel.CLI, null))
                .build();

        var facts = PlanSettingsChange.EngineComposition.factsWith(PlanFixtures.facts().build(), written,
                PlanInstanceHeader.Posture.STANDARD);

        assertEquals(PlanInstanceHeader.Posture.STANDARD, facts.posture(),
                "The lower-level posture replaces the old plan posture");
    }

    @Test
    @DisplayName("a harness the machine has not enrolled is refused with its name")
    void harnessNotEnrolled() {
        var values = withRole("unknown-harness", MODEL);

        var result = change(values, PlanOverrides.NO_DOCUMENT,
                composition(new Composed.Version(2)));

        var refused = assertInstanceOf(Result.Refused.class, result, "an unenrolled harness is refused");
        assertAll("the harness",
                () -> assertEquals(Refusal.HARNESS_NOT_ENROLLED, refused.refusal(), "the refusal names the harness"),
                () -> assertEquals(PlanOverrides.NO_DOCUMENT, store.read().revision(),
                        "a refusal writes nothing"));
    }

    @Test
    @DisplayName("a model the catalogue does not allow is refused model_not_allowed")
    void modelNotAllowed() {
        var values = withRole(HARNESS, "another-model");

        var result = change(values, PlanOverrides.NO_DOCUMENT, composition(new Composed.Version(2)));

        var refused = assertInstanceOf(Result.Refused.class, result, "an unallowed model is refused");
        assertEquals(Refusal.MODEL_NOT_ALLOWED, refused.refusal(), "the refusal is model_not_allowed");
    }

    @Test
    @DisplayName("a provider that is not available is refused")
    void providerUnavailable() {
        var values = values(Map.of(), Map.of(),
                new PlanOverrides.Providers(List.of("codex"), List.of()));

        var result = change(values, PlanOverrides.NO_DOCUMENT, composition(new Composed.Version(2)));

        var refused = assertInstanceOf(Result.Refused.class, result, "an unavailable provider is refused");
        assertEquals(Refusal.PROVIDER_UNAVAILABLE, refused.refusal(), "the refusal names the provider");
    }

    @Test
    @DisplayName("a landing variant the project cannot bind is refused")
    void landingVariantRefused() {
        var withoutProvider = new PlanSettingsChange.Validation(LandingVariantValidation.Project.known(false, false),
                new ModelCatalogue(Map.of()), Set.of(HARNESS), Set.of(), false, Lane.DEEP);
        var values = values(Map.of(), Map.of(PlanOverrides.Axis.LANDING, "landing.pull-request"),
                PlanOverrides.Providers.none());
        var composition = composition(new Composed.Version(2));
        try (var lock = locks.openTransaction()) {
            lock.acquire(scope.lockKey());
            var transaction = ScopeTransaction.open(lock, scope, events::add, CLOCK);

            var result = PlanSettingsChange.change(store, transaction, PLAN, values, PlanOverrides.NO_DOCUMENT, "cli",
                    null, AT, composition, withoutProvider);

            var refused = assertInstanceOf(Result.Refused.class, result, "the landing variant is refused");
            assertEquals(Refusal.LANDING_VARIANT_REFUSED, refused.refusal(), "the refusal names the landing");
        }
    }

    @Test
    @DisplayName("a version that does not contain the plan's position is refused and nothing is written")
    void positionNotContained() {
        var previous = storedVersionTwo();
        var result = change(withAxis(PlanOverrides.Axis.ASKING, PlanFixtures.EVERY_PHASE), PlanOverrides.NO_DOCUMENT,
                realComposition(previous));

        var refused = assertInstanceOf(Result.Refused.class, result, "the position's refusal is kept");
        assertAll("the position",
                () -> assertEquals(Refusal.POSITION_NOT_CONTAINED, refused.refusal(), "the refusal names the position"),
                () -> assertEquals(PlanOverrides.NO_DOCUMENT, store.read().revision(),
                        "a position refusal writes nothing"));
    }

    @Test
    @DisplayName("a change against an older revision is refused with the current document")
    void conflictCarriesTheCurrentValue() {
        change(withRole(HARNESS, MODEL), PlanOverrides.NO_DOCUMENT, composition(new Composed.Version(2)));
        var values = withRole(HARNESS, MODEL);
        var composition = composition(new Composed.Version(3));

        var thrown = assertThrows(SettingsConflict.class,
                () -> change(values, PlanOverrides.NO_DOCUMENT, composition),
                "a change against an older revision is refused");

        assertAll("the conflict",
                () -> assertEquals(0L, thrown.expectedRevision(), "the conflict names the operator's revision"),
                () -> assertEquals(1L, thrown.currentRevision(), "the conflict names the current revision"),
                () -> assertEquals(1L, store.read().revision(), "the document is unchanged"));
    }

    @Test
    @DisplayName("a base branch change after the worktree exists is refused base_branch_fixed")
    void baseBranchFixedAfterTheWorktree() {
        var withMain = PlanOverrides.builder()
                .roles(Map.of()).axes(Map.of()).integrations(Map.of())
                .providers(PlanOverrides.Providers.none()).baseBranch("main").build();
        change(withMain, PlanOverrides.NO_DOCUMENT, composition(new Composed.Version(2)));
        var withOther = PlanOverrides.builder()
                .roles(Map.of()).axes(Map.of()).integrations(Map.of())
                .providers(PlanOverrides.Providers.none()).baseBranch("other").build();
        var afterWorktree = new PlanSettingsChange.Validation(validation.project(), validation.catalogue(),
                validation.enrolledHarnesses(), validation.availableProviders(), true, validation.lane());

        var result = change(withOther, 1L, composition(new Composed.Version(3)), afterWorktree);

        var refused = assertInstanceOf(Result.Refused.class, result, "the base branch is not fixed yet");
        assertEquals(Refusal.BASE_BRANCH_FIXED, refused.refusal(), "the refusal is base_branch_fixed");
    }

    @Test
    @DisplayName("an accepted change writes the next revision, composes it and audits it")
    // S5778 presumes a checked exception; the refusal here is an unchecked IllegalArgumentException.
    @SuppressWarnings("java:S5778")
    void appliedChangeComposesAndAudits() {
        var previous = storedVersionTwo();
        var result = assertInstanceOf(Result.Applied.class, change(
                withAxis(PlanOverrides.Axis.ASKING, PlanFixtures.QUESTIONS_ONLY), PlanOverrides.NO_DOCUMENT,
                realComposition(previous)), "the change is applied");

        assertAll("the applied change",
                () -> assertEquals(3, result.instanceVersion(), "the composer's version is answered"),
                () -> assertEquals(1L, result.document().revision(), "the document is at its next revision"),
                () -> assertEquals(1L, store.read().revision(), "the document is durable"),
                () -> assertTrue(events.stream().anyMatch(event -> AuditEvent.PLAN_SETTINGS_CHANGED
                        .equals(event.event())), "the change is audited"),
                () -> assertThrows(IllegalArgumentException.class, () -> new PlanSettingsChange.EngineComposition(
                                PlanFixtures.composer().composer(), PlanFixtures.request(PLAN, CompositionEvent.WAIVER,
                                        PlanFixtures.facts().build(), previous, List.of(),
                                        InstancePosition.at("finalize.push-barrier")),
                                validation.project(), PlanInstanceHeader.Posture.FULL),
                        "the engine composition requires the override event"));
    }

    @Test
    @DisplayName("a settings change appends the inbox record after the caller's commit and moves no queue row")
    void settingsChangeTellsTheEpicAfterTheCommit() {
        var previous = storedVersionTwo();
        var directory = base.resolve("epics").resolve("epic-a");
        var rows = new EpicQueueStore(createDirectories(directory), LockKey.epic(base, PROJECT, "epic-a"), locks);
        var row = rows.create(position -> EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION).planId(PLAN).ordinal("PLAN-" + PLAN).position(position)
                .status(EpicQueueRow.Status.RUNNING).prerequisites(List.of())
                .declaredSurface(new EpicQueueRow.DeclaredSurface(List.of(PLAN + ".java"), List.of()))
                .specSection("surface-check").doneWhen("the row follows the plan to its end")
                .stagedAt(AT).updatedAt(AT).build());
        var revisionWhenTold = new ArrayList<Long>();
        EpicToldPort port = createMock(EpicToldPort.class);
        expect(port.linkage(PLAN)).andReturn(EpicLinkage.State.ORCHESTRATED);
        expect(port.appendMessage(eq(AT), eq(new MessageEvent.Sender(MessageEvent.Scope.PLAN, PLAN)),
                eq(MessageEvent.Kind.SETTINGS_CHANGED), anyString(), anyString(), isNull())).andAnswer(() -> {
            revisionWhenTold.add(store.read().revision());
            return null;
        });
        replay(port);

        try (var lock = locks.openTransaction()) {
            lock.acquire(scope.lockKey());
            var transaction = ScopeTransaction.open(lock, scope, events::add, CLOCK);
            PlanSettingsChange.change(store, transaction, PLAN,
                    withAxis(PlanOverrides.Axis.ASKING, PlanFixtures.QUESTIONS_ONLY), PlanOverrides.NO_DOCUMENT, "cli",
                    null, AT, realComposition(previous), validation, new EpicPlanFollow(rows, port));
            transaction.commit();
        }

        assertAll("the settings change told to the epic",
                () -> assertEquals(List.of(1L), revisionWhenTold,
                        "the epic is told after the caller's commit"),
                () -> assertEquals(row, rows.read(PLAN).orElseThrow(), "a settings change moves no queue row"));
        verify(port);
    }

    @Test
    @DisplayName("a settings change that is rolled back tells the epic nothing")
    void rolledBackSettingsChangeTellsNothing() {
        var previous = storedVersionTwo();
        PlanFollow follow = createMock(PlanFollow.class);
        replay(follow);

        try (var lock = locks.openTransaction()) {
            lock.acquire(scope.lockKey());
            var transaction = ScopeTransaction.open(lock, scope, events::add, CLOCK);
            PlanSettingsChange.change(store, transaction, PLAN,
                    withAxis(PlanOverrides.Axis.ASKING, PlanFixtures.QUESTIONS_ONLY), PlanOverrides.NO_DOCUMENT, "cli",
                    null, AT, realComposition(previous), validation, follow);
        }

        assertEquals(PlanOverrides.NO_DOCUMENT, store.read().revision(), "nothing was written by the rollback");
        verify(follow);
    }

    @Test
    @DisplayName("a follow that fails leaves the settings change written")
    void failingFollowLeavesTheSettingsWritten() {
        var previous = storedVersionTwo();
        PlanFollow follow = createMock(PlanFollow.class);
        follow.onSettingsChanged(eq(PLAN), anyString(), eq("cli"), isNull(), eq(AT));
        expectLastCall().andThrow(new IllegalStateException("the epic could not be told"));
        replay(follow);

        try (var lock = locks.openTransaction()) {
            lock.acquire(scope.lockKey());
            var transaction = ScopeTransaction.open(lock, scope, events::add, CLOCK);
            PlanSettingsChange.change(store, transaction, PLAN,
                    withAxis(PlanOverrides.Axis.ASKING, PlanFixtures.QUESTIONS_ONLY), PlanOverrides.NO_DOCUMENT, "cli",
                    null, AT, realComposition(previous), validation, follow);
            assertThrows(IllegalStateException.class, transaction::commit,
                    "the failure of the follow reaches the caller");
        }

        assertEquals(1L, store.read().revision(), "the settings change is durable behind the failure");
        verify(follow);
    }

    @Test
    @DisplayName("a follow that fails on I/O is logged by the commit as PM_CORE-103 and leaves the change written")
    void followFailingOnInputOutputIsLogged() {
        var previous = storedVersionTwo();
        PlanFollow follow = createMock(PlanFollow.class);
        follow.onSettingsChanged(eq(PLAN), anyString(), eq("cli"), isNull(), eq(AT));
        expectLastCall().andThrow(new UncheckedIOException(new IOException("the inbox cannot be appended to")));
        replay(follow);

        try (var lock = locks.openTransaction()) {
            lock.acquire(scope.lockKey());
            var transaction = ScopeTransaction.open(lock, scope, events::add, CLOCK);
            PlanSettingsChange.change(store, transaction, PLAN,
                    withAxis(PlanOverrides.Axis.ASKING, PlanFixtures.QUESTIONS_ONLY), PlanOverrides.NO_DOCUMENT, "cli",
                    null, AT, realComposition(previous), validation, follow);
            transaction.commit();
        }

        assertEquals(1L, store.read().revision(), "the settings change is durable behind the failure");
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                CoreLogMessages.WARN.AFTER_COMMIT_ACTION_FAILED.resolveIdentifierString());
        verify(follow);
    }

    private static Path createDirectories(Path directory) {
        try {
            return Files.createDirectories(directory);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    @DisplayName("an override of the landing axis of an adopt plan is refused axis_bound")
    void adoptPlanLandingOverrideRefused() {
        var previous = storedVersionTwo(Lane.ADOPT);

        var result = change(withAxis(PlanOverrides.Axis.LANDING, "landing.pull-request"), PlanOverrides.NO_DOCUMENT,
                realComposition(previous, Lane.ADOPT), validationFor(Lane.ADOPT));

        var refused = assertInstanceOf(Result.Refused.class, result, "an adopt plan's landing override is refused");
        assertAll("the axis bound refusal",
                () -> assertEquals(Refusal.AXIS_BOUND, refused.refusal(), "the refusal is axis_bound"),
                () -> assertEquals("landing", refused.detail(), "the refusal names the landing axis"),
                () -> assertEquals(PlanOverrides.NO_DOCUMENT, store.read().revision(),
                        "a refusal writes nothing"));
    }

    @Test
    @DisplayName("the landing override on a plan that is not adopt composes a new version")
    void landingOverrideOnNonAdoptComposes() {
        var previous = storedVersionTwo();

        var result = assertInstanceOf(Result.Applied.class, change(
                withAxis(PlanOverrides.Axis.LANDING, "landing.pull-request"), PlanOverrides.NO_DOCUMENT,
                realComposition(previous), validationFor(Lane.DEEP)), "the landing override composes");

        assertAll("the composed landing override",
                () -> assertEquals(3, result.instanceVersion(), "the composer's next version is answered"),
                () -> assertEquals(1L, store.read().revision(), "the document is written at the next revision"));
    }

    @Test
    @DisplayName("a method override of an adopt plan composes a new version")
    void adoptPlanMethodOverrideComposes() {
        var previous = storedVersionTwo(Lane.ADOPT);

        var result = assertInstanceOf(Result.Applied.class, change(
                withAxis(PlanOverrides.Axis.METHOD, DeclarationBounds.METHOD_TEST_FIRST), PlanOverrides.NO_DOCUMENT,
                realComposition(previous, Lane.ADOPT), validationFor(Lane.ADOPT)), "the method override composes");

        assertAll("the composed method override",
                () -> assertEquals(3, result.instanceVersion(), "the composer's next version is answered"),
                () -> assertEquals(1L, store.read().revision(), "the document is written at the next revision"));
    }

    @Test
    @DisplayName("an asking override of an adopt plan composes a new version")
    void adoptPlanAskingOverrideComposes() {
        var previous = storedVersionTwo(Lane.ADOPT);

        var result = assertInstanceOf(Result.Applied.class, change(
                withAxis(PlanOverrides.Axis.ASKING, PlanFixtures.QUESTIONS_ONLY), PlanOverrides.NO_DOCUMENT,
                realComposition(previous, Lane.ADOPT), validationFor(Lane.ADOPT)), "the asking override composes");

        assertAll("the composed asking override",
                () -> assertEquals(3, result.instanceVersion(), "the composer's next version is answered"),
                () -> assertEquals(1L, store.read().revision(), "the document is written at the next revision"));
    }
}
