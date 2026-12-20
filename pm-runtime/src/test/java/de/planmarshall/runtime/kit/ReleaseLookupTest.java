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
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.mockwebserver.EnableMockWebServer;
import de.cuioss.test.mockwebserver.URIBuilder;
import de.cuioss.test.mockwebserver.dispatcher.HttpMethodMapper;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcher;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcherElement;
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
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.testing.routing.Routing;
import de.planmarshall.runtime.credentials.CredentialAccount;
import de.planmarshall.runtime.credentials.SecretStore;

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

    private static String header(RecordedRequest request, String name) {
        for (var headerName : request.getHeaders().names()) {
            if (headerName.equalsIgnoreCase(name)) {
                var values = request.getHeaders().values(headerName);
                return values.isEmpty() ? null : values.get(0);
            }
        }
        return null;
    }

    private ReleaseLookup lookup() {
        return new ReleaseLookup(SourceCredential.none(), sslContext, clock);
    }

    private ReleaseLookup.Request request(String path, String recordedRelease, Instant recordedAt) {
        return new ReleaseLookup.Request(root.resolve(path), recordedRelease, recordedAt);
    }

    @Test
    @DisplayName("a newer release is reported with the age of the recorded pin, in one request")
    void newerReleaseWithPinAge() throws Exception {
        var path = "/" + word();
        var recorded = word();
        var latest = word();
        var age = Duration.ofDays(Generators.integers(1, 30).next());
        routing.on("GET", path, Routing.json(200, "{\"latest_release\":\"" + latest + "\"}"));

        var result = lookup().lookup(request(path, recorded, now.minus(age)));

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
                () -> assertEquals(ReleaseLookup.USER_AGENT, header(sent, "User-Agent"),
                        "the User-Agent is the compiled client name"),
                () -> assertTrue(Set.of(":authority", ":scheme", "user-agent", "host", "connection")
                                .containsAll(names),
                        "the lookup carries no other header name"),
                () -> assertNull(sent.getBody(), "the lookup carries no body"),
                () -> assertNull(header(sent, "Authorization"), "the lookup carries no credential"));
    }

    @Test
    @DisplayName("a release equal to the recorded pin reports no newer release")
    void equalReleaseIsNoNewerRelease() {
        var path = "/" + word();
        var recorded = word();
        var age = Duration.ofDays(Generators.integers(1, 30).next());
        routing.on("GET", path, Routing.json(200, "{\"latest_release\":\"" + recorded + "\"}"));

        var result = lookup().lookup(request(path, recorded, now.minus(age)));

        var none = assertInstanceOf(ReleaseLookup.Result.None.class, result, "no newer release is reported");
        assertEquals(age, none.recordedPinAge(), "the age is measured from the recorded pin");
    }

    @Test
    @DisplayName("the entry of the source's origin is sent and no credential reaches another host")
    void credentialRuleAppliesUnchanged() throws Exception {
        var path = "/" + word();
        var latest = word();
        routing.on("GET", path, Routing.json(200, "{\"latest_release\":\"" + latest + "\"}"));
        var secret = word();
        var account = CredentialAccount.global("kit-" + word());
        SecretStore store = createMock(SecretStore.class);
        expect(store.get(account)).andReturn(Optional.of(secret));
        replay(store);
        var withEntry = new ReleaseLookup(
                new SourceCredential(store, List.of(new SourceCredential.Entry(root, account))),
                sslContext, clock);

        withEntry.lookup(request(path, word(), now.minus(Duration.ofDays(2))));
        var authenticated = server.takeRequest(2, TimeUnit.SECONDS);

        SecretStore otherStore = createMock(SecretStore.class);
        replay(otherStore);
        var otherEntry = new SourceCredential(otherStore,
                List.of(new SourceCredential.Entry(URI.create("https://other.example/"), account)));
        var withoutEntry = new ReleaseLookup(otherEntry, sslContext, clock);
        withoutEntry.lookup(request(path, word(), now.minus(Duration.ofDays(2))));
        var anonymous = server.takeRequest(2, TimeUnit.SECONDS);

        assertAll("the credential goes only to the origin of its entry",
                () -> assertEquals("Bearer " + secret, header(authenticated, "Authorization"),
                        "the entry's credential is sent to the entry's origin"),
                () -> assertNull(header(anonymous, "Authorization"),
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

        var result = withEntry.lookup(request(path, word(), now.minus(Duration.ofDays(2))));

        var sent = server.takeRequest(2, TimeUnit.SECONDS);
        assertAll("a cross-origin redirect is a failed lookup with no second request",
                () -> assertInstanceOf(ReleaseLookup.Result.Failed.class, result,
                        "the redirected lookup ends failed"),
                () -> assertEquals(1, routing.requests().size(), "only the source host saw a request"),
                () -> assertEquals(1, server.getRequestCount(), "the fixture saw only the initial request"),
                () -> assertEquals("Bearer " + secret, header(sent, "Authorization"),
                        "the source's request carries its entry's credential"));
        verify(store);
    }

    @Test
    @DisplayName("an unreachable source is a failed lookup, never no newer release")
    void unreachableIsFailed() {
        var path = "/" + word();
        routing.on("GET", path, Routing.response(503, "", Map.of()));

        var result = lookup().lookup(request(path, word(), now.minus(Duration.ofDays(1))));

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

        var result = lookup().lookup(request(path, word(), now.minus(Duration.ofDays(1))));

        var failed = assertInstanceOf(ReleaseLookup.Result.Failed.class, result, "the lookup ends failed");
        assertEquals(ReleaseLookup.MALFORMED_RESPONSE, failed.reasonCode(),
                "the failure code is malformed_response");
    }
}
