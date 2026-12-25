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
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.store.JobId;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The worker egress proxy (PM-SEC-5): a tunnel to a destination of {@code headless.endpoints} passes, every other
 * destination is refused with a {@code 403}, an activity entry and an {@code egress_refused} record of the worker
 * generation. The address rules have their own test class, {@link WorkerEgressProxyAddressTest}.
 * <p>
 * Contract literals that stay: the HTTP {@code CONNECT} exchange with its status lines, the loopback address and the
 * public control address. The generation id, the endpoint hosts and ports and the tunnelled bytes are generated.
 */
@EnableGeneratorController
@DisplayName("Worker egress proxy")
class WorkerEgressProxyTest {

    /** The public control address of the address check (RFC 5737 documentation range is not the contract here). */
    private static final String PUBLIC_IP = "93.184.216.34";

    private final List<String> activity = new CopyOnWriteArrayList<>();
    private final List<AuditEvent> audit = new CopyOnWriteArrayList<>();

    private String generation;

    @BeforeEach
    void drawGeneration() {
        generation = RuntimeGenerators.jobIds(JobId.Kind.LLM).next();
    }

    /** @return a generated endpoint {@code host:port} in lower case below the reserved domain {@code test} */
    private static String endpoint() {
        return RuntimeGenerators.words().next() + ".test:"
                + Generators.integers(1, 65535).next();
    }

    /** @return a generated name below the reserved domain {@code test} */
    private static String name() {
        return RuntimeGenerators.words().next() + ".test";
    }

    @Test
    @DisplayName("a tunnel to an admitted destination passes and carries its bytes")
    void admittedTunnel() throws Exception {
        var payload = Generators.letterStrings(1, 32).next();
        var admitted = name();
        try (var echo = echoServer();
             var proxy = WorkerEgressProxy.start(generation, List.of(admitted + ":" + echo.getLocalPort()),
                     activity::add, audit::add, resolver(PUBLIC_IP), connectorTo(echo.getLocalPort()));
             var client = new Socket("127.0.0.1", proxy.port())) {
            var status = connect(client.getInputStream(), client, admitted + ":" + echo.getLocalPort());
            client.getOutputStream().write(payload.getBytes(StandardCharsets.US_ASCII));
            client.getOutputStream().flush();
            var echoed = client.getInputStream().readNBytes(payload.length());

            assertAll(
                    () -> assertEquals("HTTP/1.1 200 Connection Established", status,
                            "the admitted tunnel is established"),
                    () -> assertEquals(payload, new String(echoed, StandardCharsets.US_ASCII),
                            "the tunnel carries the bytes both ways"),
                    () -> assertEquals(0, proxy.refusedCount(), "the proxy refused no connection"),
                    () -> assertTrue(audit.isEmpty(), "an admitted tunnel is not audited"));
        }
    }

    @Test
    @DisplayName("a destination outside the endpoints is refused, recorded as activity and audited")
    void refusedDestination() throws Exception {
        try (var echo = echoServer();
             var proxy = WorkerEgressProxy.start(generation, List.of(endpoint()), activity::add, audit::add);
             var client = new Socket("127.0.0.1", proxy.port())) {
            var destination = "127.0.0.1:" + echo.getLocalPort();

            var status = connect(client.getInputStream(), client, destination);

            assertAll(
                    () -> assertEquals("HTTP/1.1 403 Forbidden", status, "the destination is forbidden"),
                    () -> assertEquals(1, proxy.refusedCount(), "one refusal is counted"),
                    () -> assertEquals(List.of(destination), activity, "the refusal is recorded as activity"),
                    () -> assertEquals(1, audit.size(), "the refusal is audited once"),
                    () -> assertEquals(AuditEvent.EGRESS_REFUSED, audit.getFirst().event(),
                            "the audit event is egress_refused"),
                    () -> assertEquals(generation, audit.getFirst().details().get(AuditEvent.DETAIL_GENERATION_ID),
                            "the audit names the worker generation"),
                    () -> assertEquals(destination, audit.getFirst().details().get(AuditEvent.DETAIL_DESTINATION),
                            "the audit names the destination as requested"),
                    () -> assertEquals(AuditEvent.REASON_DESTINATION_NOT_ADMITTED,
                            audit.getFirst().details().get(AuditEvent.DETAIL_REASON),
                            "the audit names the closed refusal reason"));
        }
    }

    @Test
    @DisplayName("advertises a loopback proxy URL and the admitted endpoints")
    void url() throws Exception {
        var admitted = endpoint();
        try (var proxy = WorkerEgressProxy.start(generation, List.of(admitted.toUpperCase(Locale.ROOT)),
                     activity::add, audit::add)) {
            assertAll(
                    () -> assertTrue(proxy.port() > 0, "the proxy listens on a port"),
                    () -> assertEquals("http://127.0.0.1:" + proxy.port(), proxy.proxyUrl(),
                            "the proxy URL is on the loopback"),
                    () -> assertEquals(List.of(admitted), List.copyOf(proxy.endpoints()),
                            "the endpoints are kept in lower case"));
        }
    }

    /** @return a resolver that answers every name with the given literal */
    static WorkerEgressProxy.Resolver resolver(String literal) throws IOException {
        WorkerEgressProxy.Resolver resolver = createMock(WorkerEgressProxy.Resolver.class);
        expect(resolver.resolve(anyString())).andReturn(List.of(InetAddress.getByName(literal))).anyTimes();
        replay(resolver);
        return resolver;
    }

    /** @return a connector that opens the tunnel to the loopback echo server on the port */
    static WorkerEgressProxy.TunnelConnector connectorTo(int port) throws IOException {
        WorkerEgressProxy.TunnelConnector connector = createMock(WorkerEgressProxy.TunnelConnector.class);
        connector.connect(anyObject(), anyObject(), anyInt());
        expectLastCall().andAnswer(() -> {
            var arguments = getCurrentArguments();
            ((Socket) arguments[0]).connect(new InetSocketAddress("127.0.0.1", port), 10_000);
            return null;
        }).once();
        replay(connector);
        return connector;
    }

    /** @return a connector that admits without opening a remote socket */
    private static WorkerEgressProxy.TunnelConnector noOpConnector() {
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

    /** @return a loopback server that echoes every byte it receives */
    private static ServerSocket echoServer() throws IOException {
        var server = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        Thread.startVirtualThread(() -> {
            try (var socket = server.accept()) {
                var input = socket.getInputStream();
                var output = socket.getOutputStream();
                int read;
                while ((read = input.read()) != -1) {
                    output.write(read);
                    output.flush();
                }
            } catch (IOException _) {
                // the client closed the connection
            }
        });
        return server;
    }

    static String connect(InputStream input, Socket client, String destination) throws IOException {
        client.getOutputStream().write(("CONNECT " + destination + " HTTP/1.1\r\nHost: " + destination + "\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII));
        client.getOutputStream().flush();
        return statusLine(input);
    }

    /** @return the status line, after consuming the blank line that ends the proxy's response head */
    static String statusLine(InputStream input) throws IOException {
        var bytes = new ByteArrayOutputStream();
        int read;
        while ((read = input.read()) != -1) {
            bytes.write(read);
            if (bytes.size() >= 4 && endsWithHead(bytes)) {
                break;
            }
        }
        var head = bytes.toString(StandardCharsets.US_ASCII);
        var newline = head.indexOf("\r\n");
        return newline < 0 ? head : head.substring(0, newline);
    }

    @Test
    @DisplayName("a non-CONNECT request is refused, recorded as activity and audited egress_refused")
    void nonConnectRequestAudited() throws Exception {
        try (var proxy = WorkerEgressProxy.start(generation, List.of(endpoint()), activity::add, audit::add)) {
            var status = rawStatus(proxy.port(), "GET /data HTTP/1.1\r\nHost: example.test\r\n\r\n");

            assertAll("a non-CONNECT request is a refused egress",
                    () -> assertEquals("HTTP/1.1 403 Forbidden", status, "the request is forbidden"),
                    () -> assertEquals(1, proxy.refusedCount(), "the refusal is counted"),
                    () -> assertTrue(audit.stream().anyMatch(event -> AuditEvent.EGRESS_REFUSED.equals(event.event())),
                            "the refusal is audited egress_refused"));
        }
    }

    @Test
    @DisplayName("a throwing activity sink leaves the audit record and the 403 written")
    void throwingActivitySinkKeepsAuditAnd403() throws Exception {
        try (var proxy = WorkerEgressProxy.start(generation, List.of(endpoint()), _ -> {
                 throw new IllegalStateException("activity sink failed");
             }, audit::add)) {
            var destination = name() + ":443";
            var status = rawStatus(proxy.port(),
                    "CONNECT " + destination + " HTTP/1.1\r\nHost: " + destination + "\r\n\r\n");

            assertAll("the sink failure cannot silence the audit or the refusal",
                    () -> assertEquals("HTTP/1.1 403 Forbidden", status, "the destination is still forbidden"),
                    () -> assertEquals(1, proxy.refusedCount(), "the refusal is still counted"),
                    () -> assertTrue(audit.stream().anyMatch(event -> AuditEvent.EGRESS_REFUSED.equals(event.event())),
                            "the audit record is written before the sink throws"));
        }
    }

    @Test
    @DisplayName("a CONNECT that is pending when the proxy closes ends closed and opens no tunnel")
    void pendingConnectEndsClosed() throws Exception {
        var admitted = endpoint();
        var resolving = new CountDownLatch(1);
        var closing = new CountDownLatch(1);
        var closedWhilePending = new AtomicBoolean();
        WorkerEgressProxy.Resolver resolver = createMock(WorkerEgressProxy.Resolver.class);
        expect(resolver.resolve(anyString())).andAnswer(() -> {
            resolving.countDown();
            closedWhilePending.set(closing.await(5, TimeUnit.SECONDS));
            return List.of(InetAddress.getByName(PUBLIC_IP));
        }).once();
        // no connect is expected: a tunnel opened after the close would have no owner that closes it
        WorkerEgressProxy.TunnelConnector connector = createMock(WorkerEgressProxy.TunnelConnector.class);
        replay(resolver, connector);
        try (var proxy = WorkerEgressProxy.start(generation, List.of(admitted), activity::add, audit::add, resolver,
                     connector);
             var client = new Socket("127.0.0.1", proxy.port())) {
            client.setSoTimeout(10_000);
            client.getOutputStream().write(("CONNECT " + admitted + " HTTP/1.1\r\nHost: " + admitted + "\r\n\r\n")
                    .getBytes(StandardCharsets.US_ASCII));
            client.getOutputStream().flush();
            assertTrue(resolving.await(5, TimeUnit.SECONDS), "the CONNECT is pending in the resolver");

            var close = Thread.startVirtualThread(proxy::close);
            while (!proxy.isClosed()) {
                Thread.onSpinWait();
            }
            closing.countDown();
            close.join();

            assertAll(
                    () -> assertTrue(closedWhilePending.get(), "the proxy closes while the CONNECT is pending"),
                    () -> assertEquals(-1, client.getInputStream().read(), "the client's connection ends closed"),
                    () -> verify(resolver, connector));
        }
    }

    @Test
    @DisplayName("the per-destination refusal record is bounded at 64 while the shared count stays exact")
    void refusedDestinationRecordBoundedAt64() throws Exception {
        try (var proxy = WorkerEgressProxy.start(generation, List.of(endpoint()), activity::add, audit::add)) {
            var unique = new LinkedHashSet<String>();
            while (unique.size() < 65) {
                unique.add(name() + ":443");
            }
            var destinations = List.copyOf(unique);
            for (var destination : destinations) {
                assertEquals("HTTP/1.1 403 Forbidden",
                        rawStatus(proxy.port(),
                                "CONNECT " + destination + " HTTP/1.1\r\nHost: " + destination + "\r\n\r\n"),
                        "the destination is refused");
            }
            var overflow = destinations.getLast();
            assertAll("the refusal map stops at 64 while the total counts every refusal",
                    () -> assertEquals(65, proxy.refusedCount(), "the shared count is exact past the bound"),
                    () -> assertEquals(1, proxy.refusedCount(destinations.getFirst()), "an early host is recorded"),
                    () -> assertEquals(0, proxy.refusedCount(overflow), "the 65th host is beyond the bounded record"));
        }
    }

    @Test
    @DisplayName("record mode notifies the consumer only for the first admission of a destination")
    void recordModeNotifiesOnlyForNewlyRecordedDestination() throws Exception {
        var admitted = new CopyOnWriteArrayList<String>();
        var destination = name() + ":443";
        var connections = new WorkerEgressProxy.Connections(resolver(PUBLIC_IP), noOpConnector());
        try (var proxy = WorkerEgressProxy.startForBuild(generation, List.of(), activity::add, audit::add, true,
                     admitted::add, connections)) {
            var request = "CONNECT " + destination + " HTTP/1.1\r\nHost: " + destination + "\r\n\r\n";
            var first = rawStatus(proxy.port(), request);
            var second = rawStatus(proxy.port(), request);

            assertAll("a repeated destination is allowed but announced once",
                    () -> assertEquals("HTTP/1.1 200 Connection Established", first,
                            "the first connection is admitted"),
                    () -> assertEquals("HTTP/1.1 200 Connection Established", second,
                            "a repeated connection is admitted"),
                    () -> assertEquals(List.of(destination), admitted,
                            "the consumer is notified only once"),
                    () -> assertTrue(audit.isEmpty(), "no refusal is audited"));
        }
    }

    private static String rawStatus(int port, String request) throws IOException {
        try (var socket = new Socket("127.0.0.1", port)) {
            socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
            socket.getOutputStream().flush();
            return statusLine(socket.getInputStream());
        }
    }

    private static boolean endsWithHead(ByteArrayOutputStream bytes) {
        var value = bytes.toByteArray();
        var length = value.length;
        return length >= 4 && value[length - 4] == '\r' && value[length - 3] == '\n' && value[length - 2] == '\r'
                && value[length - 1] == '\n';
    }
}
