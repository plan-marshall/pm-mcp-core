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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.workflow.dsl.Parsed;
import de.cuioss.workflow.dsl.UnitParser;
import de.cuioss.workflow.spi.Finding;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.dsl.ParseResult;
import de.planmarshall.workflow.dsl.RefusalRule;
import de.planmarshall.workflow.dsl.WorkflowParser;
import de.planmarshall.workflow.dsl.WorkflowPrinter;

// Every unit text and every line of this class is a contract: a fixture of the workflow language or one production
// of it, written right or wrong.
@DisplayName("The reader of the plan dialect and the parser of the product on the same text")
class PlanUnitReaderTest {

    private static final String MALFORMED_TABLE = """
            bad-header,                        STRUCTURE,        12, 32,  plan.format-outdated
            bad-instance-json,                 INSTANCE_HEADER,  12, 10,  plan.instance-header
            bad-type-spec,                     STRUCTURE,        15, 30,  dsl.unknown-word
            duplicate-decide-kind,             DUPLICATE_ID,     14, 8,   plan.duplicate-id
            duplicate-declare,                 DUPLICATE_ID,     14, 9,   plan.duplicate-id
            duplicate-enum-value,              DUPLICATE_ID,     16, 36,  plan.duplicate-id
            duplicate-state,                   DUPLICATE_ID,     16, 7,   dsl.duplicate-id
            entry-binding-repeated,            DUPLICATE_ID,     17, 7,   dsl.duplicate-id
            frontmatter-alias,                 FRONTMATTER,      2,  7,   dsl.frontmatter
            frontmatter-anchor,                FRONTMATTER,      2,  7,   dsl.frontmatter
            frontmatter-blank-line,            FRONTMATTER,      4,  1,   dsl.frontmatter
            frontmatter-block-scalar,          FRONTMATTER,      3,  14,  dsl.frontmatter
            frontmatter-comment,               FRONTMATTER,      2,  1,   dsl.frontmatter
            frontmatter-control-character,     FRONTMATTER,      2,  16,  dsl.frontmatter
            frontmatter-flow-collection,       FRONTMATTER,      3,  14,  dsl.frontmatter
            frontmatter-format-character,      FRONTMATTER,      3,  15,  dsl.frontmatter
            frontmatter-icon-invalid,          FRONTMATTER,      5,  7,   plan.frontmatter
            frontmatter-icon-missing,          FRONTMATTER,      8,  1,   plan.frontmatter
            frontmatter-indented-line,         FRONTMATTER,      4,  1,   dsl.frontmatter
            frontmatter-input-repeated,        FRONTMATTER,      8,  8,   dsl.duplicate-id
            frontmatter-line-separator,        FRONTMATTER,      2,  10,  dsl.frontmatter
            frontmatter-merge-key,             FRONTMATTER,      4,  1,   dsl.unknown-word
            frontmatter-misplaced-description, FRONTMATTER,      8,  1,   plan.frontmatter
            frontmatter-missing,               FRONTMATTER,      1,  1,   dsl.frontmatter
            frontmatter-paragraph-separator,   FRONTMATTER,      7,  20,  dsl.frontmatter
            frontmatter-repeated-key,          FRONTMATTER,      6,  1,   plan.frontmatter
            frontmatter-tag,                   FRONTMATTER,      3,  14,  dsl.frontmatter
            frontmatter-unknown-key,           FRONTMATTER,      6,  1,   dsl.unknown-word
            missing-scope,                     MISSING_SCOPE,    12, 1,   dsl.missing-scope
            missing-transition,                STRUCTURE,        16, 1,   dsl.structure
            nested-duplicate-key,              INSTANCE_HEADER,  13, 227, plan.instance-header
            reserved-keyword,                  RESERVED_KEYWORD, 16, 9,   dsl.reserved-word
            start-beside-entry-binding,        STRUCTURE,        17, 1,   dsl.structure
            unbalanced-guard,                  STRUCTURE,        16, 49,  dsl.structure
            unexpected-statement,              STRUCTURE,        14, 1,   dsl.structure
            """;

    static Stream<String> readableUnits() {
        var units = UnitFiles.readable();
        assertFalse(units.isEmpty(), "the test resources hold readable units");
        return units.stream();
    }

    static Stream<Mutations.Mutation> agreedMutations() {
        return Mutations.agreed().stream();
    }

    static Stream<Mutations.Mutation> gapMutations() {
        return Mutations.gaps().stream();
    }

    private static String place(ParseResult result) {
        return result instanceof ParseResult.Refused(var diagnostic)
                ? "%s %d".formatted(diagnostic.rule(), diagnostic.line())
                : "read";
    }

    @Nested
    @DisplayName("on a unit of the test resources that the product reads")
    class Readable {

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.workflow.dialect.PlanUnitReaderTest#readableUnits")
        @DisplayName("builds the tree of the parser, places included, for every origin")
        void projectsTheTreeOfTheParser(String resource) {
            var text = UnitFiles.read(resource);

            assertAll(Arrays.stream(UnitOrigin.values()).map(origin -> () -> assertEquals(
                    WorkflowParser.parse(resource, text, origin), PlanUnitReader.read(resource, text, origin),
                    "the reader builds the tree of the parser")));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.workflow.dialect.PlanUnitReaderTest#readableUnits")
        @DisplayName("prints the text the printer of the product prints")
        void printsTheTextOfThePrinter(String resource) {
            var text = UnitFiles.read(resource);
            var parsed = WorkflowParser.parse(resource, text, UnitOrigin.PROJECT);
            var expected = parsed instanceof ParseResult.Parsed(var tree)
                    ? Optional.of(WorkflowPrinter.print(tree))
                    : Optional.<String>empty();

            assertEquals(expected, PlanUnitReader.print(resource, text), "the core prints the printer's text");
        }

        @Test
        @DisplayName("reads every unit of the test resources that the product reads")
        void readsEveryReadableUnit() {
            var refused = UnitFiles.readable().stream()
                    .filter(resource -> !(PlanUnitReader.read(resource, UnitFiles.read(resource),
                            UnitOrigin.PROJECT) instanceof ParseResult.Parsed))
                    .toList();

            assertEquals(List.of(), refused, "every readable unit of the test resources is read");
        }

        @Test
        @DisplayName("names no rule for a text that is read")
        void namesNoRuleForAReadText() {
            var resource = Mutations.PLAN;

            assertEquals(Optional.empty(),
                    PlanUnitReader.refusingRule(resource, UnitFiles.read(resource), UnitOrigin.PROJECT),
                    "a text that is read has no refusing rule");
        }
    }

    @Nested
    @DisplayName("on a malformed unit of the test resources")
    class Malformed {

        @ParameterizedTest(name = "{0}: {1} at {2}:{3}, {4}")
        @CsvSource(textBlock = MALFORMED_TABLE)
        @DisplayName("refuses it at the place and by the rule of the parser, and names the rule of the core")
        void refusesAsTheParser(String name, RefusalRule rule, int line, int column, String coreRule) {
            var resource = UnitFiles.MALFORMED + "/" + name + ".pmwf";
            var text = UnitFiles.read(resource);

            var parser = assertInstanceOf(ParseResult.Refused.class,
                    WorkflowParser.parse(resource, text, UnitOrigin.PROJECT), "the parser refuses the unit");
            var reader = assertInstanceOf(ParseResult.Refused.class,
                    PlanUnitReader.read(resource, text, UnitOrigin.PROJECT), "the reader refuses the unit");

            assertAll(
                    () -> assertEquals(rule, parser.diagnostic().rule(), "the rule of the parser"),
                    () -> assertEquals(rule, reader.diagnostic().rule(), "the rule the reader names outwards"),
                    () -> assertEquals(List.of(line, column),
                            List.of(parser.diagnostic().line(), parser.diagnostic().column()),
                            "the place of the parser's refusal"),
                    () -> assertEquals(List.of(line, column),
                            List.of(reader.diagnostic().line(), reader.diagnostic().column()),
                            "the place of the reader's refusal"),
                    () -> assertEquals(Optional.of(coreRule),
                            PlanUnitReader.refusingRule(resource, text, UnitOrigin.PROJECT),
                            "the rule of the core or the dialect"));
        }

        @Test
        @DisplayName("the table names every malformed unit of the directory, and no other")
        void tableCoversTheDirectory() {
            var listed = MALFORMED_TABLE.lines().map(row -> row.substring(0, row.indexOf(',')).strip())
                    .map(name -> UnitFiles.MALFORMED + "/" + name + ".pmwf")
                    .collect(() -> new TreeSet<String>(), Set::add, Set::addAll);

            assertEquals(new TreeSet<>(UnitFiles.malformed()), listed, "the table lists the directory");
        }
    }

    @Nested
    @DisplayName("on a valid unit with one line written differently")
    class Altered {

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.workflow.dialect.PlanUnitReaderTest#agreedMutations")
        @DisplayName("reads what the parser reads, and refuses by its rule on its line")
        void agreesWithTheParser(Mutations.Mutation mutation) {
            var text = mutation.text();

            assertAll(Arrays.stream(UnitOrigin.values()).map(origin -> () -> {
                var parser = WorkflowParser.parse(mutation.resource(), text, origin);
                var reader = PlanUnitReader.read(mutation.resource(), text, origin);
                if (parser instanceof ParseResult.Parsed(var tree)) {
                    assertEquals(parser, reader, "the reader builds the tree of the parser");
                    assertEquals(Optional.of(WorkflowPrinter.print(tree)),
                            PlanUnitReader.print(mutation.resource(), text), "the core prints the printer's text");
                } else {
                    assertEquals(place(parser), place(reader), "the rule and the line of the refusal");
                }
            }));
        }

        @Test
        @DisplayName("reads a bounded text input type as the parser does")
        void readsTextInputTypeLikeTheParser() {
            var mutation = new Mutations.Mutation(Mutations.CALLED, "input_type: int\n",
                    "input_type: text[1..20]\n");
            var text = mutation.text();

            assertAll(
                    () -> assertEquals(WorkflowParser.parse(mutation.resource(), text, UnitOrigin.PROJECT),
                            PlanUnitReader.read(mutation.resource(), text, UnitOrigin.PROJECT),
                            "both parsers build the same tree for text"),
                    () -> assertEquals(Optional.empty(),
                            PlanUnitReader.refusingRule(mutation.resource(), text, UnitOrigin.PROJECT),
                            "the text input type is read without refusal"));
        }

        @Test
        @DisplayName("reads a placeholder other than entity as the parser does")
        void readsAnotherPlaceholderLikeTheParser() {
            var mutation = new Mutations.Mutation(Mutations.SESSION, "detour:<entity>", "detour:<other>");
            var text = mutation.text();

            assertAll(
                    () -> assertEquals(WorkflowParser.parse(mutation.resource(), text, UnitOrigin.PROJECT),
                            PlanUnitReader.read(mutation.resource(), text, UnitOrigin.PROJECT),
                            "both parsers build the same tree for the placeholder"),
                    () -> assertEquals(Optional.empty(),
                            PlanUnitReader.refusingRule(mutation.resource(), text, UnitOrigin.PROJECT),
                            "the text with another placeholder is read"));
        }

        @Test
        @DisplayName("a reserved word as the id of a unit is refused at the word: column 10, and 15 after 'plan.'")
        void reservedUnitIdIsRefusedAtTheWord() {
            // The texts and the columns are the contract: the place of 'consult' in each header line.
            var resource = "dsl/valid/plan-unit.pmwf";
            var header = "workflow plan version 3 format 1";
            var plain = new Mutations.Mutation(resource, header, "workflow consult version 3 format 1").text();
            var dotted = new Mutations.Mutation(resource, header, "workflow plan.consult version 3 format 1").text();

            assertAll(
                    () -> assertEquals(10, refusalColumn(PlanUnitReader.read(resource, plain, UnitOrigin.PROJECT)),
                            "the reader names the word"),
                    () -> assertEquals(10, refusalColumn(WorkflowParser.parse(resource, plain, UnitOrigin.PROJECT)),
                            "the parser names the word"),
                    () -> assertEquals(15, refusalColumn(PlanUnitReader.read(resource, dotted, UnitOrigin.PROJECT)),
                            "the reader names the segment"),
                    () -> assertEquals(15, refusalColumn(WorkflowParser.parse(resource, dotted, UnitOrigin.PROJECT)),
                            "the parser names the segment"));
        }

        private static int refusalColumn(ParseResult result) {
            return result instanceof ParseResult.Refused(var diagnostic) ? diagnostic.column() : 0;
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.workflow.dialect.PlanUnitReaderTest#gapMutations")
        @DisplayName("the core refuses the pinned difference of another format, which the parser reads")
        void gapIsRefusedByTheCore(Mutations.Mutation mutation) {
            var text = mutation.text();

            assertAll(
                    () -> assertInstanceOf(ParseResult.Parsed.class,
                            WorkflowParser.parse(mutation.resource(), text, UnitOrigin.PROJECT),
                            "the parser reads the production"),
                    () -> assertEquals(Optional.of(Mutations.GAPS.get(mutation.written())),
                            PlanUnitReader.refusingRule(mutation.resource(), text, UnitOrigin.PROJECT),
                            "the rule by which the core refuses"));
        }

        @Test
        @DisplayName("reads every printed text back into the text it printed")
        void printedTextReadsBack() {
            var texts = new ArrayList<String[]>();
            for (var resource : UnitFiles.readable()) {
                texts.add(new String[]{resource, UnitFiles.read(resource)});
            }
            for (var mutation : Mutations.agreed()) {
                texts.add(new String[]{mutation.resource(), mutation.text()});
            }

            assertAll(texts.stream().map(text -> () -> {
                var printed = PlanUnitReader.print(text[0], text[1]);
                if (printed.isPresent()) {
                    assertInstanceOf(Parsed.Ready.class,
                            UnitParser.parse(text[0], printed.get(), PlanDialect.create()),
                            "the printed text is read by the core");
                    assertEquals(printed, PlanUnitReader.print(text[0], printed.get()),
                            "the printed text reads back to itself");
                }
            }));
        }

        @Test
        @DisplayName("a derived unit is refused as a default unit and read as a project unit")
        void derivedFromNeedsAProjectUnit() {
            var mutation = new Mutations.Mutation(Mutations.PLAN, "workflow plan version 3 format 1",
                    "workflow plan version 3 format 1 derived_from 2");

            assertAll(
                    () -> assertEquals("STRUCTURE 13",
                            place(PlanUnitReader.read(mutation.resource(), mutation.text(), UnitOrigin.DEFAULT)),
                            "a default unit names no revision"),
                    () -> assertEquals("read",
                            place(PlanUnitReader.read(mutation.resource(), mutation.text(), UnitOrigin.PROJECT)),
                            "a project unit names its revision"));
        }
    }

    @Nested
    @DisplayName("on the characters and the exit names both parsers refuse")
    class RefusedText {

        private static final String DESCRIPTION_PREFIX = "---\nname: Demo\ndescription: ab";
        private static final String DESCRIPTION_SUFFIX = """
                cd
                type: workflow
                icon: workflow.default
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow demo version 1 format 1
                scope plan
                start demo.end
                state demo.end terminal done success
                """;
        private static final String COMMENT_SUFFIX = "\n# ab";

        static Stream<Arguments> hiddenCharacters() {
            return Stream.of(
                    Arguments.of("control", "\u0007"),
                    Arguments.of("format", "\u202E"),
                    Arguments.of("line separator", "\u2028"),
                    Arguments.of("paragraph separator", "\u2029"),
                    Arguments.of("no-break space", "\u00A0"),
                    Arguments.of("private use", "\uE000"),
                    Arguments.of("unassigned", "\u0378"),
                    Arguments.of("lone surrogate", "\uD800"));
        }

        @ParameterizedTest(name = "{0} in a description")
        @MethodSource("hiddenCharacters")
        @DisplayName("refuses a hidden character in a frontmatter description at the same place as the core")
        void refusesHiddenInDescription(String kind, String character) {
            var text = DESCRIPTION_PREFIX + character + DESCRIPTION_SUFFIX;

            assertRefusedAt(text, "fixture.pmwf", 3, 16, RefusalRule.FRONTMATTER,
                    "U+%04X".formatted(character.codePointAt(0)));
        }

        @ParameterizedTest(name = "{0} in a comment")
        @MethodSource("hiddenCharacters")
        @DisplayName("refuses a hidden character in a comment at the same place as the core")
        void refusesHiddenInComment(String kind, String character) {
            var text = DESCRIPTION_PREFIX + "cd" + DESCRIPTION_SUFFIX + COMMENT_SUFFIX + character + "cd\n";

            assertRefusedAt(text, "fixture.pmwf", 15, 5, RefusalRule.STRUCTURE,
                    "U+%04X".formatted(character.codePointAt(0)));
        }

        @ParameterizedTest(name = "exit {0}")
        @ValueSource(strings = {"consult", "job"})
        @DisplayName("refuses an exit named with a reserved word at the same place and rule as the core")
        void refusesReservedExit(String name) {
            var text = "---\nname: Demo\ndescription: demo\ntype: workflow\nicon: workflow.default\nexit: " + name
                    + "\nmodification_date: 2026-01-15\nversion: 0.1.0\nauthor: plan-marshall\n---\n"
                    + "workflow demo version 1 format 1\nscope plan\nstart demo.end\n"
                    + "state demo.end terminal done success\n";

            assertRefusedAt(text, "fixture.pmwf", 6, 7, RefusalRule.RESERVED_KEYWORD, name);
        }

        private static void assertRefusedAt(String text, String resource, int line, int column, RefusalRule rule,
                String messagePart) {
            var parser = assertInstanceOf(ParseResult.Refused.class,
                    WorkflowParser.parse(resource, text, UnitOrigin.PROJECT), "the parser refuses the text");
            var reader = assertInstanceOf(ParseResult.Refused.class,
                    PlanUnitReader.read(resource, text, UnitOrigin.PROJECT), "the reader refuses the text");
            var core = assertInstanceOf(Parsed.Refused.class,
                    UnitParser.parse(resource, text, PlanDialect.create()), "the core refuses the text");
            var coreFinding = core.findings().stream()
                    .min(Comparator.comparingInt(Finding::line).thenComparingInt(Finding::column)).orElseThrow();

            assertAll(
                    () -> assertEquals(rule, parser.diagnostic().rule(), "the parser names the rule"),
                    () -> assertEquals(List.of(line, column),
                            List.of(parser.diagnostic().line(), parser.diagnostic().column()),
                            "the parser names the place"),
                    () -> assertTrue(parser.diagnostic().message().contains(messagePart),
                            "the parser's message names the character"),
                    () -> assertEquals(rule, reader.diagnostic().rule(), "the reader names the same rule"),
                    () -> assertEquals(List.of(line, column),
                            List.of(reader.diagnostic().line(), reader.diagnostic().column()),
                            "the reader names the same place"),
                    () -> assertEquals(Optional.of(rule), PlanRules.refusalRule(coreFinding.rule()),
                            "the core names the same rule"),
                    () -> assertEquals(List.of(line, column), List.of(coreFinding.line(), coreFinding.column()),
                            "the core names the same place"),
                    () -> assertTrue(coreFinding.message().contains(messagePart),
                            "the core's message names the character"));
        }
    }

    @Nested
    @DisplayName("with one clause taken out of the dialect")
    class WithoutAClause {

        @ParameterizedTest(name = "without {0}")
        @EnumSource(PlanClause.class)
        @DisplayName("no longer reads every text the parser reads")
        void comparisonFailsWithoutTheClause(PlanClause removed) {
            var clauses = Arrays.stream(PlanClause.values()).filter(clause -> clause != removed).toList();
            var dialect = PlanDialect.assemble(clauses, null);
            var texts = new ArrayList<String[]>();
            UnitFiles.readable().forEach(resource -> texts.add(new String[]{resource, UnitFiles.read(resource)}));
            Mutations.agreed().forEach(mutation -> texts.add(new String[]{mutation.resource(), mutation.text()}));

            var differing = texts.stream().filter(text -> {
                var parser = WorkflowParser.parse(text[0], text[1], UnitOrigin.PROJECT);
                return parser instanceof ParseResult.Parsed
                        && !parser.equals(PlanUnitReader.read(text[0], text[1], UnitOrigin.PROJECT, dialect));
            }).count();

            assertNotEquals(0L, differing, "a text with the clause is no longer read");
        }
    }
}
