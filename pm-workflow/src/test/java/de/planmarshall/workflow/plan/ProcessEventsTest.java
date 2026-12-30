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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.Firing;
import de.planmarshall.core.store.HarnessUsage;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.Measurement;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.PlanHistoryLine;
import de.planmarshall.core.store.PlanHistoryLine.Event;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.ServedModels;
import de.planmarshall.core.store.StepRecord;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.workflow.engine.CompositionEvent;
import de.planmarshall.workflow.engine.InstancePosition;
import de.planmarshall.workflow.plan.ProcessEvents.Name;

/**
 * The events of a plan's process (Runtime &amp; Interaction Model § Events of the Process): history lines after a
 * cursor carry their node id and derived state in order, each activity change yields one event, a burst of token
 * changes yields one latest figure per interval, and a name outside the closed set is refused.
 */
@EnableGeneratorController
@DisplayName("Process events")
class ProcessEventsTest {

    private static final Instant T0 = Instant.parse("2026-10-29T08:00:00Z");
    private static final String PLAN_ID = PlanFixtures.PLAN_ID;

    private static PlanInstance outline() {
        var start = PlanFixtures.perLaneComposer().compose(PlanFixtures.perLaneRequest(CompositionEvent.START,
                PlanFixtures.facts().lane(PlanInstanceHeader.Lane.DEEP).build(), null,
                InstancePosition.at("init.ready")));
        var first = ((CompositionResult.Composed) start).instance();
        var outline = PlanFixtures.perLaneComposer().compose(PlanFixtures.perLaneRequest(CompositionEvent.OUTLINE,
                PlanFixtures.facts().lane(PlanInstanceHeader.Lane.DEEP).build(), first,
                InstancePosition.at("outline.deep")));
        return ((CompositionResult.Composed) outline).instance();
    }

    private static WorkflowStatus status(String state, PlanPauseRecord pause, Map<String, StepRecord> steps) {
        var builder = WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN)
                .scopeId(PLAN_ID)
                .phase("phase-4-plan")
                .state(state)
                .callStack(List.of())
                .instanceVersion(2)
                .policyCounters(Map.of())
                .waiverRequests(List.of())
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .steps(steps)
                .createdAt(T0)
                .phaseEnteredAt(T0)
                .updatedAt(T0)
                .retained(Map.of());
        if (pause != null) {
            builder.pause(pause);
        }
        return builder.build();
    }

    private static PlanHistoryLine line(long seq, Event event, String node, List<String> callPath, String outcome,
            int version) {
        return PlanHistoryLine.of(seq, event, node, callPath, "phase-4-plan", outcome, version, T0.plusSeconds(seq));
    }

    private static MetricsRow row(long tokens) {
        var usage = new HarnessUsage(Measurement.measured(tokens), Measurement.measured(0),
                Measurement.measured(0), Measurement.measured(0), Measurement.measured(0),
                Measurement.measured(0), null, null);
        return MetricsRow.builder()
                .queueTaskId("qt-%016x".formatted(tokens + 1))
                .attempt(1)
                .role(Generators.letterStrings(4, 10).next().toLowerCase(Locale.ROOT))
                .jobId("l-0000000000000001")
                .generationId("l-0000000000000001")
                .harness("opencode")
                .harnessVersion("1.0")
                .model(Generators.letterStrings(4, 10).next().toLowerCase(Locale.ROOT))
                .effort(null)
                .servedModels(ServedModels.unmeasured())
                .form(MetricsRow.Form.FRESH)
                .phase(MetricsRow.Phase.PHASE_5_EXECUTE)
                .stepId(null)
                .envelopeId(null)
                .predictedCost(null)
                .yieldReason(null)
                .outcome(MetricsRow.Outcome.SUBMITTED)
                .continuation(null)
                .causeClass(MetricsRow.CauseClass.BENIGN)
                .spendClass(MetricsRow.SpendClass.SUBMITTED)
                .population(MetricsRow.Population.MODEL_JOB)
                .usage(usage)
                .durationMs(null)
                .durationBasis(MetricsRow.DurationBasis.PROCESS)
                .queuedMs(null)
                .consultationOf(null)
                .recordedAt(T0)
                .build();
    }

    @Test
    @DisplayName("a fixture history yields the events in order with their node ids and derived states")
    void historyEventsInOrder() {
        var instance = outline();
        var history = List.of(
                line(1, Event.ENTERED, "init.ready", List.of(), null, 2),
                line(2, Event.LEFT, "init.ready", List.of(), "deep", 2),
                line(3, Event.ENTERED, "phases.plan", List.of(), null, 2),
                line(4, Event.CALLED, "phase-plan", List.of(), null, 2),
                line(5, Event.ENTERED, "phase-plan.begin", List.of("phase-plan"), null, 2),
                line(6, Event.LEFT, "phase-plan.begin", List.of("phase-plan"), "done", 2),
                line(7, Event.RETURNED, "phase-plan", List.of(), "done", 2),
                line(8, Event.INSTANCE, "plan", List.of(), null, 3));
        var status = status("phases.plan", null, Map.of());
        var cursor = ProcessEvents.Cursor.empty()
                .toBuilder()
                .activity("running")
                .tokens(PlanTokens.empty(PLAN_ID))
                .build();

        var batch = ProcessEvents.derive(instance, history, cursor, status, PlanTokens.empty(PLAN_ID), T0);

        var events = batch.events();
        assertAll(
                () -> assertEquals(List.of(Name.STATE_ENTERED, Name.STATE_LEFT, Name.STATE_ENTERED,
                                Name.SUB_WORKFLOW_CALLED, Name.STATE_ENTERED, Name.STATE_LEFT,
                                Name.SUB_WORKFLOW_RETURNED, Name.INSTANCE_CHANGED),
                        events.stream().map(ProcessEvents.Event::name).toList(), "the history yields events in order"),
                () -> assertEquals("init.ready", events.get(0).nodeId(), "the plan unit state carries its bare id"),
                () -> assertEquals("running", events.get(0).state(),
                        "entering an auto state derives running"),
                () -> assertEquals("done", events.get(1).state(), "a left state is done"),
                () -> assertEquals("deep", events.get(1).outcome(), "a left event carries its outcome"),
                () -> assertEquals("phases.plan/phase-plan.begin", events.get(4).nodeId(),
                        "a composed unit state carries the call-site path"),
                () -> assertEquals("done", events.get(5).state(), "the composed state left is done"),
                () -> assertEquals("done", events.get(6).outcome(), "the returned event carries its outcome"),
                () -> assertEquals(3, events.get(7).instanceVersion(), "the instance event carries the new version"),
                () -> assertEquals(8, batch.cursor().historySeq(), "the cursor advances past the last line"));
    }

    @Test
    @DisplayName("each change of the activity, the pausing to paused step included, yields exactly one event")
    void activityChangesOnce() {
        var instance = outline();
        var pausing = PlanPauseRecord.builder().point(PlanPauseRecord.NOW).requestedAt(T0).channel(PlanPauseRecord.CLI)
                .build();
        var paused = PlanPauseRecord.builder().point(PlanPauseRecord.NOW).requestedAt(T0).reachedAt(T0.plusSeconds(1))
                .channel(PlanPauseRecord.CLI).build();
        var cursor = ProcessEvents.Cursor.empty().toBuilder().activity("running")
                .tokens(PlanTokens.empty(PLAN_ID)).build();

        var first = ProcessEvents.derive(instance, List.of(), cursor, status("phases.plan", pausing, Map.of()),
                PlanTokens.empty(PLAN_ID), T0);
        var second = ProcessEvents.derive(instance, List.of(), first.cursor(),
                status("phases.plan", paused, Map.of()), PlanTokens.empty(PLAN_ID), T0.plusSeconds(2));
        var third = ProcessEvents.derive(instance, List.of(), second.cursor(),
                status("phases.plan", paused, Map.of()), PlanTokens.empty(PLAN_ID), T0.plusSeconds(3));

        assertAll(
                () -> assertEquals(1, first.events().size(), "the running to pausing step yields one event"),
                () -> assertEquals(Name.ACTIVITY_CHANGED, first.events().getFirst().name(),
                        "the first event is activity.changed"),
                () -> assertEquals("pausing", first.events().getFirst().activity(),
                        "the new activity is pausing"),
                () -> assertEquals("running", first.events().getFirst().previousActivity(),
                        "the previous activity is running"),
                () -> assertEquals(1, second.events().size(), "the pausing to paused step yields one event"),
                () -> assertEquals("paused", second.events().getFirst().activity(),
                        "the engine's pausing to paused step is captured"),
                () -> assertTrue(third.events().isEmpty(), "no further activity change yields no event"));
    }

    @Test
    @DisplayName("a burst of token changes inside one interval yields one event carrying the latest figures")
    void tokenBurstCoalesced() {
        var instance = outline();
        var status = status("phases.plan", null, Map.of());
        var first = PlanTokens.of(PLAN_ID, List.of(row(100L)));
        var second = PlanTokens.of(PLAN_ID, List.of(row(200L)));
        var third = PlanTokens.of(PLAN_ID, List.of(row(300L)));
        var cursor = ProcessEvents.Cursor.empty().toBuilder().activity("running")
                .tokens(PlanTokens.empty(PLAN_ID)).build();

        var atStart = ProcessEvents.derive(instance, List.of(), cursor, status, first, T0);
        var inside = ProcessEvents.derive(instance, List.of(), atStart.cursor(), status, second,
                T0.plus(Duration.ofMillis(250)));
        var afterInterval = ProcessEvents.derive(instance, List.of(), inside.cursor(), status, third,
                T0.plusSeconds(2));

        assertAll(
                () -> assertEquals(1, atStart.events().size(), "the first token change yields one event"),
                () -> assertEquals(Name.TOKENS_CHANGED, atStart.events().getFirst().name(),
                        "the token event is tokens.changed"),
                () -> assertEquals(first, atStart.events().getFirst().tokens(),
                        "the event carries the first figures"),
                () -> assertTrue(inside.events().isEmpty(), "a change inside the interval is held"),
                () -> assertEquals(1, afterInterval.events().size(), "the interval yields one event"),
                () -> assertEquals(third, afterInterval.events().getFirst().tokens(),
                        "the event carries the latest token figures"),
                () -> assertEquals(T0.plusSeconds(2), afterInterval.events().getFirst().at(),
                        "the event carries the read instant"),
                () -> assertEquals(T0.plusSeconds(2), afterInterval.cursor().tokensEmittedAt(),
                        "the cursor records the emission instant"));
    }

    @Test
    @DisplayName("step firings report opened and closed events from the status")
    void stepEvents() {
        var instance = outline();
        var openFiring = Firing.builder().firedAt(T0).cause(Firing.Cause.FIRST).loopBackIteration(0).jobId(null)
                .queueTaskIds(List.of()).outcome(Firing.Outcome.RUNNING).headAtCompletion(null).productive(null)
                .refused(null).proposals(List.of()).build();
        var closedFiring = openFiring.withOutcome(Firing.Outcome.DONE);
        var open = StepRecord.builder().outcome(StepRecord.Outcome.RUNNING).firings(List.of(openFiring)).build();
        var closed = StepRecord.builder().outcome(StepRecord.Outcome.DONE).firings(List.of(closedFiring)).build();
        var statusOpen = status("phases.plan", null, Map.of("default:push", open));
        var statusClosed = status("phases.plan", null, Map.of("default:push", closed));
        var cursor = ProcessEvents.Cursor.empty().toBuilder().activity("running")
                .tokens(PlanTokens.empty(PLAN_ID)).build();

        var opened = ProcessEvents.derive(instance, List.of(), cursor, statusOpen, PlanTokens.empty(PLAN_ID), T0);
        var settled = ProcessEvents.derive(instance, List.of(), opened.cursor(), statusClosed,
                PlanTokens.empty(PLAN_ID), T0.plusSeconds(1));

        assertAll(
                () -> assertEquals(1, opened.events().size(), "an open firing yields step.opened"),
                () -> assertEquals(Name.STEP_OPENED, opened.events().getFirst().name(), "the event is step.opened"),
                () -> assertEquals("default:push", opened.events().getFirst().stepId(), "the event names the step"),
                () -> assertEquals(1, opened.events().getFirst().firing(), "the event names the firing"),
                () -> assertEquals("running", opened.events().getFirst().state(),
                        "an opening firing reports the running state"),
                () -> assertEquals(1, settled.events().size(), "a settled firing yields step.closed"),
                () -> assertEquals(Name.STEP_CLOSED, settled.events().getFirst().name(), "the event is step.closed"),
                () -> assertEquals("done", settled.events().getFirst().state(),
                        "a closed firing reports the settled state"),
                () -> assertEquals("done", settled.events().getFirst().outcome(), "the event carries the outcome"));
    }

    @Test
    @DisplayName("a digest-bound sub-unit supplied by the caller names its history events by the call-site path")
    void digestBoundSubUnitResolved() {
        var instance = ((CompositionResult.Composed) PlanFixtures.composer().compose(
                PlanFixtures.start(PlanFixtures.facts().build()))).instance();
        var git = PlanFixtures.subUnits().stream()
                .filter(subUnit -> "git.commit_and_push".equals(subUnit.definition().id()))
                .findFirst().orElseThrow().definition();
        var history = List.of(
                line(1, Event.ENTERED, "finalize.push-barrier", List.of(), null, 1),
                line(2, Event.CALLED, "git.commit_and_push", List.of(), null, 1),
                line(3, Event.ENTERED, "git.begin", List.of("git.commit_and_push"), null, 1),
                line(4, Event.LEFT, "git.begin", List.of("git.commit_and_push"), "done", 1));
        var cursor = ProcessEvents.Cursor.empty().toBuilder().activity("running")
                .tokens(PlanTokens.empty(PLAN_ID)).build();

        var batch = ProcessEvents.derive(instance, history, cursor,
                status("finalize.push-barrier", null, Map.of()), PlanTokens.empty(PLAN_ID),
                Map.of("git.commit_and_push", git), T0);

        var events = batch.events();
        assertAll(
                () -> assertEquals(4, events.size(), "the history lines yield four events"),
                () -> assertEquals("finalize.push-barrier", events.get(0).nodeId(),
                        "the plan unit call state keeps its bare id"),
                () -> assertEquals("finalize.push-barrier", events.get(1).nodeId(),
                        "the called event names the calling state"),
                () -> assertEquals("finalize.push-barrier/git.begin", events.get(2).nodeId(),
                        "the sub-unit state is prefixed by the call-site path"),
                () -> assertEquals("done", events.get(3).state(),
                        "the sub-unit state left resolves its unit outcome"));
    }

    @Test
    @DisplayName("a name outside the closed set is refused")
    void unknownNameRefused() {
        var refusal = assertThrows(IllegalArgumentException.class, () -> Name.ofWireName("state.teleported"),
                "a name outside the closed set should be refused");
        assertAll(
                () -> assertTrue(refusal.getMessage().contains("state.teleported"), "the refusal names the value"),
                () -> assertNull(Name.fromWireName("state.teleported").orElse(null),
                        "the optional lookup is empty for an unknown name"),
                () -> assertFalse(Name.ofWireName("state.entered").wireName().isBlank(),
                        "a known name is accepted"));
    }


    private static long eventsAt(ProcessEvents.Batch batch, String nodeId) {
        return batch.events().stream().filter(event -> nodeId.equals(event.nodeId())).count();
    }

    @Test
    @DisplayName("the events of a second call of one unit stand under the second calling step")
    void secondCallUnderTheSecondStep() {
        var batch = ProcessEvents.derive(CallSiteFixtures.instance(), CallSiteFixtures.history(true),
                ProcessEvents.Cursor.empty(), status(CallSiteFixtures.SECOND_SITE, null, Map.of()),
                PlanTokens.empty(PLAN_ID), CallSiteFixtures.resolved(), T0);

        assertAll(
                () -> assertEquals(2, eventsAt(batch, CallSiteFixtures.below(CallSiteFixtures.FIRST_SITE,
                        CallSiteFixtures.BEGIN)), "the first call entered and left begin"),
                () -> assertEquals(2, eventsAt(batch, CallSiteFixtures.below(CallSiteFixtures.SECOND_SITE,
                        CallSiteFixtures.BEGIN)), "the second call entered and left begin"),
                () -> assertEquals(1, eventsAt(batch, CallSiteFixtures.below(CallSiteFixtures.SECOND_SITE,
                        CallSiteFixtures.DELIVER)), "the second call entered deliver"),
                () -> assertEquals(0, eventsAt(batch, CallSiteFixtures.below(CallSiteFixtures.FIRST_SITE,
                        CallSiteFixtures.DELIVER)), "the first call has no deliver event"));
    }

    @Test
    @DisplayName("a history without the member resolves both calls under the first calling step, as before")
    void historyWithoutTheMemberUnderTheFirstStep() {
        var batch = ProcessEvents.derive(CallSiteFixtures.instance(), CallSiteFixtures.history(false),
                ProcessEvents.Cursor.empty(), status(CallSiteFixtures.SECOND_SITE, null, Map.of()),
                PlanTokens.empty(PLAN_ID), CallSiteFixtures.resolved(), T0);

        assertAll(
                () -> assertEquals(4, eventsAt(batch, CallSiteFixtures.below(CallSiteFixtures.FIRST_SITE,
                        CallSiteFixtures.BEGIN)), "both calls resolve under the first step"),
                () -> assertEquals(0, eventsAt(batch, CallSiteFixtures.below(CallSiteFixtures.SECOND_SITE,
                        CallSiteFixtures.BEGIN)), "no old line resolves under the second step"));
    }
}
