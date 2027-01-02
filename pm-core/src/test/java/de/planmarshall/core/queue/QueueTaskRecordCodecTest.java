/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.queue;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.queue.QueueTaskRecord.AttemptEnd;
import de.planmarshall.core.queue.QueueTaskRecord.Signal;
import de.planmarshall.core.queue.QueueTaskRecord.SignalAction;
import de.planmarshall.core.queue.QueueTaskRecord.SignalName;

/**
 * The queue task record round-trips (Store Schemas § Queue Task Record): a record with a continuation, a
 * {@code suspended} attempt end and {@code signals[]} entries survives a write and a read, and an
 * {@code agent_started} signal with any action but {@code restart} is refused.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// the assertion table names one throwing builder call per case, by design
@DisplayName("Queue task record codec")
class QueueTaskRecordCodecTest {

    private static String taskId() {
        return "qt-" + "%016x".formatted(Generators.longs().next());
    }

    private static QueueTaskRecord roundTrip(QueueTaskRecord task) {
        return QueueTaskRecordCodec.read(Path.of("queue", task.queueTaskId() + ".json"),
                QueueTaskRecordCodec.write(task));
    }

    @Nested
    @DisplayName("round-trips")
    class RoundTrips {

        @Test
        @DisplayName("a queued task")
        void queued() {
            var task = QueueFixtures.queued(taskId()).build();

            assertEquals(task, roundTrip(task), "a queued task round-trips through the codec");
        }

        @Test
        @DisplayName("a record with a continuation, a suspended attempt end and signals[]")
        void suspendedWithContinuationAndSignals() {
            var task = QueueFixtures.suspended(taskId()).toBuilder()
                    .signals(List.of(new Signal(SignalName.REPEATING, 1, SignalAction.NUDGE, 4, 3,
                            QueueFixtures.AT.plusSeconds(7))))
                    .build();

            var read = roundTrip(task);

            assertAll(
                    () -> assertEquals(task, read, "the task survives the write and read"),
                    () -> assertEquals(AttemptEnd.SUSPENDED, read.currentAttempt().orElseThrow().end(),
                            "the attempt end is suspended"),
                    () -> assertEquals("Q-001", read.continuation().questionId(),
                            "the continuation keeps its question id"),
                    () -> assertEquals(1, read.signals().size(), "the record keeps its one signal"));
        }

        @Test
        @DisplayName("an agent_started signal with the action restart")
        void agentStarted() {
            var task = QueueFixtures.queued(taskId())
                    .status(QueueTaskRecord.Status.QUEUED)
                    .attempts(List.of(QueueFixtures.endedAttempt(1, QueueFixtures.GENERATION,
                            AttemptEnd.OFF_TRACK)))
                    .signals(List.of(QueueFixtures.agentStarted(1, QueueFixtures.AT.plusSeconds(9))))
                    .build();

            var read = roundTrip(task);

            assertAll(
                    () -> assertEquals(task, read, "the record with its signal round-trips"),
                    () -> assertEquals(SignalName.AGENT_STARTED, read.signals().getFirst().signal(),
                            "the signal name is agent_started"),
                    () -> assertEquals(SignalAction.RESTART, read.signals().getFirst().action(),
                            "the signal action is restart"),
                    () -> assertEquals(1, read.signals().getFirst().attempt(),
                            "the signal names its attempt"),
                    () -> assertEquals(QueueFixtures.AT.plusSeconds(9), read.signals().getFirst().at(),
                            "the signal keeps the instant it was made"));
        }

        @Test
        @DisplayName("a closed submitted task")
        void submitted() {
            var task = QueueFixtures.closedSubmitted(taskId());

            assertEquals(task, roundTrip(task), "a closed submitted task round-trips");
        }

        @Test
        @DisplayName("a lost task with its reason")
        void lost() {
            var task = QueueFixtures.lostAttemptsSpent(taskId());

            assertEquals(task, roundTrip(task), "a lost task keeps its reason over a round-trip");
        }

        @Test
        @DisplayName("a consultation task with its consultations")
        void consultation() {
            var askingId = taskId();
            var consultationId = taskId();
            var asking = QueueFixtures.queued(askingId)
                    .consultations(List.of(QueueFixtures.answeredConsultation(consultationId)))
                    .build();
            var consultation = QueueFixtures.consultation(consultationId, askingId);

            assertAll(
                    () -> assertEquals(asking, roundTrip(asking), "the asking task keeps its consultation"),
                    () -> assertEquals(consultation, roundTrip(consultation),
                            "the consultation record round-trips too"));
        }
    }

    @Nested
    @DisplayName("refuses")
    class Refusals {

        @Test
        @DisplayName("an agent_started signal with any action but restart")
        void agentStartedWithAnotherAction() {
            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> new Signal(SignalName.AGENT_STARTED, 1, SignalAction.NUDGE, 1, 1, Instant.EPOCH),
                    "agent_started with action nudge is refused");

            assertEquals("An 'agent_started' signal always takes the action 'restart', not 'nudge'",
                    refusal.getMessage(), "refusal names the required restart action");
        }

        @Test
        @DisplayName("an attempt whose counts disagrees with its end")
        void inconsistentCounts() {
            assertThrows(IllegalArgumentException.class, () -> new QueueTaskRecord.Attempt(1,
                            QueueFixtures.GENERATION, QueueFixtures.GENERATION, QueueFixtures.DIGEST, QueueFixtures.AT,
                            null, QueueFixtures.AT, AttemptEnd.RESTART, true),
                    "counts that disagree with the end are refused");
        }

        @Test
        @DisplayName("a withdrawal, an expired vote and a usage limit spend no re-offer")
        void closingEndsSpendNothing() {
            assertAll(
                    () -> assertFalse(AttemptEnd.WITHDRAWN.counts(), "a withdrawn end spends no re-offer"),
                    () -> assertFalse(AttemptEnd.DEADLINE_EXPIRED.counts(),
                            "a deadline expiry spends no re-offer"),
                    () -> assertEquals(Optional.of(AttemptEnd.USAGE_LIMIT), AttemptEnd.fromWireName("usage_limit"),
                            "the record names the usage limit"),
                    () -> assertFalse(AttemptEnd.USAGE_LIMIT.counts(), "a usage limit spends no re-offer"),
                    () -> assertTrue(AttemptEnd.WORKER_LOST.counts(), "a worker loss spends a re-offer"));
        }

        @Test
        @DisplayName("a non-finite measurement is refused")
        void nonFiniteMeasurement() {
            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Signal(SignalName.REPEATING, 1, SignalAction.SHOW, Double.NaN, 1,
                                    QueueFixtures.AT),
                            "a NaN measurement is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Signal(SignalName.REPEATING, 1, SignalAction.SHOW, 1,
                                    Double.POSITIVE_INFINITY, QueueFixtures.AT),
                            "an infinite measurement is refused"));
        }

        @Test
        @DisplayName("a generation in upper case is refused")
        void upperCaseGeneration() {
            assertThrows(IllegalArgumentException.class,
                    () -> new FencedGenerations.Fence("l-0123456789ABCDEF", QueueFixtures.AT),
                    "an upper case generation is refused");
        }
    }
}
