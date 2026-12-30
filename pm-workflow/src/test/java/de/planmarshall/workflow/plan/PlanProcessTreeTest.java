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

import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.id.CommandId;
import de.planmarshall.core.id.CorrelationId;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.HarnessUsage;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.Measurement;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.MetricsStore;
import de.planmarshall.core.store.PlanHistory;
import de.planmarshall.core.store.PlanHistoryLine;
import de.planmarshall.core.store.PlanHistoryLine.Event;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.ProjectStoreIdentity;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.ServedModels;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.workflow.engine.CompositionEvent;
import de.planmarshall.workflow.engine.InstancePosition;
import de.planmarshall.workflow.plan.PlanProcessStates.State;
import de.planmarshall.workflow.testing.LockDoubles;

/**
 * The process tree of a plan (Runtime &amp; Interaction Model § The Plan's Process as a Structure): every derived state
 * appears, with its path, run count, times and context; equal after a restart; every {@code node_id} is unique.
 */
@EnableGeneratorController
@DisplayName("Plan process tree")
class PlanProcessTreeTest {

    private static final Instant T0 = Instant.parse("2026-10-29T08:00:00Z");
    private static final String PROJECT_ID = "project-fixture";
    private static final String EPIC_ID = "epic-fixture";
    private static final String EPIC_TITLE = "Fixture epic";
    private static final String DISPLAY_NAME = "Fixture Project";
    private static final String ACTIVITY_URI_PREFIX = "pm://task/";
    private static final String ACTIVITY_URI_SUFFIX = "/activity";

    private static PlanInstance outline(PlanInstanceHeader.Lane lane) {
        var start = PlanFixtures.perLaneComposer().compose(PlanFixtures.perLaneRequest(CompositionEvent.START,
                PlanFixtures.facts().lane(lane).build(), null, InstancePosition.at("init.ready")));
        var first = assertInstanceOf(CompositionResult.Composed.class, start, "the start yields version 1")
                .instance();
        var outline = PlanFixtures.perLaneComposer().compose(PlanFixtures.perLaneRequest(CompositionEvent.OUTLINE,
                PlanFixtures.facts().lane(lane).build(), first,
                InstancePosition.at(lane == PlanInstanceHeader.Lane.DEEP ? "outline.deep" : "outline.light")));
        return assertInstanceOf(CompositionResult.Composed.class, outline, "the outline yields version 2")
                .instance();
    }

    private static PlanHistoryLine line(long seq, Event event, String node, String outcome) {
        return line(seq, event, node, List.of(), outcome);
    }

    private static PlanHistoryLine line(long seq, Event event, String node, List<String> callPath, String outcome) {
        return PlanHistoryLine.of(seq, event, node, callPath, "phase-3-outline", outcome, 2, T0.plusSeconds(seq));
    }

    private static WorkflowStatus status(String state, List<WorkflowStatus.CallFrame> stack,
            PlanPauseRecord pause) {
        var builder = WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN)
                .scopeId(PlanFixtures.PLAN_ID)
                .title("Fixture plan")
                .phase("phase-4-plan")
                .state(state)
                .callStack(stack)
                .instanceVersion(2)
                .policyCounters(Map.of())
                .waiverRequests(List.of())
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .createdAt(T0)
                .phaseEnteredAt(T0)
                .updatedAt(T0)
                .retained(Map.of());
        if (pause != null) {
            builder.pause(pause);
        }
        return builder.build();
    }

    private static ProjectStoreIdentity project() {
        return ProjectStoreIdentity.builder()
                .projectId(PROJECT_ID)
                .projectRoot("/project-fixture")
                .displayName(DISPLAY_NAME)
                .createdAt(T0)
                .build();
    }

    private static EpicHeader epic() {
        return EpicHeader.builder()
                .formatVersion(EpicHeader.FORMAT_VERSION)
                .epicId(EPIC_ID)
                .title(EPIC_TITLE)
                .createdAt(T0)
                .sources(List.of())
                .workstreams(List.of())
                .parallelizationScope(1)
                .autoStart(false)
                .overlapMaxFiles(0)
                .lifecycle(EpicHeader.Lifecycle.ACTIVE)
                .build();
    }

    private static MetricsRow metricsRow(long tokens) {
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

    private static PlanProcessTree build(PlanInstance instance, List<PlanHistoryLine> history,
            WorkflowStatus status, List<MetricsRow> metrics) {
        var records = PlanProcessTree.Records.builder()
                .status(status)
                .jobs(List.of())
                .queueTasks(List.of())
                .metricsRows(metrics)
                .build();
        return PlanProcessTree.build(instance, history, records, project(), epic(),
                taskId -> ACTIVITY_URI_PREFIX + taskId + ACTIVITY_URI_SUFFIX);
    }

    private static List<ProcessNode> flatten(PlanProcessTree tree) {
        var all = new ArrayList<ProcessNode>();
        tree.nodes().forEach(node -> add(all, node));
        return List.copyOf(all);
    }

    private static void add(List<ProcessNode> all, ProcessNode node) {
        all.add(node);
        node.children().forEach(child -> add(all, child));
    }

    private static ProcessNode find(PlanProcessTree tree, String nodeId) {
        return flatten(tree).stream().filter(node -> node.nodeId().equals(nodeId)).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("a fixture plan yields every derived state including not_in_plan with its reason")
    void everyDerivedState() {
        var deep = outline(PlanInstanceHeader.Lane.DEEP);
        var done = build(deep, List.of(
                        line(1, Event.ENTERED, "init.ready", null),
                        line(2, Event.LEFT, "init.ready", "deep"),
                        line(3, Event.ENTERED, "phases.plan", null)),
                status("phases.plan", List.of(), null), List.of());
        var light = outline(PlanInstanceHeader.Lane.LIGHT);
        var waiting = build(light, List.of(
                        line(1, Event.ENTERED, "outline.light-approve", null)),
                status("outline.light-approve", List.of(), null), List.of());
        var failed = build(deep, List.of(
                        line(1, Event.ENTERED, "handed_back", null)),
                status("handed_back", List.of(), null), List.of());

        assertAll(
                () -> assertEquals(State.DONE, find(done, "init.ready").state(), "a left state is done"),
                () -> assertEquals("deep", find(done, "init.ready").outcome(), "a left state carries its outcome"),
                () -> assertEquals(State.RUNNING, find(done, "phases.plan").state(), "an entered state is running"),
                () -> assertEquals(State.WAITING_FOR_OPERATOR, find(waiting, "outline.light-approve").state(),
                        "a resting question state waits for the operator"),
                () -> assertEquals(State.FAILED, find(failed, "handed_back").state(),
                        "a terminal failure entered is failed"),
                () -> assertEquals(1, find(failed, "handed_back").currentRun(),
                        "a terminal node on the current path carries its run"),
                () -> assertEquals(0, find(failed, "finalize.create-pr").currentRun(),
                        "a node off the current path carries no current run"),
                () -> assertEquals(State.NOT_TAKEN, find(failed, "finalize.create-pr").state(),
                        "a state never entered after the plan ended is not taken"),
                () -> assertEquals(State.NOT_TAKEN, find(failed, "phases.plan/phase-plan.begin").state(),
                        "a child state never entered after the end is not taken"),
                () -> assertEquals(State.PLANNED, find(done, "finalize.create-pr").state(),
                        "a state never entered while the plan runs is planned"),
                () -> assertEquals(State.PLANNED, find(done, "phases.plan/phase-plan.begin").state(),
                        "a child state not entered while running is planned"),
                () -> assertTrue(flatten(done).stream().anyMatch(node -> node.state() == State.NOT_IN_PLAN),
                        "a pruned element is listed as not_in_plan"),
                () -> assertTrue(flatten(done).stream().filter(node -> node.state() == State.NOT_IN_PLAN)
                                .allMatch(node -> node.reason() != null && !node.reason().isBlank()),
                        "every not_in_plan node carries its prune reason"));
    }

    @Test
    @DisplayName("the tree carries the current path and the context with project, epic, activity, tokens and version")
    void pathAndContext() {
        var instance = outline(PlanInstanceHeader.Lane.DEEP);
        var pause = PlanPauseRecord.builder()
                .point(PlanPauseRecord.NOW)
                .requestedAt(T0.plusSeconds(1))
                .reachedAt(T0.plusSeconds(2))
                .channel(PlanPauseRecord.CLI)
                .build();
        var frame = WorkflowStatus.CallFrame.builder()
                .callerWorkflowId("plan")
                .callerStateId("phases.plan")
                .subworkflowId("phase-plan")
                .entry("begin")
                .boundArgs(Map.of())
                .argSources(Map.of())
                .commandId(new CommandId("cmd-0000000000000001"))
                .correlationId(new CorrelationId("cor-0000000000000001"))
                .pushedAt(T0)
                .build();
        var status = status("phase-plan.begin", List.of(frame), pause);
        var history = List.of(
                line(1, Event.ENTERED, "phases.plan", null),
                line(2, Event.ENTERED, "phase-plan.begin", List.of("phase-plan"), null));
        var tokenCount = Generators.longs(100, 1000).next();
        var tree = build(instance, history, status, List.of(metricsRow(tokenCount)));

        assertAll(
                () -> assertEquals(List.of("phases.plan", "phases.plan/phase-plan.begin"), tree.path(),
                        "the path names cumulative node ids to the current state"),
                () -> assertEquals(PROJECT_ID, tree.context().project().id(), "the project id is carried"),
                () -> assertEquals(DISPLAY_NAME, tree.context().project().displayName(),
                        "the project display name is carried"),
                () -> assertNotNull(tree.context().epic(), "the epic is carried when supplied"),
                () -> assertEquals(EPIC_TITLE, tree.context().epic().title(), "the epic title is carried"),
                () -> assertEquals("paused", tree.context().activity(), "the activity derives from the pause record"),
                () -> assertEquals(2, tree.context().instanceVersion(), "the instance version is carried"),
                () -> assertTrue(tree.context().tokens().byPopulation().size() > 0, "the tokens are carried"),
                () -> assertEquals(1, find(tree, "phases.plan/phase-plan.begin").runCount(),
                        "the child state path is counted from the input history"),
                () -> assertEquals(1, find(tree, "phases.plan/phase-plan.begin").currentRun(),
                        "the current child state is on the cumulative current path"),
                () -> assertNull(tree.nodes().get(0).jobId(), "a non-job state carries no job id"));
    }

    @Test
    @DisplayName("the tree built from reloaded stores equals the tree built before")
    void afterRestart(@TempDir Path base) throws Exception {
        var instance = outline(PlanInstanceHeader.Lane.DEEP);
        var status = status("phases.plan", List.of(), null);
        var history = List.of(
                line(1, Event.ENTERED, "init.ready", null),
                line(2, Event.LEFT, "init.ready", "deep"),
                line(3, Event.ENTERED, "phases.plan", null));
        var rows = List.of(metricsRow(42L));
        var first = build(instance, history, status, rows);
        var scope = JournalScope.plan(base, PROJECT_ID, PlanFixtures.PLAN_ID);
        Files.createDirectories(scope.journalFile().getParent());
        AuditSink audit = createNiceMock(AuditSink.class);
        replay(audit);
        LockDoubles.holdingEverything();
        committed(scope, audit, tx -> {
            new PlanHistory(scope).append(tx, history);
            rows.forEach(row -> new MetricsStore(scope).append(tx, row));
        });
        var reloadedHistory = new PlanHistory(scope).read().records();
        var reloadedRows = new MetricsStore(scope).snapshot().taskRows();
        var second = build(instance, reloadedHistory, status, reloadedRows);

        assertAll(
                () -> assertEquals(first, second, "reloading the stores yields the same tree"),
                () -> assertEquals(history, reloadedHistory, "the history reloads unchanged"));
    }

    @Test
    @DisplayName("a called unit held at its entered terminal keeps its unvisited states planned")
    void pausedChildTerminalKeepsUnvisitedPlanned() {
        var instance = outline(PlanInstanceHeader.Lane.DEEP);
        var history = List.of(
                line(1, Event.ENTERED, "phases.plan", List.of(), null),
                line(2, Event.ENTERED, "phase-plan.ready", List.of("phase-plan"), null));
        var tree = build(instance, history, status("phase-plan.ready", List.of(), null), List.of());

        assertEquals(State.PLANNED, find(tree, "phases.plan/phase-plan.deliver").state(),
                "a held child terminal leaves unvisited states planned");
    }

    @Test
    @DisplayName("a version 2 plan derives a supplied version 1 digest-bound unit without failing")
    void versionTwoPlanWithVersionOneSubUnit() {
        var first = ((CompositionResult.Composed) PlanFixtures.composer().compose(
                PlanFixtures.start(PlanFixtures.facts().build()))).instance();
        var second = assertInstanceOf(CompositionResult.Composed.class,
                PlanFixtures.composer().compose(PlanFixtures.request(CompositionEvent.WAIVER,
                        PlanFixtures.facts().build(), first, List.of(),
                        InstancePosition.at("finalize.push-barrier"))), "the waiver yields version 2").instance();
        var git = PlanFixtures.subUnits().stream()
                .filter(subUnit -> "git.commit_and_push".equals(subUnit.definition().id()))
                .findFirst().orElseThrow().definition();
        var records = PlanProcessTree.Records.builder()
                .status(status("finalize.push-barrier", List.of(), null))
                .jobs(List.of())
                .queueTasks(List.of())
                .metricsRows(List.of())
                .build();
        var tree = PlanProcessTree.build(second, List.of(), records, project(), epic(),
                taskId -> ACTIVITY_URI_PREFIX + taskId + ACTIVITY_URI_SUFFIX,
                Map.of("git.commit_and_push", git));

        assertAll(
                () -> assertEquals(2, second.version(), "the plan version is 2"),
                () -> assertEquals(1, git.version(), "the digest-bound sub-unit version is 1"),
                () -> assertEquals(State.PLANNED, find(tree, "finalize.push-barrier/git.collect").state(),
                        "the version 1 sub-unit derives under the version 2 plan"));
    }

    @Test
    @DisplayName("every node_id in the tree is unique")
    void nodeIdsUnique() {
        var instance = outline(PlanInstanceHeader.Lane.DEEP);
        var tree = build(instance, List.of(line(1, Event.ENTERED, "init.ready", null)),
                status("init.ready", List.of(), null), List.of());
        var ids = flatten(tree).stream().map(ProcessNode::nodeId).toList();
        var unique = new HashSet<>(ids);

        assertAll(
                () -> assertEquals(ids.size(), unique.size(), "every node id is unique"),
                () -> assertEquals("a/b/c", PlanProcessTree.nodeId("a/b", "c"),
                        "the node id joins the call-site path with a slash"),
                () -> assertEquals("state", PlanProcessTree.nodeId("", "state"),
                        "the plan unit state has the bare id"),
                () -> assertTrue(unique.contains("phases.plan/phase-plan.begin"),
                        "a nested state is prefixed by its call-site path"),
                () -> assertFalse(ids.isEmpty(), "the fixture tree has nodes"));
    }

    private static void committed(JournalScope scope, AuditSink audit, Consumer<ScopeTransaction> writing) {
        var lock = LockDoubles.holdingEverything();
        var transaction = ScopeTransaction.open(lock, scope, audit, Clock.fixed(T0, ZoneOffset.UTC));
        writing.accept(transaction);
        transaction.commit();
        lock.close();
    }


    @Nested
    @DisplayName("Two states that call the same unit")
    class TwoCallSites {

        private static PlanProcessTree tree(List<PlanHistoryLine> history) {
            var records = PlanProcessTree.Records.builder()
                    .status(status(CallSiteFixtures.DELIVER, List.of(), null))
                    .jobs(List.of())
                    .queueTasks(List.of())
                    .metricsRows(List.of())
                    .build();
            return PlanProcessTree.build(CallSiteFixtures.instance(), history, records, project(), epic(),
                    taskId -> ACTIVITY_URI_PREFIX + taskId + ACTIVITY_URI_SUFFIX, CallSiteFixtures.resolved());
        }

        @Test
        @DisplayName("the lines of each call stand under the step that made the call")
        void eachCallUnderItsStep() {
            var tree = tree(CallSiteFixtures.history(true));

            assertAll(
                    () -> assertEquals(State.DONE,
                            find(tree, CallSiteFixtures.below(CallSiteFixtures.FIRST_SITE, CallSiteFixtures.READY))
                                    .state(), "the first call ended in its terminal"),
                    () -> assertEquals(State.NOT_TAKEN,
                            find(tree, CallSiteFixtures.below(CallSiteFixtures.FIRST_SITE, CallSiteFixtures.DELIVER))
                                    .state(), "the first call never entered deliver"),
                    () -> assertEquals(State.RUNNING,
                            find(tree, CallSiteFixtures.below(CallSiteFixtures.SECOND_SITE,
                                    CallSiteFixtures.DELIVER)).state(), "the second call rests in deliver"),
                    () -> assertEquals(State.PLANNED,
                            find(tree, CallSiteFixtures.below(CallSiteFixtures.SECOND_SITE, CallSiteFixtures.READY))
                                    .state(), "the second call has not reached its terminal"),
                    () -> assertEquals("deep",
                            find(tree, CallSiteFixtures.below(CallSiteFixtures.SECOND_SITE, CallSiteFixtures.BEGIN))
                                    .outcome(), "the second call's own outcome is shown"));
        }

        @Test
        @DisplayName("a history without the member shows the lines under both steps, as before")
        void historyWithoutTheMember() {
            var tree = tree(CallSiteFixtures.history(false));

            assertAll(
                    () -> assertEquals(State.RUNNING,
                            find(tree, CallSiteFixtures.below(CallSiteFixtures.FIRST_SITE, CallSiteFixtures.DELIVER))
                                    .state(), "the old lines show under the first step"),
                    () -> assertEquals(State.RUNNING,
                            find(tree, CallSiteFixtures.below(CallSiteFixtures.SECOND_SITE,
                                    CallSiteFixtures.DELIVER)).state(), "the old lines show under the second step"));
        }
    }
}
