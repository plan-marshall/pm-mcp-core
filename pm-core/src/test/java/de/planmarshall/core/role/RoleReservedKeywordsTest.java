/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.role;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The reserved keywords of the role-artifact validator are the reserved keywords of the Workflow DSL grammar, so a word
 * the grammar leaves positional cannot drift back into the validator and refuse a role the workflow verifier admits.
 */
@DisplayName("The reserved keywords of the role validator")
class RoleReservedKeywordsTest {

    /**
     * The reserved keywords, the contract: the bullet <em>Reserved keywords</em> of Workflow DSL § Formal EBNF Grammar
     * for the Workflow DSL ({@code doc/specification/workflow-dsl/01-grammar.adoc}).
     */
    private static final Set<String> SPECIFIED_KEYWORDS = Set.of("workflow", "version", "format", "derived_from",
            "scope", "param", "result", "declare", "start", "migrate", "state", "terminal", "skill", "facts", "fills",
            "slot", "from", "auto", "job", "composite_job", "call", "question", "link", "guard", "depends_on_config",
            "do", "llm", "role", "each", "consult", "completes", "as", "and", "or", "not", "in_worktree",
            "has_open_findings", "all_tasks_completed", "predicate", "text", "int", "enum", "schema", "list");

    @Test
    @DisplayName("the validator's reserved words are the 44 reserved keywords of the grammar")
    void shouldMatchTheSpecification() {
        assertEquals(new TreeSet<>(SPECIFIED_KEYWORDS), new TreeSet<>(RoleArtifactValidator.RESERVED_KEYWORDS),
                "the role validator names the reserved keyword set");
    }
}
