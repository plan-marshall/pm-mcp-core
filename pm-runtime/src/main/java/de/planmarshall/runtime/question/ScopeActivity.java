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

import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.DecisionBlocks;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.QuestionRecord;

/**
 * What the runtime knows about a scope's current work, which decides what a decision blocks (Model Work Specification,
 * The Decision Structure): whether the scope has runnable work beside the decision, whether the asking task waits for the
 * answer, and the value a server-raised class declares.
 * <p>
 * The listing of open decisions asks the runtime for these facts per decision. A declared value is a statement about the
 * class of a server-raised question, never a field of the record.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface ScopeActivity {

    /**
     * @param scopeType the kind of scope
     * @param scopeId   the id the scope is recorded with: the plan, the epic or the entry id; {@code workspace} for the
     *                  workspace scope
     * @param asked     the asked line of the decision's first question
     * @return the scope's current work, as the derivation of what the decision blocks reads it
     */
    ScopeWork of(JournalScopeType scopeType, @Nullable String scopeId, QuestionRecord asked);

    /**
     * The facts of one decision's scope that decide what it blocks.
     *
     * @param otherRunnableWork whether the scope has runnable work beside the decision
     * @param askingTaskWaits   whether the asking task waits for the answer
     * @param declared          the value a server-raised class declares; {@code null} for a worker's question
     * @since 0.1
     */
    record ScopeWork(boolean otherRunnableWork, boolean askingTaskWaits, @Nullable DecisionBlocks declared) {
    }
}
