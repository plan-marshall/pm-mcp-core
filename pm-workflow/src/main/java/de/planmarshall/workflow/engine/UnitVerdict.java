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

import java.util.List;

/**
 * What a {@link UnitVerifier} found in one unit, as far as the engine reads it: whether the unit passes, and the
 * violations that refuse it. The result of the verifier implements it.
 *
 * @since 0.1
 */
public interface UnitVerdict {

    /** @return whether the unit violates no rule */
    boolean passed();

    /** @return the violations in the order the verifier found them; empty when the unit passes */
    List<? extends RuleViolation> violations();

    /** @return the verdict of a unit nothing was found in */
    static UnitVerdict clean() {
        return Clean.INSTANCE;
    }

    /**
     * One violated rule of the verifier.
     *
     * @since 0.1
     */
    interface RuleViolation {

        /** @return the violated rule, a constant of the verifier's rules */
        Object rule();
    }

    /** The verdict without a violation. */
    enum Clean implements UnitVerdict {

        /** The one instance. */
        INSTANCE;

        @Override
        public boolean passed() {
            return true;
        }

        @Override
        public List<RuleViolation> violations() {
            return List.of();
        }
    }
}
