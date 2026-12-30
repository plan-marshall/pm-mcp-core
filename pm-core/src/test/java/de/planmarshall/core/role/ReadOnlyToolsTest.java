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

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The tools a chat's worker holds (PM-WF-24; Model Work § Tool Sets): of a role's tools the PM-MCP tools of the class
 * {@code read_only} and the harness tools of the closed list of reading and search tools. A tool that writes or runs a
 * command and a name the list does not know are dropped, so a chat routed to a writer role cannot write the checkout
 * where only the tool set holds it.
 */
@EnableGeneratorController
@DisplayName("The tools of a chat's worker")
class ReadOnlyToolsTest {

    /** The reading tool of the fourth harness, which a tool set names by this exact name. */
    private static final String READ_FILE = "read_file";

    /**
     * The reading and search tools of the four harnesses, the contract: the rows {@code read_file},
     * {@code search_code} and {@code find_files} of the placeholder table, Harness Profiles § Normative Placeholder
     * Syntax &amp; Resolution Table ({@code doc/specification/harness-profiles/02-placeholders.adoc}), one line per
     * row.
     */
    private static final Set<String> SPECIFIED_READING_TOOLS = Set.of(
            "Read", "read", "view_file", READ_FILE,
            "Grep", "grep", "grep_search", "grep_files",
            "Glob", "glob", "find_by_name", "list_dir");

    static Stream<Arguments> toolSets() {
        var unknown = "tool" + Generators.letterStrings(6, 12).next();
        // The names are the contract: the harness tools of the profiles, the PM-MCP tools of the classes, and a tool
        // set that names each tool by its exact name, never by a pattern.
        return Stream.of(
                Arguments.of("a writer's Read, Grep, Write, Edit and Bash leave Read and Grep",
                        List.of("Read", "Grep", "Write", "Edit", "Bash"), List.of("Read", "Grep")),
                Arguments.of("a harness tool the list does not know is dropped",
                        List.of("read", unknown, "glob"), List.of("read", "glob")),
                Arguments.of("a name that differs from a listed one in case only is dropped",
                        List.of("READ_FILE", READ_FILE, "GLOB"), List.of(READ_FILE)),
                Arguments.of("a name with an argument pattern is no listed name",
                        List.of("Read(**)", "Bash(cat:*)", "Grep"), List.of("Grep")),
                Arguments.of("the PM-MCP tools of the class read_only stay and a writer's pm_build goes",
                        List.of("pm_wait", "pm_state", "pm_do", "pm_skill", "pm_skill_file", "pm_build", "pm_lsp"),
                        List.of("pm_wait", "pm_state", "pm_do", "pm_skill", "pm_skill_file", "pm_lsp")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("toolSets")
    @DisplayName("a chat's worker keeps the reading tools of its role, by their exact names")
    void onlyTheReadingToolsStay(String description, List<String> tools, List<String> expected) {
        var kept = RoleValidation.readOnlyTools(tools);

        assertEquals(expected, kept, "only the reading tools should stay");
    }

    @Test
    @DisplayName("the closed list is the reading and search rows of the placeholder table")
    void listIsTheSpecificationsReadingRows() {
        assertEquals(new TreeSet<>(SPECIFIED_READING_TOOLS), new TreeSet<>(RoleValidation.READING_HARNESS_TOOLS),
                "the code should name the table's reading tools");
    }
}
