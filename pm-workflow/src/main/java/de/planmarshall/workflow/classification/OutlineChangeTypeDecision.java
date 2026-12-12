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

import java.util.List;
import java.util.Objects;

/**
 * The content of the {@code outline.change-type} decision-log record (Model Work Specification, Decision Points): the
 * plan's derived {@code change_type}, which is the decision's choice, and the deliverables' declared types in the
 * compiled priority order, which are its evidence. The record's decider is the server rule
 * {@link ChangeTypeDerivation}; the writer for the decision log of {@code PLAN-CL-32} maps this content to the shipped
 * record schema.
 *
 * @param changeType       the plan's derived change type
 * @param deliverableTypes the deliverables' declared types in the compiled priority order, one entry per deliverable
 * @since 0.1
 */
public record OutlineChangeTypeDecision(ChangeType changeType, List<ChangeType> deliverableTypes) {

    /** @throws NullPointerException if a value is {@code null} */
    public OutlineChangeTypeDecision {
        Objects.requireNonNull(changeType, "changeType");
        deliverableTypes = List.copyOf(Objects.requireNonNull(deliverableTypes, "deliverableTypes"));
    }
}
