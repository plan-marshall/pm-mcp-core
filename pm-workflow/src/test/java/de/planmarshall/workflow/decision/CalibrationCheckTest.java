/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.decision;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.RoleResolver;
import de.planmarshall.core.role.qualification.DecisionCalibrationReader;
import de.planmarshall.core.role.qualification.DecisionCalibrationRecord;
import de.planmarshall.core.role.qualification.DecisionCalibrationRecord.Declaration;
import de.planmarshall.core.role.qualification.DecisionCalibrationRecord.RoleConfig;
import de.planmarshall.core.role.qualification.DeclarationDigest;
import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.DecisionPart.DecisionKind;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.DecisionRecord.Cause;
import de.planmarshall.core.store.DecisionRecord.Decider;
import de.planmarshall.core.store.DecisionRecord.Evidence;
import de.planmarshall.core.store.DecisionRecord.Subject;
import de.planmarshall.core.store.DecisionRecord.SubjectKind;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.ast.DecisionDeclaration;
import de.planmarshall.workflow.decision.AdjudicationUnit.Calibration;
import de.planmarshall.workflow.decision.AdjudicationUnit.Ineligible;
import de.planmarshall.workflow.decision.DecisionLogs.Log;
import de.planmarshall.workflow.decision.QuorumAvailability.ListedRole;

/**
 * The calibration gate of the adjudication check (Model Work § The Adjudication, <em>Check</em>; § Quorum Calibration;
 * § Live Corrections; ADR {@code workflow-decision/009}, {@code workflow-decision/010}): the gate reads the
 * declaration's record from the project set else the shipped set, checks its validity at the current calibration level
 * and checks the live corrections since the record's {@code graded_at}, and answers the calibration state the check
 * applies before availability.
 */
@EnableGeneratorController
@DisplayName("Calibration check")
class CalibrationCheckTest {

    private String roleAName;
    private String roleBName;
    private String corpus;
    private Instant at;
    private String digest;
    private EffectiveRole roleA;
    private EffectiveRole roleB;
    private DecisionDeclaration.Quorum quorum;
    private List<RoleConfig> roles;
    private List<ListedRole> listed;
    private int level;

    @BeforeEach
    void reseedFixtures() {
        roleAName = "role-a-" + CoreGenerators.lowerCaseWords(2, 8).next();
        roleBName = "role-b-" + CoreGenerators.lowerCaseWords(2, 8).next();
        corpus = "corpus-" + Generators.integers(1, 99).next();
        at = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        roleA = QuorumFixtures.role(roleAName, RoleClass.READ_ONLY, RoleForm.FRESH,
                "harness-" + CoreGenerators.lowerCaseWords(2, 8).next(),
                "model-" + CoreGenerators.lowerCaseWords(2, 8).next(), null);
        roleB = QuorumFixtures.role(roleBName, RoleClass.READ_ONLY, RoleForm.FRESH,
                "harness-" + CoreGenerators.lowerCaseWords(2, 8).next(),
                "model-" + CoreGenerators.lowerCaseWords(2, 8).next(), null);
        quorum = QuorumFixtures.quorum(List.of(roleAName, roleBName), 90);
        listed = List.of(new ListedRole(roleAName, roleA), new ListedRole(roleBName, roleB));
        var declaration = QuorumCalibrationRun.declaration("approach", quorum, listed).orElseThrow();
        roles = declaration.roles();
        digest = DeclarationDigest.of(DecisionKind.APPROACH, roles, 90);
        level = 5;
    }

    @Test
    @DisplayName("a valid record without corrections answers calibrated")
    void validRecordCalibrated() {
        var reader = readerOf(Optional.of(calibration(at, "0", "70")));

        var state = check(reader, DecisionLogs.of()).calibration("approach", quorum);

        assertAll("A valid record is calibrated",
                () -> assertEquals(Calibration.CALIBRATED, state, "the declaration is calibrated"));
        verify(reader);
    }

    @Test
    @DisplayName("the gate uses the listed roles the unit resolved without resolving again")
    void usesListedRolesWithoutResolvingAgain() {
        var reader = readerOf(Optional.of(calibration(at, "0", "70")));
        RoleResolver resolver = createMock(RoleResolver.class);
        replay(resolver);
        var gate = new CalibrationCheck(resolver, reader, corpus, DecisionLogs.of(), () -> level);

        var state = gate.calibration("approach", quorum, listed);

        assertEquals(Calibration.CALIBRATED, state, "the listed roles build the digest");
        verify(reader);
        verify(resolver);
    }

    @Test
    @DisplayName("an incomplete decision log answers calibration_failed")
    void incompleteLogCalibrationFailed() {
        var reader = readerOf(Optional.of(calibration(at, "0", "70")));
        var logs = DecisionLogs.of(new Log("plan:plan-a", DecisionLogs.Completeness.PARTIAL, List.of()));

        var state = check(reader, logs).calibration("approach", quorum);

        assertEquals(Calibration.CALIBRATION_FAILED, state, "an incomplete log fails closed");
        verify(reader);
    }

    @Test
    @DisplayName("an unreadable decision log answers calibration_failed")
    void unreadableLogCalibrationFailed() {
        var reader = readerOf(Optional.of(calibration(at, "0", "70")));
        DecisionLogs logs = createMock(DecisionLogs.class);
        expect(logs.logs()).andThrow(new UncheckedIOException(new IOException("unreadable")));
        replay(logs);

        var state = check(reader, logs).calibration("approach", quorum);

        assertEquals(Calibration.CALIBRATION_FAILED, state, "an unreadable log fails closed");
        verify(reader);
        verify(logs);
    }

    @Test
    @DisplayName("a refused or unreadable record answers calibration_failed")
    void refusedRecordCalibrationFailed() {
        DecisionCalibrationReader reader = createMock(DecisionCalibrationReader.class);
        expect(reader.lookup(digest)).andThrow(new UncheckedIOException(new IOException("unreadable")));
        replay(reader);
        var state = check(reader, DecisionLogs.of()).calibration("approach", quorum);

        assertEquals(Calibration.CALIBRATION_FAILED, state, "an unreadable record fails closed");
        verify(reader);
    }

    @Test
    @DisplayName("a declaration without a record answers calibration_failed")
    void missingRecordCalibrationFailed() {
        var reader = readerOf(Optional.empty());

        var state = check(reader, DecisionLogs.of()).calibration("approach", quorum);

        assertEquals(Calibration.CALIBRATION_FAILED, state, "a missing record is calibration_failed");
        verify(reader);
    }

    @Test
    @DisplayName("a record above the calibration level answers calibration_failed")
    void invalidRecordCalibrationFailed() {
        var reader = readerOf(Optional.of(calibration(at, "6", "70")));

        var state = check(reader, DecisionLogs.of()).calibration("approach", quorum);

        assertEquals(Calibration.CALIBRATION_FAILED, state, "an invalid record is calibration_failed");
        verify(reader);
    }

    @Test
    @DisplayName("live corrections above the level demote the declaration to live_corrections")
    void liveCorrectionsDemote() {
        var reader = readerOf(Optional.of(calibration(at, "0", "70")));
        var logs = logsWithDecisions(3, 1);

        var state = check(reader, logs).calibration("approach", quorum);

        assertEquals(Calibration.LIVE_CORRECTIONS, state, "the corrections demote the declaration");
        verify(reader);
    }

    @Test
    @DisplayName("a new calibration record lifts the demotion")
    void newRecordLiftsDemotion() {
        var reader = readerOf(Optional.of(calibration(at.plusSeconds(10), "0", "70")));
        var logs = logsWithDecisions(3, 1);

        var state = check(reader, logs).calibration("approach", quorum);

        assertEquals(Calibration.CALIBRATED, state, "the later record lifts the demotion");
        verify(reader);
    }

    @Test
    @DisplayName("the calibration level is read from the unit at every check")
    void levelReadAtEveryCheck() {
        var calibration = calibration(at, "5", "70");
        DecisionCalibrationReader reader = createMock(DecisionCalibrationReader.class);
        expect(reader.lookup(digest)).andReturn(Optional.of(calibration)).anyTimes();
        replay(reader);
        var check = check(reader, DecisionLogs.of());

        level = 5;
        var atFive = check.calibration("approach", quorum);
        level = 4;
        var atFour = check.calibration("approach", quorum);

        assertAll("A changed level applies at every check",
                () -> assertEquals(Calibration.CALIBRATED, atFive, "five percent is calibrated at level five"),
                () -> assertEquals(Calibration.CALIBRATION_FAILED, atFour,
                        "five percent is calibration_failed at level four"));
    }

    @Test
    @DisplayName("the level of the live corrections is read at every check")
    void liveCorrectionLevelReadAtEveryCheck() {
        DecisionCalibrationReader reader = createMock(DecisionCalibrationReader.class);
        expect(reader.lookup(digest)).andReturn(Optional.of(calibration(at, "0", "70"))).anyTimes();
        replay(reader);
        var logs = logsWithDecisions(19, 1);
        var check = check(reader, logs);

        level = 5;
        var atFive = check.calibration("approach", quorum);
        level = 6;
        var atSix = check.calibration("approach", quorum);

        assertAll("The live correction level is read at every check",
                () -> assertEquals(Calibration.LIVE_CORRECTIONS, atFive,
                        "5.26 percent demotes at level five"),
                () -> assertEquals(Calibration.CALIBRATED, atSix, "5.26 percent is within level six"));
    }

    @Test
    @DisplayName("a listed role that cannot be resolved answers calibration_failed")
    void unresolvedRoleCalibrationFailed() {
        DecisionCalibrationReader reader = createNiceMock(DecisionCalibrationReader.class);
        var withoutB = new CalibrationCheck(QuorumFixtures.resolverOf(roleA), reader, corpus, DecisionLogs.of(),
                () -> level);

        var state = withoutB.calibration("approach", quorum);

        assertEquals(Calibration.CALIBRATION_FAILED, state, "an unresolved role has no record");
    }

    @Test
    @DisplayName("the adjudication check escalates an uncalibrated declaration with calibration_failed")
    void adjudicationEscalatesCalibrationFailed() {
        var reader = readerOf(Optional.empty());
        var check = check(reader, DecisionLogs.of());

        var result = AdjudicationUnit.check(input(check));

        var ineligible = assertInstanceOf(Ineligible.class, result, "the adjudication is ineligible");
        assertAll("The adjudication escalates calibration_failed",
                () -> assertEquals(AdjudicationUnit.CALIBRATION_FAILED, ineligible.reason(),
                        "the reason is calibration_failed"),
                () -> assertEquals("Q-001", ineligible.questionId(), "the first question is named"));
        verify(reader);
    }

    @Test
    @DisplayName("the adjudication check escalates a demoted declaration with live_corrections")
    void adjudicationEscalatesLiveCorrections() {
        var reader = readerOf(Optional.of(calibration(at, "0", "70")));
        var check = check(reader, logsWithDecisions(3, 1));

        var result = AdjudicationUnit.check(input(check));

        var ineligible = assertInstanceOf(Ineligible.class, result, "the adjudication is ineligible");
        assertEquals(AdjudicationUnit.LIVE_CORRECTIONS, ineligible.reason(), "the reason is live_corrections");
        verify(reader);
    }

    private CalibrationCheck check(DecisionCalibrationReader reader, DecisionLogs logs) {
        return new CalibrationCheck(QuorumFixtures.resolverOf(roleA, roleB), reader, corpus, logs, () -> level);
    }

    private AdjudicationUnit.CheckInput input(CalibrationCheck calibration) {
        return AdjudicationUnit.CheckInput.builder().questionSet("Q-001").revision(1)
                .parts(List.of(QuorumFixtures.onePart("Q-001", "alpha")))
                .declarations(Map.of("approach", quorum))
                .source(AdjudicationUnit.DeclarationSource.compiled("adjudicate.decisions"))
                .roles(QuorumFixtures.resolverOf(roleA, roleB)).qualifications(QuorumFixtures.qualified())
                .guard(QuorumFixtures.noGuard()).calibration(calibration).site("adjudicate.decisions").build();
    }

    private DecisionCalibrationReader readerOf(Optional<DecisionCalibrationRecord> expected) {
        DecisionCalibrationReader reader = createMock(DecisionCalibrationReader.class);
        expect(reader.lookup(digest)).andReturn(expected).once();
        replay(reader);
        return reader;
    }

    private DecisionCalibrationRecord calibration(Instant gradedAt, String falseShare, String baseline) {
        return new DecisionCalibrationRecord(DecisionKind.APPROACH, digest,
                new Declaration(List.of(roleAName, roleBName), 90), roles, corpus, 1, BigDecimal.valueOf(50),
                new BigDecimal(falseShare), new BigDecimal(baseline), gradedAt, List.of());
    }

    private DecisionLogs logsWithDecisions(int decisions, int corrected) {
        var records = new ArrayList<DecisionRecord>();
        for (var index = 0; index < decisions; index++) {
            records.add(decided("D-%04d".formatted(index + 1), at.plusSeconds(index + 1L)));
        }
        for (var index = 0; index < corrected; index++) {
            records.add(DecisionRecord.builder().event(DecisionRecord.Event.CORRECTED)
                    .decisionId("D-%04d".formatted(index + 1))
                    .decider(Decider.builder().kind(DeciderKind.OPERATOR).build())
                    .cause(Cause.ANSWERED_DIFFERENTLY).ref("causing-ref").at(at.plusSeconds(100 + index)).build());
        }
        return DecisionLogs.of(new Log("plan:plan-a", records));
    }

    private DecisionRecord decided(String decisionId, Instant at) {
        return DecisionRecord.builder().event(DecisionRecord.Event.DECIDED).decisionId(decisionId)
                .declarationDigest(digest).decisionPoint("question.adjudicate").stateId("adjudicate.decided")
                .subject(new Subject(SubjectKind.QUESTION, "Q-001")).decisionKind(DecisionRecord.DecisionKind.APPROACH)
                .decider(Decider.builder().kind(DeciderKind.QUORUM).build())
                .evidence(new Evidence(null, List.of())).measurements(List.of()).choice("alpha")
                .reason("agreement").at(at).build();
    }
}
