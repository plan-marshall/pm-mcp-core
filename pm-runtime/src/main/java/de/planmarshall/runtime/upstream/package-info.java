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
 * Idle Timeout): a server started from a record of the local server-template catalogue through {@code pm-exec} and the
 * launcher's new session, with the record's argument vector, environment allowlist and {@code egress_hosts}, under the
 * confinement of a job of its project, speaking MCP over {@code stdio} only. It is no job: no job record, no job id,
 * no build or model slot. Its single owner is a worker for a {@code per_worker} template or a worktree for a
 * {@code shared} template, and it ends with that owner, on the idle timeout of a shared instance, on the runtime's
 * drain and stop, or when its stdin closes after a runtime crash.
 * <p>
 * The package's owner-end listener seam is {@link de.planmarshall.runtime.upstream.UpstreamServerRegistry#workerEnded}
 * and {@link de.planmarshall.runtime.upstream.UpstreamServerRegistry#worktreeRemoved}; at the head neither
 * {@code runtime.worker} nor {@code runtime.workspace} publishes an event, so those two methods are the narrow seam the
 * assembly calls when a worker ends or a worktree is removed.
 */
@NullMarked
package de.planmarshall.runtime.upstream;

import org.jspecify.annotations.NullMarked;
