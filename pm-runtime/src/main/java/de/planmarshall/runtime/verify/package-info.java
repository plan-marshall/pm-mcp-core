/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
/**
 * The stage runner of the profile verification (PM-CLIENT-5, Harness Profiles § Profile Verification): the one class that
 * produces the observations the {@code pm-core} stage model evaluates.
 * <p>
 * {@link de.planmarshall.runtime.verify.StageRunner} runs the stages in the order and with the prerequisites of
 * {@link de.planmarshall.core.profile.VerificationStages}, owns the lifecycle of the run's
 * {@link de.planmarshall.runtime.worker.ProbeWorkspace} — created before the first stage, observed after every job and
 * removed in a {@code finally} — starts each stage's job exactly once through the injected
 * {@link de.planmarshall.runtime.verify.StageWorkers} port, consults the operator's consent before it starts anything,
 * honours a cancel request, and hands each closed observation to the stage's evaluator. It runs no program of its own:
 * the port starts a probe or a worker job and reads its output, so the runner is testable without the job runtime and
 * against a scripted fixture harness.
 * <p>
 * Specification:
 * <ul>
 * <li>{@code doc/specification/harness-profiles/01-profile-schema.adoc} (Profile Verification, How It Runs)</li>
 * <li>{@code doc/specification/job-runtime/01-pipeline-and-subprocesses.adoc} (Probe Jobs)</li>
 * </ul>
 * Developer guide: {@code pm-runtime/doc/developer/runtime-worker.adoc}.
 */
@NullMarked
package de.planmarshall.runtime.verify;

import org.jspecify.annotations.NullMarked;
