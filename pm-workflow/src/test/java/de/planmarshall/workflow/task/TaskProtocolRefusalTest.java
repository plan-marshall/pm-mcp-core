/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.task;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.function.Consumer;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.queue.QueueStore;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.queue.QueueTaskRecord.AttemptEnd;
import de.planmarshall.core.queue.QueueTaskRecord.Outcome;
import de.planmarshall.core.queue.QueueTaskRecord.SignalAction;
import de.planmarshall.core.queue.QueueTaskRecord.Status;
import de.planmarshall.core.role.RoleSkill;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The checks of a call the specification orders before the lease's own link: a job that ended, the skills a submit
 * requires, the ends that are no report, and the {@code infeasible} outcome.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// the refusal cases call one throwing method per case, by design
@DisplayName("Task protocol refusals")
class TaskProtocolRefusalTest {

    @BeforeEach
    void reseedFixtures() {
        TaskFixtures.reseed();
    }

    // static: only written into a delivered RoleSkill and never compared with another URI
    private static final String FIRST_SKILL = "skill://pm/documents/"
            + CoreGenerators.lowerCaseWords(4, 10).next() + "/first/SKILL.md";
    // static: the fixed "/second/" segment keeps it distinct, and only its own URI is compared
    private static final String SECOND_SKILL = "skill://pm/documents/"
            + CoreGenerators.lowerCaseWords(4, 10).next() + "/second/SKILL.md";

    private record Harness(QueueStore queue, TaskProtocol protocol) {
    }

    private static Harness harness(Path base, Consumer<TaskProtocol.Builder> customise) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued("qt-0000000000000001", TaskFixtures.ROLE).build());
        var builder = TaskProtocol.builder(queue, locks);
        customise.accept(builder);
        return new Harness(queue, builder.build());
    }

    private static Harness harness(Path base) {
        return harness(base, builder -> {
        });
    }

    private static TaskCall acknowledged(Harness harness) {
        var offered = TaskFixtures.task(harness.protocol().wait(TaskFixtures.waitFor(TaskFixtures.GENERATION),
                TaskFixtures.AT));
        harness.protocol().acknowledge(TaskFixtures.call(offered), TaskFixtures.AT.plusSeconds(1));
        return TaskFixtures.call(offered);
    }

    @Test
    @DisplayName("a wait of a generation whose job ended is answered end")
    void waitJobEnded(@TempDir Path base) {
        var harness = harness(base, builder -> builder.jobState(TaskFixtures.GENERATION::equals));

        var answer = harness.protocol().wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT);

        assertEquals(new WaitAnswer.End(WaitAnswer.EndReason.JOB_ENDED), answer, "an ended job is answered end");
    }

    @Test
    @DisplayName("a held task of a paused plan is re-offered to no worker")
    void heldTaskOfPausedPlan(@TempDir Path base) {
        var paused = new HashSet<String>();
        var harness = harness(base, builder -> builder.pause(TaskFixtures.pause(paused)));
        var call = acknowledged(harness);

        paused.add(TaskFixtures.PLAN);
        var answer = harness.protocol().wait(TaskFixtures.waitFor(TaskFixtures.GENERATION),
                TaskFixtures.AT.plusSeconds(2));

        assertAll(
                () -> assertEquals(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.PAUSED), answer,
                        "a held task of a paused plan waits"),
                () -> assertEquals(1, harness.queue().read(call.queueTaskId()).orElseThrow().attempts().size(),
                        "the paused plan keeps its one attempt"));
    }

    @Test
    @DisplayName("an off-track signal with a non-finite measurement is refused")
    void nonFiniteSignal() {
        var measurement = Generators.integers(1, 10).next();
        var threshold = Generators.integers(1, 10).next();
        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new OffTrackSignal(QueueTaskRecord.SignalName.REPEATING, SignalAction.SHOW,
                                Double.NaN, threshold),
                        "a non-finite measurement is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new OffTrackSignal(QueueTaskRecord.SignalName.REPEATING, SignalAction.SHOW, measurement,
                                Double.POSITIVE_INFINITY),
                        "an infinite threshold is refused"));
    }

    @Test
    @DisplayName("a negative re-offer budget is refused")
    void negativeBudget(@TempDir Path base) {
        var harness = harness(base);
        var call = acknowledged(harness);
        var measurement = Generators.integers(1, 10).next();
        var threshold = Generators.integers(1, 10).next();

        assertThrows(IllegalArgumentException.class,
                () -> harness.protocol().offTrack(call,
                        new OffTrackSignal(QueueTaskRecord.SignalName.REPEATING, SignalAction.SHOW, measurement,
                                threshold), -1, TaskFixtures.AT.plusSeconds(2)),
                "a negative re-offer budget is refused");
    }

    @Test
    @DisplayName("a call after the worker's job ended is refused job_ended, before the lease")
    void jobEnded(@TempDir Path base) {
        var harness = harness(base, builder -> builder.jobState(TaskFixtures.GENERATION::equals));
        var offered = TaskFixtures.task(harness.protocol().wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR),
                TaskFixtures.AT));

        var refused = assertInstanceOf(CallResult.Refused.class,
                harness.protocol().acknowledge(TaskFixtures.call(offered, TaskFixtures.GENERATION),
                        TaskFixtures.AT.plusSeconds(1)),
                "a call after the job ended is refused");

        assertEquals(TaskRefusal.JOB_ENDED, refused.refusal(), "the refusal names the ended job");
    }

    @Test
    @DisplayName("a submit while a required skill is not delivered is refused skills_not_loaded")
    void skillsNotLoaded(@TempDir Path base) {
        var harness = harness(base);
        var call = acknowledged(harness);
        var first = new RoleSkill(FIRST_SKILL, "a".repeat(64));
        var second = new RoleSkill(SECOND_SKILL, "b".repeat(64));
        harness.protocol().deliverSkills(TaskFixtures.GENERATION, List.of(first));

        var refused = assertInstanceOf(CallResult.Refused.class,
                harness.protocol().submit(call, List.of(first, second), TaskFixtures.AT.plusSeconds(2)),
                "a submit with an undelivered skill is refused");

        assertAll(
                () -> assertEquals(TaskRefusal.SKILLS_NOT_LOADED, refused.refusal(),
                        "the missing skill is refused"),
                () -> assertEquals(Status.EXECUTING, refused.task().status(),
                        "the refused task is still executing"),
                () -> assertEquals(List.of(second.uri()), refused.missingSkills(), "the missing skill is listed"));
    }

    @Test
    @DisplayName("after the missing skill is delivered the submit closes the task")
    void submitAfterDelivery(@TempDir Path base) {
        var harness = harness(base);
        var call = acknowledged(harness);
        var skill = new RoleSkill(FIRST_SKILL, "a".repeat(64));
        harness.protocol().deliverSkills(TaskFixtures.GENERATION, List.of(skill));

        var accepted = assertInstanceOf(CallResult.Accepted.class,
                harness.protocol().submit(call, List.of(skill), TaskFixtures.AT.plusSeconds(2)),
                "the submit after delivery is accepted");

        assertEquals(Outcome.SUBMITTED, accepted.task().outcome(), "the delivered task closes submitted");
    }

    @Test
    @DisplayName("the infeasible link closes the task with the outcome infeasible")
    void infeasible(@TempDir Path base) {
        var harness = harness(base);
        var call = acknowledged(harness);

        var accepted = assertInstanceOf(CallResult.Accepted.class,
                harness.protocol().infeasible(call, TaskFixtures.AT.plusSeconds(2)),
                "the infeasible link is accepted");

        assertAll(
                () -> assertEquals(Status.CLOSED, accepted.task().status(), "the infeasible link closes the task"),
                () -> assertEquals(Outcome.INFEASIBLE, accepted.task().outcome(), "the task closes infeasible"),
                () -> assertEquals(AttemptEnd.CLOSED,
                        accepted.task().currentAttempt().orElseThrow().end(),
                        "the attempt ends closed"));
    }

    @Test
    @DisplayName("a pause and an off-track end are no report")
    void reportRefusesEndsOfOtherTransitions(@TempDir Path base) {
        var harness = harness(base);
        var call = acknowledged(harness);
        var budget = Generators.integers(1, 10).next();

        var paused = assertInstanceOf(CallResult.Refused.class,
                harness.protocol().report(call, AttemptEnd.PAUSED, budget, TaskFixtures.AT.plusSeconds(2)),
                "a pause end is not a report");
        var offTrack = assertInstanceOf(CallResult.Refused.class,
                harness.protocol().report(call, AttemptEnd.OFF_TRACK, budget, TaskFixtures.AT.plusSeconds(3)),
                "an off-track end is not a report");

        assertAll(
                () -> assertEquals(TaskRefusal.LINK_NOT_AVAILABLE, paused.refusal(),
                        "a pause is not a report end"),
                () -> assertEquals(TaskRefusal.LINK_NOT_AVAILABLE, offTrack.refusal(),
                        "off-track is not a report"),
                () -> assertEquals(Status.EXECUTING, harness.queue().read("qt-0000000000000001").orElseThrow()
                        .status(), "the refused ends leave it executing"));
    }

    @Test
    @DisplayName("a closed task stays closed exactly once through the infeasible link")
    void infeasibleExactlyOnce(@TempDir Path base) {
        var harness = harness(base);
        var call = acknowledged(harness);
        harness.protocol().infeasible(call, TaskFixtures.AT.plusSeconds(2));

        var second = assertInstanceOf(CallResult.Refused.class,
                harness.protocol().infeasible(call, TaskFixtures.AT.plusSeconds(3)),
                "the second infeasible call is refused");

        assertAll(
                () -> assertEquals(TaskRefusal.STALE_ENTITY, second.refusal(),
                        "a closed task is refused as stale"),
                () -> assertEquals(Outcome.INFEASIBLE,
                        harness.queue().read("qt-0000000000000001").orElseThrow().outcome(),
                        "the task keeps the infeasible outcome"),
                () -> assertEquals(1, harness.queue().records().stream()
                        .filter(QueueTaskRecord::isClosed).count(), "exactly one close is recorded"));
    }
}
