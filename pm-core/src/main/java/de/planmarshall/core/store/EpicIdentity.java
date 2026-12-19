/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import org.jspecify.annotations.Nullable;

/**
 * The epic's machine-side identity record {@code epics/<epic_id>/identity.json} of the per-project machine store: the
 * epic's identity mark, or no mark for a record written before the mark existed (or for an epic that carries none). The
 * record uses {@code format_version} 1 and its schema is closed; the mark is optional and written only when set, so an
 * older record stays readable unchanged.
 *
 * @param mark the epic's identity mark; {@code null} when the record carries none
 * @since 0.1
 */
public record EpicIdentity(@Nullable EpicMark mark) {

    /** The format version of an epic identity record that is read and written. */
    public static final int FORMAT_VERSION = 1;
}
