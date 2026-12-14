/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.AuditRecord;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.runtime.start.StalledScopeDetector.Cause;
import de.planmarshall.runtime.start.StalledScopeDetector.StalledHold;
import de.planmarshall.runtime.start.StalledScopeDetector.View;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * Proves that the builders of {@link View}, {@link StalledHold}, {@link Awaited} and {@link CorrelationIds} build the
 * values their canonical constructors build, including their null refusals. The ids and the instants are generated;
 * the status is a real plan status. The hold built here with an {@link Awaited} and with all four correlation ids is
 * the matched control of the detector's fixtures, which carry neither.
 */
@EnableGeneratorController
@DisplayName("StalledScopeDetector builders")
class StalledScopeDetectorRecordsTest {

    /** Fixture: a fixture state name, not a contract value; any state that awaits no event serves. */
    private static final String STATE = "execute.review";

    private static WorkflowStatus status() {
        var at = instant();
        return WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN)
                .scopeId(RuntimeGenerators.planIds().next())
                .phase("phase-5-execute")
                .state(STATE)
                .callStack(List.of())
                .policyCounters(Map.of())
                .waiverRequests(List.of())
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .createdAt(at)
                .phaseEnteredAt(at)
                .updatedAt(at)
                .retained(Map.of())
                .build();
    }

    /** @return a generated instant */
    private static Instant instant() {
        return Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 2_000_000_000L).next());
    }

    /** @return an awaited of one wait, with every member set */
    private static Awaited awaited() {
        return new Awaited(Awaited.Kind.WAIT, RuntimeGenerators.words().next(), instant(),
                Duration.ofSeconds(Generators.longs(1, 3_600).next()), instant());
    }

    /** @return the four correlation ids, all set */
    private static CorrelationIds correlationIds() {
        return new CorrelationIds(RuntimeGenerators.words().next(), RuntimeGenerators.words().next(),
                RuntimeGenerators.words().next(), RuntimeGenerators.words().next());
    }

    /** @return a stalled hold with its position, its awaited and its correlation ids, every member set */
    private static StalledHold stalledHold() {
        var callSite = RuntimeGenerators.words().next();
        var deeperCallSite = RuntimeGenerators.words().next();
        return new StalledHold(AuditRecord.Scope.PLAN, RuntimeGenerators.planIds().next(), STATE,
                Cause.NO_PROGRESS, instant(), Generators.longs(0, 100_000).next(),
                List.of(callSite, deeperCallSite), Generators.integers(1, 100).next(), awaited(),
                correlationIds());
    }

    @Test
    @DisplayName("the builder builds the view the constructor builds")
    void viewBuilderEqualsConstructor() {
        var projectId = RuntimeGenerators.projectIds().next();
        var status = status();
        var operatorWait = Generators.booleans().next();
        var otherHold = Generators.booleans().next();
        var awaitsExternalEvent = Generators.booleans().next();

        var constructed = new View(projectId, status, operatorWait, otherHold, awaitsExternalEvent);
        var built = View.builder()
                .projectId(projectId)
                .status(status)
                .operatorWait(operatorWait)
                .otherHold(otherHold)
                .awaitsExternalEvent(awaitsExternalEvent)
                .build();

        assertEquals(constructed, built, "the builder builds the same view");
    }

    @Test
    @DisplayName("the view derives its paused fact from the stored pause record")
    void viewDerivesPausedFromTheRecord() {
        var projectId = RuntimeGenerators.projectIds().next();
        var running = status();
        var at = running.updatedAt();
        var paused = running.toBuilder().pause(PlanPauseRecord.builder()
                .point(PlanPauseRecord.AFTER_TASK)
                .requestedAt(at)
                .reachedAt(at)
                .channel(PlanPauseRecord.CLI)
                .build()).build();

        assertAll(
                () -> assertFalse(View.of(projectId, running).paused(), "a running status is not paused"),
                () -> assertTrue(View.of(projectId, paused).paused(), "a reached pause record is paused"));
    }

    @Test
    @DisplayName("the builder refuses a missing project id like the constructor")
    void viewBuilderRefusesMissingProjectId() {
        var builder = View.builder();
        var refusal = assertThrows(NullPointerException.class, builder::build,
                "the builder names the missing project id");

        assertEquals("projectId", refusal.getMessage(), "the refusal names the project id");
    }

    @Test
    @DisplayName("the builder builds the stalled hold the constructor builds, with its position and ids kept")
    void stalledHoldBuilderEqualsConstructor() {
        var constructed = stalledHold();

        var built = StalledHold.builder()
                .scopeType(constructed.scopeType())
                .scopeId(constructed.scopeId())
                .state(constructed.state())
                .cause(constructed.cause())
                .idleSince(constructed.idleSince())
                .idleSeconds(constructed.idleSeconds())
                .callPath(constructed.callPath())
                .instanceVersion(constructed.instanceVersion())
                .awaited(constructed.awaited())
                .correlationIds(constructed.correlationIds())
                .build();

        assertAll(
                () -> assertEquals(constructed, built, "the builder builds the same stalled hold"),
                () -> assertEquals(constructed.callPath(), built.callPath(), "the control keeps its call path"),
                () -> assertNotNull(built.awaited(), "the control keeps its awaited"),
                () -> assertNotNull(built.correlationIds(), "the control keeps its correlation ids"));
    }

    @Test
    @DisplayName("the builder refuses a missing scope type like the constructor")
    void stalledHoldBuilderRefusesMissingScopeType() {
        var builder = StalledHold.builder();
        var refusal = assertThrows(NullPointerException.class, builder::build,
                "the builder names the missing scope type");

        assertEquals("scopeType", refusal.getMessage(), "the refusal names the scope type");
    }

    @Test
    @DisplayName("the builder refuses a missing call path like the constructor")
    void stalledHoldRefusesMissingCallPath() {
        var builder = StalledHold.builder()
                .scopeType(AuditRecord.Scope.PLAN)
                .scopeId(RuntimeGenerators.planIds().next())
                .state(STATE)
                .cause(Cause.NO_PROGRESS)
                .idleSince(instant())
                .idleSeconds(Generators.longs(0, 100_000).next());
        var refusal = assertThrows(NullPointerException.class, builder::build,
                "the builder names the missing call path");

        assertEquals("callPath", refusal.getMessage(), "the refusal names the call path");
    }

    @Test
    @DisplayName("the awaited builder builds the awaited the constructor builds")
    void awaitedBuilderEqualsConstructor() {
        var constructed = awaited();

        var built = Awaited.builder()
                .kind(constructed.kind())
                .id(constructed.id())
                .since(constructed.since())
                .duration(constructed.duration())
                .lastObservedChange(constructed.lastObservedChange())
                .build();

        assertEquals(constructed, built, "the builder builds the same awaited");
    }

    @Test
    @DisplayName("an awaited without its kind, its id or the instant it began is refused")
    void awaitedRefusesMissingValues() {
        var value = awaited();
        var kind = value.kind();
        var id = value.id();
        var since = value.since();
        var duration = value.duration();
        var lastObservedChange = value.lastObservedChange();
        var withoutKind = Awaited.builder().id(id).since(since);

        assertAll(
                () -> assertThrows(NullPointerException.class,
                        () -> new Awaited(null, id, since, duration, lastObservedChange),
                        "an awaited needs its kind"),
                () -> assertThrows(NullPointerException.class,
                        () -> new Awaited(kind, null, since, duration, lastObservedChange),
                        "an awaited needs its id"),
                () -> assertThrows(NullPointerException.class,
                        () -> new Awaited(kind, id, null, duration, lastObservedChange),
                        "an awaited needs the instant it began"),
                () -> assertThrows(NullPointerException.class, withoutKind::build,
                        "the awaited builder names the missing kind"));
    }

    @Test
    @DisplayName("the correlation-id builder builds the correlation ids the constructor builds")
    void correlationIdsBuilderEqualsConstructor() {
        var constructed = correlationIds();

        var built = CorrelationIds.builder()
                .transactionId(constructed.transactionId())
                .jobId(constructed.jobId())
                .queueTaskId(constructed.queueTaskId())
                .generationId(constructed.generationId())
                .build();

        assertEquals(constructed, built, "the builder builds the same correlation ids");
    }
}
