/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * The narrow generation view a grading run reads, and the one start it asks for (Model Work § Grading).
 * <p>
 * The grading adapter needs no supervisor: it starts one worker per fresh item and one warm worker per contamination group
 * and directory, and it reads the generations the role's {@code count} still admits, so this port carries exactly the start
 * and the view of the registry. A start names the
 * generations the run has already asked to end, so a replacement starts once the caller ended the worker the new item may
 * not share, instead of waiting for the ended generation to leave the registry: a generation that was instructed to end
 * serves no new item, so it holds no place of the role's {@code count}.
 *
 * @since 0.1
 */
public interface GradingWorkers {

    /** @return the registered generations in start order */
    List<WorkerGeneration> generations();

    /**
     * @param generationId the worker's generation
     * @return the registered generation, or empty when this supervisor started none of that id
     */
    Optional<WorkerGeneration> generation(String generationId);

    /**
     * Starts the worker one request asks for.
     *
     * @param request           the start one caller asks for
     * @param endedGenerationIds the generations the caller already asked to end; they hold no place of the role's
     *                          {@code count}
     * @return the generation of the started worker; empty when the start was declined
     */
    Optional<String> start(WorkerStartRequest request, Collection<String> endedGenerationIds);
}
