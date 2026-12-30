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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Every production of the grammar has its place in the plan dialect")
class GrammarProductionsHaveAPlaceTest {

    /**
     * The productions of the grammar in its order, the contract: the block <em>Formal EBNF Grammar for the Workflow
     * DSL</em> of the Workflow DSL specification, file {@code 01-grammar.adoc}. A production added there is added
     * here and gets its row in the guide.
     */
    private static final List<String> PRODUCTIONS = List.of(
            "workflow_file", "workflow_header", "scope_decl", "subworkflow_decl", "result_decl", "declare_decl",
            "decide_decl", "quorum_args", "decision_kind", "start_decl", "entry_decl", "entry_name", "migrate_decl",
            "state_decl", "terminal_decl", "outcome_class", "skill_clause", "facts_clause", "fills_clause",
            "state_body", "auto_clause", "job_clause", "consult_clause", "entity_kind", "role_name", "call_clause",
            "call_arg_list", "call_arg", "call_value", "slot_ref", "input_type", "question_clause",
            "question_class", "link_clause", "relation", "link_form", "link_id_pattern", "entity_placeholder",
            "param_list", "param_decl", "type_spec", "scalar_type", "enum_type", "schema_ref", "schema_name",
            "int_range", "guard_clause", "config_condition", "config_value", "guard_expr", "guard_term",
            "guard_factor", "guard_atom", "link_action", "outcome_transition", "result_guard", "completes_clause",
            "step_completion", "step_id", "step_segment", "config_key", "state_id", "primitive_id", "skill_path",
            "outcome_id", "action_id", "identifier", "param_name", "enum_value", "positive_int",
            "positive_int_or_zero", "letter", "lowercase_alpha", "uppercase_alpha", "digit", "nonzero_digit",
            "any_char_except_nl", "EOL");

    // A fixture path: the developer guide of the package.
    private static final Path GUIDE = Path.of("doc/developer/workflow-dialect.adoc");

    private static final Pattern ROW = Pattern.compile("(?m)^\\|`([A-Za-z_]+)`\\n\\|(.+)\\n\\|.+$");

    @Test
    @DisplayName("the guide names every production of the grammar in the order of the grammar, with its part")
    void everyProductionHasARow() throws Exception {
        var rows = ROW.matcher(Files.readString(GUIDE, StandardCharsets.UTF_8)).results()
                .map(match -> match.group(1)).toList();

        assertEquals(PRODUCTIONS, rows, "one row per production of the grammar");
    }
}
