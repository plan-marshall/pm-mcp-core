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
 * The screening of untrusted text and the triage states.
 * <p>
 * {@link de.planmarshall.workflow.screening.SourceScreening} screens the stored external sources of a start, one
 * {@link de.planmarshall.workflow.screening.SourceBatch} per source, and writes the verdict and the operator's
 * acceptance; the waits are the caller's;
 * {@link de.planmarshall.workflow.screening.ScreenerAnswer} validates what a screener returned;
 * {@link de.planmarshall.workflow.screening.PullRequestFlags} holds a pull request of another author that changes an
 * instruction file or a protected path. {@link de.planmarshall.workflow.screening.ScreeningVerdicts} is the cache of
 * the verdicts, and {@link de.planmarshall.workflow.screening.EvidenceGathering} the gathering of the remediation
 * facts.
 * <p>
 * Specification: {@code doc/specification/model-work/07-untrusted-text-screening.adoc}.
 */
@NullMarked
package de.planmarshall.workflow.screening;

import org.jspecify.annotations.NullMarked;
