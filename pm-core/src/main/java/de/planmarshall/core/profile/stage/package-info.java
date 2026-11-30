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
 * The evaluators of the stages of the profile verification (PM-CLIENT-5, Harness Profiles § Profile Verification).
 * <p>
 * Each evaluator is a pure function over closed observation values: the caller — the runner of PLAN-V2-148 — builds a
 * record from what it observed and the evaluator decides the stage's status and the one outcome code it records. No
 * evaluator starts a process, reads a file, opens a connection or reads a clock, so the whole stage model is testable
 * against a fixture and nothing it returns claims that a real harness was verified.
 * <p>
 * The evaluators feed the result types of {@link de.planmarshall.core.profile.ProfileStages} rather than replacing them:
 * {@code ProfileStages.isolation} takes the two booleans the isolation evaluator measured, the egress evaluator hands its
 * endpoints to {@code ProfileStages.EgressResult}, and the limits evaluator hands its largest accepted size to
 * {@code ProfileStages.EndpointLimits}.
 * <p>
 * Specification:
 * <ul>
 * <li>{@code doc/specification/harness-profiles/01-profile-schema.adoc}</li>
 * </ul>
 */
@NullMarked
package de.planmarshall.core.profile.stage;

import org.jspecify.annotations.NullMarked;
