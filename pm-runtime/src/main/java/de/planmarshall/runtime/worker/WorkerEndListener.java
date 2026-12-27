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

/**
 * The observer of the end of a worker generation (PM-WORK-3, Ending a Worker; PM-SVC-3): {@link WorkerEnding} calls it
 * once per generation after the exit has settled the terminal state and before a successor is started, so what the
 * generation owned — a local upstream MCP server of a {@code per_worker} template, for one — ends before the next
 * generation begins.
 * <p>
 * The id is the generation id, which equals the generation's job id, and never the stable worker name: a restarted
 * worker is a new generation and therefore a new owner. A listener may fail with any runtime exception; the end path
 * logs the fault and completes, and does not call the listener again for that generation. A listener is idempotent:
 * two exits of one generation that are handled at the same moment can both reach it, and so can an exit handled after
 * {@link WorkerEnding#completed(String)} dropped the generation's request.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface WorkerEndListener {

    /**
     * @param generationId the generation whose process exited and whose terminal state is settled
     */
    void workerEnded(String generationId);
}
