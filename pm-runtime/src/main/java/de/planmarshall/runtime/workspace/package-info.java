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
 * The entry through which the file, git and build operations of the daemon obtain a confined path of a project
 * (PM-SEC-2): {@link de.planmarshall.runtime.workspace.WorkspaceConfinement} passes a raw path to the check of
 * {@code pm-core} ({@link de.planmarshall.core.store.PathConfinement}) and answers with its
 * {@link de.planmarshall.core.store.ConfinementOutcome}. A refused path is a return value with the outcome code
 * {@code path_traversal_rejected} and a WARN record; nothing is thrown for it.
 * <p>
 * Beside it stands the decision on every access outside the project (PM-SEC-2, PM-SEC-6):
 * {@link de.planmarshall.runtime.workspace.AccessGrantCheck} answers whether an operator grant admits the access of a
 * plan or of a start to another enrolled project, an organisation or a repository, and with none answers the condition
 * {@code precondition_unmet} with the reason {@code grant_missing}.
 * <p>
 * The package also holds the seam through which a worktree removal is reported (PM-SVC-3):
 * {@link de.planmarshall.runtime.workspace.WorktreeRemovals} tells each
 * {@link de.planmarshall.runtime.workspace.WorktreeRemovalListener} the path of a removed worktree, so what served that
 * worktree, a local upstream MCP server of a {@code shared} template, ends with it.
 * <p>
 * Specification:
 * <ul>
 * <li>{@code doc/specification/filesystem-layout.adoc}</li>
 * <li>{@code doc/specification/store-schemas/15-screening-and-grants.adoc}</li>
 * </ul>
 */
@NullMarked
package de.planmarshall.runtime.workspace;

import org.jspecify.annotations.NullMarked;
