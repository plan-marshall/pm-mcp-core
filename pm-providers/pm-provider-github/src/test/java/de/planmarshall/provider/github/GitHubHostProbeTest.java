/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.github;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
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
 * The GitHub Enterprise host probe against a mock forge and the host table.
 * <p>
 * Contract literals, kept by design: the {@code github.com} and {@code gitlab.com} table entries, the
 * {@code /api/v3/meta} resource, the {@code installed_version} member, the
 * {@code X-GitHub-Enterprise-Version} header and the status codes.
 */
@EnableMockWebServer
@EnableGeneratorController
@ModuleDispatcher
@DisplayName("GitHubHostProbe")
class GitHubHostProbeTest {

    private static final String META = "/api/v3/meta";
    private static final String VERSION_HEADER = "X-GitHub-Enterprise-Version";

    private final Routing routing = new Routing();
    private String base;
    private String host;
    private GitHubHostProbe probe;

    ModuleDispatcherElement getModuleDispatcher() {
        return routing.dispatcher("/api/v3", HttpMethodMapper.GET);
    }

    @BeforeEach
    void start(URIBuilder uriBuilder) {
        URI root = uriBuilder.build();
        base = root.getScheme() + "://" + root.getHost() + ":" + root.getPort();
        host = CoreGenerators.lowerCaseWords(4, 16).next() + ".example";
        probe = new GitHubHostProbe(origin -> new HttpClient(
                HttpGenerators.endpointAt(URI.create(base + "/api/v3")).next(), TokenSource.NONE, Map.of()));
    }

    @Test
    @DisplayName("answers the built-in host table without a request")
    void answersBuiltInHosts() {
        assertAll("the table entries",
                () -> assertInstanceOf(HostProbe.Answer.Detected.class, probe.probe("github.com"), "github.com is detected from the table"),
                () -> assertInstanceOf(HostProbe.Answer.NotThisProvider.class, probe.probe("gitlab.com"), "gitlab.com is another provider"),
                () -> assertEquals(0, routing.requests().size(), "the table answer sends no request"));
    }

    @Test
    @DisplayName("detects the GitHub Enterprise meta document by its installed_version member")
    void detectsMetaDocument() {
        routing.on("GET", META, Routing.json(200, "{\"installed_version\":\"3.11.0\"}"));

        assertInstanceOf(HostProbe.Answer.Detected.class, probe.probe(host), "the meta document is a signature");
    }

    @Test
    @DisplayName("detects the GitHub Enterprise version header on a bare 200")
    void detectsVersionHeader() {
        routing.on("GET", META, Routing.response(200, "{}", Map.of(VERSION_HEADER, "3.11.0")));

        assertInstanceOf(HostProbe.Answer.Detected.class, probe.probe(host), "the version header is a signature");
    }

    @Test
    @DisplayName("refuses a bare 200 without a provider signature")
    void refusesBare200() {
        routing.on("GET", META, Routing.json(200, "{\"hello\":\"world\"}"));

        assertInstanceOf(HostProbe.Answer.NotThisProvider.class, probe.probe(host), "a bare 200 is another provider");
    }

    @Test
    @DisplayName("reads a 401 with a signature as detected and a bare 401 as another provider")
    void reads401SignatureRule() {
        routing.on("GET", META, Routing.response(401, "{\"message\":\"unauthorized\"}",
                Map.of(VERSION_HEADER, "3.11.0")));
        routing.on("GET", META, Routing.json(401, "{\"message\":\"unauthorized\"}"));

        HostProbe.Answer signed = probe.probe(host);
        HostProbe.Answer bare = probe.probe(host);

        assertAll("the 401 rule",
                () -> assertInstanceOf(HostProbe.Answer.Detected.class, signed, "a signed 401 is detected"),
                () -> assertInstanceOf(HostProbe.Answer.NotThisProvider.class, bare, "a bare 401 is another provider"));
    }

    @Test
    @DisplayName("answers 404 as another provider and 503 as undetermined")
    void mapsStatuses() {
        routing.on("GET", META, Routing.json(404, "{\"message\":\"Not Found\"}"));
        routing.on("GET", META, Routing.json(503, "{}"));

        assertAll("the status mapping",
                () -> assertInstanceOf(HostProbe.Answer.NotThisProvider.class, probe.probe(host), "a missing meta resource is another provider"),
                () -> assertInstanceOf(HostProbe.Answer.Undetermined.class, probe.probe(host), "a server error is undetermined"));
    }

    @Test
    @DisplayName("does not follow a cross-origin redirect and sends no credential")
    void doesNotFollowRedirectAndSendsNoCredential() {
        routing.on("GET", META, Routing.response(302, "",
                Map.of("Location", "https://evil.example/api/v3/meta")));

        HostProbe.Answer result = probe.probe(host);

        assertAll("the redirect",
                () -> assertInstanceOf(HostProbe.Answer.Undetermined.class, result, "a redirect is undetermined"),
                () -> assertEquals(1, routing.requests().size(), "the redirect is not followed"));
    }

    @Test
    @DisplayName("sends no Authorization header")
    void sendsNoCredential() {
        routing.on("GET", META, Routing.json(200, "{\"installed_version\":\"3.11.0\"}"));

        probe.probe(host);

        assertNull(routing.requests().getFirst().getHeaders().get("Authorization"),
                "the probe sends no Authorization header");
    }

    @Test
    @DisplayName("the production factory builds a client that sends no Authorization header")
    void productionFactorySendsNoCredential() {
        routing.on("GET", META, Routing.json(200, "{\"installed_version\":\"3.11.0\"}"));
        var production = new GitHubHostProbe();
        HttpClient client = production.clientOfOrigin(base);
        try {
            Response response = client.get("meta");

            assertAll("the production client",
                    () -> assertTrue(response.isOk(), "the production client reads the meta resource"),
                    () -> assertNull(routing.requests().getFirst().getHeaders().get("Authorization"),
                            "the production client sends no Authorization header"));
        } finally {
            client.close();
        }
    }

    @Test
    @DisplayName("the production factory's client follows no cross-host redirect")
    void productionFactoryFollowsNoCrossHostRedirect() {
        routing.on("GET", META, Routing.response(302, "",
                Map.of("Location", "https://evil.example/api/v3/meta")));
        var production = new GitHubHostProbe();
        HttpClient client = production.clientOfOrigin(base);
        try {
            Response response = client.get("meta");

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
