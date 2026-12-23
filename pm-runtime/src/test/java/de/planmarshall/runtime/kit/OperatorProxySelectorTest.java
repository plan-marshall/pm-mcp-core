/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.mockwebserver.EnableMockWebServer;
import de.cuioss.test.mockwebserver.URIBuilder;
import de.cuioss.test.mockwebserver.dispatcher.HttpMethodMapper;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcher;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcherElement;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import mockwebserver3.MockWebServer;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.testing.routing.Routing;

/**
 * The operator's proxy setting as the route of the kit's fetch (Credentials &amp; Enrolment § Outbound HTTPS Hardening:
 * the calls honour the operator's {@code proxy} setting and no other proxy source). The fixture server is the
 * operator's proxy and records what reaches it: with the selector installed as the JVM's default, as the composition
 * installs it, a fetch of an {@code https} source sends its {@code CONNECT} to the proxy and reaches nothing else, a
 * host of {@code no_proxy} is connected directly, and without the setting nothing reaches a proxy.
 */
@EnableMockWebServer
@EnableGeneratorController
@ModuleDispatcher
@DisplayName("Operator proxy selector")
class OperatorProxySelectorTest {

    private final Routing routing = new Routing();
    private MockWebServer proxy;
    private URI proxyAddress;
    private ProxySelector previous;

    @TempDir
    Path destination;

    ModuleDispatcherElement getModuleDispatcher() {
        return routing.dispatcher("/", HttpMethodMapper.GET);
    }

    @BeforeEach
    void start(MockWebServer mockWebServer, URIBuilder uriBuilder) {
        proxy = mockWebServer;
        var root = uriBuilder.build();
        proxyAddress = URI.create("http://" + root.getHost() + ":" + root.getPort());
        previous = ProxySelector.getDefault();
    }

    @AfterEach
    void restoreTheDefaultSelector() {
        ProxySelector.setDefault(previous);
    }

    private static String word() {
        return Generators.letterStrings(4, 16).next().toLowerCase(Locale.ROOT);
    }

    private static String digest() {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(word().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("SHA-256 is required", failure);
        }
    }

    private static int freePort() throws IOException {
        try (var socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            return socket.getLocalPort();
        }
    }

    private ArchiveFetcher.Result fetch(URI source) {
        return new ArchiveFetcher(SourceCredential.none())
                .fetch(new ArchiveFetcher.Source.Remote(source, digest(), 1024, Duration.ofSeconds(5)), destination);
    }

    private long entries() throws IOException {
        try (var stream = Files.list(destination)) {
            return stream.count();
        }
    }

    @Test
    @DisplayName("a fetch through the operator's proxy reaches only the proxy")
    void fetchReachesOnlyTheProxy() throws Exception {
        // The reserved top-level domain .invalid resolves nowhere: a request can only have gone to the proxy.
        var sourceHost = word() + ".invalid";
        ProxySelector.setDefault(OperatorProxySelector.of(proxyAddress, List.of()));

        var result = fetch(URI.create("https://" + sourceHost + "/" + word()));

        var tunnel = proxy.takeRequest(2, TimeUnit.SECONDS);
        assertNotNull(tunnel, "The proxy received the request of the fetch");
        assertAll("the fetch asked the proxy for a tunnel to the source and reached nothing else",
                () -> assertEquals("CONNECT", tunnel.getMethod(), "the proxy is asked for a tunnel"),
                () -> assertTrue(tunnel.getTarget().startsWith(sourceHost + ":443"),
                        "the tunnel names the source's host and port"),
                () -> assertEquals(1, proxy.getRequestCount(), "the proxy saw the one request"),
                () -> assertEquals(ArchiveFetchRefusal.UNREACHABLE,
                        assertInstanceOf(ArchiveFetcher.Result.Refused.class, result,
                                "the fixture opens no tunnel, so the fetch is refused").refusal(),
                        "a refused tunnel is unreachable"),
                () -> assertEquals(0, entries(), "nothing is left in the destination"));
    }

    @Test
    @DisplayName("a host of no_proxy is connected directly, and its matched control goes to the proxy")
    void noProxyHostIsConnectedDirectly() throws Exception {
        var source = URI.create("https://127.0.0.1:" + freePort() + "/" + word());

        ProxySelector.setDefault(OperatorProxySelector.of(proxyAddress, List.of("127.0.0.1")));
        var direct = fetch(source);
        var requestsWhenDirect = proxy.getRequestCount();
        ProxySelector.setDefault(OperatorProxySelector.of(proxyAddress, List.of()));
        var proxied = fetch(source);

        assertAll("only the host outside no_proxy reaches the proxy",
                () -> assertInstanceOf(ArchiveFetcher.Result.Refused.class, direct,
                        "the direct fetch finds no listener and is refused"),
                () -> assertEquals(0, requestsWhenDirect, "the no_proxy host did not reach the proxy"),
                () -> assertInstanceOf(ArchiveFetcher.Result.Refused.class, proxied,
                        "the proxied fetch gets no tunnel and is refused"),
                () -> assertEquals(1, proxy.getRequestCount(), "the same host without no_proxy reached the proxy"));
    }

    @Test
    @DisplayName("without the setting no system property makes a proxy, and its matched control does")
    void absentSettingReadsNoSystemProperty() {
        // The property names are the JVM's contract for its own default selector, which the setting replaces.
        var hostProperty = "https.proxyHost";
        var portProperty = "https.proxyPort";
        var previousHost = System.getProperty(hostProperty);
        var previousPort = System.getProperty(portProperty);
        var source = URI.create("https://" + word() + ".invalid/" + word());
        System.setProperty(hostProperty, proxyAddress.getHost());
        System.setProperty(portProperty, String.valueOf(proxyAddress.getPort()));
        try {
            ProxySelector.setDefault(OperatorProxySelector.of(null, List.of()));
            var direct = fetch(source);
            var requestsWithTheSelector = proxy.getRequestCount();
            ProxySelector.setDefault(previous);
            var throughTheProperty = fetch(source);

            assertAll("only the JVM's own selector follows the system property",
                    () -> assertInstanceOf(ArchiveFetcher.Result.Refused.class, direct,
                            "the direct fetch resolves no host and is refused"),
                    () -> assertEquals(0, requestsWithTheSelector, "the selector sent nothing to the proxy"),
                    () -> assertInstanceOf(ArchiveFetcher.Result.Refused.class, throughTheProperty,
                            "the control gets no tunnel and is refused"),
                    () -> assertEquals(1, proxy.getRequestCount(),
                            "the JVM's own selector reached the proxy"));
        } finally {
            restore(hostProperty, previousHost);
            restore(portProperty, previousPort);
        }
    }

    private static void restore(String property, @Nullable String previousValue) {
        if (previousValue == null) {
            System.clearProperty(property);
        } else {
            System.setProperty(property, previousValue);
        }
    }

    static Stream<Arguments> routes() {
        // The address shapes are the contract of the route: scheme, host and the no_proxy match.
        return Stream.of(
                Arguments.of("an https address", "https://source.example/kit", true),
                Arguments.of("an https address in another case", "HTTPS://Source.Example/kit", true),
                Arguments.of("a host of no_proxy", "https://direct.example/kit", false),
                Arguments.of("a host of no_proxy in another case", "https://DIRECT.example:8443/kit", false),
                Arguments.of("a host of no_proxy written with white space", "https://padded.example/kit", false),
                Arguments.of("an IPv6 host of no_proxy", "https://[::1]:8443/kit", false),
                Arguments.of("a subdomain of a no_proxy host", "https://sub.direct.example/kit", true),
                Arguments.of("a cleartext address", "http://source.example/kit", false),
                Arguments.of("a plain socket", "socket://source.example:443", false),
                Arguments.of("an address without a host", "https:///kit", false));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("routes")
    @DisplayName("only an https address outside no_proxy takes the operator's proxy")
    void routeFollowsTheSetting(String name, String address, boolean proxied) {
        var selector = OperatorProxySelector.of(URI.create("http://proxy.example:3128/"),
                List.of("Direct.Example", "[::1]", " padded.example "));

        var selected = selector.select(URI.create(address));

        var expected = proxied
                ? List.of(new Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved("proxy.example", 3128)))
                : List.of(Proxy.NO_PROXY);
        assertEquals(expected, selected, "The route follows the operator's setting");
    }

    @Test
    @DisplayName("a proxy address without a port uses port 80, and a failed connection changes no route")
    void defaultPortAndNoFallback() {
        // The reserved example names are the fixture: no request is sent to them.
        var selector = OperatorProxySelector.of(URI.create("http://proxy.example"), List.of());
        var source = URI.create("https://source.example/kit");
        var route = List.of(new Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved("proxy.example", 80)));

        var before = selector.select(source);
        selector.connectFailed(source, route.getFirst().address(), new IOException(word()));

        assertAll("the one route stays the route",
                () -> assertEquals(route, before, "a proxy without a port is reached on port 80"),
                () -> assertEquals(route, selector.select(source), "a failed connection leaves the route"));
    }

    static Stream<Arguments> addressesThatAreNoProxy() {
        // The shapes are the contract: the JDK client speaks cleartext CONNECT to a proxy, and the setting carries
        // no credential, path, query or fragment.
        return Stream.of(
                Arguments.of("a proxy reached over TLS", "https://proxy.example:3128"),
                Arguments.of("a proxy of another protocol", "socks://proxy.example:1080"),
                Arguments.of("a proxy over TLS with user information", "https://%s:%s@proxy.example:3128"),
                Arguments.of("user information", "http://%s:%s@proxy.example:3128"),
                Arguments.of("a registry-based authority", "http://%s:%s@proxy_host"),
                Arguments.of("a path", "http://proxy.example:3128/%s/%s"),
                Arguments.of("a query", "http://proxy.example:3128?%s=%s"),
                Arguments.of("a fragment", "http://proxy.example:3128#%s%s"),
                Arguments.of("the port 0", "http://proxy.example:0"),
                Arguments.of("a port above the largest one", "http://proxy.example:65536"),
                Arguments.of("another scheme", "socks://proxy.example:1080/#%s%s"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("addressesThatAreNoProxy")
    @DisplayName("a proxy address of another shape is refused with a message that names scheme and host only")
    void otherShapesAreRefused(String shape, String template) {
        var first = "U" + Generators.letterStrings(12, 16).next();
        var second = "P" + Generators.letterStrings(12, 16).next();
        var address = URI.create(template.formatted(first, second));
        List<String> noProxy = List.of();

        var refusal = assertThrows(IllegalArgumentException.class, () -> OperatorProxySelector.of(address, noProxy),
                "A proxy address of another shape is refused");

        assertAll("the refusal repeats nothing the address carries beside scheme and host",
                () -> assertFalse(refusal.getMessage().contains(first), "the message omits the first part"),
                () -> assertFalse(refusal.getMessage().contains(second), "the message omits the second part"),
                () -> assertTrue(refusal.getMessage().contains(address.getScheme()),
                        "the message names the address's scheme"));
    }

    @Test
    @DisplayName("an IPv6 proxy address is taken without its brackets, and a null address is refused")
    void ipv6ProxyAndNullAddress() {
        // The loopback literal and the largest port are the fixture: no request is sent to them.
        var selector = OperatorProxySelector.of(URI.create("http://[::1]:65535"), List.of());

        var selected = selector.select(URI.create("https://source.example/kit"));

        assertAll("the selector normalises its proxy and keeps the contract of its type",
                () -> assertEquals(
                        List.of(new Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved("::1", 65_535))),
                        selected, "the IPv6 proxy host carries no brackets"),
                () -> assertThrows(IllegalArgumentException.class, () -> selector.select(null),
                        "A null address is refused as the contract asks"));
    }

    @Test
    @DisplayName("the proxy address is not resolved when the selector is made")
    void proxyAddressStaysUnresolved() {
        var selector = OperatorProxySelector.of(URI.create("http://" + word() + ".invalid:3128"), List.of());

        var address = (InetSocketAddress) selector.select(URI.create("https://source.example/kit")).getFirst()
                .address();

        assertAll("making the selector looks up no name",
                () -> assertTrue(address.isUnresolved(), "the proxy address is unresolved"),
                () -> assertNull(address.getAddress(), "no address was looked up for the proxy"));
    }
}
