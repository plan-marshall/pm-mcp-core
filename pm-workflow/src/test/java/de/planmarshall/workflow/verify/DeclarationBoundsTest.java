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

import static de.planmarshall.workflow.verify.InvariantFixtures.ADJUDICATION_FILE;
import static de.planmarshall.workflow.verify.InvariantFixtures.GIT_FILE;
import static de.planmarshall.workflow.verify.InvariantFixtures.REPLAN_FILE;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.ast.CallValue;
import de.planmarshall.workflow.ast.DecisionDeclaration;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.dsl.ParseResult;
import de.planmarshall.workflow.dsl.RefusalRule;
import de.planmarshall.workflow.dsl.WorkflowParser;
import de.planmarshall.workflow.plan.PlanFacts;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;
import de.planmarshall.workflow.verify.InvariantFixtures.Mutation;

/**
 * The compiled declaration bounds of the adjudication and the re-planning unit (PM-IMPL-5, PM-WF-17, PM-WF-18), over
 * the units of {@code unit-fixtures/defaults/}, which declare the shipped values, and of the method and asking variants
 * of the plan behaviour axes (PM-WF-25), over variant units written in the tests. Every bound has a refusing fixture,
 * named {@code declaration_invalid} at the file and the line of the offending {@code declare} or {@code decide} line,
 * and at the unit header for a missing declaration. A name or a decision kind declared twice, a decision kind outside
 * the closed set and an empty quorum are refused by the parser before the bounds are checked. A value below an
 * integer bound of {@code 0} cannot be written, since the language has no negative integer; the empty list {@code []}
 * can, so the asking variants that wait after no phase declare their shipped {@code wait_after} like every other
 * variant.
 */
@EnableGeneratorController
@DisplayName("DeclarationBounds")
class DeclarationBoundsTest {

    /** The header of the re-planning unit, where a missing declaration is located. */
    private static final String REPLAN_HEADER = "workflow replan version 1 format 1";

    /** The file of the finalize phase unit, which declares the security severity cap table. */
    private static final String FINALIZE_FILE = "finalize.pmwf";

    private static final String SHIPPED_CAPS = "declare security_severity_caps = [evidence_level-reasoned-major, "
            + "privileges_required-low-major, privileges_required-high-minor, attacker_position-adjacent-major, "
            + "attacker_position-local-major, attacker_position-trusted_operator-minor]";

    /**
     * A fixture copy of the default adjudication unit's declaration table (Model Work § Decision Declarations,
     * <em>Shipped unit</em>): {@code ask} for four kinds and {@code quorum(quorum-a, quorum-b, 90)} for five.
     */
    private static final String DEFAULT_UNIT_TABLE = """
            ---
            name: adjudicate.decisions
            description: A fixture copy of the default unit's decision table, written for this test.
            type: subworkflow
            icon: flow.adjudicate
            exit: decided
            exit: escalated
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            ---
            workflow adjudicate.decisions version 1 format 1
            scope subworkflow
            declare vote_wait_seconds = 900
            declare max_false_auto_percent = 5
            declare kind_recipe_candidate = approach
            declare kind_outline_review = scope
            decide interpretation -> quorum(quorum-a, quorum-b, 90)
            decide approach -> quorum(quorum-a, quorum-b, 90)
            decide granularity -> quorum(quorum-a, quorum-b, 90)
            decide placement -> quorum(quorum-a, quorum-b, 90)
            decide test_strategy -> quorum(quorum-a, quorum-b, 90)
            decide scope -> ask
            decide product_behaviour -> ask
            decide assurance -> ask
            decide external_fact -> ask
            start main.pass

            state main.pass
                auto test.proceed
                    done -> main.done

            state main.done terminal done success
            """;

    private static List<DeclarationBounds.Finding> check(String file, String source) {
        return DeclarationBounds.check(InvariantFixtures.parse(file, source, UnitOrigin.PROJECT));
    }

    @Nested
    @DisplayName("Shipped values")
    class ShippedValues {

        @Test
        @DisplayName("the adjudication and the re-planning unit with the shipped values pass")
        void shippedValuesPass() {
            assertAll(
                    () -> assertEquals(List.of(),
                            check(ADJUDICATION_FILE, InvariantFixtures.read(ADJUDICATION_FILE)),
                            "the shipped adjudication values pass"),
                    () -> assertEquals(List.of(), check(REPLAN_FILE, InvariantFixtures.read(REPLAN_FILE)),
                            "the shipped re-planning values pass"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.workflow.verify.DeclarationBoundsTest#schemaUnits")
        @DisplayName("the fixture declares the shipped value of every name of the schema, which its bound admits")
        void fixtureDeclaresShippedValues(String file) {
            var unit = InvariantFixtures.parse(file, InvariantFixtures.read(file), UnitOrigin.DEFAULT);
            var schema = DeclarationBounds.schema(unit.id()).orElseThrow();

            assertAll(
                    () -> assertEquals(schema.stream().map(DeclarationBounds.Declaration::name).toList(),
                            List.copyOf(unit.declarations().keySet()),
                            "the fixture declares every name of the schema"),
                    () -> schema.forEach(declaration -> assertAll(
                            () -> assertEquals(declaration.shipped(),
                                    unit.declarations().get(declaration.name()).value(),
                                    "the fixture declares the shipped value"),
                            () -> assertTrue(declaration.bound().admits(declaration.shipped()),
                                    "the bound admits the shipped value"))));
        }

        @Test
        @DisplayName("a quorum at the edges of the role count and score bounds passes")
        void quorumBoundsAtTheirEdges() {
            var oneRoleAtLowestScore = new Mutation("a quorum of one role at score 50", ADJUDICATION_FILE,
                    "quorum(architect, reviewer, 75)", "quorum(architect, 50)").applied();
            var threeRolesAtHighestScore = new Mutation("a quorum of three roles at score 100", ADJUDICATION_FILE,
                    "quorum(architect, reviewer, 75)", "quorum(architect, reviewer, auditor, 100)").applied();

            assertAll("The edges of the quorum bounds pass",
                    () -> assertEquals(List.of(), check(ADJUDICATION_FILE, oneRoleAtLowestScore),
                            "one role at score 50 should pass the bounds"),
                    () -> assertEquals(List.of(), check(ADJUDICATION_FILE, threeRolesAtHighestScore),
                            "three roles at score 100 should pass the bounds"));
        }

        @Test
        @DisplayName("the finalize unit may lower, raise or remove a cap within the compiled bounds")
        void finalizeCapTableProjectVariantsPass() {
            var lowered = SHIPPED_CAPS.replace("evidence_level-reasoned-major", "evidence_level-reasoned-minor")
                    .replace("privileges_required-high-minor", "privileges_required-high-critical");
            var removed = SHIPPED_CAPS.substring(0, SHIPPED_CAPS.indexOf('[') + 1) + "]";

            assertAll(
                    () -> assertEquals(List.of(), check(FINALIZE_FILE, replaceDeclaration(lowered)),
                            "a lowered or raised cap passes the bound"),
                    () -> assertEquals(List.of(), check(FINALIZE_FILE, replaceDeclaration(removed)),
                            "removing every cap passes the bound"));
        }

        @Test
        @DisplayName("a cap table outside the compiled bounds is refused at the declaration line")
        void finalizeCapTableViolationIsRefused() {
            var findings = check(FINALIZE_FILE,
                    replaceDeclaration("declare security_severity_caps = [ingress-file-major]"));

            assertAll(
                    () -> assertEquals(List.of(new Located(DeclarationBounds.SECURITY_SEVERITY_CAPS, FINALIZE_FILE,
                                    InvariantFixtures.lineOf(InvariantFixtures.read(FINALIZE_FILE),
                                            "declare security_severity_caps"))),
                            findings.stream().map(Located::of).toList(),
                            "the refused cap table is located at the declaration line"),
                    () -> assertEquals(DeclarationBounds.DECLARATION_INVALID, findings.getFirst().code(),
                            "the finding code is declaration_invalid"),
                    () -> assertEquals("cap-table[<field>-<value>-<severity>]", findings.getFirst().bound(),
                            "the finding names the cap table bound"));
        }

        private static String replaceDeclaration(String declaration) {
            return InvariantFixtures.read(FINALIZE_FILE).replace(SHIPPED_CAPS, declaration);
        }

        @Test
        @DisplayName("a fixture copy of the default unit's table passes the compiled bounds")
        void defaultUnitTablePassesCompiledBounds() {
            var unit = InvariantFixtures.parse("default-table.pmwf", DEFAULT_UNIT_TABLE, UnitOrigin.DEFAULT);

            assertAll("The shipped decision table passes the compiled bounds",
                    () -> assertEquals(Set.copyOf(DecisionDeclaration.DECISION_KINDS), unit.decisions().keySet(),
                            "the fixture declares exactly the kind set"),
                    () -> assertEquals(List.of(), DeclarationBounds.check(unit),
                            "the shipped declarations have no finding"),
                    () -> DecisionDeclaration.DECISION_KINDS.forEach(kind -> {
                        var declaration = unit.decisions().get(kind);
                        // The shipped table declares the first five kinds quorum and the last four ask.
                        if (DecisionDeclaration.DECISION_KINDS.indexOf(kind) < 5) {
                            var quorum = assertInstanceOf(DecisionDeclaration.Quorum.class, declaration,
                                    "the kind is declared quorum");
                            assertAll(kind,
                                    () -> assertEquals(List.of("quorum-a", "quorum-b"), quorum.roles(),
                                            "the quorum lists quorum-a and quorum-b"),
                                    () -> assertEquals(90, quorum.score(), "the quorum score is 90"));
                        } else {
                            assertInstanceOf(DecisionDeclaration.Ask.class, declaration,
                                    "the kind is declared ask");
                        }
                    }));
        }

        @Test
        @DisplayName("a unit without a schema and without declarations passes")
        void unitWithoutSchema() {
            assertAll(
                    () -> assertEquals(Optional.empty(), DeclarationBounds.schema("git.commit_and_push"),
                            "a unit without a schema has no entries"),
                    () -> assertEquals(List.of(), check(GIT_FILE, InvariantFixtures.read(GIT_FILE)),
                            "a unit without a schema has no findings"));
        }
    }

    static List<String> schemaUnits() {
        return List.of(ADJUDICATION_FILE, REPLAN_FILE, FINALIZE_FILE);
    }

    @Nested
    @DisplayName("Refusing fixtures")
    class RefusingFixtures {

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.workflow.verify.DeclarationBoundsTest#refusingCases")
        @DisplayName("every bound refuses with declaration_invalid at the file and line of the declaration")
        void refuses(BoundCase refusing) {
            var source = refusing.mutation().applied();
            var file = refusing.mutation().file();

            var findings = check(file, source);

            assertAll(
                    () -> assertEquals(List.of(new Located(refusing.name(), file,
                                    InvariantFixtures.lineOf(source, refusing.anchor()))),
                            findings.stream().map(Located::of).toList(),
                            "the finding is located at the declaration line"),
                    () -> assertEquals(DeclarationBounds.DECLARATION_INVALID, findings.getFirst().code(),
                            "the finding code is declaration_invalid"),
                    () -> assertTrue(findings.getFirst().bound().contains(refusing.bound()),
                            "the finding names the case's bound"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.workflow.verify.DeclarationBoundsTest#parserRefusals")
        @DisplayName("a duplicate, an unknown decision kind and an empty quorum are refused by the parser")
        void refusedByParser(ParserCase refusing) {
            var source = refusing.mutation().applied();

            var result = WorkflowParser.parse(refusing.mutation().file(), source, UnitOrigin.PROJECT);

            var refused = assertInstanceOf(ParseResult.Refused.class, result, "the parser refuses this fixture");
            assertAll(
                    () -> assertEquals(refusing.rule(), refused.diagnostic().rule(),
                            "the refusal rule matches the fixture"),
                    () -> assertEquals(InvariantFixtures.lineOf(source, refusing.anchor()),
                            refused.diagnostic().line(), "the refusal is located at the anchor line"));
        }

        @Test
        @DisplayName("the adjudication invariant reports a bound violation at the line of the declaration")
        void invariantReportsDeclarationLine() {
            var mutation = new Mutation("the vote wait above its bound", ADJUDICATION_FILE,
                    "declare vote_wait_seconds = 900", "declare vote_wait_seconds = 1801");
            var unit = InvariantFixtures.mutatedUnit(mutation);

            var found = InvariantFixtures.invariants().check(unit, InvariantFixtures.validator().verify(unit),
                    List.of(), null);

            assertEquals(List.of(new Located("INV-ADJ-1", ADJUDICATION_FILE,
                            InvariantFixtures.lineOf(mutation.applied(), "declare vote_wait_seconds"))),
                    found.stream().map(violation -> new Located(violation.id().wireId(),
                            violation.location().resourceName(), violation.location().line())).toList(),
                    "the bound violation is located at the declaration");
        }
    }

    /**
     * The parser and the bound of a decision-kind declaration read the one closed set
     * {@link DecisionDeclaration#DECISION_KINDS}, so a kind added to it is admitted by both, and neither admits a
     * kind outside it.
     */
    @Nested
    @DisplayName("Shared decision kinds")
    class SharedDecisionKinds {

        private static ParseResult parseDecide(String kind) {
            var source = """
                    ---
                    name: adjudicate.decisions
                    description: A unit written for the tests of pm-workflow.
                    type: subworkflow
                    icon: workflow.default
                    exit: done
                    modification_date: 2026-01-15
                    version: 0.1.0
                    author: plan-marshall
                    ---
                    workflow adjudicate.decisions version 1 format 1
                    scope subworkflow
                    decide %s -> ask
                    start demo.end

                    state demo.end terminal done success
                    """.formatted(kind);
            return WorkflowParser.parse("kinds.pmwf", source, UnitOrigin.PROJECT);
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.workflow.verify.DeclarationBoundsTest#decisionKinds")
        @DisplayName("every kind of the shared set is admitted by the parser and by the decision-kind bound")
        void sharedKindAdmittedByBoth(String kind) {
            var result = parseDecide(kind);

            var parsed = assertInstanceOf(ParseResult.Parsed.class, result, "the parser admits the shared kind");
            assertAll(
                    () -> assertEquals(List.of(kind), List.copyOf(parsed.definition().decisions().keySet()),
                            "the parser reads the decision kind"),
                    () -> assertTrue(new DeclarationBounds.DecisionKind().admits(new CallValue.EnumValue(kind)),
                            "the decision-kind bound admits the kind"));
        }

        @Test
        @DisplayName("a kind outside the shared set is refused by the parser and by the decision-kind bound")
        void otherKindRefusedByBoth() {
            var kind = "not_" + CoreGenerators.lowerCaseWords(3, 10).next();

            var result = parseDecide(kind);

            assertAll(kind,
                    () -> assertInstanceOf(ParseResult.Refused.class, result,
                            "the parser refuses the kind outside the set"),
                    () -> assertFalse(new DeclarationBounds.DecisionKind().admits(new CallValue.EnumValue(kind)),
                            "the bound rejects the kind outside the set"));
        }

        @Test
        @DisplayName("the decision-kind bound names exactly the shared set, in its order")
        void boundNamesSharedSet() {
            assertEquals("enum[%s]".formatted(String.join("|", DecisionDeclaration.DECISION_KINDS)),
                    new DeclarationBounds.DecisionKind().describe(), "the bound names the shared set in order");
        }
    }

    static List<String> decisionKinds() {
        return DecisionDeclaration.DECISION_KINDS;
    }

    @Nested
    @DisplayName("Generated values")
    class GeneratedValues {

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.workflow.verify.DeclarationBoundsTest#intDeclarations")
        @DisplayName("any value within an integer bound passes, any value above it is refused")
        void withinAndAbove(String name) {
            var file = fileOf(name);
            var unitId = InvariantFixtures.parse(file, InvariantFixtures.read(file), UnitOrigin.DEFAULT).id();
            var declaration = DeclarationBounds.schema(unitId).orElseThrow().stream()
                    .filter(candidate -> candidate.name().equals(name)).findFirst().orElseThrow();
            var range = (DeclarationBounds.IntRange) declaration.bound();
            var shipped = ((CallValue.IntValue) declaration.shipped()).value();
            var within = Generators.integers(range.min(), range.max()).next();
            var above = Generators.integers(range.max() + 1, range.max() + 1_000_000).next();

            var withinFindings = check(file, replaceValue(file, name, shipped, within));
            var aboveFindings = check(file, replaceValue(file, name, shipped, above));

            assertAll(
                    () -> assertEquals(List.of(), withinFindings, "a value within the bound has no finding"),
                    () -> assertEquals(List.of(name), aboveFindings.stream().map(DeclarationBounds.Finding::name)
                            .toList(), "a value above the bound is its one finding"));
        }

        private static String fileOf(String name) {
            return DeclarationBounds.schema(DeclarationBounds.ADJUDICATION_UNIT).orElseThrow().stream()
                    .anyMatch(declaration -> declaration.name().equals(name)) ? ADJUDICATION_FILE : REPLAN_FILE;
        }

        private static String replaceValue(String file, String name, int shipped, int value) {
            return new Mutation(name, file, "declare %s = %d".formatted(name, shipped),
                    "declare %s = %d".formatted(name, value)).applied();
        }
    }

    static List<String> intDeclarations() {
        return Stream.of(DeclarationBounds.ADJUDICATION_UNIT, DeclarationBounds.REPLAN_UNIT)
                .flatMap(unit -> DeclarationBounds.schema(unit).orElseThrow().stream())
                .filter(declaration -> declaration.bound() instanceof DeclarationBounds.IntRange)
                .map(DeclarationBounds.Declaration::name).toList();
    }

    /** The file name of every variant unit written in these tests. */
    private static final String VARIANT_FILE = "variant.pmwf";

    /**
     * A variant unit written for the tests, never copied from the product: one pass state and the {@code continue}
     * terminal, with the given {@code declare} lines.
     */
    private static String variant(String id, String... declarations) {
        var prefix = id.replace('.', '-');
        return """
                ---
                name: %1$s
                description: A unit written for the tests of pm-workflow.
                type: subworkflow
                icon: workflow.default
                entry: main
                exit: continue
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow %1$s version 1 format 1
                scope subworkflow
                %3$s
                entry main -> %2$s.pass

                state %2$s.pass
                    auto test.proceed
                        done -> %2$s.done

                state %2$s.done terminal continue success
                """.formatted(id, prefix, String.join("\n", declarations));
    }

    /** The asking variant that waits after every phase but the outline, with its shipped declarations. */
    private static String everyPhase() {
        return variant(DeclarationBounds.ASK_EVERY_PHASE, "declare wait_after = [init, refine, plan, execute]",
                "declare outline_review = true", "declare self_merge = false");
    }

    private static String invalidValue() {
        return "not_" + CoreGenerators.lowerCaseWords(3, 10).next();
    }

    /**
     * The declaration schemas of the method and asking variants (PM-WF-25): each choice an enumeration value or a
     * list of them, never an integer, {@code true} and {@code false} two values of an enumeration; the shipped values
     * are those the specification states for each variant.
     */
    @Nested
    @DisplayName("Axis variants")
    class AxisVariants {

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.workflow.verify.DeclarationBoundsTest#variantSchemas")
        @DisplayName("each variant has its schema with the shipped values the specification states")
        void shippedValues(String variant, Map<String, CallValue> shipped) {
            var schema = DeclarationBounds.schema(variant).orElseThrow();

            assertAll(variant,
                    () -> assertEquals(List.copyOf(shipped.keySet()),
                            schema.stream().map(DeclarationBounds.Declaration::name).toList(),
                            "the variant declares its schema names in order"),
                    () -> schema.forEach(declaration -> assertEquals(shipped.get(declaration.name()),
                            declaration.shipped(), "each declaration ships the stated value")),
                    () -> schema.forEach(declaration -> assertTrue(declaration.bound().admits(declaration.shipped()),
                            "each bound admits its shipped value")),
                    () -> assertTrue(schema.stream().allMatch(declaration ->
                                    declaration.bound() instanceof DeclarationBounds.EnumOf
                                            || declaration.bound() instanceof DeclarationBounds.EnumListOf),
                            "every bound is an enumeration or a list"));
        }

        /*
         * The landing axis has no schema by design, so only the method and the asking axis are compared. The schema
         * keys are read off the unit identifiers DeclarationBounds publishes, which are the keys of its schemas.
         */
        @ParameterizedTest(name = "{0}")
        @EnumSource(value = PlanFacts.Axis.class, names = {"METHOD", "ASKING"})
        @DisplayName("every variant of the axis has a schema, and every variant schema is of a variant of an axis")
        void axisVariantsMatchSchemas(PlanFacts.Axis axis) throws Exception {
            var schemaAxes = EnumSet.of(PlanFacts.Axis.METHOD, PlanFacts.Axis.ASKING);
            var variantSchemaKeys = new TreeSet<>(publishedUnitIds());
            variantSchemaKeys.removeIf(unitId -> DeclarationBounds.schema(unitId).isEmpty());
            variantSchemaKeys.removeAll(List.of(DeclarationBounds.ADJUDICATION_UNIT, DeclarationBounds.REPLAN_UNIT,
                    DeclarationBounds.FINALIZE_UNIT));

            assertAll(axis.wireName(),
                    () -> axis.variants().forEach(variant -> assertTrue(
                            DeclarationBounds.schema(variant).isPresent(), "every variant of the axis has a schema")),
                    () -> assertTrue(variantSchemaKeys.containsAll(axis.variants()),
                            "the schema keys hold every variant"),
                    () -> variantSchemaKeys.forEach(unitId -> assertTrue(PlanFacts.Axis.ofVariant(unitId)
                            .filter(schemaAxes::contains).isPresent(), "every schema key is an axis variant")));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.workflow.verify.DeclarationBoundsTest#writableVariants")
        @DisplayName("a variant unit that declares its shipped values passes")
        void variantUnitPasses(String name, String source) {
            assertEquals(List.of(), check(VARIANT_FILE, source), "the shipped variant has no finding");
        }

        @Test
        @DisplayName("an asking variant declares the empty wait_after, which its compiled list bound admits")
        void emptyWaitAfterCompiles() {
            var source = everyPhase().replace("[init, refine, plan, execute]", "[]");
            var unit = InvariantFixtures.parse(VARIANT_FILE, source, UnitOrigin.PROJECT);

            assertAll(
                    () -> assertEquals(new CallValue.EnumList(List.of()),
                            unit.declarations().get(DeclarationBounds.WAIT_AFTER).value(),
                            "the empty wait_after is one empty list"),
                    () -> assertEquals(List.of(), DeclarationBounds.check(unit),
                            "the empty wait_after passes the bound"));
        }

        @Test
        @DisplayName("an asking variant may change a choice to another value of its enumeration")
        void designedChoicePasses() {
            var designed = everyPhase().replace("declare self_merge = false", "declare self_merge = true")
                    .replace("[init, refine, plan, execute]", "[outline]");

            assertEquals(List.of(), check(VARIANT_FILE, designed),
                    "a designed choice of the enumeration passes");
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.workflow.verify.DeclarationBoundsTest#variantRefusals")
        @DisplayName("a value outside its enumeration, of another kind, or missing is refused declaration_invalid")
        void refused(String description, String source, String name, String anchor, String boundText) {
            var findings = check(VARIANT_FILE, source);

            assertAll(description,
                    () -> assertEquals(List.of(new Located(name, VARIANT_FILE,
                                    InvariantFixtures.lineOf(source, anchor))),
                            findings.stream().map(Located::of).toList(),
                            "the refusal is located at the declaration"),
                    () -> assertEquals(boundText, findings.getFirst().bound(),
                            "the finding names the bound of the variant"));
        }

        @Test
        @DisplayName("the enumeration bounds describe themselves and admit only their kind and values")
        void enumBounds() {
            var choice = new DeclarationBounds.EnumOf(List.of("true", "false"));
            var phases = new DeclarationBounds.EnumListOf(List.of("init", "refine"));

            assertAll(
                    () -> assertEquals("enum[true|false]", choice.describe(),
                            "the enumeration describes its two values"),
                    () -> assertTrue(choice.admits(new CallValue.EnumValue("false")),
                            "a value of the enumeration is admitted"),
                    () -> assertFalse(choice.admits(new CallValue.EnumValue(invalidValue())),
                            "a value outside the enumeration is rejected"),
                    () -> assertFalse(choice.admits(new CallValue.EnumList(List.of("true"))),
                            "a list is no value of the enumeration"),
                    () -> assertFalse(choice.admits(new CallValue.IntValue(1)),
                            "an integer is no value of the enumeration"),
                    () -> assertEquals("list<enum[init|refine]>", phases.describe(),
                            "the list bound describes its enumeration"),
                    () -> assertTrue(phases.admits(new CallValue.EnumList(List.of())),
                            "an empty list is admitted by the list bound"),
                    () -> assertTrue(phases.admits(new CallValue.EnumList(List.of("refine", "init"))),
                            "the list admits its values in any order"),
                    () -> assertFalse(phases.admits(new CallValue.EnumList(List.of("init", "plan"))),
                            "a list with a foreign value is rejected"),
                    () -> assertFalse(phases.admits(new CallValue.EnumValue("init")),
                            "a single value is no list of values"));
        }
    }

    /**
     * @return the values of the public text constants of {@link DeclarationBounds}, among them every unit identifier
     *         its schemas are keyed by
     */
    private static List<String> publishedUnitIds() throws IllegalAccessException {
        var values = new ArrayList<String>();
        for (var field : DeclarationBounds.class.getFields()) {
            if (Modifier.isStatic(field.getModifiers()) && field.getType() == String.class) {
                values.add((String) field.get(null));
            }
        }
        return values;
    }

    static Stream<Arguments> variantSchemas() {
        return Stream.of(
                Arguments.of("method.test-first", Map.of("order", new CallValue.EnumValue("tests_first"))),
                Arguments.of("method.tests-after", Map.of("order", new CallValue.EnumValue("tests_after"))),
                Arguments.of("ask.every-phase", asking(List.of("init", "refine", "plan", "execute"), "true",
                        "false")),
                Arguments.of("ask.key-points", asking(List.of(), "true", "false")),
                Arguments.of("ask.questions-only", asking(List.of(), "false", "true")));
    }

    private static Map<String, CallValue> asking(List<String> waitAfter, String outlineReview, String selfMerge) {
        var declarations = new LinkedHashMap<String, CallValue>();
        declarations.put("wait_after", new CallValue.EnumList(waitAfter));
        declarations.put("outline_review", new CallValue.EnumValue(outlineReview));
        declarations.put("self_merge", new CallValue.EnumValue(selfMerge));
        return declarations;
    }

    static Stream<Arguments> writableVariants() {
        return Stream.of(
                Arguments.of("method.test-first", variant("method.test-first", "declare order = tests_first")),
                Arguments.of("method.tests-after", variant("method.tests-after", "declare order = tests_after")),
                Arguments.of("ask.every-phase", everyPhase()),
                Arguments.of(DeclarationBounds.ASK_KEY_POINTS, variant(DeclarationBounds.ASK_KEY_POINTS,
                        "declare wait_after = []", "declare outline_review = true", "declare self_merge = false")),
                Arguments.of(DeclarationBounds.ASK_QUESTIONS_ONLY, variant(DeclarationBounds.ASK_QUESTIONS_ONLY,
                        "declare wait_after = []", "declare outline_review = false", "declare self_merge = true")));
    }

    static Stream<Arguments> variantRefusals() {
        var order = invalidValue();
        var choice = invalidValue();
        var phase = invalidValue();
        return Stream.of(
                Arguments.of("an order outside its enumeration",
                        variant("method.test-first", "declare order = " + order), "order", "declare order",
                        "enum[tests_first|tests_after]"),
                Arguments.of("an order given as an integer", variant("method.tests-after", "declare order = 1"),
                        "order", "declare order", "enum[tests_first|tests_after]"),
                Arguments.of("self_merge outside true and false",
                        everyPhase().replace("declare self_merge = false", "declare self_merge = " + choice),
                        "self_merge", "declare self_merge", "enum[true|false]"),
                Arguments.of("outline_review given as a list",
                        everyPhase().replace("declare outline_review = true", "declare outline_review = [true]"),
                        "outline_review", "declare outline_review", "enum[true|false]"),
                Arguments.of("wait_after with a phase outside the phases",
                        everyPhase().replace("[init, refine, plan, execute]", "[init, " + phase + "]"),
                        "wait_after", "declare wait_after", "list<enum[init|refine|outline|plan|execute]>"),
                Arguments.of("wait_after given as one value",
                        everyPhase().replace("[init, refine, plan, execute]", "init"),
                        "wait_after", "declare wait_after", "list<enum[init|refine|outline|plan|execute]>"),
                Arguments.of("a missing self_merge",
                        everyPhase().replace("declare self_merge = false", ""),
                        "self_merge", "workflow ask.every-phase", "enum[true|false]"));
    }

    @Test
    @DisplayName("the bounds describe themselves and admit only their type")
    void bounds() {
        var range = new DeclarationBounds.IntRange(60, 1800);
        var kind = new DeclarationBounds.DecisionKind();
        var foreignEnum = new CallValue.EnumValue(invalidValue());
        var foreignList = new CallValue.EnumList(List.of(invalidValue()));
        var admittedList = new CallValue.EnumList(List.of(DecisionDeclaration.DECISION_KINDS.getFirst()));

        assertAll(
                () -> assertEquals("int[60..1800]", range.describe(),
                        "the range describes its two bounds"),
                () -> assertFalse(range.admits(foreignEnum), "a value of another kind is rejected"),
                () -> assertTrue(kind.describe().startsWith("enum[interpretation|"),
                        "the kind bound names the decision kinds"),
                () -> assertFalse(kind.admits(new CallValue.IntValue(1)), "an integer is no decision kind"),
                () -> assertFalse(kind.admits(admittedList), "a list of decision kinds is not a decision kind"),
                () -> assertFalse(kind.admits(foreignList), "a foreign list is no decision kind"));
    }

    @Test
    @DisplayName("refuses a missing unit, declaration component and finding component")
    void nullArguments() {
        var location = InvariantFixtures.parse(REPLAN_FILE, InvariantFixtures.read(REPLAN_FILE), UnitOrigin.DEFAULT)
                .location();
        var kind = new DeclarationBounds.DecisionKind();
        var scope = new CallValue.EnumValue(WorkflowGenerators.identifiers(1, 8).next());
        var findingName = WorkflowGenerators.identifiers(1, 8).next();
        var findingMessage = WorkflowGenerators.identifiers(1, 8).next();

        assertAll(
                () -> assertThrows(NullPointerException.class,
                        () -> DeclarationBounds.check(null), "a null unit is refused by the check"),
                () -> assertThrows(NullPointerException.class,
                        () -> new DeclarationBounds.Declaration(null, kind, scope),
                        "a null declaration name is refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> new DeclarationBounds.Finding(findingName, location, null, findingMessage),
                        "a null finding bound is refused"));
    }

    static List<BoundCase> refusingCases() {
        return List.of(
                bound("vote_wait_seconds below its bound", ADJUDICATION_FILE, "declare vote_wait_seconds = 900",
                        "declare vote_wait_seconds = 59", "vote_wait_seconds", "int[60..1800]"),
                bound("vote_wait_seconds above its bound", ADJUDICATION_FILE, "declare vote_wait_seconds = 900",
                        "declare vote_wait_seconds = 1801", "vote_wait_seconds", "int[60..1800]"),
                bound("max_false_auto_percent above its bound", ADJUDICATION_FILE,
                        "declare max_false_auto_percent = 5", "declare max_false_auto_percent = 11",
                        "max_false_auto_percent", "int[0..10]"),
                bound("replan_budget above its bound", REPLAN_FILE, "declare replan_budget = 3",
                        "declare replan_budget = 6", "replan_budget", "int[0..5]"),
                bound("conflict_min_files below its bound", REPLAN_FILE, "declare conflict_min_files = 10",
                        "declare conflict_min_files = 0", "conflict_min_files", "int[1..50]"),
                bound("conflict_min_files above its bound", REPLAN_FILE, "declare conflict_min_files = 10",
                        "declare conflict_min_files = 51", "conflict_min_files", "int[1..50]"),
                bound("prerequisite_wait_seconds below its bound", REPLAN_FILE,
                        "declare prerequisite_wait_seconds = 604800", "declare prerequisite_wait_seconds = 3599",
                        "prerequisite_wait_seconds", "int[3600..604800]"),
                bound("prerequisite_wait_seconds above its bound", REPLAN_FILE,
                        "declare prerequisite_wait_seconds = 604800", "declare prerequisite_wait_seconds = 604801",
                        "prerequisite_wait_seconds", "int[3600..604800]"),
                bound("an integer declaration with an enum value", ADJUDICATION_FILE,
                        "declare vote_wait_seconds = 900", "declare vote_wait_seconds = approach",
                        "vote_wait_seconds", "int[60..1800]"),
                bound("kind_recipe_candidate outside the decision kinds", ADJUDICATION_FILE,
                        "declare kind_recipe_candidate = approach", "declare kind_recipe_candidate = sideways",
                        "kind_recipe_candidate", "enum[interpretation|"),
                bound("kind_outline_review outside the decision kinds", ADJUDICATION_FILE,
                        "declare kind_outline_review = scope", "declare kind_outline_review = sideways",
                        "kind_outline_review", "enum[interpretation|"),
                bound("a decision kind declaration with an integer", ADJUDICATION_FILE,
                        "declare kind_outline_review = scope", "declare kind_outline_review = 3",
                        "kind_outline_review", "enum[interpretation|"),
                new BoundCase(new Mutation("a missing declaration", REPLAN_FILE, "declare conflict_min_files = 10\n",
                        ""), "conflict_min_files", REPLAN_HEADER, "int[1..50]"),
                new BoundCase(new Mutation("an unknown declaration", REPLAN_FILE, "declare replan_budget = 3\n",
                                "declare replan_budget = 3\ndeclare replan_rounds = 2\n"), "replan_rounds",
                        "declare replan_rounds", "the schema of 'replan'"),
                new BoundCase(new Mutation("the removed declaration base_overlap_min_files", REPLAN_FILE,
                                "declare replan_budget = 3\n",
                                "declare replan_budget = 3\ndeclare base_overlap_min_files = 5\n"),
                        "base_overlap_min_files", "declare base_overlap_min_files", "the schema of 'replan'"),
                new BoundCase(new Mutation("the removed declaration kind_domain_choice", ADJUDICATION_FILE,
                                "declare kind_recipe_candidate = approach\n",
                                "declare kind_recipe_candidate = approach\ndeclare kind_domain_choice = placement\n"),
                        "kind_domain_choice", "declare kind_domain_choice", "the schema of 'adjudicate.decisions'"),
                new BoundCase(new Mutation("the removed declaration kind_sibling_collision", ADJUDICATION_FILE,
                                "declare kind_recipe_candidate = approach\n",
                                "declare kind_recipe_candidate = approach\ndeclare kind_sibling_collision = scope\n"),
                        "kind_sibling_collision", "declare kind_sibling_collision",
                        "the schema of 'adjudicate.decisions'"),
                new BoundCase(new Mutation("a declaration in a unit without a schema", GIT_FILE,
                                "entry main -> git.collect\n",
                                "declare attempts = 2\nentry main -> git.collect\n"), "attempts",
                        "declare attempts", "no declaration schema"),
                quorum("a quorum of four roles", "quorum(architect, reviewer, auditor, tester, 75)"),
                quorum("a quorum that lists a role twice", "quorum(architect, architect, 75)"),
                quorum("a quorum that lists a role name outside its grammar", "quorum(architect, reviewer_two, 75)"),
                quorum("a quorum score of 49", "quorum(architect, reviewer, 49)"),
                quorum("a quorum score of 101", "quorum(architect, reviewer, 101)"),
                new BoundCase(new Mutation("a decide line outside the adjudication unit", REPLAN_FILE,
                                "declare prerequisite_wait_seconds = 604800\n",
                                "declare prerequisite_wait_seconds = 604800\ndecide approach -> ask\n"), "decide approach",
                        "decide approach", "decide lines only in adjudicate.decisions"));
    }

    static List<ParserCase> parserRefusals() {
        return List.of(
                new ParserCase(new Mutation("a declaration declared twice", REPLAN_FILE, "declare replan_budget = 3\n",
                                "declare replan_budget = 3\ndeclare replan_budget = 4\n"), RefusalRule.DUPLICATE_ID,
                        "declare replan_budget = 4"),
                new ParserCase(new Mutation("a decision kind declared twice", ADJUDICATION_FILE,
                                "decide interpretation -> ask\n",
                                "decide interpretation -> ask\ndecide interpretation -> ask\n"), RefusalRule.DUPLICATE_ID,
                        "decide interpretation -> ask\ndecide approach"),
                new ParserCase(new Mutation("a decision kind outside the closed set", ADJUDICATION_FILE,
                                "decide interpretation -> ask", "decide sideways -> ask"), RefusalRule.STRUCTURE,
                        "decide sideways"),
                new ParserCase(new Mutation("a quorum of no role", ADJUDICATION_FILE,
                        "quorum(architect, reviewer, 75)", "quorum(75)"), RefusalRule.STRUCTURE, "quorum(75)"),
                new ParserCase(new Mutation("the dropped form shadow", ADJUDICATION_FILE,
                                "decide interpretation -> ask", "decide interpretation -> shadow"), RefusalRule.STRUCTURE,
                        "decide interpretation -> shadow"));
    }

    private static BoundCase bound(String description, String file, String find, String replace, String name,
            String boundText) {
        return new BoundCase(new Mutation(description, file, find, replace), name, replace, boundText);
    }

    private static BoundCase quorum(String description, String replace) {
        return new BoundCase(new Mutation(description, ADJUDICATION_FILE, "quorum(architect, reviewer, 75)", replace),
                "decide approach", "decide approach", "quorum of 1 to 3 distinct roles with a score of 50 to 100");
    }

    /**
     * One refusing fixture of a bound.
     *
     * @param mutation the change of a passing fixture
     * @param name     the name the finding names
     * @param anchor   a text that occurs once in the changed file, on the line the finding names
     * @param bound    a text the finding's bound contains
     */
    record BoundCase(Mutation mutation, String name, String anchor, String bound) {

        @Override
        public String toString() {
            return mutation.name();
        }
    }

    /**
     * One fixture the parser refuses before the bounds are checked.
     *
     * @param mutation the change of a passing fixture
     * @param rule     the refusal rule
     * @param anchor   a text that occurs once in the changed file, on the line of the refusal
     */
    record ParserCase(Mutation mutation, RefusalRule rule, String anchor) {

        @Override
        public String toString() {
            return mutation.name();
        }
    }

    /**
     * A finding or violation by its name and location alone.
     *
     * @param name the declared name or the invariant
     * @param file the file
     * @param line the line
     */
    record Located(String name, String file, int line) {

        static Located of(DeclarationBounds.Finding finding) {
            return new Located(finding.name(), finding.location().resourceName(), finding.location().line());
        }
    }
}
