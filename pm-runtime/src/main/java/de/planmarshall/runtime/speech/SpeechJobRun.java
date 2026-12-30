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

import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.ConsentGate;
import de.planmarshall.core.service.JobRunner;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.runtime.job.SpeechStart;
import de.planmarshall.runtime.job.SubprocessJobRunner;
import de.planmarshall.runtime.job.TerminationProtocol;

/**
 * One run of the local speech program as a speech job, for a transcription and for the check: it starts the job, waits
 * for its settlement, reads what the program wrote and removes it. An interrupt of the calling thread ends the run,
 * never its clean-up: the job is cancelled and its text leaves the job log before the interrupt is passed on.
 *
 * @since 0.1
 */
@UtilityClass
class SpeechJobRun {

    /** How long a cancelled job may take to settle: longer than the grace a program that ignores the signal is given. */
    private static final Duration CANCEL_WAIT = TerminationProtocol.LONGEST_TERMINATION.plusSeconds(10);

    /** What a run ended with. */
    sealed interface Outcome permits NotStarted, NotSettled, Settled {
    }

    /**
     * No job ran.
     *
     * @param reason why the job was refused or not started
     */
    record NotStarted(String reason) implements Outcome {
    }

    /** The job did not settle, not after its cancel either. */
    record NotSettled() implements Outcome {
    }

    /**
     * The job settled.
     *
     * @param job           its settled record
     * @param output        what the program wrote to its standard output; {@code null} when the log could not be read
     * @param standardError the start of what the program wrote to its standard error; {@code null} when it could not be
     *                      read
     */
    record Settled(JobRecord job, @Nullable String output, @Nullable String standardError) implements Outcome {

        /** @return a description that never prints what the program wrote */
        @Override
        public String toString() {
            return "Settled[job=%s, fate=%s]".formatted(job.jobId(), job.fate());
        }
    }

    /**
     * @param runner  the job runner that starts the speech job
     * @param base    the base directory of the runtime, below which the machine store lies
     * @param start   what the job runs
     * @param consent the decision the caller read from the consent gate
     * @param wait    how long the settlement is awaited before the job is cancelled
     * @return what the run ended with
     */
    static Outcome run(SubprocessJobRunner runner, Path base, SpeechStart start, ConsentGate.Decision consent,
            Duration wait) {
        JobRunner.StartResult result;
        try {
            result = runner.startSpeech(start, consent);
        } catch (UncheckedIOException e) {
            // an interrupt closes the file channel the start works on; the runner has ended the job it started
            if (Thread.currentThread().isInterrupted()) {
                return new NotStarted("the start was interrupted");
            }
            throw e;
        }
        if (result instanceof JobRunner.StartResult.Refused(var reason)) {
            return new NotStarted(reason);
        }
        var jobId = ((JobRunner.StartResult.Started) result).jobId();
        var interrupted = false;
        Optional<JobRecord> settled;
        Optional<String> output;
        Optional<String> standardError;
        try {
            settled = runner.awaitSettled(jobId, wait);
            if (settled.isEmpty()) {
                // cleared until the job is gone: the second wait would end at once on an interrupted thread
                interrupted = Thread.interrupted();
                runner.cancel(jobId, JobRunner.CancelCause.ENGINE_CANCEL);
                settled = runner.awaitSettled(jobId, CANCEL_WAIT);
            }
        } finally {
            standardError = SpeechLogs.standardError(runner.systemTemp(), jobId);
            output = SpeechLogs.scrub(base, JobRecordStore.ofMachine(base), jobId, runner.systemTemp());
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
        return settled.isEmpty() ? new NotSettled()
                : new Settled(settled.get(), output.orElse(null), standardError.orElse(null));
    }
}
