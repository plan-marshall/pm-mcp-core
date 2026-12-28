/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.upstream;

import static org.easymock.EasyMock.anyLong;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.catalogue.ServerTemplate.State;
import de.planmarshall.runtime.job.ProcessGroupSignals;
import de.planmarshall.runtime.job.ProcessGroupSignals.Signal;
import de.planmarshall.runtime.job.TerminationProtocol;
import de.planmarshall.runtime.log.RuntimeLogMessages;
import de.planmarshall.runtime.start.IncompleteTerminationException;
import de.planmarshall.runtime.worker.WorkerEndProbe;
import de.planmarshall.runtime.workspace.WorktreeRemovals;

/**
 * The owners of the upstream pool end their instances through the seams of their own packages (PM-SVC-3; Job Runtime
 * § Local Upstream MCP Servers): the end path of a worker generation tells the registry through its end listener, a
 * worktree removal through the removal seam, and a worker generation that ended before a start began is remembered,
 * within a bound, so the late start is refused instead of running unowned.
 * <p>
 * Contract literals that stay: the fixture MCP script with its {@code /bin/sh} shell and argument, and the directory
 * name {@code worker} of the worker fixture's runtime base. The template ids,
 * versions, generation ids, worktree names and the bound of the memory are generated.
 */
@EnableGeneratorController
@EnableTestLogger
@Timeout(value = 60, unit = TimeUnit.SECONDS)
@EnabledOnOs({OS.LINUX, OS.MAC})
@DisplayName("Upstream server ownership")
class UpstreamOwnershipTest {

    @TempDir
    Path temp;

    private UpstreamFixture.Pool pool;

    @BeforeEach
    void setUp() throws IOException {
        pool = new UpstreamFixture.Pool(temp);
        ProcessGroupSignals signals = createMock(ProcessGroupSignals.class);
        expect(signals.signalGroup(anyLong(), anyObject(Signal.class)))
                .andReturn(new ProcessGroupSignals.Delivered()).anyTimes();
        replay(signals);
        pool.termination = new TerminationProtocol(signals, pool.clock, pool.clock::advance);
    }

    @AfterEach
    void tearDown() {
        if (pool != null) {
            pool.close();
        }
    }

    private static UpstreamFixture.TemplateSpec fixtureSpec(State state) {
        return UpstreamFixture.template(UpstreamFixture.templateId(), UpstreamFixture.version(),
                UpstreamFixture.fixtureArgv(UpstreamFixture.fixtureServer(), "--stdio"), List.of(), List.of(), state);
    }

    @Test
    @DisplayName("a per_worker instance ends when its generation exits through the worker end path")
    void perWorkerInstanceEndsWhenItsGenerationExits() throws Exception {
        var probe = new WorkerEndProbe(temp.resolve("worker"), pool.registry::workerEnded);
        var generation = probe.start();
        var spec = fixtureSpec(State.PER_WORKER);
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var instance = pool.start(catalogue, spec, UpstreamServerOwner.worker(generation));
        var before = instance.state();

        probe.exit(generation);

        assertAll("The generation's exit",
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, before, "the instance runs with its worker"),
                () -> assertEquals(UpstreamServerInstance.State.ENDED, instance.state(),
                        "the instance ends when the generation exits"));
    }

    @Test
    @DisplayName("a restarted worker's previous-generation instance ends and the new generation starts fresh")
    void restartedWorkerEndsThePreviousInstanceAndStartsFresh() throws Exception {
        var probe = new WorkerEndProbe(temp.resolve("worker"), pool.registry::workerEnded);
        var previous = probe.start();
        var restarted = probe.start();
        var spec = fixtureSpec(State.PER_WORKER);
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var first = pool.start(catalogue, spec, UpstreamServerOwner.worker(previous));

        probe.exit(previous);
        var second = pool.start(catalogue, spec, UpstreamServerOwner.worker(restarted));

        assertAll("The restart of a worker",
                () -> assertNotEquals(previous, restarted, "a restart is a new generation id"),
                () -> assertEquals(UpstreamServerInstance.State.ENDED, first.state(),
                        "the previous generation's instance ends"),
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, second.state(),
                        "the new generation runs its own instance"),
                () -> assertNotEquals(first.id(), second.id(), "the new generation starts a fresh instance"));
    }

    @Test
    @DisplayName("a shared instance ends when its worktree's removal is observed, an unrelated one leaves it alive")
    void sharedInstanceEndsWhenItsRemovalIsObserved() throws Exception {
        var worktree = Files.createDirectories(pool.projectRoot.resolve(Generators.letterStrings(4, 12).next()));
        var unrelated = pool.projectRoot.resolve(worktree.getFileName() + "-other");
        var removals = new WorktreeRemovals(List.of(pool.registry::worktreeRemoved));
        var spec = fixtureSpec(State.SHARED);
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var instance = pool.start(catalogue, spec, UpstreamServerOwner.worktree(worktree));

        removals.removed(unrelated);
        var afterUnrelated = instance.state();
        removals.removed(worktree);

        assertAll("The observed removals",
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, afterUnrelated,
                        "an unrelated worktree leaves the instance alive"),
                () -> assertEquals(UpstreamServerInstance.State.ENDED, instance.state(),
                        "the instance ends with its own worktree"));
    }

    @Test
    @DisplayName("a start after its worker ended is refused before any spawn, a live owner's start is unchanged")
    void aStartAfterTheWorkerEndedIsRefused() throws Exception {
        var ended = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var live = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var spec = fixtureSpec(State.PER_WORKER);
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        pool.registry.workerEnded(ended.id());

        var refusal = assertThrows(IllegalStateException.class, () -> pool.start(catalogue, spec, ended),
                "a start after the owner's end is refused");
        var launchesAfterRefusal = UpstreamFixture.launches(pool.argsLog).size();
        var instance = pool.start(catalogue, spec, live);

        assertAll("The late start",
                () -> assertTrue(refusal.getMessage().contains("ended before the start began"),
                        "the refusal names the earlier end"),
                () -> assertEquals(0, launchesAfterRefusal, "the refused start spawns no process"),
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, instance.state(),
                        "a live owner's start is unchanged"));
    }

    @Test
    @DisplayName("a worktree removed and created again at the same path starts its server")
    void aWorktreeCreatedAgainAtTheSamePathStartsItsServer() throws Exception {
        var worktree = Files.createDirectories(pool.projectRoot.resolve(Generators.letterStrings(4, 12).next()));
        var owner = UpstreamServerOwner.worktree(worktree);
        var spec = fixtureSpec(State.SHARED);
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var first = pool.start(catalogue, spec, owner);
        pool.registry.worktreeRemoved(worktree);
        Files.delete(worktree);
        Files.createDirectories(worktree);

        var second = pool.start(catalogue, spec, owner);

        assertAll("The worktree created again",
                () -> assertEquals(UpstreamServerInstance.State.ENDED, first.state(),
                        "the removal ended the first instance"),
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, second.state(),
                        "the same path starts its server again"),
                () -> assertNotEquals(first.id(), second.id(), "the new worktree gets a new instance"));
    }

    @Test
    @DisplayName("the memory of ended workers keeps its bound and forgets the oldest generation first")
    void theMemoryOfEndedWorkersIsBounded() {
        var bound = Generators.integers(2, 8).next();
        var registry = new UpstreamServerRegistry(pool.clock, bound);
        var oldest = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        registry.workerEnded(oldest.id());
        registry.workerEnded(oldest.id());
        var afterRepeat = registry.rememberedWorkerEnds();
        UpstreamServerOwner newest = oldest;
        for (var count = 0; count < bound; count++) {
            newest = UpstreamServerOwner.worker(UpstreamFixture.workerId());
            registry.workerEnded(newest.id());
        }
        var last = newest;

        assertAll("The bounded memory",
                () -> assertEquals(1, afterRepeat, "a repeated end is remembered once"),
                () -> assertEquals(bound, registry.rememberedWorkerEnds(), "the memory never exceeds its bound"),
                () -> assertThrows(IllegalStateException.class, () -> registry.beginStart(last),
                        "the newest ended worker is still refused"),
                () -> assertDoesNotThrow(() -> registry.endStart(registry.beginStart(oldest)),
                        "the oldest ended worker is forgotten"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new UpstreamServerRegistry(pool.clock, 0), "a memory without room is refused"));
    }

    @Test
    @DisplayName("a server whose signal is refused at its worker's end is named and takes no later start")
    void aRefusedSignalAtTheWorkersEndIsNamed() throws Exception {
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var spec = fixtureSpec(State.PER_WORKER);
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        ProcessGroupSignals refusing = createMock(ProcessGroupSignals.class);
        // Contract: 1 is the errno EPERM of a refused signal
        expect(refusing.signalGroup(anyLong(), anyObject(Signal.class)))
                .andReturn(new ProcessGroupSignals.Refused(1)).anyTimes();
        replay(refusing);
        pool.termination = new TerminationProtocol(refusing, pool.clock, pool.clock::advance);
        var instance = pool.start(catalogue, spec, owner);
        UpstreamFixture.request(instance, "fixture/ping");

        pool.registry.workerEnded(owner.id());

        assertAll("The refused end of a worker's server",
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, instance.state(),
                        "the refused signal leaves the server running"),
                () -> assertThrows(IllegalStateException.class, () -> pool.registry.beginStart(owner),
                        "the ended worker still takes no start"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                RuntimeLogMessages.WARN.UPSTREAM_SERVER_OUTLIVES_OWNER.resolveIdentifierString());
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, owner.id());
        assertThrows(IncompleteTerminationException.class, pool.registry::terminateRemaining,
                "a group that refuses the signal is not named ended");
        UpstreamFixture.awaitProcessExit(instance);
    }

    @Test
    @DisplayName("a removed worktree is not remembered as an ended worker")
    void aRemovedWorktreeIsNotRemembered() {
        var registry = new UpstreamServerRegistry(pool.clock);

        registry.worktreeRemoved(pool.projectRoot.resolve(Generators.letterStrings(4, 12).next()));

        assertEquals(0, registry.rememberedWorkerEnds(), "a worktree path is never remembered");
    }
}
