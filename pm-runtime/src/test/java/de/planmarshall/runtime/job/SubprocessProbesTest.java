/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import static de.planmarshall.runtime.test.ProcessLiveness.alive;
import static de.planmarshall.runtime.test.ProcessLiveness.awaitDead;
import static de.planmarshall.runtime.testing.generators.RuntimeGenerators.words;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.service.JobRunner.CancelCause;
import de.planmarshall.core.store.JobRecord.Scope;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.runtime.verify.StageCancellation;
import de.planmarshall.runtime.verify.StageJob;
import de.planmarshall.runtime.verify.StageJobOutcome;
import de.planmarshall.runtime.verify.StageTask;

/**
 * The probe adapter of the stage runner (PM-CLIENT-5, PM-EXEC-1, PM-EXEC-3, PM-EXEC-4) through the fake launcher
 * {@link FakePmExec}: it starts a probe under the fixed budget of its kind, reads its log as the output, and a probe that
 * never started — a missing executable or a refused verification — starts no process.
 * <p>
 * Contract literals that stay: the modes of the probe script, the launcher's environment path, the budget kind the test
 * lowers and the probe kinds of the tasks. The pidfile name is generated.
 */
@EnabledOnOs(OS.LINUX)
@EnableGeneratorController
@DisplayName("The probe adapter of the stage runner")
class SubprocessProbesTest {

    private static final Duration SETTLE_TIMEOUT = Duration.ofSeconds(30);
    private static final Scope MACHINE = new Scope(Scope.Type.MACHINE, null);

    private static final String PROBE_SCRIPT = """
            #!/bin/sh
            case "$1" in
              version) echo "probe 1.0"; exit 0 ;;
              hang) @SLEEP@ 120 ;;
              detach) @SETSID@ @SLEEP@ 120 & echo $! > @PIDFILE@; @SLEEP@ 1.5; exit 0 ;;
            esac
            exit 2
            """;

    private JobEnrolmentFixture fixture;
    private Path probe;
    private SubprocessJobRunner runner;
    private SubprocessProbes probes;
    private Path pidFile;

    @BeforeEach
    void setUp() throws IOException {
        fixture = new JobEnrolmentFixture();
        var environment = Map.of("PATH", "/usr/bin:/bin");
        pidFile = fixture.base.resolve(words().next() + ".pid");
        probe = fixture.base.resolve("found/probe");
        Files.createDirectories(probe.getParent());
        Files.writeString(probe, PROBE_SCRIPT.replace("@SLEEP@", FakePmExec.tool("sleep").toString())
                .replace("@SETSID@", FakePmExec.tool("setsid").toString())
                .replace("@PIDFILE@", pidFile.toString()));
        Files.setPosixFilePermissions(probe, PosixFilePermissions.fromString("rwx------"));
        var home = FakePmExec.install(fixture.base.resolve("home"), FakePmExec.Mode.REPORT);
        runner = SubprocessJobRunner.builder().base(fixture.base).lockManager(fixture.locks)
                .pipeline(fixture.pipeline()).launcher(new PmExecLauncher(home))
                .termination(new TerminationProtocol(ProcessGroupSignals.system()))
                .environment((job, jobId) -> environment).probeEnvironment((candidate, jobId) -> environment)
                .parser((kind, output, cut) -> {
                    throw new AssertionError("the output of a probe is left to the step that asked for it");
                }).primitives(request -> Optional.empty()).build();
        probes = SubprocessProbes.builder().runner(runner).scope(MACHINE).base(fixture.base).build();
    }

    @AfterEach
    void tearDown() {
        ProbeBudget.clearOverrides();
        for (var jobId : runner.runningJobs()) {
            runner.cancel(jobId, CancelCause.ENGINE_CANCEL);
            runner.awaitSettled(jobId, SETTLE_TIMEOUT);
        }
        fixture.close();
    }

    @Test
    @DisplayName("a successful probe's log is its output")
    void successfulProbeReadsItsLog() {
        StageJob job = probes.start(task("version"));

        var outcome = job.await(StageCancellation.none());

        assertAll(
                () -> assertEquals(StageJobOutcome.SUCCEEDED, outcome, "The declared exit code succeeds"),
                () -> assertTrue(job.output().contains("probe 1.0"), "The log is the probe's output"));
    }

    @Test
    @DisplayName("a settled probe's facts carry the exit code its record measured")
    void settledProbeCarriesItsExitCode() {
        StageJob job = probes.start(task("version"));

        job.await(StageCancellation.none());

        var facts = job.facts();
        assertAll(
                () -> assertEquals(0, facts.measuredExitCode(), "The probe's exit code is measured"),
                () -> assertTrue(facts.measuredEnvironmentNames().isEmpty(), "No environment was measured"),
                () -> assertNull(facts.settingsTimeoutsMillis(), "No settings timeout was measured"));
    }

    @Test
    @DisplayName("a missing executable starts no probe")
    void missingExecutableStartsNothing() {
        var task = new StageTask(VerificationStages.IDENTITY, ConsentKind.SCAN_HARNESSES,
                ProbeCandidate.Kind.VERSION, List.of(fixture.base.resolve("no-such-probe").toString()),
                fixture.base, null);

        StageJob job = probes.start(task);

        var outcome = job.await(StageCancellation.none());

        assertAll(
                () -> assertEquals(StageJobOutcome.FAILED, outcome, "A probe that never started failed"),
                () -> assertTrue(JobRecordStore.ofMachine(fixture.base).records().isEmpty(),
                        "No probe record was written"),
                () -> assertTrue(runner.runningJobs().isEmpty(), "No job is left running"));
    }

    @Test
    @DisplayName("a probe over its budget ends timed_out and its descendant with it")
    void overBudgetEndsTheProbeAndItsDescendant() throws Exception {
        // the test lowers the version budget so the timeout is observed without waiting the compiled 15 seconds
        ProbeBudget.override(ProbeCandidate.Kind.VERSION, 1L);

        var job = probes.start(task("detach"));
        var outcome = job.await(StageCancellation.none());
        var descendant = Long.parseLong(Files.readString(pidFile).trim());
        awaitDead(descendant);

        assertAll(
                () -> assertEquals(StageJobOutcome.TIMED_OUT, outcome, "The probe over budget timed out"),
                () -> assertFalse(alive(descendant), "The descendant is ended with the probe"),
                () -> assertTrue(runner.runningJobs().isEmpty(), "No job is left running"));
    }

    @Test
    @DisplayName("a cancel observes the probe's settlement before it answers")
    void aCancelObservesTheProbeSettlement() {
        var job = probes.start(task("hang"));

        var cancelled = job.cancel();

        assertAll(
                () -> assertTrue(cancelled, "The running probe was cancelled and its end observed"),
                () -> assertEquals("SIGTERM", job.signal(), "The settlement is read before the answer returns"),
                () -> assertTrue(runner.runningJobs().isEmpty(), "No job is left running"));
    }

    @Test
    @DisplayName("a cancel on an interrupted thread still observes the probe's settlement")
    void aCancelClearsAndRestoresTheInterruptFlag() {
        var job = probes.start(task("hang"));

        boolean cancelled;
        boolean restored;
        Thread.currentThread().interrupt();
        try {
            cancelled = job.cancel();
            restored = Thread.currentThread().isInterrupted();
        } finally {
            Thread.interrupted();
        }

        assertAll(
                () -> assertTrue(cancelled, "The probe's end is observed despite the interrupt"),
                () -> assertTrue(restored, "The interrupt is restored after the wait"),
                () -> assertEquals("SIGTERM", job.signal(), "The settlement is read before the answer returns"));
    }

    @Test
    @DisplayName("a worker task starts nothing on the probe adapter")
    void workerTaskStartsNothing() {
        var task = new StageTask(VerificationStages.LAUNCH, ConsentKind.VERIFY_HARNESS_PROFILE, null,
                List.of(probe.toString()), fixture.base, "a task");

        StageJob job = probes.start(task);

        assertEquals(StageJobOutcome.FAILED, job.await(StageCancellation.none()),
                "The probe adapter starts no worker job");
    }

    private StageTask task(String... arguments) {
        var argv = new ArrayList<String>();
        argv.add(probe.toString());
        argv.addAll(List.of(arguments));
        return new StageTask(VerificationStages.IDENTITY, ConsentKind.SCAN_HARNESSES, ProbeCandidate.Kind.VERSION,
                argv, fixture.base, null);
    }
}
