/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The guard of the direction of the engine's dependencies: of the packages of this module, a class of
 * {@code workflow.engine} imports only {@code workflow.ast} and its own package.
 * <p>
 * The scan reads the import lines of every source file of the package and compares the imports of another package of
 * the module with {@code src/test/resources/engine-caller-imports.txt}, the imports that reach back into a caller of
 * the engine as they stand. An import that is not in that file fails the test, so a removed import does not come back
 * unnoticed: a line added to the file is a change of its own that a reviewer reads, as with the other scans of this
 * repository, and the file is meant to lose lines only. The types of the walk of an advance are held to more by this
 * test itself: none of them may have a line in the file. A wildcard import counts as an import of its package. The
 * package names and the file names are the contract of this test.
 */
@DisplayName("Imports of the engine package")
class EngineImportsTest {

    private static final Path SOURCES = Path.of("src/main/java/de/planmarshall/workflow/engine");
    private static final Path BASELINE = Path.of("src/test/resources/engine-caller-imports.txt");
    private static final Path FOUND = Path.of("target/engine-caller-imports-found.txt");

    /** The packages of this module the engine may use. */
    private static final Set<String> ALLOWED = Set.of("de.planmarshall.workflow.ast", "de.planmarshall.workflow.engine");

    private static final String MODULE = "de.planmarshall.workflow.";

    /** The walk of an advance and what it stands on: the part an interpreter replaces imports no caller at all. */
    private static final Set<String> WALK = Set.of("StateWalk.java", "EngineWalk.java", "Frames.java", "Advance.java",
            "Routing.java", "PrimitiveRuns.java", "OperatorLinks.java", "PlanPause.java", "ScopePhase.java",
            "EngineParts.java", "CallStack.java", "GuardEvaluator.java", "EngineStep.java", "EngineEvent.java",
            "RestingWait.java");

    private static final Pattern IMPORT = Pattern.compile("^import\\s+(?:static\\s+)?((?:\\w+\\.)*(?:\\w+|\\*))\\s*;");

    @Test
    @DisplayName("an import of a caller's package is found, an import of the allowed packages is not")
    void findsAPlantedImport() {
        assertEquals(List.of("Planted.java de.planmarshall.workflow.plan.CompositionEvent"),
                callerImports("Planted.java", """
                        package de.planmarshall.workflow.engine;

                        import java.util.List;

                        import de.planmarshall.core.store.WorkflowStatus;
                        import de.planmarshall.workflow.ast.StateNode;
                        import de.planmarshall.workflow.plan.CompositionEvent;
                        """), "the import of the plan package is found");
        assertEquals(List.of("Planted.java de.planmarshall.workflow.verify.WorkflowValidator.Rule"),
                callerImports("Planted.java", "import static de.planmarshall.workflow.verify.WorkflowValidator.Rule;"),
                "a static import of a caller is found");
        assertEquals(List.of("Planted.java de.planmarshall.workflow.astx.Node"),
                callerImports("Planted.java", "import de.planmarshall.workflow.astx.Node;"),
                "a package that only starts like an allowed one is found");
        assertEquals(List.of("Planted.java de.planmarshall.workflow.plan.*"),
                callerImports("Planted.java", "import de.planmarshall.workflow.plan.*;"),
                "a wildcard import of a caller's package is found");
        assertEquals(List.of("Planted.java de.planmarshall.workflow.verify.WorkflowValidator.*"),
                callerImports("Planted.java", "import static de.planmarshall.workflow.verify.WorkflowValidator.*;"),
                "a static wildcard import of a caller is found");
        assertTrue(callerImports("Planted.java", """
                import de.planmarshall.workflow.ast.StateBehavior.AutoStep;
                import de.planmarshall.workflow.engine.WorkflowEngine.Ports;
                import de.planmarshall.workflow.ast.*;
                import static de.planmarshall.workflow.engine.WorkflowEngine.*;
                // import de.planmarshall.workflow.plan.CompositionEvent;
                """).isEmpty(), "allowed packages, their wildcards and a comment pass");
    }

    @Test
    @DisplayName("the engine imports no caller beyond the recorded lines")
    void importsNoCallerBeyondTheBaseline() throws Exception {
        var found = scan();
        var baseline = baseline();

        if (!baseline.equals(found)) {
            var dumped = Files.write(FOUND, found);
            fail("the imports of the engine differ from their baseline; compare " + dumped + " with " + BASELINE);
        }
    }

    @Test
    @DisplayName("no type of the walk of an advance imports a caller")
    void theWalkImportsNoCaller() throws Exception {
        var ofTheWalk = scan().stream().filter(entry -> WALK.contains(entry.substring(0, entry.indexOf(' ')))).toList();

        assertEquals(List.of(), ofTheWalk, "a type of the walk imports no caller of the engine");
        assertEquals(List.of(), WALK.stream().filter(file -> !Files.isRegularFile(SOURCES.resolve(file))).toList(),
                "every listed type of the walk is a source file");
        assertFalse(baseline().stream().anyMatch(entry -> WALK.contains(entry.substring(0, entry.indexOf(' ')))),
                "the baseline admits no import for a walk type");
    }

    private static Set<String> scan() throws IOException {
        var found = new TreeSet<String>();
        try (var files = Files.list(SOURCES)) {
            files.filter(file -> file.getFileName().toString().endsWith(".java")).forEach(file -> {
                try {
                    found.addAll(callerImports(file.getFileName().toString(), Files.readString(file)));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        }
        return found;
    }

    /** The imports of one source that name a package of this module the engine may not use, as baseline entries. */
    private static List<String> callerImports(String fileName, String source) {
        return source.lines().map(IMPORT::matcher).filter(Matcher::find)
                .map(matcher -> matcher.group(1))
                .filter(imported -> imported.startsWith(MODULE))
                .filter(imported -> ALLOWED.stream().noneMatch(allowed -> imported.startsWith(allowed + ".")))
                .map(imported -> fileName + " " + imported).toList();
    }

    private static Set<String> baseline() throws IOException {
        var entries = new TreeSet<String>();
        for (var line : Files.readAllLines(BASELINE)) {
            if (!line.isBlank() && !line.startsWith("#")) {
                entries.add(line.strip());
            }
        }
        return entries;
    }
}
