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
import java.util.List;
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
import de.planmarshall.provider.ci.HostProbe;
import de.planmarshall.provider.http.HttpClient;
import de.planmarshall.provider.http.Response;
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
        base = root.getScheme() + "://" + root.getHost() + ":" + root.getPort();
        host = CoreGenerators.lowerCaseWords(4, 16).next() + ".example";
        probe = new ForgejoHostProbe(origin -> {
            clientCalls.incrementAndGet();
            HttpClient client = new HttpClient(HttpGenerators.endpointAt(URI.create(base + "/api/v1")).next(),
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

    /** @return the host of the generated probe */
    private String probed() {
        return host;
    }

    @Test
    @DisplayName("detects Codeberg from the host table without a request")
    void detectsCodebergWithoutARequest() {
        HostProbe.Answer result = probe.probe("codeberg.org");

        assertAll("the table answer",
                () -> assertTrue(result instanceof HostProbe.Answer.Detected, "codeberg.org is detected"),
                () -> assertEquals(0, clientCalls.get(), "the table answer asks for no client"),
                () -> assertEquals(0, routing.requests().size(), "the table answer sends no request"));
    }

    @Test
    @DisplayName("detects a self-hosted Forgejo by its version document")
    void detectsForgejoByItsVersion() {
        routing.on("GET", VERSION, json(200, "{\"version\":\"9.0.3+forgejo\"}"));

        HostProbe.Answer result = probe.probe(probed());

        assertAll("the Forgejo answer",
                () -> assertTrue(result instanceof HostProbe.Answer.Detected, "a Forgejo version document is detected"),
                () -> assertEquals(1, routing.requests().size(), "the version resource is read"));
    }

    @Test
    @DisplayName("detects a Gitea forge by its version document")
    void detectsGiteaByItsVersion() {
        routing.on("GET", VERSION, json(200, "{\"version\":\"1.22.0+gitea-1.22.0\"}"));

        assertTrue(probe.probe(probed()) instanceof HostProbe.Answer.Detected,
                "a Gitea version document is detected");
    }

    @Test
    @DisplayName("detects a marker-free Gitea release by its version")
    void detectsAMarkerFreeGitea() {
        routing.on("GET", VERSION, json(200, "{\"version\":\"1.22.0\"}"));

        assertTrue(probe.probe(probed()) instanceof HostProbe.Answer.Detected,
                "a standard Gitea version document is detected");
    }

    @Test
    @DisplayName("reports a version member that is no version as another provider")
    void reportsAnotherVersionDocument() {
        routing.on("GET", VERSION, json(200, "{\"version\":\"main\",\"revision\":\"abc\"}"));

        assertEquals(HostProbe.Answer.NotThisProvider.class, probe.probe(probed()).getClass(),
                "a version member that is no version is another provider");
    }

    @Test
    @DisplayName("reports a host that does not answer as undetermined")
    void reportsAnUnansweringHost() {
        var unreachable = new ForgejoHostProbe(origin -> new HttpClient(
                HttpGenerators.endpointAt(URI.create("http://127.0.0.1:1/api/v1")).next(), TokenSource.NONE, Map.of()));

        HostProbe.Answer result = unreachable.probe(probed());

        assertAll("the absent answer",
                () -> assertTrue(result instanceof HostProbe.Answer.Undetermined,
                        "a host that does not answer is undetermined"),
                () -> assertTrue(((HostProbe.Answer.Undetermined) result).reason().contains("TRANSPORT_FAILED"),
                        "the detail names the transport answer"));
    }

    @Test
    @DisplayName("reports a server error as undetermined")
    void reportsAServerError() {
        routing.on("GET", VERSION, json(503, "{}"));

        assertTrue(probe.probe(probed()) instanceof HostProbe.Answer.Undetermined,
                "a server error cannot be decided");
    }

    @Test
    @DisplayName("reads a 401 with a Forgejo header as detected")
    void readsA401WithAHeader() {
        routing.on("GET", VERSION, json(401, "{\"message\":\"nope\"}",
                Map.of("X-Forgejo-Version", "9.0.3")));

        assertTrue(probe.probe(probed()) instanceof HostProbe.Answer.Detected,
                "a Forgejo header signature detects the forge");
    }

    @Test
    @DisplayName("reads a 401 with the Forgejo refusal body as detected")
    void readsA401WithTheRefusalBody() {
        routing.on("GET", VERSION, json(401, "{\"message\":\"token is required\",\"url\":\"https://" + host
                + "/api/swagger\"}"));

        assertTrue(probe.probe(probed()) instanceof HostProbe.Answer.Detected,
                "the Forgejo refusal body detects the forge");
    }

    @Test
    @DisplayName("reads a 401 with the swagger url alone as detected")
    void readsA401WithTheSwaggerUrlAlone() {
        routing.on("GET", VERSION, json(401, "{\"url\":\"https://" + host + "/api/swagger\"}"));

        assertTrue(probe.probe(probed()) instanceof HostProbe.Answer.Detected,
                "the swagger url alone is a signature");
    }

    @Test
    @DisplayName("reads a 401 with the token-required message alone as another provider")
    void readsATokenMessageAloneAsAnotherProvider() {
        routing.on("GET", VERSION, json(401, "{\"message\":\"token is required\"}"));

        assertTrue(probe.probe(probed()) instanceof HostProbe.Answer.NotThisProvider,
                "the token-required message alone is no signature");
    }

    @Test
    @DisplayName("reads a 401 with neither signature field as another provider")
    void readsA401WithNeitherFieldAsAnotherProvider() {
        routing.on("GET", VERSION, json(401, "{\"message\":\"unauthorized\"}"));

        assertTrue(probe.probe(probed()) instanceof HostProbe.Answer.NotThisProvider,
                "a 401 without a signature is another provider");
    }

    @Test
    @DisplayName("reports a 404 as another provider")
    void reportsANotFound() {
        routing.on("GET", VERSION, json(404, "{\"message\":\"Not Found\"}"));

        assertTrue(probe.probe(probed()) instanceof HostProbe.Answer.NotThisProvider,
                "a host without the resource is another provider");
    }

    @Test
    @DisplayName("refuses a host that is not a plain host name without a request")
    void refusesANonHost() {
        HostProbe.Answer result = probe.probe("http://" + host + "/owner/repository.git");

        assertAll("the invalid host",
                () -> assertTrue(result instanceof HostProbe.Answer.Undetermined,
                        "a host carrying a scheme is undetermined"),
                () -> assertEquals(0, routing.requests().size(), "the refusal sends no request"));
    }

    @Test
    @DisplayName("does not follow a redirect to another origin")
    void doesNotFollowACrossOriginRedirect() {
        routing.on("GET", VERSION, json(302, "",
                Map.of("Location", "https://evil.example/api/v1/version")));

        HostProbe.Answer result = probe.probe(probed());

        assertAll("the redirect",
                () -> assertTrue(result instanceof HostProbe.Answer.Undetermined,
                        "a cross-origin redirect is undetermined"),
                () -> assertEquals(1, routing.requests().size(), "the redirect is not followed"));
    }

    @Test
    @DisplayName("reports a host of another forge from the table as another provider")
    void reportsAHostOfAnotherForgeFromTheTable() {
        HostProbe.Answer result = probe.probe("gitlab.com");

        assertAll("the other forge",
                () -> assertTrue(result instanceof HostProbe.Answer.NotThisProvider,
                        "a table entry of another forge is another provider"),
                () -> assertEquals(0, routing.requests().size(), "the table answer sends no request"));
    }

    @Test
    @DisplayName("probes a host with a non-default port")
    void probesAHostWithAPort() {
        routing.on("GET", VERSION, json(200, "{\"version\":\"9.0.3+forgejo\"}"));

        HostProbe.Answer result = probe.probe(host + ":8443");

        assertTrue(result instanceof HostProbe.Answer.Detected, "a host on a non-default port is probed");
    }

    @Test
    @DisplayName("reports a 403 as another provider")
    void reportsA403() {
        routing.on("GET", VERSION, json(403, "{\"message\":\"forbidden\"}"));

        assertTrue(probe.probe(probed()) instanceof HostProbe.Answer.NotThisProvider,
                "a 4xx other than 401 is another provider");
    }

    @Test
    @DisplayName("refuses a host with a port outside the valid range")
    void refusesAnOutOfRangePort() {
        HostProbe.Answer result = probe.probe(host + ":99999");

        assertAll("the out-of-range port",
                () -> assertTrue(result instanceof HostProbe.Answer.Undetermined,
                        "a port outside the range is undetermined"),
                () -> assertEquals(0, routing.requests().size(), "the refusal sends no request"));
    }

    @Test
    @DisplayName("refuses a remote with user information")
    void refusesARemoteWithUserInformation() {
        HostProbe.Answer result = probe.probe("user@" + host);

        assertTrue(result instanceof HostProbe.Answer.Undetermined,
                "a host with user information is undetermined");
    }

    @Test
    @DisplayName("reads a blank version header as no signature")
    void readsABlankVersionHeaderAsNoSignature() {
        routing.on("GET", VERSION, json(401, "{\"message\":\"denied\"}", Map.of("X-Gitea-Version", "")));

        assertTrue(probe.probe(probed()) instanceof HostProbe.Answer.NotThisProvider,
                "a blank signature header is no signature");
    }

    @Test
    @DisplayName("reports a version object as another provider")
    void reportsAVersionObject() {
        routing.on("GET", VERSION, json(200, "{\"version\":{\"product\":\"forgejo\"}}"));

        assertTrue(probe.probe(probed()) instanceof HostProbe.Answer.NotThisProvider,
                "a version that is no string is no version document");
    }

    @Test
    @DisplayName("reads a refusal without the signature fields as another provider")
    void readsARefusalWithoutTheSignatureFields() {
        routing.on("GET", VERSION, json(401, "{\"message\":\"unauthorized\",\"help\":\"/api/swagger\"}"));

        assertTrue(probe.probe(probed()) instanceof HostProbe.Answer.NotThisProvider,
                "the marker outside the refusal fields is no signature");
    }

    @Test
    @DisplayName("reads a nested refusal message as another provider")
    void readsANestedRefusalMessage() {
        routing.on("GET", VERSION, json(401, "{\"message\":{\"help\":\"/api/swagger\"}}"));

        assertTrue(probe.probe(probed()) instanceof HostProbe.Answer.NotThisProvider,
                "a nested message is no refusal signature");
    }

    @Test
    @DisplayName("sends no credential with the probe")
    void sendsNoCredential() {
        routing.on("GET", VERSION, json(200, "{\"version\":\"9.0.3+forgejo\"}"));

        probe.probe(probed());

        assertNull(routing.requests().getFirst().getHeaders().get("Authorization"),
                "the probe sends no Authorization header");
    }

    @Test
    @DisplayName("the production factory builds a client that sends no Authorization header")
    void productionFactorySendsNoCredential() {
        routing.on("GET", VERSION, json(200, "{\"version\":\"9.0.3+forgejo\"}"));
        var production = new ForgejoHostProbe();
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
    @DisplayName("the production factory's client follows no cross-origin redirect")
    void productionFactoryFollowsNoCrossOriginRedirect() {
        routing.on("GET", VERSION, json(302, "",
                Map.of("Location", "http://127.0.0.1:1/api/v1/version")));
        var production = new ForgejoHostProbe();
        HttpClient client = production.clientOfOrigin(base);
        try {
            Response response = client.get("version");

            assertAll("the production client's redirect",
                    () -> assertFalse(response.isOk(), "the cross-origin redirect is refused"),
                    () -> assertEquals(1, routing.requests().size(), "the redirect is not followed"));
        } finally {
            client.close();
        }
    }

    @Test
    @DisplayName("the module-local result keeps an empty detail for an absent reason")
    void moduleLocalResultCarriesAnEmptyDetail() {
        var result = new HostProbeResult(HostProbeResult.Kind.UNDETERMINED, null);

        assertAll("the local result",
                () -> assertEquals("", result.detail(), "an absent reason is the empty detail"),
                () -> assertFalse(result.detected(), "an undetermined answer is not detected"));
    }

    @Test
    @DisplayName("the production factory builds the client for the probed host with its port")
    void productionFactoryBuildsTheProbedOriginWithItsPort() {
        var production = new ForgejoHostProbe();
        HttpClient defaultPort = production.clientOfOrigin("https://" + host);
        HttpClient customPort = production.clientOfOrigin("https://" + host + ":8443");
        try {
            assertAll("the production origin",
                    () -> assertEquals("https://" + host + "/api/v1/",
                            defaultPort.endpoint().baseUri().toString(),
                            "the default port origin is the probed host"),
                    () -> assertEquals("https://" + host + ":8443/api/v1/",
                            customPort.endpoint().baseUri().toString(),
                            "the non-default port is kept in the origin"));
        } finally {
            defaultPort.close();
            customPort.close();
        }
    }
}
