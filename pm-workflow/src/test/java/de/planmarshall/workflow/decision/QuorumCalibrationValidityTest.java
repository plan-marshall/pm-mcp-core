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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.qualification.DecisionCalibrationReader;
import de.planmarshall.core.role.qualification.DecisionCalibrationRecord;
import de.planmarshall.core.role.qualification.DecisionCalibrationRecord.Declaration;
import de.planmarshall.core.role.qualification.DecisionCalibrationRecord.RoleConfig;
import de.planmarshall.core.role.qualification.DecisionCalibrationStore;
import de.planmarshall.core.role.qualification.DeclarationDigest;
import de.planmarshall.core.role.qualification.TokenTotal;
import de.planmarshall.core.store.DecisionPart.DecisionKind;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.decision.QuorumCalibrationValidity.Reason;
import de.planmarshall.workflow.dsl.ParseResult;
import de.planmarshall.workflow.dsl.WorkflowParser;
import de.planmarshall.workflow.testing.LockDoubles;

/**
 * The validity of a decision calibration read at every check (Model Work § Quorum Calibration): a record for the
 * declaration's digest, its corpus revision equal to the current one, at least one graded item, at least one
 * automatically decided item, a false automatic share at most the calibration level read from the unit at every check,
 * and an agreement on the automatically decided items that reaches the record's constant baseline by the qualification
 * margin.
 */
@EnableGeneratorController
@DisplayName("Quorum calibration validity")
class QuorumCalibrationValidityTest {

    private static final String CORPUS = "corpus-r1";

    private String digest;

    @TempDir
    Path base;

    @BeforeEach
    void reseedFixtures() {
        digest = "%064x".formatted(Generators.longs().next());
    }

    @Test
    @DisplayName("a valid record at the edges of every condition is calibrated")
    void validRecordCalibrated() {
        var entry = calibration(digest, CORPUS, 1, "5", "70");

        var verdict = QuorumCalibrationValidity.check(entry, digest, CORPUS, 5);

        assertAll("A valid record is calibrated",
                () -> assertTrue(verdict.valid(), "the calibration record is valid"),
                () -> assertNull(verdict.reason(), "a valid record names no reason"));
    }

    @Test
    @DisplayName("a missing record for the declaration digest reports uncalibrated")
    void missingRecordUncalibrated() {
        var verdict = QuorumCalibrationValidity.check(null, digest, CORPUS, 5);

        assertAll("A missing record is uncalibrated",
                () -> assertFalse(verdict.valid(), "the missing record is not valid"),
                () -> assertEquals(Reason.UNCALIBRATED, verdict.reason(), "the reason is uncalibrated"));
    }

    @Test
    @DisplayName("a record whose own digest names another declaration reports uncalibrated")
    void otherDigestUncalibrated() {
        var entry = calibration(digest, CORPUS, 1, "0", "70");
        var other = otherDigest(digest);

        var verdict = QuorumCalibrationValidity.check(entry, other, CORPUS, 5);

        assertAll("A record of another digest is uncalibrated",
                () -> assertFalse(verdict.valid(), "the mismatched record is not valid"),
                () -> assertEquals(Reason.UNCALIBRATED, verdict.reason(), "the reason is uncalibrated"));
    }

    @Test
    @DisplayName("a changed qualification digest is another declaration with no record")
    void changedQualificationDigestHasNoRecord() {
        var roleB = role("quorum-b", "two");
        var roleA = role("quorum-a", "one");
        var changedRoleA = new RoleConfig("quorum-a", roleA.form(),
                otherDigest(roleA.qualificationDigest()), roleA.harness(), roleA.model());
        var oldDigest = DeclarationDigest.of(DecisionKind.APPROACH, List.of(roleA, roleB), 90);
        var changedDigest = DeclarationDigest.of(DecisionKind.APPROACH, List.of(changedRoleA, roleB), 90);
        var store = new DecisionCalibrationStore(base.resolve("projects/project-a/roles/qualification"),
                LockKey.workspace(base, "project-a"), LockDoubles::holdingEverything);
        store.write(new DecisionCalibrationRecord(DecisionKind.APPROACH, oldDigest,
                new Declaration(List.of("quorum-a", "quorum-b"), 90), List.of(roleA, roleB), CORPUS, 1,
                BigDecimal.valueOf(50), BigDecimal.ZERO, new BigDecimal("70"),
                Instant.parse("2026-12-21T09:00:00Z"), List.of()));
        var reader = DecisionCalibrationReader.project(store);

        var oldFound = reader.lookup(oldDigest);
        var changedFound = reader.lookup(changedDigest);
        var verdict = QuorumCalibrationValidity.check(changedFound.orElse(null), changedDigest, CORPUS, 5);

        assertAll("A changed qualification digest has no record",
                () -> assertNotEquals(oldDigest, changedDigest, "the changed digest names another declaration"),
                () -> assertTrue(oldFound.isPresent(), "the old digest still has its record"),
                () -> assertTrue(changedFound.isEmpty(), "the changed digest finds no record"),
                () -> assertEquals(Reason.UNCALIBRATED, verdict.reason(), "the changed declaration is uncalibrated"));
    }

    @Test
    @DisplayName("a changed corpus revision invalidates the record")
    void staleCorpusInvalid() {
        var entry = calibration(digest, "corpus-r0", 1, "0", "70");

        var verdict = QuorumCalibrationValidity.check(entry, digest, CORPUS, 5);

        assertAll("A changed corpus revision invalidates the record",
                () -> assertFalse(verdict.valid(), "the stale record is not valid"),
                () -> assertEquals(Reason.STALE_CORPUS, verdict.reason(), "the reason is stale_corpus"));
    }

    @Test
    @DisplayName("no graded item invalidates the record while one graded item passes")
    void itemsGradedEdge() {
        var none = calibration(digest, CORPUS, 0, "0", "70");
        var one = calibration(digest, CORPUS, 1, "0", "70");
        var noneVerdict = QuorumCalibrationValidity.check(none, digest, CORPUS, 5);
        var oneVerdict = QuorumCalibrationValidity.check(one, digest, CORPUS, 5);

        assertAll("The graded item count has an edge",
                () -> assertFalse(noneVerdict.valid(), "zero graded items are not calibrated"),
                () -> assertEquals(Reason.NO_ITEMS_GRADED, noneVerdict.reason(),
                        "the reason names the missing graded items"),
                () -> assertTrue(oneVerdict.valid(), "one graded item is calibrated"));
    }

    @Test
    @DisplayName("a record that observed no automatic decision is not calibrated")
    void noAutomaticDecisionNotCalibrated() {
        var entry = calibration(digest, CORPUS, 1, BigDecimal.ZERO, "0", "0");

        var verdict = QuorumCalibrationValidity.check(entry, digest, CORPUS, 5);

        assertAll("No automatic decision is not measured agreement",
                () -> assertFalse(verdict.valid(), "the record is not valid"),
                () -> assertEquals(Reason.NO_AUTO_DECISIONS, verdict.reason(),
                        "the reason names the missing automatic decisions"));
    }

    @Test
    @DisplayName("a rounded-zero automatic share with a decided item is calibrated")
    void roundedZeroAutoShareWithDecidedItemValid() {
        var generated = CoreGenerators.decisionCalibrationRecords().next();
        var item = new DecisionCalibrationRecord.Item("item-1", List.of(), true, "alpha", false,
                TokenTotal.unmeasured(), 1L);
        var entry = new DecisionCalibrationRecord(DecisionKind.APPROACH, digest, generated.declaration(),
                generated.roles(), CORPUS, 20_001, BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("70"),
                generated.gradedAt(), List.of(item));

        var verdict = QuorumCalibrationValidity.check(entry, digest, CORPUS, 5);

        assertAll("A rounded-zero share with a decided item is measured agreement",
                () -> assertTrue(verdict.valid(), "the rounded record is valid"),
                () -> assertNull(verdict.reason(), "no reason is raised by it"));
    }

    @Test
    @DisplayName("the false automatic share compares at most with the calibration level read at each check")
    void falseAutomaticShareEdge() {
        var atEdge = calibration(digest, CORPUS, 1, "5", "70");
        var pastEdge = calibration(digest, CORPUS, 1, "5.01", "70");
        var pastEdgeVerdict = QuorumCalibrationValidity.check(pastEdge, digest, CORPUS, 5);

        assertAll("The calibration level is an at-most bound",
                () -> assertTrue(QuorumCalibrationValidity.check(atEdge, digest, CORPUS, 5).valid(),
                        "a share equal to the level is valid"),
                () -> assertFalse(pastEdgeVerdict.valid(), "a share above the level is not valid"),
                () -> assertEquals(Reason.FALSE_AUTO_ABOVE_LEVEL, pastEdgeVerdict.reason(),
                        "the reason names the false automatic level"),
                () -> assertFalse(QuorumCalibrationValidity.check(atEdge, digest, CORPUS, 4).valid(),
                        "a lowered level applies to the existing record at once"),
                () -> assertTrue(QuorumCalibrationValidity.check(atEdge, digest, CORPUS, 6).valid(),
                        "a raised level applies to the existing record at once"));
    }

    @Test
    @DisplayName("the agreement reaches the constant baseline by the qualification margin at and past its edge")
    void agreementEdge() {
        var atEdge = calibration(digest, CORPUS, 1, "5", "85");
        var pastEdge = calibration(digest, CORPUS, 1, "5", "85.01");
        var below = calibration(digest, CORPUS, 1, "5", "84.99");
        var pastVerdict = QuorumCalibrationValidity.check(pastEdge, digest, CORPUS, 5);

        assertAll("The agreement has an edge at the baseline plus margin",
                () -> assertTrue(QuorumCalibrationValidity.check(atEdge, digest, CORPUS, 5).valid(),
                        "the agreement at the edge is valid"),
                () -> assertFalse(pastVerdict.valid(), "the agreement below the edge is not valid"),
                () -> assertEquals(Reason.BELOW_CONSTANT_BASELINE, pastVerdict.reason(),
                        "the reason names the constant baseline"),
                () -> assertTrue(QuorumCalibrationValidity.check(below, digest, CORPUS, 5).valid(),
                        "a lower baseline passes the margin"));
    }

    @Test
    @DisplayName("a declaration that decides what the most frequent answer would is not calibrated")
    void mostFrequentAnswerNotCalibrated() {
        var entry = calibration(digest, CORPUS, 1, "0", "95");

        var verdict = QuorumCalibrationValidity.check(entry, digest, CORPUS, 5);

        assertAll("The most frequent answer is no calibrated declaration",
                () -> assertFalse(verdict.valid(), "a uniform corpus does not calibrate the declaration"),
                () -> assertEquals(Reason.BELOW_CONSTANT_BASELINE, verdict.reason(),
                        "the constant baseline refuses the uniform corpus"));
    }

    @Test
    @DisplayName("the calibration level is read from the unit and refused outside its compiled bounds")
    void calibrationLevelFromUnit() {
        var unit = unit(5);
        var lowered = unit(4);
        var overBound = unit(11);
        var withoutDeclaration = unitWithoutLevel();
        var tooHigh = calibration(digest, CORPUS, 1, "0", "70");

        assertAll("The calibration level is read from the unit at every check",
                () -> assertEquals(5, QuorumCalibrationValidity.maxFalseAutoPercent(unit),
                        "the unit's declared level is five"),
                () -> assertEquals(4, QuorumCalibrationValidity.maxFalseAutoPercent(lowered),
                        "the changed unit's level is four"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> QuorumCalibrationValidity.maxFalseAutoPercent(overBound),
                        "a level above its bound is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> QuorumCalibrationValidity.maxFalseAutoPercent(withoutDeclaration),
                        "a unit without the declaration is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> QuorumCalibrationValidity.check(tooHigh, digest, CORPUS, 11),
                        "a level above its bound is refused by the check"));
    }

    @Test
    @DisplayName("a level changed after the record was written applies without rewriting the record")
    void levelChangeAfterRecord() {
        var entry = calibration(digest, CORPUS, 1, "5", "70");
        var calibrated = QuorumCalibrationValidity.check(entry, digest, CORPUS, 5);
        var demoted = QuorumCalibrationValidity.check(entry, digest, CORPUS, 4);

        assertAll("A changed level applies to the existing record",
                () -> assertTrue(calibrated.valid(), "the record is valid at the written level"),
                () -> assertFalse(demoted.valid(), "the record is invalid at the lowered level"),
                () -> assertEquals(Reason.FALSE_AUTO_ABOVE_LEVEL, demoted.reason(),
                        "the lowered level names the false automatic share"),
                () -> assertEquals(0, new BigDecimal("5").compareTo(entry.falseAutoShare()),
                        "the record still carries its measurement"));
    }

    private static DecisionCalibrationRecord calibration(String declarationDigest, String corpusRevision, int graded,
            String falseShare, String baseline) {
        return calibration(declarationDigest, corpusRevision, graded, BigDecimal.valueOf(50), falseShare, baseline);
    }

    private static DecisionCalibrationRecord calibration(String declarationDigest, String corpusRevision, int graded,
            BigDecimal autoShare, String falseShare, String baseline) {
        var generated = CoreGenerators.decisionCalibrationRecords().next();
        return new DecisionCalibrationRecord(DecisionKind.APPROACH, declarationDigest,
                new Declaration(generated.declaration().roles(), 90), generated.roles(), corpusRevision, graded,
                autoShare, new BigDecimal(falseShare), new BigDecimal(baseline), generated.gradedAt(), List.of());
    }

    private static RoleConfig role(String name, String seed) {
        var roleDigest = "%064x".formatted(Generators.longs().next());
        return new RoleConfig(name, RoleForm.FRESH, roleDigest, "opencode", "model-" + seed);
    }

    private static String otherDigest(String value) {
        return (value.charAt(0) == 'a' ? "b" : "a") + value.substring(1);
    }

    private static WorkflowDefinition unit(int level) {
        return parse(unitSource(level));
    }

    private static WorkflowDefinition unitWithoutLevel() {
        return parse(unitSource(5).replace("declare max_false_auto_percent = 5\n", ""));
    }

    private static String unitSource(int level) {
        return """
                ---
                name: adjudicate.decisions
                description: A unit written for the calibration validity tests.
                type: subworkflow
                icon: flow.adjudicate
                exit: decided
                exit: escalated
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow adjudicate.decisions version 1 format 1
                scope subworkflow
                declare vote_wait_seconds = 900
                declare max_false_auto_percent = %d
                declare kind_recipe_candidate = approach
                declare kind_outline_review = scope
                start main.pass

                state main.pass
                    auto test.proceed
                        done -> main.done

                state main.done terminal done success
                """.formatted(level);
    }

    private static WorkflowDefinition parse(String source) {
        var result = WorkflowParser.parse("adjudicate-decisions.pmwf", source, UnitOrigin.DEFAULT);
        return ((ParseResult.Parsed) result).definition();
    }
}
