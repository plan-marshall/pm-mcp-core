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
                () -> assertTrue(probe.probe("gitlab.com") instanceof HostProbe.Answer.Detected,
                        "gitlab.com is detected from the table"),
                () -> assertTrue(probe.probe("github.com") instanceof HostProbe.Answer.NotThisProvider,
                        "github.com is another provider"),
                () -> assertEquals(0, routing.requests().size(), "the table answer sends no request"));
    }

    @Test
    @DisplayName("detects the GitLab version document")
    void detectsVersionDocument() {
        routing.on("GET", VERSION, Routing.json(200, "{\"version\":\"17.8.1\",\"revision\":\"abc123\"}"));

        assertTrue(probe.probe(host) instanceof HostProbe.Answer.Detected,
                "the GitLab version document is a signature");
    }

    @Test
    @DisplayName("refuses a bare 200 and a version without its revision")
    void refusesBare200() {
        routing.on("GET", VERSION, Routing.json(200, "{\"version\":\"17.8.1\"}"));

        assertTrue(probe.probe(host) instanceof HostProbe.Answer.NotThisProvider,
                "a version without revision is no GitLab document");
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
                () -> assertTrue(signed instanceof HostProbe.Answer.Detected, "a signed 401 is detected"),
                () -> assertTrue(bare instanceof HostProbe.Answer.NotThisProvider,
                        "a bare 401 is another provider"));
    }

    @Test
    @DisplayName("answers 404 as another provider and 503 as undetermined")
    void mapsStatuses() {
        routing.on("GET", VERSION, Routing.json(404, "{\"message\":\"Not Found\"}"));
        routing.on("GET", VERSION, Routing.json(503, "{}"));

        assertAll("the status mapping",
                () -> assertTrue(probe.probe(host) instanceof HostProbe.Answer.NotThisProvider,
                        "a missing version resource is another provider"),
                () -> assertTrue(probe.probe(host) instanceof HostProbe.Answer.Undetermined,
                        "a server error is undetermined"));
    }

    @Test
    @DisplayName("does not follow a cross-origin redirect and sends no credential")
    void doesNotFollowRedirectAndSendsNoCredential() {
        routing.on("GET", VERSION, Routing.response(302, "",
                Map.of("Location", "https://evil.example/api/v4/version")));

        HostProbe.Answer result = probe.probe(host);

        assertAll("the redirect",
                () -> assertTrue(result instanceof HostProbe.Answer.Undetermined, "a redirect is undetermined"),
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

    @Test
    @DisplayName("refuses a non-host without a request")
    void refusesNonHost() {
        HostProbe.Answer result = probe.probe("https://" + host + "/owner/repo.git");

        assertAll("the invalid host",
                () -> assertTrue(result instanceof HostProbe.Answer.Undetermined, "a URL is not a plain host name"),
                () -> assertEquals(0, routing.requests().size(), "the refusal sends no request"));
    }
}
