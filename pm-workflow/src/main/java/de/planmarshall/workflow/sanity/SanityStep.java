/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.sanity;

/**
 * One deterministic sanity-check step of the extension point {@code ext-point-sanity-check-step} (Phase Workflows §
 * Sanity Check, Steps).
 * <p>
 * A step is a compiled step or one a domain extension contributes. It is read-only over the values the
 * {@link SanityRun.Input} hands in: the git inputs, the change ledger and the offline build listing. It calls no model,
 * uses no network and never reads git on its own.
 *
 * @since 0.1
 */
public interface SanityStep {

    /**
     * @return the step's stable id
     */
    String id();

    /**
     * Runs the step over the handed-in inputs.
     *
     * @param input the inputs of the run
     * @return the step's result, never {@code null}
     */
    SanityStepResult run(SanityRun.Input input);
}
