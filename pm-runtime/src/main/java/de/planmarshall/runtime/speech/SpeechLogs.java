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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecordStore;

/**
 * The transcript scrub of a speech job (Model Work Specification § Speech Transcription (`transcribe`)): the job log
 * keeps its launch report line and nothing else, byte for byte, on every path, and the startup sweep removes a
 * transcript a crashed runtime left behind. The recording file and the speech wrapper of the job-private directory are
 * removed with the transcript.
 *
 * @since 0.1
 */
@UtilityClass
public class SpeechLogs {

    /** The file name of the private recording of a speech job. */
    public static final String RECORDING = "recording.wav";

    /** The file name of the wrapper of a speech job. */
    public static final String WRAPPER = "speech-wrapper.sh";

    /** The suffix of the separate stderr file of a speech job's log. */
    public static final String STDERR_SUFFIX = ".stderr";

    /**
     * Reads the output of a speech job's log and removes it from the log, leaving only the first line (the launch
     * report) and nothing after it. The read works on raw bytes, so a log that is not valid UTF-8, that holds no
     * newline or whose output is binary is scrubbed too.
     *
     * @param base  the base directory of the runtime, below which the job-private directories lie
     * @param store the machine job store of the speech job
     * @param jobId the speech job
     * @return the output after the first line, as UTF-8 text; empty when the log cannot be read or has no output
     */
    public static String scrub(Path base, JobRecordStore store, JobId jobId) {
        var log = store.logPath(jobId);
        String output = "";
        try {
            if (Files.exists(log)) {
                var bytes = Files.readAllBytes(log);
                var end = -1;
                for (var index = 0; index < bytes.length; index++) {
                    if (bytes[index] == '\n') {
                        end = index;
                        break;
                    }
                }
                if (end < 0) {
                    Files.write(log, new byte[0]);
                } else {
                    Files.write(log, java.util.Arrays.copyOf(bytes, end + 1));
                    output = new String(bytes, end + 1, bytes.length - end - 1, StandardCharsets.UTF_8);
                }
            }
        } catch (IOException _) {
            output = "";
        }
        deleteQuietly(stderrLog(log));
        var realBase = base;
        try {
            realBase = base.toRealPath();
        } catch (IOException _) {
            realBase = base;
        }
        var jobPrivate = realBase.resolve("run").resolve("jobs").resolve(jobId.value()).resolve("cwd");
        deleteQuietly(jobPrivate.resolve(RECORDING));
        deleteQuietly(jobPrivate.resolve(WRAPPER));
        deleteQuietly(jobPrivate.resolve("stderr.log"));
        return output;
    }

    /**
     * The startup sweep of speech logs: every speech record of the machine store has its log scrubbed, so a
     * transcript a crashed runtime left never survives a start.
     *
     * @param base the base directory of the runtime
     */
    public static void sweep(Path base) {
        var store = JobRecordStore.ofMachine(base);
        for (JobRecord record : store.records()) {
            if (record.kind() == JobId.Kind.SPEECH) {
                scrub(base, store, record.jobId());
            }
        }
    }

    /**
     * @param log the job log
     * @return the sidecar file that receives the stderr of a speech job
     */
    public static Path stderrLog(Path log) {
        return log.resolveSibling(log.getFileName() + STDERR_SUFFIX);
    }

    private static void deleteQuietly(@Nullable Path path) {
        if (path == null) {
            return;
        }
        try {
            Files.deleteIfExists(path);
        } catch (IOException _) {
            // a file that cannot be removed is left for the recovery's residue sweep; the transcript is scrubbed
        }
    }
}
