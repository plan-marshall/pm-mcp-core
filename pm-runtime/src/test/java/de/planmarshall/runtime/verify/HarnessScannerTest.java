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

import static de.planmarshall.runtime.testing.generators.RuntimeGenerators.words;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.profile.HarnessProbe;
import de.planmarshall.core.profile.HarnessScan;

/**
 * The harness scan and the login and model probes against the scripted fixture harness (PM-CLIENT-5, Harness Profiles §
 * Harness Scan, § Login Probe): a refused consent starts nothing, a failed probe is read as not found or not passed, and
 * the version probe's output feeds the candidate's version and its supported flag.
 * <p>
 * Contract literals that stay: the harness id, the supported range, the version the fixture probe prints and the probe
 * kinds of the tasks. The display name and the install hint are generated.
 */
@EnableGeneratorController
@DisplayName("The harness scanner")
class HarnessScannerTest {

    private static final String HARNESS = "claude";

    @TempDir
    private Path directory;

    @Test
    @DisplayName("a version probe's output feeds the candidate")
    void versionProbeFeedsTheCandidate() throws Exception {
        var scanner = scanner(task -> new Response(StageJobOutcome.SUCCEEDED, "claude-code 2.1.0"));

        var scan = scanner.scan(List.of(target(HARNESS, ">=2.0.0 <3.0.0")));

        var candidate = scan.candidates().getFirst();
        assertAll(
                () -> assertTrue(candidate.found(), "A probed harness is found"),
                () -> assertEquals("2.1.0", candidate.version(), "The probe's version is read"),
                () -> assertTrue(candidate.supported(), "The version lies in the supported range"),
                () -> assertTrue(candidate.selectable(), "A supported worker harness is selectable"));
    }

    @Test
    @DisplayName("a refused consent starts no probe")
    void refusedConsentStartsNothing() throws Exception {
        var started = new ArrayList<StageTask>();
        var scanner = new HarnessScanner(workers(task -> {
            started.add(task);
            return new Response(StageJobOutcome.SUCCEEDED, "2.1.0");
        }), StageConsent.nothing());

        var scan = scanner.scan(List.of(target(HARNESS, ">=2.0.0 <3.0.0")));
        var probe = scanner.login(List.of(target(HARNESS, ">=2.0.0 <3.0.0")));
        var models = scanner.models(List.of(target(HARNESS, ">=2.0.0 <3.0.0")));

        assertAll(
                () -> assertTrue(started.isEmpty(), "A refused consent starts no probe job"),
                () -> assertFalse(scan.candidates().getFirst().found(), "A harness nothing probed is not found"),
                () -> assertEquals(List.of(HARNESS), probe.failed(), "A refused login probe counts as failed"),
                () -> assertEquals(List.of(HARNESS), models, "A refused model probe counts as failed"));
    }

    @Test
    @DisplayName("a failed version probe reads the harness as not found")
    void failedVersionProbeIsNotFound() throws Exception {
        var scanner = scanner(task -> new Response(StageJobOutcome.TIMED_OUT, "2.1.0"));

        var scan = scanner.scan(List.of(target(HARNESS, ">=2.0.0 <3.0.0")));

        var candidate = scan.candidates().getFirst();
        assertAll(
                () -> assertFalse(candidate.found(), "A timed-out version probe finds nothing"),
                () -> assertEquals(HarnessScan.Outcome.NONE_FOUND, scan.outcome(), "The scan found nothing"));
    }

    @Test
    @DisplayName("output without a version reads the harness as not found")
    void outputWithoutVersionIsNotFound() throws Exception {
        var scanner = scanner(task -> new Response(StageJobOutcome.SUCCEEDED, "no version here"));

        var scan = scanner.scan(List.of(target(HARNESS, ">=2.0.0 <3.0.0")));

        assertFalse(scan.candidates().getFirst().found(), "An output without a version finds nothing");
    }

    @Test
    @DisplayName("a version outside the range is found but not supported")
    void versionOutsideTheRangeIsUnsupported() throws Exception {
        var scanner = scanner(task -> new Response(StageJobOutcome.SUCCEEDED, "4.0.0"));

        var candidate = scanner.scan(List.of(target(HARNESS, ">=2.0.0 <3.0.0"))).candidates().getFirst();

        assertAll(
                () -> assertTrue(candidate.found(), "The executable was found"),
                () -> assertFalse(candidate.supported(), "The version lies outside the range"),
                () -> assertFalse(candidate.selectable(), "An unsupported harness is not selectable"));
    }

    @Test
    @DisplayName("the login probe names the harness that failed")
    void loginProbeNamesTheFailedHarness() throws Exception {
        var other = "codex";
        var scanner = scanner(task -> task.argv().getFirst().contains(other)
                ? new Response(StageJobOutcome.FAILED, "")
                : new Response(StageJobOutcome.SUCCEEDED, "ok"));

        var probe = scanner.login(List.of(target(HARNESS, ">=2.0.0 <3.0.0"), target(other, ">=1.0.0")));

        assertAll(
                () -> assertEquals(List.of(other), probe.failed(), "The failed harness is named alone"),
                () -> assertEquals(HarnessProbe.Outcome.ONE_FAILED, probe.outcome(), "One of two probes failed"));
    }

    @Test
    @DisplayName("the model probe names the harness that failed")
    void modelProbeNamesTheFailedHarness() throws Exception {
        var other = "codex";
        var scanner = scanner(task -> task.argv().getFirst().contains(other)
                ? new Response(StageJobOutcome.FAILED, "")
                : new Response(StageJobOutcome.SUCCEEDED, "model"));

        var failed = scanner.models(List.of(target(HARNESS, ">=2.0.0 <3.0.0"), target(other, ">=1.0.0")));

        assertEquals(List.of(other), failed, "The model probe names the failed harness");
    }

    @Test
    @DisplayName("every probe names the consent it needs")
    void everyProbeNamesItsConsent() throws Exception {
        var started = new ArrayList<StageTask>();
        var scanner = new HarnessScanner(workers(task -> {
            started.add(task);
            return new Response(StageJobOutcome.SUCCEEDED, "2.1.0");
        }), StageConsent.all());

        scanner.scan(List.of(target(HARNESS, ">=2.0.0 <3.0.0")));
        scanner.login(List.of(target(HARNESS, ">=2.0.0 <3.0.0")));
        scanner.models(List.of(target(HARNESS, ">=2.0.0 <3.0.0")));

        assertAll(
                () -> assertEquals(ConsentKind.SCAN_HARNESSES,
                        started.get(0).consent(), "The version probe needs the scan consent"),
                () -> assertEquals(ConsentKind.PROBE_HARNESS_LOGIN,
                        started.get(1).consent(), "The login probe needs the login consent"),
                () -> assertEquals(ConsentKind.PROBE_HARNESS_MODELS,
                        started.get(2).consent(), "The model probe needs the model consent"));
    }

    private HarnessScanner scanner(Function<StageTask, Response> responses) {
        return new HarnessScanner(workers(responses), StageConsent.all());
    }

    private HarnessTarget target(String harnessId, String range) {
        return HarnessTarget.builder()
                .harnessId(harnessId)
                .displayName(words().next())
                .executable(directory.resolve(harnessId))
                .versionArguments(List.of("--version"))
                .loginArguments(List.of("-p", "hi"))
                .modelsArguments(List.of("models"))
                .supportedVersions(range)
                .workerEligible(true)
                .installHint(words().next())
                .build();
    }

    private static StageWorkers workers(Function<StageTask, Response> responses) {
        StageWorkers workers = EasyMock.createMock(StageWorkers.class);
        try {
            EasyMock.expect(workers.start(EasyMock.anyObject(StageTask.class))).andAnswer(() -> {
                var task = (StageTask) EasyMock.getCurrentArguments()[0];
                var response = responses.apply(task);
                StageJob job = EasyMock.createNiceMock(StageJob.class);
                EasyMock.expect(job.await(EasyMock.anyObject(StageCancellation.class))).andReturn(response.outcome());
                EasyMock.expect(job.output()).andReturn(response.output()).anyTimes();
                EasyMock.replay(job);
                return job;
            }).anyTimes();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        EasyMock.replay(workers);
        return workers;
    }

    /** The scripted answer of the fixture harness to one probe. */
    private record Response(StageJobOutcome outcome, String output) {
    }
}
