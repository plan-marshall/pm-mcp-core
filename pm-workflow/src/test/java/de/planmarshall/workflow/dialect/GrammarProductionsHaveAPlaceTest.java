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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Every production of the grammar has its place in the plan dialect")
class GrammarProductionsHaveAPlaceTest {

    // Both paths are fixture paths: the grammar of the specification and the developer guide of the package.
    private static final Path GRAMMAR = Path.of("../doc/specification/workflow-dsl/01-grammar.adoc");
    private static final Path GUIDE = Path.of("doc/developer/workflow-dialect.adoc");

    private static final Pattern PRODUCTION = Pattern.compile("(?m)^([A-Za-z_]+)\\s+= ");
    private static final Pattern ROW = Pattern.compile("(?m)^\\|`([A-Za-z_]+)`\\n\\|(.+)\\n\\|.+$");

    @Test
    @DisplayName("the guide names every production of the grammar in the order of the grammar, with its part")
    void everyProductionHasARow() throws IOException {
        var productions = PRODUCTION.matcher(Files.readString(GRAMMAR, StandardCharsets.UTF_8)).results()
                .map(match -> match.group(1)).toList();
        var rows = ROW.matcher(Files.readString(GUIDE, StandardCharsets.UTF_8)).results()
                .map(match -> match.group(1)).toList();

        assertTrue(productions.containsAll(List.of("workflow_file", "guard_atom", "EOL")),
                "the grammar is read with its productions");
        assertEquals(productions, rows, "one row per production of the grammar");
    }
}
