/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.speech;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import de.planmarshall.core.service.JobRunner.CancelCause;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecordCodec;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.runtime.job.FakePmExec;
import de.planmarshall.runtime.job.JobConfinementComposer;
import de.planmarshall.runtime.job.JobEnrolmentFixture;
import de.planmarshall.runtime.job.JobEvidence;
import de.planmarshall.runtime.job.PmExecLauncher;
import de.planmarshall.runtime.job.ProcessGroupSignals;
import de.planmarshall.runtime.job.SpeechBudget;
import de.planmarshall.runtime.job.SubprocessJobRunner;
import de.planmarshall.runtime.job.TerminationProtocol;

/**
 * The local model's transcription (Model Work Specification § Speech Transcription (`transcribe`)): the bounds of a
 * recording, the recording on the program's standard input and its text from standard output, the failure answered
 * with its reason, nothing of the audio or the text kept in a log, the audit or a store, and the speech confinement
 * with no socket.
 */
@EnabledOnOs(OS.LINUX)
@DisplayName("Speech transcription")
class SpeechTranscriptionTest {

    private static final byte[] ECHO = "#!/bin/sh\ncat\n".getBytes(UTF_8);
    private static final byte[] FAILING = "#!/bin/sh\necho 'model error: missing file' >&2\nexit 1\n".getBytes(UTF_8);

    private JobEnrolmentFixture fixture;
    private Path program;
    private SubprocessJobRunner runner;

    @BeforeEach
    void setUp() throws IOException {
        fixture = new JobEnrolmentFixture();
        program = fixture.base.resolve("bin/whisper.cpp");
        Files.createDirectories(program.getParent());
        install(ECHO);
        var home = FakePmExec.install(fixture.base.resolve("home"), FakePmExec.Mode.REPORT);
        Map<String, String> environment = Map.of("PATH", "/usr/bin:/bin");
        runner = SubprocessJobRunner.builder().base(fixture.base).lockManager(fixture.locks)
                .pipeline(fixture.pipeline()).launcher(new PmExecLauncher(home))
                .termination(new TerminationProtocol(ProcessGroupSignals.system()))
                .environment((job, jobId) -> environment)
                .speechEnvironment((executable, jobId) -> environment)
                .parser((job, output, cut) -> JobEvidence.ParseResult.builder()
                        .successMarker(!output.isBlank()).diagnostics(0).contradictingEvidence(false).build())
                .primitives(request -> Optional.empty()).build();
    }

    private void install(byte[] content) throws IOException {
        Files.write(program, content);
        Files.setPosixFilePermissions(program, PosixFilePermissions.fromString("rwx------"));
    }

    private SpeechModelCheck.Result model() {
        return SpeechModelCheck.evaluate(program, SpeechModelCheck.digest(program), 8_000L, 10.0);
    }

    private SpeechTranscription transcription() {
        return new SpeechTranscription(runner, fixture.base);
    }

    @AfterEach
    void tearDown() {
        for (var jobId : runner.runningJobs()) {
            runner.cancel(jobId, CancelCause.ENGINE_CANCEL);
            runner.awaitSettled(jobId, Duration.ofSeconds(30));
        }
        fixture.close();
    }

    @Test
    @DisplayName("a recording over 120 seconds or 8 MB is refused invalid_arguments")
    void boundsRefuseInvalidArguments() {
        var overTime = TranscriptionBounds.violation(Duration.ofSeconds(121), 10L);
        var overSize = TranscriptionBounds.violation(Duration.ofSeconds(10), TranscriptionBounds.MAX_BYTES + 1);
        var within = TranscriptionBounds.violation(Duration.ofSeconds(120), TranscriptionBounds.MAX_BYTES);

        assertAll("a recording outside the bounds is refused invalid_arguments",
                () -> assertTrue(overTime.isPresent(), "a recording over 120 seconds is refused"),
                () -> assertEquals("invalid_arguments", overTime.orElseThrow().reasonCode(),
                        "the over-time refusal is invalid_arguments"),
                () -> assertEquals("invalid_arguments", overSize.orElseThrow().reasonCode(),
                        "the over-size refusal is invalid_arguments"),
                () -> assertTrue(within.isEmpty(), "a recording at both bounds is admitted"));
    }

    @Test
    @DisplayName("a recording is transcribed by the local model and the text is kept nowhere")
    void transcribesAndKeepsNothing() throws Exception {
        var recording = new SpeechTranscription.Recording("operator dictated words".getBytes(UTF_8),
                Duration.ofSeconds(3));

        var result = transcription().transcribeLocal(model(), recording);

        var text = assertInstanceOf(SpeechTranscription.Text.class, result, "the local model returns its text");
        var store = JobRecordStore.ofMachine(fixture.base);
        var jobRecord = store.records().getFirst();
        var log = Files.readString(store.logPath(jobRecord.jobId()));
        var written = new String(JobRecordCodec.write(jobRecord), UTF_8);
        assertAll("the text is kept nowhere",
                () -> assertEquals("operator dictated words", text.text(), "the text is the transcription"),
                () -> assertFalse(log.contains("operator dictated words"), "the log keeps no text"),
                () -> assertFalse(written.contains("operator dictated words"), "the record keeps no text"),
                () -> assertFalse(written.contains("\"audio\""), "the record carries no audio"),
                () -> assertEquals(SpeechBudget.TRANSCRIBE_SECONDS, jobRecord.budgetSeconds(),
                        "the job ran under the transcription timeout of 60 seconds"),
                () -> assertFalse(anyFileContains("operator dictated words"),
                        "no log, audit or store file keeps the text"));
    }

    private boolean anyFileContains(String text) throws IOException {
        try (Stream<Path> files = Files.walk(fixture.base)) {
            var regular = files.filter(Files::isRegularFile).toList();
            for (var file : regular) {
                try {
                    if (Files.readString(file).contains(text)) {
                        return true;
                    }
                } catch (IOException _) {
                    // a binary or locked file of the fixture cannot carry the text as UTF-8
                }
            }
        }
        return false;
    }

    @Test
    @DisplayName("a failed local model is answered with its reason and the log keeps no text")
    void failingModelAnsweredWithReason() throws Exception {
        install(FAILING);
        var recording = new SpeechTranscription.Recording("audio".getBytes(UTF_8), Duration.ofSeconds(1));

        var result = transcription().transcribeLocal(model(), recording);

        var refused = assertInstanceOf(SpeechTranscription.Refused.class, result, "the failing model is refused");
        var store = JobRecordStore.ofMachine(fixture.base);
        var log = Files.readString(store.logPath(store.records().getFirst().jobId()));
        assertAll("the failure carries its reason",
                () -> assertEquals("transcription_failed", refused.reasonCode(),
                        "the refusal is transcription_failed"),
                () -> assertTrue(refused.detail().contains("model error: missing file"),
                        "the reason names the model's own error"),
                () -> assertFalse(log.contains("model error: missing file"), "the log keeps no error text"));
    }

    @Test
    @DisplayName("a speech job's confinement lists no socket, so no outbound connection is reachable")
    void speechConfinementHasNoSocket() {
        var confinement = JobConfinementComposer.standard(fixture.base)
                .forSpeech(new JobId("s-0000000000000001"));

        assertAll("a speech job's confinement has no socket",
                () -> assertTrue(confinement.socketPaths().isEmpty(), "the socket list is empty"),
                () -> assertTrue(confinement.deniedPaths().contains(fixture.base.toAbsolutePath().normalize()),
                        "the runtime base is denied"));
    }
}
