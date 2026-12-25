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

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.config.ConsentGate;
import de.planmarshall.core.service.JobRunner.CancelCause;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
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
 * recording, the program's whole call and its text from standard output, the language, silence
 * and a model that knows English only, the failure answered
 * with its reason, nothing of the audio or the text kept in a log, the audit or a store, and the speech confinement
 * with no socket.
 */
@EnableGeneratorController
@EnabledOnOs(OS.LINUX)
@DisplayName("Speech transcription")
class SpeechTranscriptionTest {

    private static SpeechTranscription.Recording generatedRecording() {
        return new SpeechTranscription.Recording(Generators.letterStrings(1, 16).next().getBytes(UTF_8),
                Duration.ofSeconds(1));
    }

    /** A stand-in for {@code whisper-cli}: it records its arguments, fails without a model file and echoes the recording. */
    private static final byte[] ECHO = """
            #!/bin/sh
            printf '%s\\n' "$@" > "$0.arguments"
            while [ "$#" -gt 0 ]; do
              case "$1" in -m) model="$2" ;; -f) recording="$2" ;; esac
              shift
            done
            [ -f "$model" ] || exit 3
            cat "$recording"
            """.getBytes(UTF_8);
    private static final byte[] FAILING = "#!/bin/sh\necho 'model error: missing file' >&2\nexit 1\n".getBytes(UTF_8);
    private static final ConsentGate.Decision CONSENT = ConsentGate.operatorAct();

    private JobEnrolmentFixture fixture;
    private Path program;
    private Path modelFile;
    private SubprocessJobRunner runner;

    @BeforeEach
    void setUp() throws IOException {
        fixture = new JobEnrolmentFixture();
        program = fixture.base.resolve("bin/whisper-cli");
        Files.createDirectories(program.getParent());
        install(ECHO);
        modelFile = Files.writeString(fixture.base.resolve("ggml base.bin"), "the model");
        var home = FakePmExec.install(fixture.base.resolve("home"), FakePmExec.Mode.REPORT);
        Map<String, String> environment = Map.of("PATH", "/usr/bin:/bin");
        runner = SubprocessJobRunner.builder().base(fixture.base).lockManager(fixture.locks)
                .pipeline(fixture.pipeline()).launcher(new PmExecLauncher(home))
                .termination(new TerminationProtocol(ProcessGroupSignals.system()))
                .environment((job, jobId) -> environment)
                .speechEnvironment((executable, jobId) -> environment)
                .parser((job, output, cut) -> JobEvidence.ParseResult.builder()
                        .successMarker(true).diagnostics(0).contradictingEvidence(false).build())
                .primitives(request -> Optional.empty()).build();
    }

    private void install(byte[] content) throws IOException {
        Files.write(program, content);
        Files.setPosixFilePermissions(program, PosixFilePermissions.fromString("rwx------"));
    }

    private SpeechModelCheck.Result model() {
        return model(false);
    }

    private SpeechModelCheck.Result model(boolean englishOnly) {
        return SpeechModelCheck.evaluate(SpeechModelCheck.digested(program), SpeechModelCheck.digested(modelFile),
                englishOnly, 8_000L, 10.0);
    }

    private List<String> arguments() throws IOException {
        return Files.readAllLines(program.resolveSibling(program.getFileName() + ".arguments"));
    }

    private List<JobRecord> jobs() {
        return JobRecordStore.ofMachine(fixture.base).records();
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

        var result = transcription().transcribe(model(), recording, null, CONSENT);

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
        return anyFileContains(text, fixture.base);
    }

    private static boolean anyFileContains(String text, Path directory) throws IOException {
        if (!Files.isDirectory(directory)) {
            return false;
        }
        try (Stream<Path> files = Files.walk(directory)) {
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

        var result = transcription().transcribe(model(), recording, null, CONSENT);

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
        var result = transcription().transcribeLocal(model(), generatedRecording(), null);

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
                new SpeechTranscription.Recording(bytes, Duration.ofSeconds(1)), null, CONSENT);

        var text = assertInstanceOf(SpeechTranscription.Text.class, result, "the binary recording is transcribed");
        assertEquals("ok", text.text(), "the program received every byte unchanged");
    }

    @Test
    @DisplayName("stderr never becomes the transcript and an exit-zero run without a text is an empty answer")
    void stderrNeverTranscriptAndNoTextIsAnAnswer() throws Exception {
        install("#!/bin/sh\necho noise >&2\necho text\n".getBytes(UTF_8));
        var withStderr = assertInstanceOf(SpeechTranscription.Text.class,
                transcription().transcribe(model(), generatedRecording(), null, CONSENT),
                "the stdout text is the transcript");
        assertEquals("text", withStderr.text(), "stderr is not part of the transcript");

        install("#!/bin/sh\necho noise >&2\nexit 0\n".getBytes(UTF_8));
        assertEquals(new SpeechTranscription.Text(""),
                transcription().transcribe(model(), generatedRecording(), null, CONSENT),
                "exit zero with no text heard nothing");
    }

    /**
     * The two texts are the contract with {@code whisper-cli}, read on 2026-12-25 in {@code cli.cpp} of
     * {@code https://github.com/ggml-org/whisper.cpp}: the first is written by v1.7.5 to v1.9.6, the second by v1.7.2
     * to v1.7.4. Up to v1.9.4 the program then ends with 0, from v1.9.5 on with 11.
     */
    @ParameterizedTest
    @ValueSource(strings = {"error: failed to read audio file", "error: failed to read WAV file"})
    @DisplayName("exit zero without a text is transcription_failed when the program could not read the recording")
    void unreadRecordingIsAFailure(String message) throws Exception {
        install(("#!/bin/sh\necho \"" + message + " 'private.wav'\" >&2\nexit 0\n").getBytes(UTF_8));

        var result = transcription().transcribe(model(), generatedRecording(), null, CONSENT);

        var refused = assertInstanceOf(SpeechTranscription.Refused.class, result, "an unread recording is a failure");
        assertAll("the failure names its reason and nothing the program wrote",
                () -> assertEquals("transcription_failed", refused.reasonCode(), "the reason code is the closed one"),
                () -> assertFalse(refused.detail().contains("private.wav"), "the detail quotes no program output"));
    }

    @Test
    @DisplayName("a run whose error output cannot be read is transcription_failed")
    void unreadableErrorOutputIsAFailure() throws Exception {
        install("#!/bin/sh\nrm -f \"$(readlink /proc/self/fd/2)\"\nexit 0\n".getBytes(UTF_8));

        var refused = assertInstanceOf(SpeechTranscription.Refused.class,
                transcription().transcribe(model(), generatedRecording(), null, CONSENT),
                "without its error output a run is a failure");

        assertEquals("transcription_failed", refused.reasonCode(), "the reason code is the closed one");
    }

    @Test
    @DisplayName("the transcript leaves the log even when the log is not UTF-8 and holds no newline")
    void scrubHandlesBytesAndNoNewline() throws Exception {
        install(ECHO);
        var store = JobRecordStore.ofMachine(fixture.base);
        var result = transcription().transcribe(model(),
                new SpeechTranscription.Recording("binary \u0080\u00ff text".getBytes(UTF_8), Duration.ofSeconds(1)),
                null, CONSENT);
        assertInstanceOf(SpeechTranscription.Text.class, result, "the transcribed text is returned");
        var jobId = store.records().getFirst().jobId();
        var logBytes = Files.readAllBytes(store.logPath(jobId));
        assertFalse(new String(logBytes, UTF_8).contains("binary"), "the transcript is scrubbed from the log");
        var noNewline = fixture.base.resolve("no-newline.log");
        Files.write(noNewline, new byte[]{(byte) 0xFF, (byte) 0xFE, 0x00});
        Files.write(store.logPath(jobId), new byte[]{(byte) 0xFF, (byte) 0xFE, 0x00});
        var after = SpeechLogs.scrub(fixture.base, store, jobId);
        assertAll("a non-UTF-8 log with no newline is scrubbed to nothing",
                () -> assertEquals(Optional.empty(), after, "no output is read from the binary log"),
                () -> assertEquals(0, Files.size(store.logPath(jobId)), "the binary content is removed"));
    }

    @Test
    @DisplayName("the startup sweep scrubs a transcript a crashed runtime left")
    void startupSweepRemovesCrashedTranscript() throws Exception {
        install(ECHO);
        transcription().transcribe(model(),
                new SpeechTranscription.Recording("crash transcript".getBytes(UTF_8), Duration.ofSeconds(1)), null, CONSENT);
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
                transcription().transcribeLocal(model(), generatedRecording(), null),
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
        var result = transcription().transcribe(model(), generatedRecording(), null,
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

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 4, 6, 8, 12, 16, 24, 40, 100})
    @DisplayName("an interrupt at any moment is answered, ends the job and leaves neither transcript nor stderr file")
    void interruptAtAnyMoment(int afterMillis) throws Exception {
        install("#!/bin/sh\necho model error >&2\necho dictated words\nexec sleep 30\n".getBytes(UTF_8));
        var checked = model();
        var outcome = new AtomicReference<SpeechTranscription.Result>();
        var stillInterrupted = new AtomicBoolean();
        var thread = Thread.ofPlatform().start(() -> {
            outcome.set(transcription().transcribe(checked, generatedRecording(), null, CONSENT));
            stillInterrupted.set(Thread.currentThread().isInterrupted());
        });

        LockSupport.parkNanos(Duration.ofMillis(afterMillis).toNanos());
        thread.interrupt();
        assertTrue(thread.join(Duration.ofSeconds(20)), "the interrupted transcription ends");

        var store = JobRecordStore.ofMachine(fixture.base);
        assertAll("an interrupted transcription",
                () -> assertInstanceOf(SpeechTranscription.Refused.class, outcome.get(), "the interrupt is answered"),
                () -> assertTrue(stillInterrupted.get(), "the interrupt is passed on to the caller"),
                () -> assertTrue(runner.runningJobs().isEmpty(), "no speech job is left running"),
                () -> assertFalse(anyFileContains("dictated words", store.directoryPath()), "no log keeps the text"),
                () -> assertTrue(store.jobIds().stream().noneMatch(id -> Files.exists(runner.speechStderrFile(id))),
                        "no stderr file is left"));
    }

    @Test
    @DisplayName("a settlement failure removes the stderr file in the system temporary directory")
    void settlementFailureRemovesStderrFile() throws Exception {
        install(FAILING);
        var result = transcription().transcribe(model(), generatedRecording(), null, CONSENT);
        var store = JobRecordStore.ofMachine(fixture.base);
        var jobId = store.records().getFirst().jobId();
        assertAll("a settlement failure removes the stderr file",
                () -> assertInstanceOf(SpeechTranscription.Refused.class, result, "the failed model is refused"),
                () -> assertFalse(Files.exists(runner.speechStderrFile(jobId)), "the stderr file is removed"));
    }

    @Test
    @DisplayName("the call names the model file, the recording, the request's language or auto, and no timestamps")
    void callNamesEverything() throws Exception {
        var recorded = model();

        transcription().transcribe(recorded, generatedRecording(), "de", CONSENT);
        var named = arguments();
        transcription().transcribe(recorded, generatedRecording(), null, CONSENT);
        var unnamed = arguments();

        // the options are the contract: the command line of whisper-cli
        assertAll("the program chooses nothing by itself",
                () -> assertEquals(List.of("-m", modelFile.toRealPath().toString(), "-f"), named.subList(0, 3),
                        "the recorded model file is passed"),
                () -> assertTrue(named.get(3).endsWith(SpeechLogs.RECORDING), "the private recording is passed"),
                () -> assertEquals(List.of("-l", "de", "-nt"), named.subList(4, named.size()),
                        "the request's language is passed"),
                () -> assertEquals(List.of("-l", "auto", "-nt"), unnamed.subList(4, unnamed.size()),
                        "without a language the program detects it"));
    }

    @Test
    @DisplayName("a model file changed after the check refuses the job")
    void changedModelFileRefused() throws Exception {
        var checked = model();
        Files.writeString(modelFile, "another model");

        var refused = assertInstanceOf(SpeechTranscription.Refused.class,
                transcription().transcribe(checked, generatedRecording(), null, CONSENT), "the changed model refuses the job");

        assertAll("a changed model file starts nothing",
                () -> assertTrue(refused.detail().contains("executable_digest_mismatch"), "the mismatch is named"),
                () -> assertEquals(JobRecord.Status.REFUSED, jobs().getFirst().status(), "the job is recorded refused"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "DE", "deu", "de-DE", "-h", "auto"})
    @DisplayName("a language of another form is refused and starts nothing")
    void otherLanguageRefused(String language) {
        var refused = assertInstanceOf(SpeechTranscription.Refused.class,
                transcription().transcribe(model(), generatedRecording(), language, CONSENT),
                "the language is refused");

        assertAll("another form of language starts nothing",
                () -> assertEquals("invalid_arguments", refused.reasonCode(), "the refusal is invalid_arguments"),
                () -> assertEquals(refused, transcription().transcribeLocal(model(), generatedRecording(), language),
                        "the public method refuses the language too"),
                () -> assertTrue(jobs().isEmpty(), "no speech job is started"));
    }

    @Test
    @DisplayName("a silent recording is answered with an empty text and starts no job")
    void silentRecordingStartsNoJob() {
        var silent = new SpeechTranscription.Recording(SpeechRecordings.silent(Duration.ofSeconds(2)),
                Duration.ofSeconds(2));

        var result = transcription().transcribe(model(), silent, null, CONSENT);

        assertAll("silence is an answer",
                () -> assertEquals(new SpeechTranscription.Text(""), result, "silence gives an empty text"),
                () -> assertTrue(jobs().isEmpty(), "no speech job is started"));
    }

    // the texts are the contract: the notes a transcriber writes, and brackets the operator dictated
    @ParameterizedTest
    @CsvSource({"[BLANK_AUDIO],''", "(coughing),''", "*laughs*,''",
            "Rename the method (the old one stays),Rename the method (the old one stays)"})
    @DisplayName("notes alone are an empty text, brackets beside words stay, and a short word in a long pause is sent")
    void nothingHeardIsAnAnswer(String written, String expected) throws Exception {
        install(("#!/bin/sh\necho ' " + written + "'\n").getBytes(UTF_8));
        var recording = new SpeechTranscription.Recording(SpeechRecordings.with(
                SpeechRecordings.silent(Duration.ofSeconds(110)), Duration.ofSeconds(70), Duration.ofMillis(100),
                SpeechRecordings.SPEECH_AMPLITUDE), Duration.ofSeconds(110));

        var result = transcription().transcribe(model(), recording, null, CONSENT);

        assertAll("what the program heard is answered",
                () -> assertEquals(new SpeechTranscription.Text(expected), result, "the text is an answer"),
                () -> assertEquals(1, jobs().size(), "the recording is transcribed"));
    }

    @Test
    @DisplayName("the check of a program that warns records english_only; it then transcribes en alone")
    void englishOnlyModel() throws Exception {
        // the warning is the contract: the line whisper-cli writes for a model that knows English only
        install("""
                #!/bin/sh
                echo 'main: WARNING: model is not multilingual, ignoring language and translation options' >&2
                sleep 0.1
                echo "%s"
                """.formatted(SpeechSample.TEXT).getBytes(UTF_8));
        var checked = assertInstanceOf(SpeechModelCheck.Checked.class, SpeechModelCheck.probe(runner, fixture.base,
                SpeechModelCheck.digested(program), SpeechModelCheck.digested(modelFile), Duration.ofSeconds(30),
                CONSENT), "the check of the sample passes").result();
        var afterCheck = jobs().size();

        var german = transcription().transcribe(checked, generatedRecording(), "de", CONSENT);
        var unnamed = transcription().transcribe(checked, generatedRecording(), null, CONSENT);
        var afterRefusals = jobs().size();
        var english = transcription().transcribe(checked, generatedRecording(), "en", CONSENT);

        assertAll("a model that knows English only takes no other language",
                () -> assertTrue(checked.englishOnly(), "the warning is recorded as english_only"),
                () -> assertEquals("transcription_not_allowed", assertInstanceOf(SpeechTranscription.Refused.class,
                        german, "a German request is refused").reasonCode(), "the refusal names what is not allowed"),
                () -> assertEquals("transcription_not_allowed", assertInstanceOf(SpeechTranscription.Refused.class,
                        unnamed, "no language is refused").reasonCode(), "a detected language is not allowed"),
                () -> assertEquals(afterCheck, afterRefusals, "a refusal starts no speech job"),
                () -> assertEquals(new SpeechTranscription.Text(SpeechSample.TEXT), english, "English is transcribed"));
    }

    @Test
    @DisplayName("the model check calls the program as a dictation does, with auto, and measures the sample")
    void modelProbeThroughSpeechJob() throws Exception {
        install("""
                #!/bin/sh
                printf '%%s\\n' "$@" > "$0.arguments"
                sleep 0.1
                echo "%s"
                """.formatted(SpeechSample.TEXT).getBytes(UTF_8));

        var outcome = SpeechModelCheck.probe(runner, fixture.base, SpeechModelCheck.digested(program),
                SpeechModelCheck.digested(modelFile), Duration.ofSeconds(30), CONSENT);

        var checked = assertInstanceOf(SpeechModelCheck.Checked.class, outcome,
                "the probe measures the real speech job").result();
        assertAll("the probe records what the real job showed",
                () -> assertTrue(checked.realTimeFactor() > 0.0, "the measured factor is positive"),
                () -> assertEquals(program.toRealPath(), checked.program().path(), "the result names the program"),
                () -> assertEquals(modelFile.toRealPath(), checked.model().path(), "the result names the model file"),
                () -> assertFalse(checked.englishOnly(), "without the warning every language is taken"),
                () -> assertEquals(List.of("-l", "auto", "-nt"), arguments().subList(4, 7),
                        "the check leaves the language to the program"));
    }

    @Test
    @DisplayName("the model check of a failing program, an invented text or no consent fails")
    void modelProbeFails() throws Exception {
        install(FAILING);
        var failing = probe(CONSENT);
        install("#!/bin/sh\necho 'Thank you for watching!'\nsleep 0.1\n".getBytes(UTF_8));
        var inventing = probe(CONSENT);

        assertAll("only transcribed speech passes the check",
                () -> assertInstanceOf(SpeechModelCheck.Failed.class, failing, "a failing program fails"),
                () -> assertInstanceOf(SpeechModelCheck.Failed.class, inventing, "an invented text fails"),
                () -> assertInstanceOf(SpeechModelCheck.Failed.class, probe(new ConsentGate.Decision(false, null)),
                        "a check without consent fails"));
    }

    private SpeechModelCheck.Outcome probe(ConsentGate.Decision consent) {
        return SpeechModelCheck.probe(runner, fixture.base, SpeechModelCheck.digested(program),
                SpeechModelCheck.digested(modelFile), Duration.ofSeconds(30), consent);
    }

    @Test
    @DisplayName("a speech job's confinement lists no socket, so no outbound connection is reachable")
    void speechConfinementHasNoSocket() {
        var confinement = JobConfinementComposer.standard(fixture.base)
                .forSpeech(new JobId("s-0000000000000001"), modelFile);

        assertAll("a speech job's confinement has no socket",
                () -> assertTrue(confinement.socketPaths().isEmpty(), "the socket list is empty"),
                () -> assertTrue(confinement.deniedPaths().contains(fixture.base.toAbsolutePath().normalize()),
                        "the runtime base is denied"),
                () -> assertTrue(confinement.readPaths().contains(modelFile), "the model file is readable"));
    }
}
