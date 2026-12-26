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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.RemediationClass;
import de.planmarshall.core.findings.RemediationRound;
import de.planmarshall.core.findings.Severity;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.ast.CallValue;
import de.planmarshall.workflow.engine.LoopBackBudget;
import de.planmarshall.workflow.engine.ReplanFixtures;
import de.planmarshall.workflow.verify.SecurityCalibration.Cap;
import de.planmarshall.workflow.verify.SecurityCalibration.PlanBuildJob;

/**
 * The security-audit calibration (Phase Workflows § Security Audit Calibration, items 2 and 3) and the
 * {@code security_severity_caps} declaration of the finalize phase unit.
 */
// Fixture paths, job ids, plan ids and closed vocabulary values are contract literals of these tests.
@EnableGeneratorController
@DisplayName("Security calibration")
class SecurityCalibrationTest {

    private static final String JOB_ID = "b-0123456789abcdef";
    private static final String FAILED_TEST = "src/AppTest.java:shouldReject";
    private static final String FIX_COMMIT = "0123456789abcdef0123456789abcdef01234567";

    private static Finding baseFinding() {
        return CoreGenerators.findings().next();
    }

    private static Finding.Security security(Finding.Security.AttackerPosition position,
            Finding.Security.PrivilegesRequired privileges, Finding.Security.EvidenceLevel level, String capRule) {
        var ingress = baseFinding().security().ingress();
        var reproducedTest = level == Finding.Security.EvidenceLevel.TEST_REPRODUCED ? FAILED_TEST : null;
        return new Finding.Security(ingress, position, privileges, level, reproducedTest, capRule);
    }

    private static Finding audit(Finding.Security security, Severity submitted) {
        return baseFinding().toBuilder()
                .source(FindingSourceKind.SECURITY_AUDIT)
                .severity(submitted)
                .submittedSeverity(null)
                .security(security)
                .evidence(new Finding.Evidence(Finding.Evidence.EvidenceClass.NONE, JOB_ID, false))
                .build();
    }

    private static List<Cap> shippedCaps() {
        var declaration = DeclarationBounds.schema(DeclarationBounds.FINALIZE_UNIT).orElseThrow().stream()
                .filter(candidate -> DeclarationBounds.SECURITY_SEVERITY_CAPS.equals(candidate.name()))
                .findFirst().orElseThrow();
        return SecurityCalibration.caps(declaration.shipped());
    }

    private static List<PlanBuildJob> reproducingJob() {
        return List.of(new PlanBuildJob(JOB_ID, List.of(FAILED_TEST)));
    }

    private static WorkflowStatus.RoundRecord round(String findingId, String test, String fixCommit) {
        return new WorkflowStatus.RoundRecord(1, List.of(findingId), Map.of(findingId, test), fixCommit);
    }

    /**
     * Calls the production calibration with a round record that binds the finding to its fix commit when
     * {@code bound} is true; an unbound call is the model copying a test name from the red job without a round record.
     */
    private static Finding calibrate(Finding finding, List<SecurityCalibration.Cap> caps,
            List<PlanBuildJob> jobs, boolean bound) {
        var rounds = bound
                ? List.of(round(finding.findingId(), FAILED_TEST, FIX_COMMIT))
                : List.<WorkflowStatus.RoundRecord>of();
        return SecurityCalibration.calibrate(finding, caps, jobs, rounds);
    }

    @Nested
    @DisplayName("The evidence level")
    class EvidenceLevel {

        @Test
        @DisplayName("test_reproduced needs a build job of the plan whose run failed a test")
        void reproducedNeedsAReproducingJob() {
            var reproduced = audit(security(Finding.Security.AttackerPosition.REMOTE_UNAUTHENTICATED,
                    Finding.Security.PrivilegesRequired.NONE, Finding.Security.EvidenceLevel.TEST_REPRODUCED, null),
                    Severity.BLOCKER);

            var withJob = calibrate(reproduced, shippedCaps(), reproducingJob(), true);
            var withoutJob = calibrate(reproduced, shippedCaps(), List.of(), true);
            var otherJob = calibrate(reproduced, shippedCaps(),
                    List.of(new PlanBuildJob("b-ffffffffffffffff", List.of(FAILED_TEST))), true);
            var jobWithoutTests = calibrate(reproduced, shippedCaps(),
                    List.of(new PlanBuildJob(JOB_ID, List.of())), true);

            assertAll(
                    () -> assertEquals(Finding.Security.EvidenceLevel.TEST_REPRODUCED,
                            withJob.security().evidenceLevel(), "a reproducing build job keeps test_reproduced"),
                    () -> assertEquals(Severity.BLOCKER, withJob.severity(),
                            "no cap holds for a reproduced claim"),
                    () -> assertEquals(Finding.Security.EvidenceLevel.REASONED, withoutJob.security().evidenceLevel(),
                            "no build job of the plan records reasoned"),
                    () -> assertEquals(Severity.MAJOR, withoutJob.severity(),
                            "the reasoned cap lowers the unbacked claim"),
                    () -> assertEquals("evidence_level: reasoned", withoutJob.security().capRule(),
                            "the unbacked claim names the reasoned cap"),
                    () -> assertEquals(Finding.Security.EvidenceLevel.REASONED, otherJob.security().evidenceLevel(),
                            "another job id records reasoned"),
                    () -> assertEquals(Finding.Security.EvidenceLevel.REASONED, jobWithoutTests.security()
                            .evidenceLevel(), "a job with no failed test records reasoned"));
        }

        @Test
        @DisplayName("test_reproduced needs the cited job to have failed the named reproducing test")
        void reproducedNeedsTheJobToNameTheTest() {
            var reproduced = audit(security(Finding.Security.AttackerPosition.REMOTE_UNAUTHENTICATED,
                    Finding.Security.PrivilegesRequired.NONE, Finding.Security.EvidenceLevel.TEST_REPRODUCED, null),
                    Severity.BLOCKER);
            // One unrelated red job of the plan: the test is a contract literal naming the failing test.
            var unrelatedRedJob = List.of(new PlanBuildJob(JOB_ID, List.of("src/OtherTest.java:shouldPass")));
            var matchingJob = reproducingJob();

            var unrelated = calibrate(reproduced, shippedCaps(), unrelatedRedJob, true);
            var matched = calibrate(reproduced, shippedCaps(), matchingJob, true);

            assertAll(
                    () -> assertEquals(Finding.Security.EvidenceLevel.REASONED,
                            unrelated.security().evidenceLevel(), "an unrelated red job keeps reasoned"),
                    () -> assertEquals(Severity.MAJOR, unrelated.severity(),
                            "the reasoned cap lowers the unbound claim"),
                    () -> assertNull(unrelated.security().reproducedTest(),
                            "the unbound claim loses its reproducing test"),
                    () -> assertEquals(Finding.Security.EvidenceLevel.TEST_REPRODUCED,
                            matched.security().evidenceLevel(), "the matching job lifts the cap"),
                    () -> assertEquals(FAILED_TEST, matched.security().reproducedTest(),
                            "the matched job keeps the reproducing test"),
                    () -> assertEquals(Severity.BLOCKER, matched.severity(),
                            "the matched job leaves the severity uncapped"));
        }

        @Test
        @DisplayName("a finding without evidence cannot hold test_reproduced")
        void missingEvidenceRecordsReasoned() {
            var noEvidence = audit(security(Finding.Security.AttackerPosition.REMOTE_UNAUTHENTICATED,
                    Finding.Security.PrivilegesRequired.NONE, Finding.Security.EvidenceLevel.TEST_REPRODUCED, null),
                    Severity.MINOR).toBuilder().evidence(null).build();

            var calibrated = calibrate(noEvidence, shippedCaps(), reproducingJob(), true);

            assertAll(
                    () -> assertEquals(Finding.Security.EvidenceLevel.REASONED,
                            calibrated.security().evidenceLevel(), "missing evidence records reasoned"),
                    () -> assertEquals(Severity.MINOR, calibrated.severity(),
                            "a submission below every cap stays unchanged"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"no commit", "another finding", "another test", "no test", "no round"})
        @DisplayName("a round that binds less than this test to a committed fix of this finding records reasoned")
        void weakerRoundRecordsReasoned(String weaker) {
            var submitted = audit(security(Finding.Security.AttackerPosition.REMOTE_UNAUTHENTICATED,
                    Finding.Security.PrivilegesRequired.NONE, Finding.Security.EvidenceLevel.TEST_REPRODUCED, null),
                    Severity.BLOCKER);
            var id = submitted.findingId();
            var rounds = switch (weaker) {
                case "no commit" -> List.of(round(id, FAILED_TEST, null));
                case "another finding" -> List.of(round(id + "9", FAILED_TEST, FIX_COMMIT));
                case "another test" -> List.of(round(id, "src/OtherTest.java:shouldPass", FIX_COMMIT));
                case "no test" -> List.of(new WorkflowStatus.RoundRecord(1, List.of(id), Map.of(), FIX_COMMIT));
                default -> List.<WorkflowStatus.RoundRecord>of();
            };

            var calibrated = SecurityCalibration.calibrate(submitted, shippedCaps(), reproducingJob(), rounds);

            assertAll("the weaker binding",
                    () -> assertEquals(Finding.Security.EvidenceLevel.REASONED,
                            calibrated.security().evidenceLevel(), "the weaker round keeps the finding reasoned"),
                    () -> assertEquals(Severity.MAJOR, calibrated.severity(),
                            "the reasoned cap lowers the blocker"));
        }

        @Test
        @DisplayName("a round split over two records binds nothing: one record names the test and the commit")
        void bindingIsOneRecord() {
            var submitted = audit(security(Finding.Security.AttackerPosition.REMOTE_UNAUTHENTICATED,
                    Finding.Security.PrivilegesRequired.NONE, Finding.Security.EvidenceLevel.TEST_REPRODUCED, null),
                    Severity.BLOCKER);
            var id = submitted.findingId();

            var calibrated = SecurityCalibration.calibrate(submitted, shippedCaps(), reproducingJob(),
                    List.of(round(id, FAILED_TEST, null), round(id, "src/OtherTest.java:shouldPass", FIX_COMMIT)));

            assertEquals(Finding.Security.EvidenceLevel.REASONED, calibrated.security().evidenceLevel(),
                    "the test and the commit stand in different rounds");
        }

        @Test
        @DisplayName("a finding of an in-branch round is reproduced once the fix commit is attached to the round")
        void attachedCommitBindsTheTest(@TempDir Path base) {
            var submitted = audit(security(Finding.Security.AttackerPosition.REMOTE_UNAUTHENTICATED,
                    Finding.Security.PrivilegesRequired.NONE, Finding.Security.EvidenceLevel.TEST_REPRODUCED, null),
                    Severity.BLOCKER);
            var charge = LoopBackBudget.policyFix(new ReplanFixtures(base).status(),
                    "review-findings", 3, LoopBackBudget.FixAttempt.FIXED, List.of(submitted.findingId()),
                    Map.of(submitted.findingId(), FAILED_TEST));
            var charged = assertInstanceOf(LoopBackBudget.Charge.Granted.class, charge, "the fix charge is granted")
                    .status();
            var committed = LoopBackBudget.attachFixCommit(charged,
                    new RemediationRound(RemediationClass.REVIEW_FINDINGS, 1), FIX_COMMIT);

            var before = calibrateOver(submitted, charged);
            var after = calibrateOver(submitted, committed);

            assertAll("the in-branch round",
                    () -> assertEquals(Finding.Security.EvidenceLevel.REASONED, before.security().evidenceLevel(),
                            "a round without its commit binds nothing"),
                    () -> assertEquals(Finding.Security.EvidenceLevel.TEST_REPRODUCED,
                            after.security().evidenceLevel(), "the attached commit completes the binding"),
                    () -> assertEquals(Severity.BLOCKER, after.severity(), "the reproduced blocker is not capped"),
                    () -> assertEquals(before, calibrateOver(before, committed),
                            "the filed record names no test and stays as it is"));
        }

        private static Finding calibrateOver(Finding submitted, WorkflowStatus status) {
            return SecurityCalibration.calibrate(submitted, shippedCaps(), reproducingJob(),
                    status.policyCounters().get("review-findings").rounds());
        }

        @Test
        @DisplayName("a model-named test in the red job is not bound without a round record")
        void modelNamedTestUnboundWithoutRoundRecord() {
            var reproduced = audit(security(Finding.Security.AttackerPosition.REMOTE_UNAUTHENTICATED,
                    Finding.Security.PrivilegesRequired.NONE, Finding.Security.EvidenceLevel.TEST_REPRODUCED, null),
                    Severity.BLOCKER);
            var redJob = List.of(new PlanBuildJob(JOB_ID, List.of(FAILED_TEST)));

            var unbound = calibrate(reproduced, shippedCaps(), redJob, false);
            var bound = calibrate(reproduced, shippedCaps(), redJob, true);

            assertAll("the round-record binding",
                    () -> assertEquals(Finding.Security.EvidenceLevel.REASONED,
                            unbound.security().evidenceLevel(),
                            "a red job test without a round record stays reasoned"),
                    () -> assertEquals(Severity.MAJOR, unbound.severity(),
                            "the reasoned cap lowers the unbound blocker"),
                    () -> assertNull(unbound.security().reproducedTest(),
                            "the unbound finding loses its reproduced test"),
                    () -> assertEquals(Finding.Security.EvidenceLevel.TEST_REPRODUCED,
                            bound.security().evidenceLevel(),
                            "the round record binds the carried finding and test"),
                    () -> assertEquals(Severity.BLOCKER, bound.severity(),
                            "the bound blocker stays uncapped"));
        }
    }

    @Nested
    @DisplayName("The shipped cap table")
    class ShippedTable {

        @Test
        @DisplayName("the shipped declaration is the table of the specification")
        void shippedTableIsTheSpecificationTable() {
            var declaration = DeclarationBounds.schema(DeclarationBounds.FINALIZE_UNIT).orElseThrow();
            var shipped = declaration.stream()
                    .filter(candidate -> DeclarationBounds.SECURITY_SEVERITY_CAPS.equals(candidate.name()))
                    .findFirst().orElseThrow();

            assertAll(
                    () -> assertEquals(List.of(DeclarationBounds.SECURITY_SEVERITY_CAPS),
                            declaration.stream().map(DeclarationBounds.Declaration::name).toList(),
                            "the finalize unit declares only the cap table"),
                    () -> assertEquals("cap-table[<field>-<value>-<severity>]", shipped.bound().describe(),
                            "the cap table bound describes its closed shape"),
                    () -> assertEquals(List.of(
                                    "evidence_level-reasoned-major",
                                    "privileges_required-low-major",
                                    "privileges_required-high-minor",
                                    "attacker_position-adjacent-major",
                                    "attacker_position-local-major",
                                    "attacker_position-trusted_operator-minor"),
                            ((CallValue.EnumList) shipped.shipped()).values(),
                            "the shipped cap table holds the specification rows"));
        }

        @Test
        @DisplayName("each cap alone lowers a submission above it and names its rule")
        void eachCapAloneLowersASubmission() {
            var cases = List.of(
                    new CapCase("evidence_level: reasoned",
                            security(Finding.Security.AttackerPosition.REMOTE_UNAUTHENTICATED,
                                    Finding.Security.PrivilegesRequired.NONE, Finding.Security.EvidenceLevel.REASONED,
                                    null),
                            Severity.MAJOR),
                    new CapCase("privileges_required: low",
                            security(Finding.Security.AttackerPosition.REMOTE_UNAUTHENTICATED,
                                    Finding.Security.PrivilegesRequired.LOW,
                                    Finding.Security.EvidenceLevel.TEST_REPRODUCED, null),
                            Severity.MAJOR),
                    new CapCase("privileges_required: high",
                            security(Finding.Security.AttackerPosition.REMOTE_UNAUTHENTICATED,
                                    Finding.Security.PrivilegesRequired.HIGH,
                                    Finding.Security.EvidenceLevel.TEST_REPRODUCED, null),
                            Severity.MINOR),
                    new CapCase("attacker_position: adjacent",
                            security(Finding.Security.AttackerPosition.ADJACENT,
                                    Finding.Security.PrivilegesRequired.NONE,
                                    Finding.Security.EvidenceLevel.TEST_REPRODUCED, null),
                            Severity.MAJOR),
                    new CapCase("attacker_position: local",
                            security(Finding.Security.AttackerPosition.LOCAL,
                                    Finding.Security.PrivilegesRequired.NONE,
                                    Finding.Security.EvidenceLevel.TEST_REPRODUCED, null),
                            Severity.MAJOR),
                    new CapCase("attacker_position: trusted_operator",
                            security(Finding.Security.AttackerPosition.TRUSTED_OPERATOR,
                                    Finding.Security.PrivilegesRequired.NONE,
                                    Finding.Security.EvidenceLevel.TEST_REPRODUCED, null),
                            Severity.MINOR));

            assertAll(cases.stream().map(testCase -> () -> {
                var calibrated = calibrate(audit(testCase.security(), Severity.BLOCKER),
                        shippedCaps(), reproducingJob(), true);
                assertAll(testCase.rule(),
                        () -> assertEquals(testCase.expected(), calibrated.severity(),
                                "the cap lowers the submitted severity"),
                        () -> assertEquals(testCase.rule(), calibrated.security().capRule(),
                                "the cap rule names the cap that lowered it"),
                        () -> assertEquals(Severity.BLOCKER, calibrated.submittedSeverity(),
                                "the submitted value is kept"));
            }));
        }

        @Test
        @DisplayName("the lowest of several caps wins and its rule is written")
        void lowestOfSeveralCapsWins() {
            var facts = security(Finding.Security.AttackerPosition.TRUSTED_OPERATOR,
                    Finding.Security.PrivilegesRequired.HIGH, Finding.Security.EvidenceLevel.REASONED, null);
            var calibrated = calibrate(audit(facts, Severity.BLOCKER), shippedCaps(),
                    reproducingJob(), true);
            var reversed = new ArrayList<>(shippedCaps());
            Collections.reverse(reversed);
            var reversedCalibrated = calibrate(audit(facts, Severity.BLOCKER), reversed,
                    reproducingJob(), true);

            assertAll(
                    () -> assertEquals(Severity.MINOR, calibrated.severity(),
                            "the lowest of the applicable caps wins"),
                    () -> assertEquals("privileges_required: high", calibrated.security().capRule(),
                            "the rule of the lowest cap is written"),
                    () -> assertEquals(Severity.MINOR, reversedCalibrated.severity(),
                            "the table order does not decide the lowest cap"),
                    () -> assertEquals("attacker_position: trusted_operator",
                            reversedCalibrated.security().capRule(),
                            "the reversed table names its first lowest cap"));
        }

        @Test
        @DisplayName("a cap never raises a severity and no applied cap writes no rule")
        void capNeverRaisesSeverity() {
            var facts = security(Finding.Security.AttackerPosition.REMOTE_UNAUTHENTICATED,
                    Finding.Security.PrivilegesRequired.NONE, Finding.Security.EvidenceLevel.REASONED, null);
            var calibrated = calibrate(audit(facts, Severity.MINOR), shippedCaps(),
                    reproducingJob(), true);
            var equal = calibrate(audit(facts, Severity.MAJOR), shippedCaps(),
                    reproducingJob(), true);

            assertAll(
                    () -> assertEquals(Severity.MINOR, calibrated.severity(),
                            "a submission below the cap is not raised"),
                    () -> assertEquals(Severity.MINOR, calibrated.submittedSeverity(),
                            "the submitted value below the cap is kept"),
                    () -> assertNull(calibrated.security().capRule(),
                            "a cap that did not lower writes no rule"),
                    () -> assertEquals(Severity.MAJOR, equal.severity(),
                            "a submission equal to the cap stays unchanged"),
                    () -> assertNull(equal.security().capRule(),
                            "an equal cap lowered nothing and writes no rule"));
        }

        @Test
        @DisplayName("every submission crossed with every security combination yields the lowest")
        void everyCombinationYieldsTheLowest() {
            var caps = shippedCaps();

            for (var submitted : Severity.values()) {
                for (var position : Finding.Security.AttackerPosition.values()) {
                    for (var privileges : Finding.Security.PrivilegesRequired.values()) {
                        for (var level : Finding.Security.EvidenceLevel.values()) {
                            var facts = security(position, privileges, level, null);
                            var calibrated = calibrate(audit(facts, submitted), caps,
                                    reproducingJob(), true);
                            var expected = expectedFor(facts, submitted, caps);

                            assertAll("submitted=%s position=%s privileges=%s level=%s".formatted(submitted, position,
                                    privileges, level),
                                    () -> assertEquals(expected.severity(), calibrated.severity(),
                                            "severity is the lowest of submission and caps"),
                                    () -> assertEquals(submitted, calibrated.submittedSeverity(),
                                            "the submitted severity is kept unchanged"),
                                    () -> assertEquals(expected.capRule(), calibrated.security().capRule(),
                                            "cap rule names the lowest cap that lowered"));
                        }
                    }
                }
            }
        }

        private static Expected expectedFor(Finding.Security facts, Severity submitted, List<Cap> caps) {
            var severity = submitted;
            String rule = null;
            for (var cap : caps) {
                if (cap.holds(facts) && cap.severity().ordinal() > severity.ordinal()) {
                    severity = cap.severity();
                    rule = cap.rule();
                }
            }
            return new Expected(severity, rule);
        }
    }

    @Nested
    @DisplayName("Other findings")
    class OtherFindings {

        @Test
        @DisplayName("a tool finding keeps its mapped severity untouched")
        void toolFindingIsUntouched() {
            var tool = baseFinding().toBuilder()
                    .source(FindingSourceKind.ANALYSIS)
                    .provider("sonar")
                    .findingType(null)
                    .security(null)
                    .submittedSeverity(null)
                    .severity(Severity.CRITICAL)
                    .raisedAtHead(null)
                    .build();

            var calibrated = SecurityCalibration.calibrate(tool, shippedCaps(), reproducingJob(), List.of());

            assertAll(
                    () -> assertSame(tool, calibrated, "a tool finding is returned unchanged"),
                    () -> assertEquals(Severity.CRITICAL, calibrated.severity(),
                            "the mapped severity of a tool finding stays"),
                    () -> assertNull(calibrated.submittedSeverity(), "a tool finding carries no submitted value"));
        }
    }

    @Nested
    @DisplayName("The declaration value")
    class DeclarationValue {

        @Test
        @DisplayName("the declaration value parses into its caps and refuses another shape")
        void declarationValueShape() {
            var shipped = DeclarationBounds.schema(DeclarationBounds.FINALIZE_UNIT).orElseThrow().getFirst()
                    .shipped();
            var caps = SecurityCalibration.caps(shipped);

            assertAll(
                    () -> assertEquals(6, caps.size(), "the shipped value parses into six caps"),
                    () -> assertEquals("evidence_level: reasoned", caps.getFirst().rule(),
                            "the first cap rule names its condition"),
                    () -> assertEquals(shipped, new CallValue.EnumList(
                                    caps.stream().map(Cap::token).toList()),
                            "the cap tokens round trip through the declaration value"));
            var singleCap = new CallValue.EnumValue("major");
            var unknownCap = new CallValue.EnumList(List.of("no-such-cap"));
            assertThrows(IllegalArgumentException.class, () -> SecurityCalibration.caps(singleCap),
                    "a single value is no cap table");
            assertThrows(IllegalArgumentException.class, () -> SecurityCalibration.caps(unknownCap),
                    "an unknown cap token is refused");
        }

        @Test
        @DisplayName("a cap row admits only a field and value of the security object and a severity")
        void capShapeIsClosed() {
            var valid = new Cap("attacker_position", "trusted_operator", Severity.MINOR);

            assertAll(
                    () -> assertEquals("attacker_position-trusted_operator-minor", valid.token(),
                            "a cap token names field, value and severity"),
                    () -> assertEquals(Optional.of(valid), Cap.parse(valid.token()),
                            "a cap token parses back to its cap"),
                    () -> assertTrue(Cap.parse("evidence_level-reasoned-major").isPresent(),
                            "a valued field token parses"),
                    () -> assertTrue(Cap.parse("unknown-reasoned-major").isEmpty(),
                            "a token outside the fields is refused"),
                    () -> assertTrue(Cap.parse("evidence_level-remote-major").isEmpty(),
                            "a token with a foreign value is refused"),
                    () -> assertTrue(Cap.parse("evidence_level-reasoned-high").isEmpty(),
                            "a token with a foreign severity is refused"),
                    () -> assertTrue(Cap.parse("evidence_level-reasoned").isEmpty(),
                            "a malformed token is refused"),
                    () -> assertTrue(Cap.parse(null).isEmpty(), "a null token is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Cap("ingress", "file", Severity.MAJOR),
                            "a cap outside the security fields is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Cap("evidence_level", "probably", Severity.MAJOR),
                            "a cap outside the field values is refused"),
                    () -> assertThrows(NullPointerException.class,
                            () -> new Cap("evidence_level", "reasoned", null),
                            "a cap without a severity is refused"));
        }

        @Test
        @DisplayName("a cap table bound admits lowering, raising and removing caps within the shape")
        void capTableBoundAdmitsProjects() {
            var bound = new DeclarationBounds.CapTable();
            var lowered = new CallValue.EnumList(List.of("evidence_level-reasoned-minor"));
            var raised = new CallValue.EnumList(List.of("privileges_required-high-critical"));
            var removed = new CallValue.EnumList(List.of());

            assertAll(
                    () -> assertTrue(bound.admits(lowered), "a lowered cap is within the bound"),
                    () -> assertTrue(bound.admits(raised), "a raised cap is within the bound"),
                    () -> assertTrue(bound.admits(removed), "removing every cap is within the bound"),
                    () -> assertFalse(bound.admits(new CallValue.EnumList(
                                    List.of("evidence_level-reasoned-major", "evidence_level-reasoned-minor"))),
                            "a repeated condition is refused"),
                    () -> assertFalse(bound.admits(new CallValue.EnumValue("major")),
                            "a single severity is no cap table"));
        }
    }

    /**
     * One shipped cap with the security facts for which only that cap holds.
     *
     * @param rule     the expected cap rule
     * @param security the security facts
     * @param expected the expected capped severity
     */
    private record CapCase(String rule, Finding.Security security, Severity expected) {
    }

    /**
     * The expected severity and cap rule of one security combination and submitted severity.
     *
     * @param severity the expected severity
     * @param capRule  the expected cap rule, {@code null} when no cap lowered
     */
    private record Expected(Severity severity, String capRule) {
    }
}
