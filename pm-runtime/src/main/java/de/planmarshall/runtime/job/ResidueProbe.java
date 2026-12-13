/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import java.util.OptionalInt;

import de.planmarshall.core.store.JobRecord;

/**
 * The seam that answers how much build residue a run's worktree held at the run's start (Job Runtime § Adaptive Timeout
 * Learning, Residue-Poisoned Runs): the count of git-ignored build output files, measured beside the worktree-sha scan.
 * <p>
 * The seam is declared here and implemented by the assembly, because the count is a git observation and
 * {@code pm-runtime} may not depend on {@code pm-provider-git}. The engine's side of the seam is
 * {@link ResidueClassifier}, which classifies the answer.
 * <p>
 * A seam that cannot answer reports {@link OptionalInt#empty()}, never a {@code 0}: a count nobody measured is no
 * measurement of a clean worktree, and the classifier reads the unanswered seam fail-closed as poisoned.
 *
 * @since 0.1
 */
public interface ResidueProbe {

    /**
     * @param job the record of the run, at its start
     * @return the number of git-ignored build output files the worktree held at the run's start; empty when the seam
     *         could not answer
     */
    OptionalInt ignoredFiles(JobRecord job);
}
