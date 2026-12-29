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

import java.util.Objects;

/**
 * One entry of the {@code depends_on_config} clause of a guard: a key of the effective configuration and the value the
 * guard needs it to have (PM-IMPL-5). A guard is active under a configuration when every key its clause names has the
 * named value: the evaluation of the guard needs it beside the expression, and the static verifier enumerates the values
 * of the keys and never evaluates the expression (Workflow DSL, Static AST Verification Rules, Rule 3).
 *
 * @param key   the key in the effective-key form {@code <file_stem>.<dotted path>}
 * @param value the value of the key under which the guard is active: a value of an enumeration, or {@code true} or
 *              {@code false} of a boolean key
 * @since 0.1
 */
public record ConfigCondition(String key, String value) {

    /**
     * Refuses a missing key or value.
     *
     * @param key   the configuration key
     * @param value the value the guard needs
     * @throws NullPointerException if an argument is {@code null}
     */
    public ConfigCondition {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(value, "value");
    }

    /**
     * @return the entry as the clause writes it, {@code key=value}
     */
    public String sourceText() {
        return key + "=" + value;
    }
}
