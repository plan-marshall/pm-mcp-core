/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.engine;

import de.planmarshall.workflow.ast.WorkflowDefinition;

/**
 * The verification a unit passes before the engine runs it: the engine owns this port, and the verifier implements
 * it, so that the engine names no type of its callers.
 *
 * @since 0.1
 */
public interface UnitVerifier {

    /**
     * @param definition the unit to verify
     * @return what the verification found
     */
    UnitVerdict verify(WorkflowDefinition definition);
}
