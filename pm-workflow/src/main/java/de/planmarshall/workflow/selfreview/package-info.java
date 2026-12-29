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
 * The pre-submission self-review: the contract of a surfacer and its detectors, the reach they have over a change, and
 * the round that is made of them (PM-EXT-5, PM-WF-28).
 *
 * <p>
 * A {@link de.planmarshall.workflow.selfreview.Surfacer} belongs to a domain and holds
 * {@link de.planmarshall.workflow.selfreview.Detector}s. A detector reads a
 * {@link de.planmarshall.workflow.selfreview.ReviewSurface}, the changed files with their content at the base and at
 * the head, and answers {@link de.planmarshall.workflow.selfreview.SurfaceCandidate}s. A candidate is a place a
 * reviewer looks at, never a verdict. {@link de.planmarshall.workflow.selfreview.SurfacerReach} says what the detectors
 * reached, so that a file nobody examined never reads as clean.
 *
 * <p>
 * Everything here works on values: no class reads a file, calls git or asks a model.
 *
 * @since 0.1
 */
@NullMarked
package de.planmarshall.workflow.selfreview;

import org.jspecify.annotations.NullMarked;
