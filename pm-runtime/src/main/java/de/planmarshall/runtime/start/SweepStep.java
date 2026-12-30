/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import java.time.Instant;

/**
 * One step of the periodic sweep ({@link PeriodicSweep}) over an enrolled project
 * (doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc, Periodic Sweep).
 * <p>
 * Sweep rule, the contract of every step: a step selects candidates only from positive evidence that the residue is
 * no longer live. Two kinds of evidence exist ({@link Selection}):
 * <ul>
 * <li>{@link Selection#END_EVIDENCE}: the evidence is the end of the item itself — for pending entries the entry's
 * record is gone, so a directory a cut-off removal left behind is residue and an entry whose record exists is open and
 * never removed. A step of this kind never selects from an age or from a name that fails to parse as an identifier.</li>
 * <li>{@link Selection#RETENTION}: the step selects by an age window only where the item's end was positively
 * evidenced first. It removes an item only when (1) the store records positive end evidence for it — a closed finding,
 * an answered question, a closed decision, a cached screen verdict, an ended task or job record, a settled removal —
 * and (2) the instant that end was recorded is older than the step's retention window. A row whose end evidence or
 * whose recorded instant cannot be read is kept and counted as {@code skipped_no_evidence}, never removed, and a row
 * that carries end evidence but no recorded instant past its window is not selected. The quiet-window retirement of
 * {@code arch-constraint} lessons is not such a step: it is a verdict on a lesson and stays an act of
 * {@code pm-operator sweep --apply}.</li>
 * </ul>
 * Every swept directory excludes its reserved entries by construction.
 * <p>
 * A step reports what it did as a {@link RecoveryStep.Outcome}; a failure it can name is a
 * {@link RecoveryStep.Outcome.Failed}, never an exception. A failed step is logged and stops neither the other steps
 * of its project nor the run.
 *
 * @since 0.1
 */
public interface SweepStep {

    /**
     * What a step selects from.
     *
     * @since 0.1
     */
    enum Selection {
        /** The end of the item itself is the evidence; no age window is read. */
        END_EVIDENCE,
        /** Positive end evidence plus a recorded instant older than the step's retention window. */
        RETENTION
    }

    /**
     * The steps of the periodic sweep.
     */
    enum Name {
        /**
         * The directory of a pending entry whose removal a stop cut off is removed, one audit record per removed
         * directory ({@link PendingEntryRecordsSweep}).
         */
        PENDING_ENTRY_RECORDS,
        /**
         * The workspace scope's technical rows older than the retention window are removed, one audit record per
         * removed row ({@link StoreResidueSweep}).
         */
        WORKSPACE_ROWS,
        /**
         * The ended queue task records and the records of ended jobs older than the retention window are removed, one
         * audit record per removed record ({@link StoreResidueSweep}).
         */
        ENDED_TASK_AND_JOB_RECORDS,
        /**
         * The filesystem's residue is removed: daemon store directories of a write-set digest no longer the project's,
         * the job-private directories of ended jobs, and the disposable temporary files of `.marshall/local/temp/`,
         * one audit record per removed item ({@link FilesystemResidueSweep}).
         */
        FILESYSTEM_RESIDUE,
        /**
         * The rotated audit files older than {@code audit_rotation.retain_days} are removed as whole files, one audit
         * record each, the entries of the audit index kept ({@link FilesystemResidueSweep}).
         */
        ROTATED_AUDIT_FILES,
        /**
         * The body of a retired lesson is removed after {@code retention.retired_lesson_bodies_days} whatever the
         * verdict, the front matter and the file staying, one audit record per removal ({@link RetiredLessonBodiesSweep}).
         */
        RETIRED_LESSON_BODIES,
        /**
         * The planning tree of a plan that has ended or has its own worktree is removed, one audit record per removed
         * tree ({@link PlanningTreeSweep}).
         */
        PLANNING_TREES,
        /**
         * The cleanup's due check and job formation ({@link CleanupCheck}): the first pass after the start and the
         * first pass of each new UTC day compute the work history due and form one job with one report.
         */
        CLEANUP_CHECK,
        /**
         * The free space of every disk is read again, once per pass for the whole machine, and the jobs a short disk held
         * are admitted ({@link ShortDiskStep}).
         */
        SHORT_DISK;

        /** @return whether the periodic sweep runs the step once per pass, after the steps of the projects */
        boolean ofTheMachine() {
            return this == CLEANUP_CHECK || this == SHORT_DISK;
        }
    }

    /**
     * @return the name of the step
     */
    Name name();

    /**
     * @return the kind of evidence the step selects from; a step that does not state another kind selects from the end
     *         of the item itself
     */
    default Selection selection() {
        return Selection.END_EVIDENCE;
    }

    /**
     * Sweeps one project.
     *
     * @param projectId the id of the enrolled project, whose recovery has finished
     * @param at        the instant of the sweep's run, which its records carry
     * @return what the step did
     */
    RecoveryStep.Outcome run(String projectId, Instant at);
}
