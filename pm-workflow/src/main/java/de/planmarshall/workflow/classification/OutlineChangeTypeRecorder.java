/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.classification;

/**
 * The port the outline acceptance appends the {@code outline.change-type} decision record through (Phase Workflows
 * Specification, Server-Derived {@code change_type}). This module derives the record's content and declares the port;
 * the writer of the decision log ({@code PLAN-CL-32}) implements it, and the caller wires it into the transaction that
 * accepts the outline, so the record and the accepted outline commit together.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface OutlineChangeTypeRecorder {

    /**
     * @param decision the derived {@code outline.change-type} record's content
     */
    void append(OutlineChangeTypeDecision decision);
}
