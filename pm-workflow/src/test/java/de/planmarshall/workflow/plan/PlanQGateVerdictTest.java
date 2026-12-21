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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;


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
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.PlanTaskRecord.Profile;
import de.planmarshall.core.store.PlanTaskRecord.Status;
import de.planmarshall.core.store.PlanTaskRecord.Step;
import de.planmarshall.core.store.PlanTaskRecord.StepStatus;
import de.planmarshall.core.store.PlanTaskRecord.Verification;

/**
 * The pure logic of {@code plan.qgate} ({@link PlanQGateVerdict}): the clean and blocking verdicts from persisted
 * findings alone, the verification-command coverage check and the dependency-graph check, and the clean bundle
 * control.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
@DisplayName("Plan Q-Gate verdict")
class PlanQGateVerdictTest {

    private static PlanTaskRecord task(String id, List<String> dependsOn, Verification verification) {
        return task(id, dependsOn, verification, Profile.IMPLEMENTATION);
    }

    private static PlanTaskRecord task(String id, List<String> dependsOn, Verification verification,
            Profile profile) {
        return PlanTaskRecord.builder()
                .taskId(id)
                .deliverableId("D1")
                .title(Generators.letterStrings(4, 20).next())
                .profile(profile)
                .status(Status.PENDING)
                .dependsOn(dependsOn)
                .derivationDependsOn(dependsOn)
                .skills(List.of("skill://pm/core/SKILL.md"))
                .targetFiles(List.of("pm-core/src/main/java/A.java"))
                .verification(verification)
                .steps(List.of(Step.builder().stepNumber(1).description(Generators.letterStrings(4, 20).next())
                        .status(StepStatus.PENDING).build()))
                .build();
    }

    private static Verification covered() {
        return Verification.builder().commands(List.of("mvn test")).criteria(List.of("the test is green"))
                .manual(false).build();
    }

    private static String commit() {
        var text = new StringBuilder(40);
        for (var index = 0; index < 40; index++) {
            text.append(Character.forDigit(Generators.integers(0, 15).next(), 16));
        }
        return text.toString();
    }

    private static Finding finding(boolean blocking, Resolution resolution) {
        return Finding.builder()
                .formatVersion(Finding.FORMAT_VERSION)
                .findingId("F-1")
                .source(FindingSourceKind.SELF_REVIEW)
                .severity(Severity.MAJOR)
                .raisedAtHead(commit())
                .blocking(blocking)
                .status(FindingStatus.OPEN)
                .resolution(resolution)
                .summary(Generators.letterStrings(5, 20).next())
                .transmitOutcome(TransmitOutcome.PENDING)
                .resolveState(ResolveState.NOT_APPLICABLE)
                .createdAt(Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next()))
                .build();
    }

    @Test
    @DisplayName("decides clean from a clean bundle and blocking from a pending blocking finding alone")
    void verdictFromFindingsAlone() {
        var bundle = List.of(task("TASK-001", List.of(), covered()));

        var clean = PlanQGateVerdict.evaluate(bundle, List.of(finding(false, Resolution.PENDING)));
        var resolved = PlanQGateVerdict.evaluate(bundle, List.of(finding(true, Resolution.FIXED)));
        var blocking = PlanQGateVerdict.evaluate(bundle, List.of(finding(true, Resolution.PENDING)));

        assertAll("The verdict from findings",
                () -> assertEquals(PlanQGateVerdict.CLEAN, clean.verdict(),
                        "A non-blocking finding leaves the gate clean"),
                () -> assertEquals(PlanQGateVerdict.CLEAN, resolved.verdict(),
                        "A resolved blocking finding leaves the gate clean"),
                () -> assertEquals(PlanQGateVerdict.BLOCKING, blocking.verdict(),
                        "A pending blocking finding blocks the gate"),
                () -> assertTrue(clean.mechanicalFindings().isEmpty(),
                        "A clean bundle returns no mechanical finding"),
                () -> assertEquals(PlanQGateVerdict.NOT_FILED, clean.filing(),
                        "The filing seam is named not_filed"));
    }

    @Test
    @DisplayName("blocks on an uncovered verification command")
    void blocksOnVerificationCoverage() {
        var uncovered = Verification.builder().commands(List.of()).criteria(List.of("the test is green"))
                .manual(false).build();

        var result = PlanQGateVerdict.evaluate(List.of(task("TASK-001", List.of(), uncovered)), List.of());

        assertAll("The coverage check",
                () -> assertEquals(PlanQGateVerdict.BLOCKING, result.verdict(),
                        "A task without a verification command blocks"),
                () -> assertEquals(1, result.mechanicalFindings().size(),
                        "One mechanical finding is returned"),
                () -> assertEquals(PlanQGateVerdict.RULE_VERIFICATION_COVERAGE,
                        result.mechanicalFindings().getFirst().ruleId(),
                        "The finding names the coverage rule"),
                () -> assertEquals("TASK-001", result.mechanicalFindings().getFirst().taskId(),
                        "The finding names the task"));
    }

    @Test
    @DisplayName("blocks on a dependency cycle of the task bundle")
    void blocksOnDependencyGraph() {
        var cyclic = List.of(task("TASK-001", List.of("TASK-002"), covered()),
                task("TASK-002", List.of("TASK-001"), covered()));

        var result = PlanQGateVerdict.evaluate(cyclic, List.of());

        assertAll("The dependency check",
                () -> assertEquals(PlanQGateVerdict.BLOCKING, result.verdict(),
                        "A cyclic task graph blocks"),
                () -> assertEquals(1, result.mechanicalFindings().size(),
                        "One mechanical finding is returned"),
                () -> assertEquals(PlanQGateVerdict.RULE_DEPENDENCY_GRAPH,
                        result.mechanicalFindings().getFirst().ruleId(),
                        "The finding names the dependency graph rule"));
    }

    @Test
    @DisplayName("checks the verification-command coverage of every task profile")
    void coverageChecksEveryProfile() {
        var uncovered = Verification.builder().commands(List.of()).criteria(List.of("the test is green"))
                .manual(false).build();
        var profiles = Profile.values();
        var bundle = new ArrayList<PlanTaskRecord>();
        for (var index = 0; index < profiles.length; index++) {
            bundle.add(task("TASK-%03d".formatted(index + 1), List.of(), uncovered, profiles[index]));
        }

        var result = PlanQGateVerdict.evaluate(bundle, List.of());

        assertAll("The profile coverage",
                () -> assertEquals(PlanQGateVerdict.BLOCKING, result.verdict(),
                        "An uncovered task blocks whatever its profile"),
                () -> assertEquals(profiles.length, result.mechanicalFindings().size(),
                        "Every uncovered task returns a finding"),
                () -> assertEquals(bundle.stream().map(PlanTaskRecord::taskId).toList(),
                        result.mechanicalFindings().stream().map(PlanQGateVerdict.MechanicalFinding::taskId)
                                .toList(), "The findings name every uncovered task"));
    }

    @Test
    @DisplayName("accepts a task with a verification command and no criterion")
    void acceptsCommandWithoutCriterion() {
        var verification = Verification.builder().commands(List.of("mvn test")).criteria(List.of())
                .manual(false).build();

        var result = PlanQGateVerdict.evaluate(List.of(task("TASK-001", List.of(), verification)), List.of());

        assertAll("The command coverage",
                () -> assertEquals(PlanQGateVerdict.CLEAN, result.verdict(),
                        "A verification command covers the task"),
                () -> assertTrue(result.mechanicalFindings().isEmpty(),
                        "No mechanical finding is returned"));
    }

    @Test
    @DisplayName("accepts the matched control of a clean bundle")
    void acceptsCleanBundle() {
        var bundle = List.of(task("TASK-001", List.of(), covered()),
                task("TASK-002", List.of("TASK-001"), covered()));

        var result = PlanQGateVerdict.evaluate(bundle, List.of());

        assertAll("The clean control",
                () -> assertEquals(PlanQGateVerdict.CLEAN, result.verdict(),
                        "A clean bundle is clean"),
                () -> assertTrue(result.mechanicalFindings().isEmpty(),
                        "A clean bundle has no mechanical finding"));
    }
}
