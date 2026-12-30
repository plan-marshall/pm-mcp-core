/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.dialect;

import java.io.Serial;

import de.cuioss.workflow.spi.Finding;
import de.cuioss.workflow.spi.Severity;
import de.planmarshall.workflow.dsl.RefusalRule;

/**
 * A refusal a decoder of the plan dialect raises while it reads the tokens of a clause, of a step or of a guard: the
 * rule that is broken, the place, and what is wrong. It never leaves the package: a check of the dialect turns it into
 * a {@link Finding}, and the reader into the diagnostic of the product.
 */
final class Refusal extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final RefusalRule rule;
    private final int line;
    private final int column;

    Refusal(RefusalRule rule, int line, int column, String message) {
        super(message, null, false, false);
        this.rule = rule;
        this.line = line;
        this.column = column;
    }

    RefusalRule rule() {
        return rule;
    }

    int line() {
        return line;
    }

    int column() {
        return column;
    }

    /**
     * Turns the refusal into a finding of the dialect.
     *
     * @param resource the name of the unit text the refusal lies in
     * @return an error with the rule id of {@link PlanRules#of(RefusalRule)} at the place of the refusal
     */
    Finding finding(String resource) {
        return new Finding(PlanRules.of(rule), Severity.ERROR, resource, line, column, getMessage());
    }
}
