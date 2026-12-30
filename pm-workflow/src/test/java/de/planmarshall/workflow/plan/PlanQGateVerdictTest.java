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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;


import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingPhase;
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

    private static VerificationDerivation derivation(List<String> commands, List<String> unverified) {
        VerificationDerivation mock = createMock(VerificationDerivation.class);
        expect(mock.derive(EasyMock.anyObject())).andReturn(new Derived(commands, unverified)).anyTimes();
        replay(mock);
        return mock;
    }

    private static VerificationDerivation derivation() {
        return derivation(List.of("mvn test"), List.of());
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

        var clean = PlanQGateVerdict.evaluate(bundle, List.of(finding(false, Resolution.PENDING)), derivation());
        var resolved = PlanQGateVerdict.evaluate(bundle, List.of(finding(true, Resolution.FIXED)), derivation());
        var blocking = PlanQGateVerdict.evaluate(bundle, List.of(finding(true, Resolution.PENDING)), derivation());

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

        var result = PlanQGateVerdict.evaluate(List.of(task("TASK-001", List.of(), uncovered)), List.of(), derivation());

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

        var result = PlanQGateVerdict.evaluate(cyclic, List.of(), derivation());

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

        var result = PlanQGateVerdict.evaluate(bundle, List.of(), derivation());

        assertAll("The profile coverage",
                () -> assertEquals(PlanQGateVerdict.BLOCKING, result.verdict(),
                        "An uncovered task blocks whatever its profile"),
                () -> assertEquals(profiles.length, result.mechanicalFindings().size(),
                        "Every uncovered task returns a finding"),
                () -> assertEquals(bundle.stream().map(PlanTaskRecord::taskId).toList(),
                        result.mechanicalFindings().stream().map(PlanQGateVerdict.MechanicalFinding::taskId)
                                .toList(), "The findings name every uncovered task"));
    }

    @ParameterizedTest
    @EnumSource(value = Profile.class, names = {"IMPLEMENTATION", "MODULE_TESTING", "INTEGRATION_TESTING"})
    @DisplayName("blocks an implementing or testing task with a command and no criterion")
    void blocksTaskWithoutCriterion(Profile profile) {
        var verification = Verification.builder().commands(List.of("mvn test")).criteria(List.of())
                .manual(false).build();

        var result = PlanQGateVerdict.evaluate(List.of(task("TASK-001", List.of(), verification, profile)),
                List.of(), derivation());

        assertAll("The criterion check",
                () -> assertEquals(PlanQGateVerdict.BLOCKING, result.verdict(),
                        "A task without a criterion blocks the gate"),
                () -> assertEquals(List.of(PlanQGateVerdict.RULE_VERIFICATION_CRITERION),
                        result.mechanicalFindings().stream().map(PlanQGateVerdict.MechanicalFinding::ruleId)
                                .toList(), "The finding names the criterion rule"),
                () -> assertTrue(result.mechanicalFindings().getFirst().blocking(),
                        "The criterion finding is blocking"));
    }

    @Test
    @DisplayName("accepts a verification task with a command and no criterion")
    void acceptsVerificationTaskWithoutCriterion() {
        var verification = Verification.builder().commands(List.of("mvn test")).criteria(List.of())
                .manual(false).build();

        var result = PlanQGateVerdict.evaluate(
                List.of(task("TASK-001", List.of(), verification, Profile.VERIFICATION)), List.of(), derivation());

        assertAll("The read-only control",
                () -> assertEquals(PlanQGateVerdict.CLEAN, result.verdict(),
                        "A verification task needs no criterion"),
                () -> assertTrue(result.mechanicalFindings().isEmpty(), "No mechanical finding is returned"));
    }

    @ParameterizedTest
    @EnumSource(value = Status.class, names = {"REMOVED", "INFEASIBLE"})
    @DisplayName("reads no per-task check for a removed or infeasible task: no command, no criterion, no derivation")
    void endedTaskIsNotChecked(Status status) {
        var disposition = PlanTaskRecord.Disposition.builder()
                .by(status == Status.REMOVED ? PlanTaskRecord.DispositionBy.OUTLINE_GATE
                        : PlanTaskRecord.DispositionBy.WORKER)
                .reason(Generators.letterStrings(5, 20).next())
                .evidence(status == Status.INFEASIBLE ? Generators.letterStrings(5, 20).next() : null)
                .recordedAt(Instant.EPOCH).build();
        var ended = task("TASK-001", List.of(), null).toBuilder().status(status).disposition(disposition).build();

        var result = PlanQGateVerdict.evaluate(List.of(ended), List.of(),
                derivation(List.of(), List.of("pm-core/src/main/java/A.java")));

        assertAll("The ended task",
                () -> assertEquals(PlanQGateVerdict.CLEAN, result.verdict(), "An ended task blocks no gate"),
                () -> assertTrue(result.mechanicalFindings().isEmpty(), "No check reads an ended task"));
    }

    @Test
    @DisplayName("blocks when the second derivation verifies none of a task's target files")
    void blocksWhollyUnverifiedTask() {
        var unverified = List.of("pm-core/src/main/java/A.java");

        var result = PlanQGateVerdict.evaluate(List.of(task("TASK-001", List.of(), covered())), List.of(),
                derivation(List.of(), unverified));

        var finding = result.mechanicalFindings().getFirst();
        assertAll("The unverified task",
                () -> assertEquals(PlanQGateVerdict.BLOCKING, result.verdict(),
                        "A task no path of which is verified blocks"),
                () -> assertEquals(PlanQGateVerdict.RULE_UNVERIFIED_PATHS, finding.ruleId(),
                        "The finding names the unverified-paths rule"),
                () -> assertEquals("TASK-001", finding.taskId(), "The finding names the task"),
                () -> assertTrue(finding.detail().contains(unverified.getFirst()),
                        "The finding names the unverified path"));
    }

    @Test
    @DisplayName("flags a partly verified task without blocking the gate")
    void flagsPartlyVerifiedTask() {
        var result = PlanQGateVerdict.evaluate(List.of(task("TASK-001", List.of(), covered())), List.of(),
                derivation(List.of("mvn test"), List.of("doc/unclaimed.txt")));

        assertAll("The partly verified task",
                () -> assertEquals(PlanQGateVerdict.CLEAN, result.verdict(),
                        "A partly verified task does not block"),
                () -> assertEquals(1, result.mechanicalFindings().size(), "The unverified path is still flagged"),
                () -> assertFalse(result.mechanicalFindings().getFirst().blocking(),
                        "The flag is a non-blocking finding"));
    }

    @ParameterizedTest
    @ValueSource(strings = {VerificationDerivation.Refused.BUILD_MAP_UNSEEDED,
            VerificationDerivation.Refused.BUILD_MAP_INVALID})
    @DisplayName("answers precondition_unmet with the refusal as its reason and returns no finding")
    void buildMapRefusalStopsThePlan(String refusal) {
        VerificationDerivation refusing = createMock(VerificationDerivation.class);
        expect(refusing.derive(EasyMock.anyObject())).andReturn(new VerificationDerivation.Refused(refusal))
                .anyTimes();
        replay(refusing);
        var uncovered = Verification.builder().commands(List.of()).criteria(List.of()).manual(false).build();
        var bundle = List.of(task("TASK-001", List.of(), uncovered),
                task("TASK-002", List.of("TASK-001"), covered()));

        var result = PlanQGateVerdict.evaluate(bundle, List.of(finding(true, Resolution.PENDING)), refusing);

        assertAll("The build map refusal",
                () -> assertEquals(PlanQGateVerdict.PRECONDITION_UNMET, result.verdict(),
                        "A refusing build map is its own outcome"),
                () -> assertTrue(result.preconditionUnmet(), "The result says the plan stops"),
                () -> assertEquals(refusal, result.reason(), "The reason is the build map's refusal"),
                () -> assertTrue(result.mechanicalFindings().isEmpty(),
                        "No finding is returned for a remediation to answer"),
                () -> assertEquals("build_map", PlanQGateVerdict.SETUP_ASPECT_BUILD_MAP,
                        "The repairing setup aspect is build_map"));
    }

    @Test
    @DisplayName("answers precondition_unmet with build_map_unseeded, files nothing, and is clean once the map is seeded")
    void buildMapRefusalIsItsOwnOutcome() {
        VerificationDerivation refusing = createMock(VerificationDerivation.class);
        expect(refusing.derive(EasyMock.anyObject()))
                .andReturn(new VerificationDerivation.Refused(VerificationDerivation.Refused.BUILD_MAP_UNSEEDED))
                .anyTimes();
        replay(refusing);
        var bundle = List.of(task("TASK-001", List.of(), covered()),
                task("TASK-002", List.of("TASK-001"), covered()));
        var appended = new ArrayList<Finding>();
        var filing = new PlanQGateVerdict.Filing(FindingPhase.PHASE_4_PLAN, commit(), Instant.EPOCH);

        var refused = PlanQGateVerdict.evaluate(bundle, List.of(), refusing, filing, () -> "F-1", appended::add);
        var seeded = PlanQGateVerdict.evaluate(bundle, List.copyOf(appended), derivation(), filing, () -> "F-2",
                appended::add);

        // precondition_unmet and build_map_unseeded are the specification's condition and reason
        assertAll("The refusal of the build map",
                () -> assertEquals("precondition_unmet", refused.verdict(), "The refusal is its own outcome"),
                () -> assertEquals("build_map_unseeded", refused.reason(), "The reason is build_map_unseeded"),
                () -> assertEquals(PlanQGateVerdict.NOT_FILED, refused.filing(), "The filing is not_filed"),
                () -> assertTrue(appended.isEmpty(), "No finding is filed for a refusal"),
                () -> assertTrue(refused.filed().isEmpty(), "The result names no filed finding"),
                () -> assertEquals(PlanQGateVerdict.CLEAN, seeded.verdict(),
                        "The same tasks are clean once seeded"));
    }

    @Test
    @DisplayName("files every mechanical finding as a qgate finding with its phase through the write seam")
    void filesMechanicalFindings() {
        var uncovered = Verification.builder().commands(List.of()).criteria(List.of()).manual(true).build();
        var head = commit();
        var createdAt = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
        var appended = new ArrayList<Finding>();
        var filing = new PlanQGateVerdict.Filing(FindingPhase.PHASE_4_PLAN, head, createdAt);
        var ids = List.of("F-7", "F-8").iterator();

        var result = PlanQGateVerdict.evaluate(
                List.of(task("TASK-001", List.of(), uncovered, Profile.VERIFICATION)), List.of(),
                derivation(List.of("mvn test"), List.of("doc/unclaimed.txt")), filing, ids::next, appended::add);

        var first = appended.getFirst();
        assertAll("The filed findings",
                () -> assertEquals(PlanQGateVerdict.FILED, result.filing(), "The filing state is filed"),
                () -> assertEquals(2, appended.size(), "Both mechanical findings reach the seam"),
                () -> assertEquals(appended, result.filed(), "The result names the filed findings"),
                () -> assertEquals(List.of("F-7", "F-8"), appended.stream().map(Finding::findingId).toList(),
                        "The findings take the allocator's ids"),
                () -> assertEquals(FindingSourceKind.QGATE, first.source(), "The source of the finding is qgate"),
                () -> assertEquals(FindingPhase.PHASE_4_PLAN, first.phase(), "The finding carries the phase"),
                () -> assertEquals(head, first.raisedAtHead(), "The finding is raised at the given head"),
                () -> assertEquals(PlanQGateVerdict.RULE_VERIFICATION_COVERAGE, first.ruleId(),
                        "The finding carries the rule id"),
                () -> assertTrue(first.blocking(), "The coverage finding is filed as blocking"),
                () -> assertEquals(Resolution.PENDING, first.resolution(), "The filed finding is pending"),
                () -> assertFalse(appended.get(1).blocking(), "The flag is filed as non-blocking"),
                () -> assertEquals(Severity.MINOR, appended.get(1).severity(),
                        "A non-blocking finding is filed as minor"));
    }

    @Test
    @DisplayName("checks the bundle alone without the derivation port: coverage, criterion and graph")
    void bundleChecksWithoutThePort() {
        var bare = Verification.builder().commands(List.of("mvn test")).criteria(List.of()).manual(false).build();

        var blocked = PlanQGateVerdict.evaluate(List.of(task("TASK-001", List.of(), bare)), List.of());
        var clean = PlanQGateVerdict.evaluate(List.of(task("TASK-001", List.of(), covered())), List.of());

        assertAll("The bundle checks",
                () -> assertEquals(PlanQGateVerdict.BLOCKING, blocked.verdict(),
                        "A missing criterion blocks without the port"),
                () -> assertEquals(PlanQGateVerdict.RULE_VERIFICATION_CRITERION,
                        blocked.mechanicalFindings().getFirst().ruleId(), "The criterion rule is named"),
                () -> assertEquals(PlanQGateVerdict.CLEAN, clean.verdict(), "A covered bundle is clean"));
    }

    @Test
    @DisplayName("files a finding without a task, the graph refusal, with its detail as the summary")
    void filesFindingWithoutTask() {
        var cyclic = List.of(task("TASK-001", List.of("TASK-002"), covered()),
                task("TASK-002", List.of("TASK-001"), covered()));
        var appended = new ArrayList<Finding>();

        var result = PlanQGateVerdict.evaluate(cyclic, List.of(), derivation(),
                new PlanQGateVerdict.Filing(FindingPhase.PHASE_4_PLAN, commit(), Instant.EPOCH), () -> "F-1",
                appended::add);

        assertAll("The finding without a task",
                () -> assertEquals(1, appended.size(), "The graph refusal is filed once"),
                () -> assertEquals(result.mechanicalFindings().getFirst().detail(), appended.getFirst().summary(),
                        "The summary is the detail alone"),
                () -> assertNull(result.reason(), "A blocking verdict carries no reason"),
                () -> assertEquals("F-1", appended.getFirst().findingId(), "The id is the allocator's id"));
    }

    @Test
    @DisplayName("files nothing and names not_filed without the seam")
    void filesNothingWithoutTheSeam() {
        var result = PlanQGateVerdict.evaluate(List.of(task("TASK-001", List.of(), covered())), List.of(),
                derivation());

        assertAll("The evaluation without filing",
                () -> assertEquals(PlanQGateVerdict.NOT_FILED, result.filing(), "The filing state is not_filed"),
                () -> assertTrue(result.filed().isEmpty(), "No finding reaches the seam"));
    }

    @Test
    @DisplayName("accepts the matched control of a clean bundle")
    void acceptsCleanBundle() {
        var bundle = List.of(task("TASK-001", List.of(), covered()),
                task("TASK-002", List.of("TASK-001"), covered()));

        var result = PlanQGateVerdict.evaluate(bundle, List.of(), derivation());

        assertAll("The clean control",
                () -> assertEquals(PlanQGateVerdict.CLEAN, result.verdict(),
                        "A clean bundle is clean"),
                () -> assertTrue(result.mechanicalFindings().isEmpty(),
                        "A clean bundle has no mechanical finding"));
    }
}
