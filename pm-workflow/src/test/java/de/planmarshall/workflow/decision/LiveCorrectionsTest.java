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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.DecisionRecord.Cause;
import de.planmarshall.core.store.DecisionRecord.Decider;
import de.planmarshall.core.store.DecisionRecord.Evidence;
import de.planmarshall.core.store.DecisionRecord.Subject;
import de.planmarshall.core.store.DecisionRecord.SubjectKind;
import de.planmarshall.core.store.DecisionRecordCodec;
import de.planmarshall.workflow.decision.DecisionLogs.Log;

/**
 * The live corrections of a calibrated quorum declaration (Model Work § Live Corrections; ADR
 * {@code workflow-decision/010}): the window is the last 20 (compiled) {@code question.adjudicate} records of the
 * declaration's digest decided with the reason {@code agreement} after the record's {@code graded_at}, folded per
 * decision log, across the project's plan, epic and workspace logs, archived plans included. A record is corrected
 * when its folded corrections include {@code reverted} or {@code answered_differently}; {@code replanned} and
 * {@code overridden} do not count. More corrected records than the calibration level demote the declaration.
 */
@EnableGeneratorController
@DisplayName("Live corrections")
class LiveCorrectionsTest {

    private Instant gradedAt;

    private String digest;

    @TempDir
    Path base;

    @BeforeEach
    void reseedFixtures() {
        digest = "%064x".formatted(Generators.longs().next());
        gradedAt = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
    }

    @Test
    @DisplayName("one corrected record among the first nineteen decisions demotes at the shipped level")
    void oneCorrectionAmongFirst19Demotes() {
        var records = new ArrayList<DecisionRecord>();
        for (var index = 0; index < 19; index++) {
            var id = "D-%04d".formatted(index + 1);
            records.add(decided(id, digest, gradedAt.plusSeconds(index + 1L), "agreement", "adjudicate.decided"));
        }
        records.add(corrected("D-0001", Cause.ANSWERED_DIFFERENTLY, gradedAt.plusSeconds(100)));

        var result = LiveCorrections.check(logsOf(records), digest, gradedAt, 5);

        assertAll("One correction among nineteen decisions demotes",
                () -> assertEquals(19, result.windowSize(), "the window holds all nineteen decisions"),
                () -> assertEquals(1, result.corrected(), "one record is corrected"),
                () -> assertEquals(0, new BigDecimal("5.26").compareTo(result.correctedShare()),
                        "the corrected share is 5.26 percent"),
                () -> assertTrue(result.demoted(), "the declaration is demoted at five percent"));
    }

    @Test
    @DisplayName("two corrected records among the last twenty demote while one does not")
    void twoAmongLast20DemoteOneDoesNot() {
        var twoCorrected = new ArrayList<DecisionRecord>();
        for (var index = 0; index < 20; index++) {
            twoCorrected.add(decided("D-%04d".formatted(index + 1), digest,
                    gradedAt.plusSeconds(index + 1L), "agreement", "adjudicate.decided"));
        }
        twoCorrected.add(corrected("D-0001", Cause.REVERTED, gradedAt.plusSeconds(100)));
        twoCorrected.add(corrected("D-0020", Cause.ANSWERED_DIFFERENTLY, gradedAt.plusSeconds(101)));

        var oneCorrected = twoCorrected.stream()
                .filter(line -> !(line.event() == DecisionRecord.Event.CORRECTED
                        && line.cause() == Cause.ANSWERED_DIFFERENTLY))
                .toList();

        var two = LiveCorrections.check(logsOf(twoCorrected), digest, gradedAt, 5);
        var one = LiveCorrections.check(logsOf(oneCorrected), digest, gradedAt, 5);

        assertAll("The last twenty decisions have their share",
                () -> assertEquals(20, two.windowSize(), "the window holds twenty decisions"),
                () -> assertEquals(2, two.corrected(), "two records are corrected"),
                () -> assertEquals(0, new BigDecimal("10").compareTo(two.correctedShare()),
                        "the corrected share is ten percent"),
                () -> assertTrue(two.demoted(), "two among twenty demote"),
                () -> assertEquals(1, one.corrected(), "one record is corrected"),
                () -> assertEquals(0, new BigDecimal("5").compareTo(one.correctedShare()),
                        "the corrected share is five percent"),
                () -> assertFalse(one.demoted(), "one among twenty does not demote"));
    }

    @Test
    @DisplayName("replanned and overridden corrections do not count")
    void replannedAndOverriddenDoNotCount() {
        var records = new ArrayList<DecisionRecord>();
        for (var index = 0; index < 20; index++) {
            records.add(decided("D-%04d".formatted(index + 1), digest, gradedAt.plusSeconds(index + 1L), "agreement",
                    "adjudicate.decided"));
        }
        records.add(corrected("D-0001", Cause.REPLANNED, gradedAt.plusSeconds(100)));
        records.add(corrected("D-0002", Cause.OVERRIDDEN, gradedAt.plusSeconds(101)));

        var result = LiveCorrections.check(logsOf(records), digest, gradedAt, 5);

        assertAll("Only reverted and answered_differently count",
                () -> assertEquals(0, result.corrected(), "no correction is counted"),
                () -> assertFalse(result.demoted(), "the declaration is not demoted"));
    }

    @Test
    @DisplayName("decisions before graded_at, of another digest or escalated are outside the window")
    void decisionsOutsideWindowDoNotCount() {
        var otherDigest = otherDigest(digest);
        var records = List.of(
                decided("D-0001", digest, gradedAt.minusSeconds(1), "agreement", "adjudicate.decided"),
                decided("D-0002", digest, gradedAt, "agreement", "adjudicate.decided"),
                decided("D-0003", otherDigest, gradedAt.plusSeconds(1), "agreement", "adjudicate.decided"),
                decided("D-0004", digest, gradedAt.plusSeconds(2), "disagreement", "adjudicate.escalated"),
                decided("D-0005", digest, gradedAt.plusSeconds(3), "agreement", "adjudicate.decided"),
                corrected("D-0001", Cause.ANSWERED_DIFFERENTLY, gradedAt.plusSeconds(10)),
                corrected("D-0003", Cause.ANSWERED_DIFFERENTLY, gradedAt.plusSeconds(11)));

        var result = LiveCorrections.check(logsOf(records), digest, gradedAt, 5);

        assertAll("Decisions outside the window do not count",
                () -> assertEquals(1, result.windowSize(), "only the qualifying decision is in the window"),
                () -> assertEquals(0, result.corrected(), "its correction is before no decision"),
                () -> assertFalse(result.demoted(), "the declaration is not demoted"));
    }

    @Test
    @DisplayName("an escalated advisory record is outside the window")
    void advisoryEscalatedRecordOutsideWindow() {
        var advisory = DecisionRecord.builder().event(DecisionRecord.Event.DECIDED).decisionId("D-0001")
                .declarationDigest(digest).decisionPoint("question.adjudicate")
                .stateId(AdjudicationUnit.ESCALATED_STATE)
                .subject(new Subject(SubjectKind.QUESTION, "Q-001"))
                .decisionKind(DecisionRecord.DecisionKind.APPROACH)
                .decider(Decider.builder().kind(DeciderKind.QUORUM).build())
                .evidence(new Evidence(null, List.of())).measurements(List.of())
                .choice(null).reason("agreement").at(gradedAt.plusSeconds(2)).build();
        var records = List.of(
                decided("D-0002", digest, gradedAt.plusSeconds(1), "agreement", "adjudicate.decided"),
                advisory);

        var result = LiveCorrections.check(logsOf(records), digest, gradedAt, 5);

        assertAll("An escalated advisory record counts nothing",
                () -> assertEquals(1, result.windowSize(), "only the deciding record is in the window"),
                () -> assertEquals(0, result.corrected(), "the advisory record is not corrected"),
                () -> assertFalse(result.demoted(), "the declaration is not demoted"));
    }

    @Test
    @DisplayName("only the last twenty decisions are the window")
    void lastTwentyDecisionsOnly() {
        var records = new ArrayList<DecisionRecord>();
        for (var index = 0; index < 21; index++) {
            records.add(decided("D-%04d".formatted(index + 1), digest, gradedAt.plusSeconds(index + 1L), "agreement",
                    "adjudicate.decided"));
        }
        records.add(corrected("D-0001", Cause.ANSWERED_DIFFERENTLY, gradedAt.plusSeconds(100)));
        var oldestCorrected = LiveCorrections.check(logsOf(records), digest, gradedAt, 5);

        records.add(corrected("D-0021", Cause.ANSWERED_DIFFERENTLY, gradedAt.plusSeconds(101)));
        var lastCorrected = LiveCorrections.check(logsOf(records), digest, gradedAt, 5);

        assertAll("The window is the last twenty decisions",
                () -> assertEquals(20, oldestCorrected.windowSize(), "the window holds twenty decisions"),
                () -> assertEquals(0, oldestCorrected.corrected(), "the oldest decision is outside the window"),
                () -> assertFalse(oldestCorrected.demoted(), "a correction outside the window does not demote"),
                () -> assertEquals(1, lastCorrected.corrected(), "the correction in the window counts"),
                () -> assertFalse(lastCorrected.demoted(), "one in twenty does not demote"));
    }

    @Test
    @DisplayName("a correction in one log does not conflate a decision of the same id in another log")
    void foldingStaysWithinEachLog() {
        var live = List.of(decided("D-0001", digest, gradedAt.plusSeconds(1), "agreement", "adjudicate.decided"));
        var other = List.of(decided("D-0001", digest, gradedAt.plusSeconds(2), "agreement", "adjudicate.decided"),
                corrected("D-0001", Cause.ANSWERED_DIFFERENTLY, gradedAt.plusSeconds(3)));

        var result = LiveCorrections.check(DecisionLogs.of(new Log("plan:a", live), new Log("plan:b", other)),
                digest, gradedAt, 5);

        assertAll("Corrections fold in their own log",
                () -> assertEquals(2, result.windowSize(), "both decisions are in the window"),
                () -> assertEquals(1, result.corrected(), "only the corrected decision counts"));
    }

    @Test
    @DisplayName("a new calibration record lifts the demotion")
    void newCalibrationLiftsDemotion() {
        var records = List.of(
                decided("D-0001", digest, gradedAt.plusSeconds(1), "agreement", "adjudicate.decided"),
                decided("D-0002", digest, gradedAt.plusSeconds(2), "agreement", "adjudicate.decided"),
                decided("D-0003", digest, gradedAt.plusSeconds(3), "agreement", "adjudicate.decided"),
                corrected("D-0001", Cause.ANSWERED_DIFFERENTLY, gradedAt.plusSeconds(4)));
        var logs = logsOf(records);

        var before = LiveCorrections.check(logs, digest, gradedAt, 5);
        var after = LiveCorrections.check(logs, digest, gradedAt.plusSeconds(10), 5);

        assertAll("A new calibration lifts the demotion",
                () -> assertTrue(before.demoted(), "the old record is demoted"),
                () -> assertEquals(0, after.windowSize(), "the new record's window is empty"),
                () -> assertFalse(after.demoted(), "the new record does not count the earlier decisions"));
    }

    @Test
    @DisplayName("an archived plan's decision log counts")
    void archivedPlanLogCounts() throws Exception {
        var project = base.resolve("projects/project-a");
        var liveDecisions = new ArrayList<DecisionRecord>();
        for (var index = 0; index < 4; index++) {
            liveDecisions.add(decided("D-%04d".formatted(index + 1), digest, gradedAt.plusSeconds(index + 1L),
                    "agreement", "adjudicate.decided"));
        }
        writeLog(project.resolve("plans/plan-live/decision-log.jsonl"), liveDecisions);
        writeLog(project.resolve("workspace/decision-log.jsonl"), List.of(
                decided("D-0001", digest, gradedAt.plusSeconds(10), "agreement", "adjudicate.decided"),
                decided("D-0002", digest, gradedAt.plusSeconds(11), "agreement", "adjudicate.decided")));
        writeLog(project.resolve("epics/epic-one/decision-log.jsonl"), List.of(
                decided("D-0001", digest, gradedAt.plusSeconds(20), "agreement", "adjudicate.decided"),
                decided("D-0002", digest, gradedAt.plusSeconds(21), "agreement", "adjudicate.decided"),
                decided("D-0003", digest, gradedAt.plusSeconds(22), "agreement", "adjudicate.decided")));
        // The archived plan repeats D-0001, as every scope log numbers from D-0001; its own correction folds there.
        writeLog(project.resolve("archive/plan-archived/decision-log.jsonl"), List.of(
                decided("D-0001", digest, gradedAt.plusSeconds(30), "agreement", "adjudicate.decided"),
                corrected("D-0001", Cause.ANSWERED_DIFFERENTLY, gradedAt.plusSeconds(31))));

        var logs = DecisionLogs.project(base, "project-a");
        var result = LiveCorrections.check(logs, digest, gradedAt, 5);

        assertAll("An archived plan's log counts",
                () -> assertTrue(logs.logs().stream().anyMatch(log -> "archive:plan-archived".equals(log.scope())),
                        "the archived plan log is read"),
                () -> assertEquals(10, result.windowSize(), "all ten decisions are in the window"),
                () -> assertEquals(1, result.corrected(), "the archived plan's correction counts"),
                () -> assertEquals(0, new BigDecimal("10").compareTo(result.correctedShare()),
                        "the corrected share is ten percent"),
                () -> assertTrue(result.demoted(), "the archived plan's correction demotes"));
    }

    @Test
    @DisplayName("a plan counted in both plans and archive counts once")
    void duplicatePlanAcrossLocationsCountsOnce() throws Exception {
        var project = base.resolve("projects/project-a");
        writeLog(project.resolve("plans/plan-shared/decision-log.jsonl"),
                List.of(decided("D-0001", digest, gradedAt.plusSeconds(1), "agreement", "adjudicate.decided")));
        writeLog(project.resolve("archive/plan-shared/decision-log.jsonl"),
                List.of(decided("D-0001", digest, gradedAt.plusSeconds(1), "agreement", "adjudicate.decided")));

        var logs = DecisionLogs.project(base, "project-a");
        var result = LiveCorrections.check(logs, digest, gradedAt, 5);

        assertAll("One logical plan contributes one log",
                () -> assertTrue(logs.logs().stream().noneMatch(log -> log.scope().startsWith("archive:")),
                        "the duplicate archive copy is not read"),
                () -> assertEquals(1, result.windowSize(), "the decision counts once"));
    }

    @Test
    @DisplayName("a refused line or an unreadable log marks the project log incomplete")
    void incompleteProjectLogMarked() throws Exception {
        var project = base.resolve("projects/project-a");
        var refusedFile = project.resolve("plans/plan-refused/decision-log.jsonl");
        Files.createDirectories(refusedFile.getParent());
        Files.writeString(refusedFile, "not-json\n{\"partial\":", UTF_8);
        var unreadable = project.resolve("plans/plan-unreadable/decision-log.jsonl");
        Files.createDirectories(unreadable);

        var logs = DecisionLogs.project(base, "project-a");

        assertAll("Incomplete project logs are marked",
                () -> assertTrue(logs.logs().stream()
                                .anyMatch(log -> "plan:plan-refused".equals(log.scope()) && log.incomplete()),
                        "a refused line marks its log incomplete"),
                () -> assertTrue(logs.logs().stream()
                                .anyMatch(log -> "plan:plan-unreadable".equals(log.scope()) && log.incomplete()),
                        "an unreadable log is marked incomplete"));
    }

    @Test
    @DisplayName("an incomplete log is reported on the result")
    void incompleteLogReported() {
        var records = List.of(decided("D-0001", digest, gradedAt.plusSeconds(1), "agreement", "adjudicate.decided"));
        var complete = LiveCorrections.check(DecisionLogs.of(new Log("plan:a", records)), digest, gradedAt, 5);
        var incomplete = LiveCorrections.check(DecisionLogs.of(new Log("plan:a", DecisionLogs.Completeness.PARTIAL, records)), digest, gradedAt, 5);

        assertAll("Incompleteness travels with the result",
                () -> assertFalse(complete.incomplete(), "a complete log is not marked incomplete"),
                () -> assertTrue(incomplete.incomplete(), "an incomplete log is marked incomplete"));
    }

    @Test
    @DisplayName("the result reports the window size and the corrected share even when not demoted")
    void figureReportsWindowAndShare() {
        var records = new ArrayList<DecisionRecord>();
        for (var index = 0; index < 4; index++) {
            records.add(decided("D-%04d".formatted(index + 1), digest, gradedAt.plusSeconds(index + 1L), "agreement",
                    "adjudicate.decided"));
        }
        records.add(corrected("D-0001", Cause.REVERTED, gradedAt.plusSeconds(10)));

        var result = LiveCorrections.check(logsOf(records), digest, gradedAt, 5);

        assertAll("The figure is the corrected share with its window",
                () -> assertEquals(4, result.windowSize(), "the window size is four"),
                () -> assertEquals(1, result.corrected(), "the corrected count is one"),
                () -> assertEquals(0, new BigDecimal("25").compareTo(result.correctedShare()),
                        "the corrected share is twenty-five percent"),
                () -> assertTrue(result.demoted(), "twenty-five percent exceeds five percent"),
                () -> assertTrue(result.reason().contains("25"), "the reason states the corrected share"));
    }

    private static DecisionLogs logsOf(List<DecisionRecord> records) {
        return DecisionLogs.of(new Log("plan:plan-a", records));
    }

    private static DecisionRecord decided(String decisionId, String declarationDigest, Instant at, String reason,
            String stateId) {
        return DecisionRecord.builder().event(DecisionRecord.Event.DECIDED).decisionId(decisionId)
                .declarationDigest(declarationDigest).decisionPoint("question.adjudicate").stateId(stateId)
                .subject(new Subject(SubjectKind.QUESTION, "Q-001")).decisionKind(DecisionRecord.DecisionKind.APPROACH)
                .decider(Decider.builder().kind(DeciderKind.QUORUM).build())
                .evidence(new Evidence(null, List.of())).measurements(List.of())
                .choice("agreement".equals(reason) ? "alpha" : null).reason(reason).at(at).build();
    }

    private static DecisionRecord corrected(String decisionId, Cause cause, Instant at) {
        return DecisionRecord.builder().event(DecisionRecord.Event.CORRECTED).decisionId(decisionId)
                .decider(Decider.builder().kind(DeciderKind.OPERATOR).build()).cause(cause).ref("causing-ref")
                .at(at).build();
    }

    private static void writeLog(Path file, List<DecisionRecord> records) throws IOException {
        Files.createDirectories(file.getParent());
        var lines = new StringBuilder();
        for (var line : records) {
            lines.append(new String(DecisionRecordCodec.write(line), UTF_8)).append('\n');
        }
        Files.writeString(file, lines.toString(), UTF_8);
    }

    private static String otherDigest(String digest) {
        return (digest.charAt(0) == 'a' ? "b" : "a") + digest.substring(1);
    }
}
