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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.queue.QueueStore;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.spi.ChatCorePort;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The lock order of an offer and a failed start (ADR {@code runtime-worker/042}): an offer holds the queue lock and
 * takes the supervisor's monitor through the chat binding, so a start whose failure fills the guard closes the role's
 * tasks, which needs the queue lock, only after it has left that monitor.
 */
@EnableGeneratorController
@DisplayName("Lock order of an offer and a failed worker start")
class WorkerStartLockOrderTest {

    private static final long BOUND_SECONDS = 10;

    @TempDir
    Path base;

    @Test
    @DisplayName("an offer and a third failed start end, and the role's tasks are closed once")
    void offerAndFailedStartEnd() throws Exception {
        var fixture = new SupervisorTestFixture(base);
        fixture.refuseStart = true;
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var queue = QueueStore.ofProject(base, fixture.project, new FileLockManager(_ -> {
        }));
        WorkerProtocol protocol = createMock(WorkerProtocol.class);
        protocol.closeUnavailable(role.artifact().name(), role.harness());
        expectLastCall().andAnswer(() -> {
            queue.updateAll(records -> records);
            return null;
        }).once();
        replay(protocol);
        // the guard reports each failure to its sink while the start holds the supervisor's monitor
        var counted = new CountDownLatch(StartFailureGuard.HOLD_THRESHOLD);
        var guard = new StartFailureGuard(fixture.project, List::of, protocol, _ -> counted.countDown(), fixture.clock);
        var environment = fixture.environment(guard, SupervisorEnvironment.EligibilityGate.open());
        var supervisor = new WorkerSupervisor(environment);
        var binding = new ChatWorkerBinding(supervisor, new WorkerEnding(environment, () -> false, () -> {
        }), createMock(ChatCorePort.class));
        for (var failure = 1; failure < StartFailureGuard.HOLD_THRESHOLD; failure++) {
            supervisor.start(List.of(fixture.freshRequest(role)));
        }
        var generation = RuntimeGenerators.words().next();
        var offering = new CountDownLatch(1);

        // virtual threads: a blocked pair fails the bound and holds back neither the test nor the JVM
        var offer = CompletableFuture.supplyAsync(() -> {
            var answers = new boolean[]{true};
            queue.updateAll(records -> {
                offering.countDown();
                await(counted);
                answers[0] = binding.isChatGeneration(generation);
                return records;
            });
            return answers[0];
        }, Thread::startVirtualThread);
        await(offering);
        var start = CompletableFuture.supplyAsync(() -> supervisor.start(List.of(fixture.freshRequest(role))),
                Thread::startVirtualThread);

        assertAll(
                () -> assertFalse(assertDoesNotThrow(() -> offer.get(BOUND_SECONDS, TimeUnit.SECONDS),
                        "the offer ends within its bound"), "an unknown generation is no chat's"),
                () -> assertEquals(WorkerStartRefusal.LAUNCH_REFUSED,
                        ((WorkerSupervisor.StartOutcome.Declined) assertDoesNotThrow(
                                () -> start.get(BOUND_SECONDS, TimeUnit.SECONDS),
                                "the failed start ends within its bound").getFirst()).reason(),
                        "the start is answered as a refused launch"),
                () -> verify(protocol));
    }

    private static void await(CountDownLatch latch) {
        assertTrue(assertDoesNotThrow(() -> latch.await(BOUND_SECONDS, TimeUnit.SECONDS),
                "the wait is not interrupted here"), "the other thread arrives in time");
    }
}
