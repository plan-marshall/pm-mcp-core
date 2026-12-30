/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.getCurrentArgument;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.FindingStatus;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.findings.ResolveState;
import de.planmarshall.core.findings.Severity;
import de.planmarshall.core.findings.TransmitOutcome;
import de.planmarshall.core.spi.VerificationDerivation;
import de.planmarshall.core.spi.VerificationDerivation.Derived;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.PlanTaskRecord.Profile;
import de.planmarshall.core.store.PlanTaskRecord.Status;
import de.planmarshall.core.store.PlanTaskRecord.Step;
import de.planmarshall.core.store.PlanTaskRecord.StepStatus;
import de.planmarshall.core.store.PlanTaskRecord.Verification;
import de.planmarshall.workflow.engine.PlanQGateVerdict;
import de.planmarshall.workflow.envelope.SizeTokenTable;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;
import de.planmarshall.workflow.verify.DeclarationBounds;

/**
 * The declared paths of a task after its description (PM-PHASE-4): the description replaces the task's
 * {@code target_files} and never its declared paths, so the later derivations of {@code plan.revise-tasks} and of the
 * Q-Gate still read a declared path the description left out. The hazard is a declared path no route claims that
 * disappears with the description, and a task with declared Java paths and documentation target files that the gate
 * blocks although it carries commands.
 */
@EnableGeneratorController
@DisplayName("Declared paths of a described task")
class DeclaredPathsTest {

    private static final String COMMAND = "mvn -pl pm-core verify";

    private static String name() {
        return Generators.letterStrings(4, 12).next();
    }

    private static Step step() {
        return Step.builder().stepNumber(1).description(name()).status(StepStatus.PENDING).build();
    }

    private static PlanTaskRecord derived(List<String> declaredPaths) {
        return PlanTaskRecord.builder()
                .taskId("TASK-001")
                .deliverableId("D1")
                .title(name())
                .profile(Profile.IMPLEMENTATION)
                .status(Status.PENDING)
                .dependsOn(List.of())
                .derivationDependsOn(List.of())
                .skills(List.of("skill://pm/core/SKILL.md"))
                .targetFiles(declaredPaths)
                .verification(Verification.builder().commands(List.of(COMMAND)).criteria(List.of(name()))
                        .manual(false).build())
                .steps(List.of(step()))
                .build();
    }

    /**
     * A derivation that answers by the paths it is asked: a Java path derives the command, every other path is
     * returned unverified. It records each asked path list.
     */
    private static VerificationDerivation derivation(List<List<String>> asked) {
        VerificationDerivation port = createMock(VerificationDerivation.class);
        expect(port.derive(anyObject())).andAnswer(() -> {
            List<String> paths = getCurrentArgument(0);
            asked.add(List.copyOf(paths));
            var unverified = paths.stream().filter(path -> !path.endsWith(".java")).toList();
            return new Derived(unverified.size() == paths.size() ? List.of() : List.of(COMMAND), unverified);
        }).anyTimes();
        replay(port);
        return port;
    }

    private static List<PlanTaskRecord> described(PlanTaskRecord declared, List<String> targetFiles,
            VerificationDerivation port) {
        var order = TaskDescriptionSubmission.orderTasks(List.of(declared), DeclarationBounds.METHOD_TEST_FIRST);
        var submission = new TaskDescriptionSubmission.Submission("TASK-001", name(), List.of(step()), targetFiles,
                List.of());
        var packing = TaskDescriptionSubmission.Packing.builder().role("execute-implementer")
                .tools(Set.of("pm.files.write")).moduleByDeliverable(Map.of("D1", "pm-core")).build();
        var result = TaskDescriptionSubmission.describe(List.of(declared), order, List.of(submission),
                SizeTokenTable.COMPILED_DEFAULTS, port, packing);
        return assertInstanceOf(TaskDescriptionSubmission.Described.class, result,
                "The description is accepted").tasks();
    }

    private static Finding blockingFinding() {
        return Finding.builder()
                .formatVersion(Finding.FORMAT_VERSION)
                .findingId("F-1")
                .source(FindingSourceKind.SELF_REVIEW)
                .severity(Severity.MAJOR)
                .raisedAtHead(WorkflowGenerators.commitShas().next())
                .blocking(true)
                .status(FindingStatus.OPEN)
                .resolution(Resolution.PENDING)
                .summary(name())
                .transmitOutcome(TransmitOutcome.PENDING)
                .resolveState(ResolveState.NOT_APPLICABLE)
                .createdAt(Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next()))
                .build();
    }

    @Test
    @DisplayName("a later revise reports a declared path no route claims that the description left out")
    void reviseReportsTheDeclaredUnclaimedPath() {
        var java = "pm-core/src/main/java/" + name() + ".java";
        var unclaimed = name() + "/" + name() + ".bin";
        var asked = new ArrayList<List<String>>();
        var port = derivation(asked);
        var tasks = described(derived(List.of(java, unclaimed)), List.of(java), port);
        asked.clear();
        var revised = "pm-core/src/main/java/" + name() + ".java";

        var result = TaskRevision.revise(tasks, new TaskRevision.Revision("TASK-001", name(), List.of(step()),
                List.of(revised), List.of()), List.of(blockingFinding()), SizeTokenTable.COMPILED_DEFAULTS, port);

        var done = assertInstanceOf(TaskRevision.Done.class, result, "The revision is accepted");
        assertAll("The declared path after the description",
                () -> assertEquals(List.of(List.of(java, unclaimed, revised)), asked,
                        "The revision derives over the declared paths too"),
                () -> assertEquals(List.of(unclaimed), done.unverified(),
                        "The declared unclaimed path is reported"),
                () -> assertEquals(List.of(revised), done.tasks().getFirst().targetFiles(),
                        "The target files are the revision's"));
    }

    @Test
    @DisplayName("the Q-Gate reports a declared path no route claims that the description left out")
    void gateReportsTheDeclaredUnclaimedPath() {
        var java = "pm-core/src/main/java/" + name() + ".java";
        var unclaimed = name() + "/" + name() + ".bin";
        var asked = new ArrayList<List<String>>();
        var port = derivation(asked);
        var tasks = described(derived(List.of(java, unclaimed)), List.of(java), port);

        var result = PlanQGateVerdict.evaluate(tasks, List.of(), port);

        assertAll("The gate over the declared paths",
                () -> assertEquals(1, result.mechanicalFindings().size(), "The unclaimed path is one finding"),
                () -> assertEquals(PlanQGateVerdict.RULE_UNVERIFIED_PATHS,
                        result.mechanicalFindings().getFirst().ruleId(), "The finding is the unverified path"),
                () -> assertTrue(result.mechanicalFindings().getFirst().detail().contains(unclaimed),
                        "The finding names the declared path"));
    }

    @Test
    @DisplayName("a task with declared Java paths and documentation target files passes the gate's command check")
    void documentationTargetsOfAJavaTaskPassTheGate() {
        var java = "pm-core/src/main/java/" + name() + ".java";
        var documentation = "doc/" + name() + ".adoc";
        var port = derivation(new ArrayList<>());
        var tasks = described(derived(List.of(java)), List.of(documentation), port);

        var result = PlanQGateVerdict.evaluate(tasks, List.of(), port);

        assertAll("The described task at the gate",
                () -> assertEquals(List.of(COMMAND), tasks.getFirst().verification().commands(),
                        "The description kept the task's command"),
                () -> assertEquals(PlanQGateVerdict.CLEAN, result.verdict(),
                        "A task that carries commands is not blocked"),
                () -> assertTrue(result.mechanicalFindings().stream().noneMatch(
                        PlanQGateVerdict.MechanicalFinding::blocking), "No finding of the task blocks"));
    }
}
