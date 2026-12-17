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
                () -> assertTrue(probe.probe("github.com") instanceof HostProbe.Answer.Detected,
                        "github.com is detected from the table"),
                () -> assertTrue(probe.probe("gitlab.com") instanceof HostProbe.Answer.NotThisProvider,
                        "gitlab.com is another provider"),
                () -> assertEquals(0, routing.requests().size(), "the table answer sends no request"));
    }

    @Test
    @DisplayName("detects the GitHub Enterprise meta document by its installed_version member")
    void detectsMetaDocument() {
        routing.on("GET", META, Routing.json(200, "{\"installed_version\":\"3.11.0\"}"));

        assertTrue(probe.probe(host) instanceof HostProbe.Answer.Detected, "the meta document is a signature");
    }

    @Test
    @DisplayName("detects the GitHub Enterprise version header on a bare 200")
    void detectsVersionHeader() {
        routing.on("GET", META, Routing.response(200, "{}", Map.of(VERSION_HEADER, "3.11.0")));

        assertTrue(probe.probe(host) instanceof HostProbe.Answer.Detected, "the version header is a signature");
    }

    @Test
    @DisplayName("refuses a bare 200 without a provider signature")
    void refusesBare200() {
        routing.on("GET", META, Routing.json(200, "{\"hello\":\"world\"}"));

        assertTrue(probe.probe(host) instanceof HostProbe.Answer.NotThisProvider,
                "a bare 200 is another provider");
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
                () -> assertTrue(signed instanceof HostProbe.Answer.Detected, "a signed 401 is detected"),
                () -> assertTrue(bare instanceof HostProbe.Answer.NotThisProvider,
                        "a bare 401 is another provider"));
    }

    @Test
    @DisplayName("answers 404 as another provider and 503 as undetermined")
    void mapsStatuses() {
        routing.on("GET", META, Routing.json(404, "{\"message\":\"Not Found\"}"));
        routing.on("GET", META, Routing.json(503, "{}"));

        assertAll("the status mapping",
                () -> assertTrue(probe.probe(host) instanceof HostProbe.Answer.NotThisProvider,
                        "a missing meta resource is another provider"),
                () -> assertTrue(probe.probe(host) instanceof HostProbe.Answer.Undetermined,
                        "a server error is undetermined"));
    }

    @Test
    @DisplayName("does not follow a cross-origin redirect and sends no credential")
    void doesNotFollowRedirectAndSendsNoCredential() {
        routing.on("GET", META, Routing.response(302, "",
                Map.of("Location", "https://evil.example/api/v3/meta")));

        HostProbe.Answer result = probe.probe(host);

        assertAll("the redirect",
                () -> assertTrue(result instanceof HostProbe.Answer.Undetermined, "a redirect is undetermined"),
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
    @DisplayName("refuses a non-host without a request")
    void refusesNonHost() {
        HostProbe.Answer result = probe.probe("https://" + host + "/owner/repo.git");

        assertAll("the invalid host",
                () -> assertTrue(result instanceof HostProbe.Answer.Undetermined, "a URL is not a plain host name"),
                () -> assertEquals(0, routing.requests().size(), "the refusal sends no request"));
    }
}
