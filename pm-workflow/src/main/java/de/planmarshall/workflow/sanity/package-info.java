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
 * The sanity check's run engine, its item model, the shipped steps and the surfacer selection by the realized
 * footprint (Phase Workflows § Sanity Check; State Catalogue § Sanity Check).
 *
 * <p>
 * {@link de.planmarshall.workflow.sanity.SanityStep} is one deterministic check registered at the extension point
 * {@code ext-point-sanity-check-step}: a compiled step or one a domain extension contributes. A step reads only the
 * values the {@link de.planmarshall.workflow.sanity.SanityRun.Input} hands in (the git inputs, the change ledger and the
 * offline build listing), never a model and never the network. {@link de.planmarshall.workflow.sanity.SanityRun} runs
 * the steps in order, re-runs an indeterminate step within the compiled server-rule retry budget, filters the items a
 * decision already covers, and builds the inputs of the one question of a run.
 *
 * <p>
 * The four shipped steps are {@link de.planmarshall.workflow.sanity.DependenciesStep} ({@code dependencies}),
 * {@link de.planmarshall.workflow.sanity.MarkersStep} ({@code markers}),
 * {@link de.planmarshall.workflow.sanity.AddedLinesStep} ({@code added-lines}) and
 * {@link de.planmarshall.workflow.sanity.FixProofStep} ({@code fix-proof}).
 * {@link de.planmarshall.workflow.sanity.SurfacerSelection} selects the self-review surfacers and retrospective aspects
 * of the domains detected over the realized change.
 *
 * @since 0.1
 */
@NullMarked
package de.planmarshall.workflow.sanity;

import org.jspecify.annotations.NullMarked;
