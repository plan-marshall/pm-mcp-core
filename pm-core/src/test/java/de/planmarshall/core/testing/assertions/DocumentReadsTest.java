/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.testing.assertions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The controls of the scan for a test that opens a document of the specification. The fixture sources and the reported
 * lines are the contract: each fixture is the form of a reader the rule names, or a neighbour that is none.
 */
@DisplayName("Document reads")
class DocumentReadsTest {

    private static final String NAME = "FixtureTest";
    private static final String PATH = "de/planmarshall/fixture/" + NAME + ".java";
    private static final String NO_REASON = NAME + ": the exception gives no reason";
    private static final String PACKAGE = "de/planmarshall/fixture";
    private static final String FIELD = """
            class FixtureTest {
                Object file = %s;
            }
            """;
    private static final String READER = "class FixtureTest { Object file = Path.of(\"../doc/plans/README.adoc\"); }";
    private static final String CLEAN = "class FixtureTest { Object file = Path.of(\"src/test/resources/list.txt\"); }";
    private static final String READER_LINE = PATH + ":1: \"../doc/plans/README.adoc\" names doc/plans";

    static Stream<Arguments> readers() {
        return Stream.of(
                Arguments.of("Path.of(\"../doc/specification/timeouts/02.adoc\")",
                        "\"../doc/specification/timeouts/02.adoc\" names doc/specification"),
                Arguments.of("Path.of(\"../../doc/specification\")",
                        "\"../../doc/specification\" names doc/specification"),
                Arguments.of("Files.readString(Path.of(\"../doc/Traceability.adoc\"))",
                        "\"../doc/Traceability.adoc\" names doc/Traceability.adoc"),
                Arguments.of("Files.readString(Path.of(\"../doc/Specification.adoc\"))",
                        "\"../doc/Specification.adoc\" names doc/Specification.adoc"),
                Arguments.of("Files.readString(Path.of(\"../doc/ImplementationWatch.adoc\"))",
                        "\"../doc/ImplementationWatch.adoc\" names doc/ImplementationWatch.adoc"),
                Arguments.of("root().resolve(\"doc/implementation-watch/a.adoc\")",
                        "\"doc/implementation-watch/a.adoc\" names doc/implementation-watch"),
                Arguments.of("new File(\"..\\\\doc\\\\plans\\\\README.adoc\")",
                        "\"../doc/plans/README.adoc\" names doc/plans"),
                Arguments.of("Path.of(\"../doc/./plans//README.adoc\")",
                        "\"../doc/plans/README.adoc\" names doc/plans"),
                Arguments.of("Path.of(\"../doc\", \"./specification/a.adoc\")",
                        "\"../doc\" names doc and specification as separate segments"),
                Arguments.of("Path.of(\"../doc/.\", \"specification/a.adoc\")",
                        "\"../doc\" names doc and specification as separate segments"),
                Arguments.of("Path.of(\"../doc/adr/../plans/README.adoc\")",
                        "\"../doc/plans/README.adoc\" names doc/plans"),
                Arguments.of("Path.of(\"../doc\", path)",
                        "\"../doc\" names doc with a rest that is no literal"),
                Arguments.of("Path.of(\"../doc/\" + name)",
                        "\"../doc/\" names doc with a rest that is no literal"),
                Arguments.of("Paths.get(\"doc\", name)",
                        "\"doc\" names doc with a rest that is no literal"),
                Arguments.of("Path.of(\"../doc\")",
                        "\"../doc\" names doc as a base, with the rest left to a later call"),
                Arguments.of("Files.walk(Path.of(\"..\", \"doc\"))",
                        "\"doc\" names doc as a base, with the rest left to a later call"),
                Arguments.of("base(\"../../doc\", name)",
                        "\"../../doc\" names doc with a rest that is no literal"),
                Arguments.of("Path.of(\"..\", \"doc\", \"specification\", \"domain.adoc\")",
                        "\"doc\" names doc and specification as separate segments"),
                Arguments.of("root.resolve(\"doc\")\n        .resolve(\"plans/README.adoc\")",
                        "\"doc\" names doc and plans as separate segments"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("readers")
    @DisplayName("a literal that opens one of the documents is reported with its line and its form")
    void reportsAReader(String expression, String reported) {
        var hits = DocumentReads.scanSource(PATH, FIELD.formatted(expression));

        assertEquals(List.of(PATH + ":2: " + reported), hits, "the reader should be the one reported line");
    }

    static Stream<Arguments> neighbours() {
        return Stream.of(
                Arguments.of("null; // Path.of(\"../doc/specification/a.adoc\")"),
                Arguments.of("null; /* see \"../doc/Traceability.adoc\" */"),
                Arguments.of("Path.of(\"../doc/adr/016-schemas.adoc\")"),
                Arguments.of("root.resolve(\"doc\").resolve(\"developer\")"),
                Arguments.of("temp.resolve(\"doc\")"),
                Arguments.of("Files.walk(root.resolve(\"doc\"))"),
                Arguments.of("new PathClaim(\"doc\", name)"),
                Arguments.of("Path.of(\"../documentation/specification\")"),
                Arguments.of("Path.of(\"../doc/specification-notes/a.adoc\")"),
                Arguments.of("\"\"\"\n        ../doc/specification/a.adoc\n        \"\"\""),
                Arguments.of("Path.of(\"../doc/log-messages/pm-core.adoc\")"),
                Arguments.of("URI.create(\"https://example.org/api/doc\")"),
                Arguments.of("Path.of(\"../doc/plans.adoc\")"),
                Arguments.of("Path.of(\"../archive.doc/plans/README.adoc\")"),
                Arguments.of("Path.of(\"../doc/Traceability.adoc.bak\")"),
                Arguments.of("Path.of(\"../archive@doc/plans/README.adoc\")"),
                Arguments.of("Path.of(\"../doc/plans@backup/README.adoc\")"),
                Arguments.of("root.resolve(\"doc\").resolveSibling(\"plans/README.adoc\")"),
                Arguments.of("Path.of(\"..\", DOC, \"specification\")"),
                Arguments.of("root.resolve(\"doc\").normalize().resolve(\"plans\")"),
                Arguments.of("\"../doc/%s/a.adoc\".formatted(name)"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("neighbours")
    @DisplayName("a comment, another tree, a segment that makes no such path and the stated limits are no hit")
    void passesANeighbour(String expression) {
        var hits = DocumentReads.scanSource(PATH, FIELD.formatted(expression));

        assertEquals(List.of(), hits, "a neighbour of the rule should not be reported");
    }

    @Test
    @DisplayName("the name a test displays is no hit, and a value it is parameterized with is one")
    void displayNamesAreNoPath() {
        var source = """
                class FixtureTest {
                    @Test
                    @DisplayName("reads no file below doc/specification")
                    void named() {
                    }

                    @ParameterizedTest(name = "../doc/plans/{0}")
                    @ValueSource(strings = {"../doc/plans/README.adoc"})
                    void parameterized(String path) {
                    }
                }
                """;

        var hits = DocumentReads.scanSource(PATH, source);

        assertEquals(List.of(PATH + ":8: \"../doc/plans/README.adoc\" names doc/plans"), hits,
                "only the value source should be reported");
    }

    @Nested
    @DisplayName("over a test tree")
    class OverATree {

        @TempDir
        Path root;

        private void write(String source) throws Exception {
            var directory = Files.createDirectories(root.resolve(PACKAGE));
            Files.writeString(directory.resolve(NAME + ".java"), source);
        }

        @Test
        @DisplayName("a reader fails the scan and a clean tree passes it")
        void readerAndCleanControl() throws Exception {
            write(READER);
            var failing = DocumentReads.scan(root, PACKAGE, Map.of());
            write(CLEAN);
            var clean = DocumentReads.scan(root, PACKAGE, Map.of());

            assertEquals(List.of(READER_LINE), failing.violations(), "the reader should fail the scan");
            assertEquals(List.of(), clean.violations(), "the clean tree should pass the scan");
            assertEquals(1, clean.files(), "the one source should be counted as read");
            assertEquals("", DocumentReads.report(clean), "a clean scan should report nothing");
        }

        @Test
        @DisplayName("the report says what to do instead and names ADR 016")
        void reportNamesTheWayOut() throws Exception {
            write(READER);

            var report = DocumentReads.report(DocumentReads.scan(root, PACKAGE, Map.of()));

            assertTrue(report.contains("Hold the list or the value as a literal in the test"),
                    "the report should say what to do instead");
            assertTrue(report.contains("doc/adr/016-schemas-are-files-of-the-implementing-module.adoc"),
                    "the report should name ADR 016");
            assertTrue(report.endsWith("\n    " + READER_LINE), "the report should end with the finding");
        }

        @Test
        @DisplayName("a class is excepted by its name with a reason, and only while it has a hit")
        void exceptionByClassName() throws Exception {
            write(READER);
            var reason = Map.of(NAME, "names the source of its golden copy");
            var excepted = DocumentReads.scan(root, PACKAGE, reason);
            var blank = DocumentReads.scan(root, PACKAGE, Map.of(NAME, " "));
            var absent = new HashMap<String, String>();
            absent.put(NAME, null);
            var withoutReason = DocumentReads.scan(root, PACKAGE, absent);
            write(CLEAN);
            var stale = DocumentReads.scan(root, PACKAGE, reason);

            assertEquals(List.of(), excepted.violations(), "an excepted class should pass the scan");
            assertEquals(List.of(NO_REASON), blank.violations(),
                    "a blank reason should fail the scan");
            assertEquals(List.of(NO_REASON), withoutReason.violations(),
                    "an absent reason should fail the scan");
            assertEquals(List.of(NAME + ": the exception covers no hit and is removed"), stale.violations(),
                    "an exception without a hit should fail");
        }

        @Test
        @DisplayName("a package without a test source fails the scan instead of passing as empty")
        void emptyPackage() throws Exception {
            var missing = DocumentReads.scan(root, PACKAGE, Map.of());
            Files.createDirectories(root.resolve(PACKAGE));
            Files.writeString(root.resolve(PACKAGE).resolve("notes.txt"), READER);
            var withoutSource = DocumentReads.scan(root, PACKAGE, Map.of());

            assertEquals(List.of(PACKAGE + ": no test source was scanned"), missing.violations(),
                    "a missing package should fail the scan");
            assertEquals(List.of(PACKAGE + ": no test source was scanned"), withoutSource.violations(),
                    "a package without a source should fail");
        }
    }
}
