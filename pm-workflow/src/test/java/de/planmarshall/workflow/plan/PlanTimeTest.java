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
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.queue.QueueTaskRecord.Attempt;
import de.planmarshall.core.queue.QueueTaskRecord.AttemptEnd;
import de.planmarshall.core.spi.HoldIntervals.HoldInterval;
import de.planmarshall.core.store.CiWaitRecord;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.MetricsRow.Phase;
import de.planmarshall.core.store.PlanHistoryLine;
import de.planmarshall.core.store.PlanHistoryLine.Event;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.ReplanRecord;
import de.planmarshall.core.store.ReplanTrigger;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.SleepSpan;
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.core.store.WaitRow;
import de.planmarshall.core.store.WaiverRequest;
import de.planmarshall.core.store.WaiverRequestOutcome;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.plan.PlanTime.Inputs;
import de.planmarshall.workflow.plan.PlanTime.OpenWait;
import de.planmarshall.workflow.plan.PlanTime.Split;
import de.planmarshall.workflow.plan.PlanTime.Subject;
import de.planmarshall.workflow.plan.PlanTime.Subject.Kind;
import de.planmarshall.workflow.plan.PlanTime.Unmeasured;
import de.planmarshall.workflow.plan.StateWaits.StateWait;

/**
 * Where the time of a plan went (Store Schemas § Where the Time Went). The instants, wire names and state ids are the
 * contract of the figure and stay literals; the intervals of the sum's proof are generated.
 */
@EnableGeneratorController
@DisplayName("Plan time")
class PlanTimeTest {

    private static final Instant T0 = Instant.parse("2026-12-01T08:00:00Z");
    private static final String PLAN_ID = PlanFixtures.PLAN_ID;
    private static final String EXECUTE = Phase.PHASE_5_EXECUTE.wireName();
    private static final String FINALIZE = Phase.PHASE_6_FINALIZE.wireName();
    private static final String CI_STATE = "finalize.concurrent-wait";
    private static final String ASK = "execute.ask";
    private static final String TASK = "execute.task";
    private static final String STEP = "execute.next";
    private static final String BUILD_STATE = "execute.build";
    private static final String UNKNOWN = "finalize.open-pr";
    private static final String PREREQUISITE_STATE = "replan.await-prerequisite";
    private static final String REVIEW_STATE = "finalize.review-window-wait";
    private static final String LEASE_STATE = "finalize.merge-lease";
    /** The path is the contract: the resource of the plan in the local API. */
    private static final String PLAN_PATH = "/api/v1/plans/" + PLAN_ID;
    /** The id is the contract: a composite state of the catalogue that runs several builds. */
    private static final String SWEEP = "execute.verify-sweep";
    private static final String DIGEST = "0123456789abcdef".repeat(4);
    private static final String GENERATION = "l-0000000000000001";
    private static final String QUEUE_TASK = "qt-0000000000000001";

    private static final Map<String, StateWait> STATES = Map.of(
            CI_STATE, StateWait.forReason(WaitReason.CI),
            ASK, StateWait.forReason(WaitReason.OPERATOR_WAIT),
            TASK, StateWait.forReason(WaitReason.MODEL_JOB),
            PREREQUISITE_STATE, StateWait.forReason(WaitReason.PREREQUISITE),
            REVIEW_STATE, StateWait.forReason(WaitReason.REVIEW_BOT_WINDOW),
            LEASE_STATE, StateWait.forReason(WaitReason.MERGE_MUTEX),
            BUILD_STATE, StateWait.forReason(WaitReason.BUILD),
            SWEEP, StateWait.ofSeveralJobs(WaitReason.BUILD),
            STEP, StateWait.NONE);

    private static Instant at(long seconds) {
        return T0.plusSeconds(seconds);
    }

    private static Duration seconds(long seconds) {
        return Duration.ofSeconds(seconds);
    }

    private static WorkflowStatus status(String phase, String state, Instant phaseEnteredAt) {
        return WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN)
                .scopeId(PLAN_ID)
                .phase(phase)
                .state(state)
                .callStack(List.of())
                .policyCounters(Map.of())
                .waiverRequests(List.of())
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .createdAt(T0)
                .phaseEnteredAt(phaseEnteredAt)
                .updatedAt(phaseEnteredAt)
                .retained(Map.of())
                .build();
    }

    private static WorkflowStatus running(String state) {
        return status(EXECUTE, state, T0);
    }

    private static WorkflowStatus ended(long seconds) {
        return status("completed", "plan.completed", at(seconds));
    }

    private static Inputs inputs(WorkflowStatus status, List<PlanHistoryLine> history, List<WaitRow> rows, long asOf) {
        return Inputs.builder()
                .status(status)
                .history(history)
                .waitRows(rows)
                .queueTasks(List.of())
                .sleepSpans(List.of())
                .holds(List.of())
                .stateWaits(line -> STATES.getOrDefault(line.node(), StateWait.UNKNOWN))
                .awaitedReviewers(List.of())
                .asOf(at(asOf))
                .build();
    }

    private static WaitRow row(WaitReason reason, long from, long to) {
        return new WaitRow(Phase.PHASE_5_EXECUTE, reason, reason.deliberate(), seconds(to - from).toMillis(), at(from));
    }

    private static PlanHistoryLine entered(long seq, String phase, String node, long at) {
        return PlanHistoryLine.of(seq, Event.ENTERED, node, List.of(), phase, null, 1, at(at));
    }

    private static PlanHistoryLine left(long seq, String phase, String node, long at) {
        return PlanHistoryLine.of(seq, Event.LEFT, node, List.of(), phase, "done", 1, at(at));
    }

    private static QueueTaskRecord task(long created, long closed, Attempt... attempts) {
        return QueueTaskRecord.builder()
                .queueTaskId(QUEUE_TASK)
                .kind(QueueTaskRecord.Kind.WORK)
                .role("writer")
                .taskClass(QueueTaskRecord.TaskClass.WRITER)
                .scope(new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, PLAN_ID))
                .entity("envelope-1")
                .stateId(TASK)
                .status(QueueTaskRecord.Status.CLOSED)
                .attempts(List.of(attempts))
                .signals(List.of())
                .consultations(List.of())
                .outcome(QueueTaskRecord.Outcome.SUBMITTED)
                .createdAt(at(created))
                .closedAt(at(closed))
                .build();
    }

    private static Attempt attempt(int number, long offered, long ended, AttemptEnd end) {
        return new Attempt(number, GENERATION, GENERATION, DIGEST, at(offered), null, at(ended), end, end.counts());
    }

    private static Duration sum(Split split) {
        return split.groups().values().stream().reduce(Duration.ZERO, Duration::plus)
                .plus(split.unmeasuredPart().map(PlanTime.Unmeasured::time).orElse(Duration.ZERO));
    }

    private static Duration timeOf(PlanTime time, WaitReason reason) {
        return time.reasons().stream().filter(item -> item.reason() == reason).map(PlanTime.ReasonTime::time)
                .findFirst().orElse(Duration.ZERO);
    }

    private static int countOf(PlanTime time, WaitReason reason) {
        return time.reasons().stream().filter(item -> item.reason() == reason).mapToInt(PlanTime.ReasonTime::count)
                .sum();
    }

    @Nested
    @DisplayName("The groups")
    class Groups {

        @ParameterizedTest
        @EnumSource(WaitReason.class)
        @DisplayName("every wait reason belongs to exactly one group")
        void everyReasonHasItsGroup(WaitReason reason) {
            var holders = Arrays.stream(TimeGroup.values()).filter(group -> group.reasons().contains(reason)).toList();

            assertEquals(List.of(TimeGroup.of(reason)), holders, "exactly one group must hold the reason");
        }

        @Test
        @DisplayName("the order of precedence and the wire names are the specification's")
        void orderIsTheSpecifications() {
            assertEquals(List.of("asleep", "operator", "paused", "external", "build", "other_work", "models", "runtime"),
                    Arrays.stream(TimeGroup.values()).map(TimeGroup::wireName).toList(),
                    "the groups stand in their order of precedence");
        }
    }

    @Nested
    @DisplayName("The split")
    class SplitOfTheSpan {

        @Test
        @DisplayName("overlapping rows count each instant once and each reason keeps its own sum")
        void overlappingRowsAddUp() {
            var rows = List.of(
                    row(WaitReason.CI, 100, 400),
                    row(WaitReason.PROVIDER_RATE_LIMIT, 200, 300),
                    row(WaitReason.OPERATOR_WAIT, 500, 600), row(WaitReason.ASLEEP, 600, 650),
                    row(WaitReason.OPERATOR_WAIT, 650, 800),
                    row(WaitReason.PAUSED, 550, 600), row(WaitReason.ASLEEP, 600, 650),
                    row(WaitReason.PAUSED, 650, 900));
            var history = List.of(entered(1, EXECUTE, STEP, 0));

            var time = PlanTime.of(inputs(ended(1000), history, rows, 5000));

            assertAll("the split of the span",
                    () -> assertEquals(seconds(1000), time.span().total(), "the span ends with the plan"),
                    () -> assertEquals(time.span().total(), sum(time.split()), "the parts add up to the span"),
                    () -> assertEquals(seconds(50), time.split().time(TimeGroup.ASLEEP), "one sleep counts once"),
                    () -> assertEquals(seconds(250), time.split().time(TimeGroup.OPERATOR),
                            "the operator comes before the pause"),
                    () -> assertEquals(seconds(100), time.split().time(TimeGroup.PAUSED),
                            "the pause counts where nobody was asked"),
                    () -> assertEquals(seconds(300), time.split().time(TimeGroup.EXTERNAL),
                            "the rate limit lies inside the CI wait"),
                    () -> assertEquals(seconds(300), time.split().time(TimeGroup.RUNTIME), "the rest is the runtime's"),
                    () -> assertEquals(seconds(300), timeOf(time, WaitReason.CI), "the CI wait keeps its own sum"),
                    () -> assertEquals(seconds(100), timeOf(time, WaitReason.PROVIDER_RATE_LIMIT),
                            "the rate limit keeps its own sum"),
                    () -> assertEquals(seconds(250), timeOf(time, WaitReason.OPERATOR_WAIT),
                            "the operator wait keeps its own sum"),
                    () -> assertEquals(seconds(300), timeOf(time, WaitReason.PAUSED), "the pause keeps its own sum"),
                    () -> assertEquals(1, countOf(time, WaitReason.PAUSED), "a wait cut by a sleep is one wait"),
                    () -> assertEquals(1, countOf(time, WaitReason.ASLEEP), "one sleep in two waits is one sleep"));
        }

        @RepeatedTest(50)
        @DisplayName("the parts add up to the span for any set of rows, rests and sleep spans")
        void generatedIntervalsAddUp() {
            var length = Generators.integers(1, 5_000_000).next();
            var millis = Generators.integers(-1_000_000, 6_000_000);
            var durations = Generators.integers(1, 2_000_000);
            var reasons = Generators.fixedValues(WaitReason.values());
            var rows = new ArrayList<WaitRow>();
            for (var index = Generators.integers(0, 40).next(); index > 0; index--) {
                var reason = reasons.next();
                rows.add(new WaitRow(Phase.PHASE_5_EXECUTE, reason, reason.deliberate(), durations.next(),
                        T0.plusMillis(millis.next())));
            }
            var nodes = Generators.fixedValues(CI_STATE, ASK, TASK, STEP, UNKNOWN);
            var phases = Generators.fixedValues(EXECUTE, FINALIZE);
            var history = new ArrayList<PlanHistoryLine>();
            var steps = Generators.integers(1, 900_000);
            var instant = T0.plusNanos(steps.next());
            for (var index = 1; index <= 12; index++) {
                history.add(PlanHistoryLine.of(index, Event.ENTERED, nodes.next(), List.of(), phases.next(), null, 1,
                        instant));
                instant = instant.plusNanos(steps.next() * 1_000_123L);
            }
            var sleep = new SleepSpan(T0.plusMillis(millis.next()), Duration.ofMillis(durations.next()),
                    T0.plusSeconds(100_000));

            var time = PlanTime.of(inputs(running(STEP), history, rows, 0).toBuilder().sleepSpans(List.of(sleep))
                    .asOf(T0.plusMillis(length)).build());

            assertAll("the sums of the generated plan",
                    () -> assertEquals(Duration.ofMillis(length), time.span().total(), "the span is the generated one"),
                    () -> assertEquals(time.span().total(), sum(time.split()), "the parts add up to the span"),
                    () -> assertEquals(time.span().total(),
                            time.phases().stream().map(PlanTime.PhaseTime::total).reduce(Duration.ZERO, Duration::plus),
                            "the phases add up to the span"),
                    () -> assertTrue(time.phases().stream().allMatch(phase -> phase.total().equals(sum(phase.split()))),
                            "the parts of every phase add up to it"));
        }

        @Test
        @DisplayName("an open decision counts as the operator's time up to the instant of the answer")
        void openDecisionCountsUpToNow() {
            var history = List.of(entered(1, EXECUTE, STEP, 0), left(2, EXECUTE, STEP, 40), entered(3, EXECUTE, ASK, 40));

            var time = PlanTime.of(inputs(running(ASK), history, List.of(), 100));

            assertAll("the open decision",
                    () -> assertEquals(seconds(60), time.split().time(TimeGroup.OPERATOR), "it counts up to the answer"),
                    () -> assertEquals(seconds(40), time.split().time(TimeGroup.RUNTIME), "before it the runtime worked"),
                    () -> assertEquals(1, countOf(time, WaitReason.OPERATOR_WAIT), "the open wait is counted"),
                    () -> assertEquals(Optional.empty(), time.span().end(), "a running plan has no end"),
                    () -> assertEquals(List.of(new PlanTime.TimeSpan(at(40), at(100))), time.operator(),
                            "the time of the operator is listed"));
        }

        @Test
        @DisplayName("a decision a cancelled plan left open counts up to the plan's end")
        void decisionCutOffByTheEnd() {
            var history = List.of(entered(1, EXECUTE, ASK, 10));

            var time = PlanTime.of(inputs(status("aborted", "plan.aborted", at(70)), history, List.of(), 5000));

            assertAll("the wait the end cut off",
                    () -> assertEquals(seconds(60), time.split().time(TimeGroup.OPERATOR), "it counts up to the end"),
                    () -> assertEquals(seconds(70), sum(time.split()), "the parts add up to the span"),
                    () -> assertEquals(Optional.empty(), time.current(), "an ended plan stands nowhere"));
        }

        @Test
        @DisplayName("a CI wait that was left without a row is unmeasured and named, never the runtime's")
        void unrecordedWaitIsUnmeasured() {
            var history = List.of(entered(1, FINALIZE, CI_STATE, 10), left(2, FINALIZE, CI_STATE, 60),
                    entered(3, FINALIZE, UNKNOWN, 60), left(4, FINALIZE, UNKNOWN, 65), entered(5, FINALIZE, STEP, 65));

            var time = PlanTime.of(inputs(ended(100), history, List.of(row(WaitReason.PROVIDER_RATE_LIMIT, 10, 20)),
                    100));
            var unmeasured = time.split().unmeasuredPart().orElseThrow();

            assertAll("the wait without a record",
                    () -> assertEquals(seconds(45), unmeasured.time(), "the time no row covers is unmeasured"),
                    () -> assertEquals(Set.of(WaitReason.CI), unmeasured.reasons(), "the missing reason is named"),
                    () -> assertEquals(Set.of(UNKNOWN), unmeasured.nodeIds(), "a state without a reason is named"),
                    () -> assertEquals(seconds(10), time.split().time(TimeGroup.EXTERNAL), "the recorded part counts"),
                    () -> assertEquals(seconds(45), time.split().time(TimeGroup.RUNTIME), "the rest is the runtime's"));
        }

        @Test
        @DisplayName("a row of another writer that ends before the state was left leaves the rest of the wait unmeasured")
        void rowEndingEarlyHidesNoWait() {
            var history = List.of(entered(1, FINALIZE, CI_STATE, 10), left(2, FINALIZE, CI_STATE, 60),
                    entered(3, FINALIZE, STEP, 60));

            var unmeasured = PlanTime.of(inputs(running(STEP), history, List.of(row(WaitReason.CI, 10, 20)), 100)).split()
                    .unmeasuredPart().orElseThrow();

            assertAll("the rest of the wait",
                    () -> assertEquals(seconds(40), unmeasured.time(), "the time behind the row is not measured"),
                    () -> assertEquals(Set.of(WaitReason.CI), unmeasured.reasons(), "the reason of the state is named"));
        }

        @Test
        @DisplayName("a row of one job of a composite state leaves the rest of the state unmeasured")
        void rowOfOneJobOfAComposite() {
            var history = List.of(entered(1, EXECUTE, SWEEP, 10), left(2, EXECUTE, SWEEP, 60),
                    entered(3, EXECUTE, STEP, 60));

            var split = PlanTime.of(inputs(running(STEP), history, List.of(row(WaitReason.BUILD, 10, 20)), 100))
                    .split();
            var unmeasured = split.unmeasuredPart().orElseThrow();

            assertAll("the composite state",
                    () -> assertEquals(seconds(10), split.time(TimeGroup.BUILD), "the job's row counts as build"),
                    () -> assertEquals(seconds(40), unmeasured.time(), "the rest of the state is not measured"),
                    () -> assertEquals(Set.of(WaitReason.BUILD), unmeasured.reasons(),
                            "the reason of the state is named"));
        }

        @Test
        @DisplayName("control: a build state the engine writes for is recorded by its row")
        void rowOfABuildStateRecordsIt() {
            var history = List.of(entered(1, EXECUTE, BUILD_STATE, 10), left(2, EXECUTE, BUILD_STATE, 60),
                    entered(3, EXECUTE, STEP, 60));

            var split = PlanTime.of(inputs(running(STEP), history, List.of(row(WaitReason.BUILD, 10, 55)), 100))
                    .split();

            assertAll("the build state",
                    () -> assertEquals(seconds(45), split.time(TimeGroup.BUILD), "the engine's row counts as build"),
                    () -> assertEquals(Optional.empty(), split.unmeasuredPart(), "the wait has its record"));
        }

        @Test
        @DisplayName("a row of another reason does not record the wait of a state")
        void rowOfAnotherReasonRecordsNothing() {
            var history = List.of(entered(1, EXECUTE, ASK, 10), left(2, EXECUTE, ASK, 60),
                    entered(3, EXECUTE, STEP, 60));

            var unmeasured = PlanTime.of(inputs(running(STEP), history, List.of(row(WaitReason.BUILD, 10, 20)), 100))
                    .split().unmeasuredPart().orElseThrow();

            assertAll("the wait behind a foreign row",
                    () -> assertEquals(seconds(40), unmeasured.time(), "the rest of the wait is not measured"),
                    () -> assertEquals(Set.of(WaitReason.OPERATOR_WAIT), unmeasured.reasons(),
                            "the reason of the state is named"));
        }

        @Test
        @DisplayName("a wait the machine slept into is recorded by the row behind the sleep")
        void sleepOverTheEntryKeepsTheRecord() {
            var history = List.of(entered(1, EXECUTE, ASK, 0), left(2, EXECUTE, ASK, 65), entered(3, EXECUTE, STEP, 65));
            var rows = List.of(row(WaitReason.ASLEEP, 0, 20), row(WaitReason.OPERATOR_WAIT, 20, 60));

            var split = PlanTime.of(inputs(running(STEP), history, rows, 100)).split();

            assertAll("the wait behind the sleep",
                    () -> assertEquals(Optional.empty(), split.unmeasuredPart(), "the wait has its record"),
                    () -> assertEquals(seconds(40), split.time(TimeGroup.OPERATOR), "the wait counts as recorded"));
        }

        @Test
        @DisplayName("what follows a recorded wait up to the next line of the history is the runtime's work")
        void timeBehindARecordedWaitIsTheRuntimes() {
            var history = List.of(entered(1, EXECUTE, ASK, 0), left(2, EXECUTE, ASK, 65), entered(3, EXECUTE, UNKNOWN, 65),
                    left(4, EXECUTE, UNKNOWN, 90), entered(5, EXECUTE, STEP, 90));

            var time = PlanTime.of(inputs(running(STEP), history,
                    List.of(row(WaitReason.OPERATOR_WAIT, 0, 60), row(WaitReason.GIT, 65, 80)), 100));

            assertAll("the recorded waits",
                    () -> assertEquals(Optional.empty(), time.split().unmeasuredPart(), "both waits have their record"),
                    () -> assertEquals(seconds(60), time.split().time(TimeGroup.OPERATOR), "the wait counts as recorded"),
                    () -> assertEquals(seconds(40), time.split().time(TimeGroup.RUNTIME), "the rest is the runtime's"));
        }

        @Test
        @DisplayName("a gap of one millisecond nobody recorded is unmeasured, however short it is")
        void shortGapStaysUnmeasured() {
            var began = T0.plusMillis(1);
            var history = List.of(entered(1, FINALIZE, CI_STATE, 0), left(2, FINALIZE, CI_STATE, 60),
                    entered(3, FINALIZE, STEP, 60));
            var late = new WaitRow(Phase.PHASE_6_FINALIZE, WaitReason.CI, false,
                    Duration.between(began, at(60)).toMillis(), began);
            var brief = List.of(PlanHistoryLine.of(1, Event.ENTERED, CI_STATE, List.of(), FINALIZE, null, 1, T0),
                    PlanHistoryLine.of(2, Event.ENTERED, STEP, List.of(), FINALIZE, null, 1, began));
            var noHistory = inputs(running(STEP), List.of(), List.of(), 0).toBuilder().asOf(began).build();

            assertAll("one millisecond without a record",
                    () -> assertEquals(Duration.ofMillis(1), unmeasured(inputs(running(STEP), history, List.of(late), 60)),
                            "a row that began late leaves its gap"),
                    () -> assertEquals(Duration.ofMillis(1), unmeasured(inputs(running(STEP), brief, List.of(), 1)),
                            "a short wait no engine records is unmeasured"),
                    () -> assertEquals(Duration.ofMillis(1), unmeasured(noHistory),
                            "a plan without a history is unmeasured"));
        }

        @Test
        @DisplayName("a wait too short for its row has no record either and is unmeasured")
        void waitTooShortForItsRow() {
            var start = T0.plusNanos(900_000L);
            var next = T0.plusNanos(1_200_000L);
            var history = List.of(PlanHistoryLine.of(1, Event.ENTERED, TASK, List.of(), EXECUTE, null, 1, start),
                    PlanHistoryLine.of(2, Event.ENTERED, STEP, List.of(), EXECUTE, null, 1, next));

            assertEquals(Duration.ofMillis(1), unmeasured(inputs(running(STEP), history, List.of(), 1)),
                    "no row says that the runtime worked");
        }

        private Duration unmeasured(Inputs inputs) {
            return PlanTime.of(inputs).split().unmeasuredPart().map(Unmeasured::time).orElse(Duration.ZERO);
        }

        @Test
        @DisplayName("a plan without a history claims nothing for the runtime")
        void noHistoryIsUnmeasured() {
            var time = PlanTime.of(inputs(running(STEP), List.of(), List.of(row(WaitReason.BUILD, 0, 30)), 100));

            assertAll("the plan without a history",
                    () -> assertEquals(seconds(70), time.split().unmeasuredPart().orElseThrow().time(),
                            "the uncovered time is unmeasured"),
                    () -> assertEquals(Duration.ZERO, time.split().time(TimeGroup.RUNTIME), "the runtime claims nothing"),
                    () -> assertEquals(List.of(), time.phases(), "no phase is told apart"),
                    () -> assertFalse(time.current().orElseThrow().unmeasured(), "no wait is claimed for it"),
                    () -> assertEquals(Optional.empty(), time.current().orElseThrow().entered(),
                            "the instant of the state is not known"));
        }
    }

    @Nested
    @DisplayName("The model queue")
    class ModelQueue {

        private final List<PlanHistoryLine> history = List.of(entered(1, EXECUTE, TASK, 10), left(2, EXECUTE, TASK, 110),
                entered(3, EXECUTE, STEP, 110));
        private final List<WaitRow> rows = List.of(row(WaitReason.MODEL_JOB, 10, 110));

        @Test
        @DisplayName("the time a task stood in the queue is a figure inside the models")
        void queuedInsideModels() {
            var queued = task(10, 110, attempt(1, 30, 50, AttemptEnd.WORKER_LOST), attempt(2, 65, 110, AttemptEnd.CLOSED));

            var time = PlanTime.of(inputs(ended(200), history, rows, 200).toBuilder().queueTasks(List.of(queued)).build());

            assertAll("the queue time",
                    () -> assertEquals(Optional.of(seconds(35)), time.split().queued(),
                            "it is the time without an attempt"),
                    () -> assertEquals(seconds(100), time.split().time(TimeGroup.MODELS), "the models keep all of it"),
                    () -> assertEquals(seconds(200), sum(time.split()), "the parts add up to the span"),
                    () -> assertEquals(Optional.of(seconds(35)), time.phases().getFirst().split().queued(),
                            "the phase shows its queue time"));
        }

        @Test
        @DisplayName("a task nobody took yet stands in the queue up to the instant of the answer")
        void openTaskIsStillQueued() {
            var open = task(10, 110).toBuilder().status(QueueTaskRecord.Status.QUEUED).outcome(null).closedAt(null).build();

            var time = PlanTime.of(inputs(running(TASK), List.of(entered(1, EXECUTE, TASK, 10)), List.of(), 80).toBuilder()
                    .queueTasks(List.of(open)).build());

            assertAll("the queued task",
                    () -> assertEquals(Optional.of(seconds(70)), time.split().queued(), "all of the wait is queue time"),
                    () -> assertEquals(seconds(70), time.split().time(TimeGroup.MODELS), "the models keep all of it"));
        }

        @Test
        @DisplayName("without the task's queue record the queue time is unmeasured, never zero")
        void goneRecordsAreUnmeasured() {
            var time = PlanTime.of(inputs(ended(200), history, rows, 200));

            assertEquals(Optional.empty(), time.split().queued(), "a gone record leaves no queue time");
        }

        @Test
        @DisplayName("a plan without a model wait stood in no queue")
        void noModelWaitIsZero() {
            var time = PlanTime.of(inputs(ended(200), List.of(entered(1, EXECUTE, STEP, 0)), List.of(), 200));

            assertEquals(Optional.of(Duration.ZERO), time.split().queued(), "nothing waited for a worker");
        }
    }

    @Nested
    @DisplayName("The phases")
    class Phases {

        @Test
        @DisplayName("a phase entered twice has two runs, and its split adds up to its time")
        void loopBackCountsRuns() {
            var history = List.of(entered(1, EXECUTE, STEP, 5), left(2, EXECUTE, STEP, 50),
                    entered(3, FINALIZE, ASK, 50), left(4, FINALIZE, ASK, 80),
                    entered(5, EXECUTE, STEP, 80), left(6, EXECUTE, STEP, 90),
                    entered(7, FINALIZE, STEP, 90), entered(8, "completed", "plan.completed", 100));

            var time = PlanTime.of(inputs(ended(100), history, List.of(row(WaitReason.OPERATOR_WAIT, 50, 80)), 100));
            var execute = time.phases().getFirst();
            var finalizing = time.phases().getLast();

            assertAll("the phases",
                    () -> assertEquals(List.of(Phase.PHASE_5_EXECUTE, Phase.PHASE_6_FINALIZE),
                            time.phases().stream().map(PlanTime.PhaseTime::phase).toList(),
                            "a terminal phase is no phase of the split"),
                    () -> assertEquals(2, execute.runs(), "the loop back is a second run"),
                    () -> assertEquals(seconds(60), execute.total(), "the time of both runs is added"),
                    () -> assertEquals(execute.total(), sum(execute.split()), "the parts add up to the phase"),
                    () -> assertEquals(seconds(40), finalizing.total(), "the other phase has the rest"),
                    () -> assertEquals(seconds(30), finalizing.split().time(TimeGroup.OPERATOR),
                            "the wait counts in its phase"));
        }
    }

    @Nested
    @DisplayName("Where a running plan stands")
    class Standing {

        private OpenWait only(Inputs inputs) {
            var waits = PlanTime.nowOf(inputs).orElseThrow().waits();
            assertEquals(1, waits.size(), "exactly one wait must be open");
            return waits.getFirst();
        }

        @Test
        @DisplayName("a CI wait names its group, its beginning, its expected duration and its last change")
        void openCiWait() {
            var watch = new CiWaitRecord(seconds(600), at(12), at(30), at(40), null);
            var status = running(CI_STATE).toBuilder().ciWaits(Map.of(CI_STATE, watch))
                    .activeJob(new WorkflowStatus.ActiveJob(CI_STATE, CI_STATE)).build();
            var inputs = inputs(status, List.of(entered(1, FINALIZE, CI_STATE, 10)), List.of(), 100);

            var now = PlanTime.nowOf(inputs).orElseThrow();
            var expected = OpenWait.builder().group(TimeGroup.EXTERNAL).reason("ci").since(at(10)).expected(seconds(600))
                    .lastChange(at(30)).subject(Subject.of(Kind.STATE)).build();

            assertAll("the open CI wait",
                    () -> assertEquals(CI_STATE, now.nodeId(), "the plan's state is named"),
                    () -> assertEquals(Optional.of(at(10)), now.entered(), "the instant it was entered is named"),
                    () -> assertEquals(List.of(expected), now.waits(), "the wait names all that is known"),
                    () -> assertEquals(Optional.of(now), PlanTime.of(inputs).current(),
                            "the whole answer says the same"));
        }

        @Test
        @DisplayName("an integrity hold counts as the operator's time")
        void integrityHoldIsTheOperators() {
            var condition = condition("integrity_breach", 50);
            var status = running(STEP).toBuilder().pendingCondition(condition).build();
            // Contract: the id of the hold as the operator's acts on it read it
            var holdId = "integrity_hold:plan:%s:%d".formatted(status.scopeId(), at(50).toEpochMilli());

            var inputs = inputs(status, List.of(entered(1, EXECUTE, STEP, 0)), List.of(), 80);

            assertAll("the integrity hold",
                    () -> assertEquals(seconds(30), PlanTime.of(inputs).split().time(TimeGroup.OPERATOR),
                            "it counts from the instant it was raised"),
                    () -> assertEquals("integrity_hold", only(inputs).reason(), "the wait is listed once"),
                    () -> assertEquals(new Subject(Kind.HOLD, PLAN_PATH + "/holds/" + holdId, null),
                            only(inputs).subject(), "the subject is the hold at its path"));
        }

        @Test
        @DisplayName("an overdue hold adds no open wait and leaves the awaited operation and its group as they are")
        void overdueHoldChangesNoGroup() {
            var overdue = HoldInterval.builder().id("hold-1").kind("hold").openedAt(at(60)).reason("overdue").build();
            var closed = HoldInterval.builder().id("hold-0").kind("hold").openedAt(at(20)).closedAt(at(30))
                    .reason("stalled").build();
            var named = HoldInterval.builder().id("hold-2").kind("hold").openedAt(at(70)).reason("ci").build();
            var plain = inputs(running(CI_STATE), List.of(entered(1, FINALIZE, CI_STATE, 10)), List.of(), 100);
            var held = plain.toBuilder().holds(List.of(closed, overdue)).build();
            var both = PlanTime.nowOf(plain.toBuilder().holds(List.of(overdue, named)).build()).orElseThrow();
            var unknown = inputs(running(UNKNOWN), List.of(entered(1, EXECUTE, UNKNOWN, 10)), List.of(), 100)
                    .toBuilder().holds(List.of(overdue)).build();

            assertAll("the overdue hold",
                    () -> assertEquals(PlanTime.of(plain).split(), PlanTime.of(held).split(), "the split is the same"),
                    () -> assertEquals(PlanTime.nowOf(plain), PlanTime.nowOf(held), "the hold adds no wait"),
                    () -> assertEquals("ci", only(held).reason(), "the wait keeps its own reason"),
                    () -> assertEquals(PlanTime.nowOf(plain).orElseThrow(), both, "no hold of any reason adds one"),
                    () -> assertEquals(List.of(), PlanTime.nowOf(unknown).orElseThrow().waits(),
                            "over unmeasured time it adds none either"),
                    () -> assertTrue(PlanTime.nowOf(unknown).orElseThrow().unmeasured(),
                            "the time under it stays unmeasured"));
        }

        @Test
        @DisplayName("a condition the server remedies gives no open wait and leaves the time its group")
        void remediedConditionIsNoWait() {
            var status = running(STEP).toBuilder().pendingCondition(condition("job_incomplete", 50)).build();
            var same = HoldInterval.builder().id("c-1").kind("condition").openedAt(at(50)).reason("job_incomplete")
                    .build();
            var inputs = inputs(status, List.of(entered(1, EXECUTE, STEP, 0)), List.of(), 80).toBuilder()
                    .holds(List.of(same)).build();

            var waiting = inputs(running(CI_STATE), List.of(entered(1, FINALIZE, CI_STATE, 10)), List.of(), 80);
            var waitingBeside = waiting.toBuilder().holds(List.of(same)).status(waiting.status().toBuilder()
                    .pendingCondition(condition("job_incomplete", 50)).build()).build();

            var now = PlanTime.nowOf(inputs).orElseThrow();

            assertAll("the open condition",
                    () -> assertEquals(PlanTime.of(waiting).split(), PlanTime.of(waitingBeside).split(),
                            "over a wait the time keeps its group"),
                    () -> assertEquals("ci", only(waitingBeside).reason(), "the wait under it is the one wait"),
                    () -> assertEquals(List.of(), now.waits(), "the remedy is work and no wait"),
                    () -> assertFalse(now.unmeasured(), "the plan works on the remedy"),
                    () -> assertEquals(seconds(80), PlanTime.of(inputs).split().time(TimeGroup.RUNTIME),
                            "its time is the runtime's"));
        }

        @Test
        @DisplayName("a condition only the operator clears counts as the operator's time and is listed once")
        void conditionHoldIsTheOperators() {
            var status = running(STEP).toBuilder().pendingCondition(condition("precondition_unmet", 50)).build();
            var same = HoldInterval.builder().id("c-1").kind("condition").openedAt(at(50)).reason("precondition_unmet")
                    .build();
            var kept = HoldInterval.builder().id("c-2").kind("hold").openedAt(at(50)).reason("condition_hold").build();
            var inputs = inputs(status, List.of(entered(1, EXECUTE, STEP, 0)), List.of(), 80).toBuilder()
                    .holds(List.of(same, kept)).build();

            var wait = only(inputs);

            assertAll("the condition hold",
                    () -> assertEquals("condition_hold", wait.reason(), "the wait names the hold's reason"),
                    () -> assertEquals(TimeGroup.OPERATOR, wait.group(), "the hold waits for the operator"),
                    () -> assertEquals(at(50), wait.since(), "it counts from the raise"),
                    () -> assertEquals(new Subject(Kind.HOLD, PLAN_PATH + "/holds/c-1", null), wait.subject(),
                            "the subject is the hold at its path"),
                    () -> assertEquals(Subject.of(Kind.HOLD),
                            only(inputs.toBuilder().holds(List.of()).build()).subject(),
                            "a hold without an id has no address"),
                    () -> assertEquals(seconds(30), PlanTime.of(inputs).split().time(TimeGroup.OPERATOR),
                            "the held time is the operator's"));
        }

        @Test
        @DisplayName("a stalled hold counts as the operator's time, before the wait of the state under it")
        void stalledHoldIsTheOperators() {
            var status = running(CI_STATE).toBuilder().updatedAt(at(40)).build();
            var stall = HoldInterval.builder().id("hold-1").kind("hold").openedAt(at(40)).reason("stalled").build();
            var inputs = inputs(status, List.of(entered(1, FINALIZE, CI_STATE, 10)), List.of(), 100).toBuilder()
                    .holds(List.of(stall)).build();

            var waits = PlanTime.nowOf(inputs).orElseThrow().waits();
            var split = PlanTime.of(inputs).split();

            assertAll("the stalled hold",
                    () -> assertEquals(List.of("stalled", "ci"), waits.stream().map(OpenWait::reason).toList(),
                            "the hold stands first and once"),
                    () -> assertEquals(new Subject(Kind.HOLD, PLAN_PATH + "/holds/hold-1", null),
                            waits.getFirst().subject(), "the subject is the hold at its path"),
                    () -> assertEquals(seconds(60), split.time(TimeGroup.OPERATOR), "the stall is the operator's"),
                    () -> assertEquals(seconds(30), split.time(TimeGroup.EXTERNAL),
                            "the time before it is the wait's"));
        }

        @Test
        @DisplayName("a stall that was released without progress and found again is open from the end of its row")
        void continuedStallIsOpenFromItsRow() {
            var status = running(CI_STATE).toBuilder().updatedAt(at(40)).build();
            var stall = HoldInterval.builder().id("hold-2").kind("hold").openedAt(at(40)).reason("stalled").build();
            var inputs = inputs(status, List.of(entered(1, FINALIZE, CI_STATE, 10)),
                    List.of(row(WaitReason.STALLED, 40, 70)), 100).toBuilder().holds(List.of(stall)).build();

            assertEquals(at(70), PlanTime.nowOf(inputs).orElseThrow().waits().getFirst().since(),
                    "the recorded part is not open any more");
            var stalled = stalled(inputs);
            assertEquals(seconds(60), stalled.time(), "no part of the stall is counted twice");
            assertEquals(1, stalled.count(), "both parts are one stall");
        }

        @Test
        @DisplayName("the recorded sleep of a continued stall stays asleep, whether the runtime still knows it or not")
        void continuedStallKeepsItsSleep() {
            var status = running(CI_STATE).toBuilder().updatedAt(at(40)).build();
            var stall = HoldInterval.builder().id("hold-2").kind("hold").openedAt(at(40)).reason("stalled").build();
            var forgotten = inputs(status, List.of(entered(1, FINALIZE, CI_STATE, 10)),
                    List.of(row(WaitReason.STALLED, 40, 60), row(WaitReason.ASLEEP, 60, 70)), 100).toBuilder()
                    .holds(List.of(stall)).build();
            var known = forgotten.toBuilder().sleepSpans(List.of(new SleepSpan(at(60), seconds(10), at(70)))).build();

            assertAll("the stall around its sleep",
                    () -> assertEquals(seconds(50), stalled(forgotten).time(), "the row alone keeps the sleep out"),
                    () -> assertEquals(seconds(50), stalled(known).time(), "the span does not count the sleep twice"),
                    () -> assertEquals(1, stalled(forgotten).count(), "the parts are one stall by the rows"),
                    () -> assertEquals(1, stalled(known).count(), "the parts are one stall with the span"));
        }

        private static PlanTime.ReasonTime stalled(PlanTime.Inputs inputs) {
            return PlanTime.of(inputs).reasons().stream().filter(time -> time.reason() == WaitReason.STALLED)
                    .findFirst().orElseThrow();
        }

        @Test
        @DisplayName("a stall before the last progress and the open one after it are two waits")
        void stallsAroundProgressAreTwo() {
            var status = running(CI_STATE).toBuilder().updatedAt(at(40)).build();
            var stall = HoldInterval.builder().id("hold-2").kind("hold").openedAt(at(40)).reason("stalled").build();
            var inputs = inputs(status, List.of(entered(1, FINALIZE, CI_STATE, 10)),
                    List.of(row(WaitReason.STALLED, 20, 40)), 100).toBuilder().holds(List.of(stall)).build();

            assertEquals(2, stalled(inputs).count(), "the progress between them makes them two");
        }

        @Test
        @DisplayName("a stall the plan has moved on from, and one of an ended plan, are no open wait")
        void outlivedStallIsNoWait() {
            var stall = HoldInterval.builder().id("hold-1").kind("hold").openedAt(at(40)).reason("stalled").build();
            var moved = inputs(running(STEP).toBuilder().updatedAt(at(60)).build(),
                    List.of(entered(1, EXECUTE, STEP, 0)), List.of(), 100).toBuilder().holds(List.of(stall)).build();
            var over = inputs(ended(100).toBuilder().updatedAt(at(40)).build(),
                    List.of(entered(1, EXECUTE, STEP, 0)), List.of(), 200).toBuilder().holds(List.of(stall)).build();

            assertAll("the stall that is over",
                    () -> assertEquals(List.of(), PlanTime.nowOf(moved).orElseThrow().waits(),
                            "progress ended the stall"),
                    () -> assertEquals(Duration.ZERO, PlanTime.of(moved).split().time(TimeGroup.OPERATOR),
                            "no time of a plan that moves is the operator's"),
                    () -> assertEquals(Duration.ZERO, PlanTime.of(over).split().time(TimeGroup.OPERATOR),
                            "the end closes the stall by its row"));
        }

        @Test
        @DisplayName("a pause over an open question stands behind it")
        void pauseBehindTheQuestion() {
            var pause = PlanPauseRecord.builder().point(PlanPauseRecord.NOW).requestedAt(at(20)).reachedAt(at(20))
                    .channel(PlanPauseRecord.CLI).build();
            var status = running(ASK).toBuilder().pause(pause).build();

            var now = PlanTime.nowOf(inputs(status, List.of(entered(1, EXECUTE, ASK, 30)), List.of(), 80)).orElseThrow();

            assertAll("the pause and the question",
                    () -> assertEquals(List.of("operator_wait", "paused"),
                            now.waits().stream().map(OpenWait::reason).toList(),
                            "the waits stand in the order of their groups"),
                    () -> assertEquals("operator_wait", now.firstWait().orElseThrow().reason(),
                            "the first wait is the one that counts"),
                    () -> assertEquals(new Subject(Kind.PLAN, PLAN_PATH, null), now.waits().getLast().subject(),
                            "the pause is the plan's own"));
        }

        @Test
        @DisplayName("a composite state is told by the job that runs in it")
        void runningJobTellsTheReason() {
            var job = WorkflowStatus.JobEntry.builder().jobId("b-0000000000000001").kind("build").status("running")
                    .startedAt(at(12)).build();
            var status = running(UNKNOWN).toBuilder().activeJobs(Map.of("compile", job))
                    .activeJob(new WorkflowStatus.ActiveJob(UNKNOWN, UNKNOWN)).build();

            var wait = only(inputs(status, List.of(entered(1, EXECUTE, UNKNOWN, 10)), List.of(), 80));

            assertAll("the running job",
                    () -> assertEquals(TimeGroup.BUILD, wait.group(), "the job gives the group"),
                    () -> assertEquals(Subject.of(Kind.JOB), wait.subject(), "a job has no resource path"));
        }

        @ParameterizedTest
        @CsvSource({"git, git, RUNTIME", "ci, ci, EXTERNAL", "build, build, BUILD"})
        @DisplayName("the kind of the running job gives the reason and the group")
        void kindOfTheJobGivesTheGroup(String kind, String reason, TimeGroup group) {
            var settled = WorkflowStatus.JobEntry.builder().jobId("b-0000000000000001").kind("build").status("succeeded")
                    .startedAt(at(11)).build();
            var running = WorkflowStatus.JobEntry.builder().jobId("b-0000000000000002").kind(kind).status("queued")
                    .startedAt(at(12)).build();
            var status = running(UNKNOWN).toBuilder().activeJobs(Map.of("first", settled, "second", running)).build();

            var wait = only(inputs(status, List.of(entered(1, EXECUTE, UNKNOWN, 10)), List.of(), 80));

            assertAll("the wait for the job",
                    () -> assertEquals(reason, wait.reason(), "the job's kind gives the reason"),
                    () -> assertEquals(group, wait.group(), "the reason gives the group"),
                    () -> assertEquals(Subject.of(Kind.JOB), wait.subject(), "the job is waited for"),
                    () -> assertEquals(at(12), wait.since(), "a settled job is not waited for"));
        }

        @Test
        @DisplayName("a build state names the job it is bound to")
        void boundJobIsTheSubject() {
            var status = running(BUILD_STATE).toBuilder()
                    .activeJob(new WorkflowStatus.ActiveJob(BUILD_STATE, "b-0000000000000001")).build();

            var wait = only(inputs(status, List.of(entered(1, EXECUTE, BUILD_STATE, 10)), List.of(), 80));

            assertEquals(Subject.of(Kind.JOB), wait.subject(), "the bound job is the subject");
        }

        @Test
        @DisplayName("a model wait names the task that has not ended")
        void openTaskIsTheSubject() {
            var tasks = Map.of("envelope-1", new WorkflowStatus.TaskEntry(QUEUE_TASK, "writer", "leased", null, null),
                    "envelope-2", new WorkflowStatus.TaskEntry("qt-0000000000000002", "writer", "ended", "submitted", null));
            var status = running(TASK).toBuilder().activeTasks(tasks).build();

            var wait = only(inputs(status, List.of(entered(1, EXECUTE, TASK, 10)), List.of(), 80));

            assertAll("the open model wait",
                    () -> assertEquals(TimeGroup.MODELS, wait.group(), "the models are waited for"),
                    () -> assertEquals(new Subject(Kind.TASK, PLAN_PATH + "/tasks/" + QUEUE_TASK + "/activity", null),
                            wait.subject(), "the open task is the subject"));
        }

        @Test
        @DisplayName("an operator wait names the open waiver request")
        void openWaiverIsTheSubject() {
            var answered = waiver("WR-0001", WaiverRequestOutcome.CANCELLED);
            var status = running(ASK).toBuilder().waiverRequests(List.of(answered, waiver("WR-0002", null))).build();

            var wait = only(inputs(status, List.of(entered(1, EXECUTE, ASK, 10)), List.of(), 80));

            assertEquals(new Subject(Kind.DECISION, PLAN_PATH + "/waiver-requests/WR-0002", null), wait.subject(),
                    "the open request is the subject");
        }

        @Test
        @DisplayName("a wait for a recorded follow-up is named by the follow-up's title")
        void followUpIsNamedByItsTitle() {
            var followUp = CoreGenerators.followUpRecords().next();
            var replan = ReplanRecord.builder().replanId("RP-1")
                    .trigger(ReplanTrigger.builder().kind(ReplanTrigger.Kind.CEILING).evidenceKey("evidence")
                            .checkpoint("execute.next").phase(EXECUTE).raisedAt(at(8)).build())
                    .decidedBy(ReplanRecord.DecidedBy.TASK).queueTaskId(QUEUE_TASK)
                    .action(ReplanRecord.Action.WAIT_FOR_PREREQUISITE).rationale("rationale")
                    .prerequisite(ReplanRecord.Prerequisite.builder().kind(ReplanRecord.Prerequisite.Kind.FOLLOW_UP)
                            .ref(followUp.followUpId()).waitStartedAt(at(10)).deadlineAt(at(3610)).build())
                    .recordedAt(at(9)).build();
            var status = running(PREREQUISITE_STATE).toBuilder().replans(List.of(replan))
                    .followUps(List.of(followUp)).build();

            var wait = only(inputs(status, List.of(entered(1, EXECUTE, PREREQUISITE_STATE, 10)), List.of(), 80));

            assertEquals(new Subject(Kind.PLAN, null, followUp.title()), wait.subject(),
                    "the label is the follow-up's title");
        }

        @ParameterizedTest
        // Contract: the kinds and reasons by which an interval names the hold of a condition; "-" is no reason
        @CsvSource({"condition,precondition_unmet", "condition,-", "hold,condition", "hold,condition_hold"})
        @DisplayName("every form of a condition hold's interval gives the hold its path")
        void conditionHoldHasItsPath(String kind, String reason) {
            var status = running(STEP).toBuilder().pendingCondition(condition("precondition_unmet", 50)).build();
            var interval = HoldInterval.builder().id("c-1").kind(kind).openedAt(at(50))
                    .reason("-".equals(reason) ? null : reason).build();

            var wait = only(inputs(status, List.of(entered(1, EXECUTE, STEP, 0)), List.of(), 80).toBuilder()
                    .holds(List.of(interval)).build());

            assertEquals(new Subject(Kind.HOLD, PLAN_PATH + "/holds/c-1", null), wait.subject(),
                    "the subject is the hold at its path");
        }

        private WaiverRequest waiver(String id, @Nullable WaiverRequestOutcome outcome) {
            return WaiverRequest.builder().requestId(id).gate("gate").rationale("rationale")
                    .requestedAt(at(5)).outcome(outcome).build();
        }

        @ParameterizedTest
        @EnumSource(ReplanRecord.Prerequisite.Kind.class)
        @DisplayName("a prerequisite wait names what it waits for and how long it may take")
        void prerequisiteIsTheSubject(ReplanRecord.Prerequisite.Kind kind) {
            var ref = Generators.letterStrings(4, 12).next();
            // Contract: a plan has a path, a pull request's record holds its number alone, a follow-up is no plan yet
            var subject = switch (kind) {
                case PULL_REQUEST -> new Subject(Kind.PR, null, ref);
                case PLAN -> new Subject(Kind.PLAN, "/api/v1/plans/" + ref, null);
                case FOLLOW_UP -> new Subject(Kind.PLAN, null, ref);
            };
            var replan = ReplanRecord.builder().replanId("RP-1")
                    .trigger(ReplanTrigger.builder().kind(ReplanTrigger.Kind.CEILING).evidenceKey("evidence")
                            .checkpoint("execute.next").phase(EXECUTE).raisedAt(at(8)).build())
                    .decidedBy(ReplanRecord.DecidedBy.TASK).queueTaskId(QUEUE_TASK)
                    .action(ReplanRecord.Action.WAIT_FOR_PREREQUISITE).rationale("rationale")
                    .prerequisite(ReplanRecord.Prerequisite.builder().kind(kind)
                            .ref(ref).waitStartedAt(at(10)).deadlineAt(at(3610)).build())
                    .recordedAt(at(9)).build();
            var status = running(PREREQUISITE_STATE).toBuilder().replans(List.of(replan)).build();

            var wait = only(inputs(status, List.of(entered(1, EXECUTE, PREREQUISITE_STATE, 10)), List.of(), 80));

            assertAll("the open prerequisite wait",
                    () -> assertEquals(TimeGroup.OTHER_WORK, wait.group(), "other work is waited for"),
                    () -> assertEquals(subject, wait.subject(), "the prerequisite is named"),
                    () -> assertEquals(seconds(3600), wait.expected(), "its deadline gives the expected duration"));
        }

        @Test
        @DisplayName("a wait whose reason nobody can tell is unmeasured while it is open")
        void openWaitWithoutReason() {
            var inputs = inputs(running(UNKNOWN), List.of(entered(1, EXECUTE, UNKNOWN, 10)), List.of(), 80);

            assertAll("the open wait without a reason",
                    () -> assertEquals(Set.of(UNKNOWN),
                            PlanTime.of(inputs).split().unmeasuredPart().orElseThrow().nodeIds(),
                            "its state is named as unmeasured"),
                    () -> assertEquals(List.of(), PlanTime.nowOf(inputs).orElseThrow().waits(),
                            "no reason is made up for it"),
                    () -> assertTrue(PlanTime.nowOf(inputs).orElseThrow().unmeasured(),
                            "the plan waits for something unrecorded"));
        }

        @Test
        @DisplayName("every awaited reviewer has a wait of its own, and the time is the same as with one")
        void everyReviewerHasItsWait() {
            var names = List.of(Generators.letterStrings(4, 12).next(), Generators.letterStrings(13, 20).next());
            var unnamed = inputs(running(REVIEW_STATE), List.of(entered(1, FINALIZE, REVIEW_STATE, 10)), List.of(),
                    100);
            var one = unnamed.toBuilder().awaitedReviewers(names.subList(0, 1)).build();
            var two = unnamed.toBuilder().awaitedReviewers(names).build();

            var waits = PlanTime.nowOf(two).orElseThrow().waits();

            assertAll("the awaited reviewers",
                    () -> assertEquals(names, waits.stream().map(wait -> wait.subject().label()).toList(),
                            "each wait names its reviewer"),
                    () -> assertTrue(waits.stream().allMatch(wait -> wait.subject().kind() == Kind.REVIEWER
                            && "review_bot_window".equals(wait.reason()) && wait.group() == TimeGroup.EXTERNAL
                            && wait.since().equals(at(10))), "the waits share reason, group and beginning"),
                    () -> assertEquals(Subject.of(Kind.STATE), only(unnamed).subject(),
                            "without a name it stays one wait"),
                    () -> assertEquals(PlanTime.of(one).split(), PlanTime.of(two).split(), "the split is the same"),
                    () -> assertEquals(PlanTime.of(one).reasons(), PlanTime.of(two).reasons(),
                            "the reason counts one wait"));
        }

        @Test
        @DisplayName("reviewers the plan does not wait for now add no wait")
        void reviewersOfAnotherStateAddNone() {
            var inputs = inputs(running(CI_STATE), List.of(entered(1, FINALIZE, CI_STATE, 10)), List.of(), 100)
                    .toBuilder().awaitedReviewers(List.of(Generators.letterStrings(4, 12).next(),
                            Generators.letterStrings(13, 20).next())).build();

            var wait = only(inputs);

            assertAll("the wait for the checks",
                    () -> assertEquals("ci", wait.reason(), "the one wait is that of the state"),
                    () -> assertEquals(Subject.of(Kind.STATE), wait.subject(), "no reviewer is its subject"));
        }

        @Test
        @DisplayName("a wait for the merge lease names the lease")
        void leaseIsTheSubject() {
            var inputs = inputs(running(LEASE_STATE), List.of(entered(1, FINALIZE, LEASE_STATE, 10)), List.of(), 80);

            assertEquals(Subject.of(Kind.LEASE), only(inputs).subject(), "the lease is the subject of the wait");
        }

        @Test
        @DisplayName("the kinds of a subject are the closed list of the contract")
        void kindsAreTheContracts() {
            assertEquals(List.of("task", "job", "decision", "hold", "pr", "reviewer", "plan", "lease", "provider",
                            "state", "machine"), Arrays.stream(Kind.values()).map(Kind::wireName).toList(),
                    "no kind stands outside the list");
        }

        @ParameterizedTest
        @ValueSource(strings = {"b-0000000000000001", "17", "", "plans/a", "ftp://example.org/1"})
        @DisplayName("an address that is neither a path of the local API nor a link is refused")
        void addressIsAPathOrALink(String address) {
            assertThrows(IllegalArgumentException.class, () -> new Subject(Kind.PR, address, null),
                    "an identifier alone is no address");
        }

        @Test
        @DisplayName("a link of a provider is an address (control)")
        void linkIsAnAddress() {
            assertDoesNotThrow(() -> new Subject(Kind.PR, "https://example.org/pull/17", null),
                    "a link at the provider is accepted");
        }

        @Test
        @DisplayName("control: a plan the runtime works on waits for nothing")
        void workingPlanWaitsForNothing() {
            var now = PlanTime.nowOf(inputs(running(STEP), List.of(entered(1, EXECUTE, STEP, 5)), List.of(), 80))
                    .orElseThrow();

            assertAll("the working plan",
                    () -> assertEquals(Optional.empty(), now.firstWait(), "no wait is open for the plan"),
                    () -> assertFalse(now.unmeasured(), "the plan works and waits for nothing"),
                    () -> assertEquals(Optional.of(at(5)), now.entered(), "the state still says since when"));
        }

        @Test
        @DisplayName("an open composite state counts from the start of its job, and the time before is unmeasured")
        void openCompositeCountsFromItsJob() {
            var job = WorkflowStatus.JobEntry.builder().jobId("b-0000000000000001").kind("build").status("running")
                    .startedAt(at(30)).build();
            var status = running(SWEEP).toBuilder().activeJobs(Map.of("compile", job)).build();
            var inputs = inputs(status, List.of(entered(1, EXECUTE, SWEEP, 10)), List.of(), 80);

            var split = PlanTime.of(inputs).split();

            assertAll("the open composite",
                    () -> assertEquals(at(30), only(inputs).since(), "the wait counts from the job's start"),
                    () -> assertFalse(PlanTime.nowOf(inputs).orElseThrow().unmeasured(), "its running job is recorded"),
                    () -> assertEquals(seconds(50), split.time(TimeGroup.BUILD), "the job's time is build"),
                    () -> assertEquals(seconds(20), split.unmeasuredPart().orElseThrow().time(),
                            "the time before the job is not measured"));
        }

        @Test
        @DisplayName("an open composite state in which no job runs waits for nothing that is measured")
        void openCompositeWithoutAJob() {
            var inputs = inputs(running(SWEEP), List.of(entered(1, EXECUTE, SWEEP, 10)), List.of(), 80);

            var time = PlanTime.of(inputs);

            assertAll("the composite between its jobs",
                    () -> assertEquals(Duration.ZERO, time.split().time(TimeGroup.BUILD), "no build time is counted"),
                    () -> assertEquals(seconds(70), time.split().unmeasuredPart().orElseThrow().time(),
                            "the whole stay is not measured"),
                    () -> assertTrue(time.current().orElseThrow().unmeasured(), "it waits for something unrecorded"),
                    () -> assertEquals(List.of(), time.current().orElseThrow().waits(), "no wait is made up for it"));
        }

        @Test
        @DisplayName("a composite between its jobs is not marked while the plan is paused or held")
        void heldCompositeIsNotMarked() {
            var pause = PlanPauseRecord.builder().point(PlanPauseRecord.NOW).requestedAt(at(20)).reachedAt(at(20))
                    .channel(PlanPauseRecord.CLI).build();
            var history = List.of(entered(1, EXECUTE, SWEEP, 10));
            var paused = inputs(running(SWEEP).toBuilder().pause(pause).build(), history, List.of(), 80);
            var held = inputs(running(SWEEP).toBuilder().pendingCondition(condition("integrity_breach", 50)).build(),
                    history, List.of(), 80);

            var condition = inputs(running(SWEEP).toBuilder().pendingCondition(condition("precondition_unmet", 50))
                    .build(), history, List.of(), 80);
            var stall = HoldInterval.builder().id("hold-1").kind("hold").openedAt(at(40)).reason("stalled").build();
            var stalled = inputs(running(SWEEP).toBuilder().updatedAt(at(40)).build(), history, List.of(), 80)
                    .toBuilder().holds(List.of(stall)).build();

            assertAll("the wait above the state",
                    () -> assertFalse(PlanTime.nowOf(condition).orElseThrow().unmeasured(),
                            "the operator is waited for"),
                    () -> assertEquals("condition_hold", only(condition).reason(),
                            "the condition is the one open wait"),
                    () -> assertFalse(PlanTime.nowOf(stalled).orElseThrow().unmeasured(), "the stall is what holds it"),
                    () -> assertEquals("stalled", only(stalled).reason(), "the stall is the one open wait"),
                    () -> assertFalse(PlanTime.nowOf(paused).orElseThrow().unmeasured(),
                            "the pause is what it waits for"),
                    () -> assertEquals("paused", only(paused).reason(), "the pause is the one open wait"),
                    () -> assertFalse(PlanTime.nowOf(held).orElseThrow().unmeasured(), "the hold is what it waits for"),
                    () -> assertEquals("integrity_hold", only(held).reason(), "the hold is the one open wait"));
        }

        @Test
        @DisplayName("a breach raised after the end of the plan gives no wait")
        void breachAfterTheEndIsNoWait() {
            var status = ended(100).toBuilder().pendingCondition(condition("integrity_breach", 120)).build();

            var time = PlanTime.of(inputs(status, List.of(entered(1, EXECUTE, STEP, 0)), List.of(), 200));

            assertAll("the breach behind the span",
                    () -> assertEquals(0, countOf(time, WaitReason.INTEGRITY_HOLD), "no integrity hold is counted"),
                    () -> assertEquals(Duration.ZERO, time.split().time(TimeGroup.OPERATOR),
                            "no time is the operator's"),
                    () -> assertEquals(seconds(100), sum(time.split()), "the groups add up to the span"));
        }

        @Test
        @DisplayName("a breach raised at the instant of the reading holds a running plan (control)")
        void breachRaisedNowHoldsARunningPlan() {
            var status = running(STEP).toBuilder().pendingCondition(condition("integrity_breach", 200)).build();

            var now = PlanTime.nowOf(inputs(status, List.of(entered(1, EXECUTE, STEP, 0)), List.of(), 200))
                    .orElseThrow();

            assertEquals(List.of(WaitReason.INTEGRITY_HOLD.wireName()),
                    now.waits().stream().map(OpenWait::reason).toList(), "the hold of this instant is an open wait");
        }

        private WorkflowStatus.PendingCondition condition(String kind, long raised) {
            var integrities = "integrity_breach".equals(kind)
                    ? List.of(new WorkflowStatus.Integrity("store_tampered", "mcp/metrics.json", DIGEST, null))
                    : List.<WorkflowStatus.Integrity>of();
            return new WorkflowStatus.PendingCondition(kind, 0, integrities, "{}", at(raised));
        }
    }

    @Test
    @DisplayName("a time span that ends before it begins is refused")
    void reversedSpanIsRefused() {
        var from = at(1);
        assertThrows(IllegalArgumentException.class, () -> new PlanTime.TimeSpan(from, T0),
                "a reversed span must be refused");
    }
}
