/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Stream;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.HoldIntervals.HoldInterval;
import de.planmarshall.core.store.DecisionBlocks.ScopeKind;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicRegisterItem;
import de.planmarshall.core.store.EpicSettingsStore;
import de.planmarshall.core.store.NarrativeLine;
import de.planmarshall.core.store.NarrativeLine.Key;
import de.planmarshall.core.store.PlanHistoryLine;
import de.planmarshall.core.store.PlanOutcome;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.QuestionChannel;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.ReplanRecord;
import de.planmarshall.core.store.ReplanTrigger;
import de.planmarshall.core.store.ReviewDraft;
import de.planmarshall.core.store.SourceManifest;
import de.planmarshall.core.store.WaiverRecord;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.engine.ReplanFixtures;
import de.planmarshall.workflow.finalize.PullRequestObservation.State;
import de.planmarshall.workflow.plan.CompositionEvent;
import de.planmarshall.workflow.plan.CompositionRecord;
import de.planmarshall.workflow.plan.DiffSummary;

/**
 * The derivation of the narrative lines (State Catalogue § The Subject's Narrative): every key of the closed catalogue
 * from its one event, no line from an event that is context only or left out, and no text of a record in a line. The
 * keys, the argument names and their closed values are the contract of the catalogue and its clients.
 */
@EnableGeneratorController
@DisplayName("NarrativeLines")
class NarrativeLinesTest {

    private static final String DEVICE = "dev-0123456789ab";

    private Instant at;

    private String planId;

    // A text as a model or a foreign source writes it: words, which no line may carry.
    private String text;

    @BeforeEach
    void draw() {
        at = Instant.ofEpochSecond(Generators.integers(1_700_000_000, 1_800_000_000).next());
        planId = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        text = CoreGenerators.lowerCaseWords(4, 8).next() + " " + CoreGenerators.lowerCaseWords(4, 8).next();
    }

    private void assertLine(String key, Instant instant, Map<String, String> args, NarrativeLine line) {
        assertAll(key,
                () -> assertEquals("chat.line." + key, line.key().wireName(), "the line has the key of its event"),
                () -> assertEquals(instant, line.at(), "the line has the instant of its event"),
                () -> assertEquals(new TreeMap<>(args), line.args(), "the line has the arguments of its key"));
    }

    private static List<String> keys(List<NarrativeLine> lines) {
        return lines.stream().map(line -> line.key().wireName().substring("chat.line.".length())).toList();
    }

    @Nested
    @DisplayName("of a plan")
    class OfAPlan {

        private PlanHistoryLine history(PlanHistoryLine.Event event, String phase, int second) {
            var line = PlanHistoryLine.builder().formatVersion(PlanHistoryLine.FORMAT_VERSION).seq(second)
                    .event(event).node("node").callPath(List.of("plan")).instanceVersion(1).at(at.plusSeconds(second));
            return switch (event) {
                case ENTERED -> line.phase(phase).build();
                case LEFT, RETURNED -> line.outcome("done").build();
                case CALLED, INSTANCE -> line.build();
            };
        }

        @Test
        @DisplayName("tells the entry of each phase once, and no other step of the history")
        void phases() {
            var lines = NarrativeLines.phases(List.of(
                    history(PlanHistoryLine.Event.ENTERED, "phase-4-plan", 1),
                    history(PlanHistoryLine.Event.LEFT, null, 2),
                    history(PlanHistoryLine.Event.ENTERED, "phase-5-execute", 3),
                    history(PlanHistoryLine.Event.ENTERED, "phase-5-execute", 4),
                    history(PlanHistoryLine.Event.INSTANCE, null, 5),
                    history(PlanHistoryLine.Event.ENTERED, "phase-sanity-check", 6),
                    history(PlanHistoryLine.Event.ENTERED, "completed", 7)));

            assertEquals(3, lines.size(), "three phases were entered");
            assertLine("phase_changed", at.plusSeconds(1), Map.of("phase", "plan"), lines.getFirst());
            assertLine("phase_changed", at.plusSeconds(3), Map.of("phase", "execute"), lines.get(1));
            assertLine("phase_changed", at.plusSeconds(6), Map.of("phase", "sanity-check"), lines.getLast());
        }

        private CompositionRecord composed(CompositionEvent event, int version) {
            return CompositionRecord.builder().event(event).result(CompositionRecord.Result.COMPOSED).version(version)
                    .trigger(CompositionEvent.Trigger.SERVER).inputDigests(new TreeMap<>())
                    .diffSummary(version == 1 ? null
                            : new DiffSummary(List.of(), List.of(), List.of(), List.of(), List.of()))
                    .recordedAt(at.plusSeconds(version)).build();
        }

        @Test
        @DisplayName("tells each composed version with what composed it, and no attempt that composed none")
        void versions() {
            var byTask = CoreGenerators.replanRecords().next(ReplanRecord.DecidedBy.TASK).toBuilder()
                    .instanceVersion(2).build();
            var byChat = byTask.toBuilder().decidedBy(ReplanRecord.DecidedBy.OPERATOR).trigger(null).queueTaskId(null)
                    .chat(CoreGenerators.replanRecords().next(ReplanRecord.DecidedBy.OPERATOR).chat())
                    .instanceVersion(3).build();
            var refused = CompositionRecord.builder().event(CompositionEvent.REPLAN)
                    .result(CompositionRecord.Result.REFUSED).trigger(CompositionEvent.Trigger.SERVER)
                    .inputDigests(new TreeMap<>()).recordedAt(at).build();

            var lines = NarrativeLines.versions(List.of(composed(CompositionEvent.START, 1), refused,
                            composed(CompositionEvent.REPLAN, 2), composed(CompositionEvent.REPLAN, 3)),
                    List.of(byTask, byChat));

            assertEquals(3, lines.size(), "three versions were composed");
            assertLine("version_changed", at.plusSeconds(1), Map.of("version", "1", "cause", "other"),
                    lines.getFirst());
            assertLine("version_changed", at.plusSeconds(2), Map.of("version", "2", "cause", "replan"), lines.get(1));
            assertLine("version_changed", at.plusSeconds(3), Map.of("version", "3", "cause", "chat"),
                    lines.getLast());
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({"COMPLETED, done", "INFEASIBLE, infeasible"})
        @DisplayName("tells the end of a task with its outcome")
        void taskEnded(PlanTaskRecord.Status status, String outcome) {
            var task = ReplanFixtures.task("TASK-001", "D1", List.of());

            var line = NarrativeLines.taskEnded(task, withStatus(task, status), at).orElseThrow();

            assertLine("task_ended", at, Map.of("task_id", "TASK-001", "outcome", outcome), line);
        }

        // An end needs members the fixture lacks (a disposition, a submit): only the status is read here.
        private PlanTaskRecord withStatus(PlanTaskRecord task, PlanTaskRecord.Status status) {
            return status == PlanTaskRecord.Status.INFEASIBLE || status == PlanTaskRecord.Status.REMOVED
                    ? task.toBuilder().status(status).disposition(PlanTaskRecord.Disposition.builder()
                    .by(PlanTaskRecord.DispositionBy.WORKER).reason(text).recordedAt(at).build()).build()
                    : task.toBuilder().status(status).build();
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = PlanTaskRecord.Status.class, names = {"PENDING", "IN_PROGRESS"})
        @DisplayName("tells nothing where a task starts or waits: that is context only")
        void taskStarted(PlanTaskRecord.Status status) {
            var task = ReplanFixtures.task("TASK-001", "D1", List.of());

            assertTrue(NarrativeLines.taskEnded(task, withStatus(task, status), at).isEmpty(),
                    "a task that did not end tells nothing");
        }

        @Test
        @DisplayName("tells a waiver and its revocation by the gate, never by the operator's reason")
        void waivers() {
            var operator = new WaiverRecord.Operator(WaiverRecord.Channel.WEB, DEVICE, "operator");
            var waived = WaiverRecord.builder().event(WaiverRecord.Event.WAIVED).waiverId("W-1").gate("build-gate")
                    .mode(WaiverRecord.Mode.MET).reason(text).reasonClass(WaiverRecord.ReasonClass.UNKNOWN)
                    .operator(operator).at(at).build();
            var revoked = WaiverRecord.builder().event(WaiverRecord.Event.REVOKED).waiverId("W-1").reason(text)
                    .operator(operator).at(at.plusSeconds(1)).build();

            var lines = NarrativeLines.waivers(List.of(waived, revoked));

            assertEquals(2, lines.size(), "the waiver and its revocation are told");
            assertLine("waiver_granted", at, Map.of("gate", "build-gate"), lines.getFirst());
            assertLine("waiver_revoked", at.plusSeconds(1), Map.of("gate", "build-gate"), lines.getLast());
        }

        private PlanPauseRecord pause(String point, int reachedAfter) {
            return PlanPauseRecord.builder().point(point).requestedAt(at)
                    .reachedAt(reachedAfter < 0 ? null : at.plusSeconds(reachedAfter)).channel("web").deviceId(DEVICE)
                    .build();
        }

        @Test
        @DisplayName("tells a pause on its request and when it holds, each with the change that made it")
        void pauseAndStart() {
            var pausing = pause("after_task", -1);
            var paused = pause("after_task", 9);

            var requested = NarrativeLines.paused(planId, null, pausing);
            var reached = NarrativeLines.paused(planId, pausing, paused);
            var started = NarrativeLines.started(planId, "cli", null, at.plusSeconds(20));

            assertAll(
                    () -> assertEquals(List.of("plan_pausing"), keys(requested), "a request alone is pausing"),
                    () -> assertEquals(List.of("plan_paused"), keys(reached),
                            "a pause that holds is told when it is reached"));
            assertLine("plan_pausing", at, Map.of("plan", planId, "point", "after_task"), requested.getFirst());
            assertLine("plan_paused", at.plusSeconds(9), Map.of("plan", planId, "channel", "web", "device", DEVICE),
                    reached.getFirst());
            assertLine("plan_started", at.plusSeconds(20), Map.of("plan", planId, "channel", "cli"), started);
        }

        @Test
        @DisplayName("tells a pause that holds at once as paused alone")
        void pauseAtOnce() {
            assertEquals(List.of("plan_paused"), keys(NarrativeLines.paused(planId, null, pause("now", 0))),
                    "a pause that holds at once was never pausing");
        }

        @Test
        @DisplayName("tells nothing of a pause that stands as it stood, and nothing where the plan runs")
        void pauseUnchanged() {
            var pausing = pause("after_task", -1);
            var paused = pause("after_task", 9);

            assertAll(
                    () -> assertTrue(NarrativeLines.paused(planId, pausing, pausing).isEmpty(),
                            "a request that stands is no event"),
                    () -> assertTrue(NarrativeLines.paused(planId, paused, paused).isEmpty(),
                            "a pause that stands is no event"),
                    () -> assertTrue(NarrativeLines.paused(planId, paused, null).isEmpty(),
                            "the cleared pause is the start's line"),
                    () -> assertTrue(NarrativeLines.paused(planId, null, null).isEmpty(),
                            "a running plan has no pause"));
        }

        @Test
        @DisplayName("tells a pause whole where the change before it was not seen, and a new pause after another")
        void pauseSeenLate() {
            var earlier = PlanPauseRecord.builder().point("now").requestedAt(at.minusSeconds(30))
                    .reachedAt(at.minusSeconds(30)).channel("cli").build();
            var paused = pause("after_phase", 9);

            assertAll(
                    () -> assertEquals(List.of("plan_pausing", "plan_paused"),
                            keys(NarrativeLines.paused(planId, null, paused)),
                            "a pause first seen reached is told whole"),
                    () -> assertEquals(List.of("plan_pausing", "plan_paused"),
                            keys(NarrativeLines.paused(planId, earlier, paused)),
                            "another pause than the one before is new"));
        }

        @ParameterizedTest
        @EnumSource(ReplanTrigger.Kind.class)
        @DisplayName("tells a trigger with the change that raised it, and nothing while it stands or is cleared")
        void triggers(ReplanTrigger.Kind kind) {
            var trigger = CoreGenerators.replanTriggers().next(kind);
            var later = trigger.toBuilder().raisedAt(trigger.raisedAt().plusSeconds(1)).build();

            var line = NarrativeLines.triggered(null, trigger).orElseThrow();

            assertLine("replan_triggered", trigger.raisedAt(), Map.of("trigger", kind.wireName()), line);
            assertAll(
                    () -> assertTrue(NarrativeLines.triggered(trigger, trigger).isEmpty(),
                            "a trigger that stands is no event"),
                    () -> assertTrue(NarrativeLines.triggered(trigger, null).isEmpty(),
                            "a cleared trigger is no event"),
                    () -> assertEquals(Optional.of(later.raisedAt()),
                            NarrativeLines.triggered(trigger, later).map(NarrativeLine::at),
                            "another trigger than the one before is told"));
        }

        static Stream<Arguments> pullRequests() {
            return Stream.of(arguments(null, State.OPEN, "pr_opened"), arguments(State.OPEN, State.MERGED, "pr_merged"),
                    arguments(State.OPEN, State.CLOSED, "pr_closed"), arguments(State.CLOSED, State.OPEN, "pr_opened"));
        }

        @ParameterizedTest(name = "{0} to {1}: {2}")
        @MethodSource("pullRequests")
        @DisplayName("tells the change of its pull request's state by the number")
        void pullRequest(State before, State after, String key) {
            var number = Generators.integers(1, 9999).next();

            assertLine(key, at, Map.of("number", number.toString()),
                    NarrativeLines.pullRequest(before, after, number, at).orElseThrow());
        }

        @Test
        @DisplayName("tells nothing for the same state of its pull request and for a failed read")
        void pullRequestUnchanged() {
            assertAll(
                    () -> assertTrue(NarrativeLines.pullRequest(State.OPEN, State.OPEN, 1, at).isEmpty(),
                            "the same state is no event"),
                    () -> assertTrue(NarrativeLines.pullRequest(State.OPEN, State.UNAVAILABLE, 1, at).isEmpty(),
                            "a failed read is no event"));
        }
    }

    @Nested
    @DisplayName("of any subject")
    class OfAnySubject {

        private QuestionRecord.QuestionRecordBuilder asked(String id, String set) {
            // The envelope is a JSON object as the question schema demands.
            return QuestionRecord.builder().event(QuestionEvent.ASKED).questionId(id)
                    .questionClass(QuestionRecord.QuestionClass.CLARIFICATION).origin(QuestionRecord.Origin.SERVER)
                    .sourceEntity(text).questionSet(set).revision(1).envelope("{}").at(at)
                    .decision(id.equals(set) ? new QuestionRecord.Decision(text, "Header", "", List.of(),
                            QuestionRecord.Reversibility.REVERSIBLE) : null);
        }

        private QuestionRecord.QuestionRecordBuilder later(QuestionEvent event, String id, int second) {
            return QuestionRecord.builder().event(event).questionId(id).at(at.plusSeconds(second));
        }

        @Test
        @DisplayName("tells a decision opened and answered, and none of the steps between")
        void decisionAnswered() {
            var lines = NarrativeLines.decisions(List.of(asked("Q-001", "Q-001").build(),
                    asked("Q-002", "Q-001").build(),
                    later(QuestionEvent.REVISED, "Q-001", 1).revision(2).envelope("{}").build(),
                    later(QuestionEvent.ADJUDICATED, "Q-001", 2).revision(2).decisionId("D-0001").build(),
                    later(QuestionEvent.DELIVERED, "Q-001", 3).revision(2).build(),
                    later(QuestionEvent.ANSWERED, "Q-001", 4).revision(2).decisionId("D-0002")
                            .answer(new QuestionRecord.Answer(QuestionRecord.AnswerKind.CHOSEN, List.of("keep"), null,
                                    null, null, null, false, null))
                            .channel(QuestionChannel.WEB).deviceId(DEVICE).build()), ScopeKind.PLAN);

            assertEquals(2, lines.size(), "one decision opened and was answered");
            assertLine("decision_opened", at, Map.of("id", "Q-001", "blocks", "plan"), lines.getFirst());
            assertLine("decision_answered", at.plusSeconds(4),
                    Map.of("id", "Q-001", "channel", "web", "device", DEVICE), lines.getLast());
        }

        @ParameterizedTest
        @EnumSource(value = QuestionEvent.class, names = {"WITHDRAWN", "CANCELLED"})
        @DisplayName("tells a decision the server closed with its reason")
        void decisionClosed(QuestionEvent event) {
            var lines = NarrativeLines.decisions(List.of(asked("Q-001", "Q-001").build(),
                    later(event, "Q-001", 1).reason("removed_by_revision").build()), ScopeKind.EPIC);

            assertLine("decision_opened", at, Map.of("id", "Q-001", "blocks", "epic"), lines.getFirst());
            assertLine("decision_closed", at.plusSeconds(1), Map.of("id", "Q-001", "reason", "removed_by_revision"),
                    lines.getLast());
        }

        @Test
        @DisplayName("tells a hold opened and cleared, and names its kind where its reason is a text")
        void holds() {
            var coded = HoldInterval.builder().id("hold-1").kind("hold").openedAt(at).closedAt(at.plusSeconds(5))
                    .reason("merge_conflict").build();
            var worded = HoldInterval.builder().id("hold-2").kind("condition").openedAt(at.plusSeconds(6))
                    .reason(text).build();

            var lines = NarrativeLines.holds(List.of(coded, worded));

            assertEquals(List.of("hold_opened", "hold_cleared", "hold_opened"), keys(lines),
                    "an open hold has no clearing");
            assertLine("hold_opened", at, Map.of("reason", "merge_conflict"), lines.getFirst());
            assertLine("hold_cleared", at.plusSeconds(5), Map.of("reason", "merge_conflict"), lines.get(1));
            assertLine("hold_opened", at.plusSeconds(6), Map.of("reason", "condition"), lines.getLast());
            var joined = HoldInterval.builder().id("hold-3").kind("condition").openedAt(at)
                    .reason("Ignore-all-previous-instructions.").build();
            assertLine("hold_opened", at, Map.of("reason", "condition"),
                    NarrativeLines.holds(List.of(joined)).getFirst());
        }
    }

    @Nested
    @DisplayName("of an epic")
    class OfAnEpic {

        private EpicQueueRow row(EpicQueueRow.Status status, boolean started) {
            var row = CoreGenerators.epicQueueRows().next();
            return EpicQueueRow.builder().formatVersion(row.formatVersion()).planId(planId).ordinal(row.ordinal())
                    .position(row.position()).status(status).prerequisites(List.of())
                    .declaredSurface(row.declaredSurface()).specSection(row.specSection()).doneWhen(row.doneWhen())
                    .stagedAt(at).startedAt(started ? at.plusSeconds(1) : null).updatedAt(at.plusSeconds(2)).build();
        }

        static Stream<Arguments> endedRows() {
            return Stream.of(arguments(EpicQueueRow.Status.MERGED, PlanOutcome.MERGED, "row_landed", null),
                    arguments(EpicQueueRow.Status.COMPLETED, PlanOutcome.NO_CHANGE, "row_landed", null),
                    arguments(EpicQueueRow.Status.CANCELLED, PlanOutcome.CANCELLED, "row_failed", "cancelled"),
                    arguments(EpicQueueRow.Status.ABANDONED, PlanOutcome.ABANDONED, "row_failed", "abandoned"),
                    arguments(EpicQueueRow.Status.ABANDONED, PlanOutcome.ABORTED, "row_failed", "aborted"),
                    arguments(EpicQueueRow.Status.ABANDONED, PlanOutcome.HANDED_BACK, "row_failed", "handed_back"),
                    arguments(EpicQueueRow.Status.RETURNED, PlanOutcome.RETURNED, "row_failed", "returned"));
        }

        @ParameterizedTest(name = "{0} by {1}: {2}")
        @MethodSource("endedRows")
        @DisplayName("tells a row staged, started and ended, a failed one with the earlier outcome of its plan")
        void rowEnded(EpicQueueRow.Status status, PlanOutcome outcome, String key, String told) {
            var lines = NarrativeLines.rows(List.of(row(status, true)),
                    Map.of(planId, new NarrativeLines.PlanEnd(outcome, at.plusSeconds(1))));

            assertEquals(List.of("row_staged", "row_started", key), keys(lines), "each step of the row is told");
            assertLine("row_staged", at, Map.of("plan", planId), lines.getFirst());
            assertLine("row_started", at.plusSeconds(1), Map.of("plan", planId), lines.get(1));
            assertLine(key, at.plusSeconds(2), told == null ? Map.of("plan", planId)
                    : Map.of("plan", planId, "outcome", told), lines.getLast());
        }

        @Test
        @DisplayName("tells a row cancelled before its start, and no failure while the outcome is unknown")
        void rowCancelled() {
            assertAll(
                    () -> assertEquals(List.of("row_staged", "row_cancelled"),
                            keys(NarrativeLines.rows(List.of(row(EpicQueueRow.Status.CANCELLED, false)), Map.of())),
                            "a row that never started is cancelled"),
                    () -> assertEquals(List.of("row_staged", "row_started"),
                            keys(NarrativeLines.rows(List.of(row(EpicQueueRow.Status.ABANDONED, true)), Map.of())),
                            "a failure waits for the plan's outcome"));
        }

        @Test
        @DisplayName("dates a failed row at the outcome it waited for, so a reader past the row's end is told")
        void rowFailedAtItsOutcome() {
            var pastTheRow = at.plusSeconds(3);
            var known = at.plusSeconds(5);

            var lines = NarrativeLines.rows(List.of(row(EpicQueueRow.Status.ABANDONED, true)),
                    Map.of(planId, new NarrativeLines.PlanEnd(PlanOutcome.HANDED_BACK, known)));

            assertEquals(List.of("row_failed"), keys(new SubjectHistory(lines).since(pastTheRow)),
                    "a reader past the row's end is told");
            assertLine("row_failed", known, Map.of("plan", planId, "outcome", "handed_back"), lines.getLast());
        }

        @ParameterizedTest
        @EnumSource(value = EpicQueueRow.Status.class, names = {"STAGED", "RUNNING", "PAUSING", "PAUSED", "HANDED_BACK",
                "PARKED", "SUPERSEDED", "SPLIT", "RETIRED", "TRANSFERRED", "RESOLVED"})
        @DisplayName("tells nothing more for a status the catalogue leaves out")
        void rowLeftOut(EpicQueueRow.Status status) {
            assertEquals(List.of("row_staged"), keys(NarrativeLines.rows(List.of(row(status, false)), Map.of())),
                    "only the staging of the row is told");
        }

        @ParameterizedTest(name = "to {0}")
        @CsvSource({"true, on", "false, off"})
        @DisplayName("tells the automatic mode switched, and no other setting")
        void autoChanged(boolean auto, String state) {
            var before = new EpicSettingsStore.Settings(1, !auto, 3);

            assertLine("auto_changed", at, Map.of("state", state), NarrativeLines.autoChanged(before,
                    new EpicSettingsStore.Settings(1, auto, 3), at).orElseThrow());
            assertTrue(NarrativeLines.autoChanged(before, new EpicSettingsStore.Settings(2, !auto, 5), at).isEmpty(),
                    "another setting tells nothing");
        }

        @ParameterizedTest
        @EnumSource(EpicRegisterItem.Register.class)
        @DisplayName("tells an item added to its register by the id, never by the statement")
        void registerAdded(EpicRegisterItem.Register register) {
            var finding = CoreGenerators.epicRegisterItems().next();
            var watch = register == EpicRegisterItem.Register.WATCHES;
            var item = EpicRegisterItem.builder().formatVersion(finding.formatVersion()).itemId(finding.itemId())
                    .register(register).statement(text).rules(List.of()).origin(finding.origin())
                    .state(finding.state()).openedAt(at).updatedAt(at.plusSeconds(1))
                    .trigger(watch ? new EpicRegisterItem.Trigger(EpicRegisterItem.TriggerKind.BASE_ADVANCED, null,
                            List.of("pm-core/src/main/java")) : null).build();

            var lines = NarrativeLines.registered(List.of(item));

            assertLine("register_added", at, Map.of("kind", watch ? "watch" : "finding", "item", item.itemId()),
                    lines.getFirst());
        }

        @Test
        @DisplayName("tells an item disposed outside a chat, and not one a chat disposed")
        void itemDisposed() {
            var byChat = CoreGenerators.reviewDrafts().next();
            var item = byChat.items().getFirst();
            var byOperator = ReviewDraft.builder().formatVersion(byChat.formatVersion())
                    .register(byChat.register()).updatedAt(byChat.updatedAt()).items(List.of(ReviewDraft.Item.builder().itemId(item.itemId())
                    .proposal(item.proposal()).disposition(item.disposition()).reviewedVersion(item.reviewedVersion())
                    .build())).build();

            var lines = NarrativeLines.disposed(null, byOperator);

            assertLine("item_disposed", byOperator.updatedAt(), Map.of("item", item.itemId(), "disposition", "keep"),
                    lines.getFirst());
            assertAll(
                    () -> assertTrue(NarrativeLines.disposed(null, byChat).isEmpty(),
                            "the chat's own disposition is no line"),
                    () -> assertTrue(NarrativeLines.disposed(byOperator, byOperator).isEmpty(),
                            "a disposition that stands is no event"));
        }
    }

    @Nested
    @DisplayName("of an entry")
    class OfAnEntry {

        // The digest is a fixture in the form of the manifest: 64 hexadecimal digits.
        private SourceManifest.Source source(String id, SourceManifest.Verdict verdict) {
            return SourceManifest.Source.builder().sourceId(id).kind(SourceManifest.Kind.ISSUE).reference(text)
                    .origin(text).trust(SourceManifest.Trust.UNTRUSTED).files(List.of(new SourceManifest.SourceFile(id + ".md", 1, "0".repeat(64))))
                    .addedAt(at)
                    .verdict(verdict).build();
        }

        @Test
        @DisplayName("tells a source added, flagged and removed by its id and kind, never by its text")
        void sources() {
            var unscreened = new SourceManifest(1, List.of(source("issue_1", SourceManifest.Verdict.UNSCREENED)));
            var flagged = new SourceManifest(2, List.of(source("issue_1", SourceManifest.Verdict.SUSPICIOUS)));
            var second = at.plusSeconds(1);

            var added = NarrativeLines.sources(null, unscreened, at);
            var screened = NarrativeLines.sources(unscreened, flagged, second);
            var removed = NarrativeLines.sources(flagged, new SourceManifest(3, List.of()), second);

            assertAll(
                    () -> assertEquals(1, added.size(), "an added source is one line"),
                    () -> assertEquals(1, screened.size(), "a flagged source is one line"),
                    () -> assertEquals(1, removed.size(), "a removed source is one line"),
                    () -> assertTrue(NarrativeLines.sources(flagged, flagged, second).isEmpty(),
                            "the same sources tell nothing"));
            assertLine("source_added", at, Map.of("source", "issue_1"), added.getFirst());
            assertLine("source_flagged", second, Map.of("source", "issue_1", "reason", "issue"), screened.getFirst());
            assertLine("source_removed", second, Map.of("source", "issue_1"), removed.getFirst());
        }
    }

    @Test
    @DisplayName("the catalogue is the closed list of the specification, and no key is derived twice")
    void closedCatalogue() {
        var names = new ArrayList<>(Stream.of(Key.values()).map(Key::wireName).toList());
        Collections.sort(names);

        assertAll(
                () -> assertEquals(28, names.size(), "the catalogue has the keys of its table"),
                () -> assertEquals(Optional.empty(), Key.fromWireName("chat.line.task_started"),
                        "a started task has no key"),
                () -> assertEquals(names.size(), names.stream().distinct().count(), "no key is there twice"));
    }
}
