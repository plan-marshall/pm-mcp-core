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
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The guard of the direction of the engine's dependencies: of the packages of this module, a class of
 * {@code workflow.engine} names only its own package, {@code workflow.ast} and the packages below the engine, which
 * are {@code workflow.dsl}, {@code workflow.input}, {@code workflow.finalize} and {@code workflow.verify}. A package is
 * below the engine as long as it names none above it, and this test holds each of them to that: with
 * {@code workflow.sanity}, which {@code workflow.finalize} uses, they name only {@code workflow.ast} and one another.
 * <p>
 * The scan reads every qualified name of this module in every source file of the package, wherever it stands: in an
 * import of any form, in code and in a comment. A name of a package the engine may not use is compared with
 * {@code src/test/resources/engine-caller-imports.txt}, which is empty: a name that is not in that file fails the test,
 * and a line added to the file is a change of its own that a reviewer reads, as with the other scans of this
 * repository. No type of the walk of an advance may have a line in the file. What the scan cannot see is a type used
 * through an import of another module. The package names and the file names are the contract of this test.
 */
@DisplayName("Imports of the engine package")
class EngineImportsTest {

    private static final Path SOURCES = Path.of("src/main/java/de/planmarshall/workflow/engine");
    private static final Path BASELINE = Path.of("src/test/resources/engine-caller-imports.txt");
    private static final Path FOUND = Path.of("target/engine-caller-imports-found.txt");

    /** The packages of this module the engine may use. */
    private static final Set<String> ALLOWED = Set.of("de.planmarshall.workflow.ast", "de.planmarshall.workflow.engine",
            "de.planmarshall.workflow.dsl", "de.planmarshall.workflow.input", "de.planmarshall.workflow.finalize",
            "de.planmarshall.workflow.verify");

    /** The packages below the engine and what they stand on; none of them may import a package that is not here. */
    private static final List<String> BELOW = List.of("ast", "dsl", "input", "finalize", "sanity", "verify");

    private static final Path MAIN = Path.of("src/main/java/de/planmarshall/workflow");

    private static final String MODULE = "de.planmarshall.workflow.";

    /** The walk of an advance and what it stands on: the part an interpreter replaces imports no caller at all. */
    private static final Set<String> WALK = Set.of("StateWalk.java", "EngineWalk.java", "Frames.java", "Advance.java",
            "Routing.java", "PrimitiveRuns.java", "OperatorLinks.java", "PlanPause.java", "ScopePhase.java",
            "EngineParts.java", "CallStack.java", "GuardEvaluator.java", "EngineStep.java", "EngineEvent.java",
            "RestingWait.java");

    /** A qualified name of this module: a package, a type, a member or a wildcard, also wrapped at a separator. */
    private static final Pattern NAME = Pattern.compile(
            "\\bde\\s*\\.\\s*planmarshall\\s*\\.\\s*workflow(?:\\s*\\.\\s*(?:\\w+|\\*))+");

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    @Test
    @DisplayName("an import of a caller's package is found, an import of the allowed packages is not")
    void findsAPlantedImport() {
        assertEquals(List.of("Planted.java de.planmarshall.workflow.plan.PlanInstance"),
                callerImports("Planted.java", """
                                                package de.planmarshall.workflow.engine;
                        
                                                import java.util.Collection;
                        import java.util.List;
                        
                                                import de.planmarshall.core.store.WorkflowStatus;
                                                import de.planmarshall.workflow.ast.StateNode;
                                                import de.planmarshall.workflow.plan.PlanInstance;
                                                """), "the import of the plan package is found");
        assertEquals(List.of("Planted.java de.planmarshall.workflow.plan.PlanInstanceHeader.Lane"),
                callerImports("Planted.java", "import static de.planmarshall.workflow.plan.PlanInstanceHeader.Lane;"),
                "a static import of a caller is found");
        assertEquals(List.of("Planted.java de.planmarshall.workflow.astx.Node"),
                callerImports("Planted.java", "import de.planmarshall.workflow.astx.Node;"),
                "a package that only starts like an allowed one is found");
        assertEquals(List.of("Planted.java de.planmarshall.workflow.plan.*"),
                callerImports("Planted.java", "import de.planmarshall.workflow.plan.*;"),
                "a wildcard import of a caller's package is found");
        assertEquals(List.of("Planted.java de.planmarshall.workflow.plan.PlanInstanceHeader.*"),
                callerImports("Planted.java", "import static de.planmarshall.workflow.plan.PlanInstanceHeader.*;"),
                "a static wildcard import of a caller is found");
        assertTrue(callerImports("Planted.java", """
                import de.planmarshall.workflow.ast.StateBehavior.AutoStep;
                import de.planmarshall.workflow.engine.WorkflowEngine.Ports;
                import de.planmarshall.workflow.ast.*;
                import static de.planmarshall.workflow.engine.WorkflowEngine.*;
                /** {@link de.planmarshall.workflow.verify.WorkflowValidator} of de.planmarshall.workflow.dsl. */
                """).isEmpty(), "allowed packages pass, also as wildcard and in a comment");
        assertEquals(List.of("Planted.java de.planmarshall.workflow.plan.InstanceComposition.Entry",
                        "Planted.java de.planmarshall.workflow.plan.PlanInstance",
                        "Planted.java de.planmarshall.workflow.chat.PlanChatApply"),
                callerImports("Planted.java", """
                        /** See {@link de.planmarshall.workflow.plan.InstanceComposition.Entry}. */
                        class Planted {
                            de.planmarshall.workflow.plan.PlanInstance instance;
                              import
                                de.planmarshall.workflow.chat.PlanChatApply;
                        }
                        """), "a name in a comment, in code and in a split import is found");
        assertEquals(List.of("Planted.java de.planmarshall.workflow.plan.PlanInstance"),
                callerImports("Planted.java", """
                        import de.planmarshall.workflow.
                            plan . PlanInstance;
                        """), "a name wrapped at a separator is found");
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

    @Test
    @DisplayName("no package below the engine names one above it")
    void thePackagesBelowNameNoneAbove() throws Exception {
        var allowed = BELOW.stream().map(below -> MODULE + below).toList();
        var above = new TreeSet<String>();
        for (var below : BELOW) {
            try (var files = Files.walk(MAIN.resolve(below))) {
                for (var file : files.filter(file -> file.getFileName().toString().endsWith(".java")).toList()) {
                    names(Files.readString(file), allowed).forEach(named -> above.add(MAIN.relativize(file) + " "
                            + named));
                }
            }
        }

        assertEquals(Set.of(), above, "a package below the engine names none above");
        assertEquals(List.of("de.planmarshall.workflow.engine.WorkflowEngine", "de.planmarshall.workflow.plan.*"),
                names("""
                        import de.planmarshall.workflow.ast.StateNode;
                        import de.planmarshall.workflow.sanity.SanityFinding;
                        import de.planmarshall.workflow.engine.WorkflowEngine;
                        import de.planmarshall.workflow.plan.*;
                        """, allowed), "a planted name of the engine or of the plan is found");
        assertTrue(ALLOWED.stream().map(name -> name.substring(MODULE.length()))
                        .allMatch(name -> "engine".equals(name) || BELOW.contains(name)),
                "the engine may use only packages below it");
    }

    /** The qualified names of this module in a source that lie in none of the allowed packages, in their order. */
    private static List<String> names(String source, Collection<String> allowed) {
        return NAME.matcher(source).results().map(match -> WHITESPACE.matcher(match.group()).replaceAll(""))
                .filter(named -> allowed.stream().noneMatch(name -> named.equals(name) || named.startsWith(name + ".")))
                .distinct().toList();
    }

    private static Set<String> scan() throws IOException {
        var found = new TreeSet<String>();
        try (var files = Files.walk(SOURCES)) {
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
        return names(source, ALLOWED).stream().map(named -> fileName + " " + named).toList();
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
