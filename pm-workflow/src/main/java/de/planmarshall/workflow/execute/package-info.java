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
 * The decisions of the execute phase (Phase 5) that are not the envelope's: the worktree initialisation
 * ({@code execute.worktree-init}), the commit at the end of a task chain ({@code execute.chain-tail-commit}), the fates
 * of the per-deliverable build ({@code execute.deliverable-build}), the verdict of the verify sweep
 * ({@code execute.verify-sweep}), the localising bisection of a red sweep ({@code execute.localise-sweep}), the exit
 * barrier ({@code execute.exit-barrier}), and the way of a build remediation: the persisted cause its entry writes, the
 * routes of {@code execute.remediate-build}, the allocation of the fix tasks ({@code execute.allocate-remediation}),
 * their commit ({@code execute.remediation-commit}) and the two routers that read and clear the cause
 * ({@code execute.route-build-cause}, {@code execute.route-commit-cause}).
 * <p>
 * Every class decides over values and over narrow ports: the git worktrees through
 * {@link de.planmarshall.core.spi.PlanWorktrees}, the status of the tree through
 * {@link de.planmarshall.core.spi.WorktreeGitRead}, a build through {@link de.planmarshall.core.spi.JobStarter}, the
 * baseline-red proof through {@link de.planmarshall.workflow.execute.BaselineRedSource} and the freshness verdict
 * through {@link de.planmarshall.workflow.execute.FreshnessVerdictSource}. No class runs git or a build; the
 * adapters, the routes and the unit text of the states belong to the assembly.
 * <p>
 * Specification: {@code doc/specification/state-catalogue/03-plan-phases-4-5-land.adoc} (Phase 5) and
 * {@code doc/specification/phase-workflows/03-q-gate-and-execute.adoc}. Developer documentation:
 * {@code pm-workflow/doc/developer/workflow-execute.adoc}.
 */
@NullMarked
package de.planmarshall.workflow.execute;

import org.jspecify.annotations.NullMarked;
