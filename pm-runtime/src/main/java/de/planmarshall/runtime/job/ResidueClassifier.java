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

import java.time.Instant;
import java.util.Optional;
import java.util.OptionalInt;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.BuildTimings.Residue;
import de.planmarshall.core.store.JobRecord;

/**
 * The classification of a finished run into the baseline it feeds (Job Runtime § Adaptive Timeout Learning): the pure
 * decision over the answers of the two seams, {@link ResidueProbe} and {@link ColdStartProbe}.
 * <p>
 * A run whose worktree held git-ignored build output <em>above</em> the {@link #RESIDUE_FILE_THRESHOLD} at its start is
 * {@code poisoned}: its duration carries the cost of rebuilding residue, so it is not read as the time the work takes.
 * A run that began after a dependency sync or a build-cache invalidation since the key's previous observation is
 * {@code cold}: a cold rebuild is slower for a reason that is no regression of the key. Every other run is
 * {@code clean}, the baseline allocation uses.
 * <p>
 * Two answers the specification states for a seam that cannot answer are decided here:
 * <ul>
 * <li>An unanswered residue seam classifies the run as {@code poisoned} (fail-closed). Learning still proceeds, because
 * a poisoned observation is blended while no clean one exists, so an unobservable residue seam costs the clean baseline
 * a run and never invents one.</li>
 * <li>An unanswered cold-start seam is read as no cold-start event: the seam reports an event, and its absence is no
 * event.</li>
 * </ul>
 * A run that is both poisoned and cold is {@code poisoned}: residue is the stronger claim about the measurement, and
 * its baseline is the one kept apart from the clean one.
 * <p>
 * The threshold is the pinned engine constant of the operator-delegated decision of 2026-12-10 (operator: "decide all
 * where you are more than 70% confident"): it is recorded with the observation in the developer guide and is no member
 * of the build timings store, so a store written by an older runtime stays readable under format version 1.
 *
 * @since 0.1
 */
@UtilityClass
public class ResidueClassifier {

    /**
     * The hygiene threshold: a worktree that held more than this many git-ignored build output files at the run's
     * start was carrying residue, and its run is {@code poisoned}. The value is pinned with the observation in the
     * Job Runtime Developer Guide; the run is above the threshold, so a count equal to it is still clean.
     */
    public static final int RESIDUE_FILE_THRESHOLD = 500;

    /**
     * The classification of a run, pure over the two seam answers.
     *
     * @param ignoredFiles the count of git-ignored build output files at the run's start; empty when the residue seam
     *                     could not answer, which is read fail-closed as poisoned
     * @param coldStart    the instant of the dependency sync or build-cache invalidation after the key's previous
     *                     observation; empty when none happened or the seam could not observe one
     * @return the baseline the run feeds
     */
    public static Residue classify(OptionalInt ignoredFiles, Optional<Instant> coldStart) {
        if (ignoredFiles.isEmpty() || ignoredFiles.getAsInt() > RESIDUE_FILE_THRESHOLD) {
            return Residue.POISONED;
        }
        return coldStart.isPresent() ? Residue.COLD : Residue.CLEAN;
    }

    /**
     * The classification of a run from the two seams, which this asks with the run and the instant of the key's
     * previous observation.
     *
     * @param job                 the record of the run, at its start
     * @param residueProbe        the seam of the worktree's git-ignored build output
     * @param coldStartProbe      the seam of the dependency sync and build-cache invalidation
     * @param previousObservation the instant of the previous finished run of the key; {@code null} before the first
     * @return the baseline the run feeds
     */
    public static Residue classify(JobRecord job, ResidueProbe residueProbe, ColdStartProbe coldStartProbe,
            @Nullable Instant previousObservation) {
        return classify(residueProbe.ignoredFiles(job), coldStartProbe.coldStartSince(job, previousObservation));
    }
}
