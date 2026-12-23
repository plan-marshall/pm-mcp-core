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
 * The finalize steps: the descriptor of a step, the checks over the pipeline of steps, the currency of a recorded
 * verdict, the step completion and Phase-Exit Completeness rules, the composite wait's short-circuit matrix, the
 * landing message's facts and submission, and the size of a plan's change.
 * <p>
 * {@link de.planmarshall.workflow.finalize.FinalizeStepDescriptor} holds the facts of one step, and
 * {@link de.planmarshall.workflow.finalize.FinalizePipelineValidator} checks a roster of them against the
 * {@link de.planmarshall.workflow.finalize.PipelineRule}s, reporting every
 * {@link de.planmarshall.workflow.finalize.PipelineViolation} as a value. The input of the validator is a roster: a
 * project's roster is the default descriptors of the steps its finalize unit contains plus its project step
 * descriptors. The default roster lives in the assembly; this package holds no table of the default steps.
 * <p>
 * {@link de.planmarshall.workflow.finalize.VerdictCurrencyEvaluator} decides with
 * {@link de.planmarshall.workflow.finalize.CurrencyVerdict} whether a recorded verdict is current and writes one
 * {@code SkipBasis} for every decision; {@link de.planmarshall.workflow.finalize.PhaseExitCompleteness} holds the firing
 * rules and the shared Phase-Exit Completeness evaluator; {@link de.planmarshall.workflow.finalize.CompositeWaitEvaluator}
 * settles the composite wait's short-circuit matrix and its closed per-bot state table; and
 * {@link de.planmarshall.workflow.finalize.LandingMessage} builds the landing-message facts and validates its
 * submission into the {@code landing_message} slot.
 * <p>
 * {@link de.planmarshall.workflow.finalize.ChangeSize} is the parser and value of the change size: it parses the
 * {@code git diff --numstat -M} output a caller hands over into the files, inserted and deleted lines and the commit it
 * measured, and writes those four members into the typed {@code ReferencesRecord.RealizedState} while leaving the
 * capture's own members as they are. The package reads no git; the job that produces the output belongs to the caller.
 * {@link de.planmarshall.workflow.finalize.FootprintCapture} builds the realized capture over the
 * {@code WorktreeGitRead} port, {@link de.planmarshall.workflow.finalize.FootprintResolver} is the one resolver of the
 * realized footprint, and {@link de.planmarshall.workflow.finalize.FootprintReconciliation} is the pure three-way
 * reconciliation of the declared, derived and realized sets.
 * <p>
 * {@link de.planmarshall.workflow.finalize.BarrierPredicates} holds the two fail-closed predicates of the Pre-Merge
 * Review Barrier, {@link de.planmarshall.workflow.finalize.WaiverLookup} the closed waivable merge-gate lookup with
 * its consumption record, {@link de.planmarshall.workflow.finalize.BarrierEvaluator} joins them with the CI baseline
 * outcomes into a {@link de.planmarshall.workflow.finalize.BarrierOutcome}, and
 * {@link de.planmarshall.workflow.finalize.AdrLandingNumbers} confirms the ADR numbers at landing. All four are pure
 * over values.
 * <p>
 * {@link de.planmarshall.workflow.finalize.ChangeMap} is the change map of a plan, computed as a callable step from
 * the crawl of two trees, the realized footprint, the offline dependency listing and the plan's decision records:
 * {@link de.planmarshall.workflow.finalize.ChangeMapDelta} is its delta,
 * {@link de.planmarshall.workflow.finalize.HardToUndo} its hard-to-undo decisions and
 * {@link de.planmarshall.workflow.finalize.ChangeMapRenderer} its fixed-width text. The map is review context and
 * blocks nothing.
 * <p>
 * Specification:
 * <ul>
 * <li>{@code doc/specification/phase-workflows/04-finalize-step-bands.adoc}</li>
 * <li>{@code doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc}</li>
 * <li>{@code doc/specification/phase-workflows/06-finalize-re-entry-and-merge.adoc}</li>
 * <li>{@code doc/specification/store-schemas/13-leases-integrity-testing.adoc} (The Size of a Plan's Change)</li>
 * </ul>
 */
@NullMarked
package de.planmarshall.workflow.finalize;

import org.jspecify.annotations.NullMarked;
