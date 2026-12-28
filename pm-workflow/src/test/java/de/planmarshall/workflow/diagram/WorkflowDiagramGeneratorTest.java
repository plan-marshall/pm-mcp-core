/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.diagram;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.plan.PlanInstance;
import de.planmarshall.workflow.plan.PlanInstanceHeader;
import de.planmarshall.workflow.plan.PruneReason;
import de.planmarshall.workflow.plan.PrunedElement;
import de.planmarshall.workflow.plan.WaivedGate;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The generator of the documentation of a unit (PM-IMPL-5): each of the three forms of the dedicated fixture unit
 * equals its committed golden file byte for byte, two renderings give identical bytes and no line ends in a carriage
 * return; a present active state adds the Mermaid style and the terminal mark, an unknown one is refused; a task
 * state shows its role and its outcomes, never a link its unit does not declare. The three instance forms of the
 * fixture instance equal their golden files as well, name the same pruned elements and waived gates, and refuse an
 * active state the instance does not have.
 */
@EnableGeneratorController
@DisplayName("WorkflowDiagramGenerator")
class WorkflowDiagramGeneratorTest {

    private static final WorkflowDefinition FIXTURE = DiagramFixtures.fixture();

    static Stream<Arguments> forms() {
        return Stream.of(
                Arguments.of("Mermaid", DiagramFixtures.MERMAID_GOLDEN,
                        (Function<WorkflowDefinition, String>) unit -> WorkflowDiagramGenerator.renderMermaid(unit,
                                null)),
                Arguments.of("AsciiDoc", DiagramFixtures.ASCIIDOC_GOLDEN,
                        (Function<WorkflowDefinition, String>) WorkflowDiagramGenerator::renderAsciiDocTables),
                Arguments.of("terminal", DiagramFixtures.ASCII_GOLDEN,
                        (Function<WorkflowDefinition, String>) unit -> WorkflowDiagramGenerator.renderAscii(unit,
                                null)));
    }

    @Nested
    @DisplayName("Byte stability")
    class ByteStability {

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.workflow.diagram.WorkflowDiagramGeneratorTest#forms")
        @DisplayName("Should equal the golden file byte for byte")
        void shouldEqualGoldenFile(String form, String golden, Function<WorkflowDefinition, String> render) {
            var expected = DiagramFixtures.read(golden).getBytes(StandardCharsets.UTF_8);

            var rendered = render.apply(FIXTURE).getBytes(StandardCharsets.UTF_8);

            assertArrayEquals(expected, rendered, "the rendered bytes equal the golden file");
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.workflow.diagram.WorkflowDiagramGeneratorTest#forms")
        @DisplayName("Should give identical bytes on a second rendering")
        void shouldRenderIdenticalBytesTwice(String form, String golden, Function<WorkflowDefinition, String> render) {
            var first = render.apply(FIXTURE).getBytes(StandardCharsets.UTF_8);

            var second = render.apply(DiagramFixtures.fixture()).getBytes(StandardCharsets.UTF_8);

            assertArrayEquals(first, second, "a second rendering gives the same bytes");
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.workflow.diagram.WorkflowDiagramGeneratorTest#forms")
        @DisplayName("Should end every line with a line feed alone")
        void shouldUseLineFeedsOnly(String form, String golden, Function<WorkflowDefinition, String> render) {
            var rendered = render.apply(FIXTURE);

            assertAll(form, () -> assertFalse(rendered.contains("\r"), "no carriage return appears"),
                    () -> assertTrue(rendered.endsWith("\n"), "the text ends with a line feed"));
        }
    }

    @Test
    @DisplayName("Should tell two links apart in the link table that differ in their configuration clause alone")
    void shouldShowTheConfigurationClause() {
        // the clause as the workflow language writes it is the contract
        var unit = DiagramFixtures.parse("clause.pmwf", """
                ---
                name: verify.clause
                description: A unit written for the diagram tests.
                type: system
                icon: workflow.default
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow verify.clause version 1 format 1
                scope entity
                start verify.entry

                state verify.entry
                    link next strict_way ()
                        guard in_worktree
                        depends_on_config [project.review.mode=strict, project.issues.write_back=true]
                        do test.proceed
                            done -> verify.done
                    link next lenient_way ()
                        guard in_worktree
                        depends_on_config [project.review.mode=lenient]
                        do test.proceed
                            done -> verify.done
                    link alt plain ()
                        guard in_worktree
                        do test.proceed
                            done -> verify.done

                state verify.done terminal done success
                """);

        var guards = WorkflowDiagramGenerator.renderAsciiDocTables(unit).lines()
                .filter(line -> line.startsWith("|`in_worktree")).toList();

        assertEquals(List.of("|`in_worktree depends_on_config [project.review.mode=strict, "
                        + "project.issues.write_back=true]`",
                        "|`in_worktree depends_on_config [project.review.mode=lenient]`", "|`in_worktree`"), guards,
                "the guard cell of each link shows its clause");
    }

    @Nested
    @DisplayName("Active state")
    class ActiveState {

        @Test
        @DisplayName("Should style the active state in the Mermaid diagram")
        void shouldStyleActiveStateInMermaid() {
            var rendered = WorkflowDiagramGenerator.renderMermaid(FIXTURE, "build.judge");

            assertTrue(rendered.endsWith("""
                        classDef active fill:#90ee90
                        class build_judge active
                    """), "the diagram ends with the active style lines");
        }

        @Test
        @DisplayName("Should define no style without an active state")
        void shouldDefineNoStyleWithoutActiveState() {
            var rendered = WorkflowDiagramGenerator.renderMermaid(FIXTURE, null);

            assertFalse(rendered.contains("classDef"), "no style is defined without an active state");
        }

        @Test
        @DisplayName("Should mark the active state in the terminal table")
        void shouldMarkActiveStateInTerminalTable() {
            var rendered = WorkflowDiagramGenerator.renderAscii(FIXTURE, "build.judge");

            assertAll(() -> assertTrue(rendered.contains("│ *build.judge "), "the active state's row is starred"),
                    () -> assertTrue(rendered.contains("│  (ACTIVE) "), "the active state carries the ACTIVE mark"),
                    () -> assertEquals(1, rendered.lines().filter(line -> line.contains("(ACTIVE)")).count(),
                            "the active mark appears on one line"));
        }

        @Test
        @DisplayName("Should mark no state without an active state")
        void shouldMarkNoStateWithoutActiveState() {
            var rendered = WorkflowDiagramGenerator.renderAscii(FIXTURE, null);

            assertAll(() -> assertFalse(rendered.contains("(ACTIVE)"), "no row carries the ACTIVE mark"),
                    () -> assertFalse(rendered.contains("│ *"), "no row of the table is starred"));
        }

        @Test
        @DisplayName("Should refuse an active state the unit does not have")
        void shouldRefuseUnknownActiveState() {
            var unknown = "build.unknown-" + Generators.longs(1, Long.MAX_VALUE).next();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> WorkflowDiagramGenerator.renderMermaid(FIXTURE, unknown),
                            "the mermaid view refuses an unknown active state"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> WorkflowDiagramGenerator.renderAscii(FIXTURE, unknown),
                            "the ascii view refuses an unknown active state"));
        }

        @Test
        @DisplayName("Should refuse a missing unit")
        void shouldRefuseMissingUnit() {
            assertAll(
                    () -> assertThrows(NullPointerException.class,
                            () -> WorkflowDiagramGenerator.renderMermaid(null, null), "Mermaid refuses no unit"),
                    () -> assertThrows(NullPointerException.class,
                            () -> WorkflowDiagramGenerator.renderAscii(null, null), "the terminal table refuses no unit"),
                    () -> assertThrows(NullPointerException.class,
                            () -> WorkflowDiagramGenerator.renderAsciiDocTables(null), "AsciiDoc refuses no unit"));
        }

        @Test
        @DisplayName("Should add exactly the two style lines to the Mermaid bytes of the absent active state")
        void shouldAddOnlyStyleLinesForPresentState() {
            var absent = WorkflowDiagramGenerator.renderMermaid(FIXTURE, null);

            var present = WorkflowDiagramGenerator.renderMermaid(FIXTURE, "build.judge");

            assertEquals(absent + "    classDef active fill:#90ee90\n    class build_judge active\n", present,
                    "the present state adds only the style lines");
        }

        @Test
        @DisplayName("Should differ from the terminal bytes of the absent active state only by the mark")
        void shouldAddOnlyMarkForPresentState() {
            var absent = WorkflowDiagramGenerator.renderAscii(FIXTURE, null);

            var present = WorkflowDiagramGenerator.renderAscii(FIXTURE, "build.judge");

            assertAll(
                    () -> assertEquals(absent.lines().count() + 1, present.lines().count(),
                            "the mark adds one line to the table"),
                    () -> assertEquals(1, present.lines().filter(line -> line.contains("(ACTIVE)")).count(),
                            "the present state is marked once"),
                    () -> assertFalse(absent.contains("*build.judge"), "the absent state marks no state"));
        }
    }

    @Nested
    @DisplayName("Task state")
    class TaskState {

        @Test
        @DisplayName("Should show the role and the outcomes of a task state in the terminal table")
        void shouldShowRoleAndOutcomesInTerminalTable() {
            var rendered = WorkflowDiagramGenerator.renderAscii(FIXTURE, null);

            var block = rendered.lines().dropWhile(line -> !line.startsWith("│ build.judge "))
                    .takeWhile(line -> !line.startsWith("├") && !line.startsWith("└")).toList();
            assertAll(() -> assertEquals(2, block.size(), "the task state's block has two lines"),
                    () -> assertTrue(block.get(1).startsWith("│  task reviewer "),
                            "the second line names the task's role"),
                    () -> assertTrue(block.stream().allMatch(line -> line.contains(" │ - ")),
                            "no link leaves the task state"),
                    () -> assertTrue(block.get(0).contains("approved -> build.commit"),
                            "the first line shows the approved outcome"),
                    () -> assertTrue(block.get(1).contains("lost -> diagram.failed"),
                            "the second line shows the lost outcome"));
        }

        @Test
        @DisplayName("Should label the transitions of a task state with its role in the Mermaid diagram")
        void shouldLabelTaskTransitionsWithRole() {
            var rendered = WorkflowDiagramGenerator.renderMermaid(FIXTURE, null);

            assertAll(() -> assertTrue(rendered.contains("build_judge --> build_commit : task reviewer / approved"),
                            "the transition label names the reviewer role"),
                    () -> assertTrue(rendered.contains(
                                    "build_implement : task implementer each diagram.list-changes"),
                            "the state label names the implementer role"));
        }

        @Test
        @DisplayName("Should label a task state whose roles a primitive returns")
        void shouldLabelRoleEachTaskState() {
            var unit = DiagramFixtures.parse("role-each.pmwf", """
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
                    start decide.vote

                    state decide.vote
                        job llm decision role each diagram.list-roles
                            approved -> decide.done

                    state decide.done terminal done success
                    """);

            var rendered = WorkflowDiagramGenerator.renderMermaid(unit, null);

            assertTrue(rendered.contains("decide_vote --> decide_done : task role each diagram.list-roles / approved"),
                    "the label names the primitive that returns the roles");
        }
    }

    @Nested
    @DisplayName("Entries")
    class Entries {

        /** A sub-workflow with three entries, two of which bind the same state. */
        private static final WorkflowDefinition ENTRIES = DiagramFixtures.parse("entries.pmwf", """
                ---
                name: diagram.entries
                description: A sub-workflow with three entries written for the diagram tests.
                type: subworkflow
                icon: workflow.default
                entry: review
                entry: repair
                entry: recheck
                exit: done
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow diagram.entries version 1 format 1
                scope subworkflow
                entry review -> build.review
                entry repair -> build.repair
                entry recheck -> build.review

                state build.review
                    auto diagram.proceed
                        done -> build.done

                state build.repair
                    auto diagram.proceed
                        done -> build.review

                state build.done terminal done success
                """);

        @Test
        @DisplayName("Should draw an arrow from the start into every entry-bound state, labelled with its entry, and "
                + "no unlabelled start arrow")
        void shouldDrawEveryEntryAsStartingPoint() {
            var rendered = WorkflowDiagramGenerator.renderMermaid(ENTRIES, null);

            assertAll(() -> assertTrue(rendered.contains("[*] --> build_review : entry review\n"),
                            "the review entry has its start arrow"),
                    () -> assertTrue(rendered.contains("[*] --> build_repair : entry repair\n"),
                            "the repair entry has its start arrow"),
                    () -> assertTrue(rendered.contains("[*] --> build_review : entry recheck\n"),
                            "the recheck entry has its start arrow"),
                    () -> assertEquals(3, rendered.lines().filter(line -> line.contains("[*] -->")).count(),
                            "exactly the three entries draw a start arrow"));
        }

        @Test
        @DisplayName("Should name every entry that binds a state in its Entered from column, before its sources")
        void shouldNameEntriesInEnteredFrom() {
            var rendered = WorkflowDiagramGenerator.renderAsciiDocTables(ENTRIES);

            assertAll(() -> assertTrue(rendered.contains("entry `review`, entry `recheck`, `build.repair`"),
                            "the entries come before the source state"),
                    () -> assertTrue(rendered.contains("|entry `repair`\n"), "the repair state is entered from repair"),
                    () -> assertFalse(rendered.contains("|start"), "no state is entered from a bare start"));
        }
    }

    @Nested
    @DisplayName("Mermaid identifiers")
    class MermaidIdentifiers {

        @Test
        @DisplayName("Should give colliding state identifiers distinct nodes in declaration order")
        void shouldSeparateCollidingStateIdentifiers() {
            var unit = DiagramFixtures.parse("collision.pmwf", """
                    ---
                    name: diagram.collision
                    description: A unit written for the tests of pm-workflow.
                    type: system
                    icon: workflow.default
                    modification_date: 2026-01-15
                    version: 0.1.0
                    author: plan-marshall
                    ---
                    workflow diagram.collision version 1 format 1
                    scope workspace
                    start build.judge

                    state build.judge
                        auto diagram.proceed
                            done -> build-judge

                    state build-judge
                        auto diagram.proceed
                            done -> build_judge

                    state build_judge
                        auto diagram.proceed
                            done -> build.judge
                    """);

            var rendered = WorkflowDiagramGenerator.renderMermaid(unit, "build_judge");

            assertAll(() -> assertTrue(rendered.contains("state \"build.judge\" as build_judge\n"),
                            "the first state keeps the plain node"),
                    () -> assertTrue(rendered.contains("state \"build-judge\" as build_judge_2\n"),
                            "the second state gets the node suffix _2"),
                    () -> assertTrue(rendered.contains("state \"build_judge\" as build_judge_3\n"),
                            "the third state gets the node suffix _3"),
                    () -> assertTrue(rendered.contains("build_judge --> build_judge_2 : "),
                            "the first link joins the nodes one and two"),
                    () -> assertTrue(rendered.contains("build_judge_2 --> build_judge_3 : "),
                            "the second link joins the nodes two and three"),
                    () -> assertTrue(rendered.contains("build_judge_3 --> build_judge : "),
                            "the third link joins the nodes three and one"),
                    () -> assertTrue(rendered.contains("[*] --> build_judge\n"), "the start arrow enters node one"),
                    () -> assertTrue(rendered.endsWith("class build_judge_3 active\n"),
                            "the active style marks the third node"));
        }

        @Test
        @DisplayName("Should give a phase composite an identifier no state holds, never reusing an allocated one")
        void shouldSeparatePhaseFromStateAlias() {
            var unit = DiagramFixtures.parse("phase-collision.pmwf", """
                    ---
                    name: phase-5-execute
                    description: A unit written for the tests of pm-workflow.
                    type: subworkflow
                    icon: phase.execute
                    modification_date: 2026-01-15
                    version: 0.1.0
                    author: plan-marshall
                    ---
                    workflow phase-5-execute version 1 format 1
                    scope subworkflow
                    start phase.phase-5-execute

                    state phase.phase-5-execute
                        auto diagram.proceed
                            done -> execute.end

                    state execute.end terminal done success
                    """);

            var rendered = WorkflowDiagramGenerator.renderMermaid(unit, "execute.end");

            assertAll(() -> assertTrue(rendered.contains("state \"phase.phase-5-execute\" as phase_phase_5_execute\n"),
                            "the state keeps the plain node identifier"),
                    () -> assertTrue(rendered.contains("    state phase_phase_5_execute_2 {\n"),
                            "the phase composite takes the suffix _2"),
                    () -> assertTrue(rendered.contains("        state \"execute.end\" as execute_end\n"),
                            "the end state sits inside the composite"),
                    () -> assertTrue(rendered.contains("        phase_phase_5_execute --> execute_end : "),
                            "the link joins the state to the end state"),
                    () -> assertTrue(rendered.contains("    [*] --> phase_phase_5_execute\n"),
                            "the start arrow enters the state's node"),
                    () -> assertTrue(rendered.endsWith("    class execute_end active\n"),
                            "the active style marks the end state"));
        }

        @Test
        @DisplayName("Should give an undeclared target a node of its own after the declared states")
        void shouldSeparateUndeclaredTarget() {
            var unit = DiagramFixtures.parse("undeclared.pmwf", """
                    ---
                    name: diagram.undeclared
                    description: A unit written for the tests of pm-workflow.
                    type: system
                    icon: workflow.default
                    modification_date: 2026-01-15
                    version: 0.1.0
                    author: plan-marshall
                    ---
                    workflow diagram.undeclared version 1 format 1
                    scope workspace
                    start build_missing

                    state build_missing
                        auto diagram.proceed
                            done -> build.missing
                    """);

            var rendered = WorkflowDiagramGenerator.renderMermaid(unit, null);

            assertAll(() -> assertTrue(rendered.contains("state \"build_missing\" as build_missing\n"),
                            "the declared state keeps the plain node"),
                    () -> assertTrue(rendered.contains("build_missing --> build_missing_2 : "),
                            "the undeclared target gets the node _2"));
        }
    }

    @Nested
    @DisplayName("Instance forms")
    class InstanceForms {

        private final PlanInstance instance = DiagramFixtures.instance();

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.workflow.diagram.WorkflowDiagramGeneratorTest#instanceForms")
        @DisplayName("Should equal the golden file byte for byte")
        void shouldEqualGoldenFile(String form, String golden, InstanceForm render) {
            var expected = DiagramFixtures.read(golden).getBytes(StandardCharsets.UTF_8);

            var rendered = render.apply(instance, null).getBytes(StandardCharsets.UTF_8);

            assertArrayEquals(expected, rendered, "the rendered bytes equal the golden file");
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.workflow.diagram.WorkflowDiagramGeneratorTest#instanceForms")
        @DisplayName("Should give identical bytes on a second rendering and end every line with a line feed alone")
        void shouldRenderIdenticalBytesTwice(String form, String golden, InstanceForm render) {
            var first = render.apply(instance, null);

            var second = render.apply(DiagramFixtures.instance(), null);

            assertAll(form, () -> assertArrayEquals(first.getBytes(StandardCharsets.UTF_8),
                            second.getBytes(StandardCharsets.UTF_8), "a second rendering gives identical bytes"),
                    () -> assertFalse(first.contains("\r"), "no carriage return appears"),
                    () -> assertTrue(first.endsWith("\n"), "the text ends with a line feed"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.workflow.diagram.WorkflowDiagramGeneratorTest#instanceForms")
        @DisplayName("Should name every composed file of the version beside the pruned elements and the waived gates")
        void shouldNameTheComposedSet(String form, String golden, InstanceForm render) {
            var composed = DiagramFixtures.instanceWithComposedFile();
            var entry = InstanceAnnotations.of(composed, null).composed().stream()
                    .filter(file -> "phase-x".equals(file.unit())).findFirst().orElseThrow();

            var rendered = render.apply(composed, null);

            assertAll(form,
                    () -> assertTrue(rendered.contains("instance/phase-x.v3.pmwf"),
                            "the rendering names the composed file"),
                    () -> assertTrue(rendered.contains(entry.digest()), "the rendering names the file's digest"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.workflow.diagram.WorkflowDiagramGeneratorTest#instanceForms")
        @DisplayName("Should name every pruned element with its reason and source fact and every waived gate with its "
                + "waiver id")
        void shouldNameSameAnnotations(String form, String golden, InstanceForm render) {
            var rendered = render.apply(instance, null);

            assertAll(form, Stream.concat(
                    DiagramFixtures.PRUNED.stream().flatMap(pruned -> Stream.of(pruned.element().wireName(),
                            pruned.id(), pruned.reason().wireName(), pruned.sourceFact())),
                    Stream.of(DiagramFixtures.WAIVED_GATE, DiagramFixtures.WAIVER_ID, "plan diagram-fixture v3 (plan)"))
                    .map(expected -> () -> assertTrue(rendered.contains(expected),
                            "the rendering names each annotation value")));
        }

        @Test
        @DisplayName("Should style the active state in the instance Mermaid diagram")
        void shouldStyleActiveStateInMermaid() {
            var rendered = WorkflowDiagramGenerator.renderInstanceMermaid(instance,
                    DiagramFixtures.WAIVED_GATE);

            assertAll(() -> assertTrue(rendered.contains("""
                                classDef active fill:#90ee90
                                class finalize_merge_gate active
                            """), "the instance diagram styles the active gate"),
                    () -> assertFalse(WorkflowDiagramGenerator.renderInstanceMermaid(instance, null)
                            .contains("classDef"), "no style without an active state"));
        }

        @Test
        @DisplayName("Should name the active state in the instance AsciiDoc tables")
        void shouldNameActiveStateInAsciiDoc() {
            var rendered = WorkflowDiagramGenerator.renderInstanceAsciiDocTables(instance,
                    DiagramFixtures.WAIVED_GATE);

            assertAll(() -> assertTrue(rendered.contains("|Active state\n|`finalize.merge-gate`\n"),
                            "the tables name the active merge gate"),
                    () -> assertTrue(WorkflowDiagramGenerator.renderInstanceAsciiDocTables(instance, null)
                            .contains("|Active state\n|-\n"), "no active state is named"));
        }

        @Test
        @DisplayName("Should mark the active state in the instance terminal tables")
        void shouldMarkActiveStateInTerminalTable() {
            var rendered = WorkflowDiagramGenerator.renderInstanceAscii(instance,
                    DiagramFixtures.WAIVED_GATE);

            assertAll(() -> assertTrue(rendered.contains("│ *finalize.merge-gate "),
                            "the active merge gate's row is starred"),
                    () -> assertEquals(1, rendered.lines().filter(line -> line.contains("(ACTIVE)")).count(),
                            "the active mark appears on one line"),
                    () -> assertFalse(WorkflowDiagramGenerator.renderInstanceAscii(instance, null)
                            .contains("(ACTIVE)"), "no mark without an active state"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.workflow.diagram.WorkflowDiagramGeneratorTest#instanceForms")
        @DisplayName("Should refuse an active state the instance does not have, a pruned state included")
        @SuppressWarnings("java:S5778") // the lambdas name the refused call; hoisting its argument hides the case
        void shouldRefuseUnknownActiveState(String form, String golden, InstanceForm render) {
            assertAll(form,
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> render.apply(instance,
                                    "finalize.unknown-" + Generators.longs(1, Long.MAX_VALUE).next()),
                            "an unknown active state is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> render.apply(instance, "finalize.merge-dispatch"),
                            "a pruned active state is refused"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.workflow.diagram.WorkflowDiagramGeneratorTest#instanceForms")
        @DisplayName("Should refuse a missing instance")
        void shouldRefuseMissingInstance(String form, String golden, InstanceForm render) {
            assertThrows(NullPointerException.class, () -> render.apply(null, null),
                    "the instance form refuses a missing instance");
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.workflow.diagram.WorkflowDiagramGeneratorTest#instanceForms")
        @DisplayName("Should render identical bytes for the present active state on a second rendering")
        void shouldRenderPresentStateStably(String form, String golden, InstanceForm render) {
            var first = render.apply(instance, DiagramFixtures.WAIVED_GATE);

            var second = render.apply(DiagramFixtures.instance(), DiagramFixtures.WAIVED_GATE);

            assertAll(form,
                    () -> assertEquals(first, second, "the present state renders stable bytes"),
                    () -> assertNotEquals(first, render.apply(instance, null), "the present state differs from the absent one"));
        }

        @Test
        @DisplayName("Should add exactly the two style lines to the instance Mermaid bytes of the absent active state")
        void shouldAddOnlyStyleLinesForPresentState() {
            var absent = WorkflowDiagramGenerator.renderInstanceMermaid(instance, null);

            var present = WorkflowDiagramGenerator.renderInstanceMermaid(instance, DiagramFixtures.WAIVED_GATE);

            var styleLines = "    classDef active fill:#90ee90\n    class finalize_merge_gate active\n";

            assertAll(
                    () -> assertTrue(present.contains(styleLines), "the present state adds the style lines"),
                    () -> assertEquals(absent, present.replace(styleLines, ""),
                            "the present state adds only the style lines"));
        }

        @Test
        @DisplayName("Should name the present active state in the instance AsciiDoc bytes where the absent one shows -")
        void shouldNameOnlyThePresentStateInAsciiDoc() {
            var absent = WorkflowDiagramGenerator.renderInstanceAsciiDocTables(instance, null);

            var present = WorkflowDiagramGenerator.renderInstanceAsciiDocTables(instance, DiagramFixtures.WAIVED_GATE);

            assertEquals(absent.replace("|Active state\n|-\n", "|Active state\n|`finalize.merge-gate`\n"), present,
                    "only the active state cell differs");
        }

        @Test
        @DisplayName("Should leave out the annotations of an instance that prunes and waives nothing")
        void shouldOmitEmptyAnnotations() {
            var bare = bareInstance();

            var mermaid = WorkflowDiagramGenerator.renderInstanceMermaid(bare, null);
            var asciiDoc = WorkflowDiagramGenerator.renderInstanceAsciiDocTables(bare, null);
            var terminal = WorkflowDiagramGenerator.renderInstanceAscii(bare, null);

            assertAll(() -> assertFalse(mermaid.contains("instance_pruned"), "Mermaid draws no pruned composite"),
                    () -> assertFalse(mermaid.contains("instance_waived"), "Mermaid draws no waived composite"),
                    () -> assertFalse(asciiDoc.contains("pruned elements"), "AsciiDoc has no pruned-elements table"),
                    () -> assertFalse(asciiDoc.contains("waived gates"), "AsciiDoc has no waived-gates table"),
                    () -> assertFalse(terminal.contains("Source fact"), "the terminal has no pruned table"),
                    () -> assertFalse(terminal.contains("Waiver id"), "the terminal has no waived-gate table"),
                    () -> assertTrue(asciiDoc.contains("|Lane\n|-\n"), "AsciiDoc shows the absent lane as -"),
                    () -> assertTrue(terminal.contains("│ Posture      │ -"),
                            "the terminal shows the absent posture as -"));
        }

        @Test
        @DisplayName("Should give the annotations Mermaid identifiers that no state of the unit can hold")
        void shouldSeparateAnnotationIdentifiersFromUnit() {
            var source = """
                    ---
                    name: plan
                    description: A unit written for the tests of pm-workflow.
                    type: workflow
                    icon: workflow.default
                    modification_date: 2026-01-15
                    version: 0.1.0
                    author: plan-marshall
                    ---
                    workflow plan version 3 format 1
                    scope plan
                    start instance.pruned

                    state instance.pruned
                        auto diagram.proceed
                            done -> instance-pruned

                    state instance-pruned
                        auto diagram.proceed
                            done -> instance_waived_1
                    """;
            var unit = DiagramFixtures.parse("annotation-collision.pmwf", source);

            var rendered = WorkflowDiagramGenerator.renderInstanceMermaid(
                    DiagramFixtures.instance(unit, source), null);

            assertAll(() -> assertTrue(rendered.contains("state \"instance-pruned\" as instance_pruned_2\n"),
                            "the second unit state gets the suffix _2"),
                    () -> assertTrue(rendered.contains("instance_pruned --> instance_pruned_2 : "),
                            "the unit link joins the two unit states"),
                    () -> assertTrue(rendered.contains("state \"pruned\" as instance_pruned_5 {\n"),
                            "the pruned composite takes the free _5"),
                    () -> assertTrue(rendered.contains("as instance_pruned_1\n"),
                            "the first pruned element takes _1"),
                    () -> assertTrue(rendered.contains("as instance_pruned_2_2\n"),
                            "the second pruned element takes _2_2"),
                    () -> assertTrue(rendered.contains("state \"waived gates\" as instance_waived {\n"),
                            "the waived composite keeps its plain node"),
                    () -> assertTrue(rendered.contains("as instance_waived_1_5\n"),
                            "the waived gate takes the free _1_5"));
        }

        @Test
        @DisplayName("Should escape a double quote, a line break and a hash in the text of a label")
        void shouldEscapeLabelText() {
            var fixture = DiagramFixtures.instance();
            var header = fixture.header();
            var hostile = new PlanInstanceHeader(header.planId(), header.version(), header.event(),
                    header.composedAt(), header.inputs(), header.lane(), header.posture(), header.steps(),
                    List.of(new PrunedElement(PrunedElement.Kind.STEP, "default:\"quoted\"\nstep",
                            PruneReason.LOCAL_ONLY, "fact #1;\r\nline")),
                    List.of(), List.of(new WaivedGate("gate \"x\"\nnext", "W-1")));
            var hostileLabels = new PlanInstance(fixture.version(), hostile, fixture.unit(), fixture.text(),
                    List.of(), null);

            var rendered = WorkflowDiagramGenerator.renderInstanceMermaid(hostileLabels, null);

            assertAll(
                    () -> assertTrue(rendered.contains("state \"step default:#quot;quoted#quot; step: local_only "
                            + "(fact #35;1; line)\" as instance_pruned_1\n"), "the pruned label escapes quote and hash"),
                    () -> assertTrue(rendered.contains("state \"gate #quot;x#quot; next: waived W-1\" as "
                            + "instance_waived_1\n"), "the waived label escapes the quote"),
                    () -> assertTrue(rendered.lines().filter(line -> line.contains(" as instance_"))
                                    .allMatch(line -> line.chars().filter(character -> character == '"').count() == 2),
                            "each annotation line holds two quotes only"));
        }

        @Test
        @DisplayName("Should write the front matter title as a YAML double-quoted scalar, a colon kept, a backslash "
                + "and a double quote escaped")
        void shouldQuoteFrontMatterTitle() {
            var rendered = WorkflowDiagramGenerator.renderInstanceMermaid(withPlanId("a: \"b\" \\c"),
                    null);

            assertEquals("---\ntitle: \"plan a: \\\"b\\\" \\\\c v3 (plan)\"\n---\n", frontMatter(rendered),
                    "the title is an escaped double-quoted scalar");
        }

        @Test
        @DisplayName("Should quote a plain title without escaping anything in it")
        void shouldQuotePlainTitle() {
            var planId = WorkflowGenerators.identifiers(1, 8).next();
            var rendered = WorkflowDiagramGenerator.renderInstanceMermaid(withPlanId(planId), null);

            assertEquals("---\ntitle: \"plan " + planId + " v3 (plan)\"\n---\n", frontMatter(rendered),
                    "the plain title is quoted without escapes");
        }

        private PlanInstance withPlanId(String planId) {
            var header = instance.header();
            var renamed = new PlanInstanceHeader(planId, header.version(), header.event(), header.composedAt(),
                    header.inputs(), header.lane(), header.posture(), header.steps(), header.pruned(),
                    header.policyCalls(), header.waivedGates());
            return new PlanInstance(instance.version(), renamed, instance.unit(), instance.text(),
                    instance.units(), null);
        }

        private static String frontMatter(String rendered) {
            return rendered.substring(0, rendered.indexOf("stateDiagram-v2"));
        }

        @Test
        @DisplayName("Should keep the AsciiDoc tables well-formed for a cell with a pipe, a line feed or a CRLF")
        void shouldEscapeAsciiDocCellText() {
            var rendered = WorkflowDiagramGenerator.renderInstanceAsciiDocTables(hostileInstance(),
                    null);
            var expectedDelimiters = WorkflowDiagramGenerator.renderInstanceAsciiDocTables(instance, null)
                    .lines().filter("|==="::equals).count();

            assertAll(
                    () -> assertEquals(expectedDelimiters, rendered.lines().filter("|==="::equals).count(),
                            "the hostile cells add no table delimiter"),
                    () -> assertTrue(rendered.contains("|`default:a\\|b c`\n|`local_only`\n|`fact \\| next line`\n"),
                            "the pruned cells escape pipe and line feed"),
                    () -> assertTrue(rendered.contains("|`x \\|===`\n|`W\\|1`\n"), "the waived cells escape the pipe"),
                    () -> assertFalse(rendered.contains("\r"), "no carriage return remains in AsciiDoc"));
        }

        @Test
        @DisplayName("Should keep the box of the terminal tables for a cell with a pipe, a line feed or a CRLF")
        void shouldKeepTerminalBoxForCellText() {
            var rendered = WorkflowDiagramGenerator.renderInstanceAscii(hostileInstance(), null);

            var misaligned = Stream.of(rendered.split("\n\n")).filter(block -> block.lines()
                    .mapToInt(line -> line.codePointCount(0, line.length())).distinct().count() != 1).toList();

            assertAll(() -> assertEquals(List.of(), misaligned, "every block of the box has aligned lines"),
                    () -> assertTrue(rendered.contains("│ step    │ default:a|b c │ local_only │ fact | next line │\n"),
                            "the pruned row flattens the line feeds"),
                    () -> assertTrue(rendered.contains("│ x |=== │ W|1       │\n"), "the waived row flattens the line feed"),
                    () -> assertFalse(rendered.contains("\r"), "no carriage return remains in the box"));
        }

        @Test
        @DisplayName("Should replace a C1 control character in a text of the header in every form")
        void shouldReplaceC1ControlCharacters() {
            var header = instance.header();
            var hostile = new PlanInstanceHeader(header.planId(), header.version(), header.event(),
                    header.composedAt(), header.inputs(), header.lane(), header.posture(), header.steps(),
                    List.of(new PrunedElement(PrunedElement.Kind.STEP, "default:x", PruneReason.LOCAL_ONLY,
                            "fact\u009B[31m\u0080end")),
                    List.of(), List.of());
            var c1Instance = new PlanInstance(instance.version(), hostile, instance.unit(), instance.text(),
                    instance.units(), null);

            var terminal = WorkflowDiagramGenerator.renderInstanceAscii(c1Instance, null);
            var asciiDoc = WorkflowDiagramGenerator.renderInstanceAsciiDocTables(c1Instance, null);
            var mermaid = WorkflowDiagramGenerator.renderInstanceMermaid(c1Instance, null);

            assertAll(
                    () -> assertTrue(terminal.contains("│ fact [31m end │"), "the terminal replaces the C1 characters"),
                    () -> assertTrue(asciiDoc.contains("|`fact [31m end`\n"), "AsciiDoc replaces the C1 characters"),
                    () -> assertTrue(mermaid.contains("(fact [31m end)"), "Mermaid replaces the C1 characters"),
                    () -> assertTrue(Stream.of(terminal, asciiDoc, mermaid)
                            .noneMatch(form -> form.chars().anyMatch(character -> character >= 0x80
                                    && character <= 0x9F)), "no C1 control character may remain"));
        }

        private PlanInstance hostileInstance() {
            var header = instance.header();
            var hostile = new PlanInstanceHeader(header.planId(), header.version(), header.event(),
                    header.composedAt(), header.inputs(), header.lane(), header.posture(), header.steps(),
                    List.of(new PrunedElement(PrunedElement.Kind.STEP, "default:a|b\nc", PruneReason.LOCAL_ONLY,
                            "fact |\r\nnext\u2028line")),
                    List.of(), List.of(new WaivedGate("x\n|===", "W|1")));
            return new PlanInstance(instance.version(), hostile, instance.unit(), instance.text(),
                    instance.units(), null);
        }

        private static PlanInstance bareInstance() {
            var fixture = DiagramFixtures.instance();
            var header = fixture.header();
            var bare = new PlanInstanceHeader(header.planId(), header.version(), header.event(), header.composedAt(),
                    header.inputs(), null, null, header.steps(), List.of(), List.of(), List.of());
            return new PlanInstance(fixture.version(), bare, fixture.unit(), fixture.text(), List.of(), null);
        }
    }

    static Stream<Arguments> instanceForms() {
        return Stream.of(
                Arguments.of("Mermaid", DiagramFixtures.INSTANCE_MERMAID_GOLDEN,
                        (InstanceForm) WorkflowDiagramGenerator::renderInstanceMermaid),
                Arguments.of("AsciiDoc", DiagramFixtures.INSTANCE_ASCIIDOC_GOLDEN,
                        (InstanceForm) WorkflowDiagramGenerator::renderInstanceAsciiDocTables),
                Arguments.of("terminal", DiagramFixtures.INSTANCE_ASCII_GOLDEN,
                        (InstanceForm) WorkflowDiagramGenerator::renderInstanceAscii));
    }

    /** One instance form of the generator. */
    @FunctionalInterface
    interface InstanceForm {

        String apply(PlanInstance instance, @Nullable String activeState);
    }

    @Nested
    @DisplayName("Link table")
    class LinkTable {

        @Test
        @DisplayName("Should print every parameter type and escape the cell separator")
        void shouldPrintEveryParameterType() {
            var unit = DiagramFixtures.parse("parameters.pmwf", """
                    ---
                    name: diagram.parameters
                    description: A unit written for the tests of pm-workflow.
                    type: system
                    icon: workflow.default
                    modification_date: 2026-01-15
                    version: 0.1.0
                    author: plan-marshall
                    ---
                    workflow diagram.parameters version 1 format 1
                    scope workspace
                    start setup.choose

                    state setup.choose
                        link fix fix:lint (choice: enum[FIX|SUPPRESS], body: schema[fix-plan], count: int[0..5], \
                    size: int, items: list<text>, note: text[1..80]?)
                            do setup.fix
                                done -> setup.choose
                    """);

            var rendered = WorkflowDiagramGenerator.renderAsciiDocTables(unit);

            assertTrue(rendered.contains("|`choice: enum[FIX\\|SUPPRESS]`, `body: schema[fix-plan]`, "
                            + "`count: int[0..5]`, `size: int`, `items: list<text>`, `note: text[1..80]?`\n"),
                    "the cell prints every type, the pipe escaped");
        }
    }
}
