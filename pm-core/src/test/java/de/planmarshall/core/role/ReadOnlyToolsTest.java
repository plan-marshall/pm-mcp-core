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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The tools a chat's worker holds (PM-WF-24; Model Work § Tool Sets): of a role's tools the PM-MCP tools of the class
 * {@code read_only} and the harness tools of the closed list of reading and search tools. A tool that writes or runs a
 * command and a name the list does not know are dropped, so a chat routed to a writer role cannot write the checkout
 * where only the tool set holds it.
 */
@EnableGeneratorController
@DisplayName("The tools of a chat's worker")
class ReadOnlyToolsTest {

    private static final Path PLACEHOLDERS = Path.of("../doc/specification/harness-profiles/02-placeholders.adoc");

    /** The rows of the placeholder table whose tools read or search; the names are the specification's. */
    private static final Set<String> READING_ROWS = Set.of("|`{{tool:read_file}}`", "|`{{tool:search_code}}`",
            "|`{{tool:find_files}}`");

    @Test
    @DisplayName("a writer's Read, Grep, Write, Edit and Bash leave Read and Grep")
    void writingHarnessToolsAreDropped() {
        // The names are the contract: the harness tools of the claude profile.
        var tools = List.of("Read", "Grep", "Write", "Edit", "Bash");

        var kept = RoleValidation.readOnlyTools(tools);

        assertEquals(List.of("Read", "Grep"), kept, "only the reading tools should stay");
    }

    @Test
    @DisplayName("a harness tool the list does not know is dropped")
    void unknownHarnessToolIsDropped() {
        var unknown = "tool" + Generators.letterStrings(6, 12).next();

        var kept = RoleValidation.readOnlyTools(List.of("read", unknown, "glob"));

        assertAll(
                () -> assertFalse(kept.contains(unknown), "the unknown harness tool should be dropped"),
                () -> assertEquals(List.of("read", "glob"), kept, "the known reading tools should stay"));
    }

    @Test
    @DisplayName("a name that differs from a listed one in case only is dropped")
    void namesAreMatchedExactly() {
        // The names are the contract: a tool set names each tool by its exact name, never by a pattern.
        var kept = RoleValidation.readOnlyTools(List.of("READ_FILE", "read_file", "GLOB"));

        assertEquals(List.of("read_file"), kept, "only the exact name should stay");
    }

    @Test
    @DisplayName("the PM-MCP tools of the class read_only stay and a writer's pm_build goes")
    void pmToolsFollowTheReadOnlyClass() {
        // The names are the contract of the tool sets of the classes.
        var tools = List.of("pm_wait", "pm_state", "pm_do", "pm_skill", "pm_skill_file", "pm_build", "pm_lsp");

        var kept = RoleValidation.readOnlyTools(tools);

        assertEquals(List.of("pm_wait", "pm_state", "pm_do", "pm_skill", "pm_skill_file", "pm_lsp"), kept,
                "the read_only PM-MCP tools should stay");
    }

    @Test
    @DisplayName("the closed list is the reading and search rows of the placeholder table")
    void listIsTheSpecificationsReadingRows() throws IOException {
        var lines = Files.readAllLines(PLACEHOLDERS, StandardCharsets.UTF_8);
        var named = new ArrayList<String>();
        for (var index = 0; index < lines.size(); index++) {
            if (READING_ROWS.contains(lines.get(index))) {
                // The four cells below a placeholder are its names on the four harnesses.
                lines.subList(index + 1, index + 5).forEach(cell -> named.add(cell.substring(2, cell.length() - 1)));
            }
        }

        assertAll(
                () -> assertEquals(12, named.size(), "three rows of four harnesses should be read"),
                () -> assertEquals(new TreeSet<>(named), new TreeSet<>(RoleValidation.READING_HARNESS_TOOLS),
                        "the code and the table should name one set"));
    }
}
