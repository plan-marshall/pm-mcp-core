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
 * The machine's kit (Kits § The Machine Registry; {@code PM-SKILL-6}): the registry of the items the operator confirmed and
 * the operator's label vocabulary, two closed files under one lock that change only on an operator's act; and what is
 * computed from them, the report of a check, the diff of an update and the intake requests of an import.
 * <p>
 * Beside them the kit's fetches on the closed outbound list (Credentials &amp; Enrolment § The Kit's Fetches,
 * {@code PM-WATCH-TOOL-30}): the bounded archive download checked against its SHA-256, the lookup of a newer release,
 * the credential of the source's origin, and the intake's server-side flag on an absolute address in a skill's cleaned
 * text (Kits § Intake, Level 2; {@code PM-WATCH-TOOL-31}). The fetchers are plain classes with no entry point that runs
 * by itself: only the kit's operator-act path calls them.
 * <p>
 * That path is the intake driver {@link de.planmarshall.runtime.kit.KitIntake} (Kits § Intake): fetch, digests, level 1,
 * the unscreened storage, level 2, the labeller's proposal and the operator's confirmation, over the ports of
 * {@link de.planmarshall.runtime.kit.KitIntakePorts}.
 * <p>
 * For the levels below the machine, {@link de.planmarshall.runtime.kit.KitRegistry#offerTo} is what the machine offers a
 * project, {@link de.planmarshall.runtime.kit.CheckoutSkills} lists the skills of a project's checkout for an adoption, and
 * {@link de.planmarshall.runtime.kit.EpicSelectionStore} keeps an epic's selection.
 */
@NullMarked
package de.planmarshall.runtime.kit;

import org.jspecify.annotations.NullMarked;
