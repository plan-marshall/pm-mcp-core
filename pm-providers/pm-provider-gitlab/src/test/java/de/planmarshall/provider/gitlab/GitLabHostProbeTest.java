/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.gitlab;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.mockwebserver.EnableMockWebServer;
import de.cuioss.test.mockwebserver.URIBuilder;
import de.cuioss.test.mockwebserver.dispatcher.HttpMethodMapper;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcher;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcherElement;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.core.testing.routing.Routing;
import de.planmarshall.provider.ci.HostProbe;
import de.planmarshall.provider.http.HttpClient;
import de.planmarshall.provider.http.Response;
import de.planmarshall.provider.http.TokenSource;
import de.planmarshall.provider.http.testing.generators.HttpGenerators;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The GitLab host probe against a mock forge and the host table.
 * <p>
 * Contract literals, kept by design: the {@code gitlab.com} and {@code github.com} table entries, the
 * {@code /api/v4/version} resource, the {@code version} and {@code revision} members, the {@code WWW-Authenticate}
 * header and the status codes.
 */
@EnableMockWebServer
@EnableGeneratorController
@ModuleDispatcher
@DisplayName("GitLabHostProbe")
class GitLabHostProbeTest {

    private static final String VERSION = "/api/v4/version";

    private final Routing routing = new Routing();
    private String base;
    private String host;
    private GitLabHostProbe probe;

    ModuleDispatcherElement getModuleDispatcher() {
        return routing.dispatcher("/api/v4", HttpMethodMapper.GET);
    }

    @BeforeEach
    void start(URIBuilder uriBuilder) {
        URI root = uriBuilder.build();
        base = root.getScheme() + "://" + root.getHost() + ":" + root.getPort();
        host = CoreGenerators.lowerCaseWords(4, 16).next() + ".example";
        probe = new GitLabHostProbe(origin -> new HttpClient(
                HttpGenerators.endpointAt(URI.create(base + "/api/v4")).next(), TokenSource.NONE, Map.of()));
    }

    @Test
    @DisplayName("answers the built-in host table without a request")
    void answersBuiltInHosts() {
        assertAll("the table entries",
                () -> assertInstanceOf(HostProbe.Answer.Detected.class, probe.probe("gitlab.com"), "gitlab.com is detected from the table"),
                () -> assertInstanceOf(HostProbe.Answer.NotThisProvider.class, probe.probe("github.com"), "github.com is another provider"),
                () -> assertEquals(0, routing.requests().size(), "the table answer sends no request"));
    }

    @Test
    @DisplayName("detects the GitLab version document")
    void detectsVersionDocument() {
        routing.on("GET", VERSION, Routing.json(200, "{\"version\":\"17.8.1\",\"revision\":\"abc123\"}"));

        assertInstanceOf(HostProbe.Answer.Detected.class, probe.probe(host), "the GitLab version document is a signature");
    }

    @Test
    @DisplayName("refuses a bare 200 and a version without its revision")
    void refusesBare200() {
        routing.on("GET", VERSION, Routing.json(200, "{\"version\":\"17.8.1\"}"));

        assertInstanceOf(HostProbe.Answer.NotThisProvider.class, probe.probe(host), "a version without revision is no GitLab document");
    }

    @Test
    @DisplayName("reads a 401 with the GitLab authenticate header as detected and a bare 401 as another provider")
    void reads401SignatureRule() {
        routing.on("GET", VERSION, Routing.response(401, "{\"message\":\"401 Unauthorized\"}",
                Map.of("WWW-Authenticate", "Bearer realm=\"GitLab\"")));
        routing.on("GET", VERSION, Routing.json(401, "{\"message\":\"401 Unauthorized\"}"));

        HostProbe.Answer signed = probe.probe(host);
        HostProbe.Answer bare = probe.probe(host);

        assertAll("the 401 rule",
                () -> assertInstanceOf(HostProbe.Answer.Detected.class, signed, "a signed 401 is detected"),
                () -> assertInstanceOf(HostProbe.Answer.NotThisProvider.class, bare, "a bare 401 is another provider"));
    }

    @Test
    @DisplayName("answers 404 as another provider and 503 as undetermined")
    void mapsStatuses() {
        routing.on("GET", VERSION, Routing.json(404, "{\"message\":\"Not Found\"}"));
        routing.on("GET", VERSION, Routing.json(503, "{}"));

        assertAll("the status mapping",
                () -> assertInstanceOf(HostProbe.Answer.NotThisProvider.class, probe.probe(host), "a missing version resource is another provider"),
                () -> assertInstanceOf(HostProbe.Answer.Undetermined.class, probe.probe(host), "a server error is undetermined"));
    }

    @Test
    @DisplayName("does not follow a cross-origin redirect and sends no credential")
    void doesNotFollowRedirectAndSendsNoCredential() {
        routing.on("GET", VERSION, Routing.response(302, "",
                Map.of("Location", "https://evil.example/api/v4/version")));

        HostProbe.Answer result = probe.probe(host);

        assertAll("the redirect",
                () -> assertInstanceOf(HostProbe.Answer.Undetermined.class, result, "a redirect is undetermined"),
                () -> assertEquals(1, routing.requests().size(), "the redirect is not followed"));
    }

    @Test
    @DisplayName("sends no Authorization header")
    void sendsNoCredential() {
        routing.on("GET", VERSION, Routing.json(200, "{\"version\":\"17.8.1\",\"revision\":\"abc123\"}"));

        probe.probe(host);

        assertNull(routing.requests().getFirst().getHeaders().get("Authorization"),
                "the probe sends no Authorization header");
    }

    /** @return the recorded headers of an unauthenticated stock GitLab API answer, with a generated correlation id */
    private static Map<String, String> recordedHeaders(boolean withGitLabMeta) {
        String correlationId = CoreGenerators.lowerCaseWords(8, 20).next();
        var headers = new LinkedHashMap<String, String>();
        headers.put("Content-Type", "application/json");
        if (withGitLabMeta) {
            headers.put("X-Gitlab-Meta", "{\"correlation_id\":\"" + correlationId + "\",\"version\":\"1\"}");
        }
        headers.put("X-Request-Id", correlationId);
        headers.put("X-Runtime", "0.012");
        headers.put("RateLimit-Name", "throttle_unauthenticated_api");
        headers.put("GitLab-Lb", "haproxy-01");
        headers.put("Server", "cloudflare");
        return headers;
    }

    @Test
    @DisplayName("detects a stock GitLab 401 by the presence of X-Gitlab-Meta")
    void detectsStockGitLab401ByMetaHeader() {
        routing.on("GET", VERSION, Routing.response(401, "{\"message\":\"401 Unauthorized\"}",
                recordedHeaders(true)));

        assertInstanceOf(HostProbe.Answer.Detected.class, probe.probe(host),
                "a stock GitLab 401 with X-Gitlab-Meta is detected");
    }

    @Test
    @DisplayName("reads the same 401 without X-Gitlab-Meta as another provider")
    void readsStockGitLab401WithoutMetaAsAnotherProvider() {
        routing.on("GET", VERSION, Routing.response(401, "{\"message\":\"401 Unauthorized\"}",
                recordedHeaders(false)));

        assertInstanceOf(HostProbe.Answer.NotThisProvider.class, probe.probe(host),
                "a 401 without the GitLab signature is another provider");
    }

    @Test
    @DisplayName("the production factory builds a client that sends no Authorization header")
    void productionFactorySendsNoCredential() {
        routing.on("GET", VERSION, Routing.json(200, "{\"version\":\"17.8.1\",\"revision\":\"abc123\"}"));
        var production = new GitLabHostProbe();
        HttpClient client = production.clientOfOrigin(base);
        try {
            Response response = client.get("version");

            assertAll("the production client",
                    () -> assertTrue(response.isOk(), "the production client reads the version resource"),
                    () -> assertNull(routing.requests().getFirst().getHeaders().get("Authorization"),
                            "the production client sends no Authorization header"));
        } finally {
            client.close();
        }
    }

    @Test
    @DisplayName("the production factory's client follows no cross-host redirect")
    void productionFactoryFollowsNoCrossHostRedirect() {
        routing.on("GET", VERSION, Routing.response(302, "",
                Map.of("Location", "https://evil.example/api/v4/version")));
        var production = new GitLabHostProbe();
        HttpClient client = production.clientOfOrigin(base);
        try {
            Response response = client.get("version");

            assertAll("the production client's redirect",
                    () -> assertEquals(Response.Outcome.REFUSED, response.outcome(),
                            "the cross-host redirect is refused"),
                    () -> assertFalse(response.isOk(), "the refused redirect is not an ok answer"),
                    () -> assertEquals(1, routing.requests().size(), "the redirect is not followed"));
        } finally {
            client.close();
        }
    }

    @Test
    @DisplayName("refuses a non-host without a request")
    void refusesNonHost() {
        HostProbe.Answer result = probe.probe("https://" + host + "/owner/repo.git");

        assertAll("the invalid host",
                () -> assertInstanceOf(HostProbe.Answer.Undetermined.class, result, "a URL is not a plain host name"),
                () -> assertEquals(0, routing.requests().size(), "the refusal sends no request"));
    }
}
