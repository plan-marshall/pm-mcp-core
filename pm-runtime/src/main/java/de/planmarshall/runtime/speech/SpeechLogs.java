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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.runtime.job.JobConfinementComposer;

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

    /** The prefix of the stderr file a speech job writes in the system temporary directory. */
    public static final String STDERR_FILE_PREFIX = "pm-mcp-speech-";

    private static final int READ_BUFFER_BYTES = 8192;

    /**
     * @param systemTemp the system temporary directory the speech job may write
     * @param jobId      the speech job
     * @return the file in the system temporary directory that receives the program's stderr
     */
    public static Path stderrFile(Path systemTemp, JobId jobId) {
        return systemTemp.resolve(STDERR_FILE_PREFIX + jobId.value() + STDERR_SUFFIX);
    }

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
        return scrub(base, store, jobId, JobConfinementComposer.standard(base).systemTemp());
    }

    /**
     * Reads the output of a speech job's log, removes it from the log and removes the staged files including the
     * stderr file in the given system temporary directory.
     *
     * @param base       the base directory of the runtime
     * @param store      the machine job store of the speech job
     * @param jobId      the speech job
     * @param systemTemp the system temporary directory the speech job may write
     * @return the output after the first line, as UTF-8 text; empty when the log cannot be read or has no output
     */
    public static String scrub(Path base, JobRecordStore store, JobId jobId, Path systemTemp) {
        var log = store.logPath(jobId);
        String output;
        try {
            output = extractAndTruncate(log);
        } catch (IOException _) {
            output = "";
        }
        cleanup(base, jobId, log, systemTemp);
        return output;
    }

    /**
     * The startup sweep of speech logs: every speech job of the machine store has its log scrubbed to its launch
     * report and its private files removed, so a transcript a crashed runtime left never survives a start. The sweep
     * never reads a job record and never materialises the transcript it removes.
     *
     * @param base the base directory of the runtime
     */
    public static void sweep(Path base) {
        sweep(base, JobConfinementComposer.standard(base).systemTemp());
    }

    /**
     * The startup sweep of speech logs in the given system temporary directory: every speech job of the machine store
     * has its log scrubbed to its launch report and its private files removed, so a transcript a crashed runtime left
     * never survives a start. The sweep never reads a job record and never materialises the transcript it removes.
     *
     * @param base       the base directory of the runtime
     * @param systemTemp the system temporary directory the speech jobs write their stderr file to
     */
    public static void sweep(Path base, Path systemTemp) {
        var store = JobRecordStore.ofMachine(base);
        for (var jobId : store.jobIds()) {
            if (jobId.kind() == JobId.Kind.SPEECH) {
                var log = store.logPath(jobId);
                try {
                    truncateToFirstLine(log);
                } catch (IOException _) {
                    // a log that cannot be truncated is left for the recovery's residue sweep
                }
                cleanup(base, jobId, log, systemTemp);
            }
        }
    }

    /**
     * @param log the job log
     * @return the file beside the job log that the startup sweep checks for a leftover stderr record
     */
    public static Path stderrLog(Path log) {
        return log.resolveSibling(log.getFileName() + STDERR_SUFFIX);
    }

    private static String extractAndTruncate(Path log) throws IOException {
        if (!Files.exists(log)) {
            return "";
        }
        try (var channel = FileChannel.open(log, StandardOpenOption.READ, StandardOpenOption.WRITE)) {
            var size = channel.size();
            var firstLineEnd = firstLineEnd(channel, size);
            if (firstLineEnd < 0) {
                channel.truncate(0);
                return "";
            }
            var output = new ByteArrayOutputStream();
            channel.position(firstLineEnd);
            var buffer = ByteBuffer.allocate(READ_BUFFER_BYTES);
            while (channel.read(buffer) >= 0) {
                buffer.flip();
                output.write(buffer.array(), 0, buffer.limit());
                buffer.clear();
            }
            channel.truncate(firstLineEnd);
            return output.toString(StandardCharsets.UTF_8);
        }
    }

    private static void truncateToFirstLine(Path log) throws IOException {
        if (!Files.exists(log)) {
            return;
        }
        try (var channel = FileChannel.open(log, StandardOpenOption.READ, StandardOpenOption.WRITE)) {
            var firstLineEnd = firstLineEnd(channel, channel.size());
            channel.truncate(firstLineEnd < 0 ? 0 : firstLineEnd);
        }
    }

    private static long firstLineEnd(FileChannel channel, long size) throws IOException {
        var buffer = ByteBuffer.allocate(READ_BUFFER_BYTES);
        channel.position(0);
        var position = 0L;
        while (position < size) {
            buffer.clear();
            var read = channel.read(buffer);
            if (read < 0) {
                return -1;
            }
            for (var index = 0; index < read; index++) {
                if (buffer.get(index) == '\n') {
                    return position + index + 1;
                }
            }
            position += read;
        }
        return -1;
    }

    private static void cleanup(Path base, JobId jobId, Path log, Path systemTemp) {
        deleteQuietly(stderrFile(systemTemp, jobId));
        deleteQuietly(stderrLog(log));
        Path realBase;
        try {
            realBase = base.toRealPath();
        } catch (IOException _) {
            realBase = base;
        }
        var jobPrivate = realBase.resolve("run").resolve("jobs").resolve(jobId.value()).resolve("cwd");
        deleteQuietly(jobPrivate.resolve(RECORDING));
        deleteQuietly(jobPrivate.resolve(WRAPPER));
        deleteQuietly(jobPrivate.resolve("stderr.log"));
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
