/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.OutlineStore;
import de.planmarshall.core.store.WorkflowStatus;

/**
 * What a proposed revision of a plan was made against: the instance version in force and the revision of the outline.
 * The instance version moves only when a version is composed; a revision that changes the outline without a new
 * composition moves the outline's revision alone, so the proposal keeps both.
 *
 * @param instanceVersion the instance version in force; {@code null} where the plan has no composed instance yet
 * @param outlineRevision the revision of the plan's outline
 * @since 0.1
 */
public record ProposalBase(@Nullable Integer instanceVersion, int outlineRevision) {

    /**
     * @param status  the plan's status
     * @param outline the plan's outline
     * @return what a proposal made now is made against
     * @throws NullPointerException if an argument is {@code null}
     */
    public static ProposalBase of(WorkflowStatus status, OutlineStore outline) {
        return new ProposalBase(status.instanceVersionInForce().orElse(null), outline.current().revision());
    }
}
