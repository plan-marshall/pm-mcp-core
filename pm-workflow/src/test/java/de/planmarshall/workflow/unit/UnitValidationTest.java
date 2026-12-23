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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.role.RoleResolution;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.dsl.ParseResult;
import de.planmarshall.workflow.dsl.WorkflowParser;
import de.planmarshall.workflow.dsl.WorkflowPrinter;
import de.planmarshall.workflow.finalize.FinalizeStepDescriptor.LaneClass;
import de.planmarshall.workflow.plan.PlanProcessStates;
import de.planmarshall.workflow.unit.UnitValidation.DryRunStatus;
import de.planmarshall.workflow.unit.UnitValidation.Environment;
import de.planmarshall.workflow.unit.UnitValidation.Finding;
import de.planmarshall.workflow.unit.UnitValidation.MachineTarget;
import de.planmarshall.workflow.unit.UnitValidation.ProjectTarget;
import de.planmarshall.workflow.verify.InvariantFixtures;

/**
 * Validation of a unit exactly as the level loads it, with its dry-run composition (Workflow DSL § Designing a Process,
 * item 3): each error kind yields its rule or invariant with line and column, a valid unit returns its composed
 * process, a machine unit failing for one of two enrolled projects names that project, the no-project case reports
 * {@code not_run} with {@code no_project}, and nothing is written.
 */
@DisplayName("Unit validation")
class UnitValidationTest {

    private static final String VALID = """
            ---
            name: catalogue
            description: A fixture unit written for the designer tests.
            type: subworkflow
            icon: workflow.default
            entry: main
            exit: done
            modification_date: 2026-01-15
            version: 0.1.0
            author: designer-author
            ---
            workflow catalogue version 1 format 1
            scope subworkflow
            entry main -> catalogue.block

            state catalogue.block
                auto test.proceed
                    done -> catalogue.done

            state catalogue.done terminal done success
            """;

    private static UnitValidation.Result validateProject(String name, String text, UnitOrigin origin) {
        return UnitValidation.validate(DesignerFixtures.validationRequest(name, text, origin,
                new ProjectTarget(DesignerFixtures.project("project-a", DesignerFixtures.resolver()))));
    }

    private static String replanText() {
        return WorkflowPrinter.print(DesignerFixtures.defaultUnits().get("replan"))
                .replace("author: plan-marshall", "author: designer-author");
    }

    private static boolean hasRule(List<Finding> findings, String rule) {
        return findings.stream().anyMatch(finding -> finding.rule().equals(rule));
    }

    @Nested
    @DisplayName("Findings")
    class FindingsFromEachStage {

        @Test
        @DisplayName("a frontmatter error returns its rule with line and column")
        void frontmatterError() {
            var text = VALID.replace("icon: workflow.default", "icon: Bad Icon");

            var result = validateProject("catalogue", text, UnitOrigin.PROJECT);

            var finding = result.findings().stream().filter(candidate -> "FRONTMATTER".equals(candidate.rule()))
                    .findFirst().orElseThrow();
            assertAll(
                    () -> assertFalse(result.valid(), "the unit with a frontmatter error is not valid"),
                    () -> assertTrue(finding.line() > 0, "the frontmatter finding carries its line"),
                    () -> assertTrue(finding.column() > 0, "the frontmatter finding carries its column"));
        }

        @Test
        @DisplayName("a parse error returns its rule with line and column")
        void parseError() {
            var text = VALID.replace("scope subworkflow", "scope sideways");

            var result = validateProject("catalogue", text, UnitOrigin.PROJECT);

            var finding = result.findings().getFirst();
            assertAll(
                    () -> assertEquals("STRUCTURE", finding.rule(), "the parse refusal names its rule"),
                    () -> assertTrue(finding.line() > 0, "the parse finding carries its line"),
                    () -> assertTrue(finding.column() > 0, "the parse finding carries its column"));
        }

        @Test
        @DisplayName("a rule violation returns the verification rule with line and column")
        void ruleViolation() {
            var text = VALID.replace("done -> catalogue.done", "done -> catalogue.nowhere");

            var result = validateProject("catalogue", text, UnitOrigin.PROJECT);

            var finding = result.findings().stream().filter(candidate -> "STATE_EXISTS".equals(candidate.rule()))
                    .findFirst().orElseThrow();
            assertAll(
                    () -> assertTrue(finding.line() > 0, "the rule finding carries its line"),
                    () -> assertTrue(finding.column() > 0, "the rule finding carries its column"));
        }

        @Test
        @DisplayName("an invariant violation returns its invariant wire id with line and column")
        void invariantViolation() {
            var text = replanText().replace("type: subworkflow", "type: workflow");

            var result = validateProject("replan", text, UnitOrigin.DEFAULT);

            var finding = result.findings().stream().filter(candidate -> "INV-GEN-1".equals(candidate.rule()))
                    .findFirst().orElseThrow();
            assertAll(
                    () -> assertTrue(finding.line() > 0, "the invariant finding carries its line"),
                    () -> assertTrue(finding.column() > 0, "the invariant finding carries its column"));
        }

        @Test
        @DisplayName("an axis variant dropping its commit call returns INV-AXIS-1")
        void axisInvariantViolation() {
            var text = WorkflowPrinter.print(DesignerFixtures.defaultUnits().get("landing.pull-request"))
                    .replace("author: plan-marshall", "author: designer-author")
                    .replace("    call git.commit_and_push(message_mode = auto_deliverable, push_mode = push)\n        done -> finalize.push-ready\n        stepped_out -> finalize.hand-back\n",
                            "    auto test.proceed\n        done -> finalize.push-ready\n");

            var result = validateProject("landing.pull-request", text, UnitOrigin.PROJECT);

            assertTrue(hasRule(result.findings(), "INV-AXIS-1"),
                    "the variant without its commit call violates INV-AXIS-1");
        }

        @Test
        @DisplayName("a finalize unit breaking the pipeline roster is refused with its pipeline rule")
        void pipelineViolationOnFinalizeUnit() {
            var text = WorkflowPrinter.print(DesignerFixtures.defaultUnits().get("phase-6-finalize"))
                    .replace("author: plan-marshall", "author: designer-author");
            var roster = new ArrayList<>(InvariantFixtures.defaultRoster());
            roster.add(InvariantFixtures.step("default:create-pr", 20, LaneClass.CORE, false, List.of(),
                    List.of()));
            var request = UnitValidation.Request.builder().kind(UnitNames.Kind.WORKFLOW)
                    .name("phase-6-finalize").text(text).origin(UnitOrigin.PROJECT)
                    .target(new ProjectTarget(DesignerFixtures.project("project-a", DesignerFixtures.resolver())))
                    .context(DesignerFixtures.context()).defaultRoster(roster)
                    .verificationSteps(DesignerFixtures.VERIFICATION_STEPS)
                    .finalizeSteps(DesignerFixtures.FINALIZE_STEPS).build();

            var result = UnitValidation.validate(request);

            assertTrue(result.findings().stream().anyMatch(finding -> "ORDER_UNIQUE".equals(finding.rule())),
                    "the duplicate order in the pipeline roster is refused");
        }

        @Test
        @DisplayName("a reserved author is refused as author_reserved")
        void reservedAuthor() {
            var text = VALID.replace("author: designer-author", "author: plan-marshall");

            var result = validateProject("catalogue", text, UnitOrigin.PROJECT);

            assertTrue(hasRule(result.findings(), "author_reserved"),
                    "the reserved author is returned as a finding");
        }

        @Test
        @DisplayName("a declared identifier differing from the name is reported by the placement")
        void declaredIdentifier() {
            var text = VALID.replace("workflow catalogue version", "workflow catalogue-unit version");

            var result = validateProject("catalogue", text, UnitOrigin.PROJECT);

            assertTrue(result.valid(), "validation itself does not compare the identifier");
        }
    }

    @Nested
    @DisplayName("Dry run")
    class DryRun {

        @Test
        @DisplayName("a valid unit returns its composed process with planned or not_in_plan nodes")
        void validUnitReturnsComposedProcess() {
            var text = WorkflowPrinter.print(DesignerFixtures.defaultUnits().get("phase-3-outline"))
                    .replace("author: plan-marshall", "author: designer-author");
            var result = validateProject("phase-3-outline", text, UnitOrigin.PROJECT);
            var run = result.dryRuns().getFirst();

            assertAll(
                    () -> assertTrue(result.valid(), "the valid outline unit has no finding"),
                    () -> assertEquals(DryRunStatus.COMPOSED, run.status(), "the dry run composes a version"),
                    () -> assertNull(run.reason(), "a composed dry run has no reason"),
                    () -> assertTrue(run.nodes().stream().anyMatch(node -> "outline.light".equals(node.node())
                                    && node.state() == PlanProcessStates.State.PLANNED),
                            "the composed process carries the unit's state as planned"),
                    () -> assertTrue(run.nodes().stream().allMatch(node -> node.state()
                                    == PlanProcessStates.State.PLANNED || node.state()
                                    == PlanProcessStates.State.NOT_IN_PLAN),
                            "every node is planned or not_in_plan"),
                    () -> assertTrue(run.nodes().stream().filter(node -> node.state()
                                    == PlanProcessStates.State.NOT_IN_PLAN).allMatch(node -> node.reason() != null),
                            "every not_in_plan node carries its prune reason"));
        }

        @Test
        @DisplayName("a machine unit failing for one of two enrolled projects names that project")
        void machineUnitFailingForOneProjectNamesIt() {
            var text = replanText();
            var good = Environment.builder().projectId("project-a").resolver(DesignerFixtures.resolver())
                    .roles(DesignerFixtures.roleResolver()).skills(DesignerFixtures.skills())
                    .facts(DesignerFixtures.facts()).configHash(DesignerFixtures.CONFIG_HASH).build();
            var bad = Environment.builder().projectId("project-b").resolver(DesignerFixtures.resolver())
                    .roles(role -> new RoleResolution.Undefined(role, null,
                            "the role is absent in this project"))
                    .skills(DesignerFixtures.skills()).facts(DesignerFixtures.facts())
                    .configHash(DesignerFixtures.CONFIG_HASH).build();
            var target = new MachineTarget(DesignerFixtures.resolver(), List.of(good, bad));

            var result = UnitValidation.validate(DesignerFixtures.validationRequest("replan", text,
                    UnitOrigin.MACHINE, target));

            var finding = result.findings().stream().filter(candidate -> candidate.projectId() != null).findFirst()
                    .orElseThrow(() -> new AssertionError("findings=" + result.findings() + ", dryRuns="
                            + result.dryRuns()));
            assertAll(
                    () -> assertFalse(result.valid(), "the machine unit with a failing project is not valid"),
                    () -> assertEquals("project-b", finding.projectId(), "the finding names the failing project"),
                    () -> assertEquals("role_undefined", finding.rule(), "the finding names the rule of Rule 13"),
                    () -> assertEquals(List.of(DryRunStatus.COMPOSED, DryRunStatus.REFUSED),
                            result.dryRuns().stream().map(UnitValidation.DryRun::status).toList(),
                            "the dry run ran against both enrolled projects"),
                    () -> assertEquals(DryRunStatus.REFUSED, result.dryRuns().get(1).status(),
                            "the second project's dry run is refused"));
        }

        @Test
        @DisplayName("a machine target with no enrolled project reports not_run with no_project")
        void machineTargetWithNoProject() {
            var target = new MachineTarget(DesignerFixtures.resolver(), List.of());

            var result = UnitValidation.validate(DesignerFixtures.validationRequest("replan", replanText(),
                    UnitOrigin.MACHINE, target));

            var run = result.dryRuns().getFirst();
            assertAll(
                    () -> assertTrue(result.valid(), "the unit itself has no finding"),
                    () -> assertEquals(1, result.dryRuns().size(), "one dry run is reported"),
                    () -> assertEquals(DryRunStatus.NOT_RUN, run.status(), "the dry run did not run"),
                    () -> assertEquals("no_project", run.reason(), "the reason is no_project"),
                    () -> assertNull(run.projectId(), "the dry run names no project"),
                    () -> assertTrue(run.nodes().isEmpty(), "the dry run carries no process node"));
        }

        @Test
        @DisplayName("a candidate sub-workflow the plan does not reach is still checked for roles")
        void unreachedCandidateCheckedForRoles() {
            var text = VALID.replace("state catalogue.block\n    auto test.proceed\n        done -> catalogue.done",
                    "state catalogue.block\n    job llm change role worker\n        approved -> catalogue.done\n        lost -> catalogue.done");
            var environment = Environment.builder().projectId("project-a").resolver(DesignerFixtures.resolver())
                    .roles(role -> new RoleResolution.Undefined(role, null, "the role is absent"))
                    .skills(DesignerFixtures.skills()).facts(DesignerFixtures.facts())
                    .configHash(DesignerFixtures.CONFIG_HASH).build();

            var result = UnitValidation.validate(DesignerFixtures.validationRequest("catalogue", text,
                    UnitOrigin.PROJECT, new ProjectTarget(environment)));

            assertAll(
                    () -> assertFalse(result.valid(), "the candidate with an absent role is not valid"),
                    () -> assertEquals("role_undefined", result.findings().getFirst().rule(),
                            "the finding names the rule of Rule 13"),
                    () -> assertEquals(DryRunStatus.REFUSED, result.dryRuns().getFirst().status(),
                            "the candidate dry run is refused"),
                    () -> assertEquals("project-a", result.dryRuns().getFirst().projectId(),
                            "the dry run names the project"));
        }

        @Test
        @DisplayName("a project with its own copy is not reached by a machine unit")
        void machineTargetSkipsProjectWithOwnCopy() {
            var machineText = replanText().replace("description: A unit written for the invariant and unit-loader tests.",
                    "description: The machine copy of the re-planning unit.");
            var machineCopy = DesignerFixtures.defaultUnits().get("replan");
            var projectCopy = parse("replan.pmwf", WorkflowPrinter.print(machineCopy)
                    .replace("description: A unit written for the invariant and unit-loader tests.",
                            "description: The project copy of the re-planning unit."), UnitOrigin.PROJECT);
            var resolver = DesignerFixtures.resolver(Map.of("replan", machineCopy), Map.of("replan", projectCopy));
            var environment = Environment.builder().projectId("project-a").resolver(resolver)
                    .roles(DesignerFixtures.roleResolver()).skills(DesignerFixtures.skills())
                    .facts(DesignerFixtures.facts()).configHash(DesignerFixtures.CONFIG_HASH).build();
            var target = new MachineTarget(DesignerFixtures.resolver(), List.of(environment));

            var result = UnitValidation.validate(DesignerFixtures.validationRequest("replan", machineText,
                    UnitOrigin.MACHINE, target));

            assertAll(
                    () -> assertTrue(result.valid(), "the machine unit has no finding"),
                    () -> assertTrue(result.dryRuns().isEmpty(),
                            "no dry run runs for a project with its own copy"));
        }
    }

    @Nested
    @DisplayName("No writes")
    class NoWrites {

        @Test
        @DisplayName("a validation leaves the store snapshot equal before and after")
        void storeSnapshotEqual(@TempDir Path temp) throws Exception {
            var projectRoot = Files.createDirectories(temp.resolve("project-a"));
            Files.createDirectories(projectRoot.resolve(".marshall/config"));
            Files.writeString(temp.resolve("status.json"), "the status fixture");
            Files.writeString(projectRoot.resolve(".marshall/config/replan.pmwf"), "the unit fixture");
            var root = Path.of("").toAbsolutePath();
            var beforeRoot = snapshot(root);
            var beforeTemp = snapshot(temp);
            var environment = DesignerFixtures.project(projectRoot.toString(), DesignerFixtures.resolver());

            var result = UnitValidation.validate(DesignerFixtures.validationRequest("replan", replanText(),
                    UnitOrigin.PROJECT, new ProjectTarget(environment)));

            assertAll(
                    () -> assertTrue(result.valid(), "the validated unit has no finding"),
                    () -> assertEquals(beforeRoot, snapshot(root), "the worktree snapshot is unchanged"),
                    () -> assertEquals(beforeTemp, snapshot(temp), "the store snapshot is unchanged"));
        }

        private static Map<String, String> snapshot(Path root) throws IOException {
            var entries = new LinkedHashMap<String, String>();
            try (Stream<Path> paths = Files.walk(root)) {
                for (var path : paths.filter(Files::isRegularFile)
                        .filter(candidate -> !root.relativize(candidate).startsWith("target"))
                        .sorted().toList()) {
                    entries.put(root.relativize(path).toString(), digest(Files.readAllBytes(path)));
                }
            }
            return entries;
        }

        private static String digest(byte[] bytes) {
            try {
                return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            } catch (NoSuchAlgorithmException exception) {
                throw new IllegalStateException(exception);
            }
        }
    }

    @Nested
    @DisplayName("The size cap of the level's loader")
    class SizeCap {

        /** Pads the text with comment lines to exactly the wanted number of UTF-8 bytes. */
        private static String padded(String text, int bytes) {
            var missing = bytes - text.getBytes(StandardCharsets.UTF_8).length;
            var builder = new StringBuilder(text);
            while (missing > 0) {
                var line = Math.min(missing, 100);
                builder.append("#").append("a".repeat(line - 2)).append('\n');
                missing -= line;
                if (missing == 1) {
                    builder.setLength(builder.length() - 1);
                    builder.append("a\n\n");
                    missing = 0;
                }
            }
            return builder.toString();
        }

        private static UnitValidation.Result validateMachine(String text) {
            return UnitValidation.validate(DesignerFixtures.validationRequest("replan", text, UnitOrigin.MACHINE,
                    new MachineTarget(DesignerFixtures.resolver(),
                            List.of(DesignerFixtures.project("project-a", DesignerFixtures.resolver())))));
        }

        @Test
        @DisplayName("one byte above the cap is unit_too_large at project and machine level, unparsed and not run")
        void oneByteAboveTheCapIsRefused() {
            var oversized = padded("this text is no unit and would fail the parser\n",
                    ProjectUnitLoader.MAX_UNIT_FILE_BYTES + 1);

            var project = validateProject("replan", oversized, UnitOrigin.PROJECT);
            var machine = validateMachine(oversized);

            // unit_too_large is the loaders' finding code, the contract of Workflow DSL, Workflow Definition Units
            assertAll(
                    () -> assertEquals(ProjectUnitLoader.MAX_UNIT_FILE_BYTES + 1,
                            oversized.getBytes(StandardCharsets.UTF_8).length, "the fixture is one byte above"),
                    () -> assertEquals(List.of("unit_too_large"),
                            project.findings().stream().map(Finding::rule).toList(),
                            "the project level reports the cap alone, no parse rule"),
                    () -> assertEquals(List.of(UnitFinding.UNIT_TOO_LARGE),
                            machine.findings().stream().map(Finding::rule).toList(),
                            "the machine level reports the loader's constant"),
                    () -> assertNull(project.unit(), "the oversized text is not parsed"),
                    () -> assertNull(machine.unit(), "nor at machine level"),
                    () -> assertEquals(List.of(), project.dryRuns(), "no dry run runs for the project"),
                    () -> assertEquals(List.of(), machine.dryRuns(), "no dry run runs for the machine"));
        }

        @Test
        @DisplayName("a text of exactly the cap passes the size check and validates as before")
        void exactlyTheCapPasses() {
            var atTheCap = padded(replanText(), ProjectUnitLoader.MAX_UNIT_FILE_BYTES);

            var project = validateProject("replan", atTheCap, UnitOrigin.PROJECT);
            var machine = validateMachine(atTheCap);

            assertAll(
                    () -> assertEquals(ProjectUnitLoader.MAX_UNIT_FILE_BYTES,
                            atTheCap.getBytes(StandardCharsets.UTF_8).length, "the fixture is exactly the cap"),
                    () -> assertTrue(project.valid(), "the project level accepts the text at the cap"),
                    () -> assertTrue(machine.valid(), "the machine level accepts the text at the cap"),
                    () -> assertEquals(DryRunStatus.COMPOSED, project.dryRuns().getFirst().status(),
                            "the dry run composes as for any valid unit"));
        }

        @Test
        @DisplayName("the cap counts UTF-8 bytes: fewer characters than the cap can still be too large")
        void theCapIsBytesNotCharacters() {
            var characters = ProjectUnitLoader.MAX_UNIT_FILE_BYTES / 2 + 1;
            var multiByte = "# " + "\u00e4".repeat(characters);

            var result = validateProject("replan", multiByte, UnitOrigin.PROJECT);

            assertAll(
                    () -> assertTrue(multiByte.length() < ProjectUnitLoader.MAX_UNIT_FILE_BYTES,
                            "the character count is below the cap"),
                    () -> assertTrue(multiByte.getBytes(StandardCharsets.UTF_8).length
                            > ProjectUnitLoader.MAX_UNIT_FILE_BYTES, "the UTF-8 size is above the cap"),
                    () -> assertEquals(List.of(UnitFinding.UNIT_TOO_LARGE),
                            result.findings().stream().map(Finding::rule).toList(),
                            "the multi-byte text is refused by its bytes"));
        }
    }

    private static WorkflowDefinition parse(String file, String text, UnitOrigin origin) {
        var result = WorkflowParser.parse(file, text, origin);
        if (result instanceof ParseResult.Parsed parsed) {
            return parsed.definition();
        }
        throw new AssertionError("the fixture parses: " + result);
    }
}
