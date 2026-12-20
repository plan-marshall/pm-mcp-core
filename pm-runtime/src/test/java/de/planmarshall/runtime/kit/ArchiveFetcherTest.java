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
import static org.junit.jupiter.api.Assertions.assertNull;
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
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLContext;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.testing.routing.Routing;

/**
 * The archive download (Kits § Intake, Credentials &amp; Enrolment § The Kit's Fetches): a bounded download over HTTPS,
 * checked against its SHA-256, moved into place only after the digest check, leaving nothing behind on a refusal, and
 * sending nothing about the machine beyond the request.
 */
@EnableMockWebServer(useHttps = true)
@EnableGeneratorController
@ModuleDispatcher
@DisplayName("Archive fetcher")
class ArchiveFetcherTest {

    private final Routing routing = new Routing();
    private MockWebServer server;
    private URI root;
    private SSLContext sslContext;
    private ArchiveFetcher fetcher;

    @TempDir
    Path destination;

    ModuleDispatcherElement getModuleDispatcher() {
        return routing.dispatcher("/", HttpMethodMapper.GET);
    }

    @BeforeEach
    void start(MockWebServer mockWebServer, URIBuilder uriBuilder, SSLContext context) {
        server = mockWebServer;
        root = uriBuilder.build().resolve("/");
        sslContext = context;
        fetcher = new ArchiveFetcher(SourceCredential.none(), sslContext);
    }

    private static String word() {
        return Generators.letterStrings(4, 16).next();
    }

    private static String digest(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("SHA-256 is required", failure);
        }
    }

    private static ArchiveFetcher.Source.Remote remote(URI url, String expected, long maxBytes, Duration timeBound) {
        return new ArchiveFetcher.Source.Remote(url, expected, maxBytes, timeBound);
    }

    private Path[] entries() throws IOException {
        try (var stream = Files.list(destination)) {
            return stream.toArray(Path[]::new);
        }
    }

    private static Optional<String> header(RecordedRequest request, String name) {
        for (var headerName : request.getHeaders().names()) {
            if (headerName.equalsIgnoreCase(name)) {
                var values = request.getHeaders().values(headerName);
                return values.isEmpty() ? Optional.empty() : Optional.of(values.get(0));
            }
        }
        return Optional.empty();
    }

    private void assertRefused(ArchiveFetcher.Result result, ArchiveFetchRefusal expected) {
        var refused = assertInstanceOf(ArchiveFetcher.Result.Refused.class, result,
                "the download ends in a refusal");
        assertAll("the download is refused and leaves nothing behind",
                () -> assertEquals(expected, refused.refusal(), "the refusal is the expected typed refusal"),
                () -> assertEquals(0, entries().length, "the destination directory stays empty"));
    }

    @Test
    @DisplayName("a matching digest downloads the bytes and returns their location")
    void matchingDigestDownloads() throws Exception {
        var path = "/" + word();
        var content = word() + "-" + word();
        routing.on("GET", path, Routing.response(200, content, Map.of()));
        var url = root.resolve(path);

        var result = fetcher.fetch(remote(url, digest(content.getBytes(StandardCharsets.UTF_8)), 1024,
                Duration.ofSeconds(5)), destination);

        var fetched = assertInstanceOf(ArchiveFetcher.Result.Fetched.class, result,
                "the download succeeds with its location");
        assertAll("the archive is fetched and placed in the destination",
                () -> assertEquals(content, Files.readString(fetched.location()),
                        "the placed bytes are the response body"),
                () -> assertEquals(fetched.location().getParent(), destination, "the placed file lies in the destination directory"),
                () -> assertEquals(1, entries().length, "only the placed archive remains"));
    }

    @Test
    @DisplayName("an invalid source URL is refused unreachable without a request")
    void invalidSourceUrlRefused() {
        var url = URI.create("http://127.0.0.1/" + word());

        var result = fetcher.fetch(remote(url, digest(word().getBytes(StandardCharsets.UTF_8)), 1024,
                Duration.ofSeconds(2)), destination);

        var refused = assertInstanceOf(ArchiveFetcher.Result.Refused.class, result, "the fetch is refused");
        assertAll("an invalid URL is refused before any request",
                () -> assertEquals(ArchiveFetchRefusal.UNREACHABLE, refused.refusal(),
                        "an invalid URL is unreachable"),
                () -> assertEquals(0, routing.requests().size(), "the fixture server saw no request"));
    }

    @Test
    @DisplayName("a missing local source is refused unreachable without a request")
    void missingLocalSourceRefused() {
        var missing = destination.resolve(word());

        var result = fetcher.fetch(new ArchiveFetcher.Source.Local(missing), destination);

        var refused = assertInstanceOf(ArchiveFetcher.Result.Refused.class, result, "the fetch is refused");
        assertAll("a missing local path is refused before any request",
                () -> assertEquals(ArchiveFetchRefusal.UNREACHABLE, refused.refusal(),
                        "a missing local path is unreachable"),
                () -> assertEquals(0, routing.requests().size(), "the fixture server saw no request"));
    }

    @Test
    @DisplayName("the request line, headers and absent body tell nothing about the machine")
    void requestCarriesNothingAboutTheMachine() throws Exception {
        var path = "/" + word();
        var content = word();
        routing.on("GET", path, Routing.response(200, content, Map.of()));
        var url = root.resolve(path);

        var result = fetcher.fetch(remote(url, digest(content.getBytes(StandardCharsets.UTF_8)), 1024,
                Duration.ofSeconds(5)), destination);

        var recorded = server.takeRequest(2, TimeUnit.SECONDS);
        assertInstanceOf(ArchiveFetcher.Result.Fetched.class, result, "the download succeeds");
        var headerNames = recorded.getHeaders().names().stream()
                .map(name -> name.toLowerCase(Locale.ROOT)).toList();
        var allowedHeaderNames = Set.of(":authority", ":scheme", "user-agent", "host", "connection");
        assertAll("the request carries only what the transfer needs",
                () -> assertEquals("GET", recorded.getMethod(), "the request is a GET"),
                () -> assertEquals(path, recorded.getTarget(), "the request targets the source path"),
                () -> assertEquals(Optional.of(ArchiveFetcher.USER_AGENT), header(recorded, "User-Agent"),
                        "the User-Agent is the compiled client name"),
                () -> assertFalse(header(recorded, "User-Agent").orElse("").contains(root.getHost()),
                        "the User-Agent names no host fact"),
                () -> assertTrue(allowedHeaderNames.containsAll(headerNames),
                        "the request carries no other header name"),
                () -> assertNull(recorded.getBody(), "the request carries no body"),
                () -> assertTrue(header(recorded, "Authorization").isEmpty(),
                        "the request carries no credential"));
    }

    @Test
    @DisplayName("a differing digest is refused digest_mismatch and leaves nothing behind")
    void digestMismatchLeavesNothingBehind() throws Exception {
        var path = "/" + word();
        var content = word();
        routing.on("GET", path, Routing.response(200, content, Map.of()));
        var wrong = digest(word().getBytes(StandardCharsets.UTF_8));

        var result = fetcher.fetch(remote(root.resolve(path), wrong, 1024, Duration.ofSeconds(5)), destination);

        assertRefused(result, ArchiveFetchRefusal.DIGEST_MISMATCH);
        assertEquals("digest_mismatch", ArchiveFetchRefusal.DIGEST_MISMATCH.code(),
                "the refusal code is digest_mismatch");
    }

    @Test
    @DisplayName("a body larger than the size bound is refused too_large and leaves nothing behind")
    void tooLargeLeavesNothingBehind() throws Exception {
        var path = "/" + word();
        var content = word() + word() + word();
        routing.on("GET", path, Routing.response(200, content, Map.of()));

        var result = fetcher.fetch(remote(root.resolve(path), digest(content.getBytes(StandardCharsets.UTF_8)), 3,
                Duration.ofSeconds(5)), destination);

        assertRefused(result, ArchiveFetchRefusal.TOO_LARGE);
        assertEquals("too_large", ArchiveFetchRefusal.TOO_LARGE.code(), "the refusal code is too_large");
    }

    @Test
    @DisplayName("a transfer beyond the time bound is refused timed_out and leaves nothing behind")
    void timedOutLeavesNothingBehind() throws Exception {
        var path = "/" + word();
        var content = word();
        routing.on("GET", path, new MockResponse.Builder().code(200).body(content)
                .headersDelay(2, TimeUnit.SECONDS).build());

        var result = fetcher.fetch(remote(root.resolve(path), digest(content.getBytes(StandardCharsets.UTF_8)), 1024,
                Duration.ofMillis(300)), destination);

        assertRefused(result, ArchiveFetchRefusal.TIMED_OUT);
        assertEquals("timed_out", ArchiveFetchRefusal.TIMED_OUT.code(), "the refusal code is timed_out");
    }

    @Test
    @DisplayName("a body streamed beyond the time bound is refused timed_out and leaves nothing behind")
    void bodyTimedOutLeavesNothingBehind() throws Exception {
        var path = "/" + word();
        var content = word();
        routing.on("GET", path, new MockResponse.Builder().code(200).body(content)
                .bodyDelay(2, TimeUnit.SECONDS).build());

        var result = fetcher.fetch(remote(root.resolve(path), digest(content.getBytes(StandardCharsets.UTF_8)), 1024,
                Duration.ofMillis(300)), destination);

        assertRefused(result, ArchiveFetchRefusal.TIMED_OUT);
        assertEquals("timed_out", ArchiveFetchRefusal.TIMED_OUT.code(), "the refusal code is timed_out");
    }

    @Test
    @DisplayName("a redirect to a non-HTTPS URL is refused redirect_refused and leaves nothing behind")
    void redirectToCleartextRefused() throws Exception {
        var path = "/" + word();
        var content = word();
        routing.on("GET", path, Routing.response(302, "", Map.of("Location", "http://127.0.0.1:1/cleartext")));

        var result = fetcher.fetch(remote(root.resolve(path), digest(content.getBytes(StandardCharsets.UTF_8)), 1024,
                Duration.ofSeconds(5)), destination);

        assertRefused(result, ArchiveFetchRefusal.REDIRECT_REFUSED);
        assertEquals("redirect_refused", ArchiveFetchRefusal.REDIRECT_REFUSED.code(),
                "the refusal code is redirect_refused");
    }

    @Test
    @DisplayName("a connection failure is refused unreachable and leaves nothing behind")
    void connectionFailureLeavesNothingBehind() throws Exception {
        var port = freePort();
        var url = URI.create("https://127.0.0.1:" + port + "/" + word());

        var result = fetcher.fetch(remote(url, digest(word().getBytes(StandardCharsets.UTF_8)), 1024,
                Duration.ofSeconds(2)), destination);

        assertRefused(result, ArchiveFetchRefusal.UNREACHABLE);
        assertEquals("unreachable", ArchiveFetchRefusal.UNREACHABLE.code(), "the refusal code is unreachable");
    }

    @Test
    @DisplayName("a local directory and a checkout path are read in place without a request")
    void localPathsReadInPlace() throws Exception {
        var localDirectory = Files.createDirectory(destination.resolve(word()));
        var checkoutPath = Files.createDirectory(destination.resolve(word()));

        var fromDirectory = fetcher.fetch(new ArchiveFetcher.Source.Local(localDirectory), destination);
        var fromCheckout = fetcher.fetch(new ArchiveFetcher.Source.Local(checkoutPath), destination);

        assertAll("local sources are read in place without any request",
                () -> assertEquals(localDirectory,
                        assertInstanceOf(ArchiveFetcher.Result.Fetched.class, fromDirectory,
                                "the local directory is read in place").location(),
                        "the directory location is returned as given"),
                () -> assertEquals(checkoutPath,
                        assertInstanceOf(ArchiveFetcher.Result.Fetched.class, fromCheckout,
                                "the checkout path is read in place").location(),
                        "the checkout path is returned as given"),
                () -> assertTrue(routing.requests().isEmpty(), "no request reached the fixture server"),
                () -> assertEquals(0, server.getRequestCount(), "the mock server saw no request"));
    }

    private static int freePort() throws IOException {
        try (var socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            return socket.getLocalPort();
        }
    }
}
