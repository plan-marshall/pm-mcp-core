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

    @Test
    @DisplayName("an IPv4-compatible address is refused and its public control is admitted")
    void ipv4CompatibleAddress() throws Exception {
        var refused = statusFor("::10.0.0.1");
        var admitted = statusFor("::93.184.216.34");

        assertAll("The IPv4-compatible class needs its own vector and control",
                () -> assertEquals("HTTP/1.1 403 Forbidden", refused, "the private IPv4 tail is refused"),
                () -> assertEquals(AuditEvent.REASON_ADDRESS_NOT_PUBLIC, refusalReason(),
                        "the refusal names address_not_public"),
                () -> assertEquals("HTTP/1.1 200 Connection Established", admitted,
                        "the public IPv4 tail is admitted"));
    }

    @Test
    @DisplayName("a NAT64 address with a public IPv4 tail is admitted")
    void nat64PublicControl() throws Exception {
        assertEquals("HTTP/1.1 200 Connection Established", statusFor("64:ff9b::93.184.216.34"),
                "the NAT64 public control is admitted");
    }

    @Test
    @DisplayName("a 6to4 address with a public IPv4 tail is admitted")
    void sixToFourPublicControl() throws Exception {
        assertEquals("HTTP/1.1 200 Connection Established", statusFor("2002:5db8:d822::"),
                "the 6to4 public control is admitted");
    }

    @Test
    @DisplayName("a Teredo client whose inverted reading is private is refused")
    void teredoClientReadsInverted() throws Exception {
        var stale = statusFor("2001:0:4136:e378:8000:63bf:f5ff:fffe");
        var distinguishing = statusFor("2001:0:4136:e378:8000:63bf:53ef:fffe");

        assertAll("The Teredo client address is read inverted",
                () -> assertEquals("HTTP/1.1 403 Forbidden", stale,
                        "the inverted 10.0.0.1 is refused"),
                () -> assertEquals("HTTP/1.1 403 Forbidden", distinguishing,
                        "the inverted 172.16.0.1 is refused over 83.239.255.254"));
    }

    @Test
    @DisplayName("an IPv6 multicast address is refused")
    void multicastIsNotPublic() throws Exception {
        assertEquals("HTTP/1.1 403 Forbidden", statusFor("ff02::1"), "IPv6 multicast is not public");
    }

    @ParameterizedTest(name = "{0} is a public control at the edge")
    @ValueSource(strings = {"172.15.0.1", "172.32.0.1", "100.63.0.1", "100.128.0.1", "169.253.0.1"})
    @DisplayName("a public control just outside each private range is admitted")
    void cidrEdgesOutside(String literal) throws Exception {
        assertEquals("HTTP/1.1 200 Connection Established", statusFor(literal),
                "an address outside the private range is admitted");
    }

    @ParameterizedTest(name = "{0} is refused at the edge")
    @ValueSource(strings = {"172.16.0.1", "172.31.0.1", "100.64.0.1", "100.127.0.1", "169.254.0.1"})
    @DisplayName("an address at each private range's edge is refused")
    void cidrEdgesInside(String literal) throws Exception {
        assertEquals("HTTP/1.1 403 Forbidden", statusFor(literal), "an address inside the range is refused");
    }

    @Test
    @DisplayName("a profile with a private literal endpoint refuses it and never connects")
    void privateLiteralEndpoint() throws Exception {
        var resolver = unusedResolver();
        var connector = unusedConnector();
        try (var proxy = WorkerEgressProxy.start(generation,
                     List.of("10.0.0.1:443", "[2001:db8::1]:443"), activity::add, audit::add, resolver, connector);
             var client = new Socket("127.0.0.1", proxy.port())) {
            var status = WorkerEgressProxyTest.connect(client.getInputStream(), client, "10.0.0.1:443");

            assertAll("A private literal endpoint is refused without a connector",
                    () -> assertEquals("HTTP/1.1 403 Forbidden", status, "the private literal is refused"),
                    () -> assertEquals(AuditEvent.REASON_ADDRESS_NOT_PUBLIC, refusalReason(),
                            "the refusal names address_not_public"));
        }
        verify(resolver);
        verify(connector);
    }

    @Test
    @DisplayName("the connector is handed the checked address, never a resolution of its name")
    void connectorIsHandedTheCheckedAddress() throws Exception {
        var host = name();
        var checked = InetAddress.getByAddress(host, address(PUBLIC_V4).getAddress());
        var resolver = fixed(checked);
        var connector = recording();
        try (var proxy = start(host + ":443", resolver, connector);
             var client = new Socket("127.0.0.1", proxy.port())) {
            var status = WorkerEgressProxyTest.connect(client.getInputStream(), client, host + ":443");

            assertAll("The checked instance is the one the connector receives",
                    () -> assertEquals("HTTP/1.1 200 Connection Established", status, "the name is admitted"),
                    () -> assertEquals(List.of(checked), connected, "the checked address is handed on"),
                    () -> assertEquals(host, connected.getFirst().getHostName(),
                            "the connector sees the resolver's name, not a second lookup"));
        }
        verify(resolver);
        verify(connector);
    }

    @Test
    @DisplayName("a name with a public and a private answer is refused in either order")
    void twoAnswersInEitherOrder() throws Exception {
        var first = statusFor(List.of(address(PUBLIC_V4), address("127.0.0.1")));
        var second = statusFor(List.of(address("127.0.0.1"), address(PUBLIC_V4)));

        assertAll("Every answer of one resolution is checked",
                () -> assertEquals("HTTP/1.1 403 Forbidden", first, "a private answer after a public one refuses"),
                () -> assertEquals("HTTP/1.1 403 Forbidden", second, "a private answer before a public one refuses"));
    }

    @ParameterizedTest(name = "{0} is no IPv6 literal and never reaches a resolver")
    @ValueSource(strings = {"a:b.attacker.example:443", "a:b.attacker.example.com:443", "fe80::1%eth0:443",
            "2001:::1:443", "[32.1.72.96::]:443", "[2001:4860::256.0.1.1]:443"})
    @DisplayName("a colon text that is no IPv6 literal is refused without a name lookup")
    void colonTextIsNoLiteral(String requested) throws Exception {
        var resolver = unusedResolver();
        var connector = unusedConnector();
        RecordingResolverProvider.clear();
        try (var proxy = start(requested, resolver, connector);
             var client = new Socket("127.0.0.1", proxy.port())) {
            var status = WorkerEgressProxyTest.connect(client.getInputStream(), client, requested);

            assertAll("A colon text that is no literal is refused before any lookup",
                    () -> assertEquals("HTTP/1.1 403 Forbidden", status, "the colon text is refused"),
                    () -> assertEquals(AuditEvent.REASON_DESTINATION_NOT_ADMITTED, refusalReason(),
                            "the refusal names destination_not_admitted"),
                    () -> assertEquals(List.of(), RecordingResolverProvider.lookups(),
                            "the system resolver is never asked"));
        }
        verify(resolver);
        verify(connector);
    }

    @ParameterizedTest(name = "{0} is a valid IPv6 literal")
    @ValueSource(strings = {"[2001:db8::1]:443", "[2001:0db8:0:0:0:0:0:1]:443", "[64:ff9b::5db8:d822]:443"})
    @DisplayName("a valid IPv6 literal is still parsed and still checked")
    void validLiteralStillParsed(String requested) throws Exception {
        var resolver = unusedResolver();
        var connector = (WorkerEgressProxy.TunnelConnector) (socket, address, port) -> connected.add(address);
        RecordingResolverProvider.clear();
        try (var proxy = WorkerEgressProxy.start(generation, List.of(requested), activity::add, audit::add,
                     resolver, connector);
             var client = new Socket("127.0.0.1", proxy.port())) {
            var status = WorkerEgressProxyTest.connect(client.getInputStream(), client, requested);

            assertAll("The literal is an address, not a name",
                    () -> assertEquals("HTTP/1.1 200 Connection Established", status,
                            "the public literal is admitted"),
                    () -> assertEquals(List.of(), RecordingResolverProvider.lookups(),
                            "a literal needs no resolver"),
                    () -> assertEquals(1, connected.size(), "the checked literal is connected"));
        }
        verify(resolver);
    }

    @Test
    @DisplayName("a colon text that is no literal reaches no platform lookup on this JDK")
    void colonTextReachesNoPlatformLookup() throws Exception {
        RecordingResolverProvider.clear();
        try {
            InetAddress.getByName("a:b.attacker.example");
        } catch (UnknownHostException _) {
            // the lookup is what is observed, not its answer
        }
        var colon = RecordingResolverProvider.lookups();
        RecordingResolverProvider.clear();
        try {
            InetAddress.getByName(name());
        } catch (UnknownHostException _) {
            // the lookup is what is observed, not its answer
        }

        assertAll("The observed JDK resolves a colon text as no name",
                () -> assertEquals(List.of(), colon, "the colon text is never looked up"),
                () -> assertEquals(1, RecordingResolverProvider.lookups().size(),
                        "a plain name is looked up"));
    }

    private String statusFor(String literal) throws Exception {
        var host = name();
        var resolver = fixed(address(literal));
        var connector = (WorkerEgressProxy.TunnelConnector) (socket, address, port) -> connected.add(address);
        try (var proxy = start(host + ":443", resolver, connector);
             var client = new Socket("127.0.0.1", proxy.port())) {
            var status = WorkerEgressProxyTest.connect(client.getInputStream(), client, host + ":443");
            verify(resolver);
            return status;
        }
    }

    private String statusFor(List<InetAddress> answers) throws Exception {
        var host = name();
        WorkerEgressProxy.Resolver resolver = createMock(WorkerEgressProxy.Resolver.class);
        expect(resolver.resolve(host)).andReturn(answers).once();
        replay(resolver);
        var connector = (WorkerEgressProxy.TunnelConnector) (socket, address, port) -> connected.add(address);
        try (var proxy = start(host + ":443", resolver, connector);
             var client = new Socket("127.0.0.1", proxy.port())) {
            var status = WorkerEgressProxyTest.connect(client.getInputStream(), client, host + ":443");
            verify(resolver);
            assertTrue(connected.isEmpty(), "a refused address opens no connection");
            return status;
        }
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
