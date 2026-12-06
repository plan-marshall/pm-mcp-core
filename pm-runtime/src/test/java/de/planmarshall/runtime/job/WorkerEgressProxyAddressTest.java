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
import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.store.JobId;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The worker egress proxy's name and address rules (PM-SEC-5, Job Runtime § Name Resolution): the host is matched by
 * name before any resolution (case-insensitive, one trailing dot removed, an IP literal compared as an address), an
 * admitted name is resolved once and the tunnel opens to the checked address, and an address that is not public is
 * refused with the reason {@code address_not_public}.
 * <p>
 * Contract literals that stay: the address vectors of the specification's watch item PM-WATCH-JOB-50 and the public
 * controls. The generation id, the endpoint names and the ports are generated.
 */
@EnableGeneratorController
@DisplayName("Worker egress proxy name and address rules")
class WorkerEgressProxyAddressTest {

    /** A public IPv4 control address from the specification's watch item. */
    private static final String PUBLIC_V4 = "93.184.216.34";

    /** A public IPv6 control address from the specification's watch item. */
    private static final String PUBLIC_V6 = "2001:4860:4860::8888";

    private final List<String> activity = new CopyOnWriteArrayList<>();
    private final List<AuditEvent> audit = new CopyOnWriteArrayList<>();
    private final List<InetAddress> connected = new CopyOnWriteArrayList<>();

    private String generation;

    @BeforeEach
    void drawGeneration() {
        generation = RuntimeGenerators.jobIds(JobId.Kind.LLM).next();
    }

    @Test
    @DisplayName("a trailing dot names the same endpoint")
    void trailingDot() throws Exception {
        var host = name();
        var resolver = fixed(address(PUBLIC_V4));
        var connector = recording();
        try (var proxy = start(host + ":443", resolver, connector);
             var client = new Socket("127.0.0.1", proxy.port())) {
            var status = WorkerEgressProxyTest.connect(client.getInputStream(), client, host + ".:443");

            assertAll(
                    () -> assertEquals("HTTP/1.1 200 Connection Established", status,
                            "the trailing dot is the same name"),
                    () -> assertEquals(List.of(address(PUBLIC_V4)), connected,
                            "the tunnel opens to the checked address"),
                    () -> assertTrue(audit.isEmpty(), "an admitted destination is not refused"));
        }
        verify(resolver);
        verify(connector);
    }

    @Test
    @DisplayName("an IPv6 literal written in two spellings names the same endpoint")
    void ipLiteralSpellings() throws Exception {
        var resolver = unusedResolver();
        var connector = recording();
        try (var proxy = start("[2001:db8::1]:443", resolver, connector);
             var client = new Socket("127.0.0.1", proxy.port())) {
            var status = WorkerEgressProxyTest.connect(client.getInputStream(), client, "[2001:0db8:0:0:0:0:0:1]:443");

            assertAll(
                    () -> assertEquals("HTTP/1.1 200 Connection Established", status,
                            "the two spellings are one address"),
                    () -> assertEquals(List.of(address("2001:db8::1")), connected,
                            "the tunnel opens to the literal it checked"));
        }
        verify(resolver);
        verify(connector);
    }

    @Test
    @DisplayName("an IP literal never matches an endpoint that is a name")
    void ipLiteralDoesNotMatchName() throws Exception {
        var resolver = unusedResolver();
        var connector = unusedConnector();
        try (var proxy = start(name() + ":443", resolver, connector);
             var client = new Socket("127.0.0.1", proxy.port())) {
            var status = WorkerEgressProxyTest.connect(client.getInputStream(), client, PUBLIC_V4 + ":443");

            assertAll(
                    () -> assertEquals("HTTP/1.1 403 Forbidden", status,
                            "a literal is no name of the endpoint list"),
                    () -> assertEquals(AuditEvent.REASON_DESTINATION_NOT_ADMITTED, refusalReason(),
                            "a literal that names no endpoint is not admitted"),
                    () -> assertEquals(List.of(PUBLIC_V4 + ":443"), activity,
                            "the requested text is the activity entry"));
        }
        verify(resolver);
        verify(connector);
    }

    @ParameterizedTest(name = "{0} is not a public address")
    @ValueSource(strings = {
            "127.0.0.1", "169.254.169.254", "10.0.0.1", "172.16.0.1", "192.168.1.1", "100.64.0.1", "0.0.0.0",
            "224.0.0.1", "::1", "fe80::1", "fc00::1", "::ffff:127.0.0.1", "64:ff9b::a00:1",
            "64:ff9b:1:a00:0:100::", "2002:a00:1::", "2001:0:4136:e378:8000:63bf:f5ff:fffe"})
    @DisplayName("a name that resolves to a non-public address is refused with address_not_public")
    void nonPublicAddress(String literal) throws Exception {
        var host = name();
        var resolver = fixed(address(literal));
        var connector = unusedConnector();
        try (var proxy = start(host + ":443", resolver, connector);
             var client = new Socket("127.0.0.1", proxy.port())) {
            var status = WorkerEgressProxyTest.connect(client.getInputStream(), client, host + ":443");

            assertAll(
                    () -> assertEquals("HTTP/1.1 403 Forbidden", status, "the tunnel is refused"),
                    () -> assertEquals(AuditEvent.REASON_ADDRESS_NOT_PUBLIC, refusalReason(),
                            "the refusal names address_not_public"),
                    () -> assertEquals(List.of(host + ":443"), activity, "the requested name is recorded"),
                    () -> assertTrue(connected.isEmpty(), "no connection is opened"));
        }
        verify(resolver);
        verify(connector);
    }

    @ParameterizedTest(name = "{0} is a public control address")
    @ValueSource(strings = {PUBLIC_V4, PUBLIC_V6, "64:ff9b:1:808:8:800::"})
    @DisplayName("a name that resolves to a public address is admitted")
    void publicControl(String literal) throws Exception {
        var host = name();
        var resolver = fixed(address(literal));
        var connector = recording();
        try (var proxy = start(host + ":443", resolver, connector);
             var client = new Socket("127.0.0.1", proxy.port())) {
            var status = WorkerEgressProxyTest.connect(client.getInputStream(), client, host + ":443");

            assertAll(
                    () -> assertEquals("HTTP/1.1 200 Connection Established", status, "the tunnel is admitted"),
                    () -> assertEquals(List.of(address(literal)), connected,
                            "the tunnel opens to the checked address"));
        }
        verify(resolver);
        verify(connector);
    }

    @Test
    @DisplayName("a name that resolves public first and private after it connects to the checked address")
    void resolvesOnceAndConnectsChecked() throws Exception {
        var host = name();
        var calls = new AtomicInteger();
        WorkerEgressProxy.Resolver resolver = createMock(WorkerEgressProxy.Resolver.class);
        expect(resolver.resolve(host)).andAnswer(() -> calls.incrementAndGet() == 1
                ? List.of(address(PUBLIC_V4))
                : List.of(address("127.0.0.1"))).anyTimes();
        replay(resolver);
        var connector = recording();
        try (var proxy = start(host + ":443", resolver, connector);
             var client = new Socket("127.0.0.1", proxy.port())) {
            var status = WorkerEgressProxyTest.connect(client.getInputStream(), client, host + ":443");

            assertAll(
                    () -> assertEquals("HTTP/1.1 200 Connection Established", status, "the tunnel is admitted"),
                    () -> assertEquals(List.of(address(PUBLIC_V4)), connected,
                            "the tunnel opens to the checked address, not a second lookup"),
                    () -> assertEquals(1, calls.get(), "the name is resolved exactly once"));
        }
        verify(resolver);
        verify(connector);
    }

    @Test
    @DisplayName("an out-of-range dotted quad is no literal and is never resolved")
    void invalidDottedQuadIsNoLiteral() throws Exception {
        var resolver = unusedResolver();
        var connector = unusedConnector();
        try (var proxy = start(name() + ":443", resolver, connector);
             var client = new Socket("127.0.0.1", proxy.port())) {
            var status = WorkerEgressProxyTest.connect(client.getInputStream(), client, "999.1.1.1:443");

            assertAll(
                    () -> assertEquals("HTTP/1.1 403 Forbidden", status,
                            "a dotted quad outside the octet range names no endpoint"),
                    () -> assertEquals(AuditEvent.REASON_DESTINATION_NOT_ADMITTED, refusalReason(),
                            "the destination is not admitted"),
                    () -> assertTrue(activity.contains("999.1.1.1:443"),
                            "the requested text is the activity entry"));
        }
        verify(resolver);
        verify(connector);
    }

    @Test
    @DisplayName("an out-of-range dotted quad endpoint is no admitted destination")
    void invalidDottedQuadEndpointIsNotAdmitted() throws Exception {
        var resolver = unusedResolver();
        var connector = unusedConnector();
        try (var proxy = start("999.1.1.1:443", resolver, connector);
             var client = new Socket("127.0.0.1", proxy.port())) {
            var status = WorkerEgressProxyTest.connect(client.getInputStream(), client, "999.1.1.1:443");

            assertAll("the invalid endpoint is no destination",
                    () -> assertEquals("HTTP/1.1 403 Forbidden", status,
                            "an invalid literal endpoint never admits its text"),
                    () -> assertEquals(AuditEvent.REASON_DESTINATION_NOT_ADMITTED, refusalReason(),
                            "the destination is not admitted"));
        }
        verify(resolver);
        verify(connector);
    }

    @Test
    @DisplayName("a name that cannot be resolved is refused")
    void unresolvableName() throws Exception {
        var host = name();
        WorkerEgressProxy.Resolver resolver = createMock(WorkerEgressProxy.Resolver.class);
        expect(resolver.resolve(host)).andThrow(new UnknownHostException(host)).once();
        replay(resolver);
        var connector = unusedConnector();
        try (var proxy = start(host + ":443", resolver, connector);
             var client = new Socket("127.0.0.1", proxy.port())) {
            var status = WorkerEgressProxyTest.connect(client.getInputStream(), client, host + ":443");

            assertAll(
                    () -> assertEquals("HTTP/1.1 403 Forbidden", status, "the tunnel is refused"),
                    () -> assertEquals(AuditEvent.REASON_NAME_UNRESOLVABLE, refusalReason(),
                            "the refusal names name_unresolvable"));
        }
        verify(resolver);
        verify(connector);
    }

    @Test
    @DisplayName("a refused name is never resolved")
    void refusedNameIsNotResolved() throws Exception {
        var host = name();
        var resolver = unusedResolver();
        var connector = unusedConnector();
        try (var proxy = start(name() + ":443", resolver, connector);
             var client = new Socket("127.0.0.1", proxy.port())) {
            var status = WorkerEgressProxyTest.connect(client.getInputStream(), client, "refused." + host + ":443");

            assertAll(
                    () -> assertEquals("HTTP/1.1 403 Forbidden", status, "an unadmitted name is refused"),
                    () -> assertEquals(AuditEvent.REASON_DESTINATION_NOT_ADMITTED, refusalReason(),
                            "an unadmitted name is not admitted"));
        }
        verify(resolver);
        verify(connector);
    }

    private WorkerEgressProxy start(String endpoint, WorkerEgressProxy.Resolver resolver,
            WorkerEgressProxy.TunnelConnector connector) throws IOException {
        return WorkerEgressProxy.start(generation, List.of(endpoint), activity::add, audit::add, resolver, connector);
    }

    private String refusalReason() {
        return (String) audit.getFirst().details().get(AuditEvent.DETAIL_REASON);
    }

    /** @return a generated name below the reserved domain {@code test} */
    private static String name() {
        return Generators.letterStrings(1, 16).next().toLowerCase(Locale.ROOT) + ".test";
    }

    private static InetAddress address(String literal) throws UnknownHostException {
        return InetAddress.getByName(literal);
    }

    private static WorkerEgressProxy.Resolver fixed(InetAddress address) throws UnknownHostException {
        WorkerEgressProxy.Resolver resolver = createMock(WorkerEgressProxy.Resolver.class);
        expect(resolver.resolve(anyString())).andReturn(List.of(address)).once();
        replay(resolver);
        return resolver;
    }

    private static WorkerEgressProxy.Resolver unusedResolver() {
        WorkerEgressProxy.Resolver resolver = createMock(WorkerEgressProxy.Resolver.class);
        replay(resolver);
        return resolver;
    }

    private WorkerEgressProxy.TunnelConnector recording() throws IOException {
        WorkerEgressProxy.TunnelConnector connector = createMock(WorkerEgressProxy.TunnelConnector.class);
        connector.connect(anyObject(), anyObject(), anyInt());
        expectLastCall().andAnswer(() -> {
            var arguments = getCurrentArguments();
            connected.add((InetAddress) arguments[1]);
            return null;
        }).once();
        replay(connector);
        return connector;
    }

    private static WorkerEgressProxy.TunnelConnector unusedConnector() {
        WorkerEgressProxy.TunnelConnector connector = createMock(WorkerEgressProxy.TunnelConnector.class);
        replay(connector);
        return connector;
    }
}
