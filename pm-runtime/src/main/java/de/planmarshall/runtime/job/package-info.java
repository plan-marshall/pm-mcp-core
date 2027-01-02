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
 * The job runtime of a project's process jobs (PM-EXEC-1 to PM-EXEC-5, PM-ARCH-7, PM-SEC-2): the verification of a
 * job, its launch through {@code pm-exec}, its job log, its termination, the derivation of its fate and its
 * settlement, run by {@link de.planmarshall.runtime.job.SubprocessJobRunner}.
 * <h2>Verification</h2>
 * The verify-not-resolve pipeline of a job (PM-EXEC-1, PM-EXEC-2, PM-EXEC-3, PM-SEC-2): the deterministic check that
 * turns a {@link de.planmarshall.runtime.job.JobRequest} into a
 * {@link de.planmarshall.runtime.job.JobVerification}, either a verified job whose working directory and absolute
 * argument vector come from the verified enrolment, or a refusal. Nothing is resolved at launch: no executable is
 * looked up through {@code PATH}, no shebang decides an interpreter, no template is read from what a model can write.
 * <p>
 * {@link de.planmarshall.runtime.job.VerifyNotResolvePipeline} runs four stages in this order, and the first stage that
 * fails decides; a later stage never runs:
 * <ol>
 * <li>the enrolment check: the HMAC, digest and per-use checks of the project's enrolment file
 * ({@code enrolment_tampered}, {@code enrolment_insecure}, {@code enrolment_invalid}, {@code not_enrolled});</li>
 * <li>the working directory: confined to the enrolled repository root or a live linked worktree of it
 * ({@code path_traversal_rejected});</li>
 * <li>the executable and its digest, for a wrapper job the wrapper and its pinned files
 * ({@code executable_not_enrolled}, {@code executable_digest_mismatch}, {@code build_config_changed});</li>
 * <li>the argument check, last ({@code verb_not_supported}, {@code argument_rejected}); it also refuses a host tool
 * call that names an enrolled interpreter (the {@code python3} of a project script or of {@code pw}, the {@code ruby}
 * of a script host tool), which runs only through what it interprets.</li>
 * </ol>
 * <p>
 * A refusal is a value ({@link de.planmarshall.runtime.job.JobRefusal}), never an exception, and is logged once at
 * WARN. A fault of the key source, of the lock order or of the file system passes through as the exception it is.
 * <p>
 * The caller supplies what this package does not determine: the live linked worktrees of the project, which it has
 * verified, the path of each discovered module, which takes the place of {@code {module}} in a template, and the
 * default templates of the build verbs ({@code DefaultTemplates}).
 * <h2>The runner</h2>
 * {@link de.planmarshall.runtime.job.SubprocessJobRunner} implements the service
 * {@link de.planmarshall.core.service.JobRunner} and the engine port {@link de.planmarshall.core.spi.JobStarter}. It
 * verifies a job in a transaction of its own and closes it before the launch, so no caller holds the enrolment lock
 * while a job is launched or awaited. The job record ({@link de.planmarshall.core.store.JobRecordStore}) is written at
 * its fixed points: a refused job in the one write of its fate {@code refused}; otherwise the write-ahead record
 * ({@code running}, {@code pid: null}) before the launch, the post-spawn record with the PID and the process start of
 * the launch report ({@link de.planmarshall.runtime.job.LaunchReport}) when the report arrives within the bounded
 * wait (otherwise the job keeps the write-ahead record), and the fate.
 * The budget of a job ({@link de.planmarshall.runtime.job.JobBudget}) starts at its spawn.
 * <p>
 * {@link de.planmarshall.runtime.job.PmExecLauncher} starts the verified argument vector through the launcher
 * {@code pm-exec}, which makes the job the leader of its own process group; its output goes to the job log
 * ({@link de.planmarshall.runtime.job.JobLog}), which is readable while the job runs and whose launch report is
 * stripped once.
 * <h2>Termination and settlement</h2>
 * A cancel names its cause, and the cause or the expiry of the budget is carried out by
 * {@link de.planmarshall.runtime.job.TerminationProtocol} against the job's process group: {@code SIGTERM}, the grace
 * period, {@code SIGKILL} when a member lives, and the cancel before the group exists. Every signal goes through
 * {@link de.planmarshall.runtime.job.ProcessGroupSignals}, the lowest signalling primitive. The cancel is answered
 * {@code true} exactly when its cause is the one the settlement reads: the runner closes the cancel door of the job when
 * it observes the end of the process, and a cancel after that is answered {@code false}. Once the process has ended,
 * {@link de.planmarshall.runtime.job.OutcomeDerivation} derives the fate from what the runtime observed
 * ({@link de.planmarshall.runtime.job.JobEvidence}), never from what the job reports about itself, and
 * {@link de.planmarshall.runtime.job.JobSettlement} writes it in the fixed write order: the fate first, the timing
 * observation and the slot release after it, and the steps whose stores do not exist yet as named seams.
 * <h2>Confinement</h2>
 * {@link de.planmarshall.runtime.job.JobConfinementComposer} composes the filesystem confinement of a job from the
 * project's enrolment (PM-SEC-5). A worker's write set follows its role class, which
 * {@link de.planmarshall.runtime.job.WorkerStart} carries with the plan worktree: a {@code writer} writes its plan
 * worktree and the project's {@code .marshall/local/temp/}, and a {@code read_only}, chat or {@code zero_tool} worker
 * writes no path of the project. Every kind but a worker and a probe writes the project root and the enrolment's
 * {@code write_paths}; a probe composes its set from the system temporary directory, the device nodes, the probed
 * checkout with its caches and, for a harness probe, its writable paths and data directory.
 * <h2>Git metadata</h2>
 * The git metadata of a project is kept out of a worker's reach (PM-SEC-5, PM-WATCH-JOB-48) when the launcher applies
 * the worker's read-only set: {@link de.planmarshall.runtime.job.GitMetadataPaths} finds the git directory and every
 * linked worktree's link file as values, {@link de.planmarshall.runtime.job.JobConfinementComposer} names the part inside
 * the write set as read-only, {@link de.planmarshall.runtime.job.LaunchReport} reads the launcher's optional
 * {@code git_metadata} statement, and the job record states {@code unenforced} when no report says the set was applied.
 * {@link de.planmarshall.runtime.job.GitMetadataDigest} digests the config with its includes, the hooks and the worktree
 * administration files, and {@link de.planmarshall.runtime.job.GitMetadataGuard} compares that digest after a worker ends
 * and before every {@code git} job of the project. A difference is reported through
 * {@link de.planmarshall.runtime.job.GitMetadataChangeSink}, audited and, before a {@code git} job, refused with
 * {@code git_metadata_changed}; the runtime never repairs a file. A worker's change made between the check and the
 * {@code git} process starts is outside the check; on a platform whose launcher applies nothing, detection at the two
 * points is the net.
 * <p>
 * The baseline is persisted below the project's store and advanced after a {@code git} job whose pre-check read
 * {@code Unchanged} and that ended {@code succeeded}: a {@code push} reads the configuration as git lists it — a private
 * owner-only copy of the bytes read, listed by {@code git config --file <copy> --list --null --no-includes} through
 * {@link de.planmarshall.runtime.job.GitConfigurationListing}, with an allowlisted environment and a bounded run and
 * output — and takes
 * the configuration parts only when every row that changed since the job's own pre-job snapshot is one a {@code push -u}
 * writes, with the order of the rows a {@code push} does not write digested per file, so a reordering of them is a
 * difference too; a {@code worktree} operation takes only the parts its own operation derives — the link file, the
 * {@code gitdir} (a part both sides hold only when a {@code move} or a {@code repair} rewrote it and the bytes prove the
 * derivation), and a {@code commondir} that is the git directory — and drops a part only when its directory is gone. A
 * part a worker could have written and the job's own operation does not derive is a difference. A worker's file is
 * checked to be a regular file without following a link before it is opened, the open itself takes
 * {@code NOFOLLOW_LINKS}, so a link swapped in for the checked file is refused there, and the read is bounded; a FIFO or
 * a device swapped in between the check and the open still blocks the open, which is the confinement's window, and this
 * guard is defence in depth beside it.
 * Two runtimes on one store serialise the
 * read-modify-write through the advisory lock of
 * {@link de.planmarshall.core.store.GitMetadataBaselineStore}, and within one runtime a bounded set of monitors,
 * indexed by the canonical project path's hash, serialises the same project. A storage fault is logged as
 * {@code PM_RUNTIME-162}, so the operator can tell a full disk from tampering; the project is held fail-closed either way,
 * and the next {@code git} job still reports it as {@code git_metadata_changed}, because the guard cannot vouch for a
 * baseline the store does not hold. A lock that another holder did not release inside the bound is the same record at its
 * {@code locked} site and holds one operation: the operation does not run, the comparison refuses, and an operation that
 * obtains the lock and reads a consistent stored state clears the hold, while a lock that stays untaken keeps it. An
 * interrupt of the lock wait is such a lock not taken and is retried, not a storage fault.
 * <p>
 * Specification: {@code doc/specification/job-runtime/01-pipeline-and-subprocesses.adoc} (Verify-Not-Resolve Execution
 * Pipeline; Subprocess Lifecycle & Process-Group Isolation; Process Termination & Cancellation Protocol; Outcome
 * Derivation); {@code doc/specification/job-runtime/02-confinement-and-environment.adoc} (Git Metadata);
 * {@code doc/specification/store-schemas/10-job-and-lesson-records.adoc} (Job Record).
 *
 * @since 0.1
 */
@NullMarked
package de.planmarshall.runtime.job;

import org.jspecify.annotations.NullMarked;
