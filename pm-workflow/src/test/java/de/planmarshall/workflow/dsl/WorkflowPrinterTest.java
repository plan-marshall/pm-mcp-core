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

import static de.planmarshall.workflow.dsl.AstWithoutLocations.NOWHERE;
import static de.planmarshall.workflow.dsl.AstWithoutLocations.strip;
import static de.planmarshall.workflow.dsl.WorkflowParserTest.FRONTMATTER_LINES;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.ast.GuardExpr;
import de.planmarshall.workflow.ast.GuardSpec;
import de.planmarshall.workflow.ast.LinkAction;
import de.planmarshall.workflow.ast.LinkForm;
import de.planmarshall.workflow.ast.LinkRelation;
import de.planmarshall.workflow.ast.LinkSpec;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.ParamSpec;
import de.planmarshall.workflow.ast.ParamType;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.UnitFrontmatter;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.UnitType;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.ast.WorkflowScope;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The printer of the workflow language (PM-IMPL-5): every valid fixture survives the round trip parse, print, parse
 * with the same tree, source locations aside; canonical source prints to itself; guards carry exactly the parentheses
 * their precedence needs, and every link names its form.
 */
@EnableGeneratorController
@DisplayName("WorkflowPrinter")
class WorkflowPrinterTest {

    private static final GuardExpr IN_WORKTREE = new GuardExpr.InWorktree();
    private static final GuardExpr OPEN_FINDINGS = new GuardExpr.HasOpenFindings();
    private static final GuardExpr ALL_TASKS = new GuardExpr.AllTasksCompleted();

    private static final LocalDate FIXTURE_DATE = LocalDate.of(2026, 1, 15);

    private static final String THREE_ENTRIES_UNIT = "dsl/valid/three-entries-unit.pmwf";

    /**
     * The frontmatter of {@link #THREE_ENTRIES_UNIT} as the printer writes it: the fields in the order of the field
     * table, each entry and exit followed by its description, the description that holds {@code ": "} double-quoted,
     * and the entry description the fixture double-quotes plain, because a plain scalar can carry it.
     */
    private static final String THREE_ENTRIES_FRONTMATTER = """
            ---
            name: Review and repair
            description: "A sub-workflow written for the parser tests: three entries, each with its description."
            type: subworkflow
            icon: remediation.review
            entry: review
            entry_description: The change is ready for its review.
            entry: repair
            entry_description: The review rejected the change; its findings are recorded as "open".
            entry: recheck
            entry_description: The repair is done and the change is reviewed again.
            exit: done
            exit_description: The change is approved.
            exit: failed
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            signature: c2lnbmF0dXJlLW9mLXRoZS1maWxl
            ---
            workflow review.repair version 1 format 1
            """;

    /** Canonical source covering the header clauses and every state body form, as the printer writes it. */
    private static final String CANONICAL = """
            ---
            name: git.flow
            description: A unit written for the tests of pm-workflow.
            type: instance
            icon: unit.plan
            input: mode
            input_type: enum[fast|Slow]
            input: tries
            input_type: int[1..3]
            input: picks
            input_type: list<enum[a|b]>
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            ---
            workflow git.flow version 2 format 1
            instance {"plan_id": "p", "version": 1, "event": "plan", "inputs": {"config_hash": "c", \
            "templates": [{"unit": "git.flow", "digest": "t", "origin": "default"}], "sub_units": [], \
            "composition_rules": {"revision": "r", "digest": "d"}, "plan_facts_digest": "f"}}
            scope subworkflow
            result schema[flow-result]
            declare rounds = 2
            declare flavours = [Sweet, sour]
            decide interpretation -> ask
            decide approach -> quorum(architect, reviewer, 70)
            start git.work
            migrate git.old -> git.work

            state git.work
                skill pm/git/work
                facts git.read-state
                job llm change role writer each git.items ask
                consult role reviewer
                    done -> git.vote
                    lost -> git.end

            state git.vote
                job llm decision role each git.roles
                    decided -> git.build

            state git.build
                composite_job git.build-all
                    done -> git.invoke
                        completes git:build as done
                    failed -> git.end
                        completes git:build as failed

            state git.invoke
                call git.push(mode = fast, tries = 2, picks = [a, b])
                    done -> git.ask
                        guard result.pushed
                    done -> git.end
                        guard not result.pushed

            state git.ask
                question review
                    approve -> git.choose
                    revise -> git.choose

            state git.choose
                link alt pick:<entity> [submit] (note: text[1..80]?, size: int, kinds: list<schema[kind]>)
                    guard (in_worktree or has_open_findings) and not predicate:git.ready
                    depends_on_config [project.review.currency=exact_sha]
                    do git.pick
                        done -> git.end

            state git.end terminal done success
            """;

    /**
     * Canonical source in which every optional member of the tree is absent: no signature and no element description in
     * the frontmatter, no instance line, no result schema and no start line, no skill and no facts clause, a task state
     * without {@code each}, a call without an entry, a link without a guard and a transition without a result guard,
     * and a text parameter without bounds.
     */
    private static final String ABSENT_MEMBERS = """
            ---
            name: demo.absent
            description: A unit written for the tests of pm-workflow.
            type: subworkflow
            icon: workflow.default
            entry: run
            exit: done
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            ---
            workflow demo.absent version 1 format 1
            scope subworkflow
            entry run -> demo.work

            state demo.work
                job llm change role writer
                    done -> demo.invoke
                    lost -> demo.end

            state demo.invoke
                call demo.sub
                    done -> demo.links

            state demo.links
                link next go [noop] (note: text)
                    do demo.go
                        done -> demo.end

            state demo.end terminal done success
            """;

    /** A sub-workflow whose frontmatter declares what it reads and its inputs, every input sub-key in its order. */
    private static final String WITH_INPUTS = """
            ---
            name: demo.inputs
            description: A unit written for the tests of pm-workflow.
            type: subworkflow
            icon: workflow.default
            entry: run
            exit: done
            reads_config: project.review.currency
            reads_fact: push_remote
            input: push_mode
            input_type: enum[push|no_push]
            input_description: Whether the branch is pushed.
            input: attempts
            input_type: int[1..5]
            input_default: 2
            input: retries
            input_type: int[0..5]
            input_fallback: project.review.retries
            input: skip
            input_type: int[1..3]?
            input: targets
            input_type: list<enum[a|b]>
            input_default: []
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            ---
            workflow demo.inputs version 1 format 1
            scope subworkflow
            entry run -> demo.work

            state demo.work
                auto demo.go
                    done -> demo.end

            state demo.end terminal done success
            """;

    @Test
    @DisplayName("prints the reads and the inputs of the frontmatter in their order")
    void printsTheReadsAndInputs() {
        var definition = parse("demo.inputs.pmwf", WITH_INPUTS);
        var printed = WorkflowPrinter.print(definition);
        var reparsed = parse("demo.inputs.pmwf", printed);

        assertAll(
                () -> assertTrue(printed.contains("reads_config: project.review.currency"),
                        "the reads_config line is printed"),
                () -> assertTrue(printed.contains("reads_fact: push_remote"), "the reads_fact line is printed"),
                () -> assertTrue(printed.contains("input: push_mode"), "the input line is printed"),
                () -> assertTrue(printed.contains("input_type: enum[push|no_push]"),
                        "the enum input_type line is printed"),
                () -> assertTrue(printed.contains("input_description: Whether the branch is pushed."),
                        "the input_description line is printed"),
                () -> assertTrue(printed.contains("input_default: 2"), "the int input_default line is printed"),
                () -> assertTrue(printed.contains("input_fallback: project.review.retries"),
                        "the input_fallback line is printed"),
                () -> assertTrue(printed.contains("input_type: int[1..3]?"),
                        "the optional int input_type is printed"),
                () -> assertTrue(printed.contains("input_default: []"), "the empty-list input_default is printed"),
                () -> assertTrue(printed.indexOf("reads_config:") < printed.indexOf("reads_fact:"),
                        "reads_config comes before reads_fact"),
                () -> assertTrue(printed.indexOf("reads_fact:") < printed.indexOf("input: push_mode"),
                        "reads_fact comes before the inputs"),
                () -> assertTrue(printed.indexOf("input_default: 2") < printed.indexOf("modification_date:"),
                        "the inputs come before modification_date"),
                () -> assertEquals(strip(definition), strip(reparsed), "the printed source must read back"),
                () -> assertEquals(printed, WorkflowPrinter.print(reparsed), "the printer must be canonical"));
    }

    @Test
    @DisplayName("prints a non-empty enum-list default that reads back")
    void printsANonEmptyEnumListDefault() {
        var source = WITH_INPUTS.replace("input_default: []", "input_default: [a,b]");
        var definition = parse("demo.inputs.pmwf", source);
        var printed = WorkflowPrinter.print(definition);
        var reparsed = parse("demo.inputs.pmwf", printed);

        assertAll(
                () -> assertTrue(printed.contains("input_default: \"[a, b]\""),
                        "the non-empty list default prints double-quoted"),
                () -> assertEquals(parse("demo.inputs.pmwf", source), reparsed,
                        "the printed list default reads back"));
    }

    private static WorkflowDefinition parse(String resource, String source) {
        return parse(resource, source, UnitOrigin.DEFAULT);
    }

    private static WorkflowDefinition parseProject(String resource, String source) {
        return parse(resource, source, UnitOrigin.PROJECT);
    }

    private static WorkflowDefinition parse(String resource, String source, UnitOrigin origin) {
        var result = WorkflowParser.parse(resource, source, origin);
        return assertInstanceOf(ParseResult.Parsed.class, result, "the unit text follows the grammar")
                .definition();
    }

    /** A workspace unit whose only state rests on the given links. */
    private static WorkflowDefinition unitWithLinks(LinkSpec... links) {
        var frontmatter = new UnitFrontmatter(WorkflowGenerators.identifiers(3, 20).next(),
                WorkflowGenerators.identifiers(1, 40).next(), UnitType.SYSTEM,
                "workflow.default", List.of(), List.of(), FIXTURE_DATE, "0.1.0", "plan-marshall", null, NOWHERE);
        return unitWith(frontmatter, links);
    }

    /** A workspace unit with the given frontmatter whose only state rests on the given links. */
    private static WorkflowDefinition unitWith(UnitFrontmatter frontmatter, LinkSpec... links) {
        var state = new StateNode("demo.begin", null, null, null, null,
                new StateBehavior.InteractiveLinks(List.of(links)), NOWHERE);
        return new WorkflowDefinition(frontmatter, "demo", 1, WorkflowScope.WORKSPACE, null,
                null, Map.of(), Map.of(), 1, UnitOrigin.DEFAULT, Map.of(),
                "demo.begin", Map.of(), List.of(), Map.of("demo.begin", state), NOWHERE);
    }

    /** The line of the printed source that opens with the given text. */
    private static String lineStartingWith(String printed, String prefix) {
        return printed.lines().filter(line -> line.startsWith(prefix)).findFirst().orElseThrow();
    }

    private static LinkSpec link(LinkRelation rel, LinkForm form, @Nullable GuardSpec guard, ParamSpec... params) {
        return new LinkSpec(rel, "go", form, List.of(params), guard, new LinkAction.ExecutePrimitive("demo.go"),
                List.of(new OutcomeTransition("done", "demo.begin", null, List.of(), NOWHERE)), NOWHERE);
    }

    /** The printed line of the first link's guard, without its indentation. */
    private static String guardLine(String printed) {
        return printed.lines().map(String::strip).filter(line -> line.startsWith("guard ")).findFirst()
                .orElseThrow();
    }

    @Nested
    @DisplayName("Round trip")
    class RoundTrip {

        static List<String> validFixtures() {
            return DslFixtures.list(DslFixtures.VALID);
        }

        @Test
        @DisplayName("prints ask fresh as it parses it")
        void askFresh() {
            var definition = DslFixtures.parseValid("dsl/valid/ask-fresh-unit.pmwf");

            var printed = WorkflowPrinter.print(definition);
            var behaviors = definition.states().values().stream()
                    .filter(state -> state.behavior() instanceof StateBehavior.ModelJob)
                    .map(state -> ((StateBehavior.ModelJob) state.behavior()).askForm())
                    .toList();

            assertAll(
                    () -> assertEquals(List.of(StateBehavior.AskForm.ASK, StateBehavior.AskForm.ASK_FRESH), behaviors,
                            "both ask forms are printed as parsed"),
                    () -> assertTrue(printed.contains("job llm change role implementer ask fresh"),
                            "the ask form is printed in the job line"),
                    () -> assertTrue(printed.contains("job llm change role implementer ask\n"),
                            "the plain ask form is printed on its line"));
        }

        @Test
        @DisplayName("prints a depends_on_config clause of two keys back as it was read")
        void twoKeyClause() {
            var clause = "depends_on_config [project.review.currency=exact_sha, derived.push_remote=origin]";
            var parsed = DslFixtures.parseValid("dsl/valid/session-unit.pmwf");

            var printed = WorkflowPrinter.print(parsed);

            assertAll(() -> assertTrue(DslFixtures.read("dsl/valid/session-unit.pmwf").contains(clause),
                            "the fixture holds the clause of two keys"),
                    () -> assertTrue(printed.contains("        " + clause + "\n"),
                            "the printed unit holds the clause unchanged"));
        }

        @Test
        @DisplayName("runs over the seven valid fixtures")
        void fixturesPresent() {
            assertEquals(7, validFixtures().size(), "the suite lists seven valid fixtures");
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("validFixtures")
        @DisplayName("parses the printed source of every valid fixture to the tree of the fixture")
        void roundTrip(String resource) {
            var parsed = DslFixtures.parseValid(resource);

            var reparsed = parse("printed-" + resource, WorkflowPrinter.print(parsed));

            assertEquals(strip(parsed), strip(reparsed), "the reparsed tree equals the parsed tree");
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("validFixtures")
        @DisplayName("prints the reparsed tree of every valid fixture to the same source")
        void fixedPoint(String resource) {
            var printed = WorkflowPrinter.print(DslFixtures.parseValid(resource));

            var reprinted = WorkflowPrinter.print(parse("printed-" + resource, printed));

            assertEquals(printed, reprinted, "the reprinted source is the printed source");
        }

        @Test
        @DisplayName("prints canonical source to itself")
        void canonicalSource() {
            var definition = parse("canonical.pmwf", CANONICAL);

            assertEquals(CANONICAL, WorkflowPrinter.print(definition), "canonical source prints to itself");
        }

        @Test
        @DisplayName("reads every absent member as null and prints the source of absent members byte-identical")
        void absentMembers() {
            var definition = parse("absent.pmwf", ABSENT_MEMBERS);
            var work = definition.states().get("demo.work");
            var job = (StateBehavior.ModelJob) work.behavior();
            var call = (StateBehavior.SubWorkflowCall) definition.states().get("demo.invoke").behavior();
            var link = ((StateBehavior.InteractiveLinks) definition.states().get("demo.links").behavior()).links()
                    .getFirst();

            var printed = WorkflowPrinter.print(definition);

            assertAll(
                    () -> assertNull(definition.frontmatter().signature(), "the unsigned unit reads no signature"),
                    () -> assertNull(definition.frontmatter().entries().getFirst().description(),
                            "the undescribed entry reads no description"),
                    () -> assertNull(definition.instance(), "the unit without instance line reads null"),
                    () -> assertNull(definition.resultSchema(), "the unit without result reads no schema"),
                    () -> assertNull(definition.startState(), "the unit with entry lines reads no start"),
                    () -> assertNull(work.terminalOutcome(), "the task state reads no terminal outcome"),
                    () -> assertNull(work.skillPath(), "the state without skill clause reads null"),
                    () -> assertNull(work.factsPrimitiveId(), "the state without facts clause reads null"),
                    () -> assertNull(job.fanOutPrimitiveId(), "the task state without each reads null"),
                    () -> assertNull(job.rolesPrimitiveId(), "the named-role task reads no role primitive"),
                    () -> assertNull(call.entry(), "the call without entry reads a null entry"),
                    () -> assertNull(link.guard(), "the link without guard reads a null guard"),
                    () -> assertNull(link.transitions().getFirst().resultGuard(),
                            "the transition without guard reads null"),
                    () -> assertEquals(new ParamType.Text(null, null), link.freeParams().getFirst().type(),
                            "the text without range reads null bounds"),
                    () -> assertEquals(ABSENT_MEMBERS, printed, "absent members print byte-identical"),
                    () -> assertEquals(strip(definition), strip(parse("printed-absent.pmwf", printed)),
                            "the printed absent members read back equal"));
        }
    }

    @Nested
    @DisplayName("Frontmatter and entries")
    class FrontmatterAndEntries {

        @Test
        @DisplayName("prints the frontmatter of three described entries in the order of the field table, a value "
                + "double-quoted only where a plain scalar cannot carry it, and reads it back to the same tree")
        void frontmatterInFieldTableOrder() {
            var definition = DslFixtures.parseValid(THREE_ENTRIES_UNIT);

            var printed = WorkflowPrinter.print(definition);

            assertAll(
                    () -> assertTrue(printed.startsWith(THREE_ENTRIES_FRONTMATTER),
                            "the frontmatter is printed in field order"),
                    () -> assertEquals(strip(definition), strip(parse("printed-three-entries.pmwf", printed)),
                            "the three entries read back to the same tree"));
        }

        @Test
        @DisplayName("prints the entry bindings in source order in place of the start line, and a call's entry")
        void entryBindingsAndCallEntry() {
            var printed = WorkflowPrinter.print(DslFixtures.parseValid(THREE_ENTRIES_UNIT));

            assertAll(
                    () -> assertTrue(printed.contains("""

                            scope subworkflow
                            entry review -> review.check
                            entry repair -> review.fix
                            entry recheck -> review.check

                            state\s"""), "the entry bindings follow the scope line"),
                    () -> assertTrue(printed.lines().noneMatch(line -> line.startsWith("start ")),
                            "no start line is printed beside the entries"),
                    () -> assertTrue(printed.contains("    call git.commit_and_push entry stage(push = enabled)\n"),
                            "the call prints the entry it enters"));
        }

        @Test
        @DisplayName("escapes a quote and a backslash in a double-quoted value and quotes a value that opens with an "
                + "indicator, and reads both back")
        void quotedValues() {
            var frontmatter = new UnitFrontmatter("-leading dash", "Says: \"quoted\" and a \\ backslash.",
                    UnitType.SYSTEM, "workflow.default", List.of(), List.of(), FIXTURE_DATE, "0.1.0", "plan-marshall",
                    "sig-1", NOWHERE);
            var definition = unitWith(frontmatter, link(LinkRelation.NEXT, LinkForm.NOOP, null));

            var printed = WorkflowPrinter.print(definition);

            assertAll(
                    () -> assertEquals("name: \"-leading dash\"", lineStartingWith(printed, "name: "),
                            "a leading dash is double-quoted"),
                    () -> assertEquals("description: \"Says: \\\"quoted\\\" and a \\\\ backslash.\"",
                            lineStartingWith(printed, "description: "),
                            "a quote and a backslash are escaped"),
                    () -> assertEquals("signature: sig-1", lineStartingWith(printed, "signature: "),
                            "the signature is printed verbatim"),
                    () -> assertEquals(strip(definition), strip(parse("quoted.pmwf", printed)),
                            "the quoted values read back unchanged"));
        }

        static Stream<String> valuesPlainRefuses() {
            var indicators = UnitFrontmatterReader.INDICATORS.chars().mapToObj(character ->
                    (char) character + "value");
            return Stream.concat(indicators, Stream.of("a: b", "a #b", " leading", "trailing "));
        }

        @ParameterizedTest(name = "[{0}]")
        @MethodSource("valuesPlainRefuses")
        @DisplayName("quotes every value the reader's isPlain refuses and reads it back unchanged, so the printer "
                + "never emits a value the reader refuses")
        void quotesEveryValuePlainRefuses(String value) {
            var frontmatter = new UnitFrontmatter(WorkflowGenerators.identifiers(3, 20).next(), value, UnitType.SYSTEM,
                    "workflow.default", List.of(),
                    List.of(), FIXTURE_DATE, "0.1.0", "plan-marshall", null, NOWHERE);
            var definition = unitWith(frontmatter, link(LinkRelation.NEXT, LinkForm.NOOP, null));

            var printed = WorkflowPrinter.print(definition);
            var reparsed = parse("quoted-value.pmwf", printed);

            assertAll(
                    () -> assertFalse(UnitFrontmatterReader.isPlain(value), "isPlain refuses the case's value"),
                    () -> assertTrue(printed.contains("description: \""), "the description is double-quoted"),
                    () -> assertEquals(value, reparsed.frontmatter().description(),
                            "the value reads back unchanged"));
        }
    }

    @Nested
    @DisplayName("Guard precedence")
    class GuardPrecedence {

        static Stream<Arguments> guards() {
            return Stream.of(
                    Arguments.of(new GuardExpr.Or(IN_WORKTREE, new GuardExpr.And(OPEN_FINDINGS,
                                    new GuardExpr.Not(ALL_TASKS))),
                            "in_worktree or has_open_findings and not all_tasks_completed"),
                    Arguments.of(new GuardExpr.And(new GuardExpr.Or(IN_WORKTREE, OPEN_FINDINGS), ALL_TASKS),
                            "(in_worktree or has_open_findings) and all_tasks_completed"),
                    Arguments.of(new GuardExpr.Or(new GuardExpr.Or(IN_WORKTREE, OPEN_FINDINGS), ALL_TASKS),
                            "in_worktree or has_open_findings or all_tasks_completed"),
                    Arguments.of(new GuardExpr.Or(IN_WORKTREE, new GuardExpr.Or(OPEN_FINDINGS, ALL_TASKS)),
                            "in_worktree or (has_open_findings or all_tasks_completed)"),
                    Arguments.of(new GuardExpr.And(new GuardExpr.And(IN_WORKTREE, OPEN_FINDINGS), ALL_TASKS),
                            "in_worktree and has_open_findings and all_tasks_completed"),
                    Arguments.of(new GuardExpr.And(IN_WORKTREE, new GuardExpr.And(OPEN_FINDINGS, ALL_TASKS)),
                            "in_worktree and (has_open_findings and all_tasks_completed)"),
                    Arguments.of(new GuardExpr.Not(new GuardExpr.Not(IN_WORKTREE)), "not (not in_worktree)"),
                    Arguments.of(new GuardExpr.Not(new GuardExpr.And(IN_WORKTREE, OPEN_FINDINGS)),
                            "not (in_worktree and has_open_findings)"),
                    Arguments.of(new GuardExpr.Not(new GuardExpr.Or(IN_WORKTREE, OPEN_FINDINGS)),
                            "not (in_worktree or has_open_findings)"),
                    Arguments.of(new GuardExpr.Not(new GuardExpr.CustomPredicate("demo.ready")),
                            "not predicate:demo.ready"),
                    Arguments.of(new GuardExpr.And(new GuardExpr.Not(IN_WORKTREE),
                                    new GuardExpr.Or(OPEN_FINDINGS, ALL_TASKS)),
                            "not in_worktree and (has_open_findings or all_tasks_completed)"));
        }

        @ParameterizedTest(name = "{1}")
        @MethodSource("guards")
        @DisplayName("prints a guard with exactly the parentheses its precedence needs, and reads it back")
        void precedence(GuardExpr expr, String expected) {
            var guard = new GuardSpec(expr, List.of());
            var definition = unitWithLinks(link(LinkRelation.NEXT, LinkForm.NOOP, guard));

            var printed = WorkflowPrinter.print(definition);

            assertAll(
                    () -> assertEquals("guard " + expected, guardLine(printed),
                            "the guard prints the needed parentheses"),
                    () -> assertEquals(strip(definition), strip(parse("guard.pmwf", printed)),
                            "the printed guard reads back equal"));
        }
    }

    @Nested
    @DisplayName("Focused output")
    class FocusedOutput {

        @ParameterizedTest(name = "{0}")
        @EnumSource(LinkRelation.class)
        @DisplayName("names the form of every link, the default form included")
        void explicitLinkForm(LinkRelation relation) {
            var definition = unitWithLinks(link(relation, relation.defaultForm(), null));
            var expected = "    link %s go [%s] ()".formatted(relation.name().toLowerCase(Locale.ROOT),
                    relation.defaultForm().name().toLowerCase(Locale.ROOT));

            var printed = WorkflowPrinter.print(definition);

            assertAll(
                    () -> assertTrue(printed.lines().anyMatch(expected::equals),
                            "the link line names its default form"),
                    () -> assertEquals(strip(definition), strip(parse("form.pmwf", printed)),
                            "the printed link form reads back"));
        }

        @Test
        @DisplayName("prints the instance line second, with the header JSON exactly as it was read")
        void instanceLine() {
            var definition = DslFixtures.parseValid("dsl/valid/instance-unit.pmwf");
            var header = Objects.requireNonNull(definition.instance());

            var lines = WorkflowPrinter.print(definition).lines().toList();

            assertAll(
                    () -> assertEquals("workflow plan version 4 format 1", lines.get(FRONTMATTER_LINES),
                            "the workflow line follows the frontmatter"),
                    () -> assertEquals("instance " + header.json(), lines.get(FRONTMATTER_LINES + 1),
                            "the instance line comes second"),
                    () -> assertTrue(header.json().contains("\"inputs\":{"), "the header JSON keeps its inputs"),
                    () -> assertEquals(header, parse("printed-instance.pmwf", String.join("\n", lines))
                            .instance(), "the printed instance line reads back equal"));
        }

        @Test
        @DisplayName("prints a range with both of its bounds, and no range for an unbounded type")
        void ranges() {
            var definition = unitWithLinks(link(LinkRelation.NEXT, LinkForm.NOOP, null,
                    new ParamSpec("bounded", new ParamType.Text(1, 9), false, NOWHERE),
                    new ParamSpec("free", new ParamType.Int(null, null), true, NOWHERE)));

            var printed = WorkflowPrinter.print(definition);

            assertAll(
                    () -> assertTrue(printed.contains("    link next go [noop] (bounded: text[1..9], free: int?)\n"),
                            "an unbounded type prints without a range"),
                    () -> assertEquals(strip(definition), strip(parse("range.pmwf", printed)),
                            "the printed ranges read back equal"));
        }

        @Test
        @DisplayName("prints no parameter list for a call without bindings and no derived_from in the header")
        void bareCallAndHeader() {
            var definition = DslFixtures.parseValid("dsl/valid/plan-unit.pmwf");

            var printed = WorkflowPrinter.print(definition);

            assertAll(
                    () -> assertEquals("workflow plan version 3 format 1", lineStartingWith(printed, "workflow "),
                            "the plan unit prints its workflow line"),
                    () -> assertTrue(printed.contains("    call git.no_args\n"),
                            "a call without bindings prints no list"));
        }

        @Test
        @DisplayName("round-trips the derived_from revision of a project unit")
        void derivedFromRoundTrip() {
            var source = """
                    ---
                    name: demo
                    description: A project unit written for the printer tests.
                    type: workflow
                    icon: workflow.default
                    modification_date: 2026-01-15
                    version: 0.1.0
                    author: Erika Mustermann
                    ---
                    workflow demo version 4 format 1 derived_from 3
                    scope plan
                    start demo.end

                    state demo.end terminal done success
                    """;
            var definition = parseProject("derived.pmwf", source);

            var printed = WorkflowPrinter.print(definition);

            assertAll(
                    () -> assertEquals("workflow demo version 4 format 1 derived_from 3",
                            lineStartingWith(printed, "workflow "), "the derived_from revision is printed"),
                    () -> assertEquals(source, printed, "the printed source is the source read"),
                    () -> assertEquals(strip(definition), strip(parseProject("printed.pmwf", printed)),
                            "the project unit reads back equal"));
        }

        @Test
        @DisplayName("rejects a null definition")
        void nullDefinition() {
            assertThrows(NullPointerException.class, () -> WorkflowPrinter.print(null),
                    "a null definition is refused");
        }
    }
}
