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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.store.JobId;
import de.planmarshall.runtime.log.RuntimeLogMessages;

/**
 * The handle of a local upstream server instance (Job Runtime § Local Upstream MCP Servers): the instance id, the
 * template reference, the owner, the two streams and the state, pinned one test per member, and the two reuse edges of
 * a {@code shared} and a {@code per_worker} template.
 * <p>
 * Contract literals that stay: the fixture template arguments, the JSON-RPC method names and response members, the
 * loopback and HTTP lines of the fixture, and the template/owner values of the matched control. The generated data are
 * template ids, versions, digests and worker ids.
 */
@EnableGeneratorController
@EnableTestLogger
@Timeout(value = 60, unit = TimeUnit.SECONDS)
@EnabledOnOs({OS.LINUX, OS.MAC})
@DisplayName("Upstream server instance")
class UpstreamServerInstanceTest {

    @TempDir
    Path temp;

    private UpstreamFixture.Pool pool;

    @BeforeEach
    void setUp() throws IOException {
        pool = new UpstreamFixture.Pool(temp);
    }

    @AfterEach
    void tearDown() {
        if (pool != null) {
            pool.close();
        }
    }

    private UpstreamFixture.TemplateSpec spec(State state, String... arguments) {
        return UpstreamFixture.template(UpstreamFixture.templateId(), UpstreamFixture.version(),
                UpstreamFixture.fixtureArgv(UpstreamFixture.fixtureServer(), arguments), List.of(), List.of(), state);
    }

    @Test
    @DisplayName("the instance id is non-blank, unique and outside the job-id vocabulary")
    void instanceIdMember() throws Exception {
        var spec = spec(State.PER_WORKER, "--stdio");
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var pin = UpstreamFixture.pin(catalogue);
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var launcher = pool.launcher(catalogue);
        var first = launcher.start(spec.reference(), pin, pool.enrolment, owner);
        pool.started.add(first);
        var second = launcher.start(spec.reference(), pin, pool.enrolment,
                UpstreamServerOwner.worker(UpstreamFixture.workerId()));
        pool.started.add(second);

        assertAll("The instance id member",
                () -> assertFalse(first.id().isBlank(), "the instance id is not blank"),
                () -> assertNotEquals(first.id(), second.id(), "two instances carry different ids"),
                () -> assertTrue(JobId.parse(first.id()).isEmpty(), "the instance id is not a job id"));
        pool.registry.endIdle();
        UpstreamFixture.awaitProcessExit(first);
        UpstreamFixture.awaitProcessExit(second);
    }

    @Test
    @DisplayName("the template reference member is the resolved reference")
    void templateRefMember() throws Exception {
        var spec = spec(State.PER_WORKER, "--stdio");
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());

        var instance = pool.start(catalogue, spec, owner);

        assertEquals(spec.reference(), instance.templateRef(), "the handle keeps the template reference");
        pool.registry.workerEnded(owner.id());
        UpstreamFixture.awaitProcessExit(instance);
    }

    @Test
    @DisplayName("the owner member is the requested owner")
    void ownerMember() throws Exception {
        var spec = spec(State.PER_WORKER, "--stdio");
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());

        var instance = pool.start(catalogue, spec, owner);

        assertEquals(owner, instance.owner(), "the handle keeps its owner");
        pool.registry.workerEnded(owner.id());
        UpstreamFixture.awaitProcessExit(instance);
    }

    @Test
    @DisplayName("the two streams carry MCP over the child's stdin and stdout")
    void streamMembers() throws Exception {
        var spec = spec(State.PER_WORKER, "--stdio", "--telemetry=off");
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());

        var instance = pool.start(catalogue, spec, owner);
        var initialize = UpstreamFixture.request(instance, "initialize");
        var ping = UpstreamFixture.request(instance, "fixture/ping");

        assertAll("The stream members",
                () -> assertEquals("2.0", initialize.member("jsonrpc").flatMap(JsonNode::text).orElseThrow(),
                        "the response is JSON-RPC 2.0"),
                () -> assertEquals("upstream-fixture",
                        initialize.member("result").flatMap(result -> result.member("serverInfo"))
                                .flatMap(info -> info.member("name")).flatMap(JsonNode::text).orElseThrow(),
                        "the child answers the initialize request"),
                () -> assertEquals(Boolean.TRUE,
                        ping.member("result").flatMap(result -> result.member("pong"))
                                .flatMap(JsonNode::booleanValue).orElseThrow(),
                        "a second call travels over the streams"));
        pool.registry.workerEnded(owner.id());
        UpstreamFixture.awaitProcessExit(instance);
    }

    @Test
    @DisplayName("the state is running while the child lives and ended after its owner ends")
    void stateMember() throws Exception {
        var spec = spec(State.PER_WORKER, "--stdio");
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());

        var instance = pool.start(catalogue, spec, owner);
        var before = instance.state();
        pool.registry.workerEnded(owner.id());
        UpstreamFixture.awaitProcessExit(instance);

        assertAll("The state member",
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, before, "the instance runs while alive"),
                () -> assertEquals(UpstreamServerInstance.State.ENDED, instance.state(),
                        "the instance is ended after its owner ended"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                RuntimeLogMessages.INFO.UPSTREAM_SERVER_ENDED.resolveIdentifierString());
    }

    @Test
    @DisplayName("a second shared start returns the same instance while the first lives")
    void sharedSecondStartSameInstance() throws Exception {
        var worktree = Files.createDirectories(pool.projectRoot.resolve("worktree"));
        var spec = spec(State.SHARED, "--stdio");
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var pin = UpstreamFixture.pin(catalogue);
        var owner = UpstreamServerOwner.worktree(worktree);
        var launcher = pool.launcher(catalogue);

        var first = launcher.start(spec.reference(), pin, pool.enrolment, owner);
        pool.started.add(first);
        UpstreamFixture.request(first, "fixture/ping");
        var second = launcher.start(spec.reference(), pin, pool.enrolment, owner);

        assertAll("The shared reuse edge",
                () -> assertEquals(first, second, "the same instance serves the second start"),
                () -> assertEquals(1, UpstreamFixture.launches(pool.argsLog).size(), "only one process started"),
                () -> assertEquals(owner, second.owner(), "the reused instance keeps its worktree owner"));
        pool.registry.worktreeRemoved(worktree);
        UpstreamFixture.awaitProcessExit(first);
    }

    @Test
    @DisplayName("a per_worker start for a second worker starts a second instance")
    void perWorkerSecondWorkerAnotherInstance() throws Exception {
        var spec = spec(State.PER_WORKER, "--stdio");
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var pin = UpstreamFixture.pin(catalogue);
        var launcher = pool.launcher(catalogue);

        var first = launcher.start(spec.reference(), pin, pool.enrolment,
                UpstreamServerOwner.worker(UpstreamFixture.workerId()));
        pool.started.add(first);
        var second = launcher.start(spec.reference(), pin, pool.enrolment,
                UpstreamServerOwner.worker(UpstreamFixture.workerId()));
        pool.started.add(second);
        UpstreamFixture.request(first, "fixture/ping");
        UpstreamFixture.request(second, "fixture/ping");

        assertAll("The per-worker edge",
                () -> assertNotSame(first, second, "the second worker gets another instance"),
                () -> assertNotEquals(first.id(), second.id(), "the new instance has a new id"),
                () -> assertEquals(2, UpstreamFixture.launches(pool.argsLog).size(), "two processes started"));
        pool.registry.endIdle();
        UpstreamFixture.awaitProcessExit(first);
        UpstreamFixture.awaitProcessExit(second);
    }
}
