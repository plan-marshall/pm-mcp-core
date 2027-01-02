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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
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
import java.net.ServerSocket;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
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

import de.planmarshall.core.testing.routing.Routing;
import de.planmarshall.runtime.credentials.CredentialAccount;
import de.planmarshall.runtime.credentials.SecretStore;
import de.planmarshall.runtime.credentials.SecretStoreException;

/**
 * The lookup of a newer release of an item's source on {@code kit check} (Kits § The Machine Registry, <em>Check</em>;
 * Credentials &amp; Enrolment § The Kit's Fetches): read-only, one request to the source's host with a same-origin
 * redirect followed at most once and no request to another host (a cross-origin redirect is refused), with the age of the
 * recorded pin; a failed lookup is {@code unreachable} or {@code malformed_response}, never "no newer release"; and the
 * credential rule of the source's origin applies unchanged.
 */
@EnableMockWebServer(useHttps = true)
@EnableGeneratorController
@ModuleDispatcher
@DisplayName("Release lookup")
class ReleaseLookupTest {

    private final Routing routing = new Routing();
    private MockWebServer server;
    private URI root;
    private SSLContext sslContext;
    private Instant now;
    private Clock clock;

    ModuleDispatcherElement getModuleDispatcher() {
        return routing.dispatcher("/", HttpMethodMapper.GET);
    }

    @BeforeEach
    void start(MockWebServer mockWebServer, URIBuilder uriBuilder, SSLContext context) {
        server = mockWebServer;
        root = uriBuilder.build().resolve("/");
        sslContext = context;
        now = Instant.ofEpochSecond(Generators.longs(1_800_000_000L, 1_900_000_000L).next());
        clock = Clock.fixed(now, ZoneOffset.UTC);
    }

    private static String word() {
        return Generators.letterStrings(3, 10).next();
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

    private ReleaseLookup lookup() {
        return new ReleaseLookup(SourceCredential.none(), sslContext, clock);
    }

    private ReleaseLookup.Request request(String path, Instant recordedAt) {
        return new ReleaseLookup.Request(root.resolve(path), recordedAt, root);
    }

    /** The release document: the member names are the contract, the release and its instant are generated. */
    private static String document(String latest, Instant published) {
        return "{\"latest_release\":\"" + latest + "\",\"published\":\"" + published + "\"}";
    }

    /** A release document with the optional pin member, whose names are the wire contract. */
    private static String documentWithPin(String latest, Instant published, String pinUrl, String sha256) {
        return "{\"latest_release\":\"" + latest + "\",\"published\":\"" + published + "\",\"pin\":{\"url\":\""
                + pinUrl + "\",\"sha256\":\"" + sha256 + "\"}}";
    }

    private static int freePort() throws IOException {
        try (var socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            return socket.getLocalPort();
        }
    }

    @Test
    @DisplayName("the public constructor and request validation behave")
    void publicConstructorAndRequestValidation() {
        var url = root.resolve("/" + word());
        var lookup = new ReleaseLookup(SourceCredential.none());

        var result = lookup.lookup(new ReleaseLookup.Request(URI.create("http://127.0.0.1/" + word()), now,
                URI.create("http://127.0.0.1/")));

        assertAll("the public constructor and request validate their inputs",
                () -> assertEquals(ReleaseLookup.UNREACHABLE,
                        ((ReleaseLookup.Result.Failed) result).reasonCode(),
                        "the public constructor builds a working lookup"),
                () -> assertThrows(NullPointerException.class,
                        () -> new ReleaseLookup.Request(url, null, url),
                        "A request without its pin's time is refused"));
    }

    @Test
    @DisplayName("a failing credential store fails the lookup without a request")
    void failingCredentialStoreFailsTheLookup() {
        var path = "/" + word();
        var latest = word();
        routing.on("GET", path, Routing.json(200, document(latest, now)));
        var account = CredentialAccount.global("kit-" + word());
        SecretStore store = createMock(SecretStore.class);
        expect(store.get(account)).andThrow(
                new SecretStoreException(SecretStoreException.Reason.FAILED, "store failed"));
        replay(store);
        var failing = new ReleaseLookup(
                new SourceCredential(store, List.of(new SourceCredential.Entry(root, account))),
                sslContext, clock);

        var result = failing.lookup(request(path, now.minus(Duration.ofDays(2))));

        var failed = assertInstanceOf(ReleaseLookup.Result.Failed.class, result,
                "the lookup ends as a failure");
        assertAll("a failing store is no host without an entry: nothing is sent",
                () -> assertEquals(ReleaseLookup.UNREACHABLE, failed.reasonCode(),
                        "a failing store is reported unreachable"),
                // The reason code is the contract of the credential store's failure.
                () -> assertTrue(failed.detail().contains("credential_store_failed"),
                        "the detail names the store's reason code"),
                () -> assertEquals(0, routing.requests().size(), "the fixture server saw no request"));
        verify(store);
    }

    @Test
    @DisplayName("a newer release is reported with the age of the recorded pin, in one request")
    void newerReleaseWithPinAge() throws Exception {
        var path = "/" + word();
        var latest = word();
        var age = Duration.ofDays(Generators.integers(1, 30).next());
        routing.on("GET", path, Routing.json(200, document(latest, now.minus(age).plusSeconds(1))));

        var result = lookup().lookup(request(path, now.minus(age)));

        var newer = assertInstanceOf(ReleaseLookup.Result.Newer.class, result, "a newer release is reported");
        var sent = server.takeRequest(2, TimeUnit.SECONDS);
        var names = sent.getHeaders().names().stream().map(name -> name.toLowerCase(Locale.ROOT)).toList();
        assertAll("the lookup reports the newer release and the pin's age",
                () -> assertEquals(latest, newer.release(), "the reported release is the source's latest"),
                () -> assertEquals(age, newer.recordedPinAge(), "the age is measured from the recorded pin"),
                () -> assertEquals(1, routing.requests().size(), "the lookup makes exactly one request"),
                () -> assertEquals(1, server.getRequestCount(), "the fixture server saw one request"),
                () -> assertEquals("GET", sent.getMethod(), "the lookup is a GET request"),
                () -> assertEquals(path, sent.getTarget(), "the lookup targets the source path"),
                () -> assertEquals(Optional.of(ReleaseLookup.USER_AGENT), header(sent, "User-Agent"),
                        "the User-Agent is the compiled client name"),
                () -> assertTrue(Set.of(":authority", ":scheme", "user-agent", "host", "connection")
                                .containsAll(names),
                        "the lookup carries no other header name"),
                () -> assertNull(sent.getBody(), "the lookup carries no body"),
                () -> assertTrue(header(sent, "Authorization").isEmpty(),
                        "the lookup carries no credential"),
                () -> assertTrue(newer.pinValue().isEmpty(), "a release without a pin carries none"));
    }

    @Test
    @DisplayName("a newer release carries the pin whose address lies on the source's host")
    void newerReleaseWithPinOnTheSourceHost() {
        var path = "/" + word();
        var age = Duration.ofDays(Generators.integers(1, 30).next());
        var pinUrl = root.resolve("/" + word() + ".zip");
        var sha = KitItemFixtures.digest();
        routing.on("GET", path, Routing.json(200,
                documentWithPin(word(), now.minus(age).plusSeconds(1), pinUrl.toString(), sha)));

        var result = lookup().lookup(request(path, now.minus(age)));

        var newer = assertInstanceOf(ReleaseLookup.Result.Newer.class, result, "a newer release is reported");
        assertAll(
                () -> assertEquals(new ReleaseLookup.Pin(pinUrl, sha), newer.pinValue().orElseThrow(),
                        "the pin is reported as the release names it"),
                () -> assertEquals(age, newer.recordedPinAge(), "the age is measured from the recorded pin"));
    }

    @Test
    @DisplayName("a pin on another host, no HTTPS address or no SHA-256 is malformed_response")
    void malformedPinIsMalformedResponse() {
        var host = root.getHost();
        var sha = KitItemFixtures.digest();
        var otherPort = root.getPort() == -1 ? 8443 : root.getPort() + 1;
        var cases = List.of(
                documentWithPin(word(), now.plus(Duration.ofDays(1)),
                        "https://" + word() + ".example/other.zip", sha),
                documentWithPin(word(), now.plus(Duration.ofDays(1)), "http://" + host + "/other.zip", sha),
                documentWithPin(word(), now.plus(Duration.ofDays(1)), root.resolve("/other.zip").toString(), "abc"),
                documentWithPin(word(), now.plus(Duration.ofDays(1)),
                        "https://" + host + ":" + otherPort + "/other.zip", sha),
                documentWithPin(word(), now.minus(Duration.ofDays(1)),
                        "https://" + word() + ".example/other.zip", sha),
                "{\"latest_release\":\"" + word() + "\",\"published\":\"" + now.plus(Duration.ofDays(1))
                        + "\",\"pin\":null}");

        for (var document : cases) {
            var path = "/" + word();
            routing.on("GET", path, Routing.json(200, document));
            var result = lookup().lookup(request(path, now));
            assertAll("a malformed pin",
                    () -> assertEquals(ReleaseLookup.MALFORMED_RESPONSE,
                            assertInstanceOf(ReleaseLookup.Result.Failed.class, result,
                                    "the lookup failed for the malformed pin")
                                    .reasonCode(),
                            "a malformed pin is malformed_response"));
        }
    }

    @Test
    @DisplayName("an older or renamed latest release, published before the pin, reports no newer release")
    void releasePublishedBeforeThePinIsNoNewerRelease() {
        var path = "/" + word();
        var age = Duration.ofDays(Generators.integers(1, 30).next());
        var before = Duration.ofSeconds(Generators.integers(1, 86_400).next());
        routing.on("GET", path, Routing.json(200, document(word(), now.minus(age).minus(before))));

        var result = lookup().lookup(request(path, now.minus(age)));

        var none = assertInstanceOf(ReleaseLookup.Result.None.class, result, "no newer release is reported");
        assertEquals(age, none.recordedPinAge(), "the age is measured from the recorded pin");
    }

    @Test
    @DisplayName("a release published at the instant of the pin reports no newer release")
    void releasePublishedAtThePinIsNoNewerRelease() {
        var path = "/" + word();
        var recordedAt = now.minus(Duration.ofDays(Generators.integers(1, 30).next()));
        routing.on("GET", path, Routing.json(200, document(word(), recordedAt)));

        var result = lookup().lookup(request(path, recordedAt));

        assertInstanceOf(ReleaseLookup.Result.None.class, result, "only a later release is a newer one");
    }

    @Test
    @DisplayName("a release document without the required member published is malformed_response")
    void documentWithoutPublishedIsMalformed() {
        var path = "/" + word();
        routing.on("GET", path, Routing.json(200, "{\"latest_release\":\"" + word() + "\"}"));

        var result = lookup().lookup(request(path, now.minus(Duration.ofDays(1))));

        var failed = assertInstanceOf(ReleaseLookup.Result.Failed.class, result, "the lookup ends failed");
        assertEquals(ReleaseLookup.MALFORMED_RESPONSE, failed.reasonCode(),
                "a document without published is malformed");
    }

    @Test
    @DisplayName("a published member that is no ISO-8601 instant is malformed_response")
    void unreadablePublishedIsMalformed() {
        var path = "/" + word();
        routing.on("GET", path, Routing.json(200,
                "{\"latest_release\":\"" + word() + "\",\"published\":\"" + word() + "\"}"));

        var result = lookup().lookup(request(path, now.minus(Duration.ofDays(1))));

        var failed = assertInstanceOf(ReleaseLookup.Result.Failed.class, result, "the lookup ends failed");
        assertEquals(ReleaseLookup.MALFORMED_RESPONSE, failed.reasonCode(),
                "a published that is no instant is malformed");
    }

    @Test
    @DisplayName("a time bound above 24 hours is refused as time_bound_invalid without a request")
    void timeBoundAboveOneDayIsRefused() {
        var path = "/" + word();
        routing.on("GET", path, Routing.json(200, document(word(), now)));
        var unbounded = new ReleaseLookup(SourceCredential.none(), sslContext, clock,
                Duration.ofSeconds(Long.MAX_VALUE));
        var justAbove = new ReleaseLookup(SourceCredential.none(), sslContext, clock,
                ArchiveFetcher.Source.Limits.MAX_TIME_BOUND.plusNanos(1));

        var overflowing = unbounded.lookup(request(path, now.minus(Duration.ofDays(1))));
        var above = justAbove.lookup(request(path, now.minus(Duration.ofDays(1))));

        assertAll("a bound that bounds nothing is refused before anything is sent",
                () -> assertEquals(ReleaseLookup.TIME_BOUND_INVALID,
                        assertInstanceOf(ReleaseLookup.Result.Failed.class, overflowing,
                                "the overflowing bound ends failed").reasonCode(),
                        "an overflowing bound is time_bound_invalid"),
                () -> assertEquals(ReleaseLookup.TIME_BOUND_INVALID,
                        assertInstanceOf(ReleaseLookup.Result.Failed.class, above,
                                "the bound above a day ends failed").reasonCode(),
                        "a bound above a day is time_bound_invalid"),
                () -> assertEquals(0, server.getRequestCount(), "the fixture server saw no request"));
    }

    @Test
    @DisplayName("a time bound of exactly 24 hours is accepted")
    void timeBoundOfOneDayIsAccepted() {
        var path = "/" + word();
        var latest = word();
        routing.on("GET", path, Routing.json(200, document(latest, now)));
        var bounded = new ReleaseLookup(SourceCredential.none(), sslContext, clock,
                ArchiveFetcher.Source.Limits.MAX_TIME_BOUND);

        var result = bounded.lookup(request(path, now.minus(Duration.ofDays(1))));

        var newer = assertInstanceOf(ReleaseLookup.Result.Newer.class, result, "the largest bound is accepted");
        assertEquals(latest, newer.release(), "the lookup reports the latest release");
    }

    @Test
    @DisplayName("the entry of the source's origin is sent and no credential reaches another host")
    void credentialRuleAppliesUnchanged() throws Exception {
        var path = "/" + word();
        var latest = word();
        routing.on("GET", path, Routing.json(200, document(latest, now)));
        var secret = word();
        var account = CredentialAccount.global("kit-" + word());
        SecretStore store = createMock(SecretStore.class);
        expect(store.get(account)).andReturn(Optional.of(secret));
        replay(store);
        var withEntry = new ReleaseLookup(
                new SourceCredential(store, List.of(new SourceCredential.Entry(root, account))),
                sslContext, clock);

        withEntry.lookup(request(path, now.minus(Duration.ofDays(2))));
        var authenticated = server.takeRequest(2, TimeUnit.SECONDS);

        SecretStore otherStore = createMock(SecretStore.class);
        replay(otherStore);
        var otherEntry = new SourceCredential(otherStore,
                List.of(new SourceCredential.Entry(URI.create("https://other.example/"), account)));
        var withoutEntry = new ReleaseLookup(otherEntry, sslContext, clock);
        withoutEntry.lookup(request(path, now.minus(Duration.ofDays(2))));
        var anonymous = server.takeRequest(2, TimeUnit.SECONDS);

        assertAll("the credential goes only to the origin of its entry",
                () -> assertEquals(Optional.of("Bearer " + secret), header(authenticated, "Authorization"),
                        "the entry's credential is sent to the entry's origin"),
                () -> assertTrue(header(anonymous, "Authorization").isEmpty(),
                        "no credential is sent to another host"));
        verify(store);
        verify(otherStore);
    }

    @Test
    @DisplayName("a cross-origin redirect is refused without a second request or a foreign credential")
    void crossOriginRedirectIsRefused() throws Exception {
        var path = "/" + word();
        var otherHost = "localhost".equalsIgnoreCase(root.getHost()) ? "127.0.0.1" : "localhost";
        var other = "https://" + otherHost + ":" + root.getPort() + "/" + word();
        routing.on("GET", path, Routing.response(302, "", Map.of("Location", other)));
        var secret = word();
        var account = CredentialAccount.global("kit-" + word());
        SecretStore store = createMock(SecretStore.class);
        expect(store.get(account)).andReturn(Optional.of(secret));
        replay(store);
        var withEntry = new ReleaseLookup(
                new SourceCredential(store, List.of(new SourceCredential.Entry(root, account))),
                sslContext, clock);

        var result = withEntry.lookup(request(path, now.minus(Duration.ofDays(2))));

        var sent = server.takeRequest(2, TimeUnit.SECONDS);
        assertAll("a cross-origin redirect is a failed lookup with no second request",
                () -> assertInstanceOf(ReleaseLookup.Result.Failed.class, result,
                        "the redirected lookup ends failed"),
                () -> assertEquals(1, routing.requests().size(), "only the source host saw a request"),
                () -> assertEquals(1, server.getRequestCount(), "the fixture saw only the initial request"),
                () -> assertEquals(Optional.of("Bearer " + secret), header(sent, "Authorization"),
                        "the source's request carries its entry's credential"));
        verify(store);
    }

    @Test
    @DisplayName("an unreachable source is a failed lookup, never no newer release")
    void unreachableIsFailed() {
        var path = "/" + word();
        routing.on("GET", path, Routing.response(503, "", Map.of()));

        var result = lookup().lookup(request(path, now.minus(Duration.ofDays(1))));

        var failed = assertInstanceOf(ReleaseLookup.Result.Failed.class, result, "the lookup ends failed");
        assertAll("an unreachable source is a failure",
                () -> assertEquals(ReleaseLookup.UNREACHABLE, failed.reasonCode(),
                        "the failure code is unreachable"),
                () -> assertFalse(failed.detail().isBlank(), "the failure names what happened"));
    }

    @Test
    @DisplayName("a malformed response is a failed lookup, never no newer release")
    void malformedResponseIsFailed() {
        var path = "/" + word();
        routing.on("GET", path, Routing.json(200, "{\"other\":\"" + word() + "\"}"));

        var result = lookup().lookup(request(path, now.minus(Duration.ofDays(1))));

        var failed = assertInstanceOf(ReleaseLookup.Result.Failed.class, result, "the lookup ends failed");
        assertEquals(ReleaseLookup.MALFORMED_RESPONSE, failed.reasonCode(),
                "the failure code is malformed_response");
    }

    @Test
    @DisplayName("a non-JSON answer is a malformed_response failure")
    void nonJsonAnswerIsMalformedResponse() {
        var path = "/" + word();
        routing.on("GET", path, Routing.response(200, word(), Map.of()));

        var result = lookup().lookup(request(path, now.minus(Duration.ofDays(1))));

        var failed = assertInstanceOf(ReleaseLookup.Result.Failed.class, result, "the lookup ends failed");
        assertEquals(ReleaseLookup.MALFORMED_RESPONSE, failed.reasonCode(),
                "a non-JSON answer is malformed_response");
    }

    @Test
    @DisplayName("an answer larger than the document bound is a malformed_response failure")
    void oversizedAnswerIsMalformedResponse() {
        var path = "/" + word();
        var oversized = "{\"latest_release\":\"" + Generators.letterStrings(1, 1).next().repeat(70_000) + "\"}";
        routing.on("GET", path, Routing.response(200, oversized, Map.of()));

        var result = lookup().lookup(request(path, now.minus(Duration.ofDays(1))));

        var failed = assertInstanceOf(ReleaseLookup.Result.Failed.class, result, "the lookup ends failed");
        assertEquals(ReleaseLookup.MALFORMED_RESPONSE, failed.reasonCode(),
                "an oversized answer is malformed_response");
    }

    @Test
    @DisplayName("an invalid source URL is a failed lookup without a request")
    void invalidSourceUrlIsFailed() {
        var result = lookup().lookup(new ReleaseLookup.Request(URI.create("http://127.0.0.1/" + word()), now, root));

        var failed = assertInstanceOf(ReleaseLookup.Result.Failed.class, result, "the lookup ends failed");
        assertAll("an invalid URL is a failure without any request",
                () -> assertEquals(ReleaseLookup.UNREACHABLE, failed.reasonCode(),
                        "an invalid URL is unreachable"),
                () -> assertEquals(0, server.getRequestCount(), "the fixture server saw no request"));
    }

    @Test
    @DisplayName("a connection failure is a failed lookup, never no newer release")
    void connectionFailureIsFailed() throws Exception {
        var port = freePort();
        var url = URI.create("https://127.0.0.1:" + port + "/" + word());

        var result = new ReleaseLookup(SourceCredential.none(), sslContext, clock,
                Duration.ofSeconds(2)).lookup(new ReleaseLookup.Request(url, now, url));

        var failed = assertInstanceOf(ReleaseLookup.Result.Failed.class, result, "the lookup ends failed");
        assertEquals(ReleaseLookup.UNREACHABLE, failed.reasonCode(), "a connection failure is unreachable");
    }

    @Test
    @DisplayName("a stalled body times out and ends unreachable")
    void stalledBodyTimesOut() {
        var path = "/" + word();
        routing.on("GET", path, new MockResponse.Builder().code(200).body(document(word(), now))
                .bodyDelay(2, TimeUnit.SECONDS).build());
        var shortBound = new ReleaseLookup(SourceCredential.none(), sslContext, clock, Duration.ofMillis(300));

        var result = shortBound.lookup(request(path, now.minus(Duration.ofDays(1))));

        var failed = assertInstanceOf(ReleaseLookup.Result.Failed.class, result, "the lookup ends failed");
        assertEquals(ReleaseLookup.UNREACHABLE, failed.reasonCode(), "a stalled body is unreachable");
    }

    @Test
    @DisplayName("a recorded pin in the future reports a zero age")
    void futureRecordedPinAgeIsZero() {
        var path = "/" + word();
        var latest = word();
        routing.on("GET", path, Routing.json(200, document(latest, now.plus(Duration.ofDays(2)))));

        var result = lookup().lookup(request(path, now.plus(Duration.ofDays(1))));

        var newer = assertInstanceOf(ReleaseLookup.Result.Newer.class, result, "a newer release is reported");
        assertEquals(Duration.ZERO, newer.recordedPinAge(), "a future pin reports a zero age");
    }
}
