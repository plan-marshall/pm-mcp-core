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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import de.planmarshall.core.config.ConsentGate;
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

    private static final byte[] ECHO = "#!/bin/sh\nwhile [ \"$#\" -gt 0 ]; do if [ \"$1\" = \"-f\" ]; then cat \"$2\"; exit 0; fi; shift; done\n"
            .getBytes(UTF_8);
    private static final byte[] FAILING = "#!/bin/sh\necho 'model error: missing file' >&2\nexit 1\n".getBytes(UTF_8);
    private static final ConsentGate.Decision CONSENT = ConsentGate.operatorAct();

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

        var result = transcription().transcribe(model(), recording, CONSENT);

        var text = assertInstanceOf(SpeechTranscription.Text.class, result,
                "the local model returns its text");
        var store = JobRecordStore.ofMachine(fixture.base);
        var jobRecord = store.records().getFirst();
        var log = Files.readString(store.logPath(jobRecord.jobId()));
        var written = new String(JobRecordCodec.write(jobRecord), UTF_8);
        assertAll("the text is kept nowhere",
                () -> assertEquals("operator dictated words", text.text(), "the text is the transcription"),
                () -> assertFalse(log.contains("operator dictated words"), "the log keeps no text"),
                () -> assertFalse(written.contains("operator dictated words"), "the record keeps no text"),
                () -> assertFalse(written.contains("\"audio\""), "the record carries no audio"),
                () -> assertFalse(Files.exists(runner.speechStderrFile(jobRecord.jobId())),
                        "the stderr file in the system temp directory is removed"),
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

        var result = transcription().transcribe(model(), recording, CONSENT);

        var refused = assertInstanceOf(SpeechTranscription.Refused.class, result, "the failing model is refused");
        var store = JobRecordStore.ofMachine(fixture.base);
        var log = Files.readString(store.logPath(store.records().getFirst().jobId()));
        assertAll("the failure carries its closed reason and never the output",
                () -> assertEquals("transcription_failed", refused.reasonCode(),
                        "the refusal is transcription_failed"),
                () -> assertFalse(refused.detail().contains("model error: missing file"),
                        "the reason never carries the program's output"),
                () -> assertFalse(log.contains("model error: missing file"), "the log keeps no error text"));
    }

    @Test
    @DisplayName("the local method is refused with a named reason code until the launcher can refuse connections")
    void localMethodRefusedWithNamedCode() {
        var result = transcription().transcribeLocal(model(),
                new SpeechTranscription.Recording("audio".getBytes(UTF_8), Duration.ofSeconds(1)));

        var refused = assertInstanceOf(SpeechTranscription.Refused.class, result, "the local method is refused");
        assertAll("the local method is refused with its named reason code",
                () -> assertEquals(SpeechTranscription.LOCAL_TRANSCRIPTION_UNAVAILABLE, refused.reasonCode(),
                        "the refusal names the unavailable local method"));
    }

    @Test
    @DisplayName("the recording reaches the program byte for byte, including bytes above 0x7F")
    void binaryRecordingByteForByte() throws Exception {
        var expected = fixture.base.resolve("recording-expected.bin");
        var bytes = new byte[]{0x52, 0x49, 0x46, 0x46, 0x00, (byte) 0x80, (byte) 0xFF, 0x01, (byte) 0xC3};
        Files.write(expected, bytes);
        install(("#! /bin/sh\nwhile [ \"$#\" -gt 0 ]; do if [ \"$1\" = \"-f\" ]; then "
                + "cmp \"$2\" \"" + expected + "\" && echo ok && exit 0; exit 2; fi; shift; done\n")
                .getBytes(UTF_8));

        var result = transcription().transcribe(model(),
                new SpeechTranscription.Recording(bytes, Duration.ofSeconds(1)), CONSENT);

        var text = assertInstanceOf(SpeechTranscription.Text.class, result, "the binary recording is transcribed");
        assertEquals("ok", text.text(), "the program received every byte unchanged");
    }

    @Test
    @DisplayName("stderr never becomes the transcript and an exit-zero silent run is no success")
    void stderrNeverTranscriptAndSilentRunFails() throws Exception {
        install("#!/bin/sh\nwhile [ \"$#\" -gt 0 ]; do if [ \"$1\" = \"-f\" ]; then pass=\"$2\"; fi; shift; done\n"
                .getBytes(UTF_8));
        var noisy = fixture.base.resolve("noisy.sh");
        Files.writeString(noisy, "#!/bin/sh\necho noise >&2\necho text\n");
        Files.setPosixFilePermissions(noisy, PosixFilePermissions.fromString("rwx------"));
        Files.write(program, Files.readAllBytes(noisy));
        var withStderr = assertInstanceOf(SpeechTranscription.Text.class,
                transcription().transcribe(model(),
                        new SpeechTranscription.Recording("audio".getBytes(UTF_8), Duration.ofSeconds(1)), CONSENT),
                "the stdout text is the transcript");
        assertEquals("text", withStderr.text(), "stderr is not part of the transcript");

        Files.writeString(program, "#!/bin/sh\nexit 0\n");
        Files.setPosixFilePermissions(program, PosixFilePermissions.fromString("rwx------"));
        var silent = transcription().transcribe(model(),
                new SpeechTranscription.Recording("audio".getBytes(UTF_8), Duration.ofSeconds(1)), CONSENT);
        var refused = assertInstanceOf(SpeechTranscription.Refused.class, silent,
                "exit zero with empty stdout is not a success");
        assertAll("a silent exit-zero run is refused with a closed reason code",
                () -> assertEquals("transcription_failed", refused.reasonCode(),
                        "the silent run is transcription_failed"),
                () -> assertFalse(refused.detail().contains("noise"), "the reason never carries program output"));
    }

    @Test
    @DisplayName("the transcript leaves the log even when the log is not UTF-8 and holds no newline")
    void scrubHandlesBytesAndNoNewline() throws Exception {
        install(ECHO);
        var store = JobRecordStore.ofMachine(fixture.base);
        var result = transcription().transcribe(model(),
                new SpeechTranscription.Recording("binary \u0080\u00ff text".getBytes(UTF_8), Duration.ofSeconds(1)),
                CONSENT);
        assertInstanceOf(SpeechTranscription.Text.class, result, "the transcribed text is returned");
        var jobId = store.records().getFirst().jobId();
        var logBytes = Files.readAllBytes(store.logPath(jobId));
        assertFalse(new String(logBytes, UTF_8).contains("binary"), "the transcript is scrubbed from the log");
        var noNewline = fixture.base.resolve("no-newline.log");
        Files.write(noNewline, new byte[]{(byte) 0xFF, (byte) 0xFE, 0x00});
        Files.write(store.logPath(jobId), new byte[]{(byte) 0xFF, (byte) 0xFE, 0x00});
        var after = SpeechLogs.scrub(fixture.base, store, jobId);
        assertAll("a non-UTF-8 log with no newline is scrubbed to nothing",
                () -> assertEquals("", after, "no output is read from the binary log"),
                () -> assertEquals(0, Files.size(store.logPath(jobId)), "the binary content is removed"));
    }

    @Test
    @DisplayName("the startup sweep scrubs a transcript a crashed runtime left")
    void startupSweepRemovesCrashedTranscript() throws Exception {
        install(ECHO);
        transcription().transcribe(model(),
                new SpeechTranscription.Recording("crash transcript".getBytes(UTF_8), Duration.ofSeconds(1)), CONSENT);
        var store = JobRecordStore.ofMachine(fixture.base);
        var jobId = store.records().getFirst().jobId();
        var launchReport = Files.readAllBytes(store.logPath(jobId));
        Files.write(store.logPath(jobId), concat(launchReport, "\nleft transcript".getBytes(UTF_8)));

        SpeechTranscription.sweepLogs(fixture.base);

        assertFalse(Files.readString(store.logPath(jobId)).contains("left transcript"),
                "the startup sweep removes a leftover transcript");
    }

    private static byte[] concat(byte[] first, byte[] second) {
        var result = new byte[first.length + second.length];
        System.arraycopy(first, 0, result, 0, first.length);
        System.arraycopy(second, 0, result, first.length, second.length);
        return result;
    }

    @Test
    @DisplayName("the local refusal leaves the provider path unchanged as control")
    void localRefusalLeavesProviderPathUnchanged() {
        var refused = assertInstanceOf(SpeechTranscription.Refused.class,
                transcription().transcribeLocal(model(),
                        new SpeechTranscription.Recording("audio".getBytes(UTF_8), Duration.ofSeconds(1))),
                "the local method is refused");
        var providerUrl = SpeechProviderClient.uri("https://speech.example.test");
        assertAll("the local refusal leaves the provider path unchanged",
                () -> assertEquals(SpeechTranscription.LOCAL_TRANSCRIPTION_UNAVAILABLE, refused.reasonCode(),
                        "the local method names its refusal"),
                () -> assertEquals("https://speech.example.test" + SpeechProviderClient.PATH,
                        providerUrl.toString(), "the provider path is unchanged"));
    }

    @Test
    @DisplayName("a denied consent opens no speech job")
    void deniedConsentOpensNoJob() {
        var result = transcription().transcribe(model(),
                new SpeechTranscription.Recording("audio".getBytes(UTF_8), Duration.ofSeconds(1)),
                new ConsentGate.Decision(false, null));
        var refused = assertInstanceOf(SpeechTranscription.Refused.class, result, "the denied start is refused");
        assertAll("a denied consent opens no speech job",
                () -> assertEquals("transcription_failed", refused.reasonCode(),
                        "a denied consent refuses the transcription"),
                () -> assertTrue(refused.detail().contains(SubprocessJobRunner.CONSENT_REQUIRED),
                        "the refusal names the missing consent"),
                () -> assertTrue(JobRecordStore.ofMachine(fixture.base).records().isEmpty(),
                        "no record is written without consent"));
    }

    @Test
    @DisplayName("an interrupted wait removes the stderr file in the system temporary directory")
    void interruptedWaitRemovesStderrFile() throws Exception {
        install("#!/bin/sh\necho model error >&2\nsleep 30\n".getBytes(UTF_8));
        var store = JobRecordStore.ofMachine(fixture.base);
        var outcome = new AtomicReference<SpeechTranscription.Result>();
        var thread = new Thread(() -> outcome.set(transcription().transcribe(model(),
                new SpeechTranscription.Recording("audio".getBytes(UTF_8), Duration.ofSeconds(1)), CONSENT)));
        thread.start();
        var deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        Path stderr = null;
        while (System.nanoTime() < deadline) {
            var records = store.records();
            if (!records.isEmpty()) {
                var candidate = runner.speechStderrFile(records.getFirst().jobId());
                if (Files.exists(candidate)) {
                    stderr = candidate;
                    break;
                }
            }
            LockSupport.parkNanos(20_000_000L);
        }
        if (stderr == null) {
            thread.interrupt();
        }
        assertNotNull(stderr, "the wrapper writes its stderr file before the interrupt");
        thread.interrupt();
        thread.join(Duration.ofSeconds(20).toMillis());
        var finalStderr = stderr;
        assertAll("an interrupted wait removes the stderr file",
                () -> assertInstanceOf(SpeechTranscription.Refused.class, outcome.get(), "the wait was interrupted"),
                () -> assertFalse(Files.exists(finalStderr), "the stderr file is removed"));
    }

    @Test
    @DisplayName("a settlement failure removes the stderr file in the system temporary directory")
    void settlementFailureRemovesStderrFile() throws Exception {
        install(FAILING);
        var result = transcription().transcribe(model(),
                new SpeechTranscription.Recording("audio".getBytes(UTF_8), Duration.ofSeconds(1)), CONSENT);
        var store = JobRecordStore.ofMachine(fixture.base);
        var jobId = store.records().getFirst().jobId();
        assertAll("a settlement failure removes the stderr file",
                () -> assertInstanceOf(SpeechTranscription.Refused.class, result, "the failed model is refused"),
                () -> assertFalse(Files.exists(runner.speechStderrFile(jobId)), "the stderr file is removed"));
    }

    @Test
    @DisplayName("the model check probes the real speech job and measures the sample")
    void modelProbeThroughSpeechJob() throws Exception {
        install("""
                #!/bin/sh
                while [ "$#" -gt 0 ]; do if [ "$1" = "-f" ]; then cat "$2"; sleep 0.1; exit 0; fi; shift; done
                """.getBytes(UTF_8));
        var digest = SpeechModelCheck.digest(program);

        var outcome = SpeechModelCheck.probe(runner, fixture.base, program, digest, Duration.ofSeconds(30), CONSENT);

        var checked = assertInstanceOf(SpeechModelCheck.Checked.class, outcome,
                "the probe measures the real speech job");
        assertAll("the probe records a factor from the real job",
                () -> assertTrue(checked.result().realTimeFactor() > 0.0, "the measured factor is positive"),
                () -> assertEquals(program, checked.result().path(), "the result names the probed program"));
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
