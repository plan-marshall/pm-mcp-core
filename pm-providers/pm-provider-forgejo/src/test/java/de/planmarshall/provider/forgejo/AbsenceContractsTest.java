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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.util.Map;
import java.util.Optional;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.mockwebserver.EnableMockWebServer;
import de.cuioss.test.mockwebserver.URIBuilder;
import de.cuioss.test.mockwebserver.dispatcher.HttpMethodMapper;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcher;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcherElement;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.core.testing.routing.Routing;
import de.planmarshall.provider.ci.Identity;
import de.planmarshall.provider.ci.RepositoryRef;
import de.planmarshall.provider.http.HttpClient;
import de.planmarshall.provider.http.Result;
import de.planmarshall.provider.http.TokenSource;
import de.planmarshall.provider.http.testing.generators.HttpGenerators;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The absence contracts of the module: what it never sends, and what an absent answer is.
 * <p>
 * Three absences are contracts, not accidents. The host probe sends <b>no credential</b>: the derivation must work
 * before one exists for the host, so no {@code Authorization} header is ever put on a probe request. An absent answer
 * is the {@link HostProbeResult.Kind#UNDETERMINED} value, never an exception. And {@code ci.whoami} without a repository
 * reports an <b>empty</b> permission map, never a failure, because no repository names no permission.
 * <p>
 * The probe resource, the status and the {@code Authorization} header are Forgejo's and HTTP's contract; the login, the
 * user id and the host are generated.
 */
@EnableMockWebServer
@EnableGeneratorController
@ModuleDispatcher
@DisplayName("The module's absence contracts")
class AbsenceContractsTest {

    /** The version resource of the probe (contract: Forgejo's URL grammar). */
    private static final String VERSION = "/api/v1/version";

    /** The answers that carry generated data, keyed by method and target, and the requests seen. */
    private final Routing routing = new Routing();
    private String base;
    private String host;

    /** Records every request and answers it with the response primed for its target. */
    ModuleDispatcherElement getModuleDispatcher() {
        return routing.dispatcher("/api/v1", HttpMethodMapper.GET);
    }

    @BeforeEach
    void start(URIBuilder uriBuilder) {
        URI root = uriBuilder.build();
        base = root.getScheme() + "://" + root.getHost() + ":" + root.getPort() + "/";
        host = CoreGenerators.lowerCaseWords(4, 16).next() + ".example";
    }

    /** @return a client of the mock server that carries no credential */
    private HttpClient unauthenticated() {
        return new HttpClient(HttpGenerators.endpointAt(URI.create(base + "api/v1")).next(), TokenSource.NONE,
                Map.of());
    }

    @Test
    @DisplayName("the probe sends no credential and leaves an absent answer as a value")
    void probeSendsNoCredentialAndLeavesUndetermined() {
        routing.on("GET", VERSION, Routing.json(200, "{\"version\":\"9.0.3+forgejo\"}"));
        var probe = new ForgejoHostProbe(origin -> unauthenticated());

        var detected = probe.probe("https://" + host + "/owner/repository.git");
        var unanswered = probe.probe("http://" + host + "/owner/repository.git");

        assertAll("the probe's absences",
                () -> assertTrue(detected.detected(), "the version document is detected"),
                () -> assertNull(routing.requests().getFirst().getHeaders().get("Authorization"),
                        "a probe request carries no credential"),
                () -> assertEquals(HostProbeResult.Kind.UNDETERMINED, unanswered.kind(),
                        "an absent answer is the undetermined value"));
    }

    @Test
    @DisplayName("the identity without a repository reports an empty permission map")
    void identityWithoutARepositoryReportsNoPermission() {
        routing.on("GET", "/api/v1/user", Routing.json(200,
                "{\"id\":1,\"login\":\"" + CoreGenerators.lowerCaseWords(4, 16).next() + "\"}"));
        var http = new HttpClient(HttpGenerators.endpointAt(URI.create(base + "api/v1")).next(),
                () -> Optional.of("token"), Map.of());
        var provider = new ForgejoCiProvider("https://codeberg.org", http);
        try {

            Result<Identity> result = provider.whoami(null);

            assertAll("the absent repository",
                    () -> assertTrue(result.isOk(), "an unnamed repository is no failure"),
                    () -> assertEquals(Map.of(), result.value().permissions(),
                            "an unnamed repository reports no permission"));
        } finally {
            http.close();
        }
    }

    @Test
    @DisplayName("an absent remote URL is undetermined, never an exception")
    void absentRemoteIsUndetermined() {
        var probe = new ForgejoHostProbe(origin -> unauthenticated());

        assertAll("the absent remote",
                () -> assertEquals(HostProbeResult.Kind.UNDETERMINED, probe.probe("").kind(),
                        "a blank remote is undetermined"),
                () -> assertEquals(HostProbeResult.Kind.UNDETERMINED, probe.probe("  ").kind(),
                        "a whitespace remote is undetermined"));
    }
}
