/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain.documentation;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.domain.documentation.DocumentFinding.Severity;
import de.planmarshall.core.domain.documentation.DocumentVerbOutcome.Findings;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * {@link AsciidocFormatter} applies the closed list of house rules of {@code asciidoc.format} (Domain Extensions §
 * Documentation Domain Verbs): no trailing whitespace outside literal, listing and passthrough blocks, exactly one
 * newline at the end of a file, a blank line between a paragraph and a following list, table or delimited block, no tab
 * indentation outside literal blocks, and no CRLF or lone CR line ending. Every changed content line is a finding with
 * rule {@code format.<rule>} while a CRLF or lone CR file carries one {@code format.line-ending} finding naming the
 * first line; the clean file is unchanged and the {@code check} form writes nothing and returns the findings.
 * <p>
 * The fixture documents below {@code src/test/resources/asciidoc/format} are written for the test: their names and the
 * lines they place each defect on are the fixture contract, and the test says so where it uses one literally.
 * <p>
 * Every literal of this class is the contract: the document bodies handed to the formatter, the texts and line numbers
 * expected of them, the rule ids and the recorded cases of {@code asciidoctor-block-cases.tsv}. The one arbitrary value
 * is the name a document is formatted under, which the formatter only echoes into its findings; it is generated.
 */
@EnableGeneratorController
@DisplayName("AsciiDoc house-rule formatter")
class AsciidocFormatterTest {

    private static final String FIXTURES = "/asciidoc/format/";

    private static String fixture(String name) {
        try (var stream = AsciidocFormatterTest.class.getResourceAsStream(FIXTURES + name)) {
            if (stream == null) {
                throw new IllegalArgumentException("fixture not on the test classpath: " + name);
            }
            return new String(stream.readAllBytes(), UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String documentName() {
        return CoreGenerators.lowerCaseWords(3, 12).next() + ".adoc";
    }

    private static List<DocumentFinding> findingsWithRule(List<DocumentFinding> findings, String rule) {
        return findings.stream().filter(finding -> finding.rule().equals(rule)).toList();
    }

    static Stream<String> formatFixtures() throws Exception {
        var url = Objects.requireNonNull(AsciidocFormatterTest.class.getResource("/asciidoc/format/"),
                "the format fixtures must be on the test classpath");
        try (var files = Files.list(Path.of(url.toURI()))) {
            return files.map(path -> path.getFileName().toString()).sorted().toList().stream();
        }
    }

    static Stream<Arguments> asciidoctorBlockCases() throws Exception {
        var url = Objects.requireNonNull(
                AsciidocFormatterTest.class.getResource("/asciidoc/asciidoctor-block-cases.tsv"),
                "the recorded Asciidoctor block cases must be on the test classpath");
        return Files.readAllLines(Path.of(url.toURI()), UTF_8).stream()
                .filter(line -> !line.startsWith("#"))
                .filter(line -> !line.isBlank())
                .map(line -> line.split("\t", -1))
                .map(parts -> Arguments.of(parts[0], parts[1], parts[2]));
    }

    @Test
    @DisplayName("loads at least one recorded Asciidoctor block case")
    void asciidoctorBlockCasesFileIsNotEmpty() throws Exception {
        var url = Objects.requireNonNull(
                AsciidocFormatterTest.class.getResource("/asciidoc/asciidoctor-block-cases.tsv"),
                "the recorded Asciidoctor block cases must be on the test classpath");
        var rows = Files.readAllLines(Path.of(url.toURI()), UTF_8).stream()
                .filter(line -> !line.startsWith("#"))
                .filter(line -> !line.isBlank())
                .toList();

        assertFalse(rows.isEmpty(), "The block-case fixture declares a case");
    }

    static Stream<String> blockFollowers() {
        return Stream.of("----\ncode\n----\n", "....\nliteral\n....\n", "====\nexample\n====\n",
                "|===\n|Cell\n|===\n");
    }

    static Stream<String> attachedParagraphForms() {
        return Stream.of(
                "* item\n+\nattached paragraph\n* next\n",
                ". item\n+\nattached paragraph\n. next\n",
                "1. item\n+\nattached paragraph\n1. next\n",
                "* item\n+\nattached paragraph\nline two\n* next\n");
    }

    static Stream<Arguments> kmpSeparatorCases() {
        return Stream.of(
                Arguments.of("single-backoff",
                        "[cols=\"a,d\"]\n[separator=\"aab\"]\n|===\naaabfirst\nparagraph\n* item\n|===\n", 1),
                Arguments.of("backoff-then-second", """
                        [cols="d,a"]
                        [separator="aab"]
                        |===
                        aaabfirst aabsecond
                        paragraph
                        * item
                        |===
                        """, 1),
                Arguments.of("three-matches",
                        "[cols=\"d,d,a\"]\n[separator=\"aab\"]\n|===\naaaabaabaab\nparagraph\n* item\n|===\n", 1),
                Arguments.of("two-matches-control", """
                        [cols="d,d,a"]
                        [separator="aab"]
                        |===
                        aaaabaab
                        paragraph
                        * item
                        |===
                        """, 0));
    }

    static Stream<Arguments> nonParagraphLines() {
        var lines = new ArrayList<Arguments>();
        lines.add(Arguments.of("|===\n2+|A |B", "|===\n"));
        lines.add(Arguments.of("Term::", "* item\n"));
        lines.add(Arguments.of("Term ::", "* item\n"));
        lines.add(Arguments.of("std::string::", "* item\n"));
        lines.add(Arguments.of("Term;;", "* item\n"));
        lines.add(Arguments.of("ifeval::[1 == 1]", "* item\n"));
        for (var macro : List.of("image::x.png[]", "include::p.adoc[]", "ifdef::x[]")) {
            for (var follower : List.of("* item\n", "----\ncode\n----\n")) {
                lines.add(Arguments.of(macro, follower));
            }
        }
        return lines.stream();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("formatFixtures")
    @DisplayName("leaves the output of format unchanged when applied again")
    void formatIsIdempotent(String name) {
        var once = AsciidocFormatter.format(fixture(name), name);
        var twice = AsciidocFormatter.format(once.text(), name);

        assertAll("The formatter idempotence",
                () -> assertEquals(once.text(), twice.text(), "Formatting the formatted text changes nothing"),
                () -> assertTrue(twice.findings().isEmpty(), "Formatting the formatted text reports no finding"));
    }

    @Nested
    @DisplayName("the closed house rules")
    class Rules {

        @Test
        @DisplayName("removes trailing whitespace and reports each changed line")
        void noTrailingWhitespace() {
            var name = documentName();
            var result = AsciidocFormatter.format(fixture("trailing.adoc"), name);
            var findings = findingsWithRule(result.findings(), "format.trailing-whitespace");

            assertAll("The trailing whitespace rule",
                    () -> assertEquals(2, findings.size(), "Each changed line is reported"),
                    () -> assertEquals(3, findings.get(0).line(), "The first changed line is line 3"),
                    () -> assertEquals(4, findings.get(1).line(), "The second changed line is line 4"),
                    () -> assertEquals(Severity.WARNING, findings.get(0).severity(), "A format finding is a warning"),
                    () -> assertEquals(name, findings.get(0).file(), "The finding names the file"),
                    () -> assertTrue(result.text().lines()
                                    .noneMatch(line -> line.endsWith(" ") || line.endsWith("\t")),
                            "No line keeps trailing whitespace"));
        }

        @Test
        @DisplayName("ensures exactly one newline at the end of the file")
        void singleFinalNewline() {
            var name = documentName();
            var result = AsciidocFormatter.format(fixture("final-newline.adoc"), name);
            var findings = findingsWithRule(result.findings(), "format.final-newline");

            assertAll("The final newline rule",
                    () -> assertEquals(1, findings.size(), "The missing final newline is reported"),
                    () -> assertEquals(3, findings.getFirst().line(), "The finding names the last line"),
                    () -> assertEquals(name, findings.getFirst().file(), "The finding names the file"),
                    () -> assertTrue(result.text().endsWith("\n"), "The formatted text ends with a newline"),
                    () -> assertFalse(result.text().endsWith("\n\n"), "It ends with exactly one newline"));
        }

        @Test
        @DisplayName("normalizes CRLF line endings and newline-only files")
        void crlfAndNewlineOnlyInputs() {
            var crlf = AsciidocFormatter.format("a  \r\n", documentName());
            var newlineOnly = AsciidocFormatter.format("\n\n", documentName());
            var whitespaceOnly = AsciidocFormatter.format(" \n", documentName());

            assertAll("The line-ending cases",
                    () -> assertEquals("a\n", crlf.text(), "The CRLF input yields an LF file"),
                    () -> assertEquals(1, findingsWithRule(crlf.findings(), "format.trailing-whitespace").size(),
                            "The trailing whitespace before CRLF is reported"),
                    () -> assertTrue(findingsWithRule(crlf.findings(), "format.final-newline").isEmpty(),
                            "A single CRLF final newline needs no finding"),
                    () -> assertEquals(1, findingsWithRule(crlf.findings(), "format.line-ending").size(),
                            "The CRLF input reports the line-ending rule"),
                    () -> assertEquals(1, findingsWithRule(newlineOnly.findings(), "format.final-newline").size(),
                            "A newline-only file reports the final newline rule"),
                    () -> assertEquals("\n", newlineOnly.text(), "A newline-only file ends with one newline"),
                    () -> assertEquals("\n", whitespaceOnly.text(),
                            "A whitespace-only file ends with one newline"));
        }

        @Test
        @DisplayName("reports CRLF and lone CR line endings and agrees with the check form")
        void crlfAndLoneCrAreReported() {
            var crlfName = documentName();
            var crlf = AsciidocFormatter.format("a\r\nb\r\n", crlfName);
            var loneCr = AsciidocFormatter.format("a\nb\rc\n", documentName());
            var crlfCheck = assertInstanceOf(Findings.class,
                    AsciidocFormatter.check("a\r\nb\r\n", crlfName), "The check form returns findings");
            var crlfFindings = findingsWithRule(crlf.findings(), "format.line-ending");
            var loneCrFindings = findingsWithRule(loneCr.findings(), "format.line-ending");

            assertAll("The line-ending findings",
                    () -> assertEquals(1, crlfFindings.size(), "One CRLF finding per changed file"),
                    () -> assertEquals(1, crlfFindings.getFirst().line(), "The CRLF first line is named"),
                    () -> assertEquals(1, loneCrFindings.size(), "One lone CR finding per changed file"),
                    () -> assertEquals(2, loneCrFindings.getFirst().line(), "The lone CR first line is named"),
                    () -> assertEquals(crlf.findings(), crlfCheck.findings(),
                            "The format and check forms report the same findings"));
        }

        @Test
        @DisplayName("strips trailing whitespace inside comment blocks and keeps passthrough content verbatim")
        void trailingWhitespaceInCommentBlocksIsStrippedAndPassthroughIsVerbatim() {
            var source = "////\ncomment  \n////\n++++\npass  \n++++\n";
            var result = AsciidocFormatter.format(source, documentName());
            var trailing = findingsWithRule(result.findings(), "format.trailing-whitespace");

            assertAll("The comment and passthrough content",
                    () -> assertEquals("////\ncomment\n////\n++++\npass  \n++++\n", result.text(),
                            "Comment is stripped and passthrough stays verbatim"),
                    () -> assertEquals(1, trailing.size(), "Only the comment line is reported"),
                    () -> assertEquals(List.of(2), trailing.stream().map(DocumentFinding::line).toList(),
                            "The finding names the comment line"));
        }

        @ParameterizedTest(name = "indented {0} run")
        @ValueSource(strings = {"-", ".", "+", "/"})
        @DisplayName("does not insert a blank before an indented literal-paragraph delimiter")
        void indentedLiteralParagraphDelimiterNeedsNoBlankLine(String marker) {
            var source = "A paragraph line.\n    " + marker.repeat(4) + "\ncontinuation\n";
            var result = AsciidocFormatter.format(source, documentName());

            assertAll("The indented delimiter",
                    () -> assertEquals(source, result.text(), "The indented delimiter gets no blank line"),
                    () -> assertTrue(findingsWithRule(result.findings(), "format.blank-line").isEmpty(),
                            "No blank-line finding is reported for the indented delimiter"));
        }

        @ParameterizedTest(name = "continuation before {0}")
        @MethodSource("de.planmarshall.core.domain.documentation.AsciidocFormatterTest#blockFollowers")
        @DisplayName("keeps a list continuation attached before a delimited block")
        void listContinuationBeforeDelimitedBlockNeedsNoBlankLine(String block) {
            var source = "* item\n+\n" + block;
            var result = AsciidocFormatter.format(source, documentName());

            assertAll("The list continuation",
                    () -> assertEquals(source, result.text(), "The continuation stays attached to its block"),
                    () -> assertTrue(findingsWithRule(result.findings(), "format.blank-line").isEmpty(),
                            "No blank-line finding is reported after the continuation"));
        }

        @ParameterizedTest(name = "paragraph before {0}")
        @MethodSource("de.planmarshall.core.domain.documentation.AsciidocFormatterTest#blockFollowers")
        @DisplayName("still inserts a blank line after a paragraph before the same block")
        void paragraphBeforeDelimitedBlockStillGainsBlankLine(String block) {
            var source = "A real paragraph.\n" + block;
            var result = AsciidocFormatter.format(source, documentName());

            assertAll("The matched paragraph control",
                    () -> assertEquals(1, findingsWithRule(result.findings(), "format.blank-line").size(),
                            "The paragraph-to-block boundary is reported"),
                    () -> assertTrue(result.text().startsWith("A real paragraph.\n\n"),
                            "The blank line is inserted before the block"));
        }

        @Test
        @DisplayName("keeps a multi-line table cell before the closing table delimiter")
        void multiLineTableCellBeforeClosingTableNeedsNoBlankLine() {
            var source = "|===\n|foo\ncontinued text\n|===\n";
            var result = AsciidocFormatter.format(source, documentName());

            assertAll("The multi-line table cell",
                    () -> assertEquals(source, result.text(), "The closing table delimiter stays attached"),
                    () -> assertTrue(findingsWithRule(result.findings(), "format.blank-line").isEmpty(),
                            "No blank-line finding is reported before the table closer"));
        }

        @Test
        @DisplayName("still inserts a blank line before an opening table outside a table")
        void paragraphBeforeOpeningTableGainsBlankLine() {
            var source = "A paragraph before a table.\n|===\n|Cell\n|===\n";
            var result = AsciidocFormatter.format(source, documentName());

            assertAll("The opening table control",
                    () -> assertEquals(1, findingsWithRule(result.findings(), "format.blank-line").size(),
                            "The paragraph-to-table boundary is reported"),
                    () -> assertTrue(result.text().contains("A paragraph before a table.\n\n|===\n"),
                            "The blank line is inserted before the opening table"));
        }

        @Test
        @DisplayName("keeps a nested table unchanged: a paragraph line stands before its closing delimiter and"
                + " before the outer one, and only the protection of the closer leaves each without a blank line")
        void nestedTableClosingDelimiterControl() {
            // the document bodies are the contract: an AsciiDoc cell holds the paragraph line, and a closer follows
            var beforeTheNestedCloser = "|===\na|\n!===\na!foo\ncontinued text\n!===\n|===\n";
            var beforeTheOuterCloser = "|===\na|\n!===\n!foo\n!===\ntext after the nested table\n|===\n";
            var nested = AsciidocFormatter.format(beforeTheNestedCloser, documentName());
            var outer = AsciidocFormatter.format(beforeTheOuterCloser, documentName());

            assertAll("The nested table control",
                    () -> assertEquals(beforeTheNestedCloser, nested.text(), "The nested closer stays attached"),
                    () -> assertTrue(findingsWithRule(nested.findings(), "format.blank-line").isEmpty(),
                            "No blank-line finding is reported for the nested table"),
                    () -> assertEquals(beforeTheOuterCloser, outer.text(), "The outer closer stays attached"),
                    () -> assertTrue(findingsWithRule(outer.findings(), "format.blank-line").isEmpty(),
                            "No blank-line finding before the outer closer"));
        }

        @ParameterizedTest(name = "quoted separator {0}")
        @ValueSource(strings = {"¦", "##"})
        @DisplayName("reads a quoted multi-character or non-ASCII table separator")
        void quotedTableSeparatorIsReadCorrectly(String separator) {
            var source = "[separator=\"" + separator + "\"]\n|===\n" + separator + "Cell\n* item\n|===\n";
            var result = AsciidocFormatter.format(source, documentName());

            assertAll("The quoted table separator",
                    () -> assertEquals(source, result.text(), "The table with the quoted separator is unchanged"),
                    () -> assertTrue(findingsWithRule(result.findings(), "format.blank-line").isEmpty(),
                            "No blank-line finding for the quoted table"));
        }

        @Test
        @DisplayName("does not leak a table separator attribute to a later table")
        void separatorAttributeNotFollowedByTableDoesNotLeak() {
            var source = "A paragraph.\n\n[separator=;]\nNot a table.\n\n|===\na|b\n* item\n|===\n";
            var result = AsciidocFormatter.format(source, documentName());

            assertAll("The separator attribute scope",
                    () -> assertEquals(source, result.text(), "The later table keeps its default separator"),
                    () -> assertTrue(findingsWithRule(result.findings(), "format.blank-line").isEmpty(),
                            "No blank-line finding is reported for the later table"));
        }

        @Test
        @DisplayName("clears CSV handling when an explicit format overrides it")
        void explicitFormatOverridesCsv() {
            var source = "[format=csv]\n[format=psv]\n|===\na|Cell\nparagraph\n* item\n|===\n";
            var result = AsciidocFormatter.format(source, documentName());
            var blanks = findingsWithRule(result.findings(), "format.blank-line");

            assertAll("The overridden CSV format",
                    () -> assertEquals(1, blanks.size(), "The AsciiDoc cell regains its list blank line"),
                    () -> assertTrue(result.text().contains("paragraph\n\n* item"),
                            "The override leaves the cell in AsciiDoc style"));
        }

        @ParameterizedTest(name = "case {index}")
        @MethodSource("de.planmarshall.core.domain.documentation.AsciidocFormatterTest#attachedParagraphForms")
        @DisplayName("keeps the list context across a continuation line for an attached paragraph")
        void attachedParagraphAfterContinuationNeedsNoBlankLine(String source) {
            var result = AsciidocFormatter.format(source, documentName());

            assertAll("The attached paragraph form",
                    () -> assertEquals(source, result.text(), "The next item keeps its list context"),
                    () -> assertTrue(findingsWithRule(result.findings(), "format.blank-line").isEmpty(),
                            "No blank-line finding is reported before the next item"));
        }

        @Test
        @DisplayName("keeps the list context across a continuation before an attached block")
        void attachedBlockAfterContinuationKeepsListContext() {
            var source = "* item\n+\n----\ncode\n----\n* next\n";
            var result = AsciidocFormatter.format(source, documentName());

            assertAll("The attached block form",
                    () -> assertEquals(source, result.text(), "The block stays attached to the list"),
                    () -> assertTrue(findingsWithRule(result.findings(), "format.blank-line").isEmpty(),
                            "No blank-line finding is reported before the block"));
        }

        @Test
        @DisplayName("still inserts a blank line after an unattached paragraph before a list")
        void unattachedParagraphBeforeListStillGainsBlankLine() {
            var source = "attached paragraph\n* next\n";
            var result = AsciidocFormatter.format(source, documentName());
            var blanks = findingsWithRule(result.findings(), "format.blank-line");

            assertAll("The matched unattached control",
                    () -> assertEquals(1, blanks.size(), "The unattached paragraph reports a blank line"),
                    () -> assertEquals(2, blanks.getFirst().line(), "The finding names the list item"),
                    () -> assertTrue(result.text().contains("attached paragraph\n\n* next"),
                            "The blank line is inserted before the list"));
        }

        @Test
        @DisplayName("keeps the pending separator across a blank line without a blank before * item")
        void pendingSeparatorSurvivesBlankLine() {
            var source = "[separator=;]\n\n|===\na;b\n* item\n|===\n";
            var result = AsciidocFormatter.format(source, documentName());

            assertAll("The separator across a blank line",
                    () -> assertEquals(source, result.text(), "The table keeps its declared separator"),
                    () -> assertTrue(findingsWithRule(result.findings(), "format.blank-line").isEmpty(),
                            "No false blank line is inserted before * item"));
        }

        @Test
        @DisplayName("keeps the pending separator across an attribute entry without a blank before * item")
        void pendingSeparatorSurvivesAttributeEntry() {
            var source = "[separator=;]\n:foo: bar\n|===\na;b\n* item\n|===\n";
            var result = AsciidocFormatter.format(source, documentName());

            assertAll("The separator across an attribute entry",
                    () -> assertEquals(source, result.text(), "The table keeps its declared separator"),
                    () -> assertTrue(findingsWithRule(result.findings(), "format.blank-line").isEmpty(),
                            "No false blank line is inserted before * item"));
        }

        @Test
        @DisplayName("clears the pending separator when a real paragraph consumes it")
        void pendingSeparatorClearedByParagraph() {
            var source = "[separator=;]\nA real paragraph.\n\n|===\na|Cell\ncell paragraph\n* item\n|===\n";
            var result = AsciidocFormatter.format(source, documentName());
            var blanks = findingsWithRule(result.findings(), "format.blank-line");

            assertAll("The consumed separator",
                    () -> assertEquals(1, blanks.size(), "The AsciiDoc cell reports its list blank line"),
                    () -> assertTrue(result.text().contains("cell paragraph\n\n* item"),
                            "The paragraph consumes the pending separator"));
        }

        @Test
        @DisplayName("takes the last value of a repeated format attribute key")
        void repeatedFormatAttributeKeyTakesLastValue() {
            var source = "[format=csv,format=psv]\n|===\na|Cell\nparagraph\n* item\n|===\n";
            var result = AsciidocFormatter.format(source, documentName());
            var blanks = findingsWithRule(result.findings(), "format.blank-line");

            assertAll("The repeated format attribute",
                    () -> assertEquals(1, blanks.size(), "The last format value governs the table"),
                    () -> assertTrue(result.text().contains("paragraph\n\n* item"),
                            "The AsciiDoc cell keeps its list blank line"));
        }

        @ParameterizedTest(name = "delimiter {0}")
        @ValueSource(strings = {",===\na,b\nx,y\n* item\n,===\n", ":===\na:b\nx:y\n* item\n:===\n"})
        @DisplayName("does not read a comma- or colon-delimited table's rows as paragraphs")
        void commaAndColonDelimitedTablesAreCsvOrDsv(String source) {
            var delimiter = source.startsWith(",") ? "," : ":";
            var result = AsciidocFormatter.format(source, documentName());

            assertAll("The " + delimiter + " table",
                    () -> assertEquals(source, result.text(), "The table rows stay unchanged"),
                    () -> assertTrue(findingsWithRule(result.findings(), "format.blank-line").isEmpty(),
                            "No blank-line finding is reported inside the table"));
        }

        @Test
        @DisplayName("does not insert a blank line inside a default table cell")
        void defaultTableCellGetsNoBlankLine() {
            var source = "|===\n|Cell start\ncell paragraph\n* item\n|===\n";
            var result = AsciidocFormatter.format(source, documentName());

            assertAll("The default table cell",
                    () -> assertEquals(source, result.text(), "The default cell stays one table paragraph"),
                    () -> assertTrue(findingsWithRule(result.findings(), "format.blank-line").isEmpty(),
                            "No blank line splits the default table cell"));
        }

        @Test
        @DisplayName("inserts a blank line in a column-styled AsciiDoc table cell")
        void columnStyledAsciiDocCellNeedsBlankLine() {
            var source = "[cols=\"a\"]\n|===\n|Cell\nparagraph\n* item\n|===\n";
            var result = AsciidocFormatter.format(source, documentName());
            var blanks = findingsWithRule(result.findings(), "format.blank-line");

            assertAll("The column-styled AsciiDoc cell",
                    () -> assertEquals(1, blanks.size(), "The AsciiDoc cell reports its list blank line"),
                    () -> assertTrue(result.text().contains("paragraph\n\n* item"),
                            "The blank line is inserted in the AsciiDoc cell"));
        }

        @Test
        @DisplayName("keeps the last active cell style on a multi-cell row")
        void lastActiveCellStyleGovernsContinuation() {
            var source = "[cols=\"1,1\"]\n|===\n|Default a|AsciiDoc\nparagraph\n* item\n|===\n";
            var result = AsciidocFormatter.format(source, documentName());
            var blanks = findingsWithRule(result.findings(), "format.blank-line");

            assertAll("The last active cell on the row",
                    () -> assertEquals(1, blanks.size(), "The second AsciiDoc cell reports its blank line"),
                    () -> assertTrue(result.text().contains("paragraph\n\n* item"),
                            "The blank line is inserted in the last active cell"));
        }

        @Test
        @DisplayName("expands a column style multiplier on a multi-cell row")
        void columnStyleMultiplierExpandsColumns() {
            var source = "[cols=\"2*a,1\"]\n|===\n|first |second\nparagraph\n* item\n|third\n|===\n";
            var result = AsciidocFormatter.format(source, documentName());
            var blanks = findingsWithRule(result.findings(), "format.blank-line");

            assertAll("The repeated column style",
                    () -> assertEquals(1, blanks.size(), "The second AsciiDoc column reports a blank line"),
                    () -> assertTrue(result.text().contains("paragraph\n\n* item"),
                            "The blank line is inserted in the AsciiDoc column"));
        }

        @Test
        @DisplayName("keeps the active cell style across an escaped separator")
        void escapedSeparatorDoesNotChangeCellStyle() {
            var source = "|===\na|Intro\nread \\| write\n* item\n|===\n";
            var result = AsciidocFormatter.format(source, documentName());
            var blanks = findingsWithRule(result.findings(), "format.blank-line");

            assertAll("The escaped separator",
                    () -> assertEquals(1, blanks.size(), "The AsciiDoc cell reports its list blank line"),
                    () -> assertTrue(result.text().contains("read \\| write\n\n* item"),
                            "The escaped separator leaves the active style unchanged"));
        }

        @ParameterizedTest(name = "span {0}")
        @ValueSource(strings = {"2+|wide |last", "2*|wide |last"})
        @DisplayName("advances the column position by the cell span")
        void cellSpanAdvancesColumnPosition(String firstRow) {
            var source = "[cols=\"a,a,1\"]\n|===\n" + firstRow + "\n|next\nparagraph\n* item\n|===\n";
            var result = AsciidocFormatter.format(source, documentName());
            var blanks = findingsWithRule(result.findings(), "format.blank-line");

            assertAll("The cell span",
                    () -> assertEquals(1, blanks.size(), "The next row's first column is AsciiDoc"),
                    () -> assertTrue(result.text().contains("paragraph\n\n* item"),
                            "The blank line is inserted in the AsciiDoc column"));
        }

        @Test
        @DisplayName("skips columns occupied by an earlier rowspan")
        void rowspanSkipsOccupiedColumn() {
            var source = "[cols=\"1,a\"]\n|===\n.2+|x |y\n|Cell\nparagraph\n* item\n|===\n";
            var result = AsciidocFormatter.format(source, documentName());
            var blanks = findingsWithRule(result.findings(), "format.blank-line");

            assertAll("The rowspan",
                    () -> assertEquals(1, blanks.size(), "The cell lands in the remaining AsciiDoc column"),
                    () -> assertTrue(result.text().contains("paragraph\n\n* item"),
                            "The blank line is inserted in the AsciiDoc column"));
        }

        @Test
        @DisplayName("scans many columns and cells in linear time")
        void manyColumnsAndCellsAreLinear() {
            var columns = "d,".repeat(50_000) + "d";
            var source = "[cols=\"" + columns + "\"]\n|===\n" + "|x\n".repeat(50_000) + "|===\n";

            var timedName = documentName();
            var result = assertTimeoutPreemptively(Duration.ofSeconds(2),
                    () -> AsciidocFormatter.format(source, timedName),
                    "The many-column table finishes within the bound");

            assertTrue(result.text().contains("|x\n"), "The table rows are kept in the formatted text");
        }

        @Test
        @DisplayName("models a repeated cell as one column per copy")
        void cellRepeatConsumesColumnsOnePerCopy() {
            var source = "[cols=\"d,a\"]\n|===\n|one 2*|two\n|next\nparagraph\n* item\n|===\n";
            var result = AsciidocFormatter.format(source, documentName());
            var blanks = findingsWithRule(result.findings(), "format.blank-line");

            assertAll("The repeated cell",
                    () -> assertEquals(2, blanks.size(), "The mixed repeat warns and the next row gets its blank"),
                    () -> assertEquals(3, blanks.getFirst().line(), "The warning names the mixed repeated cell line"),
                    () -> assertEquals(6, blanks.getLast().line(), "The inserted blank names the list item line"),
                    () -> assertTrue(result.text().contains("paragraph\n\n* item"),
                            "The blank line is inserted in the AsciiDoc column"));
        }

        @Test
        @DisplayName("skips a fully occupied rowspan row in bulk")
        void fullyOccupiedRowspanRowIsSkippedInBulk() {
            var source = "[cols=\"1*d\"]\n|===\n.1000000+|x\n|y\n|===\n";

            var timedName = documentName();
            var result = assertTimeoutPreemptively(Duration.ofSeconds(2),
                    () -> AsciidocFormatter.format(source, timedName),
                    "The fully occupied rowspan finishes within the bound");

            assertTrue(result.text().contains(".1000000+|x\n"), "The first spanned cell is kept");
        }

        @Test
        @DisplayName("scans many active rowspans in linear time")
        void manyActiveRowspansAreLinear() {
            var source = "[cols=\"50001*d\"]\n|===\n" + ".50000+|x\n".repeat(50_000)
                    + "|y\n".repeat(49_999) + "|===\n";

            var timedName = documentName();
            var result = assertTimeoutPreemptively(Duration.ofSeconds(2),
                    () -> AsciidocFormatter.format(source, timedName),
                    "The many active rowspans finish within the bound");

            assertTrue(result.text().contains("|y\n"), "The free-column rows are kept");
        }

        @Test
        @DisplayName("reports mixed-style repeated cells for manual correction")
        void mixedStyleRepeatedCellIsReported() {
            var defaultFirst = "[cols=\"d,a\"]\n|===\n2*|start\nparagraph\n* item\n|===\n";
            var asciiDocFirst = "[cols=\"a,d\"]\n|===\n2*|start\nparagraph\n* item\n|===\n";
            var defaultFirstResult = AsciidocFormatter.format(defaultFirst, documentName());
            var asciiDocFirstResult = AsciidocFormatter.format(asciiDocFirst, documentName());
            var defaultFirstFindings = findingsWithRule(defaultFirstResult.findings(), "format.blank-line");
            var asciiDocFirstFindings = findingsWithRule(asciiDocFirstResult.findings(), "format.blank-line");

            assertAll("The mixed-style repeated cells",
                    () -> assertEquals(2, defaultFirstFindings.size(), "The d,a cell warns and inserts the blank line"),
                    () -> assertEquals(3, defaultFirstFindings.getFirst().line(), "The warning names the repeated cell"),
                    () -> assertTrue(defaultFirstResult.text().contains("paragraph\n\n* item"),
                            "The d,a last copy governs the blank line"),
                    () -> assertEquals(1, asciiDocFirstFindings.size(), "The a,d cell warns without inserting a blank"),
                    () -> assertEquals(asciiDocFirst, asciiDocFirstResult.text(), "The a,d text stays unchanged"));
        }

        @Test
        @DisplayName("discards a partial cell style when layout degrades")
        void degradedLayoutDiscardsPartialCellStyle() {
            var source = "[cols=\"d,d,d,a\"]\n|===\n" + "|x\n".repeat(49_996)
                    + ".2+|span\n|x\n|x\n2*|start\nparagraph\n* item\n|===\n";

            var result = AsciidocFormatter.format(source, documentName());

            assertAll("The degraded layout",
                    () -> assertEquals(source, result.text(), "The partial AsciiDoc result is discarded"),
                    () -> assertTrue(findingsWithRule(result.findings(), "format.blank-line").isEmpty(),
                            "No blank line is inserted after degradation"));
        }

        @Test
        @DisplayName("bounds a very long mixed-expiry rowspan table")
        void mixedExpiryRowspansAreBounded() {
            var source = new StringBuilder("[cols=\"20001*d\"]\n|===\n");
            for (int span = 20_000; span >= 1; span--) {
                source.append('.').append(span).append("+|x\n");
            }
            source.append("|y\n".repeat(19_999)).append("|===\n");

            var timedName = documentName();
            var result = assertTimeoutPreemptively(Duration.ofSeconds(2),
                    () -> AsciidocFormatter.format(source.toString(), timedName),
                    "The mixed-expiry rowspans finish within the bound");

            assertTrue(result.text().contains("|y\n"), "The free-column rows are kept");
        }

        @Test
        @DisplayName("bounds a very long repeated-cell table")
        void largeCellRepeatIsBounded() {
            var source = "[cols=\"1000000*d\"]\n|===\n" + "1000000*|x\n".repeat(50_000) + "|===\n";

            var timedName = documentName();
            var result = assertTimeoutPreemptively(Duration.ofSeconds(2),
                    () -> AsciidocFormatter.format(source, timedName),
                    "The repeated cells finish within the bound");

            assertTrue(result.text().contains("1000000*|x\n"), "The repeated cell lines are kept");
        }

        @Test
        @DisplayName("scans repeated huge column spans in linear time")
        void hugeColumnSpanIsLinear() {
            var source = "[cols=\"1000000*d\"]\n|===\n" + "1000000+|x\n".repeat(50_000) + "|===\n";

            var timedName = documentName();
            var result = assertTimeoutPreemptively(Duration.ofSeconds(2),
                    () -> AsciidocFormatter.format(source, timedName),
                    "The repeated huge spans finish within the bound");

            assertTrue(result.text().contains("1000000+|x\n"), "The spanned rows are kept in the formatted text");
        }

        @Test
        @DisplayName("scans a one-mebibyte line once with a hostile table separator")
        void hostileTableSeparatorIsLinear() {
            var separator = "a".repeat(5_000) + "b";
            var huge = "a".repeat(1_048_576);
            var source = "[separator=\"" + separator + "\"]\n|===\n" + huge + "\n|===\n"
                    + "Sentinel paragraph.\n* sentinel item\n";

            var timedName = documentName();
            var result = assertTimeoutPreemptively(Duration.ofSeconds(2),
                    () -> AsciidocFormatter.format(source, timedName),
                    "The hostile separator scan finishes within the bound");

            assertAll("The hostile table separator",
                    () -> assertTrue(result.text().contains("Sentinel paragraph.\n\n* sentinel item"),
                            "The sentinel paragraph keeps its list blank line"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.core.domain.documentation.AsciidocFormatterTest#kmpSeparatorCases")
        @DisplayName("splits cells accurately when KMP separator matching needs failure-link backoff")
        void kmpTableSeparatorBackoffMatchesAccurately(String name, String source, int expectedBlanks) {
            // Catches a broken KMP failure table or missed multi-match advance on overlapping prefix 'aa'.
            var result = AsciidocFormatter.format(source, documentName());
            var blanks = findingsWithRule(result.findings(), "format.blank-line");

            assertAll("The KMP positive-match case " + name,
                    () -> assertEquals(expectedBlanks, blanks.size(),
                            "The cell split selects the expected column style"),
                    () -> assertEquals(expectedBlanks == 1, result.text().contains("paragraph\n\n* item"),
                            "The blank line matches the selected column style"));
        }

        @Test
        @DisplayName("bounds many small tables sharing one document work budget")
        void manySmallTablesShareDocumentWorkBudget() {
            var table = "|===\n1000000*|x\n|===\n";
            var manyTables = table.repeat(49_900);
            var singleBase = "|===\n" + "1000000*|x\n".repeat(49_900);
            var padding = "// " + "p".repeat(manyTables.length() - singleBase.length() - "|===\n".length() - 4) + "\n";
            var singleTable = singleBase + padding + "|===\n";
            var sentinel = "Sentinel paragraph.\n* sentinel item\n";

            var controlStart = System.nanoTime();
            var timedName = documentName();
            var control = assertTimeoutPreemptively(Duration.ofSeconds(2),
                    () -> AsciidocFormatter.format(singleTable + sentinel, timedName),
                    "The single-table control finishes within the bound");
            var controlMillis = (System.nanoTime() - controlStart) / 1_000_000L;

            var manyStart = System.nanoTime();
            var result = assertTimeoutPreemptively(Duration.ofSeconds(2),
                    () -> AsciidocFormatter.format(manyTables + sentinel, timedName),
                    "The many-tables document finishes within the bound");
            var manyMillis = (System.nanoTime() - manyStart) / 1_000_000L;

            assertAll("The many-tables document budget (control " + controlMillis + " ms, many " + manyMillis + " ms)",
                    () -> assertEquals(manyTables.length(), singleTable.length(),
                            "The control table matches the many-tables byte size"),
                    () -> assertTrue(control.text().contains("Sentinel paragraph.\n\n* sentinel item"),
                            "The single-table control keeps its sentinel blank line"),
                    () -> assertTrue(result.text().contains("Sentinel paragraph.\n\n* sentinel item"),
                            "The many-tables document keeps its sentinel blank line"));
        }

        @Test
        @DisplayName("shares one table work budget across the tables of a tracker pass")
        void trackerWorkBudgetIsSharedAcrossTables() {
            var single = new BlockTracker();
            feedRepeatedCellTable(single);
            var perTable = single.tableWorkSpent();
            assertTrue(perTable > 0 && perTable * 2 <= BlockTracker.TABLE_WORK_BUDGET,
                    "One table spends a proper fraction of the budget");
            var tablesToExhaust = Math.ceilDiv(BlockTracker.TABLE_WORK_BUDGET, perTable);
            var expected = new ArrayList<Long>();
            var spent = new ArrayList<Long>();
            var tracker = new BlockTracker();

            for (long table = 1; table <= tablesToExhaust + 1; table++) {
                feedRepeatedCellTable(tracker);
                expected.add(Math.min(table * perTable, BlockTracker.TABLE_WORK_BUDGET));
                spent.add(tracker.tableWorkSpent());
            }

            assertAll("The shared table work budget (one table " + perTable + ", after each table " + spent + ")",
                    () -> assertEquals(expected, spent, "Spent work after k tables is k times one table"),
                    () -> assertEquals(BlockTracker.TABLE_WORK_BUDGET, spent.get(spent.size() - 2),
                            "The budget is exhausted before the last table"),
                    () -> assertEquals(spent.get(spent.size() - 2), spent.getLast(),
                            "The table after exhaustion adds no work"));
        }

        /** Contract fixture: one table of one line whose repeated default cell costs a fixed share of the budget. */
        private static void feedRepeatedCellTable(BlockTracker tracker) {
            tracker.toggled("|===");
            tracker.toggled("10000*|x");
            tracker.toggled("|===");
        }

        @Test
        @DisplayName("scans a hostile backslash separator on a one-mebibyte backslash line linearly")
        void hostileBackslashSeparatorIsLinear() {
            var huge = "\\".repeat(1_048_576);
            var controlText = "x".repeat(1_048_576);
            var sentinel = "\n|===\nSentinel paragraph.\n* sentinel item\n";
            var source = "[separator=\"\\\"]\n|===\n" + huge + sentinel;
            var controlSource = "[separator=\"\\\"]\n|===\n" + controlText + sentinel;

            var timedName = documentName();
            var control = assertTimeoutPreemptively(Duration.ofSeconds(2),
                    () -> AsciidocFormatter.format(controlSource, timedName),
                    "The backslash-separator control finishes in time");
            var result = assertTimeoutPreemptively(Duration.ofSeconds(2),
                    () -> AsciidocFormatter.format(source, timedName),
                    "The hostile backslash separator finishes in time");

            assertAll("The hostile backslash separator",
                    () -> assertTrue(control.text().contains("Sentinel paragraph.\n\n* sentinel item"),
                            "The control keeps its sentinel blank line"),
                    () -> assertTrue(result.text().contains("Sentinel paragraph.\n\n* sentinel item"),
                            "The hostile line keeps its sentinel blank line"));
        }

        @Test
        @DisplayName("tracks backslash escaping accurately for a backslash separator")
        void backslashSeparatorEscapingTracksRunParity() {
            var escapedPair = "[cols=\"d,a\"]\n[separator=\"\\\"]\n|===\n\\x\\\\y\nparagraph\n* item\n|===\n";
            var resetOnNonBackslash = "[cols=\"d,a\"]\n[separator=\"\\\"]\n|===\n\\x\\y\nparagraph\n* item\n|===\n";

            var pairResult = AsciidocFormatter.format(escapedPair, documentName());
            var resetResult = AsciidocFormatter.format(resetOnNonBackslash, documentName());

            assertAll("The backslash separator run parity",
                    () -> assertEquals(1, findingsWithRule(pairResult.findings(), "format.blank-line").size(),
                            "The second unescaped separator selects column a"),
                    () -> assertTrue(pairResult.text().contains("paragraph\n\n* item"),
                            "The blank line is inserted in the AsciiDoc cell"),
                    () -> assertEquals(1, findingsWithRule(resetResult.findings(), "format.blank-line").size(),
                            "Non-backslash resets the run before the second hit"),
                    () -> assertTrue(resetResult.text().contains("paragraph\n\n* item"),
                            "The reset case inserts the AsciiDoc blank line"));
        }

        @Test
        @DisplayName("does not leak a separator attribute line from inside a table")
        void separatorAttributeInsideTableDoesNotLeak() {
            var source = "|===\n|foo\n[separator=\"##\"]\n|===\n|===\na|b\n* item\n|===\n";
            var result = AsciidocFormatter.format(source, documentName());

            assertAll("The separator attribute inside a table",
                    () -> assertEquals(source, result.text(), "The next table keeps its default separator"),
                    () -> assertTrue(findingsWithRule(result.findings(), "format.blank-line").isEmpty(),
                            "No blank-line finding is reported for the next table"));
        }

        @Test
        @DisplayName("ignores a separator attribute name inside another attribute value")
        void separatorInsideAttributeValueIsIgnored() {
            var source = "[caption=\"a separator=; b\"]\n|===\na|b\n* item\n|===\n";
            var result = AsciidocFormatter.format(source, documentName());

            assertAll("The separator text inside an attribute value",
                    () -> assertEquals(source, result.text(), "The table keeps its default separator"),
                    () -> assertTrue(findingsWithRule(result.findings(), "format.blank-line").isEmpty(),
                            "No blank-line finding is reported for the table"));
        }

        @ParameterizedTest(name = "format {0}")
        @ValueSource(strings = {"csv", "dsv"})
        @DisplayName("does not read a CSV or DSV table's row lines as paragraphs")
        void csvAndDsvTableLinesAreNotParagraphs(String format) {
            var separator = "csv".equals(format) ? "," : ":";
            var source = "[format=" + format + "]\n|===\na" + separator + "b\nx" + separator + "y\n* item\n|===\n";
            var result = AsciidocFormatter.format(source, documentName());

            assertAll("The " + format + " table",
                    () -> assertEquals(source, result.text(), "The table row lines stay unchanged"),
                    () -> assertTrue(findingsWithRule(result.findings(), "format.blank-line").isEmpty(),
                            "No blank-line finding inside the table"));
        }

        @ParameterizedTest(name = "{0} is {2}")
        @MethodSource("de.planmarshall.core.domain.documentation.AsciidocFormatterTest#asciidoctorBlockCases")
        @DisplayName("classifies the recorded Asciidoctor block line cases")
        void asciidoctorBlockLineCases(String line, String asciidoctorClass, String classification) {
            var expectedClassification = switch (asciidoctorClass) {
                case "paragraph" -> "paragraph";
                case "description-list-term", "block-macro", "conditional" -> "nonparagraph";
                default -> throw new IllegalArgumentException("unknown recorded class: " + asciidoctorClass);
            };
            var source = line + "\n----\ncode\n----\n";
            var result = AsciidocFormatter.format(source, documentName());
            var blanks = findingsWithRule(result.findings(), "format.blank-line");

            assertAll("The recorded Asciidoctor case",
                    () -> assertEquals(expectedClassification, classification,
                            "The class agrees with the recorded output"),
                    () -> {
                        if ("paragraph".equals(classification)) {
                            assertEquals(1, blanks.size(), "A paragraph line needs its blank line");
                            assertEquals(line + "\n\n----\ncode\n----\n", result.text(),
                                    "The paragraph line gains a blank line before the block");
                        } else {
                            assertTrue(blanks.isEmpty(), "A non-paragraph line needs no blank line");
                            assertEquals(source, result.text(), "The non-paragraph line stays unchanged");
                        }
                    });
        }

        @Test
        @DisplayName("does not treat four-backtick lines as a listing fence in the formatter")
        void formatterFourBackticksDoNotOpenFence() {
            var source = "````\nA paragraph.\n----\ncode\n----\n````\n";
            var result = AsciidocFormatter.format(source, documentName());

            assertAll("The four-backtick lines in the formatter",
                    () -> assertEquals(1, findingsWithRule(result.findings(), "format.blank-line").size(),
                            "The paragraph before the listing gains its blank line"),
                    () -> assertTrue(result.text().contains("A paragraph.\n\n----\n"),
                            "The listing boundary stays visible inside four backticks"));
        }

        @Test
        @DisplayName("still inserts a blank before a list after a paragraph containing a pipe")
        void paragraphWithPipeBeforeListNeedsBlankLine() {
            var source = "read|write\n* item\n";
            var result = AsciidocFormatter.format(source, documentName());
            var blanks = findingsWithRule(result.findings(), "format.blank-line");

            assertAll("The pipe-containing paragraph",
                    () -> assertEquals(1, blanks.size(), "The list boundary is reported"),
                    () -> assertEquals(2, blanks.getFirst().line(), "The finding names the list item"),
                    () -> assertTrue(result.text().contains("read|write\n\n* item"),
                            "The blank line is inserted before the list"));
        }

        @Test
        @DisplayName("uses the active table separator when classifying nested table cells")
        void nestedTableWithAlternateSeparatorNeedsNoBlankLine() {
            var source = "|===\na|\n!===\n!A\n!===\n|===\n";
            var result = AsciidocFormatter.format(source, documentName());

            assertAll("The nested table with the alternate separator",
                    () -> assertEquals(source, result.text(), "The nested table gets no blank line"),
                    () -> assertTrue(findingsWithRule(result.findings(), "format.blank-line").isEmpty(),
                            "No blank-line finding is reported for the nested table"));
        }

        @Test
        @DisplayName("still inserts a blank before a list after a paragraph containing a bang")
        void paragraphWithBangBeforeListNeedsBlankLine() {
            var source = "read!write\n* item\n";
            var result = AsciidocFormatter.format(source, documentName());
            var blanks = findingsWithRule(result.findings(), "format.blank-line");

            assertAll("The bang-containing paragraph",
                    () -> assertEquals(1, blanks.size(), "The list boundary is reported"),
                    () -> assertEquals(2, blanks.getFirst().line(), "The finding names the list item"),
                    () -> assertTrue(result.text().contains("read!write\n\n* item"),
                            "The blank line is inserted before the list"));
        }

        @Test
        @DisplayName("inserts a blank before a list after a macro-like line without an opening bracket")
        void macroWithoutOpeningBracketBeforeListNeedsBlankLine() {
            var source = "namespace::method]\n* item\n";
            var result = AsciidocFormatter.format(source, documentName());
            var blanks = findingsWithRule(result.findings(), "format.blank-line");

            assertAll("The macro-like line",
                    () -> assertEquals(1, blanks.size(), "The list boundary is reported"),
                    () -> assertEquals(2, blanks.getFirst().line(), "The finding names the list item"),
                    () -> assertTrue(result.text().contains("namespace::method]\n\n* item"),
                            "The blank line is inserted before the list"));
        }

        @Test
        @DisplayName("uses the declared cell separator of a table")
        void tableWithDeclaredSeparatorNeedsNoBlankLine() {
            var source = "[separator=;]\n|===\n;Cell\n|===\n";
            var result = AsciidocFormatter.format(source, documentName());

            assertAll("The table with the declared separator",
                    () -> assertEquals(source, result.text(), "The table gets no blank line"),
                    () -> assertTrue(findingsWithRule(result.findings(), "format.blank-line").isEmpty(),
                            "No blank-line finding is reported for the table"));
        }

        @Test
        @DisplayName("does not let a default cell's delimiter-like text hide the table closer")
        void defaultCellDelimiterTextDoesNotHideOuterTableCloser() {
            var source = "|===\n|Value\n!===\n|===\n\na|b\n* item\n";
            var result = AsciidocFormatter.format(source, documentName());
            var blanks = findingsWithRule(result.findings(), "format.blank-line");

            assertAll("The default cell text and the following paragraph",
                    () -> assertEquals(1, blanks.size(), "The list boundary after the table is reported"),
                    () -> assertEquals(7, blanks.getFirst().line(), "The finding names the list item"),
                    () -> assertTrue(result.text().contains("a|b\n\n* item"),
                            "The blank line is inserted after the table closes"));
        }

        @Test
        @DisplayName("still inserts a blank before a list inside an AsciiDoc table-cell paragraph")
        void paragraphInsideTableCellNeedsBlankLine() {
            var source = "|===\na|Cell start\ncell paragraph\n* item\n|===\n";
            var result = AsciidocFormatter.format(source, documentName());
            var blanks = findingsWithRule(result.findings(), "format.blank-line");

            assertAll("The table-cell paragraph",
                    () -> assertEquals(1, blanks.size(), "The list boundary inside the table is reported"),
                    () -> assertEquals(4, blanks.getFirst().line(), "The finding names the list item"),
                    () -> assertTrue(result.text().contains("cell paragraph\n\n* item"),
                            "The blank line is inserted inside the table cell"));
        }

        @ParameterizedTest(name = "{1} after {0}")
        @MethodSource("de.planmarshall.core.domain.documentation.AsciidocFormatterTest#nonParagraphLines")
        @DisplayName("does not treat table cell, description term, macro and conditional lines as paragraphs")
        void nonParagraphLinesNeedNoBlankLine(String line, String follower) {
            var source = line + "\n" + follower;
            var name = documentName();
            var result = AsciidocFormatter.format(source, name);
            var check = assertInstanceOf(Findings.class, AsciidocFormatter.check(source, name),
                    "The check form returns findings");

            assertAll("The non-paragraph line",
                    () -> assertEquals(source, result.text(), "The line gets no blank line before the follower"),
                    () -> assertTrue(findingsWithRule(result.findings(), "format.blank-line").isEmpty(),
                            "Format reports no blank-line finding"),
                    () -> assertTrue(findingsWithRule(check.findings(), "format.blank-line").isEmpty(),
                            "Check reports no blank-line finding"));
        }

        @Test
        @DisplayName("does not insert a blank before a nested compound closer")
        void nestedCompoundClosersAreProtected() {
            var source = "====\n****\ntext\n****\n====\n";
            var result = AsciidocFormatter.format(source, documentName());

            assertAll("The nested compound block",
                    () -> assertTrue(result.findings().isEmpty(), "The nested close needs no blank line"),
                    () -> assertEquals(source, result.text(), "The nested block is unchanged"));
        }

        @Test
        @DisplayName("inserts a blank line before a backtick listing fence after a paragraph")
        void blankLineBeforeBacktickFence() {
            var source = "paragraph\n```\ncode\n```\n";
            var result = AsciidocFormatter.format(source, documentName());
            var blanks = findingsWithRule(result.findings(), "format.blank-line");

            assertAll("The fence blank line",
                    () -> assertEquals(1, blanks.size(), "The fence boundary is reported"),
                    () -> assertEquals(2, blanks.getFirst().line(), "The finding names the fence line"),
                    () -> assertEquals("paragraph\n\n```\ncode\n```\n", result.text(),
                            "The blank line is inserted before the fence"));
        }

        @Test
        @DisplayName("keeps listing content out of the outer list context")
        void listingContentDoesNotLeakListContext() {
            var source = "```\n* x\n```\ntext\n* next\n";
            var result = AsciidocFormatter.format(source, documentName());
            var blanks = findingsWithRule(result.findings(), "format.blank-line");

            assertAll("The listing content and outer list context",
                    () -> assertEquals(1, blanks.size(),
                            "The paragraph before the next item gets its blank line"),
                    () -> assertEquals(5, blanks.getFirst().line(),
                            "The blank-line finding names the next list item"),
                    () -> assertTrue(result.text().contains("text\n\n* next"),
                            "The blank line is inserted before the next item"));
        }

        @Test
        @DisplayName("ignores compound delimiters inside a literal block")
        void literalBlockContentDoesNotToggleCompoundState() {
            var source = "----\n====\n----\nparagraph\n====\ntext\n====\n";
            var result = AsciidocFormatter.format(source, documentName());
            var blanks = findingsWithRule(result.findings(), "format.blank-line");

            assertAll("The literal content and compound state",
                    () -> assertEquals(1, blanks.size(),
                            "Only the opener after the paragraph gets a blank line"),
                    () -> assertEquals(5, blanks.getFirst().line(),
                            "The blank-line finding names the compound opener"),
                    () -> assertTrue(result.text().contains("paragraph\n\n===="),
                            "The blank line is inserted before the compound opener"));
        }

        @Test
        @DisplayName("keeps trailing whitespace inside literal and listing blocks and strips the control")
        void trailingWhitespaceInsideBlocksIsKept() {
            var source = "----\ncontext line  \n----\n....\nlisting line  \n....\nplain line  \n";
            var result = AsciidocFormatter.format(source, documentName());
            var trailing = findingsWithRule(result.findings(), "format.trailing-whitespace");

            assertAll("The verbatim trailing whitespace",
                    () -> assertEquals("----\ncontext line  \n----\n....\nlisting line  \n....\nplain line\n",
                            result.text(), "The block content keeps its trailing whitespace"),
                    () -> assertEquals(1, trailing.size(), "Only the outside line is reported"),
                    () -> assertEquals(7, trailing.getFirst().line(), "The changed outside line is named"));
        }

        @Test
        @DisplayName("replaces every indentation tab and recognizes repeated list markers")
        void leadingTabsAndRepeatedListMarkers() {
            var tabs = AsciidocFormatter.format(" \ttext\n\t \tmore\n", documentName());
            var list = AsciidocFormatter.format("paragraph\n** item\n", documentName());

            assertAll("The indentation and list-marker cases",
                    () -> assertEquals("     text\n         more\n", tabs.text(),
                            "Every indentation tab becomes four spaces"),
                    () -> assertEquals(2, findingsWithRule(tabs.findings(), "format.tab-indent").size(),
                            "Both tab-indented lines are reported"),
                    () -> assertEquals(1, findingsWithRule(list.findings(), "format.blank-line").size(),
                            "A repeated asterisk list marker gets its blank line"));
        }

        @Test
        @DisplayName("removes trailing blank lines and reports the final newline rule")
        void trailingBlankLineIsReported() {
            var result = AsciidocFormatter.format(fixture("trailing-blank-line.adoc"), documentName());
            var findings = findingsWithRule(result.findings(), "format.final-newline");

            assertAll("The trailing blank lines",
                    () -> assertEquals(1, findings.size(),
                            "The trailing blank lines break the final newline rule"),
                    () -> assertEquals(3, findings.getFirst().line(), "The finding names the last line"),
                    () -> assertEquals("a\n", result.text(), "The formatted text keeps one final newline"));
        }

        @Test
        @DisplayName("inserts a blank line before a list, table or delimited block after a paragraph")
        void blankLineBeforeBlock() {
            var result = AsciidocFormatter.format(fixture("blank-line.adoc"), documentName());
            var findings = findingsWithRule(result.findings(), "format.blank-line");

            assertAll("The blank line rule",
                    () -> assertEquals(3, findings.size(), "Each block boundary is reported"),
                    () -> assertEquals(List.of(4, 8, 13), findings.stream().map(DocumentFinding::line).toList(),
                            "Each boundary is reported on its block line"),
                    () -> assertTrue(result.text().contains("A paragraph before a list.\n\n* first item"),
                            "The list gets its blank line"),
                    () -> assertTrue(result.text().contains("A paragraph before a table.\n\n|==="),
                            "The table gets its blank line"),
                    () -> assertTrue(result.text().contains("A paragraph before a delimited block.\n\n----"),
                            "The delimited block gets its blank line"));
        }

        @Test
        @DisplayName("replaces tab indentation outside literal blocks and keeps tabs inside them")
        void noTabIndentationOutsideLiteralBlocks() {
            var result = AsciidocFormatter.format(fixture("tab-indent.adoc"), documentName());
            var findings = findingsWithRule(result.findings(), "format.tab-indent");

            assertAll("The tab indentation rule",
                    () -> assertEquals(2, findings.size(), "Only non-literal tab lines are reported"),
                    () -> assertEquals(3, findings.get(0).line(), "The indented paragraph is reported"),
                    () -> assertEquals(6, findings.get(1).line(), "The nested list item is reported"),
                    () -> assertTrue(result.text().contains("\n    An indented paragraph.\n"),
                            "The tab becomes spaces"),
                    () -> assertTrue(result.text().contains("\n\ttabbed literal line kept\n"),
                            "A literal block keeps its tab"));
        }
    }

    @Nested
    @DisplayName("matched control and check form")
    class Controls {

        @Test
        @DisplayName("leaves the formatted text of a clean file unchanged")
        void cleanFileIsUnchanged() {
            var source = fixture("clean.adoc");
            var name = documentName();
            var result = AsciidocFormatter.format(source, name);
            var check = assertInstanceOf(Findings.class, AsciidocFormatter.check(source, name),
                    "The check form returns findings");

            assertAll("The clean fixture",
                    () -> assertTrue(result.findings().isEmpty(), "A clean file gives no finding"),
                    () -> assertEquals(source, result.text(), "The clean text is unchanged"),
                    () -> assertTrue(check.findings().isEmpty(), "The check form reports no finding"));
        }

        @Test
        @DisplayName("returns findings and writes no formatted text in check form")
        void checkFormReturnsFindingsOnly() {
            var name = documentName();
            var outcome = AsciidocFormatter.check(fixture("trailing.adoc"), name);
            var result = AsciidocFormatter.format(fixture("trailing.adoc"), name);
            var outcomeFindings = assertInstanceOf(Findings.class, outcome, "The check form ends in findings");

            assertAll("The check form",
                    () -> assertEquals(result.findings(), outcomeFindings.findings(),
                            "The check form reports the same findings"),
                    () -> assertEquals(2, outcomeFindings.findings().size(),
                            "Both changed lines are reported"));
        }
    }
}
