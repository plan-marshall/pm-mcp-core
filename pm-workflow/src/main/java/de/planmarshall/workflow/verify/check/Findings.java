/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.verify.check;

import de.planmarshall.workflow.verify.Violation;

/**
 * Where a {@link RuleCheck} writes what it finds. It has no read side, so a check reads the findings of no other.
 *
 * @since 0.1
 */
public interface Findings {

    /**
     * Records a finding that refuses the unit.
     *
     * @param violation the finding
     */
    void add(Violation violation);

    /**
     * Records a finding that is reported without refusing the unit.
     *
     * @param advisory the finding
     */
    void advise(Violation advisory);
}
