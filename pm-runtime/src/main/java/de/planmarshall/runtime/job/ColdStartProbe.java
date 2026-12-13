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
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.JobRecord;

/**
 * The seam that answers whether a cold rebuild began between the previous observation of a budget key and a run's start
 * (Job Runtime § Adaptive Timeout Learning, Cold Rebuilds): a dependency sync or a build-cache invalidation, observed
 * as a changed resolved-dependency set or a cleared build cache.
 * <p>
 * The seam is declared here and implemented by the assembly: no module of this repository produces the fact, so the
 * engine cannot observe it itself. The engine's side of the seam is {@link ResidueClassifier}, which classifies the
 * answer.
 * <p>
 * The seam reports an event; its absence is no event. An empty answer is therefore the ordinary answer of a run that
 * began after no sync and no invalidation, and also the answer of a seam that could not observe one: a cold start the
 * seam cannot see never turns a run cold, because a cold start is a fact a source states, not a suspicion.
 *
 * @since 0.1
 */
public interface ColdStartProbe {

    /**
     * @param job                 the record of the run, at its start
     * @param previousObservation the instant of the previous finished run of the key; {@code null} before the first
     *                            observation, when no earlier instant exists to measure a change since
     * @return the instant of the dependency sync or build-cache invalidation that lies after the previous observation;
     *         empty when none happened or the seam could not observe one
     */
    Optional<Instant> coldStartSince(JobRecord job, @Nullable Instant previousObservation);
}
