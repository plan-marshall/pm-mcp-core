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

import java.nio.file.Path;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * What the listed read set of one local upstream MCP server is composed for (PM-SEC-5; Job Runtime § Local Upstream
 * MCP Servers): the instance the log lines name, the program its template starts and the worktree its owner is.
 * <p>
 * The program is the first element of the template's argument vector. An absolute one is granted like an enrolled
 * executable, with its installation prefix. A template must name an absolute program: the launcher refuses any other
 * ({@link PmExecLauncher}), so a bare name grants nothing here and starts no process.
 *
 * @param instanceId the id of the instance, named in the composer's log lines in the place of a job id
 * @param program    the first element of the template's argument vector; {@code null} for an empty vector
 * @param worktree   the worktree a {@code shared} instance serves; {@code null} for a {@code per_worker} instance,
 *                   which runs in the project root
 * @since 0.1
 */
public record UpstreamServerScope(String instanceId, @Nullable String program, @Nullable Path worktree) {

    /**
     * @throws NullPointerException     if the instance id is {@code null}
     * @throws IllegalArgumentException if the instance id is blank or the worktree is not absolute
     */
    public UpstreamServerScope {
        Objects.requireNonNull(instanceId, "instanceId");
        if (instanceId.isBlank()) {
            throw new IllegalArgumentException("An instance id is not blank");
        }
        if (worktree != null && !worktree.isAbsolute()) {
            throw new IllegalArgumentException("The worktree of an upstream server is an absolute path: " + worktree);
        }
    }
}
