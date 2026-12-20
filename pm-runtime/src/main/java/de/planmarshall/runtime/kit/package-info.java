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
 * The kit's fetches on the closed outbound list (Credentials &amp; Enrolment § The Kit's Fetches,
 * {@code PM-WATCH-TOOL-30}): the bounded archive download checked against its SHA-256, the lookup of a newer release,
 * the credential of the source's origin, and the intake's server-side flag on an absolute address in a skill's cleaned
 * text (Kits § Intake, Level 2; {@code PM-WATCH-TOOL-31}). The fetchers are plain classes with no entry point that runs
 * by itself: only the kit's operator-act path calls them.
 */
@NullMarked
package de.planmarshall.runtime.kit;

import org.jspecify.annotations.NullMarked;
