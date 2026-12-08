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
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import mockwebserver3.MockResponse;
import org.easymock.EasyMock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.StageEvaluation;
import de.planmarshall.core.profile.stage.StageStatus;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.testing.routing.Routing;

/**
 * The two stub providers the settings stage is built for (PM-CLIENT-5, Harness Profiles § Inline Settings;
 * PM-WATCH-CLIENT-17), written as test fixtures: one that answers only with the setting's authorization header and
 * answers the provider's default without it, and one that streams its body past the read bound. The fixture harness
 * calls both, measures the call, and writes the {@link SettingsReport} block the stage's evaluator reads, so the stage's
 * pass and its timeout rest on the stub providers' behaviour and on the measured call.
 * <p>
 * The slow stub's read bound is the fixture's own contract and not a rule the repository ships: this repository has no
 * read bound of its own (ADR runtime-worker/033), so the test says the fixture enforces the bound it is written with,
 * and the settings stage's own timeout rule is pinned in {@code SettingsStageTest} and {@code StageFactsTest}.
 * <p>
 * Contract literals that stay: the two paths, the status codes and the closed values of the settings block. The token the
 * setting carries is generated.
 */
@EnableMockWebServer
@EnableGeneratorController
@ModuleDispatcher
@DisplayName("The settings stage's stub providers")
class SettingsStubProviderTest {

    private static final String GUARDED = "/guarded";
    private static final String SLOW = "/slow";
    private static final String AUTHORIZATION = "Authorization";
    private static final long SLOW_BODY_DELAY_MILLIS = 2_000L;

    private final Routing routing = new Routing();
    private URI base;

    @TempDir
    private Path directory;

    ModuleDispatcherElement getModuleDispatcher() {
        return routing.dispatcher("/", HttpMethodMapper.GET);
    }

    @BeforeEach
    void start(URIBuilder uriBuilder) {
        base = uriBuilder.build().resolve("/");
    }

    @Test
    @DisplayName("the guarded provider measures the key's effect and the control's default")
    void guardedProviderMeasuresEffectAndControl() {
        var token = "Bearer " + Generators.letterStrings(8, 16).next();
        routing.on("GET", GUARDED, request -> new MockResponse.Builder()
                .code(token.equals(request.getHeaders().get(AUTHORIZATION)) ? 200 : 401)
                .body("ok")
                .build());

        var started = System.nanoTime();
        var withKey = call(GUARDED, Map.of(AUTHORIZATION, token), 2_000L);
        var timeoutMillis = Math.max(1L, (System.nanoTime() - started) / 1_000_000L);
        var control = call(GUARDED, Map.of(), 2_000L);

        var output = SettingsReport.MARKER + "\n"
                + "setting.credentials.effect=" + (withKey ? "observed" : "accepted") + "\n"
                + "setting.credentials.control=" + (control ? "missing" : "default") + "\n"
                + "setting.credentials.timeout_ms=" + timeoutMillis + "\n";
        var report = SettingsReport.parse(output);

        assertAll(
                () -> assertTrue(withKey, "The provider answers with the setting's header"),
                () -> assertFalse(control, "The provider answers its default without the setting"),
                () -> assertEquals(StageStatus.PASSED, evaluation(harness(), output).status(),
                        "The measured effect and control pass the stage"),
                () -> assertEquals(timeoutMillis, report.readings().get("credentials").timeoutMillis(),
                        "The measured timeout is the observation's"));
    }

    @Test
    @DisplayName("the slow stub's read bound is the fixture's own contract")
    void theStubReadBoundIsTheFixturesOwnContract() {
        routing.on("GET", SLOW, new MockResponse.Builder().code(200).body("ok")
                .bodyDelay((int) (SLOW_BODY_DELAY_MILLIS / 1_000L), TimeUnit.SECONDS).build());
        // The bound is a quarter of the stub's own delay: an enforced read is cut at the bound, an unenforced one
        // blocks until the body arrives and fails the elapsed assertion.
        var readBound = Math.max(1L, SLOW_BODY_DELAY_MILLIS / 4);
        var answered = new AtomicBoolean();
        var timedOut = new AtomicBoolean();
        var elapsedMillis = new AtomicLong();
        StageWorkerJobs.StreamFacts reader = EasyMock.createMock(StageWorkerJobs.StreamFacts.class);
        EasyMock.expect(reader.read(EasyMock.anyObject(StageTask.class), EasyMock.anyObject(Path.class)))
                .andAnswer(() -> slowRead(SLOW, "credentials", readBound, answered, timedOut, elapsedMillis)).once();
        EasyMock.replay(reader);
        var plan = SettingsStage.plan(harness(), List.of("credentials"));
        var facts = StageWorkerJobs.measuredFacts(JobRecord.Fate.SUCCEEDED, 0L, null, false,
                reader.read(plan.task(), directory.resolve("log")).withSettingsBudget(60_000L), false);
        var output = SettingsReport.MARKER + "\n"
                + "setting.credentials.effect=observed\n"
                + "setting.credentials.control=default\n";
        var evaluation = plan.evaluator().evaluate(StageObservation.builder()
                .stage(VerificationStages.SETTINGS)
                .outcome(StageJobOutcome.SUCCEEDED)
                .output(output)
                .facts(facts)
                .build());

        assertAll(
                () -> assertFalse(answered.get(), "The read bound cut the body before it arrived"),
                () -> assertTrue(timedOut.get(), "The read timed out at the bound, not on another failure"),
                () -> assertTrue(elapsedMillis.get() >= readBound / 2,
                        "The read spent time at the bound before it was cut"),
                () -> assertTrue(elapsedMillis.get() < SLOW_BODY_DELAY_MILLIS,
                        "The read bound was enforced"),
                () -> assertEquals(StageStatus.PASSED, evaluation.status(),
                        "The fixture's own bound is the only contract here"));
    }

    private boolean call(String path, Map<String, String> headers, long boundMillis) {
        try {
            var connection = (HttpURLConnection) base.resolve(path).toURL().openConnection();
            connection.setConnectTimeout((int) boundMillis);
            connection.setReadTimeout((int) boundMillis);
            headers.forEach(connection::setRequestProperty);
            var code = connection.getResponseCode();
            connection.getInputStream().readAllBytes();
            connection.disconnect();
            return code == 200;
        } catch (IOException _) {
            return false;
        }
    }

    /**
     * The adapter's stream measure over the slow stub: the read bound is what cuts the body, and the elapsed call is
     * the timeout the settings stage reads. A reader without the bound blocks until the body arrives, so the test's
     * elapsed assertion fails and the bound is proven enforced.
     */
    private StageFacts slowRead(String path, String key, long boundMillis, AtomicBoolean answered,
            AtomicBoolean timedOut, AtomicLong elapsedMillis) {
        var started = System.nanoTime();
        try {
            var connection = (HttpURLConnection) base.resolve(path).toURL().openConnection();
            connection.setConnectTimeout((int) boundMillis);
            connection.setReadTimeout((int) boundMillis);
            var code = connection.getResponseCode();
            connection.getInputStream().readAllBytes();
            connection.disconnect();
            answered.set(code == 200);
        } catch (SocketTimeoutException _) {
            answered.set(false);
            timedOut.set(true);
        } catch (IOException _) {
            answered.set(false);
        }
        elapsedMillis.set(Math.max(1L, (System.nanoTime() - started) / 1_000_000L));
        return StageFacts.builder()
                .resultParsed(true)
                .settingsTimeoutsMillis(Map.of(key, elapsedMillis.get()))
                .settingsBudgetMillis(60_000L)
                .build();
    }

    private StageEvaluation evaluation(StageHarness harness, String output) {
        return evaluation(harness, output, 1L);
    }

    private StageEvaluation evaluation(StageHarness harness, String output, Long timeoutMillis) {
        var plan = SettingsStage.plan(harness, List.of("credentials"));
        var facts = StageFacts.builder();
        if (timeoutMillis != null) {
            facts.settingsTimeoutsMillis(Map.of("credentials", timeoutMillis)).settingsBudgetMillis(60_000L);
        }
        var observation = StageObservation.builder()
                .stage(VerificationStages.SETTINGS)
                .outcome(StageJobOutcome.SUCCEEDED)
                .output(output)
                .facts(facts.build())
                .build();
        return plan.evaluator().evaluate(observation);
    }

    private StageHarness harness() {
        return StageHarness.builder()
                .harnessId("claude")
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
