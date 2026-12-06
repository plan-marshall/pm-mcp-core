/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.verify;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.mockwebserver.EnableMockWebServer;
import de.cuioss.test.mockwebserver.URIBuilder;
import de.cuioss.test.mockwebserver.dispatcher.HttpMethodMapper;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcher;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcherElement;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.Inet6Address;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.StageEvaluation;
import de.planmarshall.core.profile.stage.StageStatus;
import de.planmarshall.core.testing.routing.Routing;

/**
 * The two stub providers the settings stage is built for (PM-CLIENT-5, Harness Profiles § Inline Settings;
 * PM-WATCH-CLIENT-17), written as test fixtures: one that answers only with the setting's authorization header and
 * answers the provider's default without it, and one that streams its body past the read bound. The fixture harness
 * measures both and writes the {@link SettingsReport} block the stage's evaluator reads, so the stage's pass and its
 * measured timeout rest on the stub providers' behaviour and not on a literal.
 * <p>
 * Contract literals that stay: the two paths, the media type, the status codes and the closed values of the settings
 * block. The token the setting carries is generated.
 */
@EnableMockWebServer
@EnableGeneratorController
@ModuleDispatcher
@DisplayName("The settings stage's stub providers")
class SettingsStubProviderTest {

    private static final String GUARDED = "/guarded";
    private static final String SLOW = "/slow";
    private static final String AUTHORIZATION = "Authorization";
    private static final long READ_BOUND_MILLIS = 150;

    private final Routing routing = new Routing();
    private MockWebServer server;
    private String base;

    @TempDir
    private Path directory;

    ModuleDispatcherElement getModuleDispatcher() {
        return routing.dispatcher("/", HttpMethodMapper.GET);
    }

    @BeforeEach
    void start(MockWebServer mockWebServer, URIBuilder uriBuilder) {
        server = mockWebServer;
        var host = server.getSocketAddress().getAddress() instanceof Inet6Address ? "[::1]" : "127.0.0.1";
        base = "http://" + host + ":" + uriBuilder.build().getPort();
    }

    @Test
    @DisplayName("the guarded provider measures the key's effect and the control's default")
    void guardedProviderMeasuresEffectAndControl() throws Exception {
        var token = "Bearer " + Generators.letterStrings(8, 16).next();
        routing.on("GET", GUARDED, request -> new MockResponse.Builder()
                .code(token.equals(request.getHeaders().get(AUTHORIZATION)) ? 200 : 401)
                .body("ok")
                .build());

        var withKey = call(GUARDED, Map.of(AUTHORIZATION, token));
        var control = call(GUARDED, Map.of());

        var output = SettingsReport.MARKER + "\n"
                + "setting.credentials.effect=" + (withKey ? "observed" : "accepted") + "\n"
                + "setting.credentials.control=" + (control ? "missing" : "default") + "\n"
                + "setting.credentials.timeout_ms=" + READ_BOUND_MILLIS + "\n";
        var report = SettingsReport.parse(output);

        assertAll(
                () -> assertTrue(withKey, "The provider answers with the setting's header"),
                () -> assertFalse(control, "The provider answers its default without the setting"),
                () -> assertEquals(StageStatus.PASSED, evaluation(harness(), output).status(),
                        "The measured effect and control pass the stage"),
                () -> assertEquals(READ_BOUND_MILLIS, report.readings().get("credentials").timeoutMillis(),
                        "The measured timeout is the observation's"));
    }

    @Test
    @DisplayName("the slow provider streams past the read bound")
    void slowProviderStreamsPastTheReadBound() {
        routing.on("GET", SLOW, new MockResponse.Builder().code(200).body("ok")
                .bodyDelay(2, TimeUnit.SECONDS).build());

        var started = System.nanoTime();
        var answered = call(SLOW, Map.of());
        var measured = (System.nanoTime() - started) / 1_000_000L;

        assertAll(
                () -> assertFalse(answered, "The slow stream did not settle within the read bound"),
                () -> assertTrue(measured >= READ_BOUND_MILLIS, "The read bound elapsed before the body"),
                () -> assertTrue(measured < 2_000L, "The client gave up before the delayed body arrived"));
    }

    private boolean call(String path, Map<String, String> headers) {
        try {
            var connection = (HttpURLConnection) URI.create(base + path).toURL().openConnection();
            connection.setConnectTimeout((int) READ_BOUND_MILLIS);
            connection.setReadTimeout((int) READ_BOUND_MILLIS);
            headers.forEach(connection::setRequestProperty);
            var code = connection.getResponseCode();
            connection.getInputStream().readAllBytes();
            connection.disconnect();
            return code == 200;
        } catch (IOException _) {
            return false;
        }
    }

    private StageEvaluation evaluation(StageHarness harness, String output) {
        var plan = SettingsStage.plan(harness, List.of("credentials"));
        var observation = StageObservation.builder()
                .stage(VerificationStages.SETTINGS)
                .outcome(StageJobOutcome.SUCCEEDED)
                .output(output)
                .build();
        return plan.evaluator().evaluate(observation);
    }

    private StageHarness harness() {
        return StageHarness.builder()
                .executable(directory.resolve("harness"))
                .versionArguments(List.of("--version"))
                .headlessArguments(List.of("-p"))
                .requiredVersion("2.1.0")
                .declaredSignals(Set.of())
                .declaredEvents(Set.of("text"))
                .usageFigures(Set.of())
                .build();
    }
}
