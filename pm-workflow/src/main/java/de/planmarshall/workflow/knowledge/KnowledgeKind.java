/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.knowledge;

import java.util.Arrays;
import java.util.Optional;

/**
 * The kind of a record the knowledge search finds, the closed set of the query parameter {@code kind} (PM-TOOL-3).
 *
 * @since 0.1
 */
public enum KnowledgeKind {

    /** A lesson of the project's lesson store, active or retired. */
    LESSON("lesson"),
    /** An architecture decision record of the project's checkout. */
    ADR("adr"),
    /** A decision of a decision log of a plan, an epic or the workspace. */
    DECISION("decision");

    private final String wireName;

    KnowledgeKind(String wireName) {
        this.wireName = wireName;
    }

    /** @return the name of the kind in a query and in an answer */
    public String wireName() {
        return wireName;
    }

    /**
     * @param wireName the name of a kind in a query
     * @return the kind of that name; empty if no kind has it
     */
    public static Optional<KnowledgeKind> fromWireName(String wireName) {
        return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
    }
}
