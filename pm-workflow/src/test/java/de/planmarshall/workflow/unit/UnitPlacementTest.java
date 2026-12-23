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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;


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
import de.planmarshall.workflow.unit.UnitPlacement.Accepted;
import de.planmarshall.workflow.unit.UnitPlacement.Operation;
import de.planmarshall.workflow.unit.UnitPlacement.Refused;
import de.planmarshall.workflow.unit.UnitPlacement.Request;
import de.planmarshall.workflow.unit.UnitValidation.Environment;
import de.planmarshall.workflow.verify.InvariantFixtures;

/**
 * The decision of a placing and a removal (Workflow DSL § Designing a Process, item 4; PLAN-CL-64 deliverable 3): each
 * refusal code returned for its fixture with nothing written, a placing over a unit whose digest changed meanwhile
 * refused {@code conflict} while the unchanged control is accepted, a machine removal that would break one enrolled
 * project refused naming it, the confined machine write, and no audit record appended.
 */
@DisplayName("Unit placement")
class UnitPlacementTest {

    private static final String PROJECT_ID = "designer-project";

    private static String replanText(String author) {
        return WorkflowPrinter.print(DesignerFixtures.defaultUnits().get("replan"))
                .replace("author: plan-marshall", "author: " + author);
    }

    private static WorkflowDefinition parse(String name, String text, UnitOrigin origin) {
        var result = WorkflowParser.parse(name, text, origin);
        return assertInstanceOf(ParseResult.Parsed.class, result, "the fixture unit parses").definition();
    }

    private static Environment environment(String projectId, UnitResolver resolver) {
        return Environment.builder().projectId(projectId).resolver(resolver)
                .roles(DesignerFixtures.roleResolver()).skills(DesignerFixtures.skills())
                .facts(DesignerFixtures.facts()).configHash(DesignerFixtures.CONFIG_HASH).build();
    }

    private static Request projectRequest(Operation operation, String name, String text, String expectedDigest,
            UnitResolver resolver, Path machineBase, Path projectRoot) {
        return Request.builder().level(UnitResolver.Level.PROJECT).operation(operation)
                .kind(UnitNames.Kind.WORKFLOW).name(name).text(text).expectedDigest(expectedDigest)
                .machineBase(machineBase).projectRoot(projectRoot).compiledRecipeKeys(List.of())
                .context(DesignerFixtures.context()).defaultRoster(InvariantFixtures.defaultRoster())
                .verificationSteps(DesignerFixtures.VERIFICATION_STEPS)
                .finalizeSteps(DesignerFixtures.FINALIZE_STEPS)
                .project(environment(PROJECT_ID, resolver)).enrolledProjects(List.of()).build();
    }

    private static Request machineRequest(Operation operation, String name, String text, String expectedDigest,
            UnitResolver machineResolver, List<Environment> enrolledProjects, Path machineBase, Path projectRoot) {
        return Request.builder().level(UnitResolver.Level.MACHINE).operation(operation)
                .kind(UnitNames.Kind.WORKFLOW).name(name).text(text).expectedDigest(expectedDigest)
                .machineBase(machineBase).projectRoot(projectRoot).compiledRecipeKeys(List.of())
                .context(DesignerFixtures.context()).defaultRoster(InvariantFixtures.defaultRoster())
                .verificationSteps(DesignerFixtures.VERIFICATION_STEPS)
                .finalizeSteps(DesignerFixtures.FINALIZE_STEPS).machineResolver(machineResolver)
                .enrolledProjects(enrolledProjects).build();
    }

    private static Refused refused(UnitPlacement.Decision decision) {
        return assertInstanceOf(Refused.class, decision, "the placement decision is refused");
    }

    private static Accepted accepted(UnitPlacement.Decision decision) {
        return assertInstanceOf(Accepted.class, decision, "the placement decision is accepted");
    }

    private static Path target(Path root, String relative) {
        return root.toAbsolutePath().resolve(relative);
    }

    @Nested
    @DisplayName("Refusals")
    class Refusals {

        @Test
        @DisplayName("a compiled-only unit is refused unit_not_designable before anything is written")
        void notDesignable(@TempDir Path temp) throws Exception {
            var machineBase = Files.createDirectories(temp.resolve("machine"));
            var projectRoot = Files.createDirectories(temp.resolve("project"));
            var request = projectRequest(Operation.PLACE, "plan", replanText("designer"),
                    null, DesignerFixtures.resolver(), machineBase, projectRoot);

            var decision = refused(UnitPlacement.decide(request));

            assertAll(
                    () -> assertEquals(UnitNames.UNIT_NOT_DESIGNABLE, decision.code(),
                            "a compiled-only unit is not designable"),
                    () -> assertTrue(decision.findings().isEmpty(), "a name refusal carries no validation finding"),
                    () -> assertFalse(Files.exists(target(projectRoot, ".marshall/config/plan.pmwf")),
                            "nothing is written for a refused placing"));
        }

        @Test
        @DisplayName("a malformed unit name is refused unit_name_invalid before anything is written")
        void malformedName(@TempDir Path temp) throws Exception {
            var machineBase = Files.createDirectories(temp.resolve("machine"));
            var projectRoot = Files.createDirectories(temp.resolve("project"));
            var request = projectRequest(Operation.PLACE, "Bad Name", replanText("designer"),
                    null, DesignerFixtures.resolver(), machineBase, projectRoot);

            var decision = refused(UnitPlacement.decide(request));

            assertAll(
                    () -> assertEquals(UnitNames.UNIT_NAME_INVALID, decision.code(),
                            "a malformed name is refused by the name grammar"),
                    () -> assertFalse(Files.exists(target(projectRoot, ".marshall/config/Bad Name.pmwf")),
                            "nothing is written for a refused placing"));
        }

        @Test
        @DisplayName("a machine placing with no enrolled project is refused no_project_to_compose")
        void noProjectToCompose(@TempDir Path temp) throws Exception {
            var machineBase = Files.createDirectories(temp.resolve("machine"));
            var projectRoot = Files.createDirectories(temp.resolve("project"));
            var request = machineRequest(Operation.PLACE, "replan", replanText("designer"), null,
                    DesignerFixtures.resolver(), List.of(), machineBase, projectRoot);

            var decision = refused(UnitPlacement.decide(request));

            assertAll(
                    () -> assertEquals(UnitPlacement.NO_PROJECT_TO_COMPOSE, decision.code(),
                            "a machine action needs an enrolled project"),
                    () -> assertFalse(Files.exists(target(machineBase, "workflows/replan.pmwf")),
                            "nothing is written for a refused placing"));
        }

        @Test
        @DisplayName("a machine placing failing for one enrolled project names that project")
        void machinePlacingFailingProject(@TempDir Path temp) throws Exception {
            var machineBase = Files.createDirectories(temp.resolve("machine"));
            var projectRoot = Files.createDirectories(temp.resolve("project"));
            var good = environment("project-a", DesignerFixtures.resolver());
            var bad = Environment.builder().projectId("project-b").resolver(DesignerFixtures.resolver())
                    .roles(role -> new RoleResolution.Undefined(role, null, "the role is absent"))
                    .skills(DesignerFixtures.skills()).facts(DesignerFixtures.facts())
                    .configHash(DesignerFixtures.CONFIG_HASH).build();
            var request = machineRequest(Operation.PLACE, "replan", replanText("designer"), null,
                    DesignerFixtures.resolver(), List.of(good, bad), machineBase, projectRoot);

            var decision = refused(UnitPlacement.decide(request));

            assertAll(
                    () -> assertEquals(UnitPlacement.UNIT_INVALID, decision.code(),
                            "the machine placing failing a project is refused"),
                    () -> assertTrue(decision.findings().stream().anyMatch(finding ->
                                    "project-b".equals(finding.projectId()) && "role_undefined".equals(finding.rule())),
                            "the finding names the failing project and its rule"),
                    () -> assertFalse(Files.exists(target(machineBase, "workflows/replan.pmwf")),
                            "nothing is written for a refused machine placing"));
        }

        @Test
        @DisplayName("a unit authored plan-marshall is refused unit_invalid with its finding")
        void reservedAuthor(@TempDir Path temp) throws Exception {
            var machineBase = Files.createDirectories(temp.resolve("machine"));
            var projectRoot = Files.createDirectories(temp.resolve("project"));
            var request = projectRequest(Operation.PLACE, "replan", replanText("plan-marshall"),
                    null, DesignerFixtures.resolver(), machineBase, projectRoot);

            var decision = refused(UnitPlacement.decide(request));

            assertAll(
                    () -> assertEquals(UnitPlacement.UNIT_INVALID, decision.code(),
                            "a reserved author refuses the placement"),
                    () -> assertTrue(decision.findings().stream().anyMatch(finding ->
                            "author_reserved".equals(finding.rule())), "the finding names author_reserved"),
                    () -> assertFalse(Files.exists(target(projectRoot, ".marshall/config/replan.pmwf")),
                            "nothing is written for a refused placing"));
        }

        @Test
        @DisplayName("a unit whose type differs from its default is refused unit_invalid with INV-GEN-1")
        void differringInterface(@TempDir Path temp) throws Exception {
            var machineBase = Files.createDirectories(temp.resolve("machine"));
            var projectRoot = Files.createDirectories(temp.resolve("project"));
            var text = replanText("designer").replace("type: subworkflow", "type: workflow");
            var request = projectRequest(Operation.PLACE, "replan", text, null, DesignerFixtures.resolver(),
                    machineBase, projectRoot);

            var decision = refused(UnitPlacement.decide(request));

            assertAll(
                    () -> assertEquals(UnitPlacement.UNIT_INVALID, decision.code(),
                            "a changed type refuses the placement"),
                    () -> assertTrue(decision.findings().stream().anyMatch(finding ->
                            "INV-GEN-1".equals(finding.rule())), "the finding names INV-GEN-1"),
                    () -> assertFalse(Files.exists(target(projectRoot, ".marshall/config/replan.pmwf")),
                            "nothing is written for a refused placing"));
        }

        @Test
        @DisplayName("a declared identifier differing from the name is refused unit_invalid")
        void declaredIdentifierMismatch(@TempDir Path temp) throws Exception {
            var machineBase = Files.createDirectories(temp.resolve("machine"));
            var projectRoot = Files.createDirectories(temp.resolve("project"));
            var text = replanText("designer").replace("workflow replan version", "workflow other version");
            var request = projectRequest(Operation.PLACE, "replan", text, null, DesignerFixtures.resolver(),
                    machineBase, projectRoot);

            var decision = refused(UnitPlacement.decide(request));

            assertAll(
                    () -> assertEquals(UnitPlacement.UNIT_INVALID, decision.code(),
                            "the declared identifier mismatch refuses the placement"),
                    () -> assertTrue(decision.findings().stream().anyMatch(finding ->
                                    UnitNames.UNIT_NAME_INVALID.equals(finding.rule())),
                            "the finding names the name refusal code"));
        }
    }

    @Nested
    @DisplayName("Digest")
    class Digest {

        @Test
        @DisplayName("a placing over a changed unit is conflict and the unchanged control is accepted")
        void conflictAndUnchangedControl(@TempDir Path temp) throws Exception {
            var machineBase = Files.createDirectories(temp.resolve("machine"));
            var projectRoot = Files.createDirectories(temp.resolve("project"));
            var existing = parse("replan.pmwf", replanText("designer").replace("The re-planning unit",
                    "The existing project re-planning unit"), UnitOrigin.PROJECT);
            var resolver = DesignerFixtures.resolver(Map.of(), Map.of("replan", existing));
            var digest = resolver.resolvedAt(UnitResolver.Level.PROJECT).get("replan").digest();
            var changed = new StringBuilder(digest).reverse().toString();

            var changedDecision = refused(UnitPlacement.decide(projectRequest(Operation.PLACE, "replan",
                    replanText("designer"), changed, resolver, machineBase, projectRoot)));
            var acceptedRequest = projectRequest(Operation.PLACE, "replan", replanText("designer"), digest,
                    resolver, machineBase, projectRoot);
            var accepted = accepted(UnitPlacement.decide(acceptedRequest));

            assertAll(
                    () -> assertEquals(UnitPlacement.CONFLICT, changedDecision.code(),
                            "a changed digest refuses the placing as conflict"),
                    () -> assertTrue(changedDecision.findings().isEmpty(),
                            "a conflict carries no validation finding"),
                    () -> assertFalse(Files.exists(target(projectRoot, ".marshall/config/replan.pmwf")),
                            "nothing is written by the conflict decision"),
                    () -> assertEquals(Operation.PLACE, accepted.change().operation(),
                            "the unchanged control is accepted for a placing"),
                    () -> assertEquals(target(projectRoot, ".marshall/config/replan.pmwf"),
                            accepted.change().file().toAbsolutePath(), "the change names the confined file"),
                    () -> assertFalse(Files.exists(target(projectRoot, ".marshall/config/replan.pmwf")),
                            "the accepted decision itself writes nothing"),
                    () -> assertInstanceOf(Accepted.class, UnitPlacement.apply(acceptedRequest),
                            "a project-level apply returns the change"),
                    () -> assertFalse(Files.exists(target(projectRoot, ".marshall/config/replan.pmwf")),
                            "the unit landing writes the project-level change"));
        }
    }

    @Nested
    @DisplayName("Removals")
    class Removals {

        @Test
        @DisplayName("a machine removal that breaks one enrolled project is refused naming it")
        void machineRemovalBreaksProject(@TempDir Path temp) throws Exception {
            var machineBase = Files.createDirectories(temp.resolve("machine"));
            var projectRoot = Files.createDirectories(temp.resolve("project"));
            var machineText = replanText("designer");
            var machine = parse("workflows/replan.pmwf", machineText, UnitOrigin.MACHINE);
            var machineResolver = DesignerFixtures.resolver(Map.of("replan", machine), Map.of());
            var envResolver = DesignerFixtures.resolver(Map.of("replan", machine), Map.of());
            var good = environment("project-a", envResolver);
            var bad = Environment.builder().projectId("project-b").resolver(envResolver)
                    .roles(role -> new RoleResolution.Undefined(role, null, "the role is absent"))
                    .skills(DesignerFixtures.skills()).facts(DesignerFixtures.facts())
                    .configHash(DesignerFixtures.CONFIG_HASH).build();
            var targetFile = target(machineBase, "workflows/replan.pmwf");
            Files.createDirectories(targetFile.getParent());
            Files.writeString(targetFile, machineText);
            var auditFile = Files.createDirectories(machineBase.resolve("state")).resolve("audit.jsonl");
            Files.writeString(auditFile, "the audit fixture");
            var request = machineRequest(Operation.REMOVE, "replan", null,
                    machineResolver.resolvedAt(UnitResolver.Level.MACHINE).get("replan").digest(),
                    machineResolver, List.of(good, bad), machineBase, projectRoot);

            var decision = refused(UnitPlacement.apply(request));

            assertAll(
                    () -> assertEquals(UnitPlacement.UNIT_INVALID, decision.code(),
                            "the removal breaking a project is refused"),
                    () -> assertTrue(decision.findings().stream().anyMatch(finding ->
                                    "project-b".equals(finding.projectId()) && "role_undefined".equals(finding.rule())),
                            "the finding names the failing project and its rule"),
                    () -> assertTrue(Files.exists(targetFile), "a refused removal removes nothing"),
                    () -> assertEquals("the audit fixture", Files.readString(auditFile),
                            "no audit record is appended"));
        }

        @Test
        @DisplayName("a project removal validates the next level and returns the delete change without writing")
        void projectRemovalValidatesNextLevel(@TempDir Path temp) throws Exception {
            var machineBase = Files.createDirectories(temp.resolve("machine"));
            var projectRoot = Files.createDirectories(temp.resolve("project"));
            var projectCopy = parse("replan.pmwf", replanText("designer").replace("The re-planning unit",
                    "The project copy of the re-planning unit"), UnitOrigin.PROJECT);
            var machineCopy = parse("replan.pmwf", replanText("designer").replace("The re-planning unit",
                    "The machine copy of the re-planning unit"), UnitOrigin.MACHINE);
            var resolver = DesignerFixtures.resolver(Map.of("replan", machineCopy), Map.of("replan", projectCopy));
            var digest = resolver.resolvedAt(UnitResolver.Level.PROJECT).get("replan").digest();
            var targetFile = target(projectRoot, ".marshall/config/replan.pmwf");
            Files.createDirectories(targetFile.getParent());
            Files.writeString(targetFile, replanText("designer"));
            var request = projectRequest(Operation.REMOVE, "replan", null, digest, resolver, machineBase,
                    projectRoot);

            var decision = accepted(UnitPlacement.apply(request));

            assertAll(
                    () -> assertEquals(Operation.REMOVE, decision.change().operation(),
                            "the removal is accepted"),
                    () -> assertEquals(targetFile, decision.change().file().toAbsolutePath(),
                            "the change names the confined project file"),
                    () -> assertTrue(Files.exists(targetFile),
                            "the project-level change is left to the landing"));
        }
    }

    @Nested
    @DisplayName("The size cap")
    class SizeCap {

        private static String oversized() {
            return replanText("designer") + "#" + "a".repeat(ProjectUnitLoader.MAX_UNIT_FILE_BYTES) + "\n";
        }

        private static List<String> listing(Path root) throws IOException {
            try (var paths = Files.walk(root)) {
                return paths.map(root::relativize).map(Path::toString).sorted().toList();
            }
        }

        @Test
        @DisplayName("a project placing of an oversized text is refused unit_invalid with unit_too_large")
        void projectPlacingIsRefused(@TempDir Path temp) throws Exception {
            var machineBase = Files.createDirectories(temp.resolve("machine"));
            var projectRoot = Files.createDirectories(temp.resolve("project"));
            var request = projectRequest(Operation.PLACE, "replan", oversized(), null, DesignerFixtures.resolver(),
                    machineBase, projectRoot);

            var decided = refused(UnitPlacement.decide(request));
            var applied = refused(UnitPlacement.apply(request));

            assertAll(
                    () -> assertEquals(UnitPlacement.UNIT_INVALID, decided.code(), "the decision is unit_invalid"),
                    () -> assertEquals(List.of(UnitFinding.UNIT_TOO_LARGE),
                            decided.findings().stream().map(UnitValidation.Finding::rule).toList(),
                            "the finding is the loader's unit_too_large"),
                    () -> assertEquals(decided, applied, "apply returns the same refusal"),
                    () -> assertEquals(List.of(""), listing(projectRoot), "the project directory is untouched"));
        }

        @Test
        @DisplayName("a machine apply of an oversized text writes no file: the directory is equal before and after")
        void machineApplyWritesNothing(@TempDir Path temp) throws Exception {
            var machineBase = Files.createDirectories(temp.resolve("machine"));
            var projectRoot = Files.createDirectories(temp.resolve("project"));
            Files.writeString(Files.createDirectories(machineBase.resolve("workflows")).resolve("other.pmwf"),
                    "the neighbour fixture");
            var before = listing(machineBase);
            var enrolled = List.of(environment(PROJECT_ID, DesignerFixtures.resolver()));
            var request = machineRequest(Operation.PLACE, "replan", oversized(), null, DesignerFixtures.resolver(),
                    enrolled, machineBase, projectRoot);

            var applied = refused(UnitPlacement.apply(request));

            assertAll(
                    () -> assertEquals(List.of(UnitFinding.UNIT_TOO_LARGE),
                            applied.findings().stream().map(UnitValidation.Finding::rule).toList(),
                            "the refusal carries unit_too_large"),
                    () -> assertEquals(before, listing(machineBase), "no file is written or removed"),
                    () -> assertEquals("the neighbour fixture",
                            Files.readString(machineBase.resolve("workflows/other.pmwf")),
                            "the neighbour keeps its bytes"));
        }
    }

    @Nested
    @DisplayName("Machine write")
    class MachineWrite {

        @Test
        @DisplayName("an accepted machine placing writes through the confined path and appends no audit record")
        void machinePlaceAndRemove(@TempDir Path temp) throws Exception {
            var machineBase = Files.createDirectories(temp.resolve("machine"));
            var projectRoot = Files.createDirectories(temp.resolve("project"));
            var auditFile = Files.createDirectories(machineBase.resolve("state")).resolve("audit.jsonl");
            Files.writeString(auditFile, "the audit fixture");
            var text = replanText("designer");
            var enrolled = List.of(environment(PROJECT_ID, DesignerFixtures.resolver()));
            var placeRequest = machineRequest(Operation.PLACE, "replan", text, null,
                    DesignerFixtures.resolver(), enrolled, machineBase, projectRoot);

            var placed = accepted(UnitPlacement.apply(placeRequest));
            var targetFile = target(machineBase, "workflows/replan.pmwf");
            assertAll(
                    () -> assertEquals(Operation.PLACE, placed.change().operation(),
                            "the machine placing is accepted"),
                    () -> assertTrue(Files.exists(targetFile), "the machine file was written"),
                    () -> assertEquals(targetFile, placed.change().file().toAbsolutePath(),
                            "the confined path is the target of the change"),
                    () -> assertEquals(text, Files.readString(targetFile), "the machine file holds the text"));

            var machine = parse("workflows/replan.pmwf", text, UnitOrigin.MACHINE);
            var machineResolver = DesignerFixtures.resolver(Map.of("replan", machine), Map.of());
            var removeRequest = machineRequest(Operation.REMOVE, "replan", null,
                    machineResolver.resolvedAt(UnitResolver.Level.MACHINE).get("replan").digest(),
                    machineResolver, List.of(environment(PROJECT_ID,
                            DesignerFixtures.resolver(Map.of("replan", machine), Map.of()))),
                    machineBase, projectRoot);
            var removed = accepted(UnitPlacement.apply(removeRequest));

            assertAll(
                    () -> assertEquals(Operation.REMOVE, removed.change().operation(),
                            "the machine removal is accepted"),
                    () -> assertFalse(Files.exists(targetFile), "the machine file is removed"),
                    () -> assertEquals("the audit fixture", Files.readString(auditFile),
                            "no audit record is appended by either act"));
        }
    }
}
