/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.store.JobId;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The start spacing of one harness (PM-WORK-3, Starts of One Harness): the wait for the previous worker's first call,
 * the compiled cap on that wait, the release by a previous exit and the collision the start-failure guard counts. The
 * controls are the two cases the spacing must not delay: another harness and a harness with no pending start.
 * <p>
 * The harness id, the owners, the role, the project and the failure text are generated in {@code @BeforeEach}; the
 * 30-second spacing bound and the timing tolerances are the contract values the test pins.
 */
@EnableGeneratorController
@DisplayName("Harness start spacing")
class HarnessStartSpacingTest {

    private static final Instant NOW = Instant.parse("2026-10-25T10:00:00Z");

    private String harness;

    private String role;

    private String project;

    private String failure;

    private String owner;

    private String successor;

    @BeforeEach
    void draw() {
        harness = RuntimeGenerators.words().next();
        role = RuntimeGenerators.words().next();
        project = RuntimeGenerators.words().next();
        failure = Generators.letterStrings(3, 40).next();
        owner = RuntimeGenerators.jobIds(JobId.Kind.LLM).next();
        successor = RuntimeGenerators.jobIds(JobId.Kind.LLM).next();
    }

    @Test
    @DisplayName("a second start waits until the previous worker made its first call")
    void aSecondStartWaitsForTheFirstCall() throws Exception {
        var spacing = new HarnessStartSpacing(Duration.ofSeconds(5));
        spacing.awaitTurn(harness, owner);
        var released = new CountDownLatch(1);
        var waiting = new Thread(() -> {
            try {
                spacing.awaitTurn(harness, successor);
            } catch (InterruptedException _) {
                Thread.currentThread().interrupt();
            } finally {
                released.countDown();
            }
        });

        waiting.start();
        var releasedEarly = released.await(200, TimeUnit.MILLISECONDS);
        spacing.firstCall(harness, owner);
        var releasedAfterTheFirstCall = released.await(2, TimeUnit.SECONDS);
        waiting.join(Duration.ofSeconds(2).toMillis());

        assertAll(
                () -> assertFalse(releasedEarly, "the second start waits for the first call"),
                () -> assertTrue(releasedAfterTheFirstCall, "the first call releases the second start"));
    }

    @Test
    @DisplayName("the wait is capped at the compiled bound")
    void theWaitIsCapped() throws Exception {
        var spacing = new HarnessStartSpacing(Duration.ofMillis(150));
        spacing.awaitTurn(harness, owner);

        var started = System.nanoTime();
        spacing.awaitTurn(harness, successor);
        var waited = Duration.ofNanos(System.nanoTime() - started);

        assertAll(
                () -> assertEquals(HarnessStartSpacing.SPACING_BOUND, Duration.ofSeconds(30),
                        "the compiled bound is the specification's 30 s"),
                () -> assertTrue(waited.compareTo(Duration.ofMillis(100)) >= 0,
                        "the wait runs to its bound of 150 ms"),
                () -> assertTrue(waited.compareTo(Duration.ofSeconds(5)) < 0,
                        "the wait is capped well below five seconds"));
    }

    @Test
    @DisplayName("a start after the previous exit proceeds at once")
    void aStartAfterTheExitProceedsAtOnce() throws Exception {
        var spacing = new HarnessStartSpacing(Duration.ofSeconds(5));
        spacing.awaitTurn(harness, owner);
        spacing.ended(harness, owner);

        var started = System.nanoTime();
        spacing.awaitTurn(harness, successor);
        var waited = Duration.ofNanos(System.nanoTime() - started);

        assertTrue(waited.compareTo(Duration.ofMillis(500)) < 0, "the exit releases the next start at once");
    }

    @Test
    @DisplayName("the starts of two harnesses are not spaced")
    void twoHarnessesAreNotSpaced() throws Exception {
        var spacing = new HarnessStartSpacing(Duration.ofSeconds(5));
        var other = harness + "-other";
        spacing.awaitTurn(harness, owner);

        var started = System.nanoTime();
        spacing.awaitTurn(other, successor);
        var waited = Duration.ofNanos(System.nanoTime() - started);

        assertTrue(waited.compareTo(Duration.ofMillis(500)) < 0, "another harness starts at once");
    }

    @Test
    @DisplayName("a start with no pending worker proceeds at once")
    void aStartWithNoPendingWorkerProceedsAtOnce() throws Exception {
        var spacing = new HarnessStartSpacing(Duration.ofSeconds(5));

        var started = System.nanoTime();
        spacing.awaitTurn(harness, owner);
        var waited = Duration.ofNanos(System.nanoTime() - started);

        assertTrue(waited.compareTo(Duration.ofMillis(500)) < 0, "the first start of a harness proceeds at once");
    }

    @Test
    @DisplayName("a collision that exits before its first call counts for the guard")
    void aCollisionCountsForTheGuard() throws Exception {
        var spacing = new HarnessStartSpacing(Duration.ofMillis(50));
        var events = new CopyOnWriteArrayList<AuditEvent>();
        var guard = new StartFailureGuard(project, List::of, silentProtocol(), events::add,
                InstantSource.fixed(NOW));

        spacing.awaitTurn(harness, owner);
        spacing.awaitTurn(harness, successor);
        guard.startFailed(role, harness, failure);

        assertAll(
                () -> assertEquals(1, events.size(), "the collision is one counted start failure"),
                () -> assertEquals(AuditEvent.WORKER_START_FAILED, events.getFirst().event(),
                        "the counted failure is the start failure"),
                () -> assertFalse(guard.holds(role, harness), "one collision does not hold the guard"));
    }

    /** @return an EasyMock protocol that closes nothing and fences nothing */
    private static WorkerProtocol silentProtocol() {
        WorkerProtocol mock = createNiceMock(WorkerProtocol.class);
        replay(mock);
        return mock;
    }
}
