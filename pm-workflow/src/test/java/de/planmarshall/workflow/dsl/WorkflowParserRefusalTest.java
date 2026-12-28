/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.dsl;

import static de.planmarshall.workflow.dsl.WorkflowParserTest.FRONTMATTER_LINES;
import static de.planmarshall.workflow.dsl.WorkflowParserTest.frontmatter;
import static de.planmarshall.workflow.dsl.WorkflowParserTest.lines;
import static de.planmarshall.workflow.dsl.WorkflowParserTest.projectUnit;
import static de.planmarshall.workflow.dsl.WorkflowParserTest.typeOf;
import static de.planmarshall.workflow.dsl.WorkflowParserTest.unit;
import static de.planmarshall.workflow.dsl.WorkflowParserTest.unitWithBody;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.workflow.ast.InstanceInputs;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.UnitType;
import de.planmarshall.workflow.plan.HeaderSchemaCheck;
import de.planmarshall.workflow.plan.HeaderViolation;

// Every datum in this class is a contract: inline DSL source, JSON wire format, refusal rules and messages.
/**
 * The refusals of the parser (PM-IMPL-5): every malformed fixture states its expected rule key, line and, for the
 * refusals of the frontmatter and the entry bindings, column in a comment line {@code # expect: <RULE> line <n>
 * [column <c>]} (below the closing {@code ---} of its frontmatter, or on the first line of a fixture that lacks one)
 * and is refused with that rule, its resource name and that location; inline units cover every further refusal path.
 * Every inline unit opens with its frontmatter, so the line of a refusal in its body counts the
 * {@link WorkflowParserTest#FRONTMATTER_LINES} lines of the frontmatter. A refusal is a value: no exception leaves the
 * parser.
 */
@DisplayName("WorkflowParser refusals")
class WorkflowParserRefusalTest {

    private static final Pattern EXPECTATION = Pattern.compile(
            "^#\\s*expect:\\s*([A-Z_]+)\\s+line\\s+(\\d+)(?:\\s+column\\s+(\\d+))?\\s*$", Pattern.MULTILINE);

    private static final String HEADER = "workflow demo version 1 format 1";
    private static final String TEMPLATES = "\"templates\": []";
    private static final String COMPOSITION_RULES = "\"composition_rules\": {\"revision\": \"r\", \"digest\": \"d\"}";
    private static final String INPUTS = "{\"config_hash\": \"c\", " + TEMPLATES + ", \"sub_units\": [], "
            + COMPOSITION_RULES + ", \"plan_facts_digest\": \"f\"}";
    private static final String INSTANCE_MEMBERS =
            "\"plan_id\": \"p\", \"version\": 1, \"event\": \"plan\", \"inputs\": " + INPUTS;

    private static Diagnostic refuse(String resource, String source) {
        return refuse(resource, source, UnitOrigin.DEFAULT);
    }

    private static Diagnostic refuseProject(String resource, String source) {
        return refuse(resource, source, UnitOrigin.PROJECT);
    }

    private static Diagnostic refuse(String resource, String source, UnitOrigin origin) {
        var result = WorkflowParser.parse(resource, source, origin);
        return assertInstanceOf(ParseResult.Refused.class, result, "the malformed unit is refused, not parsed")
                .diagnostic();
    }

    /**
     * A refusal of an inline unit that opens with its frontmatter.
     *
     * @param bodyLine the line of the refusal counted from the first line of the body, the line after the frontmatter
     */
    private static Arguments refusal(String name, RefusalRule rule, int bodyLine, String source) {
        return Arguments.of(name, rule, FRONTMATTER_LINES + bodyLine, source);
    }

    /** A unit whose header line after the unit header is the given instance line. */
    private static String withInstance(String instanceLine) {
        return frontmatter(UnitType.INSTANCE) + lines(HEADER, instanceLine, "scope plan", "start demo.end",
                "state demo.end terminal done success");
    }

    /** A unit whose instance header carries the given members. */
    private static String withHeaderMembers(String members) {
        return withInstance("instance {" + members + "}");
    }

    /** A unit whose instance header is valid but for the given member of its inputs, replaced as stated. */
    private static String withInputs(String member, String replacement) {
        return withHeaderMembers(INSTANCE_MEMBERS.replace(member, replacement));
    }

    /** A unit of the scope whose header lines from line 3 on are the given lines. */
    private static String withHeaderLines(String scope, String... headerLines) {
        return frontmatter(typeOf(scope)) + lines(HEADER, "scope " + scope) + lines(headerLines)
                + lines("start demo.end", "state demo.end terminal done success");
    }

    /** A unit whose states from line 4 on are the given lines. */
    private static String withStates(String... stateLines) {
        return unit(HEADER, "scope plan", "start demo.begin") + lines(stateLines);
    }

    /** A unit whose start state, from line 6 on, has one link of the given parameter list. */
    private static String withLinkParams(String params) {
        return unitWithBody("workspace", "link next go (" + params + ")", "do demo.go", "done -> demo.begin");
    }

    /** A unit whose start state has one link with the given lines from line 7 on, before its action. */
    private static String withLinkGuard(String... guardLines) {
        return unitWithBody("workspace", "link next go ()") + lines(guardLines)
                + lines("do demo.go", "done -> demo.begin");
    }

    @Nested
    @DisplayName("Malformed fixtures")
    class MalformedFixtures {

        static List<String> malformedFixtures() {
            return DslFixtures.list(DslFixtures.MALFORMED);
        }

        static List<String> frontmatterAndEntryFixtures() {
            return malformedFixtures().stream().filter(resource -> resource.contains("/frontmatter-")
                    || resource.endsWith("/start-beside-entry-binding.pmwf")
                    || resource.endsWith("/entry-binding-repeated.pmwf")).toList();
        }

        @Test
        @DisplayName("finds one fixture per refusal class: 13 of the body, 20 of the frontmatter, 2 of the entries")
        void fixturesPresent() {
            assertAll(
                    () -> assertEquals(35, malformedFixtures().size(), "the malformed fixtures are 35"),
                    () -> assertEquals(22, frontmatterAndEntryFixtures().size(),
                            "the frontmatter and entry fixtures are 22"));
        }

        static Set<RefusalRule> statedRules() {
            var rules = EnumSet.noneOf(RefusalRule.class);
            for (var resource : malformedFixtures()) {
                var expectation = EXPECTATION.matcher(DslFixtures.read(resource));
                assertTrue(expectation.find(), "the fixture states its expect comment");
                rules.add(RefusalRule.valueOf(expectation.group(1)));
            }
            return rules;
        }

        @Test
        @DisplayName("states every constant of RefusalRule, the expected set derived from the enum at run time")
        void everyRefusalRuleHasAFixture() {
            var stated = statedRules();

            assertEquals(EnumSet.allOf(RefusalRule.class), stated,
                    "the stated rules equal every RefusalRule");
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("malformedFixtures")
        @DisplayName("refuses every malformed fixture with the rule, line and column its expect comment states")
        void refusesAsStated(String resource) {
            var source = DslFixtures.read(resource);
            var expectation = EXPECTATION.matcher(source);
            assertTrue(expectation.find(), "the fixture states its expect comment");

            var diagnostic = refuse(resource, source);

            assertAll(
                    () -> assertEquals(RefusalRule.valueOf(expectation.group(1)), diagnostic.rule(),
                            "the refusal is under the stated rule"),
                    () -> assertEquals(resource, diagnostic.resourceName(),
                            "the diagnostic names the refused fixture"),
                    () -> assertEquals(Integer.parseInt(expectation.group(2)), diagnostic.line(),
                            "the refusal is at the stated line"),
                    () -> assertEquals(Optional.ofNullable(expectation.group(3)).map(Integer::parseInt)
                            .orElse(diagnostic.column()), diagnostic.column(), "the refusal is at the stated column"),
                    () -> assertTrue(diagnostic.column() >= 1, "the column starts at one"),
                    () -> assertFalse(diagnostic.message().isBlank(), "the refusal carries a message"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("frontmatterAndEntryFixtures")
        @DisplayName("states the column of every refusal of the frontmatter and of the entry bindings")
        void statesColumn(String resource) {
            var expectation = EXPECTATION.matcher(DslFixtures.read(resource));

            assertTrue(expectation.find() && expectation.group(3) != null,
                    "the fixture's expect comment states a column");
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("malformedFixtures")
        @DisplayName("refuses the CRLF twin of every malformed fixture with the same rule, line and stated column")
        void refusesCrlfTwin(String resource) {
            var lf = DslFixtures.read(resource);
            var expectation = EXPECTATION.matcher(lf);
            assertTrue(expectation.find(), "the fixture states its expect comment");
            var expectedRule = RefusalRule.valueOf(expectation.group(1));
            var expectedLine = Integer.parseInt(expectation.group(2));
            var expectedColumn = Optional.ofNullable(expectation.group(3)).map(Integer::parseInt);

            var diagnostic = refuse(resource + "-crlf", lf.replace("\n", "\r\n"));

            assertAll(
                    () -> assertEquals(expectedRule, diagnostic.rule(), "the CRLF twin is refused by the same rule"),
                    () -> assertEquals(expectedLine, diagnostic.line(), "the CRLF twin is refused at the same line"),
                    () -> assertEquals(expectedColumn.orElse(diagnostic.column()), diagnostic.column(),
                            "the CRLF twin is refused at the same column"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("frontmatterAndEntryFixtures")
        @DisplayName("refuses every fixture of the frontmatter with the rule FRONTMATTER, and no other fixture")
        void frontmatterRule(String resource) {
            var diagnostic = refuse(resource, DslFixtures.read(resource));

            assertEquals(resource.contains("/frontmatter-"), diagnostic.rule() == RefusalRule.FRONTMATTER,
                    "only a frontmatter fixture gets FRONTMATTER");
        }
    }

    @Nested
    @DisplayName("Inline units")
    class InlineUnits {

        static Stream<Arguments> headerRefusals() {
            return Stream.of(
                    refusal("empty body", RefusalRule.STRUCTURE, 1, unit()),
                    refusal("comment-only body", RefusalRule.STRUCTURE, 1, unit("# nothing but a comment")),
                    refusal("control character", RefusalRule.STRUCTURE, 1, unit("\u0001")),
                    refusal("no unit header", RefusalRule.STRUCTURE, 1, unit("scope plan")),
                    refusal("bare unit header", RefusalRule.STRUCTURE, 1, unit("workflow")),
                    refusal("unit id is an enum value", RefusalRule.STRUCTURE, 1,
                            unit("workflow Demo version 1 format 1")),
                    refusal("unit id is a reserved keyword", RefusalRule.RESERVED_KEYWORD, 1,
                            unit("workflow state version 1 format 1")),
                    refusal("unknown character in the unit id", RefusalRule.STRUCTURE, 1,
                            unit("workflow demo@x version 1 format 1")),
                    refusal("misspelled version", RefusalRule.STRUCTURE, 1, unit("workflow demo revision 1 format 1")),
                    refusal("version is a word", RefusalRule.STRUCTURE, 1, unit("workflow demo version one format 1")),
                    refusal("version out of range", RefusalRule.STRUCTURE, 1,
                            unit("workflow demo version 99999999999 format 1")),
                    refusal("token after the header", RefusalRule.STRUCTURE, 1, unit(HEADER + " extra")),
                    refusal("bare instance keyword", RefusalRule.INSTANCE_HEADER, 2, withInstance("instance")),
                    refusal("instance without JSON", RefusalRule.INSTANCE_HEADER, 2, withInstance("instance plan")),
                    refusal("instance JSON broken", RefusalRule.INSTANCE_HEADER, 2,
                            withInstance("instance {\"plan_id\": }")),
                    refusal("instance JSON followed by a word", RefusalRule.INSTANCE_HEADER, 2,
                            withInstance("instance {" + INSTANCE_MEMBERS + "} extra")),
                    refusal("instance JSON followed by an object", RefusalRule.INSTANCE_HEADER, 2,
                            withInstance("instance {" + INSTANCE_MEMBERS + "} {}")),
                    refusal("instance member twice", RefusalRule.INSTANCE_HEADER, 2,
                            withInstance("instance {" + INSTANCE_MEMBERS + ", \"event\": \"again\"}")),
                    refusal("instance plan_id not a string", RefusalRule.INSTANCE_HEADER, 2,
                            withHeaderMembers(INSTANCE_MEMBERS.replace("\"plan_id\": \"p\"", "\"plan_id\": 1"))),
                    refusal("instance version not an integer", RefusalRule.INSTANCE_HEADER, 2,
                            withHeaderMembers(INSTANCE_MEMBERS.replace("\"version\": 1", "\"version\": \"1\""))),
                    refusal("instance event not a string", RefusalRule.INSTANCE_HEADER, 2,
                            withHeaderMembers(INSTANCE_MEMBERS.replace("\"event\": \"plan\"", "\"event\": 2"))),
                    refusal("instance inputs missing", RefusalRule.INSTANCE_HEADER, 2,
                            withHeaderMembers("\"plan_id\": \"p\", \"version\": 1, \"event\": \"plan\"")),
                    refusal("instance input digests in the old shape", RefusalRule.INSTANCE_HEADER, 2,
                            withHeaderMembers("\"plan_id\": \"p\", \"version\": 1, \"event\": \"plan\", "
                                    + "\"input_digests\": {\"plan\": \"a\"}")),
                    refusal("instance inputs not an object", RefusalRule.INSTANCE_HEADER, 2,
                            withInputs(INPUTS, "[]")),
                    refusal("instance input missing", RefusalRule.INSTANCE_HEADER, 2,
                            withInputs(", \"plan_facts_digest\": \"f\"", "")),
                    refusal("instance input twice", RefusalRule.INSTANCE_HEADER, 2,
                            withInputs(TEMPLATES, TEMPLATES + ", " + TEMPLATES)),
                    refusal("instance config hash not a string", RefusalRule.INSTANCE_HEADER, 2,
                            withInputs("\"config_hash\": \"c\"", "\"config_hash\": 1")),
                    refusal("instance optional input neither string nor null", RefusalRule.INSTANCE_HEADER, 2,
                            withInputs(TEMPLATES, TEMPLATES + ", \"providers_digest\": 1")),
                    refusal("instance templates not an array", RefusalRule.INSTANCE_HEADER, 2,
                            withInputs(TEMPLATES, "\"templates\": {}")),
                    refusal("instance unit reference not an object", RefusalRule.INSTANCE_HEADER, 2,
                            withInputs(TEMPLATES, "\"templates\": [\"plan\"]")),
                    refusal("instance unit reference without origin", RefusalRule.INSTANCE_HEADER, 2,
                            withInputs(TEMPLATES, "\"templates\": [{\"unit\": \"plan\", \"digest\": \"t\"}]")),
                    refusal("instance unit file neither string nor null", RefusalRule.INSTANCE_HEADER, 2,
                            withInputs(TEMPLATES, "\"templates\": [{\"unit\": \"plan\", \"digest\": \"t\", "
                                    + "\"origin\": \"project\", \"file\": 1}]")),
                    refusal("instance unit member twice", RefusalRule.INSTANCE_HEADER, 2,
                            withInputs(TEMPLATES, "\"templates\": [{\"unit\": \"plan\", \"unit\": \"other\"}]")),
                    refusal("instance composition rules not an object", RefusalRule.INSTANCE_HEADER, 2,
                            withInputs(COMPOSITION_RULES, "\"composition_rules\": \"r\"")),
                    refusal("instance composition rules without digest", RefusalRule.INSTANCE_HEADER, 2,
                            withInputs(COMPOSITION_RULES, "\"composition_rules\": {\"revision\": \"r\"}")),
                    refusal("instance nested member twice in an uninterpreted member of the root",
                            RefusalRule.INSTANCE_HEADER, 2,
                            withHeaderMembers(INSTANCE_MEMBERS + ", \"extra\": {\"a\": 1, \"a\": 2}")),
                    refusal("instance nested member twice in an uninterpreted member of the inputs",
                            RefusalRule.INSTANCE_HEADER, 2,
                            withInputs(TEMPLATES, TEMPLATES + ", \"extra\": [{\"a\": 1, \"a\": 2}]")),
                    refusal("instance nested member twice in an uninterpreted member of a unit reference",
                            RefusalRule.INSTANCE_HEADER, 2,
                            withInputs(TEMPLATES, "\"templates\": [{\"unit\": \"plan\", \"digest\": \"t\", "
                                    + "\"origin\": \"project\", \"extra\": {\"deep\": {\"a\": 1, \"a\": 2}}}]")),
                    refusal("scope missing at the end of the unit", RefusalRule.MISSING_SCOPE, 1, unit(HEADER)),
                    refusal("unknown scope", RefusalRule.STRUCTURE, 2, unit(HEADER, "scope team")),
                    refusal("bare scope", RefusalRule.STRUCTURE, 2, unit(HEADER, "scope")),
                    refusal("token after the scope", RefusalRule.STRUCTURE, 2, unit(HEADER, "scope plan extra")));
        }

        @Test
        @DisplayName("refuses a body param naming the frontmatter keys that replace it")
        void bodyParamNamesTheFrontmatter() {
            var diagnostic = refuse("inline.pmwf", withHeaderLines("subworkflow", "param mode : int"));

            assertAll(
                    () -> assertEquals(RefusalRule.STRUCTURE, diagnostic.rule(),
                            "a body param is a STRUCTURE refusal"),
                    () -> assertEquals(FRONTMATTER_LINES + 3, diagnostic.line(),
                            "the refusal is at the param's line"),
                    () -> assertTrue(diagnostic.message().contains("input"),
                            "the refusal names the input key"),
                    () -> assertTrue(diagnostic.message().contains("frontmatter"),
                            "the refusal names the frontmatter"));
        }

        @Test
        @DisplayName("refuses derived_from zero on a project unit with the zero check")
        void derivedFromZero() {
            var diagnostic = refuseProject("zero.pmwf", projectUnit(HEADER + " derived_from 0"));

            assertAll(
                    () -> assertEquals(RefusalRule.STRUCTURE, diagnostic.rule(),
                            "the zero derives reports a structure refusal"),
                    () -> assertEquals(FRONTMATTER_LINES + 1, diagnostic.line(),
                            "the refusal names the derived_from line"),
                    () -> assertEquals("expected a positive integer but found '0'", diagnostic.message(),
                            "the refusal names the zero"));
        }

        @Test
        @DisplayName("refuses derived_from on a default unit, which derives from nothing")
        void derivedFromOnDefaultUnit() {
            var diagnostic = refuse("default.pmwf", unit(HEADER + " derived_from 2"));

            assertAll(
                    () -> assertEquals(RefusalRule.STRUCTURE, diagnostic.rule(),
                            "a derived_from on a default unit is refused"),
                    () -> assertEquals(FRONTMATTER_LINES + 1, diagnostic.line(),
                            "the refusal names the derived_from line"),
                    () -> assertEquals("'derived_from' is admitted only in a project unit, but 'demo' is parsed as "
                            + "a default unit", diagnostic.message(), "the refusal names the unit origin"));
        }

        static Stream<Arguments> declarationRefusals() {
            return Stream.of(
                    refusal("a body param in a sub-workflow", RefusalRule.STRUCTURE, 3,
                            withHeaderLines("subworkflow", "param mode : int")),
                    refusal("a body param outside a sub-workflow", RefusalRule.STRUCTURE, 3,
                            withHeaderLines("plan", "param mode : int")),
                    refusal("result without schema", RefusalRule.STRUCTURE, 3,
                            withHeaderLines("subworkflow", "result text")),
                    refusal("result schema name is an enum value", RefusalRule.STRUCTURE, 3,
                            withHeaderLines("subworkflow", "result schema[Result]")),
                    refusal("token after the result", RefusalRule.STRUCTURE, 3,
                            withHeaderLines("subworkflow", "result schema[result-record] extra")),
                    refusal("declare name is reserved", RefusalRule.RESERVED_KEYWORD, 3,
                            withHeaderLines("plan", "declare text = 1")),
                    refusal("declare without equals sign", RefusalRule.STRUCTURE, 3,
                            withHeaderLines("plan", "declare rounds 1")),
                    refusal("declare value is punctuation", RefusalRule.STRUCTURE, 3,
                            withHeaderLines("plan", "declare rounds = (")),
                    refusal("declare value is negative", RefusalRule.STRUCTURE, 3,
                            withHeaderLines("plan", "declare rounds = -1")),
                    refusal("declare list without comma", RefusalRule.STRUCTURE, 3,
                            withHeaderLines("plan", "declare modes = [a b]")),
                    refusal("declare list not closed", RefusalRule.STRUCTURE, 3,
                            withHeaderLines("plan", "declare modes = [a, b")),
                    refusal("declare empty list not closed", RefusalRule.STRUCTURE, 3,
                            withHeaderLines("plan", "declare modes = [")),
                    refusal("declare list with a trailing comma", RefusalRule.STRUCTURE, 3,
                            withHeaderLines("plan", "declare modes = [a,]")),
                    refusal("declare list of a comma alone", RefusalRule.STRUCTURE, 3,
                            withHeaderLines("plan", "declare modes = [,]")),
                    refusal("token after declare", RefusalRule.STRUCTURE, 3,
                            withHeaderLines("plan", "declare rounds = 1 2")),
                    refusal("unknown decision kind", RefusalRule.STRUCTURE, 3,
                            withHeaderLines("entity", "decide budget -> ask")),
                    refusal("decision kind is an enum value", RefusalRule.STRUCTURE, 3,
                            withHeaderLines("entity", "decide Approach -> ask")),
                    refusal("decide without arrow", RefusalRule.STRUCTURE, 3,
                            withHeaderLines("entity", "decide approach ask")),
                    refusal("unknown decision mode", RefusalRule.STRUCTURE, 3,
                            withHeaderLines("entity", "decide approach -> vote")),
                    refusal("quorum without comma", RefusalRule.STRUCTURE, 3,
                            withHeaderLines("entity", "decide approach -> quorum(architect 60)")),
                    refusal("quorum role is reserved", RefusalRule.RESERVED_KEYWORD, 3,
                            withHeaderLines("entity", "decide approach -> quorum(role, 60)")),
                    refusal("quorum score zero", RefusalRule.STRUCTURE, 3,
                            withHeaderLines("entity", "decide approach -> quorum(architect, 0)")),
                    refusal("quorum without score", RefusalRule.STRUCTURE, 3,
                            withHeaderLines("entity", "decide approach -> quorum(architect, reviewer)")),
                    refusal("quorum not closed", RefusalRule.STRUCTURE, 3,
                            withHeaderLines("entity", "decide approach -> quorum(architect, 60")),
                    refusal("neither start nor entry binding", RefusalRule.STRUCTURE, 3,
                            unit(HEADER, "scope plan", "state demo.end terminal done success")),
                    refusal("bare start", RefusalRule.STRUCTURE, 3, unit(HEADER, "scope plan", "start")),
                    refusal("unit ends after start", RefusalRule.STRUCTURE, 3,
                            unit(HEADER, "scope plan", "start demo.end")),
                    refusal("migrate without arrow", RefusalRule.STRUCTURE, 4, unit(HEADER, "scope plan",
                            "start demo.end", "migrate demo.old demo.end", "state demo.end terminal done success")),
                    refusal("entry binding after start", RefusalRule.STRUCTURE, 4, unit(HEADER, "scope subworkflow",
                            "start demo.end", "entry main -> demo.end", "state demo.end terminal done success")),
                    refusal("start after an entry binding", RefusalRule.STRUCTURE, 4, unit(HEADER,
                            "scope subworkflow", "entry main -> demo.end", "start demo.end",
                            "state demo.end terminal done success")),
                    refusal("entry bound twice", RefusalRule.DUPLICATE_ID, 4, unit(HEADER, "scope subworkflow",
                            "entry main -> demo.end", "entry main -> demo.other",
                            "state demo.end terminal done success")),
                    refusal("bare entry binding", RefusalRule.STRUCTURE, 3, unit(HEADER, "scope subworkflow",
                            "entry")),
                    refusal("entry name is an enum value", RefusalRule.STRUCTURE, 3, unit(HEADER,
                            "scope subworkflow", "entry Main -> demo.end")),
                    refusal("entry binding without arrow", RefusalRule.STRUCTURE, 3, unit(HEADER,
                            "scope subworkflow", "entry main demo.end")),
                    refusal("token after the entry binding", RefusalRule.STRUCTURE, 3, unit(HEADER,
                            "scope subworkflow", "entry main -> demo.end extra")));
        }

        static Stream<Arguments> stateRefusals() {
            return Stream.of(
                    refusal("bare state", RefusalRule.STRUCTURE, 4, withStates("state")),
                    refusal("state segment is reserved", RefusalRule.RESERVED_KEYWORD, 4,
                            withStates("state demo.state terminal done success")),
                    refusal("terminal without class", RefusalRule.STRUCTURE, 4,
                            withStates("state demo.begin terminal done")),
                    refusal("unknown outcome class", RefusalRule.STRUCTURE, 4,
                            withStates("state demo.begin terminal done great")),
                    refusal("outcome class is an enum value", RefusalRule.STRUCTURE, 4,
                            withStates("state demo.begin terminal done Success")),
                    refusal("state without body", RefusalRule.STRUCTURE, 5,
                            withStates("state demo.begin terminal done success", "auto demo.run")),
                    refusal("body keyword is an enum value", RefusalRule.STRUCTURE, 5,
                            withStates("state demo.begin terminal done success", "Auto demo.run")),
                    refusal("bare skill path", RefusalRule.STRUCTURE, 5,
                            withStates("state demo.begin terminal done success", "skill pm")),
                    refusal("skill path outside pm", RefusalRule.STRUCTURE, 5,
                            withStates("state demo.begin terminal done success", "skill tools/x")),
                    refusal("skill segment is an enum value", RefusalRule.STRUCTURE, 5,
                            withStates("state demo.begin terminal done success", "skill pm/Plan")),
                    refusal("facts without primitive", RefusalRule.STRUCTURE, 5,
                            withStates("state demo.begin terminal done success", "facts demo")),
                    refusal("body missing at the end of the unit", RefusalRule.STRUCTURE, 4,
                            withStates("state demo.begin")),
                    refusal("unknown body", RefusalRule.STRUCTURE, 5,
                            withStates("state demo.begin", "wait demo.run")),
                    refusal("terminal state followed by a body", RefusalRule.STRUCTURE, 5,
                            withStates("state demo.end terminal done success", "auto demo.run")),
                    refusal("token after auto", RefusalRule.STRUCTURE, 5, unitWithBody("plan", "auto demo.run extra")),
                    refusal("transitions missing at the end of the unit", RefusalRule.STRUCTURE, 5,
                            unitWithBody("plan", "auto demo.run")),
                    refusal("transition without target", RefusalRule.STRUCTURE, 6,
                            unitWithBody("plan", "auto demo.run", "done ->")),
                    refusal("token after transition", RefusalRule.STRUCTURE, 6,
                            unitWithBody("plan", "auto demo.run", "done -> demo.begin extra")),
                    refusal("outcome is an enum value", RefusalRule.STRUCTURE, 6,
                            unitWithBody("plan", "auto demo.run", "Done -> demo.begin")),
                    refusal("result guard without dot", RefusalRule.STRUCTURE, 7,
                            unitWithBody("plan", "auto demo.run", "done -> demo.begin", "guard result")),
                    refusal("result guard on another record", RefusalRule.STRUCTURE, 7,
                            unitWithBody("plan", "auto demo.run", "done -> demo.begin", "guard not outcome.ok")),
                    refusal("result field is an enum value", RefusalRule.STRUCTURE, 7,
                            unitWithBody("plan", "auto demo.run", "done -> demo.begin", "guard result.Ok")),
                    refusal("token after result guard", RefusalRule.STRUCTURE, 7,
                            unitWithBody("plan", "auto demo.run", "done -> demo.begin", "guard result.ok extra")),
                    refusal("completes without colon", RefusalRule.STRUCTURE, 7,
                            unitWithBody("plan", "auto demo.run", "done -> demo.begin", "completes init as done")),
                    refusal("completes step segment is an enum value", RefusalRule.STRUCTURE, 7,
                            unitWithBody("plan", "auto demo.run", "done -> demo.begin", "completes Init:x as done")),
                    refusal("completes without as", RefusalRule.STRUCTURE, 7,
                            unitWithBody("plan", "auto demo.run", "done -> demo.begin", "completes init:x done")),
                    refusal("unknown step completion", RefusalRule.STRUCTURE, 7,
                            unitWithBody("plan", "auto demo.run", "done -> demo.begin", "completes init:x as finished")),
                    refusal("step completion is an enum value", RefusalRule.STRUCTURE, 7,
                            unitWithBody("plan", "auto demo.run", "done -> demo.begin", "completes init:x as Done")),
                    refusal("bare job", RefusalRule.STRUCTURE, 5, unitWithBody("plan", "job")),
                    refusal("bare model job", RefusalRule.STRUCTURE, 5, unitWithBody("plan", "job llm")),
                    refusal("llm as the domain of a primitive", RefusalRule.RESERVED_KEYWORD, 5,
                            unitWithBody("plan", "job llm.run", "done -> demo.begin")),
                    refusal("entity kind is reserved", RefusalRule.RESERVED_KEYWORD, 5,
                            unitWithBody("plan", "job llm role role writer")),
                    refusal("model job without role", RefusalRule.STRUCTURE, 5,
                            unitWithBody("plan", "job llm task writer")),
                    refusal("model job role is reserved", RefusalRule.RESERVED_KEYWORD, 5,
                            unitWithBody("plan", "job llm task role link")),
                    refusal("role each without primitive", RefusalRule.STRUCTURE, 5,
                            unitWithBody("plan", "job llm task role each")),
                    refusal("token after model job", RefusalRule.STRUCTURE, 5,
                            unitWithBody("plan", "job llm task role writer extra")),
                    refusal("consult without role", RefusalRule.STRUCTURE, 6,
                            unitWithBody("plan", "job llm task role writer", "consult reviewer")),
                    refusal("consult role is reserved", RefusalRule.RESERVED_KEYWORD, 6,
                            unitWithBody("plan", "job llm task role writer", "consult role job")),
                    refusal("token after composite job", RefusalRule.STRUCTURE, 5,
                            unitWithBody("plan", "composite_job demo.all extra")),
                    refusal("call binding twice", RefusalRule.DUPLICATE_ID, 5,
                            unitWithBody("plan", "call demo.sub(mode = a, mode = b)", "done -> demo.begin")),
                    refusal("call binding without equals sign", RefusalRule.STRUCTURE, 5,
                            unitWithBody("plan", "call demo.sub(mode a)")),
                    refusal("call bindings not closed", RefusalRule.STRUCTURE, 5,
                            unitWithBody("plan", "call demo.sub(mode = a")),
                    refusal("call binding name is reserved", RefusalRule.RESERVED_KEYWORD, 5,
                            unitWithBody("plan", "call demo.sub(text = a)")),
                    refusal("call with a bare argument", RefusalRule.STRUCTURE, 5,
                            unitWithBody("plan", "call demo.sub mode")),
                    refusal("unknown question class", RefusalRule.STRUCTURE, 5, unitWithBody("plan", "question later")),
                    refusal("question class is an enum value", RefusalRule.STRUCTURE, 5,
                            unitWithBody("plan", "question Review")),
                    refusal("token after question", RefusalRule.STRUCTURE, 5,
                            unitWithBody("plan", "question review extra")),
                    refusal("question without transitions", RefusalRule.STRUCTURE, 6,
                            unitWithBody("plan", "question review", "link next go ()")));
        }

        static Stream<Arguments> linkRefusals() {
            return Stream.of(
                    refusal("unknown relation", RefusalRule.STRUCTURE, 5, unitWithBody("workspace", "link jump go ()")),
                    refusal("relation is an enum value", RefusalRule.STRUCTURE, 5,
                            unitWithBody("workspace", "link Next go ()")),
                    refusal("action is no identifier", RefusalRule.STRUCTURE, 5,
                            unitWithBody("workspace", "link next 7 ()")),
                    refusal("entity placeholder is an enum value", RefusalRule.STRUCTURE, 5,
                            unitWithBody("workspace", "link next go:<Entity> ()")),
                    refusal("entity placeholder not closed", RefusalRule.STRUCTURE, 5,
                            unitWithBody("workspace", "link next go:<entity ()")),
                    refusal("link id suffix is no identifier", RefusalRule.STRUCTURE, 5,
                            unitWithBody("workspace", "link next go:7 ()")),
                    refusal("unknown link form", RefusalRule.STRUCTURE, 5,
                            unitWithBody("workspace", "link next go [wait] ()")),
                    refusal("link form not closed", RefusalRule.STRUCTURE, 5,
                            unitWithBody("workspace", "link next go [submit ()")),
                    refusal("link without parameter list", RefusalRule.STRUCTURE, 5,
                            unitWithBody("workspace", "link next go")),
                    refusal("link parameter twice", RefusalRule.DUPLICATE_ID, 5, withLinkParams("a: int, a: text")),
                    refusal("link parameters not closed", RefusalRule.STRUCTURE, 5,
                            unitWithBody("workspace", "link next go (a: int")),
                    refusal("token after link", RefusalRule.STRUCTURE, 5,
                            unitWithBody("workspace", "link next go () extra")),
                    refusal("link without action", RefusalRule.STRUCTURE, 6,
                            unitWithBody("workspace", "link next go ()", "done -> demo.begin")),
                    refusal("action without primitive", RefusalRule.STRUCTURE, 6,
                            unitWithBody("workspace", "link next go ()", "do demo")),
                    refusal("token after action", RefusalRule.STRUCTURE, 6,
                            unitWithBody("workspace", "link next go ()", "do demo.go extra")),
                    refusal("link without transitions", RefusalRule.STRUCTURE, 6,
                            unitWithBody("workspace", "link next go ()", "do demo.go")),
                    refusal("list of a list", RefusalRule.STRUCTURE, 5, withLinkParams("a: list<list<int>>")),
                    refusal("list not closed", RefusalRule.STRUCTURE, 5, withLinkParams("a: list<int")),
                    refusal("range without upper bound", RefusalRule.STRUCTURE, 5, withLinkParams("a: text[1..]")),
                    refusal("range without dots", RefusalRule.STRUCTURE, 5, withLinkParams("a: int[1 5]")),
                    refusal("range with zero upper bound", RefusalRule.STRUCTURE, 5, withLinkParams("a: int[0..0]")),
                    refusal("range not closed", RefusalRule.STRUCTURE, 5, withLinkParams("a: int[1..5 b: int")),
                    refusal("empty enum", RefusalRule.STRUCTURE, 5, withLinkParams("a: enum[]")),
                    refusal("enum not closed", RefusalRule.STRUCTURE, 5, withLinkParams("a: enum[x|y")),
                    refusal("schema not closed", RefusalRule.STRUCTURE, 5, withLinkParams("a: schema[x")),
                    refusal("schema without bracket", RefusalRule.STRUCTURE, 5, withLinkParams("a: schema x")),
                    refusal("link parameter without colon", RefusalRule.STRUCTURE, 5, withLinkParams("a int")),
                    refusal("type is an enum value", RefusalRule.STRUCTURE, 5, withLinkParams("a: Text")),
                    refusal("link parameter name is reserved", RefusalRule.RESERVED_KEYWORD, 5,
                            withLinkParams("list: int")),
                    refusal("bare guard", RefusalRule.STRUCTURE, 6, withLinkGuard("guard")),
                    refusal("unknown guard", RefusalRule.STRUCTURE, 6, withLinkGuard("guard ready")),
                    refusal("predicate without colon", RefusalRule.STRUCTURE, 6,
                            withLinkGuard("guard predicate demo.ready")),
                    refusal("predicate primitive is reserved", RefusalRule.RESERVED_KEYWORD, 6,
                            withLinkGuard("guard predicate:demo.link")),
                    refusal("two guards without operator", RefusalRule.STRUCTURE, 6,
                            withLinkGuard("guard in_worktree has_open_findings")),
                    refusal("dangling and", RefusalRule.STRUCTURE, 6, withLinkGuard("guard in_worktree and")),
                    refusal("empty parentheses", RefusalRule.STRUCTURE, 6, withLinkGuard("guard ( )")),
                    refusal("guard nested beyond the bound", RefusalRule.STRUCTURE, 6,
                            withLinkGuard("guard " + "(".repeat(33) + "in_worktree" + ")".repeat(33))),
                    refusal("configuration keys not bracketed", RefusalRule.STRUCTURE, 7,
                            withLinkGuard("guard in_worktree", "depends_on_config project.mode")),
                    refusal("configuration keys not closed", RefusalRule.STRUCTURE, 7,
                            withLinkGuard("guard in_worktree", "depends_on_config [project.mode")),
                    refusal("configuration key segment is reserved", RefusalRule.RESERVED_KEYWORD, 7,
                            withLinkGuard("guard in_worktree", "depends_on_config [project.state]")),
                    refusal("configuration key first segment is reserved", RefusalRule.RESERVED_KEYWORD, 7,
                            withLinkGuard("guard in_worktree", "depends_on_config [do.mode]")),
                    refusal("token after configuration keys", RefusalRule.STRUCTURE, 7,
                            withLinkGuard("guard in_worktree", "depends_on_config [project.mode=strict] extra")),
                    refusal("configuration key without a value", RefusalRule.STRUCTURE, 7,
                            withLinkGuard("guard in_worktree", "depends_on_config [project.mode]")),
                    refusal("configuration value missing behind the sign", RefusalRule.STRUCTURE, 7,
                            withLinkGuard("guard in_worktree", "depends_on_config [project.mode=]")),
                    refusal("configuration value is no enum value", RefusalRule.STRUCTURE, 7,
                            withLinkGuard("guard in_worktree", "depends_on_config [project.mode=3]")),
                    refusal("second configuration key without a value", RefusalRule.STRUCTURE, 7,
                            withLinkGuard("guard in_worktree",
                                    "depends_on_config [project.mode=strict, project.kind]")),
                    refusal("configuration key named twice", RefusalRule.STRUCTURE, 7,
                            withLinkGuard("guard in_worktree",
                                    "depends_on_config [project.mode=strict, project.mode=lenient]")));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource({"headerRefusals", "declarationRefusals", "stateRefusals", "linkRefusals"})
        @DisplayName("refuses the unit with the rule and line of its first violation")
        void refuses(String name, RefusalRule rule, int line, String source) {
            var diagnostic = refuse("inline.pmwf", source);

            assertAll(
                    () -> assertEquals(rule, diagnostic.rule(), "the refusal is under the case's rule"),
                    () -> assertEquals("inline.pmwf", diagnostic.resourceName(), "the refusal names the inline unit"),
                    () -> assertEquals(line, diagnostic.line(), "the refusal is at the case's line"),
                    () -> assertTrue(diagnostic.column() >= 1, "the refusal names no column below one"),
                    () -> assertFalse(diagnostic.message().isBlank(), "the refusal states its reason"));
        }
    }

    @Nested
    @DisplayName("Columns and messages")
    class ColumnsAndMessages {

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = ';', textBlock = """
                depends_on_config [project.mode];the configuration key 'project.mode' names no value
                depends_on_config [project.mode=strict, project.kind];the configuration key 'project.kind' names no value
                depends_on_config [project.mode=strict, project.mode=lenient];the configuration key 'project.mode' is named twice
                """)
        @DisplayName("names the key of a depends_on_config clause that has no value or stands twice")
        void configClauseNamesItsKey(String clause, String fragment) {
            var diagnostic = refuse("inline.pmwf", withLinkGuard("guard in_worktree", clause));

            assertAll(
                    () -> assertEquals(RefusalRule.STRUCTURE, diagnostic.rule(), "the clause is refused as structure"),
                    () -> assertEquals(FRONTMATTER_LINES + 7, diagnostic.line(),
                            "the refusal is at the line of the clause"),
                    () -> assertTrue(diagnostic.message().contains(fragment), "the refusal names the key at fault"));
        }

        @Test
        @DisplayName("refuses an empty source as a missing frontmatter, at line 1, column 1")
        void emptySource() {
            var diagnostic = refuse("empty.pmwf", "");

            assertAll(
                    () -> assertEquals(RefusalRule.FRONTMATTER, diagnostic.rule(),
                            "an empty source is refused as a frontmatter"),
                    () -> assertEquals(1, diagnostic.line(), "the empty source is refused at line one"),
                    () -> assertEquals(1, diagnostic.column(), "the empty source is refused at column one"));
        }

        @Test
        @DisplayName("refuses a unit without its frontmatter before reading its body, at line 1, column 1")
        void unitWithoutFrontmatter() {
            var diagnostic = refuse("bare.pmwf", lines(HEADER, "scope plan", "start demo.end",
                    "state demo.end terminal done success"));

            assertAll(
                    () -> assertEquals(RefusalRule.FRONTMATTER, diagnostic.rule(),
                            "a unit without frontmatter is refused"),
                    () -> assertEquals("bare.pmwf", diagnostic.resourceName(),
                            "the refusal names the unit without frontmatter"),
                    () -> assertEquals(1, diagnostic.line(), "the body is never read, at line one"),
                    () -> assertEquals(1, diagnostic.column(), "the body is never read, at column one"));
        }

        @Test
        @DisplayName("points an empty body at the first line after the frontmatter, column 1")
        void emptyBody() {
            var diagnostic = refuse("empty.pmwf", unit());

            assertAll(
                    () -> assertEquals(RefusalRule.STRUCTURE, diagnostic.rule(),
                            "an empty body is refused as a structure"),
                    () -> assertEquals(FRONTMATTER_LINES + 1, diagnostic.line(),
                            "the refusal points at the first body line"),
                    () -> assertEquals(1, diagnostic.column(),
                            "the first body line is refused at column one"));
        }

        @Test
        @DisplayName("points a refusal at the end of the unit just after its last token")
        void endOfUnit() {
            var diagnostic = refuse("short.pmwf", unit(HEADER));

            assertAll(
                    () -> assertEquals(RefusalRule.MISSING_SCOPE, diagnostic.rule(),
                            "a unit that ends after its header names no scope"),
                    () -> assertEquals(33, diagnostic.column(), "the refusal points just past the header"));
        }

        @Test
        @DisplayName("points a refusal at the end of a line just after its last token")
        void endOfLine() {
            var diagnostic = refuse("short.pmwf", unitWithBody("plan", "auto demo.run", "done ->"));

            assertEquals(8, diagnostic.column(), "the refusal points just past the arrow");
        }

        @Test
        @DisplayName("points a duplicate link parameter at its second name")
        void duplicateLinkParameter() {
            var diagnostic = refuse("dup.pmwf", withLinkParams("a: int, a: text"));

            assertAll(
                    () -> assertEquals(23, diagnostic.column(), "the duplicate parameter is refused at its name"),
                    () -> assertTrue(diagnostic.message().contains("'a'"), "the refusal names the duplicate 'a'"));
        }

        static Stream<Arguments> duplicateEnumValues() {
            var declare = "declare modes = [a, b, a]";
            var call = "call demo.sub(modes = [x, y, x])";
            return Stream.of(
                    Arguments.of("declare line", withHeaderLines("plan", declare), FRONTMATTER_LINES + 3,
                            declare.lastIndexOf("a]") + 1, "a"),
                    Arguments.of("call binding", unitWithBody("plan", call, "done -> demo.begin"),
                            FRONTMATTER_LINES + 5, call.lastIndexOf("x]") + 1, "x"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("duplicateEnumValues")
        @DisplayName("refuses an enum value repeated in a list or an enum type as a duplicate, at the repetition")
        void duplicateEnumValue(String name, String source, int line, int column, String value) {
            var diagnostic = refuse("enum.pmwf", source);

            assertAll(
                    () -> assertEquals(RefusalRule.DUPLICATE_ID, diagnostic.rule(),
                            "a repeated value is a DUPLICATE_ID refusal"),
                    () -> assertEquals(line, diagnostic.line(), "the refusal is at the repetition's line"),
                    () -> assertEquals(column, diagnostic.column(), "the refusal is at the repetition's column"),
                    () -> assertTrue(diagnostic.message().contains("'" + value + "'"),
                            "the refusal names the repeated value"));
        }

        @Test
        @DisplayName("lists the keywords of a scope, read off the enumeration, when it refuses an unknown one")
        void scopeKeywordMessage() {
            var diagnostic = refuse("scope.pmwf", unit(HEADER, "scope team"));

            assertEquals("expected a scope (plan, epic, workspace, machine, entity or subworkflow) but found 'team'",
                    diagnostic.message(), "the refusal lists the scope keywords");
        }

        @Test
        @DisplayName("points a member named twice in the instance header at the second name, inside the JSON")
        void instanceDuplicateColumn() {
            var instanceLine = "instance {" + INSTANCE_MEMBERS + ", \"event\": \"again\"}";

            var diagnostic = refuse("dup.pmwf", withInstance(instanceLine));

            assertAll(
                    () -> assertEquals(RefusalRule.INSTANCE_HEADER, diagnostic.rule(),
                            "a repeated member is refused in the instance header"),
                    () -> assertEquals(instanceLine.lastIndexOf("\"event\"") + 1, diagnostic.column(),
                            "the refusal points at the second name"),
                    () -> assertEquals("member 'event' of the instance header twice", diagnostic.message(),
                            "the refusal names the member it repeats"));
        }

        @Test
        @DisplayName("points a mistyped member of the instance header at its value, inside the JSON")
        void instanceMistypedColumn() {
            var instanceLine = "instance {" + INSTANCE_MEMBERS.replace("\"version\": 1", "\"version\": \"1\"") + "}";

            var diagnostic = refuse("type.pmwf", withInstance(instanceLine));

            assertEquals(instanceLine.indexOf("\"1\"") + 1, diagnostic.column(),
                    "the refusal points at the mistyped value");
        }

        @Test
        @DisplayName("points a syntax error late in the instance header into the JSON, not at its first character")
        void instanceSyntaxErrorColumn() {
            var instanceLine = "instance {" + INSTANCE_MEMBERS + ", \"extra\": }";
            var jsonColumn = "instance ".length() + 1;

            var diagnostic = refuse("syntax.pmwf", withInstance(instanceLine));

            assertAll(
                    () -> assertEquals(RefusalRule.INSTANCE_HEADER, diagnostic.rule(),
                            "a late syntax error is refused in the header"),
                    () -> assertTrue(diagnostic.column() > instanceLine.indexOf("\"extra\""),
                            "the column lies past the extra member"),
                    () -> assertTrue(diagnostic.column() > jsonColumn, "the column lies past the JSON's start"),
                    () -> assertTrue(diagnostic.column() <= instanceLine.length() + 1,
                            "the column lies within the header line"));
        }

        @Test
        @DisplayName("points a missing member of the instance header at the start of the JSON")
        void instanceMissingMemberColumn() {
            var diagnostic = refuse("missing.pmwf",
                    withHeaderMembers("\"plan_id\": \"p\", \"version\": 1, \"event\": \"plan\""));

            assertAll(
                    () -> assertEquals("member 'inputs' of the instance header is missing", diagnostic.message(),
                            "the refusal names the missing inputs member"),
                    () -> assertEquals("instance ".length() + 1, diagnostic.column(),
                            "the refusal points at the start of the JSON"));
        }

        @Test
        @DisplayName("names the reserved keyword and the position it stands in")
        void reservedKeywordMessage() {
            var diagnostic = refuse("reserved.pmwf", unitWithBody("plan", "auto demo.run", "as -> demo.begin"));

            assertAll(
                    () -> assertEquals(1, diagnostic.column(), "the reserved keyword is refused at its position"),
                    () -> assertEquals("'as' is a reserved keyword and cannot be an outcome name",
                            diagnostic.message(), "the refusal names the reserved keyword"));
        }
    }

    @Nested
    @DisplayName("Instance header reader")
    class InstanceHeaderReading {

        @Test
        @DisplayName("refuses JSON that is no object")
        void notAnObject() {
            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> InstanceHeaderReader.read("[1]"), "a JSON array is refused as no object");

            assertEquals("the instance header is not a JSON object", refusal.getMessage(),
                    "the refusal names the missing JSON object");
        }

        @Test
        @DisplayName("names the column where the line stops being JSON")
        void malformedColumn() {
            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> InstanceHeaderReader.read("{\"plan_id\": }"), "malformed JSON is refused");

            assertAll(
                    () -> assertTrue(refusal.getMessage().startsWith("the instance header is not valid JSON: "),
                            "the refusal says the header is no valid JSON"),
                    () -> assertTrue(refusal.getMessage().matches(".*\\(column \\d+\\)$"),
                            "the refusal ends with the column"));
        }

        @Test
        @DisplayName("keeps the JSON as read and ignores members it does not interpret")
        void readsHeader() {
            var json = "{\"extra\": {\"deep\": [true]}, \"plan_id\": \"p\", \"version\": 1, \"event\": \"plan\", "
                    + "\"inputs\": {\"extra\": [1], \"config_hash\": \"c\", \"templates\": [{\"unit\": \"plan\", "
                    + "\"digest\": \"t\", \"origin\": \"project\", \"extra\": null}], \"sub_units\": [], "
                    + "\"composition_rules\": {\"revision\": \"r\", \"digest\": \"d\", \"extra\": true}, "
                    + "\"plan_facts_digest\": \"f\", \"realized_footprint_digest\": \"g\"}}";

            var header = InstanceHeaderReader.read(json);
            var inputs = header.inputs();

            assertAll(
                    () -> assertEquals("p", header.planId(), "the plan id of the header is read"),
                    () -> assertEquals(1, header.version(), "the header version is read"),
                    () -> assertEquals("plan", header.event(), "the header event is read"),
                    () -> assertEquals("c", inputs.configHash(), "the config hash of the inputs is read"),
                    () -> assertEquals(
                            List.of(new InstanceInputs.UnitRef("plan", null, "t", "project")),
                            inputs.templates(), "the template reference is read"),
                    () -> assertEquals(List.of(), inputs.subUnits(), "a header without sub-units reads none"),
                    () -> assertEquals(new InstanceInputs.CompositionRules("r", "d"), inputs.compositionRules(),
                            "the composition rules are read"),
                    () -> assertEquals("f", inputs.planFactsDigest(), "the plan facts digest is read"),
                    () -> assertEquals("g", inputs.realizedFootprintDigest(), "a named footprint digest is read"),
                    () -> assertNull(inputs.providersDigest(), "an absent providers digest is read as null"),
                    () -> assertEquals(json, header.json(), "the read stops at the closing brace"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("optionalMembers")
        @DisplayName("names the optional member that is neither a string nor null, and points at its value")
        void optionalMemberMistyped(String member, String path) {
            var json = "{" + INSTANCE_MEMBERS.replace(TEMPLATES, TEMPLATES + ", \"" + member + "\": 1") + "}";

            var refusal = assertThrows(InstanceHeaderReader.HeaderRefusal.class,
                    () -> InstanceHeaderReader.read(json), "a mistyped optional member is refused");

            assertAll(
                    () -> assertEquals("member '" + path + "' of the instance header must be a string or null",
                            refusal.getMessage(), "the refusal names the mistyped member"),
                    () -> assertEquals(json.indexOf("\"" + member + "\": 1") + member.length() + 5,
                            refusal.column().orElseThrow(), "the refusal points at the mistyped value"));
        }

        static Stream<Arguments> optionalMembers() {
            return Stream.of(
                    Arguments.of("realized_footprint_digest", "inputs.realized_footprint_digest"),
                    Arguments.of("providers_digest", "inputs.providers_digest"));
        }

        // "change_type" is the member the closed inputs object no longer declares, the contract of this refusal
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"\"feature\"", "null", "1"})
        @DisplayName("reads a header that carries inputs.change_type like an uninterpreted member, and the schema "
                + "check refuses it")
        void changeTypeRefusedBySchemaCheck(String value) {
            var json = "{" + INSTANCE_MEMBERS.replace(TEMPLATES, TEMPLATES + ", \"change_type\": " + value) + "}";

            var header = InstanceHeaderReader.read(json);

            assertAll(
                    () -> assertEquals(json, header.json(), "the reader keeps the member in the JSON as read"),
                    () -> assertTrue(HeaderSchemaCheck.check(json).contains(new HeaderViolation(
                                    "/inputs/change_type", "member is not declared by the schema")),
                            "the schema check refuses the change type member"));
        }

        @Test
        @DisplayName("names the nested member a refusal lies in")
        void nestedMemberPath() {
            var json = "{" + INSTANCE_MEMBERS.replace(TEMPLATES,
                    "\"templates\": [{\"unit\": \"plan\", \"digest\": 7, \"origin\": \"project\"}]") + "}";

            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> InstanceHeaderReader.read(json), "a mistyped nested member is refused");

            assertEquals("member 'inputs.templates[0].digest' of the instance header must be a string",
                    refusal.getMessage(), "the refusal names the nested member path");
        }

        @Test
        @DisplayName("names the nested member a duplicate lies in, inside a member it does not interpret")
        void nestedDuplicatePath() {
            var json = "{" + INSTANCE_MEMBERS.replace(TEMPLATES, "\"templates\": [{\"unit\": \"plan\", "
                    + "\"digest\": \"t\", \"origin\": \"project\", \"extra\": [{\"deep\": {\"a\": 1, \"a\": 2}}]}]")
                    + "}";

            var refusal = assertThrows(InstanceHeaderReader.HeaderRefusal.class,
                    () -> InstanceHeaderReader.read(json), "a nested duplicate member is refused");

            assertAll(
                    () -> assertEquals("member 'inputs.templates[0].extra[0].deep.a' of the instance header twice",
                            refusal.getMessage(), "the refusal names the nested duplicate member"),
                    () -> assertEquals(json.lastIndexOf("\"a\"") + 1, refusal.column().orElseThrow(),
                            "the refusal points at the repeated member"));
        }
    }
}
