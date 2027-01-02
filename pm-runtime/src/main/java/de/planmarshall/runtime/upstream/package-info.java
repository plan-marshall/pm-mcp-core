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
 * Local upstream MCP servers as pool processes (Job Runtime § Local Upstream MCP Servers; Timeouts § Local MCP Server
 * Idle Timeout): a server started from a record of the local server-template catalogue through {@code pm-exec} in its
 * own process group, with the record's argument vector, environment allowlist, fixed environment values and {@code
 * egress_hosts}, under the confinement of its own (a listed read set that holds no credential location), speaking MCP
 * over {@code stdio} only.
 * It is no job: no job record, no job id, no build or model slot. Its single owner is a worker for a
 * {@code per_worker} template or a worktree for a {@code shared} template, and it ends with that owner, on the idle
 * timeout of a shared instance, on the runtime's drain and stop, or when its stdin closes after a runtime crash. The
 * idle timeout counts from the last traffic and from the end of the last call in flight
 * ({@link de.planmarshall.runtime.upstream.UpstreamServerInstance#beginCall()}): a call that is open is never ended
 * by it, and its expiry ends the instance on a thread of its own.
 * <p>
 * The package's owner-end listener seam is {@link de.planmarshall.runtime.upstream.UpstreamServerRegistry#workerEnded}
 * and {@link de.planmarshall.runtime.upstream.UpstreamServerRegistry#worktreeRemoved}. Both owner packages report the
 * end themselves: the end path of a worker generation tells a
 * {@link de.planmarshall.runtime.worker.WorkerEndListener}, and a worktree removal is reported through
 * {@link de.planmarshall.runtime.workspace.WorktreeRemovals}; the assembly registers the two registry methods as those
 * listeners. A worker generation that ended is remembered within a bound, so a start that arrives after its end is
 * refused.
 */
@NullMarked
package de.planmarshall.runtime.upstream;

import org.jspecify.annotations.NullMarked;
