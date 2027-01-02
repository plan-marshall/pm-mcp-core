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

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.runtime.job.ProbeCandidate.Kind;

/**
 * One stage's job, as the runner asks the port to start it (PM-CLIENT-5, Harness Profiles § Profile Verification): the
 * stage, the consent the start needs, what to run and where, and its probe kind where it is a probe.
 * <p>
 * The probe kind is the budget a probe runs under ({@link de.planmarshall.runtime.job.ProbeBudget}); a worker job names
 * none. The runner starts the task exactly once and never retries it, so a timeout is an observation and not a reason to
 * start again.
 * <p>
 * The working directory and the input are the worker task's; a probe of the machine runs in its own job-private
 * directory, which the probe adapter chooses, and reads no input. A worker task's directory may be absent, because the
 * runner binds every worker task to the run's probe workspace; a probe names none, because the adapter's job-private
 * directory is the probe's own.
 *
 * @param stage            the stage the job observes, one of {@link VerificationStages#ORDERED_STAGES}
 * @param consent          the consent kind the start needs; the runner asks the operator's gate before it starts
 * @param probeKind        the kind of the probe, which selects its budget; {@code null} for a worker job
 * @param argv             the command the job runs, at least the program
 * @param workingDirectory the directory the job runs in; {@code null} for a worker task, which the runner binds
 * @param input            the in-memory payload the job reads from its standard input; {@code null} for a job without one
 * @param environment      environment variables the task's job receives; empty when none; the token
 *                         {@value #WORKSPACE_TOKEN} is replaced by the run's probe workspace root
 * @since 0.1
 */
@Builder
public record StageTask(String stage, ConsentKind consent, @Nullable Kind probeKind, List<String> argv,
@Nullable Path workingDirectory, @Nullable String input, Map<String, String> environment) {

    /** The token a task environment value carries for the run's probe workspace root. */
    public static final String WORKSPACE_TOKEN = "{{workspace}}";

    /**
     * @throws NullPointerException     if a non-nullable component is {@code null}
     * @throws IllegalArgumentException if the stage is not a stage of the verification, the command is empty, or a
     *                                  named working directory is not absolute
     */
    public StageTask {
        Objects.requireNonNull(stage, "stage");
        if (!VerificationStages.isStage(stage)) {
            throw new IllegalArgumentException("Not a stage of the profile verification: " + stage);
        }
        Objects.requireNonNull(consent, "consent");
        argv = List.copyOf(Objects.requireNonNull(argv, "argv"));
        if (argv.isEmpty()) {
            throw new IllegalArgumentException("A stage task names the program it runs");
        }
        if (workingDirectory != null && !workingDirectory.isAbsolute()) {
            throw new IllegalArgumentException("A stage task runs in an absolute working directory");
        }
        environment = environment == null ? Map.of() : Map.copyOf(environment);
    }

    /** A task whose job receives no environment variable of its own. */
    public StageTask(String stage, ConsentKind consent, @Nullable Kind probeKind, List<String> argv,
            @Nullable Path workingDirectory, @Nullable String input) {
        this(stage, consent, probeKind, argv, workingDirectory, input, Map.of());
    }

    /** @return whether the task is a probe job, which runs under a probe budget */
    public boolean probe() {
        return probeKind != null;
    }
}
