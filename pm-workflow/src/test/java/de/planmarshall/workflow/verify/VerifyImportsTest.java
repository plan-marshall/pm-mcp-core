/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.verify;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The packages of the workflow engine the verifier names (PM-IMPL-5): the main sources of
 * {@code de.planmarshall.workflow.verify} and of its check package name the syntax tree and themselves, and no package
 * that calls the verifier. The scan reads every qualified name of a source file, so an import and a qualified name in
 * a comment count alike, and a name that is wrapped after a dot counts too.
 */
@DisplayName("Packages the verifier names")
class VerifyImportsTest {

    private static final Path SOURCES = Path.of("src/main/java/de/planmarshall/workflow/verify");

    /** The packages of the engine the verifier may name: the syntax tree and its own. */
    private static final Set<String> BELOW = Set.of("ast", "verify");

    private static final Pattern WORKFLOW_PACKAGE = Pattern
            .compile("de\\s*\\.\\s*planmarshall\\s*\\.\\s*workflow\\s*\\.\\s*([a-z]+)\\b");

    private static List<Path> sourceFiles() {
        try (var files = Files.walk(SOURCES)) {
            return files.filter(file -> file.toString().endsWith(".java")).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<String> lines(Path file) {
        try {
            return Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * @param name  the name of the source, for the report
     * @param lines its lines
     * @return one entry for each name of a package of the engine outside {@link #BELOW}, with the line it starts on
     */
    private static List<String> outward(String name, List<String> lines) {
        var found = new ArrayList<String>();
        var source = String.join("\n", lines);
        var matcher = WORKFLOW_PACKAGE.matcher(source);
        while (matcher.find()) {
            if (!BELOW.contains(matcher.group(1))) {
                var line = 1 + source.substring(0, matcher.start()).chars().filter(c -> c == '\n').count();
                found.add("%s:%d names %s".formatted(name, line, matcher.group(1)));
            }
        }
        return found;
    }

    @Test
    @DisplayName("names the syntax tree and itself, and no package that calls it")
    void namesNoCaller() {
        var found = new ArrayList<String>();
        for (var file : sourceFiles()) {
            found.addAll(outward(SOURCES.relativize(file).toString(), lines(file)));
        }

        assertEquals(List.of(), found, "The verifier names no package above it");
    }

    @Test
    @DisplayName("reads the verifier and its checks, with the names of the syntax tree among them")
    void readsTheSources() {
        var files = sourceFiles();
        var relative = files.stream().map(file -> SOURCES.relativize(file).toString().replace('\\', '/')).toList();

        assertTrue(relative.contains("WorkflowValidator.java"), "The scan reads the validator itself");
        assertTrue(relative.contains("check/PlanVocabulary.java"), "The scan reads the check package too");
        assertTrue(files.stream().anyMatch(file -> lines(file).stream()
                        .anyMatch(line -> line.startsWith("import de.planmarshall.workflow.ast."))),
                "The scan sees the imports of the syntax tree");
    }

    @ParameterizedTest
    @ValueSource(strings = {"engine", "plan", "finalize", "setup"})
    @DisplayName("reports an import of a calling package that is put back (the four package names are the contract)")
    void reportsAnImportPutBack(String caller) {
        var planted = List.of("package de.planmarshall.workflow.verify;", "",
                "import de.planmarshall.workflow.ast.WorkflowDefinition;",
                "import de.planmarshall.workflow." + caller + ".Planted;");

        assertEquals(List.of("Planted.java:4 names " + caller), outward("Planted.java", planted),
                "The import of a caller is reported at its line");
    }

    @Test
    @DisplayName("reports an import that is wrapped after a dot, at the line it starts on")
    void reportsAWrappedImport() {
        var planted = List.of("package de.planmarshall.workflow.verify;", "", "import de.planmarshall.workflow.",
                "        plan.Planted;", "import de.planmarshall", "        .workflow.engine.Planted;");

        assertEquals(List.of("Planted.java:3 names plan", "Planted.java:5 names engine"),
                outward("Planted.java", planted), "A wrapped import of a caller is reported");
    }

    @Test
    @DisplayName("reports a qualified name in a comment as it reports an import")
    void reportsAQualifiedNameInAComment() {
        var planted = List.of(" * See {@link de.planmarshall.workflow.plan.PlanFacts}.");

        assertEquals(List.of("Planted.java:1 names plan"), outward("Planted.java", planted),
                "A qualified name in Javadoc is reported");
    }
}
