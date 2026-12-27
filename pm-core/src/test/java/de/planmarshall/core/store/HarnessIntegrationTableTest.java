/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pins the compiled {@link HarnessIntegrationTable} — its project skill directories, its protected project-configuration
 * paths and its instruction files — against the committed golden copy of the Harness Integration Table text. The golden
 * copy names the source path and the commit it was copied from (F-10); the sibling checkout is never read at test time.
 */
@EnableGeneratorController
@DisplayName("HarnessIntegrationTable: the compiled table pinned to the golden copy")
class HarnessIntegrationTableTest {

    private static final String GOLDEN = "/de/planmarshall/core/store/harness-integration-table.golden.adoc";

    private static final String SOURCE_PATH = "doc/specification/harness-integration/01-harness-detection.adoc";

    private static final Pattern SOURCE_LINE = Pattern.compile("^// Source: ([^ ]+) .*$", Pattern.MULTILINE);

    private static final Pattern COMMIT_LINE = Pattern.compile("^// Commit: ([0-9a-f]{40}) .*$", Pattern.MULTILINE);

    // the cell names the user directory, a slash and the project directory, each in backticks
    private static final Pattern PROJECT_SKILLS = Pattern.compile(" / `([^`]+?)/?`");

    private static final Pattern BACKTICKED = Pattern.compile("`([^`]+)`");

    @Test
    @DisplayName("the compiled table is pinned to the golden copy, provenance and every column")
    void pinsCompiledTableAgainstGoldenCopy() throws Exception {
        var golden = golden();
        var source = SOURCE_LINE.matcher(golden);
        var commit = COMMIT_LINE.matcher(golden);

        assertAll("Golden copy provenance",
                () -> assertTrue(source.find(), "the golden copy names its source path"),
                () -> assertEquals(SOURCE_PATH, source.group(1), "the golden copy names the source file"),
                () -> assertTrue(commit.find(), "the golden copy names its source commit"));
        var rows = parseRows(golden);
        var harnesses = HarnessIntegrationTable.HARNESSES;
        assertEquals(harnesses.size(), rows.size(), "the compiled table matches the golden rows");
        for (var index = 0; index < rows.size(); index++) {
            var row = rows.get(index);
            var harness = harnesses.get(index);
            assertAll("Harness row " + row.profile(),
                    () -> assertEquals(row.profile(), harness.profile(), "the profile id matches the golden table"),
                    () -> assertEquals(row.projectSkillDirectory(), harness.projectSkillDirectory(),
                            "the project skill directory matches"),
                    () -> assertEquals(row.protectedProjectConfigurationPaths(),
                            harness.protectedProjectConfigurationPaths(),
                            "the protected project-configuration paths match"),
                    () -> assertEquals(row.instructionFiles(), harness.instructionFiles(),
                            "the instruction files match the golden table"));
        }
    }

    @Test
    @DisplayName("the table exposes the union of its columns and looks up one harness by profile")
    void exposesUnionsAndProfileLookup() {
        var unknown = "x-" + Generators.letterStrings(3, 10).next();

        var protectedPaths = HarnessIntegrationTable.protectedProjectConfigurationPaths();
        var instructionFiles = HarnessIntegrationTable.instructionFiles();
        assertAll("Table accessors",
                () -> assertTrue(protectedPaths.contains(".claude/**"), "the harness paths include the Claude glob"),
                () -> assertTrue(protectedPaths.contains(".agents/**"), "the harness paths include the shared dir"),
                () -> assertEquals(protectedPaths.stream().distinct().toList(), protectedPaths,
                        "the protected paths list holds no duplicate"),
                () -> assertTrue(instructionFiles.contains("CLAUDE.md"), "the instruction files name CLAUDE.md"),
                () -> assertTrue(instructionFiles.contains(".claude/rules/**/*.md"),
                        "the instruction files name the rule files"),
                () -> assertEquals("claude", HarnessIntegrationTable.byProfile("claude").orElseThrow().profile(),
                        "the lookup finds the Claude row"),
                () -> assertTrue(HarnessIntegrationTable.byProfile(unknown).isEmpty(),
                        "an unknown profile resolves to no row"));
    }

    @Test
    @DisplayName("a harness row refuses a blank profile and absent columns")
    void refusesIncompleteRow() {
        var directory = "." + Generators.letterStrings(3, 10).next() + "/skills";

        assertAll("Harness row invariants",
                () -> assertThrows(NullPointerException.class,
                        () -> new HarnessIntegrationTable.Harness("claude", null, List.of(), List.of()),
                        "an absent project skill directory is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new HarnessIntegrationTable.Harness(" ", directory, List.of(), List.of()),
                        "a blank profile is refused by the row"),
                () -> assertThrows(NullPointerException.class,
                        () -> new HarnessIntegrationTable.Harness("claude", directory, null, List.of()),
                        "an absent project-configuration column is refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> new HarnessIntegrationTable.Harness("claude", directory, List.of(), null),
                        "an absent instruction-files column is refused"));
    }

    private static String golden() throws IOException {
        try (var stream = HarnessIntegrationTableTest.class.getResourceAsStream(GOLDEN)) {
            assertNotNull(stream, "the golden table resource is present");
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static List<ParsedRow> parseRows(String golden) {
        var lines = golden.lines().toList();
        var start = lines.indexOf("|===");
        var end = lines.lastIndexOf("|===");
        assertTrue(start >= 0 && end > start, "the golden copy holds the delimited table block");
        var cellLines = lines.subList(start + 1, end).stream().filter(line -> line.startsWith("|")).toList();
        // the first cell line is the single-line table header naming the five columns
        assertTrue(cellLines.size() > 1, "the golden table holds a header and body rows");
        var cells = cellLines.subList(1, cellLines.size()).stream().map(line -> line.substring(1)).toList();
        assertEquals(0, cells.size() % 5, "the golden table holds complete five-column rows");
        var rows = new ArrayList<ParsedRow>();
        for (var index = 0; index < cells.size(); index += 5) {
            var skills = PROJECT_SKILLS.matcher(cells.get(index + 2));
            assertTrue(skills.find(), "the golden row names a project skill directory");
            rows.add(new ParsedRow(stripBackticks(cells.get(index)), skills.group(1), backticked(cells.get(index + 3)),
                    instructionFiles(cells.get(index + 4))));
        }
        return List.copyOf(rows);
    }

    // the golden text names every instruction file in backticks; the import syntax `@<path>` and the `.md` suffix of
    // the directory phrase are prose, and a directory token followed by `.md` names every markdown file below it
    private static List<String> instructionFiles(String cell) {
        var tokens = backticked(cell);
        var files = new LinkedHashSet<String>();
        for (var index = 0; index < tokens.size(); index++) {
            var token = tokens.get(index);
            if ("@<path>".equals(token)) {
                continue;
            }
            if (".md".equals(token)) {
                if (index + 1 < tokens.size() && tokens.get(index + 1).endsWith("/")) {
                    files.add(tokens.get(index + 1) + "**/*.md");
                    index++;
                }
                continue;
            }
            if (token.indexOf('.') < 0 && token.indexOf('/') < 0) {
                continue;
            }
            files.add(token);
        }
        return List.copyOf(files);
    }

    private static List<String> backticked(String cell) {
        var tokens = new ArrayList<String>();
        var matcher = BACKTICKED.matcher(cell);
        while (matcher.find()) {
            tokens.add(matcher.group(1));
        }
        return List.copyOf(tokens);
    }

    private static String stripBackticks(String cell) {
        var trimmed = cell.trim();
        return trimmed.startsWith("`") && trimmed.endsWith("`") && trimmed.length() > 2
                ? trimmed.substring(1, trimmed.length() - 1)
                : trimmed;
    }

    private record ParsedRow(String profile, String projectSkillDirectory,
    List<String> protectedProjectConfigurationPaths, List<String> instructionFiles) {
    }
}
