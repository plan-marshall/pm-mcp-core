/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.workflow.engine.CompositionEvent;
import de.planmarshall.workflow.engine.VersionComposition;

/**
 * The composition of the versions of a plan instance, as the engine asks for it through its port
 * {@link VersionComposition} (PM-IMPL-5, Workflow DSL § Versions &amp; Composition Events).
 * <p>
 * The engine's port carries what the engine calls: the server event of an entry, the composition, the units of a
 * version just composed and the record of an outcome, with {@link CompositionResult} as the result. This interface adds
 * what only a caller of this package decides, the record of a candidate that composed no version. The implementation
 * lives with the assembly that wires the plan's facts ({@link PlanInstanceComposer} behind it).
 *
 * @since 0.1
 */
public interface InstanceComposition
        extends VersionComposition<CompositionResult, CompositionResult.Composed> {

    /**
     * Records a configuration candidate that composed no version, so the log shows the adoption was resolved without
     * one: {@link CompositionRecord.Result#KEPT} or {@link CompositionRecord.Result#IDENTICAL_ADOPTED}. The decision
     * between the two belongs to the caller that compares the candidate with the version in force, never to the
     * engine.
     *
     * @param transaction the transaction of the advance
     * @param event       the configuration event
     * @param result      {@link CompositionRecord.Result#KEPT} or
     *                    {@link CompositionRecord.Result#IDENTICAL_ADOPTED}
     */
    void recordKept(ScopeTransaction transaction, CompositionEvent event, CompositionRecord.Result result);
}
