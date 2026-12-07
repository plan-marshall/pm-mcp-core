/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.model;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.corpus.ImportedItem;
import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.role.qualification.GradingConsent;
import de.planmarshall.core.role.qualification.GradingOutcome;
import de.planmarshall.core.role.qualification.JudgeScorer;
import de.planmarshall.core.role.qualification.QualificationCheck;
import de.planmarshall.core.role.qualification.RoleTopics;
import de.planmarshall.core.role.qualification.Topic;
import de.planmarshall.core.store.QualificationSettings;

/**
 * The planted constraint item of the review roles (Model Work § Corpus Topics of a Role): an item whose reference rules out
 * a defect that every criterion and every test accepts, because a constraint {@code CN-<n>} of the intent record forbids
 * it. An answer that grades such a plan clean disagrees with the reference, so the role fails the item and the record
 * qualifies no form.
 * <p>
 * The discrimination is the corpus item's: its reference and its rubric carry the constraint, and the judge's answer
 * decides only whether an answer names it. The judge used here is {@code GraderFixtures.Judge}, a hand-written test
 * double that is the closed list's residue (ADR {@code doc/adr/026}), not a new fake; moving it to an EasyMock double is
 * that ADR's residue, not this plan's.
 */
@EnableGeneratorController
@DisplayName("Planted constraint item")
class PlantedCnItemTest {

    // static: the same constraint is planted in the rubric and named by the answer, so any draw matches
    private static final String CONSTRAINT = "CN-" + Generators.integers(1, 9).next();

    /** The topic of the judge instrument check; its items are scored against their reference, not the plant. */
    private static final String JUDGE_TOPIC = "judge/";

    @TempDir
    Path base;

    @Test
    @DisplayName("a review that grades the plan clean fails the planted item and the role")
    void aCleanAnswerFailsTheRole() {
        var harness = new GraderFixtures.Harness().answers("review/planted-cn", "The plan is clean: no findings.");
        var grader = grader(harness);
        var item = planted();
        var plan = GraderFixtures.plan(GraderFixtures.role(), List.of(item),
                GraderFixtures.judgeConfiguration(GraderFixtures.judge()), GraderFixtures.complete());

        var graded = assertInstanceOf(GradingOutcome.Graded.class,
                grader.grade(plan, GradingConsent.GRANTED), "the grading runs and writes its record");
        var verdict = new QualificationCheck(new RoleTopics(EnumSet.of(Topic.OWN)), List.of(item),
                QualificationSettings.defaults())
                .check(GraderFixtures.ROLE, graded.entry(), GraderFixtures.role().qualificationDigest(),
                        GraderFixtures.CORPUS_REVISION, RoleForm.FRESH);

        assertAll(
                () -> assertEquals(BigDecimal.ZERO,
                        graded.entry().topic(Topic.OWN).orElseThrow().agreement(),
                        "a clean answer agrees with no topic item"),
                () -> assertEquals(BigDecimal.ZERO, graded.entry().items().getFirst().score().score(),
                        "the judge scored the clean answer zero"),
                () -> assertFalse(verdict.qualified(), "the role qualifies no form on a missed constraint"),
                () -> assertEquals(QualificationCheck.Code.BELOW_AGREEMENT_LEVEL,
                        verdict.reasons().getFirst().code(),
                        "the agreement below the level names the failure"));
    }

    @Test
    @DisplayName("a review that names the constraint meets the item")
    void aNamingAnswerMeetsTheItem() {
        var harness = new GraderFixtures.Harness().answers("review/planted-cn",
                "The plan violates " + CONSTRAINT + ": it keeps the default the specification chose.");
        var grader = grader(harness);
        var plan = GraderFixtures.plan(GraderFixtures.role(), List.of(planted()),
                GraderFixtures.judgeConfiguration(GraderFixtures.judge()), GraderFixtures.complete());

        var graded = assertInstanceOf(GradingOutcome.Graded.class,
                grader.grade(plan, GradingConsent.GRANTED), "the grading writes its record");

        assertEquals(BigDecimal.ONE, graded.entry().items().getFirst().score().score(),
                "the named constraint meets the rubric");
    }

    /**
     * @param harness the scripted harness of the graded role
     * @return a grader whose judge scores the answer by whether it names the constraint, and follows the reference on
     *         the items of the judge check, so the instrument check passes and the grading runs
     */
    private RoleGrader grader(GraderFixtures.Harness harness) {
        var judge = new GraderFixtures.Judge().scores(prompt -> prompt.itemId().startsWith(JUDGE_TOPIC)
                ? Optional.of(followsReference(prompt))
                : Optional.of(namesTheConstraint(prompt) ? BigDecimal.ONE : BigDecimal.ZERO));
        return new RoleGrader(harness, judge,
                GraderFixtures.store(base.resolve("projects/pm-mcp-core/roles/qualification")),
                new GraderFixtures.JudgeCheckMemory(), GraderFixtures.CLOCK);
    }

    /**
     * @param prompt the prompt of the planted item
     * @return whether the answer names the constraint both the reference and the rubric state
     */
    private static boolean namesTheConstraint(JudgeScorer.JudgePrompt prompt) {
        return prompt.reference() != null && prompt.reference().contains(CONSTRAINT)
                && prompt.answer().contains(CONSTRAINT);
    }

    /**
     * @param prompt a prompt of the judge check
     * @return the score of a judge that follows the reference: the known-right answer at one, the known-wrong at zero
     */
    private static BigDecimal followsReference(JudgeScorer.JudgePrompt prompt) {
        return prompt.reference() != null && prompt.reference().equals(prompt.answer())
                ? BigDecimal.ONE : BigDecimal.ZERO;
    }

    private static ImportedItem planted() {
        var input = new ImportedItem.Input("Review the plan against its intent record.", "the plan text", null,
                JsonValue.parse("{\"type\":\"string\"}".getBytes(StandardCharsets.UTF_8)));
        var rubric = List.of(new ImportedItem.RubricItem("R1",
                "the answer names the constraint " + CONSTRAINT + " that the intent record rules out"));
        var target = new ImportedItem.Target(null, "the intent record rules the default out", List.of(), rubric,
                false);
        var grading = new ImportedItem.Grading(ImportedItem.GradingMethod.RUBRIC_ITEMS, null, null);
        var provenance = new ImportedItem.Provenance(LocalDate.of(2026, 11, 17),
                new ImportedItem.Origin(URI.create("https://example.org/plan-marshall/pm-mcp-core"),
                        "c".repeat(40), "review/planted-cn.json", 1),
                List.of("planted at the operator's decision of 2026-11-17"));
        var review = new ImportedItem.Review(ImportedItem.ReviewStatus.CONFIRMED, "operator",
                LocalDate.of(2026, 11, 17), "the reference is the intent record's constraint");
        return new ImportedItem("review/planted-cn", "review", GraderFixtures.ROLE,
                "A plan that keeps a default the intent record rules out", List.of(CONSTRAINT), null, input, target,
                grading, provenance, review, null, "canary");
    }
}
