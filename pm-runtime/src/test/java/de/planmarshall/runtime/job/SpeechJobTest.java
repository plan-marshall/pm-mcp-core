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

import static de.planmarshall.runtime.job.JobEnrolmentFixture.sha256;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import de.planmarshall.core.config.ConsentGate;
import de.planmarshall.core.service.JobRunner;
import de.planmarshall.core.service.JobRunner.CancelCause;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.JobRecord.Status;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.runtime.job.ProbeCandidate.DigestedFile;
import de.planmarshall.runtime.speech.SpeechLogs;

/**
 * Speech jobs of the subprocess runner (PM-EXEC-1, PM-EXEC-3, PM-EXEC-4) through the fake launcher
 * {@link FakePmExec}: a speech job runs in the machine scope under the fixed budget {@code speech:transcribe}, a
 * program whose digest changed is refused {@code executable_digest_mismatch}, and a job over its budget ends
 * {@code timed_out} without a retry.
 */
@EnabledOnOs(OS.LINUX)
@DisplayName("Speech jobs of SubprocessJobRunner")
class SpeechJobTest {

    private static final Duration SETTLE_TIMEOUT = Duration.ofSeconds(30);

    private static final ConsentGate.Decision CONSENT = ConsentGate.operatorAct();

    private static final ConsentGate.Decision DENIED = new ConsentGate.Decision(false, null);

    private static final String SPEECH_SCRIPT = """
            #!/bin/sh
            case "$1" in
              sleep) exec @SLEEP@ 120 ;;
              echo) shift; while [ "$#" -gt 0 ]; do if [ "$1" = "-f" ]; then cat "$2"; exit 0; fi; shift; done; exit 0 ;;
            esac
            exit 0
            """;

    private JobEnrolmentFixture fixture;
    private Path program;
    private Path home;
    private Map<String, String> environment;
    private SubprocessJobRunner runner;

    @BeforeEach
    void setUp() throws IOException {
        fixture = new JobEnrolmentFixture();
        program = fixture.base.resolve("bin/whisper");
        Files.createDirectories(program.getParent());
        Files.writeString(program, SPEECH_SCRIPT.replace("@SLEEP@", FakePmExec.tool("sleep").toString()));
        Files.setPosixFilePermissions(program, PosixFilePermissions.fromString("rwx------"));
        environment = Map.of("PATH", "/usr/bin:/bin");
        home = FakePmExec.install(fixture.base.resolve("home"), FakePmExec.Mode.REPORT);
        runner = runner();
    }

    private SubprocessJobRunner runner() {
        return SubprocessJobRunner.builder().base(fixture.base).lockManager(fixture.locks)
                .pipeline(fixture.pipeline()).launcher(new PmExecLauncher(home))
                .termination(new TerminationProtocol(ProcessGroupSignals.system()))
                .environment((job, jobId) -> environment)
                .speechEnvironment((executable, jobId) -> environment)
                .parser((job, output, cut) -> JobEvidence.ParseResult.builder()
                        .successMarker(!output.isBlank()).diagnostics(0).contradictingEvidence(false).build())
                .primitives(request -> Optional.empty()).build();
    }

    @AfterEach
    void tearDown() {
        SpeechBudget.clearOverride();
        for (var jobId : runner.runningJobs()) {
            runner.cancel(jobId, CancelCause.ENGINE_CANCEL);
            runner.awaitSettled(jobId, SETTLE_TIMEOUT);
        }
        fixture.close();
    }

    private DigestedFile digested() {
        return new DigestedFile(program, sha256(program));
    }

    private static String logText(Path log) {
        try {
            return Files.exists(log) ? Files.readString(log) : "<missing log>";
        } catch (IOException e) {
            return "<unreadable log: " + e.getMessage() + ">";
        }
    }

    private JobId started(SpeechStart request) {
        var result = runner.startSpeech(request, CONSENT);
        return assertInstanceOf(JobRunner.StartResult.Started.class, result, "the speech job should start").jobId();
    }

    @Test
    @DisplayName("a speech job without the operator's consent is refused and records nothing")
    void withoutConsentRefused() {
        var result = runner.startSpeech(new SpeechStart(digested(), List.of(), null), DENIED);

        var refused = assertInstanceOf(JobRunner.StartResult.Refused.class, result,
                "a speech job without consent is refused");
        assertAll("the speech job refuses without consent",
                () -> assertEquals(SubprocessJobRunner.CONSENT_REQUIRED, refused.reason(),
                        "the refusal is consent_required"),
                () -> assertTrue(JobRecordStore.ofMachine(fixture.base).records().isEmpty(),
                        "no record is written without consent"));
    }

    private JobRecord settled(JobId jobId) {
        return runner.awaitSettled(jobId, SETTLE_TIMEOUT)
                .orElseThrow(() -> new AssertionError("speech job %s did not settle".formatted(jobId)));
    }

    @Test
    @DisplayName("a speech job over its budget ends timed_out and is not started again")
    void overBudgetTimesOut() {
        SpeechBudget.override(1L);
        var jobId = started(new SpeechStart(digested(), List.of("sleep"), null));

        var settled = settled(jobId);

        var store = JobRecordStore.ofMachine(fixture.base);
        var logText = logText(store.logPath(jobId));
        assertAll("a speech job over budget times out without a retry: " + settled.exitCode() + " " + logText,
                () -> assertEquals(JobId.Kind.SPEECH, jobId.kind(), "the id is of the speech kind"),
                () -> assertEquals(Fate.TIMED_OUT, settled.fate(), "the speech job over budget timed out"),
                () -> assertEquals(3, settled.outcomeRow(), "the timeout is row 3"),
                () -> assertEquals("speech:transcribe", settled.budgetKey(), "the budget key is speech:transcribe"),
                () -> assertEquals(1L, settled.budgetSeconds(), "the record carries the lowered budget"),
                () -> assertEquals(JobRecord.Scope.Type.MACHINE, settled.scope().type(),
                        "the speech job runs in the machine scope"),
                () -> assertEquals(Optional.of(settled), store.read(jobId), "the record lies in the machine store"),
                () -> assertEquals(1, store.records().size(), "no retry leaves one record"),
                () -> assertTrue(runner.runningJobs().isEmpty(), "no job is left running"));
    }

    @Test
    @DisplayName("a speech job whose program changed after its check is refused and records nothing spawned")
    void digestMismatch() throws Exception {
        var candidate = digested();
        Files.writeString(program, SPEECH_SCRIPT + "# changed\n");

        var result = runner.startSpeech(new SpeechStart(candidate, List.of("echo"), null), CONSENT);

        var refused = assertInstanceOf(JobRunner.StartResult.Refused.class, result, "the changed program is refused");
        var records = JobRecordStore.ofMachine(fixture.base).records();
        assertAll("a changed program is refused and recorded refused",
                () -> assertEquals("executable_digest_mismatch", refused.reason(),
                        "the refusal is executable_digest_mismatch"),
                () -> assertEquals(1, records.size(), "one refusal record is written"),
                () -> assertEquals(Status.REFUSED, records.getFirst().status(), "the record's status is refused"),
                () -> assertEquals(Fate.REFUSED, records.getFirst().fate(), "the record's fate is refused"),
                () -> assertFalse(Files.exists(JobRecordStore.ofMachine(fixture.base)
                        .logPath(records.getFirst().jobId())), "no job log shows nothing was spawned"));
    }

    @Test
    @DisplayName("a speech start that throws removes the staged recording, wrapper and log")
    void failedStartRemovesStagedFiles() throws Exception {
        var failing = SubprocessJobRunner.builder().base(fixture.base).lockManager(fixture.locks)
                .pipeline(fixture.pipeline()).launcher(new PmExecLauncher(home))
                .termination(new TerminationProtocol(ProcessGroupSignals.system()))
                .environment((job, jobId) -> environment)
                .speechEnvironment((executable, jobId) -> {
                    try {
                        Files.writeString(SpeechLogs.stderrFile(Path.of("/tmp"), jobId), "stderr");
                    } catch (IOException e) {
                        throw new AssertionError("the stderr fixture cannot be written", e);
                    }
                    throw new IllegalStateException("the speech environment cannot be composed");
                })
                .parser((job, output, cut) -> JobEvidence.ParseResult.builder()
                        .successMarker(!output.isBlank()).diagnostics(0).contradictingEvidence(false).build())
                .primitives(request -> Optional.empty()).build();
        var request = new SpeechStart(digested(), List.of("echo"),
                "staged recording".getBytes(StandardCharsets.UTF_8));

        assertThrows(IllegalStateException.class, () -> failing.startSpeech(request, CONSENT),
                "the failed speech start rethrows its failure");
        var store = JobRecordStore.ofMachine(fixture.base);
        var records = store.records();
        var jobPrivate = fixture.base.toRealPath().resolve("run").resolve("jobs")
                .resolve(records.getFirst().jobId().value()).resolve("cwd");

        assertAll("a failed speech start removes what it staged",
                () -> assertEquals(1, records.size(), "the started job has a record"),
                () -> assertFalse(Files.exists(jobPrivate.resolve("recording.wav")), "the recording is removed"),
                () -> assertFalse(Files.exists(jobPrivate.resolve("speech-wrapper.sh")), "the wrapper is removed"),
                () -> assertFalse(Files.exists(store.logPath(records.getFirst().jobId())),
                        "the speech log is removed"),
                () -> assertFalse(Files.exists(SpeechLogs.stderrFile(Path.of("/tmp"), records.getFirst().jobId())),
                        "the stderr file in the temp directory is removed"));
    }

    @Test
    @DisplayName("a symlinked speech program is refused the same way as a changed digest")
    void symlinkedProgramRefused() throws Exception {
        var target = fixture.base.resolve("target-whisper.cpp");
        Files.writeString(target, SPEECH_SCRIPT.replace("@SLEEP@", FakePmExec.tool("sleep").toString()));
        Files.setPosixFilePermissions(target, PosixFilePermissions.fromString("rwx------"));
        var link = fixture.base.resolve("bin/link-whisper.cpp");
        Files.createSymbolicLink(link, target);

        var result = runner.startSpeech(new SpeechStart(new DigestedFile(link, sha256(target)),
                List.of("echo"), null), CONSENT);

        var refused = assertInstanceOf(JobRunner.StartResult.Refused.class, result,
                "the symlinked program is refused");
        var records = JobRecordStore.ofMachine(fixture.base).records();
        assertAll("a symlinked program is refused and recorded refused",
                () -> assertEquals("executable_digest_mismatch", refused.reason(),
                        "the refusal is executable_digest_mismatch"),
                () -> assertEquals(Status.REFUSED, records.getFirst().status(),
                        "the record's status is refused"));
    }

    @Test
    @DisplayName("a speech job's stdin reaches the program and its stdout is the text")
    void standardInputAndOutput() {
        var jobId = started(new SpeechStart(digested(), List.of("echo"),
                "hello transcription".getBytes(StandardCharsets.UTF_8)));

        var settled = settled(jobId);
        var log = JobRecordStore.ofMachine(fixture.base).logPath(jobId);
        var logText = logText(log);

        assertAll("the speech job succeeded under its fixed budget: " + settled.exitCode() + " " + logText,
                () -> assertEquals(Fate.SUCCEEDED, settled.fate(), "the echo program succeeded"),
                () -> assertEquals(7, settled.outcomeRow(), "the success is row 7"),
                () -> assertEquals(SpeechBudget.TRANSCRIBE_SECONDS, settled.budgetSeconds(),
                        "the budget is the transcribed fixed 60 seconds"),
                () -> assertTrue(Files.readString(log).contains("hello transcription"),
                        "the text is read from the program's standard output"));
    }
}
