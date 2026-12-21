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
 * The content validators: the checks a text passes before the server stores it (PM-WF-6).
 * <p>
 * A model or an operator submits prose as a parameter of a link: a commit message, an outline, the body of an
 * architecture decision record. The primitive behind the link runs the
 * {@link de.planmarshall.core.spi.validation.ContentValidator} of that text in its own process, on the submitted
 * parameter, before it writes a store, and refuses the submission when the validator reports a
 * {@link de.planmarshall.core.spi.validation.ContentViolation}. A validator reads nothing but the text, so it
 * decides the same for the same text wherever it runs.
 * <p>
 * The validators of this package:
 * <ul>
 * <li>{@link de.planmarshall.core.spi.validation.ConventionalCommitValidator} for a commit message,</li>
 * <li>{@link de.planmarshall.core.spi.validation.AsciiDocValidator} for AsciiDoc text,</li>
 * <li>{@link de.planmarshall.core.spi.validation.OutlineValidator} for a solution outline, and</li>
 * <li>{@link de.planmarshall.core.spi.validation.TaskDerivation} for the Phase 4 task derivation.</li>
 * </ul>
 * <p>
 * The derivation and {@link de.planmarshall.core.spi.validation.OutlineValidator}'s dry-run are in this package: the
 * derivation checks the derived graph through {@link de.planmarshall.core.store.TaskGraphValidator} and asks the
 * {@link de.planmarshall.core.spi.VerificationDerivation} port for the verification commands. Whether a deliverable
 * declares the profiles its files require belongs to the domain build extensions and is not implemented in this
 * repository.
 */
@NullMarked
package de.planmarshall.core.spi.validation;

import org.jspecify.annotations.NullMarked;
