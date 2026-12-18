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
 * The git contract of PM-MCP and its native variant on JGit.
 * <p>
 * {@link de.planmarshall.provider.git.GitOperations} is the contract: typed inputs and one closed outcome
 * enumeration, {@link de.cuioss.git.document.core.GitOutcome} of the shared foundation {@code git-core}.
 * {@link de.planmarshall.provider.git.JGitOperations} serves it: the repository operations the foundation provides
 * are the library's, and the working trees, the commit with an explicit path set, the worktree digest, the project
 * reads and the capture operations stay here and obtain their repository through one opening point, which builds it
 * on the foundation's {@link de.cuioss.git.document.core.RefusingFS}, so no operation of this module starts a process
 * (it refuses JGit's process entry points — hooks, shell commands, filter drivers — as
 * {@link de.cuioss.git.document.core.GitOutcome#REFUSED_BY_POLICY}).
 * {@link de.planmarshall.provider.git.GitCoreMapping} holds the one mapping of this module's vocabulary onto the
 * foundation's.
 * <p>
 * Beside the operations on a project repository, the contract has the cache repository operations of the corpus
 * sources (PM-WORK-6, PM-EXEC-5): {@code initCache} creates a bare cache repository, {@code fetchCommit} fetches one
 * pinned commit by its id within the foundation's transport timeout from a remote the given
 * {@link de.cuioss.git.document.core.RemotePolicy} admits, without credential, and {@code readFile} reads the raw blob
 * of a path at that commit, a file kept in Git LFS as its pointer.
 * The fetch of the public corpus sources itself is not here: it lives in the repository {@code pm-mcp-verification},
 * which only the verification of the project's own development runs and no shipped module depends on.
 */
@NullMarked
package de.planmarshall.provider.git;

import org.jspecify.annotations.NullMarked;
