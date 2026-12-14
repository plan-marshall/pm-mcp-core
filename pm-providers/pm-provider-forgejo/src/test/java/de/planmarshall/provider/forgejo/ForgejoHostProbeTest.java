/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.forgejo;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;


import mockwebserver3.MockResponse;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.mockwebserver.EnableMockWebServer;
import de.cuioss.test.mockwebserver.URIBuilder;
import de.cuioss.test.mockwebserver.dispatcher.HttpMethodMapper;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcher;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcherElement;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.core.testing.routing.Routing;
import de.planmarshall.provider.http.HttpClient;
import de.planmarshall.provider.http.TokenSource;
import de.planmarshall.provider.http.testing.generators.HttpGenerators;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The Forgejo host probe against a mock forge and against the built-in host table.
 * <p>
 * Contract literals, kept by design: {@code codeberg.org} and its {@code forgejo} mapping from the host table; the
 * {@code /api/v1/version} resource; the version documents of Codeberg, Forgejo and Gitea and of another software; the
 * {@code 401} body of the Forgejo lineage with its {@code /api/swagger} URL and its {@code token is required} message;
 * the {@code X-Forgejo-Version} header; the status codes. The hosts of the probed self-hosted instances are generated.
 */
@EnableMockWebServer
@EnableGeneratorController
@ModuleDispatcher
@DisplayName("ForgejoHostProbe")
class ForgejoHostProbeTest {

    /** The version resource (contract: Forgejo's URL grammar). */
    private static final String VERSION = "/api/v1/version";

    /** The answers that carry generated data, keyed by method and target, and the requests seen. */
    private final Routing routing = new Routing();
    /** The clients the probe obtained, closed by the probe itself. */
    private final CopyOnWriteArrayList<HttpClient> clients = new CopyOnWriteArrayList<>();
    /** How often the probe asked for a client: a table answer must ask for none. */
    private final AtomicInteger clientCalls = new AtomicInteger();
    private String base;
    private String host;
    private ForgejoHostProbe probe;

    /** Records every request and answers it with the response primed for its target. */
    ModuleDispatcherElement getModuleDispatcher() {
        return routing.dispatcher("/api/v1", HttpMethodMapper.GET);
    }

    @BeforeEach
    void start(URIBuilder uriBuilder) {
        URI root = uriBuilder.build();
        base = root.getScheme() + "://" + root.getHost() + ":" + root.getPort() + "/";
        host = CoreGenerators.lowerCaseWords(4, 16).next() + ".example";
        probe = new ForgejoHostProbe(origin -> {
            clientCalls.incrementAndGet();
            HttpClient client = new HttpClient(HttpGenerators.endpointAt(URI.create(base + "api/v1")).next(),
                    TokenSource.NONE, Map.of());
            clients.add(client);
            return client;
        });
    }

    private static MockResponse json(int status, String body) {
        return Routing.json(status, body);
    }

    private static MockResponse json(int status, String body, Map<String, String> headers) {
        return Routing.response(status, body, headers);
    }

    /** @return the remote URL of the generated host */
    private String remote() {
        return "https://" + host + "/owner/repository.git";
    }

    @Test
    @DisplayName("detects Codeberg from the host table without a request")
    void detectsCodebergWithoutARequest() {
        HostProbeResult result = probe.probe("https://codeberg.org/owner/repository.git");

        assertAll("the table answer",
                () -> assertTrue(result.detected(), "codeberg.org is detected from the table"),
                () -> assertEquals(0, clientCalls.get(), "the table answer asks for no client"),
                () -> assertEquals(0, routing.requests().size(), "the table answer sends no request"));
    }

    @Test
    @DisplayName("detects a self-hosted Forgejo by its version document")
    void detectsForgejoByItsVersion() {
        routing.on("GET", VERSION, json(200, "{\"version\":\"9.0.3+forgejo\"}"));

        HostProbeResult result = probe.probe(remote());

        assertAll("the Forgejo answer",
                () -> assertTrue(result.detected(), "a Forgejo version document is detected"),
                () -> assertEquals(1, routing.requests().size(), "the version resource is read"));
    }

    @Test
    @DisplayName("detects a Gitea forge by its version document")
    void detectsGiteaByItsVersion() {
        routing.on("GET", VERSION, json(200, "{\"version\":\"1.22.0+gitea-1.22.0\"}"));

        HostProbeResult result = probe.probe(remote());

        assertTrue(result.detected(), "a Gitea version document is detected");
    }

    @Test
    @DisplayName("detects a marker-free Gitea release by its version")
    void detectsAMarkerFreeGitea() {
        routing.on("GET", VERSION, json(200, "{\"version\":\"1.22.0\"}"));

        assertTrue(probe.probe(remote()).detected(), "a standard Gitea version document is detected");
    }

    @Test
    @DisplayName("reports a version member that is no version as another provider")
    void reportsAnotherVersionDocument() {
        routing.on("GET", VERSION, json(200, "{\"version\":\"main\",\"revision\":\"abc\"}"));

        assertEquals(HostProbeResult.Kind.NOT_THIS_PROVIDER, probe.probe(remote()).kind(),
                "a version member that is no version is another provider");
    }

    @Test
    @DisplayName("reports a host that does not answer as undetermined")
    void reportsAnUnansweringHost() {
        var unreachable = new ForgejoHostProbe(origin -> new HttpClient(
                HttpGenerators.endpointAt(URI.create("http://127.0.0.1:1/api/v1")).next(), TokenSource.NONE, Map.of()));

        HostProbeResult result = unreachable.probe("https://" + host + "/owner/repository.git");

        assertAll("the absent answer",
                () -> assertEquals(HostProbeResult.Kind.UNDETERMINED, result.kind(),
                        "a host that does not answer is undetermined"),
                () -> assertTrue(result.detail().contains("TRANSPORT_FAILED"),
                        "the detail names the transport answer"));
    }

    @Test
    @DisplayName("reports a server error as undetermined")
    void reportsAServerError() {
        routing.on("GET", VERSION, json(503, "{}"));

        assertEquals(HostProbeResult.Kind.UNDETERMINED, probe.probe(remote()).kind(),
                "a server error cannot be decided");
    }

    @Test
    @DisplayName("reads a 401 with a Forgejo header as detected")
    void readsA401WithAHeader() {
        routing.on("GET", VERSION, json(401, "{\"message\":\"nope\"}",
                Map.of("X-Forgejo-Version", "9.0.3")));

        assertTrue(probe.probe(remote()).detected(), "a Forgejo header signature detects the forge");
    }

    @Test
    @DisplayName("reads a 401 with the Forgejo refusal body as detected")
    void readsA401WithTheRefusalBody() {
        routing.on("GET", VERSION, json(401, "{\"message\":\"token is required\",\"url\":\"https://" + host
                + "/api/swagger\"}"));

        assertTrue(probe.probe(remote()).detected(), "the Forgejo refusal body detects the forge");
    }

    @Test
    @DisplayName("reads a bare 401 as another provider")
    void readsABare401() {
        routing.on("GET", VERSION, json(401, "{\"message\":\"unauthorized\"}"));

        assertEquals(HostProbeResult.Kind.NOT_THIS_PROVIDER, probe.probe(remote()).kind(),
                "a 401 without a signature is another provider");
    }

    @Test
    @DisplayName("reports a 404 as another provider")
    void reportsANotFound() {
        routing.on("GET", VERSION, json(404, "{\"message\":\"Not Found\"}"));

        assertEquals(HostProbeResult.Kind.NOT_THIS_PROVIDER, probe.probe(remote()).kind(),
                "a host without the resource is another provider");
    }

    @Test
    @DisplayName("refuses an http remote without a request")
    void refusesAnHttpRemote() {
        HostProbeResult result = probe.probe("http://" + host + "/owner/repository.git");

        assertAll("the cleartext remote",
                () -> assertEquals(HostProbeResult.Kind.UNDETERMINED, result.kind(),
                        "an http remote is undetermined"),
                () -> assertEquals(0, routing.requests().size(), "the refusal sends no request"));
    }

    @Test
    @DisplayName("refuses a remote that is no https URL")
    void refusesANonUrlRemote() {
        HostProbeResult result = probe.probe("git@github.com:owner/repository.git");

        assertEquals(HostProbeResult.Kind.UNDETERMINED, result.kind(), "a scp-like remote is undetermined");
    }

    @Test
    @DisplayName("does not follow a redirect to another origin")
    void doesNotFollowACrossOriginRedirect() {
        routing.on("GET", VERSION, json(302, "",
                Map.of("Location", "https://evil.example/api/v1/version")));

        HostProbeResult result = probe.probe(remote());

        assertAll("the redirect",
                () -> assertEquals(HostProbeResult.Kind.UNDETERMINED, result.kind(),
                        "a cross-origin redirect is undetermined"),
                () -> assertEquals(1, routing.requests().size(), "the redirect is not followed"));
    }

    @Test
    @DisplayName("reports a host of another forge from the table as another provider")
    void reportsAHostOfAnotherForgeFromTheTable() {
        HostProbeResult result = probe.probe("https://gitlab.com/owner/repository.git");

        assertAll("the other forge",
                () -> assertEquals(HostProbeResult.Kind.NOT_THIS_PROVIDER, result.kind(),
                        "a table entry of another forge is another provider"),
                () -> assertFalse(result.detected(), "another forge is not detected"),
                () -> assertEquals(0, routing.requests().size(), "the table answer sends no request"));
    }

    @Test
    @DisplayName("probes a host with a non-default port")
    void probesAHostWithAPort() {
        routing.on("GET", VERSION, json(200, "{\"version\":\"9.0.3+forgejo\"}"));

        HostProbeResult result = probe.probe("https://" + host + ":8443/owner/repository.git");

        assertTrue(result.detected(), "a host on a non-default port is probed");
    }

    @Test
    @DisplayName("reports a 403 as another provider")
    void reportsA403() {
        routing.on("GET", VERSION, json(403, "{\"message\":\"forbidden\"}"));

        assertEquals(HostProbeResult.Kind.NOT_THIS_PROVIDER, probe.probe(remote()).kind(),
                "a 4xx other than 401 is another provider");
    }

    @Test
    @DisplayName("refuses a remote with a port outside the valid range")
    void refusesAnOutOfRangePort() {
        HostProbeResult result = probe.probe("https://" + host + ":99999/owner/repository.git");

        assertAll("the out-of-range port",
                () -> assertEquals(HostProbeResult.Kind.UNDETERMINED, result.kind(),
                        "a port outside the range is undetermined"),
                () -> assertEquals(0, routing.requests().size(), "the refusal sends no request"));
    }

    @Test
    @DisplayName("refuses a remote with user information")
    void refusesARemoteWithUserInformation() {
        HostProbeResult result = probe.probe("https://user@" + host + "/owner/repository.git");

        assertEquals(HostProbeResult.Kind.UNDETERMINED, result.kind(),
                "a remote with user information is undetermined");
    }

    @Test
    @DisplayName("reads a blank version header as no signature")
    void readsABlankVersionHeaderAsNoSignature() {
        routing.on("GET", VERSION, json(401, "{\"message\":\"denied\"}", Map.of("X-Gitea-Version", "")));

        assertEquals(HostProbeResult.Kind.NOT_THIS_PROVIDER, probe.probe(remote()).kind(),
                "a blank signature header is no signature");
    }

    @Test
    @DisplayName("carries an empty detail for an absent reason")
    void carriesAnEmptyDetailForAnAbsentReason() {
        var result = new HostProbeResult(HostProbeResult.Kind.UNDETERMINED, null);

        assertAll("the absent reason",
                () -> assertEquals("", result.detail(), "an absent reason is the empty detail"),
                () -> assertFalse(result.detected(), "an undetermined answer is not detected"));
    }

    @Test
    @DisplayName("reports a version object as another provider")
    void reportsAVersionObject() {
        routing.on("GET", VERSION, json(200, "{\"version\":{\"product\":\"forgejo\"}}"));

        assertEquals(HostProbeResult.Kind.NOT_THIS_PROVIDER, probe.probe(remote()).kind(),
                "a version that is no string is no version document");
    }

    @Test
    @DisplayName("reads a refusal without the signature fields as another provider")
    void readsARefusalWithoutTheSignatureFields() {
        routing.on("GET", VERSION, json(401, "{\"message\":\"unauthorized\",\"help\":\"/api/swagger\"}"));

        assertEquals(HostProbeResult.Kind.NOT_THIS_PROVIDER, probe.probe(remote()).kind(),
                "the marker outside the refusal fields is no signature");
    }

    @Test
    @DisplayName("reads a nested refusal message as another provider")
    void readsANestedRefusalMessage() {
        routing.on("GET", VERSION, json(401, "{\"message\":{\"help\":\"/api/swagger\"}}"));

        assertEquals(HostProbeResult.Kind.NOT_THIS_PROVIDER, probe.probe(remote()).kind(),
                "a nested message is no refusal signature");
    }

    @Test
    @DisplayName("sends no credential with the probe")
    void sendsNoCredential() {
        routing.on("GET", VERSION, json(200, "{\"version\":\"9.0.3+forgejo\"}"));

        probe.probe(remote());

        assertNull(routing.requests().getFirst().getHeaders().get("Authorization"),
                "the probe sends no Authorization header");
    }
}
