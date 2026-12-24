/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.execute;

import java.util.Objects;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.RemediationCause;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatusStore;

/**
 * Writes the status member {@code remediation_cause} in the transaction of the transition that enters a remediation
 * (PM-WF-2), for the states of this package. The routers that read and clear it are not this package's.
 *
 * @since 0.1
 */
@UtilityClass
class RemediationEntry {

    /**
     * @param scope       the plan scope
     * @param transaction the scope transaction of the transition
     * @param cause       the cause of the remediation the transition enters
     * @throws NullPointerException  if an argument is {@code null}
     * @throws IllegalStateException if the plan has no status
     */
    static void write(JournalScope scope, ScopeTransaction transaction, RemediationCause cause) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(cause, "cause");
        new WorkflowStatusStore(scope).update(transaction, status -> status.withRemediationCause(cause));
    }
}
