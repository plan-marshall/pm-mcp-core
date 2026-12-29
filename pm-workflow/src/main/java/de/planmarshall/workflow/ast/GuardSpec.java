/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.ast;

import java.util.List;
import java.util.stream.Collectors;

/**
 * A {@code guard <expr>} clause with the configuration its link needs ({@code depends_on_config [key=value, …]})
 * (PM-IMPL-5).
 *
 * @param expr            the guard expression
 * @param dependsOnConfig the keys of the effective configuration the guard reads, each with the value under which the
 *                        guard is active, in source order; the parser admits no key twice, and a link whose
 *                        clause names one key with two values is never active
 * @since 0.1
 */
public record GuardSpec(GuardExpr expr, List<ConfigCondition> dependsOnConfig) {

    /**
     * Copies the configuration entries into an immutable list.
     *
     * @param expr            the guard expression
     * @param dependsOnConfig the configuration entries of the guard
     * @throws NullPointerException if the list or one of its entries is {@code null}
     */
    public GuardSpec {
        dependsOnConfig = List.copyOf(dependsOnConfig);
    }

    /**
     * @return the clause as the workflow language writes it, {@code depends_on_config [key=value, …]}; empty for a
     *         guard without one
     */
    public String clauseText() {
        return dependsOnConfig.isEmpty() ? "" : dependsOnConfig.stream().map(ConfigCondition::sourceText)
                .collect(Collectors.joining(", ", "depends_on_config [", "]"));
    }
}
