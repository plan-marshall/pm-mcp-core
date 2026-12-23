/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ChangeLedgerRecord.WorktreeShaFailure;

/**
 * The held submit of a plan task (PM-WF-11, PM-IMPL-7): the facts of a {@code submit:TASK-NNN} that passed the checks
 * of the submit and whose independent re-run has not ended, kept in the member {@code submit} of the task's record
 * while the task stays {@code in_progress}.
 * <p>
 * The facts are taken once, at the submit: the end snapshot, the working-tree digest and the own calls. They are stored
 * before the re-run's job is started, with {@code job_id} {@code null}, and the job's identifier is written to them
 * once the start answered; the accepting transaction at the job's end reads them from here and never takes them again,
 * because a snapshot taken after a restart holds the writes made since. The boundary verdict of a held submit is
 * {@value #BOUNDARY_WITHIN} by construction: a submit the boundary check refused is answered at once and holds nothing.
 * <p>
 * A held submit without a job is the durable intent of a start: the job may have been started or not. It binds no job,
 * so a submit that finds it takes its own facts and replaces it, and the end of a job this record does not name is
 * refused by the accepting transaction.
 *
 * @param jobId              the identifier of the re-run's job; {@code null} until the start answered
 * @param end                the end snapshot taken at the submit
 * @param worktreeSha        the working-tree digest at the submit, or {@code unavailable}
 * @param worktreeShaFailure why the digest is unavailable; non-null exactly then
 * @param ownCalls           the own calls the submit stated, in their order, at most {@value OwnCall#MAX_ITEMS}
 * @param submittedAt        when the submit was taken
 * @since 0.1
 */
@Builder(toBuilder = true)
public record TaskSubmit(@Nullable String jobId, TaskSnapshot end, String worktreeSha,
@Nullable WorktreeShaFailure worktreeShaFailure, List<OwnCall> ownCalls, Instant submittedAt) {

    /** The boundary verdict every held submit has, the wire value of the member {@code boundary}. */
    public static final String BOUNDARY_WITHIN = "within";

    private static final Pattern JOB_ID = Pattern.compile("[bcgp]-[0-9a-f]{16}");
    private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");

    /**
     * Validates the facts and copies the own calls.
     *
     * @throws NullPointerException     if a required component or an own call is {@code null}
     * @throws IllegalArgumentException if the job identifier or the digest has another form, the failure is not set
     *                                  exactly when the digest is unavailable, the end snapshot is unavailable, or more
     *                                  than {@value OwnCall#MAX_ITEMS} own calls are held
     */
    public TaskSubmit {
        Objects.requireNonNull(end, "end");
        Objects.requireNonNull(worktreeSha, "worktreeSha");
        Objects.requireNonNull(submittedAt, "submittedAt");
        ownCalls = List.copyOf(Objects.requireNonNull(ownCalls, "ownCalls"));
        if (jobId != null && !JOB_ID.matcher(jobId).matches()) {
            throw new IllegalArgumentException("'job_id' is no job id: " + jobId);
        }
        if (!end.measured()) {
            throw new IllegalArgumentException("A held submit carries a measured end snapshot");
        }
        var measuredDigest = ChangeLedgerRecord.isMeasuredDigest(worktreeSha);
        if (measuredDigest == (worktreeShaFailure != null)) {
            throw new IllegalArgumentException(
                    "'worktree_sha_failure' is set exactly when 'worktree_sha' is unavailable");
        }
        if (measuredDigest && !SHA256.matcher(worktreeSha).matches()) {
            throw new IllegalArgumentException("'worktree_sha' is no SHA-256: " + worktreeSha);
        }
        if (ownCalls.size() > OwnCall.MAX_ITEMS) {
            throw new IllegalArgumentException(
                    "'own_calls' holds at most %d items: %d".formatted(OwnCall.MAX_ITEMS, ownCalls.size()));
        }
    }

    /** @return the identifier of the re-run's job; empty while the submit is only the intent of a start */
    public Optional<String> job() {
        return Optional.ofNullable(jobId);
    }

    /**
     * @param startedJobId the identifier of the job the start answered
     * @return the held submit bound to the job
     * @throws NullPointerException     if the identifier is {@code null}
     * @throws IllegalArgumentException if the identifier is no job id
     */
    public TaskSubmit boundTo(String startedJobId) {
        return toBuilder().jobId(Objects.requireNonNull(startedJobId, "startedJobId")).build();
    }
}
