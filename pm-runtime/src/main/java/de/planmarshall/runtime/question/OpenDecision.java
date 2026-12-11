/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.question;

import java.time.Instant;
import java.util.Objects;

import de.planmarshall.core.store.DecisionStructure;
import de.planmarshall.core.store.JournalScopeType;

/**
 * One open decision of any scope, as the needs-operator list shows it (Runtime &amp; Interaction Model Specification,
 * What Needs the Operator; Model Work Specification, Delivery to the Operator): the decision as the operator meets it,
 * the scope it belongs to, and since when it waits — the time its current revision was delivered.
 *
 * @param structure the decision with its address, revision, what it blocks and the support per option
 * @param scopeType the kind of scope the decision belongs to
 * @param since     when the revision in force was delivered to the operator's clients
 * @since 0.1
 */
public record OpenDecision(DecisionStructure structure, JournalScopeType scopeType, Instant since) {

    /** @throws NullPointerException if a component is {@code null} */
    public OpenDecision {
        Objects.requireNonNull(structure, "structure");
        Objects.requireNonNull(scopeType, "scopeType");
        Objects.requireNonNull(since, "since");
    }
}
