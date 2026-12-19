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
 * The engine logic behind the states of the unit {@code decision}: the interpretation of the operator's own words and
 * its clarification bound, the read-back and the confirmation, <em>none fits</em> and <em>later</em>, and the answer to
 * a waiver request. The logic is pinned to the state ids of the state catalogue; the unit text and the assembly's
 * wiring are outside this module.
 * <p>
 * Specification:
 * <ul>
 * <li>{@code doc/specification/state-catalogue/16-decision.adoc}</li>
 * <li>{@code doc/specification/model-work/06-envelopes-questions-deadlines.adoc}</li>
 * </ul>
 */
@NullMarked
package de.planmarshall.workflow.decision;

import org.jspecify.annotations.NullMarked;
