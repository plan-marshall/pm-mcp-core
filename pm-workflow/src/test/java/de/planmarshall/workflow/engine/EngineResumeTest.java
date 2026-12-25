/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.engine;

import static de.planmarshall.workflow.engine.EngineFixtures.OTHER_FATES;
import static de.planmarshall.workflow.engine.EngineFixtures.PLAN_ID;
import static de.planmarshall.workflow.engine.EngineFixtures.T0;
import static de.planmarshall.workflow.engine.EngineFixtures.callingPlan;
import static de.planmarshall.workflow.engine.EngineFixtures.parse;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.spi.AwaitedEvent;
import de.planmarshall.core.spi.QuestionRecordReader.QuestionRead;
import de.planmarshall.core.store.GapAppender;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * Kill and resume (PM-ARCH-4: zero state loss; PM-ARCH-6; PM-WF-16: a resting state inside a sub-workflow survives a
 * restart with its call stack): a run is stopped after every persisted step, the in-memory engine and its ports are
 * discarded, and a new engine reads the status through {@link WorkflowStatusStore}; it finds the same state and call
 * stack, only waits on a bound job instead of starting it again, and takes the same next step as a run that was never
 * stopped.
 */
@EnableGeneratorController
@DisplayName("Engine resume")
class EngineResumeTest {

    private static final String PROJECT = "pm-mcp-core";

    private static final String SUB_JOB = """
            ---
            name: sub.worker
            description: A unit written for the tests of pm-workflow.
            type: subworkflow
            icon: workflow.default
            entry: main
            exit: done
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            ---
            workflow sub.worker version 1 format 1
            scope subworkflow
            entry main -> work.run

            state work.run
                job test.fate
                    succeeded -> work.done
                    killed -> work.stepped-out
            %s
            state work.done terminal done success

            state work.stepped-out terminal stepped_out stepped_out
            """.formatted(OTHER_FATES.replace("handed_back", "work.stepped-out"));

    private static final String RESUME_STATES = """
            state execute.invoke
                call sub.worker
                    done -> execute.review
                    stepped_out -> plan.return

            state execute.review
                job llm change role reviewer
                    approved -> execute.ask
                    lost -> handed_back

            state execute.ask
                question clarification
                    answered -> execute.backoff

            state execute.backoff
                composite_job test.backoff
                    succeeded -> completed
                    failed -> handed_back
                    cancelled -> handed_back
            """;

    /** The events that move the scope from one resting state to the next, in order. */
    // static: the same event feeds the uninterrupted and the resumed run, so equality is draw-independent
    private static final List<EngineEvent> EVENTS = List.of(
            new EngineEvent.JobSettled("b-0000000000000001", "succeeded"),
            new EngineEvent.TasksSettled(Map.of("change", "submitted"), Map.of(), "approved"),
            new EngineEvent.QuestionResolved("Q-001", "answered"),
            new EngineEvent.TimeElapsed(T0.plusSeconds(Generators.integers(1, 120).next())));

    @TempDir
    Path base;

    private JournalScope scope;

    /** A lock transaction that holds every key: the test is the only writer of its scope. */
    private static final class HoldingEverything implements LockTransaction {

        @Override
        public void acquire(LockKey key) {
            // every key is held already
        }

        @Override
        public boolean holds(LockKey key) {
            return true;
        }

        @Override
        public void close() {
            // nothing to release
        }
    }

    @BeforeEach
    void createScope() throws IOException {
        scope = JournalScope.plan(base, PROJECT, PLAN_ID);
        Files.createDirectories(scope.journalFile().getParent());
    }

    /** @return a fresh engine with fresh ports, as a restarted runtime builds it */
    private static Restarted restart() {
        var fixtures = new EngineFixtures();
        fixtures.answerQuestion(new QuestionRead.Resolved("answered"));
        return new Restarted(fixtures, fixtures.engine(callingPlan("execute.invoke", RESUME_STATES),
                parse("sub.pmwf", SUB_JOB)));
    }

    private record Restarted(EngineFixtures fixtures, WorkflowEngine engine) {
    }

    /** Runs one advance in a transaction of the scope and commits it, as one locked call of the runtime does. */
    private EngineStep committed(Function<ScopeTransaction, EngineStep> advance) {
        try (var lock = new HoldingEverything()) {
            var transaction = ScopeTransaction.open(lock, scope, event -> {
                // no audit record is owed by a status write
            }, Clock.fixed(T0, ZoneOffset.UTC));
            var step = advance.apply(transaction);
            transaction.commit();
            return step;
        }
    }

    private WorkflowStatus read() {
        return new WorkflowStatusStore(scope).read().orElseThrow();
    }

    /** @return the status after the start and after each event, from one run that is never stopped */
    private static List<WorkflowStatus> uninterrupted() {
        var run = restart();
        var statuses = new ArrayList<WorkflowStatus>();
        var status = run.engine().start(JournalScopeType.PLAN, PLAN_ID).status();
        statuses.add(status);
        for (var event : EVENTS) {
            status = run.engine().advance(status, event).status();
            statuses.add(status);
        }
        return statuses;
    }

    @Test
    @DisplayName("Should continue at the same state and call stack with the same next step after every stop")
    void shouldResumeAfterEveryPersistedStep() {
        var expected = uninterrupted();
        var first = restart().engine().start(JournalScopeType.PLAN, PLAN_ID).status();
        committed(transaction -> persist(transaction, first));

        for (var index = 0; index < EVENTS.size(); index++) {
            var stored = read();
            assertEquals(expected.get(index), stored, "the store holds the uninterrupted step");
            var restarted = restart();
            var event = EVENTS.get(index);

            var step = committed(transaction -> restarted.engine().advance(stored, event,
                    new WorkflowStatusStore(scope), transaction));

            assertEquals(expected.get(index + 1), step.status(), "the step after the stop is the uninterrupted one");
            assertTrue(restarted.fixtures().jobRequests.getValues().isEmpty(),
                    "no job is started again after the stop");
        }
        assertEquals(expected.getLast(), read(), "the store ends where the run ended");
    }

    @Test
    @DisplayName("Should keep the call stack of a resting state inside a sub-workflow across a stop")
    void shouldKeepCallStackAcrossStop() {
        var first = restart().engine().start(JournalScopeType.PLAN, PLAN_ID).status();
        committed(transaction -> persist(transaction, first));

        var stored = read();

        assertAll(
                () -> assertEquals("work.run", stored.state(), "the store holds the resting state"),
                () -> assertEquals(first.callStack(), stored.callStack(), "the call stack survives the stop"),
                () -> assertEquals("sub.worker", stored.callStack().getFirst().subworkflowId(),
                        "the frame names the sub-workflow"),
                () -> assertEquals("main", stored.callStack().getFirst().entry(), "the frame keeps its entry"),
                () -> assertEquals("execute.invoke", stored.callStack().getFirst().callerStateId(),
                        "the frame names its caller state"),
                () -> assertEquals("b-0000000000000001", stored.activeJobBinding().orElseThrow().jobId(),
                        "the bound job is still recorded"));
    }

    @Test
    @DisplayName("Should keep the entry of a stored frame across a restart and return into the caller as before")
    void shouldKeepEntryAndReturnAfterRestart() {
        var first = restart().engine().start(JournalScopeType.PLAN, PLAN_ID).status();
        committed(transaction -> persist(transaction, first));
        var stored = read();
        var restarted = restart();

        var waited = restarted.engine().advance(stored);
        var returned = committed(transaction -> restarted.engine().advance(stored, EVENTS.getFirst(),
                new WorkflowStatusStore(scope), transaction));

        assertAll(
                () -> assertEquals("main", stored.callStack().getFirst().entry(), "the stored frame keeps its entry"),
                () -> assertEquals(stored.callStack(), waited.status().callStack(), "the rest keeps the call stack"),
                () -> assertEquals("execute.review", returned.status().state(), "the return lands in the caller"),
                () -> assertTrue(returned.status().callStack().isEmpty(), "the returned frame is popped"),
                () -> assertEquals(returned.status(), read(), "the stored status matches the returned one"));
    }

    @Test
    @DisplayName("Should only wait on a bound job after a restart and write nothing for it")
    void shouldOnlyWaitOnBoundJob() {
        var first = restart().engine().start(JournalScopeType.PLAN, PLAN_ID).status();
        committed(transaction -> persist(transaction, first));
        var stored = read();
        var restarted = restart();

        try (var lock = new HoldingEverything()) {
            var transaction = ScopeTransaction.open(lock, scope, event -> {
                // no audit record is owed
            }, Clock.fixed(T0, ZoneOffset.UTC));

            var waited = restarted.engine().advance(stored, new WorkflowStatusStore(scope), transaction);

            assertAll(
                    () -> assertEquals(stored,
                            assertInstanceOf(EngineStep.Resting.class, waited, "the restart still rests").status(),
                            "the stored status is unchanged"),
                    () -> assertTrue(restarted.fixtures().jobRequests.getValues().isEmpty(),
                            "the unchanged advance starts no job"),
                    () -> assertThrows(IllegalStateException.class, transaction::commit,
                            "a status the advance did not change is not written"));
        }
    }

    @Test
    @DisplayName("Should commit a gap written before the engine's status together with the transition")
    void shouldKeepTheGapBesideTheTransition() {
        committed(transaction -> persist(transaction, restart().engine().start(JournalScopeType.PLAN, PLAN_ID)
                .status()));
        var stored = read();
        var gap = CoreGenerators.gapRecords().next();

        var returned = committed(transaction -> {
            GapAppender.append(transaction, gap);
            return restart().engine().advance(stored, EVENTS.getFirst(), new WorkflowStatusStore(scope), transaction);
        });

        assertAll(
                () -> assertEquals("execute.review", read().state(), "the transition is stored"),
                () -> assertEquals(List.of(gap), read().gaps(), "the gap is stored beside the transition"),
                () -> assertEquals(read(), returned.status(), "the returned status is the stored one"));
    }

    @Test
    @DisplayName("Should keep the gap of one transaction in the advance of the next")
    void shouldKeepTheGapInTheNextAdvance() {
        var started = committed(transaction -> persist(transaction, restart().engine()
                .start(JournalScopeType.PLAN, PLAN_ID).status()));
        var gap = CoreGenerators.gapRecords().next();
        var first = committed(transaction -> {
            GapAppender.append(transaction, gap);
            return restart().engine().advance(started.status(), EVENTS.getFirst(), new WorkflowStatusStore(scope),
                    transaction);
        });

        committed(transaction -> restart().engine().advance(first.status(), EVENTS.get(1),
                new WorkflowStatusStore(scope), transaction));

        assertAll(
                () -> assertNotEquals("execute.review", read().state(), "the second transition is stored"),
                () -> assertEquals(List.of(gap), read().gaps(), "the next advance keeps the gap"));
    }

    @Test
    @DisplayName("Should keep a plan's pause across a restart and hold it at its point")
    void shouldKeepThePauseAcrossRestart() {
        var started = restart().engine().start(JournalScopeType.PLAN, PLAN_ID).status();
        var paused = started.toBuilder().pause(PlanPauseRecord.builder()
                .point(PlanPauseRecord.NOW)
                .requestedAt(T0)
                .reachedAt(T0)
                .channel(PlanPauseRecord.CLI)
                .build()).build();
        committed(transaction -> persist(transaction, paused));

        var stored = read();
        var restarted = restart();
        var held = restarted.engine().advance(stored);

        assertAll(
                () -> assertEquals(WorkflowStatus.Activity.PAUSED, stored.activity().orElseThrow(),
                        "the stored record keeps the paused activity"),
                () -> assertEquals(paused.pause(), stored.pause(), "the persisted pause record is the act's"),
                () -> assertEquals(stored, assertInstanceOf(EngineStep.Resting.class, held,
                                "a restarted engine still holds the paused plan").status(),
                        "the restart returns the stored status unchanged"),
                () -> assertTrue(restarted.fixtures().jobRequests.getValues().isEmpty(),
                        "the paused plan starts no job after the restart"));
    }

    /** Writes a status in a transaction and returns the step of a resting status, for {@link #committed}. */
    private EngineStep persist(ScopeTransaction transaction, WorkflowStatus status) {
        new WorkflowStatusStore(scope).write(transaction, status);
        return new EngineStep.Resting(status, status.state(), AwaitedEvent.JOB_SETTLED, List.of());
    }
}
