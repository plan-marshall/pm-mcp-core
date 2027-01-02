/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import static org.easymock.EasyMock.anyInt;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.RuntimeVariables;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord.Egress;
import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.core.store.ProjectEnrolment.Build;
import de.planmarshall.core.store.ProjectEnrolment.BuildNetwork;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The build job's egress proxy (Job Runtime § Build Egress &amp; Build Read Set): admitted and refused destinations,
 * record mode, the open-network opt-in and the tool pointing.
 */
@EnableGeneratorController
@DisplayName("Build egress")
class BuildEgressTest {

    private static WorkerEgressProxy.Resolver publicResolver() throws IOException {
        return WorkerEgressProxyTest.resolver("93.184.216.34");
    }

    private static WorkerEgressProxy.TunnelConnector connector() {
        WorkerEgressProxy.TunnelConnector connector = createMock(WorkerEgressProxy.TunnelConnector.class);
        try {
            connector.connect(anyObject(), anyObject(), anyInt());
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
        expectLastCall().anyTimes();
        replay(connector);
        return connector;
    }

    private static String endpoint() {
        return RuntimeGenerators.words().next() + ".test:" + Generators.integers(1, 65535).next();
    }

    private static List<String> endpoints(int count) {
        var unique = new LinkedHashSet<String>();
        while (unique.size() < count) {
            unique.add(endpoint());
        }
        return List.copyOf(unique);
    }

    private static ProjectEnrolment enrolment(List<String> hosts, BuildNetwork network) {
        return new ProjectEnrolment("project-one", "/tmp/project-one", Instant.parse("2026-12-15T10:00:00Z"),
                false, null, null, List.of(), List.of(), Build.defaults(), Map.of(), new TreeMap<>(), new TreeMap<>(),
                new TreeMap<>(), List.of(), hosts, network, List.of(), new TreeMap<>(), null, null);
    }

    private static int status(BuildEgress egress, String destination) throws IOException {
        var port = URI.create(egress.proxyUrl().orElseThrow()).getPort();
        try (var socket = new Socket("127.0.0.1", port)) {
            socket.getOutputStream().write(("CONNECT " + destination + " HTTP/1.1\r\nHost: " + destination
                    + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            socket.getOutputStream().flush();
            var line = new StringBuilder();
            int read;
            while ((read = socket.getInputStream().read()) != -1) {
                line.append((char) read);
                if (read == '\n') {
                    break;
                }
            }
            var first = line.toString().strip();
            return Integer.parseInt(first.split(" ")[1]);
        }
    }

    @Test
    @DisplayName("an admitted host tunnels and a refused host gives 403, an audit record and a failure envelope")
    void admittedAndRefused() throws Exception {
        var jobId = RuntimeGenerators.jobIds(JobId.Kind.BUILD).next();
        var audit = new CopyOnWriteArrayList<AuditEvent>();

        try (var egress = BuildEgress.start(jobId, enrolment(List.of("allowed.example:443"), null), audit::add, false,
                     _ -> {
                     }, null, new BuildEgress.Seams(publicResolver(), connector()))) {
            assertEquals(200, status(egress, "allowed.example:443"),
                    "the admitted host opens the tunnel");
            assertEquals(403, status(egress, "denied.example:443"),
                    "the refused host is answered forbidden");
            assertAll("the refusal is audited and named",
                    () -> assertTrue(egress.refusedHosts().contains("denied.example:443"),
                            "the refused host is recorded"),
                    () -> assertTrue(audit.stream().anyMatch(event -> AuditEvent.EGRESS_REFUSED.equals(event.event())
                                    && "denied.example:443".equals(event.details().get(AuditEvent.DETAIL_DESTINATION))),
                            "the egress_refused record names the refused destination"),
                    () -> assertTrue(audit.stream().anyMatch(event -> AuditEvent.EGRESS_REFUSED.equals(event.event())
                                    && jobId.equals(event.details().get(AuditEvent.DETAIL_JOB_ID))
                                    && !event.details().containsKey(AuditEvent.DETAIL_GENERATION_ID)),
                            "the build refusal names the job, never a generation"),
                    () -> assertTrue(egress.failureEnvelope().orElseThrow().contains("denied.example:443"),
                            "the failure envelope names the refused host"),
                    () -> assertTrue(egress.failureEnvelope().orElseThrow().contains(BuildEgress.ENROLMENT_FIELD),
                            "the failure envelope names the enrolment field"));
        }
    }

    @Test
    @DisplayName("record mode admits every reachable destination and records each admitted host:port")
    void recordModeRecordsAdmittedHosts() throws Exception {
        var jobId = RuntimeGenerators.jobIds(JobId.Kind.BUILD).next();
        var admitted = new CopyOnWriteArrayList<String>();
        var audit = new CopyOnWriteArrayList<AuditEvent>();

        try (var egress = BuildEgress.start(jobId, enrolment(List.of(), null), audit::add, true, admitted::add, null,
                     new BuildEgress.Seams(publicResolver(), connector()))) {
            assertEquals(200, status(egress, "recorded.example:443"),
                    "record mode admits a reachable destination");
            assertAll("record mode reports and keeps the admitted host:port",
                    () -> assertTrue(admitted.contains("recorded.example:443"),
                            "record mode reports the admitted host:port"),
                    () -> assertTrue(egress.admittedHosts().contains("recorded.example:443"),
                            "the egress names the recorded admitted host"));
        }
    }

    @Test
    @DisplayName("an open build network starts no proxy and points the tool at the machine's outbound proxy")
    void openNetworkStartsNoProxy() throws Exception {
        var jobId = RuntimeGenerators.jobIds(JobId.Kind.BUILD).next();

        try (var egress = BuildEgress.start(jobId, enrolment(List.of("allowed.example:443"), BuildNetwork.OPEN),
                     _ -> {
                     }, false, _ -> {
                     }, "http://proxy.example:3128")) {
            var maven = egress.toolArguments(List.of("/repo/mvnw", "verify"), "maven:verify");
            assertAll("the open network starts no proxy and points the tool",
                    () -> assertEquals(Egress.OPEN, egress.egress(), "the egress value is open"),
                    () -> assertTrue(egress.proxy().isEmpty(), "the open network starts no proxy"),
                    () -> assertEquals("http://proxy.example:3128", egress.proxyUrl().orElseThrow(),
                            "the machine outbound proxy is the pointed proxy"),
                    () -> assertTrue(egress.admittedHosts().isEmpty(), "no admitted hosts are recorded"),
                    () -> assertTrue(maven.contains("-Dhttps.proxyHost=proxy.example"),
                            "the JVM build names the proxy host"),
                    () -> assertTrue(maven.contains("-Dhttps.proxyPort=3128"),
                            "the JVM build names the proxy port"));
        }
    }

    @Test
    @DisplayName("the build tool is pointed at the proxy in the composed argument vector")
    void toolArgumentsPointAtProxy() throws Exception {
        var jobId = RuntimeGenerators.jobIds(JobId.Kind.BUILD).next();
        var audit = new CopyOnWriteArrayList<AuditEvent>();

        try (var egress = BuildEgress.start(jobId, enrolment(List.of("allowed.example:443"), null), audit::add, false,
                     _ -> {
                     }, null, new BuildEgress.Seams(publicResolver(), connector()))) {
            var port = URI.create(egress.proxyUrl().orElseThrow()).getPort();
            var url = egress.proxyUrl().orElseThrow();
            var maven = egress.toolArguments(List.of("/repo/mvnw", "verify"), "maven:verify");
            var npm = egress.toolArguments(List.of("/usr/bin/npm", "test"), "npm:test");
            var wrapper = egress.toolArguments(List.of("/usr/bin/pw", "verify"), "pyproject:verify");
            var pip = egress.toolArguments(List.of("/usr/bin/pip", "install", "x"), "pyproject:verify");
            var modulePip = egress.toolArguments(List.of("/usr/bin/python3", "-m", "pip", "install"),
                    "pyproject:verify");
            assertAll("each build domain receives its proxy flags",
                    () -> assertTrue(maven.contains("-Dhttps.proxyHost=127.0.0.1"),
                            "the JVM build receives the proxy host"),
                    () -> assertTrue(maven.contains("-Dhttps.proxyPort=" + port),
                            "the JVM build receives the proxy port"),
                    () -> assertTrue(npm.contains("--proxy") && npm.contains(url),
                            "npm receives --proxy with the proxy URL"),
                    () -> assertTrue(npm.contains("--https-proxy") && npm.contains(url),
                            "npm receives --https-proxy with the proxy URL"),
                    () -> assertFalse(wrapper.contains("--proxy"),
                            "a pw wrapper keeps its arguments unchanged"),
                    () -> assertTrue(pip.contains("--proxy") && pip.contains(url),
                            "pip receives --proxy with the proxy URL"),
                    () -> assertTrue(modulePip.contains("--proxy") && modulePip.contains(url),
                            "python -m pip receives --proxy with the proxy URL"));
        }
    }

    @Test
    @DisplayName("the composed build environment carries the proxy variables and loopback no-proxy")
    void environmentCarriesProxy() {
        var jobId = new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next());
        var composer = new JobEnvironmentComposer(Path.of("/tmp/base"), Path.of("/tmp/system-temp"));
        var url = "http://127.0.0.1:4567";

        var environment = composer.forJob(enrolment(List.of("allowed.example:443"), null), jobId, Map.of(), null,
                null, url, null, null, null, false, null);

        assertAll("the build environment points at the proxy",
                () -> assertEquals(url, environment.get(RuntimeVariables.HTTPS_PROXY),
                        "HTTPS_PROXY names the proxy"),
                () -> assertEquals(url, environment.get(RuntimeVariables.HTTP_PROXY),
                        "HTTP_PROXY names the proxy"),
                () -> assertEquals("localhost,127.0.0.1", environment.get(RuntimeVariables.NO_PROXY),
                        "NO_PROXY keeps loopback reachable"));
    }

    @Test
    @DisplayName("closing the egress closes its proxy")
    void closeStopsProxy() throws Exception {
        var jobId = RuntimeGenerators.jobIds(JobId.Kind.BUILD).next();
        var egress = BuildEgress.start(jobId, enrolment(List.of("allowed.example:443"), null), _ -> {
        }, false, _ -> {
        }, null, new BuildEgress.Seams(publicResolver(), connector()));
        var proxy = egress.proxy().orElseThrow();

        egress.close();

        assertTrue(proxy.isClosed(), "the egress closes its proxy");
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://:3128", "http://proxy.example", "http://user:secret@proxy.example:3128"})
    @DisplayName("an outbound proxy URL without a host or port, or with userinfo, is refused before argv")
    void invalidOutboundProxyUrlRefused(String invalid) {
        assertThrows(IllegalArgumentException.class, () -> BuildEgress.validProxy(invalid),
                "an invalid proxy URL is refused");
    }

    @Test
    @DisplayName("a host:port outbound proxy URL is accepted as the valid control")
    void validOutboundProxyUrlAccepted() {
        var valid = "http://proxy.example:3128";

        assertEquals(valid, BuildEgress.validProxy(valid), "a host:port proxy URL is accepted");
    }

    @Test
    @DisplayName("the pointing flags are inserted before a double-dash separator")
    void pointingFlagsBeforeSeparator() throws Exception {
        var jobId = RuntimeGenerators.jobIds(JobId.Kind.BUILD).next();
        try (var egress = BuildEgress.start(jobId, enrolment(List.of("allowed.example:443"), null), _ -> {
             }, false, _ -> {
             }, null, new BuildEgress.Seams(publicResolver(), connector()))) {
            var argv = egress.toolArguments(List.of("/usr/bin/npm", "--", "test"), "npm:test");

            var separator = argv.indexOf("--");
            var proxy = argv.indexOf("--proxy");
            var httpsProxy = argv.indexOf("--https-proxy");
            assertAll("npm's proxy flags precede the separator",
                    () -> assertTrue(separator >= 0, "the double-dash separator stays present"),
                    () -> assertTrue(proxy >= 0 && proxy < separator,
                            "--proxy exists and precedes the -- separator"),
                    () -> assertTrue(httpsProxy >= 0 && httpsProxy < separator,
                            "--https-proxy exists and precedes the -- separator"));
        }
    }

    @Test
    @DisplayName("the failure envelope is empty before any destination is refused (matched control)")
    void failureEnvelopeEmptyWithoutRefusal() throws Exception {
        var jobId = RuntimeGenerators.jobIds(JobId.Kind.BUILD).next();
        try (var egress = BuildEgress.start(jobId, enrolment(List.of("allowed.example:443"), null), _ -> {
             }, false, _ -> {
             }, null, new BuildEgress.Seams(publicResolver(), connector()))) {
            assertTrue(egress.failureEnvelope().isEmpty(), "no refusal yields no failure envelope");
        }
    }

    @Test
    @DisplayName("the refused destination set is bounded at 64")
    void refusedHostsBoundedAt64() throws Exception {
        var jobId = RuntimeGenerators.jobIds(JobId.Kind.BUILD).next();
        var audit = new CopyOnWriteArrayList<AuditEvent>();
        try (var egress = BuildEgress.start(jobId, enrolment(List.of("allowed.example:443"), null), audit::add,
                     false, _ -> {
                     }, null, new BuildEgress.Seams(publicResolver(), connector()))) {
            for (var index = 0; index < 65; index++) {
                assertEquals(403, status(egress, "denied-" + index + ".example:443"),
                        "a denied destination is forbidden");
            }
            assertEquals(64, egress.refusedHosts().size(), "the refused set stops at the 64-host bound");
        }
    }

    @Test
    @DisplayName("the record-mode proxy refuses the 65th public host and audits the refusal")
    void recordModeRefusesThe65thHostAudited() throws Exception {
        var jobId = RuntimeGenerators.jobIds(JobId.Kind.BUILD).next();
        var admitted = new CopyOnWriteArrayList<String>();
        var audit = new CopyOnWriteArrayList<AuditEvent>();
        try (var egress = BuildEgress.start(jobId, enrolment(List.of(), null), audit::add, true, admitted::add, null,
                     new BuildEgress.Seams(publicResolver(), connector()))) {
            var all = endpoints(65);
            var recorded = all.subList(0, 64);
            for (var destination : recorded) {
                assertEquals(200, status(egress, destination), "a public host is admitted in record mode");
            }
            var overflow = all.get(64);
            var refused = status(egress, overflow);

            assertAll("the 65th public host is refused rather than silently unrecorded",
                    () -> assertEquals(403, refused, "the 65th public host is forbidden"),
                    () -> assertEquals(64, admitted.size(), "only 64 admitted hosts are recorded"),
                    () -> assertTrue(audit.stream().anyMatch(event -> AuditEvent.EGRESS_REFUSED.equals(event.event())
                                    && overflow.equals(event.details().get(AuditEvent.DETAIL_DESTINATION))),
                            "the refusal to record the 65th host is audited"));
        }
    }

    @Test
    @DisplayName("record mode reserves capacity before connecting so a concurrent 65th host is refused")
    void recordModeReservesCapacityBeforeConnecting() throws Exception {
        var jobId = RuntimeGenerators.jobIds(JobId.Kind.BUILD).next();
        var admitted = new CopyOnWriteArrayList<String>();
        var audit = new CopyOnWriteArrayList<AuditEvent>();
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var block = new AtomicBoolean(false);
        WorkerEgressProxy.TunnelConnector connector = createMock(WorkerEgressProxy.TunnelConnector.class);
        try {
            connector.connect(anyObject(), anyObject(), anyInt());
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
        expectLastCall().andAnswer(() -> {
            if (block.get()) {
                entered.countDown();
                try {
                    release.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException _) {
                    Thread.currentThread().interrupt();
                }
            }
            return null;
        }).anyTimes();
        replay(connector);
        try (var egress = BuildEgress.start(jobId, enrolment(List.of(), null), audit::add, true, admitted::add, null,
                     new BuildEgress.Seams(publicResolver(), connector))) {
            var all = endpoints(65);
            var setup = all.subList(0, 63);
            for (var destination : setup) {
                assertEquals(200, status(egress, destination), "a public host is admitted before the race");
            }
            var firstDestination = all.get(63);
            var secondDestination = all.get(64);
            block.set(true);
            var firstStatus = new CompletableFuture<Integer>();
            Thread.ofVirtual().start(() -> {
                try {
                    firstStatus.complete(status(egress, firstDestination));
                } catch (IOException failure) {
                    firstStatus.completeExceptionally(failure);
                }
            });
            assertTrue(entered.await(5, TimeUnit.SECONDS), "the first handler reserves its destination");
            var second = status(egress, secondDestination);
            release.countDown();
            var first = firstStatus.get(5, TimeUnit.SECONDS);

            assertAll("the second concurrent handler is refused before it connects",
                    () -> assertEquals(200, first, "the first reserved destination is admitted"),
                    () -> assertEquals(403, second, "the concurrent overflow destination is refused"),
                    () -> assertEquals(64, admitted.size(), "only 64 destinations are recorded"),
                    () -> assertTrue(audit.stream().anyMatch(event -> AuditEvent.EGRESS_REFUSED.equals(event.event())
                                    && secondDestination.equals(event.details().get(AuditEvent.DETAIL_DESTINATION))),
                            "the concurrent overflow refusal is audited"));
        } finally {
            release.countDown();
        }
    }
}
