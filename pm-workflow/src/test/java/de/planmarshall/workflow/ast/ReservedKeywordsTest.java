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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;
import java.util.TreeSet;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The reserved words of the code are the closed list of the grammar: {@link ReservedKeywords#ALL} holds exactly the
 * words this test names, so a word added to or removed from the code alone fails here instead of being refused or
 * admitted unseen at run time.
 */
@DisplayName("The reserved keywords")
class ReservedKeywordsTest {

    /**
     * The contract: the words of the bullet <em>Reserved keywords</em> of
     * {@code doc/specification/workflow-dsl/01-grammar.adoc} (anchor {@code dsl-reserved-keywords}).
     */
    private static final Set<String> RESERVED = Set.of("workflow", "version", "format", "derived_from", "scope",
            "param", "result", "declare", "start", "migrate", "state", "terminal", "skill", "facts", "fills", "slot",
            "from", "auto", "job", "composite_job", "call", "question", "link", "guard", "depends_on_config", "do",
            "llm", "role", "each", "consult", "completes", "as", "and", "or", "not", "in_worktree",
            "has_open_findings", "all_tasks_completed", "predicate", "text", "int", "enum", "schema", "list");

    @Test
    @DisplayName("are the closed list of the grammar; the words are the contract")
    void shouldBeTheClosedListOfTheGrammar() {
        assertEquals(new TreeSet<>(RESERVED), new TreeSet<>(ReservedKeywords.ALL),
                "the code reserves the words of the grammar");
    }
}
