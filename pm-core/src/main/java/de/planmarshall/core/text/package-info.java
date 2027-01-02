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
 * The one code of the hidden-character table of the ingestion validator (Job Runtime Specification, Hidden
 * Characters): detect with positions, and remove.
 * <p>
 * The table is the specification's, and this package is its single implementation: every other check of hidden
 * characters names this table and states only its own policy. A surface that refuses a text holding one of them (the
 * epic ledger's free text, a plan's outbox message) detects with {@link de.planmarshall.core.text.HiddenCharacters} and
 * writes nothing; a surface that cleans a text removes with it.
 * <p>
 * {@link de.planmarshall.core.text.CredentialShapes} is the compiled table of values that look like a credential.
 *
 * @since 0.1
 */
@NullMarked
package de.planmarshall.core.text;

import org.jspecify.annotations.NullMarked;
