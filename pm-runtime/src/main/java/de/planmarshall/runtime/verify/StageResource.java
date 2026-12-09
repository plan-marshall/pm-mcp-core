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

import java.io.IOException;

/**
 * The resource a {@link StagePreparation} opens for one stage (PM-CLIENT-5, Harness Profiles § Profile Verification; ADR
 * runtime-worker/036): closed by the runner on every exit of the stage, with {@link IOException} narrowed so the runner
 * can close it on a path that declares the checked exception of the stage's own work.
 *
 * @since 0.1
 */
public interface StageResource extends AutoCloseable {

    /** The resource of a stage that needs none: it closes nothing. */
    StageResource NONE = () -> {
    };

    /**
     * Closes the resource; a second close removes nothing more.
     *
     * @throws IOException if the resource cannot be closed
     */
    @Override
    void close() throws IOException;

    /**
     * Closes the resource, told whether the run kept the probe workspace because a worker was not confirmed ended. A
     * resource that removes files from the workspace keeps them when it is retained, because the worker may still write
     * them; a resource that removes nothing ignores the answer.
     *
     * @param workspaceRetained whether the run retained the probe workspace for the caller
     * @throws IOException if the resource cannot be closed
     */
    default void close(boolean workspaceRetained) throws IOException {
        close();
    }
}
