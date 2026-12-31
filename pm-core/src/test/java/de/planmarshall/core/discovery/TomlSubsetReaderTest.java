/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.discovery.TomlValue.TomlArray;
import de.planmarshall.core.discovery.TomlValue.TomlBoolean;
import de.planmarshall.core.discovery.TomlValue.TomlInteger;
import de.planmarshall.core.discovery.TomlValue.TomlString;
import de.planmarshall.core.discovery.TomlValue.TomlTable;

/**
 * The strict TOML subset reader reads the supported constructs and refuses every unsupported one (Domain Extensions §
 * Server-Owned Module Discovery, Python row; operator decision 2026-10-29, decision 11B). The document texts are the
 * fixture content, the contract of the reader.
 */
@DisplayName("TOML subset reader")
class TomlSubsetReaderTest {

    private static final String FILE = "pyproject.toml";

    private static TomlTable parse(String document) {
        return TomlSubsetReader.parse(document.getBytes(StandardCharsets.UTF_8), FILE);
    }

    @Nested
    @DisplayName("reads the supported constructs")
    class Supported {

        @Test
        @DisplayName("reads a table, its scalar values and a comment")
        void readsTableAndScalars() {
            var table = parse("""
                    # the project table
                    [project]
                    name = "fixture"
                    version = '1.0'
                    enabled = true
                    count = 3
                    ratio = 1.5
                    """);

            var project = table.table("project").orElseThrow();
            assertAll(
                    () -> assertEquals(new TomlString("fixture"), project.member("name").orElseThrow(),
                            "The basic string is read by the reader"),
                    () -> assertEquals(new TomlString("1.0"), project.member("version").orElseThrow(),
                            "The literal string is read by the reader"),
                    () -> assertEquals(new TomlBoolean(true), project.member("enabled").orElseThrow(),
                            "The boolean is read by the reader"),
                    () -> assertEquals(new TomlInteger(3), project.member("count").orElseThrow(),
                            "The integer is read by the reader"));
        }

        @Test
        @DisplayName("reads dotted keys and nested tables")
        void readsDottedKeys() {
            var table = parse("""
                    [tool.pytest.ini_options]
                    testpaths = ["tests", "unit"]
                    """);

            var paths = table.table("tool").orElseThrow().table("pytest").orElseThrow()
                    .table("ini_options").orElseThrow().member("testpaths").orElseThrow();

            assertEquals(new TomlArray(List.of(new TomlString("tests"), new TomlString("unit"))), paths,
                    "The dotted table header yields the nested array");
        }

        @Test
        @DisplayName("reads escaped strings and quoted keys")
        void readsEscapesAndQuotedKeys() {
            var table = parse("""
                    "a.b" = "line\\n\\t\\"quoted\\" \\u0041"
                    """);

            assertEquals(new TomlString("line\n\t\"quoted\" A"), table.member("a.b").orElseThrow(),
                    "The escapes are resolved in the quoted key");
        }

        @Test
        @DisplayName("reads an array declared across lines")
        void readsMultiLineArray() {
            var table = parse("""
                    dependencies = [
                      "one",
                      "two",
                    ]
                    """);

            assertEquals(new TomlArray(List.of(new TomlString("one"), new TomlString("two"))),
                    table.member("dependencies").orElseThrow(), "The multi-line array is read");
        }

        @Test
        @DisplayName("keeps a quoted key distinct from a dotted table")
        void keepsQuotedKeyDistinct() {
            var table = parse("[\"a.b\"]\nx = 1\n[a.b]\ny = 2\n");

            assertAll(
                    () -> assertTrue(table.table("a.b").orElseThrow().member("x").isPresent(),
                            "The quoted table is read"),
                    () -> assertTrue(table.table("a").orElseThrow().table("b").orElseThrow().member("y").isPresent(),
                            "The dotted table is read"));
        }

        @Test
        @DisplayName("reads an integer with digit separators")
        void readsUnderscoredInteger() {
            var table = parse("count = 1_000\n");

            assertEquals(new TomlInteger(1000), table.member("count").orElseThrow(),
                    "The digit separator is removed");
        }

        @Test
        @DisplayName("reads an array of tables in document order")
        void readsArrayOfTables() {
            var table = parse("""
                    [[tool.mypy.overrides]]
                    module = ["handler"]
                    disallow_untyped_defs = true
                    [[tool.mypy.overrides]]
                    module = ["legacy"]
                    ignore_errors = true
                    """);

            var overrides = table.table("tool").orElseThrow().table("mypy").orElseThrow()
                    .member("overrides").orElseThrow().asArray().orElseThrow();
            assertAll(
                    () -> assertEquals(2, overrides.elements().size(), "Both tables of the array are read"),
                    () -> assertEquals(new TomlString("handler"),
                            overrides.elements().getFirst().asTable().orElseThrow().member("module").orElseThrow()
                                    .asArray().orElseThrow().elements().getFirst(),
                            "The first table carries its module"),
                    () -> assertEquals(new TomlString("legacy"),
                            overrides.elements().getLast().asTable().orElseThrow().member("module").orElseThrow()
                                    .asArray().orElseThrow().elements().getFirst(),
                            "The second table carries its module"));
        }

        @Test
        @DisplayName("reads basic and literal multi-line strings")
        void readsMultiLineStrings() {
            var table = parse("""
                    description = \"\"\"
                    first line
                    second line\"\"\"
                    literal = '''
                    literal # not a comment
                    '''
                    """);

            assertAll(
                    () -> assertEquals(new TomlString("first line\nsecond line"),
                            table.member("description").orElseThrow(),
                            "The basic multi-line string keeps its lines"),
                    () -> assertEquals(new TomlString("literal # not a comment\n"),
                            table.member("literal").orElseThrow(),
                            "The literal multi-line string keeps its text and hash"));
        }

        @Test
        @DisplayName("joins a line continued by a trailing backslash in a multi-line string")
        void readsMultiLineStringLineContinuation() {
            var table = parse("long = \"\"\"one \\\n  two\"\"\"\n");

            assertEquals(new TomlString("one two"), table.member("long").orElseThrow(),
                    "The continuation trims the newline and indentation");
        }

        @Test
        @DisplayName("reads a multi-line string that ends with a quote character")
        void readsMultiLineStringEndingInAQuote() {
            var table = parse("quoted = \"\"\"a\"\"\"\"\n");

            assertEquals(new TomlString("a\""), table.member("quoted").orElseThrow(),
                    "The quote before the closing delimiter is content");
        }

        @Test
        @DisplayName("reads a multi-line string that ends with two quote characters")
        void readsMultiLineStringEndingInTwoQuotes() {
            var table = parse("quoted = \"\"\"a\"\"\"\"\"\n");

            assertEquals(new TomlString("a\"\""), table.member("quoted").orElseThrow(),
                    "Two quotes before the closing delimiter are content");
        }

        @Test
        @DisplayName("reads multi-line strings inside arrays and inline tables")
        void readsMultiLineStringsInsideArraysAndInlineTables() {
            var table = parse("""
                    values = [\"\"\"a "b, c" d\"\"\"]
                    quoted = [\"\"\"a\"\"\"\"]
                    owner = { text = \"\"\"one, two\"\"\", active = true }
                    """);

            var owner = table.member("owner").orElseThrow().asTable().orElseThrow();
            assertAll(
                    () -> assertEquals(new TomlArray(List.of(new TomlString("a \"b, c\" d"))),
                            table.member("values").orElseThrow(),
                            "The array holds the multi-line basic string"),
                    () -> assertEquals(new TomlArray(List.of(new TomlString("a\""))),
                            table.member("quoted").orElseThrow(),
                            "The array keeps the quote before the closing run"),
                    () -> assertEquals(new TomlString("one, two"), owner.member("text").orElseThrow(),
                            "The inline table keeps the comma inside the string"));
        }

        @Test
        @DisplayName("keeps Unicode characters in a multi-line string and after a continuation")
        void keepsUnicodeContentInMultiLineStrings() {
            var table = parse("long = \"\"\"a\u2028b\"\"\"\ncontinued = \"\"\"a\\\n\u2003b\"\"\"\n");

            assertAll(
                    () -> assertEquals(new TomlString("a\u2028b"), table.member("long").orElseThrow(),
                            "The line separator stays a content character"),
                    () -> assertEquals(new TomlString("a\u2003b"), table.member("continued").orElseThrow(),
                            "The continuation keeps the em space as content"));
        }

        @Test
        @DisplayName("scopes table declarations to each array-of-tables element")
        void scopesDeclarationsToArrayElements() {
            var table = parse("""
                    [[a]]
                    [a.b]
                    x = 1
                    [[a]]
                    [a.b]
                    x = 2
                    """);

            var elements = table.member("a").orElseThrow().asArray().orElseThrow().elements();
            assertAll(
                    () -> assertEquals(2, elements.size(), "Both array-of-tables elements are read"),
                    () -> assertEquals(new TomlInteger(1),
                            elements.getFirst().asTable().orElseThrow().table("b").orElseThrow()
                                    .member("x").orElseThrow(), "The first element keeps its child table"),
                    () -> assertEquals(new TomlInteger(2),
                            elements.getLast().asTable().orElseThrow().table("b").orElseThrow()
                                    .member("x").orElseThrow(), "The second element keeps its child table"));
        }

        @Test
        @DisplayName("reads a Unicode escape in a multi-line basic string")
        void readsUnicodeEscapeInMultiLineString() {
            var table = parse("quoted = \"\"\"\\u0041\"\"\"\n");

            assertEquals(new TomlString("A"), table.member("quoted").orElseThrow(),
                    "The multi-line Unicode escape is decoded");
        }

        @Test
        @DisplayName("reads arrays and inline tables")
        void readsArraysAndInlineTables() {
            var table = parse("""
                    dependencies = ["one", "two"]
                    owner = { name = "fixture", active = false }
                    """);

            var owner = table.member("owner").orElseThrow().asTable().orElseThrow();
            assertAll(
                    () -> assertEquals(2, table.member("dependencies").orElseThrow().asArray().orElseThrow()
                            .elements().size(), "The array carries both of its elements"),
                    () -> assertEquals(new TomlString("fixture"), owner.member("name").orElseThrow(),
                            "The inline table carries its string member"));
        }
    }

    @Nested
    @DisplayName("refuses every unsupported construct")
    class Unsupported {

        static Stream<Arguments> refusals() {
            return Stream.of(
                    Arguments.of("released = 2026-12-10\n", "2026-12-10"),
                    Arguments.of("mask = 0xff\n", "0xff"),
                    Arguments.of("big = 9223372036854775808\n", "outside the range of a long"),
                    Arguments.of("huge = 1e999\n", "outside the range of a double"),
                    Arguments.of("d = [\"a\",,\"b\"]\n", "an empty array element"),
                    Arguments.of("invalid key = 1\n", "the bare key"),
                    Arguments.of("count = 1__2\n", "1__2"),
                    Arguments.of("project.name = \"x\"\n[project]\nversion = \"1\"\n", "declared twice"),
                    Arguments.of("owner = {a = 1,, b = 2}\n", "an empty inline table member"),
                    Arguments.of("name = \"a\nb\"\n", "a physical newline in a string"),
                    Arguments.of("name = \"a\"\nname = \"b\"\n", "declared twice"),
                    Arguments.of("[[a]]\n[a]\nx = 1\n", "array of tables"),
                    Arguments.of("quoted = \"\"\"a\"\"\"\"\"\"\n", "longer than five quotes"),
                    Arguments.of("long = \"\"\"a\rb\"\"\"\n", "bare carriage return"),
                    Arguments.of("quoted = \"\"\"a\\\rb\"\"\"\n", "bare carriage return"),
                    Arguments.of("[[a.b]]\n[a]\nb.x = 1\n", "array of tables"),
                    Arguments.of("[[a]]\n[a.b.c]\nx = 1\n[a.b]\nc.y = 2\n", "declared by a header"),
                    Arguments.of("quoted = \"\"\"\\uD800\"\"\"\n", "surrogate"),
                    Arguments.of("quoted = \"\"\"\\U0000D800\"\"\"\n", "surrogate"),
                    Arguments.of("quoted = \"\\uD800\"\n", "surrogate"),
                    Arguments.of("quoted = \"\\U0000D800\"\n", "surrogate"),
                    Arguments.of("quoted = \"\"\"a\0b\"\"\"\n", "control character"),
                    Arguments.of("quoted = '''a\u007fb'''\n", "control character"));
        }

        @ParameterizedTest(name = "{1}")
        @MethodSource("refusals")
        @DisplayName("reports the unsupported construct")
        void refuses(String document, String fragment) {
            var refusal = assertThrows(DescriptorParseException.class, () -> parse(document),
                    "The reader must refuse the unsupported construct");

            assertTrue(refusal.getMessage().contains("unsupported TOML construct"),
                    "The refusal names the unsupported construct");
            assertTrue(refusal.getMessage().contains(fragment), "The refusal names the offending text");
        }

        @Test
        @DisplayName("refuses a table over a scalar key")
        void refusesTableOverScalar() {
            var document = "tool = 1\n[tool.pytest]\nx = 1\n";

            assertThrows(DescriptorParseException.class, () -> parse(document),
                    "A table over a scalar key must be refused");
        }
    }
}
