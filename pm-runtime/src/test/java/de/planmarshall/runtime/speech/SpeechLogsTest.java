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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The transcript scrub of a speech job (Model Work Specification § Speech Transcription (`transcribe`)): the launch
 * report line stays, the output is returned, the private files are removed, and the startup sweep scrubs speech logs
 * without reading the records.
 */
@EnableGeneratorController
@DisplayName("Speech log scrub")
class SpeechLogsTest {

    @TempDir
    Path base;

    private JobRecordStore store;

    @BeforeEach
    void setUp() {
        store = JobRecordStore.ofMachine(base);
    }

    private static String word() {
        return CoreGenerators.lowerCaseWords(4, 10).next();
    }

    private static JobId speechJob() {
        return new JobId(RuntimeGenerators.jobIds(JobId.Kind.SPEECH).next());
    }

    @Test
    @DisplayName("scrub keeps the launch report, returns the output and removes the private files")
    void scrubKeepsFirstLineAndRemovesPrivateFiles() throws Exception {
        var jobId = speechJob();
        var log = store.logPath(jobId);
        Files.createDirectories(log.getParent());
        var launch = "launch-report " + word();
        var output = "the transcript " + word();
        Files.writeString(log, launch + "\n" + output);
        var stderr = SpeechLogs.stderrLog(log);
        Files.writeString(stderr, "the stderr");
        var systemTemp = Files.createDirectories(base.resolve("system-temp"));
        var tempStderr = SpeechLogs.stderrFile(systemTemp, jobId);
        Files.writeString(tempStderr, "the stderr");
        var jobPrivate = base.toRealPath().resolve("run").resolve("jobs").resolve(jobId.value()).resolve("cwd");
        Files.createDirectories(jobPrivate);
        Files.writeString(jobPrivate.resolve(SpeechLogs.RECORDING), "wav");
        Files.writeString(jobPrivate.resolve(SpeechLogs.WRAPPER), "script");
        Files.writeString(jobPrivate.resolve("stderr.log"), "err");

        var read = SpeechLogs.scrub(base, store, jobId, systemTemp);

        assertAll("the scrub returns the output and keeps only the launch report",
                () -> assertEquals(Optional.of(output), read, "the output after the first line is returned"),
                () -> assertEquals(launch + "\n", Files.readString(log), "only the launch report line stays"),
                () -> assertFalse(Files.exists(stderr), "the stderr sidecar is removed"),
                () -> assertFalse(Files.exists(tempStderr), "the temporary stderr file is removed"),
                () -> assertFalse(Files.exists(jobPrivate.resolve(SpeechLogs.RECORDING)), "the recording is removed"),
                () -> assertFalse(Files.exists(jobPrivate.resolve(SpeechLogs.WRAPPER)), "the wrapper is removed"),
                () -> assertFalse(Files.exists(jobPrivate.resolve("stderr.log")), "the stderr file is removed"));
    }

    @Test
    @DisplayName("scrub on a missing log returns no output")
    void scrubMissingLog() {
        var read = SpeechLogs.scrub(base, store, speechJob());

        assertEquals(Optional.empty(), read, "a missing log yields no output");
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("an output that cannot be removed from the log is not returned")
    void scrubUnremovableOutput() throws Exception {
        var jobId = speechJob();
        var log = store.logPath(jobId);
        Files.createDirectories(log.getParent());
        Files.writeString(log, "launch\nthe transcript " + word());
        Files.setPosixFilePermissions(log, PosixFilePermissions.fromString("r--------"));

        assertEquals(Optional.empty(), SpeechLogs.scrub(base, store, jobId), "a transcript left in the log is none");
    }

    @Test
    @DisplayName("scrub on an interrupted thread removes the transcript and keeps the interrupt")
    void scrubOnInterruptedThread() throws Exception {
        var jobId = speechJob();
        var log = store.logPath(jobId);
        Files.createDirectories(log.getParent());
        var output = "the transcript " + word();
        Files.writeString(log, "launch\n" + output);

        Thread.currentThread().interrupt();
        var read = SpeechLogs.scrub(base, store, jobId);
        var interrupted = Thread.interrupted();

        assertAll("an interrupt never leaves the transcript in the log",
                () -> assertEquals(Optional.of(output), read, "the output is returned all the same"),
                () -> assertEquals("launch\n", Files.readString(log), "only the launch report line stays"),
                () -> assertTrue(interrupted, "the interrupt is passed on to the caller"));
    }

    @Test
    @DisplayName("a program that wrote nothing gives an empty output, which is not a missing one")
    void scrubEmptyOutput() throws Exception {
        var jobId = speechJob();
        var log = store.logPath(jobId);
        Files.createDirectories(log.getParent());
        Files.writeString(log, "launch\n");

        assertEquals(Optional.of(""), SpeechLogs.scrub(base, store, jobId), "an empty output is an output");
    }

    @Test
    @DisplayName("the standard error is read from its own file and never through a link")
    void standardErrorRead() throws Exception {
        var systemTemp = Files.createDirectories(base.resolve("system-temp"));
        var written = speechJob();
        var linked = speechJob();
        var text = word();
        Files.writeString(SpeechLogs.stderrFile(systemTemp, written), text);
        Files.createSymbolicLink(SpeechLogs.stderrFile(systemTemp, linked),
                SpeechLogs.stderrFile(systemTemp, written));

        assertAll("the standard error of a speech job",
                () -> assertEquals(Optional.of(text), SpeechLogs.standardError(systemTemp, written),
                        "the file of the job is read"),
                () -> assertEquals(Optional.empty(), SpeechLogs.standardError(systemTemp, linked),
                        "a planted link is not followed"));
    }

    @Test
    @DisplayName("a log larger than one read buffer is fully extracted")
    void scrubLargeOutput() throws Exception {
        var jobId = speechJob();
        var log = store.logPath(jobId);
        Files.createDirectories(log.getParent());
        var output = "x".repeat(20_000);
        Files.writeString(log, "launch\n" + output);

        var read = SpeechLogs.scrub(base, store, jobId);

        assertEquals(Optional.of(output), read, "a large output is read across buffer chunks");
    }

    @Test
    @DisplayName("a binary or newline-less log is scrubbed to nothing")
    void scrubNoNewlineAndBinary() throws Exception {
        var jobId = speechJob();
        var log = store.logPath(jobId);
        Files.createDirectories(log.getParent());
        Files.write(log, new byte[]{(byte) 0xFF, (byte) 0xFE, 0x00});

        var read = SpeechLogs.scrub(base, store, jobId);

        assertAll("a binary log without a newline is scrubbed",
                () -> assertEquals(Optional.empty(), read, "no output is read from the binary log"),
                () -> assertEquals(0L, Files.size(log), "the binary content is removed"));
    }

    @Test
    @DisplayName("the startup sweep scrubs speech logs without parsing any record")
    void sweepScrubsWithoutParsingRecords() throws Exception {
        var speech = speechJob();
        var newlineLess = speechJob();
        var build = new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next());
        Files.createDirectories(store.directoryPath());
        Files.writeString(store.recordPath(speech), "not a job record");
        Files.writeString(store.recordPath(newlineLess), "not a job record");
        Files.writeString(store.recordPath(build), "not a job record");
        var speechLog = store.logPath(speech);
        var newlineLessLog = store.logPath(newlineLess);
        var buildLog = store.logPath(build);
        Files.writeString(speechLog, "launch\nleft transcript");
        Files.writeString(newlineLessLog, "left transcript without newline");
        Files.writeString(buildLog, "launch\nbuild output");
        var stderr = SpeechLogs.stderrLog(speechLog);
        Files.writeString(stderr, "err");
        var systemTemp = Files.createDirectories(base.resolve("system-temp"));
        var tempStderr = SpeechLogs.stderrFile(systemTemp, speech);
        Files.writeString(tempStderr, "err");

        SpeechLogs.sweep(base, systemTemp);

        assertAll("the sweep scrubs only speech logs and parses no record",
                () -> assertEquals("launch\n", Files.readString(speechLog), "the speech log keeps its launch report"),
                () -> assertEquals(0L, Files.size(newlineLessLog), "a newline-less speech log is emptied"),
                () -> assertEquals("launch\nbuild output", Files.readString(buildLog), "a build log is untouched"),
                () -> assertFalse(Files.exists(stderr), "the speech stderr sidecar is removed"),
                () -> assertFalse(Files.exists(tempStderr), "the temporary stderr file is removed"));
    }
}
