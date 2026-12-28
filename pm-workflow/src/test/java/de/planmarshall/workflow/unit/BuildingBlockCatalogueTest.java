/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.unit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.FreeParam;
import de.planmarshall.core.spi.Primitive;
import de.planmarshall.core.spi.PrimitiveOutcome;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.ast.WorkflowScope;
import de.planmarshall.workflow.dsl.GrammarClause;
import de.planmarshall.workflow.dsl.ParseResult;
import de.planmarshall.workflow.dsl.WorkflowParser;
import de.planmarshall.workflow.dsl.WorkflowPrinter;
import de.planmarshall.workflow.unit.BuildingBlockCatalogue.Block;
import de.planmarshall.workflow.unit.BuildingBlockCatalogue.Catalogue;
import de.planmarshall.workflow.unit.BuildingBlockCatalogue.Input;
import de.planmarshall.workflow.unit.UnitValidation.ProjectTarget;
import de.planmarshall.workflow.verify.ConfigKeyRegistry;

/**
 * The catalogue of building blocks (Workflow DSL § Designing a Process, items 1 and 2): generated from the primitive
 * registry, the guard kinds, the link relations and forms, the unit resolver, the effective role set, the declaration
 * bounds and the grammar clauses; every offered block is inserted into a fixture unit and passes validation; the
 * digest changes after a placing and after a version change and stays equal otherwise; and the machine scope lists no
 * project copy.
 */
@EnableGeneratorController
@DisplayName("Building block catalogue")
class BuildingBlockCatalogueTest {

    private static final String PROJECT_ID = "designer-project";

    private static Catalogue projectCatalogue(String runtimeVersion) {
        return BuildingBlockCatalogue.project(new Input(DesignerFixtures.context(), DesignerFixtures.resolver(),
                DesignerFixtures.roles(), runtimeVersion));
    }

    private static BuildingBlockCatalogue.KeywordBlock dependsOnConfig(Catalogue catalogue) {
        return catalogue.keywords().stream().filter(block -> "depends_on_config".equals(block.keyword())).findFirst()
                .orElseThrow();
    }

    private static Catalogue machineCatalogue(String runtimeVersion) {
        return BuildingBlockCatalogue.machine(new Input(DesignerFixtures.context(), DesignerFixtures.resolver(),
                DesignerFixtures.roles(), runtimeVersion));
    }

    @Nested
    @DisplayName("Registries")
    class Registries {

        @Test
        @DisplayName("lists every primitive id of the registry with its parameter record, outcomes and uses")
        void listsEveryPrimitive() {
            var catalogue = projectCatalogue(DesignerFixtures.RUNTIME_VERSION);
            var ids = new LinkedHashSet<String>();
            DesignerFixtures.registry().ids().forEach(id -> catalogue.primitives().stream()
                    .filter(block -> block.id().equals(id)).forEach(block -> ids.add(block.id())));
            var uses = new LinkedHashSet<String>();
            catalogue.primitives().forEach(block -> uses.add(block.use().wireName()));
            var message = catalogue.primitives().stream().filter(block -> "designer.message".equals(block.id()))
                    .findFirst().orElseThrow();
            var own = catalogue.primitives().stream().filter(block -> "test.proceed".equals(block.id())).findFirst()
                    .orElseThrow();

            assertAll(
                    () -> assertEquals(DesignerFixtures.registry().ids(), ids,
                            "every registered primitive id is listed"),
                    () -> assertEquals(DesignerFixtures.registry().ids().size() * 4, catalogue.primitives().size(),
                            "every primitive is listed in every use"),
                    () -> assertEquals(Set.of("do", "auto", "job", "guard"), uses,
                            "every primitive use has blocks"),
                    () -> assertEquals(List.of("message"), message.parameters().stream()
                                    .map(BuildingBlockCatalogue.Parameter::name).toList(),
                            "the free parameter of the primitive is its parameter record"),
                    () -> assertTrue(message.parameters().getFirst().free(),
                            "the message parameter is a free parameter"),
                    () -> assertEquals(List.of("done"), message.outcomes().stream()
                                    .map(BuildingBlockCatalogue.Outcome::wireName).toList(),
                            "the primitive's outcome is listed"),
                    () -> assertEquals(List.of("done"), own.outcomes().stream()
                                    .map(BuildingBlockCatalogue.Outcome::wireName).toList(),
                            "a parameterless primitive lists its outcome"));
        }

        @Test
        @DisplayName("lists every role of the effective role set with its class")
        void listsEveryRole() {
            var catalogue = projectCatalogue(DesignerFixtures.RUNTIME_VERSION);
            var roles = DesignerFixtures.roles();

            assertAll(
                    () -> assertEquals(roles.effective().keySet(),
                            catalogue.roles().stream().map(BuildingBlockCatalogue.RoleBlock::name)
                                    .collect(Collectors.toCollection(LinkedHashSet::new)),
                            "every effective role is listed"),
                    () -> assertTrue(catalogue.roles().stream().anyMatch(role -> "worker".equals(role.name())
                            && "writer".equals(role.roleClass())), "the worker role carries its class"),
                    () -> assertTrue(catalogue.roles().stream().anyMatch(role -> "reviewer".equals(role.name())
                            && "read_only".equals(role.roleClass())), "the reviewer role carries its class"));
        }

        @Test
        @DisplayName("lists every sub-workflow of the loader with name, description, entries and exits")
        void listsEverySubWorkflow() {
            var catalogue = projectCatalogue(DesignerFixtures.RUNTIME_VERSION);
            var expected = DesignerFixtures.resolver().resolved().values().stream()
                    .map(UnitResolver.Resolved::unit)
                    .filter(unit -> unit.scope() == WorkflowScope.SUBWORKFLOW)
                    .map(WorkflowDefinition::id).toList();
            var listed = catalogue.subWorkflows().stream().map(BuildingBlockCatalogue.SubWorkflowBlock::id).toList();
            var init = catalogue.subWorkflows().stream().filter(unit -> "phase-1-init".equals(unit.id())).findFirst()
                    .orElseThrow();

            assertAll(
                    () -> assertEquals(expected, listed, "every loader sub-workflow is listed in its order"),
                    () -> assertEquals("phase-1-init", init.name(), "the unit is shown by its frontmatter name"),
                    () -> assertTrue(init.description().contains("init phase"),
                            "the unit is shown by its frontmatter description"),
                    () -> assertEquals(List.of("start"),
                            init.entries().stream().map(BuildingBlockCatalogue.InterfaceEntry::name).toList(),
                            "the entries of the frontmatter are listed"),
                    () -> assertEquals(List.of("deep", "light", "land", "adopt"), init.exits(),
                            "the exits of the frontmatter are listed"),
                    () -> assertEquals(1, init.calls().size(), "one call template is offered per entry"));
        }

        @Test
        @DisplayName("lists every grammar keyword and clause with a template")
        void listsEveryGrammarKeyword() {
            var catalogue = projectCatalogue(DesignerFixtures.RUNTIME_VERSION);
            var keywords = catalogue.keywords().stream().map(BuildingBlockCatalogue.KeywordBlock::keyword).toList();
            var expected = WorkflowParser.clauses().stream().map(GrammarClause::keyword).toList();

            assertAll(
                    () -> assertEquals(expected, keywords, "every grammar clause keyword is listed"),
                    () -> assertTrue(catalogue.keywords().stream().allMatch(block -> !block.template().isBlank()),
                            "every keyword carries a template"),
                    () -> assertEquals(1, catalogue.guards().stream().filter(block -> "in_worktree".equals(block.id()))
                            .count(), "the guard condition kinds are listed"));
        }

        @Test
        @DisplayName("the depends_on_config template names a key and a value of the registry, or is not offered")
        void dependsOnConfigNeedsANameableKey() {
            var without = BuildingBlockCatalogue.project(new Input(DesignerFixtures.context(ConfigKeyRegistry.empty()),
                    DesignerFixtures.resolver(), DesignerFixtures.roles(), DesignerFixtures.RUNTIME_VERSION));

            assertAll(
                    () -> assertEquals("depends_on_config [project.review.mode=strict]",
                            dependsOnConfig(projectCatalogue(DesignerFixtures.RUNTIME_VERSION)).template(),
                            "the template names the first nameable key"),
                    () -> assertNull(dependsOnConfig(without).template(),
                            "no template is formed without a nameable key"));
        }

        @Test
        @DisplayName("a quorum keyword is not offered when the role set has fewer than two roles")
        void quorumNeedsTwoRoles() {
            var catalogue = BuildingBlockCatalogue.project(new Input(DesignerFixtures.context(),
                    DesignerFixtures.resolver(), DesignerFixtures.singleRole(), DesignerFixtures.RUNTIME_VERSION));
            var quorum = catalogue.keywords().stream().filter(block -> "quorum".equals(block.keyword())).findFirst()
                    .orElseThrow();

            assertAll(
                    () -> assertNull(quorum.template(), "the quorum template cannot be formed"),
                    () -> assertFalse(catalogue.blocks().stream().anyMatch(block ->
                                    "keyword".equals(block.kind()) && "quorum".equals(block.id())),
                            "the unformable quorum block is not offered"));
        }

        @Test
        @DisplayName("lists every link relation and form and the declaration bounds")
        void listsRelationsFormsAndDeclarations() {
            var catalogue = projectCatalogue(DesignerFixtures.RUNTIME_VERSION);
            var relations = catalogue.linkRelations().stream()
                    .map(BuildingBlockCatalogue.LinkRelationBlock::relation).toList();
            var forms = catalogue.linkForms().stream().map(BuildingBlockCatalogue.LinkFormBlock::form).toList();

            assertAll(
                    () -> assertEquals(List.of("next", "alt", "retry", "fix", "loop_back", "submit", "escalate",
                            "consult", "abort"), relations, "every link relation is listed"),
                    () -> assertEquals(List.of("submit", "noop"), forms, "every link form is listed"),
                    () -> assertTrue(catalogue.linkRelations().stream().anyMatch(relation ->
                                    "consult".equals(relation.relation()) && !relation.declarable()),
                            "an engine-owned relation is not declarable"),
                    () -> assertEquals(4, catalogue.declarations().stream().filter(block ->
                                    "adjudicate.decisions".equals(block.unitId())).count(),
                            "the declaration schema of a unit is listed"));
        }
    }

    @Nested
    @DisplayName("Templates")
    class Templates {

        @Test
        @DisplayName("every offered block inserted into a fixture unit passes validation")
        void everyBlockPassesValidation() {
            var catalogue = projectCatalogue(DesignerFixtures.RUNTIME_VERSION);
            var failures = new ArrayList<String>();
            for (var block : catalogue.blocks()) {
                var fixture = Fixture.forBlock(block, catalogue);
                var result = UnitValidation.validate(DesignerFixtures.validationRequest(fixture.name(), fixture.text(),
                        fixture.origin(), new ProjectTarget(DesignerFixtures.project(PROJECT_ID,
                                DesignerFixtures.resolver()))));
                if (!result.valid()) {
                    failures.add(block.kind() + ":" + block.id() + " -> " + result.findings());
                }
            }

            assertEquals(List.of(), failures, "every offered block passes validation");
        }
    }

    @Nested
    @DisplayName("Digest and scopes")
    class DigestAndScopes {

        @Test
        @DisplayName("the digest is a SHA-256 and stays equal for unchanged inputs")
        void digestEqualControl() {
            var version = Generators.letterStrings(3, 9).next();
            var first = projectCatalogue(version);
            var second = projectCatalogue(version);

            assertAll(
                    () -> assertEquals(64, first.digest().length(), "the digest is a SHA-256 hex string"),
                    () -> assertEquals(first.digest(), second.digest(),
                            "unchanged inputs keep the digest equal"));
        }

        @Test
        @DisplayName("the digest changes after a version change and after a placing")
        void digestChangesAfterUpgradeAndPlacing() {
            var version = Generators.letterStrings(3, 9).next();
            var upgraded = projectCatalogue(version + "-next");
            var base = projectCatalogue(version);
            var placedText = WorkflowPrinter.print(DesignerFixtures.defaultUnits().get("replan"))
                    .replace("description: A unit written for the invariant and unit-loader tests.",
                            "description: A placed copy of the re-planning unit.");
            assertTrue(placedText.contains("A placed copy"), "the placed fixture copy changes its description");
            var placedUnit = parse("replan.pmwf", placedText, UnitOrigin.PROJECT);
            var resolver = DesignerFixtures.resolver(Map.of(), Map.of("replan", placedUnit));
            var afterPlacing = BuildingBlockCatalogue.project(new Input(DesignerFixtures.context(), resolver,
                    DesignerFixtures.roles(), version));

            assertAll(
                    () -> assertNotEquals(base.digest(), upgraded.digest(),
                            "a version change changes the digest"),
                    () -> assertNotEquals(base.digest(), afterPlacing.digest(),
                            "a placing changes the digest"));
        }

        @Test
        @DisplayName("the machine scope lists no project copy and uses the machine role set")
        void machineScopeListsNoProjectCopy() {
            var template = WorkflowPrinter.print(DesignerFixtures.defaultUnits().get("replan"));
            var machineCopy = parse("replan.pmwf", template.replace("description: A unit written for the invariant",
                    "description: A machine copy of the invariant"), UnitOrigin.MACHINE);
            var projectCopy = parse("replan.pmwf", template.replace("description: A unit written for the invariant",
                    "description: A project copy of the invariant"), UnitOrigin.PROJECT);
            var resolver = DesignerFixtures.resolver(Map.of("replan", machineCopy), Map.of("replan", projectCopy));
            var input = new Input(DesignerFixtures.context(), resolver, DesignerFixtures.roles(),
                    DesignerFixtures.RUNTIME_VERSION);
            var machine = BuildingBlockCatalogue.machine(input);
            var project = BuildingBlockCatalogue.project(input);
            var machineReplan = machine.subWorkflows().stream().filter(unit -> "replan".equals(unit.id()))
                    .findFirst().orElseThrow();
            var projectReplan = project.subWorkflows().stream().filter(unit -> "replan".equals(unit.id()))
                    .findFirst().orElseThrow();

            assertAll(
                    () -> assertEquals("machine", machineReplan.level(),
                            "the machine scope lists the machine copy at its level"),
                    () -> assertTrue(machineReplan.description().contains("machine copy"),
                            "the machine scope lists the machine copy"),
                    () -> assertFalse(machineReplan.description().contains("project copy"),
                            "the machine scope lists no project copy"),
                    () -> assertEquals("project", projectReplan.level(),
                            "the project scope lists the project copy at its level"),
                    () -> assertTrue(projectReplan.description().contains("project copy"),
                            "the project scope resolves the project's copy"),
                    () -> assertTrue(machineCatalogue(DesignerFixtures.RUNTIME_VERSION).blocks().size()
                            > 0, "the machine catalogue offers some blocks"));
        }

        @Test
        @DisplayName("the project scope lists the project copy of a unit and its resolved level")
        void projectScopeResolvesProjectCopy() {
            var template = WorkflowPrinter.print(DesignerFixtures.defaultUnits().get("replan"));
            var projectCopy = parse("replan.pmwf", template.replace("description: A unit written for the invariant",
                    "description: A project copy of the invariant"), UnitOrigin.PROJECT);
            var resolver = DesignerFixtures.resolver(Map.of(), Map.of("replan", projectCopy));
            var catalogue = BuildingBlockCatalogue.project(new Input(DesignerFixtures.context(), resolver,
                    DesignerFixtures.roles(), DesignerFixtures.RUNTIME_VERSION));
            var replan = catalogue.subWorkflows().stream().filter(unit -> "replan".equals(unit.id())).findFirst()
                    .orElseThrow();

            assertAll(
                    () -> assertEquals("project", replan.level(), "the project copy is the level in force"),
                    () -> assertTrue(replan.description().contains("project copy"),
                            "the project scope lists the project copy"));
        }
    }

    private static WorkflowDefinition parse(String file, String text, UnitOrigin origin) {
        var result = WorkflowParser.parse(file, text, origin);
        if (result instanceof ParseResult.Parsed parsed) {
            return parsed.definition();
        }
        throw new AssertionError("the fixture parses: " + result);
    }

    /** One fixture unit assembled for a block. */
    private record Fixture(String name, String text, UnitOrigin origin) {

        private Fixture withHeader(String header) {
            return new Fixture(name, text.replace("workflow catalogue version 1 format 1", header), origin);
        }

        private static Fixture forBlock(Block block, Catalogue catalogue) {
            return switch (block.kind()) {
                case "primitive:auto", "primitive:job", "primitive:do", "primitive:guard", "guard",
                    "link-relation", "link-form", "call", "role" -> stateFixture(block.template());
                case "declaration" -> declarationFixture(block);
                case "keyword" -> keywordFixture(block, catalogue);
                default -> throw new AssertionError("unknown block kind " + block.kind());
            };
        }
    }

    private static Fixture stateFixture(String states) {
        if (!states.contains("-> catalogue.done") && states.contains("call ")) {
            return new Fixture("landing.variant", unit("landing.variant", "subworkflow", "", "entry: main", "",
                    "workflow landing.variant version 1 format 1", "scope subworkflow",
                    "entry main -> catalogue.block", states
                    + "state catalogue.stepped\n    skill pm /catalogue\n    link next proceed ()\n"
                    + "        do test.proceed\n            done -> catalogue.stepped\n"),
                    UnitOrigin.PROJECT);
        }
        var stepped = states.contains("catalogue.stepped")
                ? "\nstate catalogue.stepped terminal stepped_out stepped_out\n" : "";
        return new Fixture("catalogue", unit("catalogue", "subworkflow", "", "entry: main", "exit: done",
                "workflow catalogue version 1 format 1", "scope subworkflow", "entry main -> catalogue.block",
                states + "\nstate catalogue.done terminal done success\n" + stepped), UnitOrigin.PROJECT);
    }

    private static Fixture declarationFixture(Block block) {
        var unitId = block.id().substring(0, block.id().indexOf(':'));
        var base = WorkflowPrinter.print(DesignerFixtures.defaultUnits().get(unitId));
        var name = block.id().substring(block.id().indexOf(':') + 1);
        var lines = new ArrayList<String>();
        var replaced = false;
        for (var line : base.lines().toList()) {
            if (!replaced && line.startsWith("declare " + name + " =")) {
                lines.add(block.template());
                replaced = true;
            } else {
                lines.add(line);
            }
        }
        assertTrue(replaced, "the default unit declares the block's declaration");
        return new Fixture(unitId, String.join("\n", lines) + "\n", UnitOrigin.DEFAULT);
    }

    private static Fixture keywordFixture(Block block, Catalogue catalogue) {
        var keyword = block.id();
        var template = block.template();
        return switch (keyword) {
            case "workflow" -> stateFixture("state catalogue.block\n    auto test.proceed\n        done -> catalogue.done\n")
                    .withHeader(template);
            case "derived_from" -> new Fixture("catalogue", unit("catalogue", "subworkflow", "", "entry: main",
                    "exit: done", "workflow catalogue version 1 format 1 " + template, "scope subworkflow",
                    "entry main -> catalogue.block",
                    "state catalogue.block\n    auto test.proceed\n        done -> catalogue.done\nstate catalogue.done terminal done success\n"),
                    UnitOrigin.PROJECT);
            case "scope" -> new Fixture("catalogue", unit("catalogue", "subworkflow", "", "entry: main",
                    "exit: done", "workflow catalogue version 1 format 1", template, "entry main -> catalogue.block",
                    "state catalogue.block\n    auto test.proceed\n        done -> catalogue.done\nstate catalogue.done terminal done success\n"),
                    UnitOrigin.PROJECT);
            case "result" -> new Fixture("catalogue", unit("catalogue", "subworkflow", "", "entry: main",
                    "exit: done", "workflow catalogue version 1 format 1", "scope subworkflow\n" + template,
                    "entry main -> catalogue.block",
                    "state catalogue.block\n    auto test.proceed\n        done -> catalogue.done\nstate catalogue.done terminal done success\n"),
                    UnitOrigin.PROJECT);
            case "declare" -> keywordDeclarationFixture(block, "declare ");
            case "decide", "quorum" -> keywordDeclarationFixture(block, "decide ");
            case "start" -> new Fixture("catalogue", unit("catalogue", "task", "", "", "exit: done",
                    "workflow catalogue version 1 format 1", "scope subworkflow", template,
                    "state catalogue.example terminal done success\n"), UnitOrigin.PROJECT);
            case "entry" -> new Fixture("catalogue", unit("catalogue", "subworkflow", "",
                    "entry: " + template.split(" ")[1], "exit: done", "workflow catalogue version 1 format 1",
                    "scope subworkflow", template, "state catalogue.example terminal done success\n"),
                    UnitOrigin.PROJECT);
            case "migrate" -> new Fixture("catalogue", unit("catalogue", "subworkflow", "", "entry: main",
                    "exit: done", "workflow catalogue version 1 format 1", "scope subworkflow",
                    "entry main -> catalogue.block\n" + template,
                    "state catalogue.block\n    auto test.proceed\n        done -> catalogue.done\nstate catalogue.done terminal done success\n"),
                    UnitOrigin.PROJECT);
            case "state" -> new Fixture("catalogue", unit("catalogue", "subworkflow", "", "entry: main",
                    "exit: done", "workflow catalogue version 1 format 1", "scope subworkflow",
                    "entry main -> catalogue.example",
                    template + "\n    auto test.proceed\n        done -> catalogue.done\n"
                            + "state catalogue.done terminal done success\n"), UnitOrigin.PROJECT);
            case "terminal" -> new Fixture("catalogue", unit("catalogue", "subworkflow", "", "entry: main",
                    "exit: done", "workflow catalogue version 1 format 1", "scope subworkflow",
                    "entry main -> catalogue.block", "state catalogue.block " + template + "\n"), UnitOrigin.PROJECT);
            case "skill", "facts" -> stateWithPrefixLine(template, "auto test.proceed\n        done -> catalogue.done");
            case "fills" -> fillsFixture(template);
            case "auto", "job", "composite_job" -> stateBodyFixture(template, "done -> catalogue.done");
            case "call" -> callKeywordFixture(template, catalogue);
            case "question" -> new Fixture("catalogue", unit("catalogue", "subworkflow", "", "entry: main",
                    "exit: done", "workflow catalogue version 1 format 1", "scope subworkflow",
                    "entry main -> catalogue.block", "state catalogue.block\n    " + template
                    + "\n        answered -> catalogue.done\n"
                    + "state catalogue.done terminal done success\n"), UnitOrigin.PROJECT);
            case "link" -> linkKeywordFixture(template);
            case "guard" -> linkActionFixture("do " + noFreePrimitive().id(), template, null);
            case "depends_on_config" -> linkActionFixture("do " + noFreePrimitive().id(), "guard in_worktree",
                    template);
            case "do" -> linkActionFixture(template, null, null);
            case "llm", "consult", "each", "ask", "fresh" -> modelJobFixture(keyword, template);
            case "completes" -> completesFixture(template);
            case "and", "or", "not" -> linkActionFixture("do " + noFreePrimitive().id(), "guard " + template, null);
            default -> throw new AssertionError("unhandled keyword " + keyword);
        };
    }

    private static Fixture keywordDeclarationFixture(Block block, String prefix) {
        var base = WorkflowPrinter.print(DesignerFixtures.defaultUnits().get("adjudicate.decisions"));
        var lines = new ArrayList<String>();
        var replaced = false;
        for (var line : base.lines().toList()) {
            if (!replaced && line.startsWith(prefix)) {
                lines.add(block.template());
                replaced = true;
            } else {
                lines.add(line);
            }
        }
        assertTrue(replaced, "the unit carries the catalogue clause");
        return new Fixture("adjudicate.decisions", String.join("\n", lines) + "\n", UnitOrigin.DEFAULT);
    }

    private static Fixture stateWithPrefixLine(String prefixLine, String bodyAfter) {
        return new Fixture("catalogue", unit("catalogue", "subworkflow", "", "entry: main", "exit: done",
                "workflow catalogue version 1 format 1", "scope subworkflow", "entry main -> catalogue.block",
                "state catalogue.block\n    " + prefixLine + "\n    " + bodyAfter
                        + "\nstate catalogue.done terminal done success\n"), UnitOrigin.PROJECT);
    }

    private static Fixture stateBodyFixture(String bodyLine, String transition) {
        return new Fixture("catalogue", unit("catalogue", "subworkflow", "", "entry: main", "exit: done",
                "workflow catalogue version 1 format 1", "scope subworkflow", "entry main -> catalogue.block",
                "state catalogue.block\n    " + bodyLine + "\n        " + transition
                        + "\nstate catalogue.done terminal done success\n"), UnitOrigin.PROJECT);
    }

    private static Fixture fillsFixture(String template) {
        var primitive = freeParamPrimitive();
        var free = freeParams(primitive);
        return new Fixture("catalogue", unit("catalogue", "subworkflow", "slot: catalogue_slot\nslot_type: text[1..80]",
                "entry: main", "exit: done", "workflow catalogue version 1 format 1", "scope subworkflow",
                "entry main -> catalogue.block", "state catalogue.block\n    skill pm /catalogue\n    " + template
                + "\n    link next catalogue_link [submit] (" + free + ")\n        do "
                + primitive.id() + "\n            done -> catalogue.done\n"
                + "state catalogue.done terminal done success\n"), UnitOrigin.PROJECT);
    }

    private static Fixture callKeywordFixture(String template, Catalogue catalogue) {
        var unit = catalogue.subWorkflows().stream().filter(sub -> template.contains("call " + sub.id() + " entry"))
                .findFirst().orElseThrow();
        var transitions = new StringBuilder();
        for (var exit : unit.exits()) {
            transitions.append("        ").append(exit).append(" -> catalogue.done\n");
        }
        transitions.append("        stepped_out -> catalogue.stepped\n");
        return new Fixture("catalogue", unit("catalogue", "subworkflow", "", "entry: main", "exit: done",
                "workflow catalogue version 1 format 1", "scope subworkflow", "entry main -> catalogue.block",
                "state catalogue.block\n    " + template + "\n" + transitions
                        + "state catalogue.done terminal done success\n"
                        + "state catalogue.stepped terminal stepped_out stepped_out\n"), UnitOrigin.PROJECT);
    }

    private static Fixture linkKeywordFixture(String linkLine) {
        var primitive = noFreePrimitive();
        var transitions = new StringBuilder();
        for (var outcome : outcomes(primitive)) {
            transitions.append("            ").append(outcome).append(" -> catalogue.done\n");
        }
        return new Fixture("catalogue", unit("catalogue", "subworkflow", "", "entry: main", "exit: done",
                "workflow catalogue version 1 format 1", "scope subworkflow", "entry main -> catalogue.block",
                "state catalogue.block\n    skill pm /catalogue\n    " + linkLine + "\n        do " + primitive.id()
                        + "\n" + transitions + "state catalogue.done terminal done success\n"), UnitOrigin.PROJECT);
    }

    private static Fixture linkActionFixture(String actionLine, String guardLine, String dependsLine) {
        var primitiveId = actionLine.substring(actionLine.lastIndexOf(' ') + 1);
        var primitive = DesignerFixtures.registry().find(primitiveId).orElseThrow();
        var free = freeParams(primitive);
        var form = free.isEmpty() ? "noop" : "submit";
        var linkLine = "link next catalogue_link [" + form + "] (" + free + ")";
        var body = new StringBuilder();
        body.append("    skill pm /catalogue\n");
        body.append("    ").append(linkLine).append('\n');
        if (guardLine != null) {
            body.append("        ").append(guardLine).append('\n');
        }
        if (dependsLine != null) {
            body.append("        ").append(dependsLine).append('\n');
        }
        body.append("        ").append(actionLine).append('\n');
        for (var outcome : outcomes(primitive)) {
            body.append("            ").append(outcome).append(" -> catalogue.done\n");
        }
        return new Fixture("catalogue", unit("catalogue", "subworkflow", "", "entry: main", "exit: done",
                "workflow catalogue version 1 format 1", "scope subworkflow", "entry main -> catalogue.block",
                "state catalogue.block\n" + body + "state catalogue.done terminal done success\n"), UnitOrigin.PROJECT);
    }

    private static Fixture modelJobFixture(String keyword, String template) {
        var body = switch (keyword) {
            case "consult" -> "    job llm change role reviewer\n        " + template;
            case "each", "ask", "fresh" -> "    job llm change role reviewer " + template;
            default -> "    " + template;
        };
        var text = "state catalogue.block\n" + body
                + "\n        approved -> catalogue.done\n        lost -> catalogue.done\n";
        return new Fixture("catalogue", unit("catalogue", "subworkflow", "", "entry: main", "exit: done",
                "workflow catalogue version 1 format 1", "scope subworkflow", "entry main -> catalogue.block",
                text + "state catalogue.done terminal done success\n"), UnitOrigin.PROJECT);
    }

    private static Fixture completesFixture(String template) {
        return new Fixture("catalogue", unit("catalogue", "subworkflow", "", "entry: main", "exit: done",
                "workflow catalogue version 1 format 1", "scope subworkflow", "entry main -> catalogue.block",
                "state catalogue.block\n    auto test.proceed\n        done -> catalogue.done\n            " + template
                        + "\nstate catalogue.done terminal done success\n"), UnitOrigin.PROJECT);
    }

    private static Primitive<?, ?> noFreePrimitive() {
        for (var id : DesignerFixtures.registry().ids()) {
            var primitive = DesignerFixtures.registry().find(id).orElseThrow();
            if (freeParams(primitive).isEmpty()) {
                return primitive;
            }
        }
        throw new AssertionError("the fixture registry holds no parameterless primitive");
    }

    private static Primitive<?, ?> freeParamPrimitive() {
        for (var id : DesignerFixtures.registry().ids()) {
            var primitive = DesignerFixtures.registry().find(id).orElseThrow();
            if (!freeParams(primitive).isEmpty()) {
                return primitive;
            }
        }
        throw new AssertionError("the fixture registry holds no free-parameter primitive");
    }

    private static String freeParams(Primitive<?, ?> primitive) {
        var parts = new ArrayList<String>();
        for (var component : primitive.parameterType().getRecordComponents()) {
            var free = component.getAnnotation(FreeParam.class);
            if (free != null) {
                var type = free.minLength() == 0 && free.maxLength() == Integer.MAX_VALUE ? "text"
                        : "text[%d..%d]".formatted(free.minLength(), free.maxLength());
                parts.add(component.getName() + ": " + type);
            }
        }
        return String.join(", ", parts);
    }

    private static List<String> outcomes(Primitive<?, ?> primitive) {
        var names = new ArrayList<String>();
        for (var constant : primitive.outcomeType().getEnumConstants()) {
            names.add(((PrimitiveOutcome) constant).wireName());
        }
        return names;
    }

    private static String unit(String id, String type, String extraFrontmatter, String entry, String exit,
            String header, String scopeAndResult, String binding, String states) {
        var frontmatter = new StringBuilder();
        frontmatter.append("---\n");
        frontmatter.append("name: ").append(id).append('\n');
        frontmatter.append("description: A fixture unit written for the catalogue tests.\n");
        frontmatter.append("type: ").append(type).append('\n');
        frontmatter.append("icon: workflow.default\n");
        if (!entry.isEmpty()) {
            frontmatter.append(entry).append('\n');
        }
        if (!exit.isEmpty()) {
            frontmatter.append(exit).append('\n');
        }
        if (!extraFrontmatter.isEmpty()) {
            frontmatter.append(extraFrontmatter).append('\n');
        }
        frontmatter.append("modification_date: 2026-01-15\n");
        frontmatter.append("version: 0.1.0\n");
        frontmatter.append("author: designer-author\n");
        frontmatter.append("---\n");
        return frontmatter + header + "\n" + scopeAndResult + "\n" + (binding.isEmpty() ? "" : binding + "\n")
                + "\n" + states;
    }
}
