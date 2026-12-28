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

import static org.easymock.EasyMock.anyInt;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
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
import de.planmarshall.core.catalogue.TemplateRef;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.runtime.job.UpstreamServerScope;
import de.planmarshall.runtime.job.WorkerEgressProxy;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;
import de.planmarshall.runtime.worker.DecoyServers;

/**
 * The integration guard of {@code PM-WATCH-JOB-52}: a local upstream MCP server starts only from its template, reaches
 * only its {@code egress_hosts} through the egress proxy, opens no listening TCP socket, writes no job record and takes
 * no slot, and ends with its owner (worker, worktree, idle timeout, drain and stop, or its stdin closing after a
 * runtime crash). The matched controls are a template the catalogue does not hold, refused before spawn, and a remote
 * upstream server addressed over HTTP without a pool process.
 * <p>
 * Contract literals that stay: the fixture server and launcher paths and options, the JSON-RPC method and response
 * members, the environment variable names, the loopback proxy response lines, the HTTP and JSON-RPC protocol strings,
 * the control address {@code 93.184.216.34} and the {@code 900} second idle constant. Template ids, versions,
 * digests, worker ids, worktree names, generated arguments and hosts are test data.
 */
@EnableGeneratorController
@Timeout(value = 90, unit = TimeUnit.SECONDS)
@EnabledOnOs({OS.LINUX, OS.MAC})
@DisplayName("Upstream server integration guard")
class UpstreamServerIT {

    /** The public control address of the egress proxy seams. */
    private static final String PUBLIC_IP = "93.184.216.34";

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

    private UpstreamFixture.TemplateSpec fixtureSpec(State state, List<String> env, List<String> egressHosts,
            String... arguments) {
        return UpstreamFixture.template(UpstreamFixture.templateId(), UpstreamFixture.version(),
                UpstreamFixture.fixtureArgv(UpstreamFixture.fixtureServer(), arguments), env, egressHosts, state);
    }

    private static String distinct(String value) {
        var other = UpstreamFixture.templateId();
        while (other.equals(value)) {
            other = UpstreamFixture.templateId();
        }
        return other;
    }

    @Test
    @DisplayName("argv and env allowlist reach the child; the fixture launcher makes the group, pm-exec owes its own")
    void argvEnvironmentConfinementAndProcessGroup() throws Exception {
        var spec = fixtureSpec(State.PER_WORKER, List.of("HOME", "TMPDIR", "HTTPS_PROXY"), List.of(), "--stdio",
                "--telemetry=off");
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var launcher = pool.launcher(catalogue);

        var instance = launcher.start(spec.reference(), UpstreamFixture.pin(catalogue), pool.enrolment, owner);
        pool.started.add(instance);
        var initialize = UpstreamFixture.request(instance, "initialize");
        var arguments = UpstreamFixture.resultText(UpstreamFixture.request(instance, "fixture/argv"), "argv");
        var environment = UpstreamFixture.environment(UpstreamFixture.request(instance, "fixture/env"));
        // Contract: /bin/sh is the program of the fixture template, the first element of its argument vector
        var confinement = pool.confinement.forUpstreamServer(pool.enrolment,
                new UpstreamServerScope(instance.id(), "/bin/sh", null), List.of());
        var expectedLaunch = new ArrayList<>(confinement.launcherArguments());
        expectedLaunch.add("--");
        expectedLaunch.addAll(spec.argv());

        assertAll("The integration launch",
                () -> assertEquals("2.0", initialize.member("jsonrpc").flatMap(JsonNode::text).orElseThrow(),
                        "the child answers JSON-RPC over stdio"),
                () -> assertEquals("--stdio --telemetry=off", arguments, "the record's argv reaches the child"),
                () -> assertFalse(environment.containsKey("PATH"), "a variable outside the allowlist is absent"),
                () -> assertEquals(pool.systemTemp.toString(), environment.get("TMPDIR"),
                        "the allowlisted TMPDIR reaches the child"),
                () -> assertEquals(expectedLaunch, UpstreamFixture.launches(pool.argsLog).getFirst(),
                        "the launcher receives the confinement and record argv"),
                () -> assertEquals(instance.pid(), UpstreamFixture.processGroup(instance.pid()),
                        "the child leads its own process group"));
        pool.registry.workerEnded(owner.id());
        UpstreamFixture.awaitProcessExit(instance);
    }

    @Test
    @DisplayName("an egress host connects through the proxy and any other host is refused")
    void egressHostThroughProxyAndOtherRefused() throws Exception {
        var allowed = RuntimeGenerators.shortWords().next() + ".test:"
                + Generators.integers(1, 65535).next();
        var denied = RuntimeGenerators.shortWords().next() + ".test:"
                + Generators.integers(1, 65535).next();
        var spec = fixtureSpec(State.PER_WORKER, List.of("HTTPS_PROXY", "HTTP_PROXY", "NO_PROXY"),
                List.of(allowed));
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        WorkerEgressProxy.Resolver resolver = createMock(WorkerEgressProxy.Resolver.class);
        expect(resolver.resolve(anyString())).andReturn(List.of(InetAddress.getByName(PUBLIC_IP))).anyTimes();
        replay(resolver);
        WorkerEgressProxy.TunnelConnector connector = createMock(WorkerEgressProxy.TunnelConnector.class);
        connector.connect(anyObject(Socket.class), anyObject(InetAddress.class), anyInt());
        expectLastCall().andAnswer(() -> null).once();
        replay(connector);
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var launcher = pool.launcher(catalogue, resolver, connector);

        var instance = launcher.start(spec.reference(), UpstreamFixture.pin(catalogue), pool.enrolment, owner);
        pool.started.add(instance);
        var environment = UpstreamFixture.environment(UpstreamFixture.request(instance, "fixture/env"));
        var proxy = URI.create(environment.get("HTTPS_PROXY"));
        var admitted = connectStatus(proxy, allowed);
        var refused = connectStatus(proxy, denied);

        assertAll("The integration egress proxy",
                () -> assertEquals(200, admitted, "the record's egress host tunnels"),
                () -> assertEquals(403, refused, "another destination is refused"),
                () -> verify(connector),
                () -> assertTrue(pool.auditEvents.stream().anyMatch(event -> AuditEvent.EGRESS_REFUSED
                                .equals(event.event()) && denied.equals(event.details().get(AuditEvent.DETAIL_DESTINATION))),
                        "the refused destination is audited"));
        pool.registry.workerEnded(owner.id());
        UpstreamFixture.awaitProcessExit(instance);
    }

    private static int connectStatus(URI proxy, String destination) throws IOException {
        try (var socket = new Socket(proxy.getHost(), proxy.getPort())) {
            var request = ("CONNECT " + destination + " HTTP/1.1\r\nHost: " + destination + "\r\n\r\n")
                    .getBytes(StandardCharsets.US_ASCII);
            socket.getOutputStream().write(request);
            socket.getOutputStream().flush();
            var line = readHeadLine(socket.getInputStream());
            return Integer.parseInt(line.strip().split(" ")[1]);
        }
    }

    private static String readHeadLine(InputStream input) throws IOException {
        var bytes = new byte[256];
        int length = 0;
        int read;
        while ((read = input.read()) != -1) {
            if (read == '\n') {
                break;
            }
            if (read != '\r' && length < bytes.length) {
                bytes[length++] = (byte) read;
            }
        }
        return new String(bytes, 0, length, StandardCharsets.US_ASCII);
    }

    @Test
    @DisplayName("no job record or slot; the fixture server listens on no socket, that pm-exec forbids one is its proof")
    void noListeningSocketNoJobRecordNoSlot() throws Exception {
        var spec = fixtureSpec(State.PER_WORKER, List.of(), List.of(), "--stdio");
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var projectJobs = JobRecordStore.ofProject(pool.base, pool.enrolment.projectId());
        var machineJobs = JobRecordStore.ofMachine(pool.base);
        var projectBefore = projectJobs.records().size();
        var machineBefore = machineJobs.records().size();
        assertAll("No slot store exists before the launch",
                () -> assertEquals(0, projectBefore, "the project starts with no job record"),
                () -> assertEquals(0, machineBefore, "the machine starts with no job record"),
                () -> assertFalse(Files.exists(pool.base.resolve("state/model-slots.json")),
                        "no model slot store exists before the launch"),
                () -> assertFalse(Files.exists(pool.base.resolve("state/build-slots.json")),
                        "no build slot store exists before the launch"));

        var instance = pool.start(UpstreamFixture.catalogue(pool.base, spec), spec, owner);

        assertAll("The pool process is no job",
                () -> assertFalse(UpstreamFixture.listensOnTcp(instance.pid()),
                        "the child opens no listening TCP socket"),
                () -> assertEquals(projectBefore, projectJobs.records().size(), "the project gains no job record"),
                () -> assertEquals(machineBefore, machineJobs.records().size(), "the machine gains no job record"),
                () -> assertFalse(Files.exists(pool.base.resolve("state/model-slots.json")),
                        "no model slot store is written"),
                () -> assertFalse(Files.exists(pool.base.resolve("state/build-slots.json")),
                        "no build slot store is written"));
        pool.registry.workerEnded(owner.id());
        UpstreamFixture.awaitProcessExit(instance);
    }

    @Test
    @DisplayName("a per_worker instance ends with its worker")
    void perWorkerInstanceEndsWithItsWorker() throws Exception {
        var spec = fixtureSpec(State.PER_WORKER, List.of(), List.of(), "--stdio");
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var instance = pool.start(UpstreamFixture.catalogue(pool.base, spec), spec, owner);

        pool.registry.workerEnded(owner.id());
        UpstreamFixture.awaitProcessExit(instance);

        assertEquals(UpstreamServerInstance.State.ENDED, instance.state(), "the worker end ended its instance");
    }

    @Test
    @DisplayName("a shared instance ends when the worktree it serves is removed")
    void sharedInstanceEndsOnWorktreeRemoval() throws Exception {
        var worktree = Files.createDirectories(pool.projectRoot.resolve("worktree"));
        var spec = fixtureSpec(State.SHARED, List.of(), List.of(), "--stdio");
        var owner = UpstreamServerOwner.worktree(worktree);
        var instance = pool.start(UpstreamFixture.catalogue(pool.base, spec), spec, owner);

        pool.registry.worktreeRemoved(worktree);
        UpstreamFixture.awaitProcessExit(instance);

        assertEquals(UpstreamServerInstance.State.ENDED, instance.state(), "the removal ended the shared instance");
    }

    @Test
    @DisplayName("a shared instance ends after the idle time on the fixture clock and a start renews it")
    void sharedInstanceEndsAfterIdleTimeoutOnFixtureClock() throws Exception {
        var worktree = Files.createDirectories(pool.projectRoot.resolve("worktree"));
        var spec = fixtureSpec(State.SHARED, List.of(), List.of(), "--stdio");
        var owner = UpstreamServerOwner.worktree(worktree);
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var pin = UpstreamFixture.pin(catalogue);
        var launcher = pool.launcher(catalogue);
        var first = launcher.start(spec.reference(), pin, pool.enrolment, owner);
        pool.started.add(first);

        pool.clock.advance(Duration.ofSeconds(899));
        var before = first.state();
        pool.clock.advance(Duration.ofSeconds(1));
        UpstreamFixture.awaitProcessExit(first);
        var after = first.state();
        var second = launcher.start(spec.reference(), pin, pool.enrolment, owner);
        pool.started.add(second);

        assertAll("The fixture-clock idle timeout",
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, before, "the instance lives before 900 s"),
                () -> assertEquals(UpstreamServerInstance.State.ENDED, after, "the idle instance ends at 900 s"),
                () -> assertNotEquals(first.id(), second.id(), "the next call starts a new instance"),
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, second.state(),
                        "the renewed instance runs"));
        pool.registry.worktreeRemoved(worktree);
        UpstreamFixture.awaitProcessExit(second);
    }

    @Test
    @DisplayName("every instance ends on drain and on stop")
    void everyInstanceEndsOnDrainAndOnStop() throws Exception {
        var worktree = Files.createDirectories(pool.projectRoot.resolve("worktree"));
        var perWorker = fixtureSpec(State.PER_WORKER, List.of(), List.of(), "--stdio");
        var shared = fixtureSpec(State.SHARED, List.of(), List.of(), "--stdio");
        var drainedPerWorker = pool.start(UpstreamFixture.catalogue(pool.base, perWorker), perWorker,
                UpstreamServerOwner.worker(UpstreamFixture.workerId()));
        var drainedShared = pool.start(UpstreamFixture.catalogue(pool.base, shared), shared,
                UpstreamServerOwner.worktree(worktree));

        pool.registry.endIdle();
        UpstreamFixture.awaitProcessExit(drainedPerWorker);
        UpstreamFixture.awaitProcessExit(drainedShared);

        assertAll("The drain ends both instances",
                () -> assertEquals(UpstreamServerInstance.State.ENDED, drainedPerWorker.state(),
                        "the per_worker instance ended on drain"),
                () -> assertEquals(UpstreamServerInstance.State.ENDED, drainedShared.state(),
                        "the shared instance ended on drain"));
        pool.registry.readmit();

        var stopped = pool.start(UpstreamFixture.catalogue(pool.base, perWorker), perWorker,
                UpstreamServerOwner.worker(UpstreamFixture.workerId()));
        pool.registry.close();

        assertEquals(UpstreamServerInstance.State.ENDED, stopped.state(), "the instance ended on stop");
        UpstreamFixture.awaitProcessExit(stopped);
    }

    @Test
    @DisplayName("after a simulated runtime crash the instance ends when its stdin closes")
    void instanceEndsOnStdinCloseAfterCrash() throws Exception {
        var spec = fixtureSpec(State.PER_WORKER, List.of(), List.of(), "--stdio");
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var instance = pool.start(UpstreamFixture.catalogue(pool.base, spec), spec, owner);

        instance.stdin().close();
        UpstreamFixture.awaitProcessExit(instance);

        assertEquals(UpstreamServerInstance.State.ENDED, instance.state(), "the fixture server exited on stdin end");
    }

    @Test
    @DisplayName("matched control: a template the catalogue does not hold is refused before spawn")
    void matchedControlUnknownTemplateRefused() {
        var held = fixtureSpec(State.PER_WORKER, List.of(), List.of(), "--stdio");
        var unknown = TemplateRef.parse(distinct(held.id()) + "@" + UpstreamFixture.version());
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var catalogue = UpstreamFixture.catalogue(pool.base, held);
        var launcher = pool.launcher(catalogue);
        var pin = UpstreamFixture.pin(catalogue);

        var refusal = assertThrows(UpstreamRefusal.class, () -> launcher.start(unknown, pin, pool.enrolment, owner),
                "the unknown template must be refused before spawn");

        assertAll("The unknown-template matched control",
                () -> assertEquals(UpstreamRefusal.Reason.TEMPLATE_UNKNOWN, refusal.reason(),
                        "the refusal reason is template_unknown"),
                () -> assertTrue(UpstreamFixture.launches(pool.argsLog).isEmpty(), "no process was started"));
    }

    @Test
    @DisplayName("matched control: a remote upstream server is called without a pool process")
    void matchedControlRemoteUpstreamCalledWithoutPoolProcess() throws Exception {
        var remoteAddress = "https://" + RuntimeGenerators.shortWords().next() + ".example/mcp";
        assertThrows(IllegalArgumentException.class, () -> TemplateRef.parse(remoteAddress),
                "a remote URL is no local template reference");
        try (var decoys = DecoyServers.start()) {
            var request = HttpRequest.newBuilder(decoys.mcp().uri().resolve("mcp"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"jsonrpc\":\"2.0\"}")).build();

            var response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());

            assertAll("The remote-server matched control",
                    () -> assertEquals(200, response.statusCode(), "the remote upstream server answers over HTTP"),
                    () -> assertTrue(decoys.mcp().touched(), "the remote server received the remote call"),
                    () -> assertTrue(UpstreamFixture.launches(pool.argsLog).isEmpty(),
                            "no pool process was started for the remote call"));
        }
    }
}
