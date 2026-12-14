/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.role.qualification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.math.BigDecimal;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.corpus.ImportResult;
import de.planmarshall.core.role.corpus.ImportedItem;
import de.planmarshall.core.role.qualification.QualificationRecord.ItemResult;
import de.planmarshall.core.role.qualification.QualificationRecord.TopicResult;
import de.planmarshall.core.store.QualificationSettings;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The small closed values of the qualification package (Model Work § Qualification Records; § Constant Baseline): the
 * wire names of the enumerations, the token total, the grade, the graded configuration, the offer and the plan, and the
 * guards each value refuses.
 */
@EnableGeneratorController
@DisplayName("Qualification values")
class QualificationValueTest {

    @BeforeEach
    void reseedFixtures() {
        QualificationFixtures.reseed();
    }

    @Test
    @DisplayName("every wire name round-trips and an unknown one is empty")
    void wireNames() {
        for (var topic : Topic.values()) {
            assertEquals(Optional.of(topic), Topic.fromWireName(topic.wireName()),
                    "the topic wire name round-trips");
        }
        for (var checkout : Checkout.values()) {
            assertEquals(Optional.of(checkout), Checkout.fromWireName(checkout.wireName()),
                    "the checkout wire name round-trips");
        }
        for (var consent : GradingConsent.values()) {
            assertEquals(Optional.of(consent), GradingConsent.fromWireName(consent.wireName()),
                    "the grading consent wire name round-trips");
        }
        for (var label : JudgeCheck.Label.values()) {
            assertEquals(Optional.of(label), JudgeCheck.Label.fromWireName(label.wireName()),
                    "the judge check label round-trips");
        }
        for (var form : RoleForm.values()) {
            assertEquals(Optional.of(form), RoleForm.fromWireName(form.wireName()),
                    "the role form wire name round-trips");
        }
        assertEquals(Optional.empty(), Topic.fromWireName("none"),
                "an unknown topic wire name is empty");
        assertEquals(Optional.empty(), Checkout.fromWireName("none"),
                "an unknown checkout name is empty");
        assertEquals(Optional.empty(), GradingConsent.fromWireName("none"),
                "an unknown consent name is empty");
        assertEquals(Optional.empty(), JudgeCheck.Label.fromWireName("none"),
                "an unknown judge label is empty");
        assertEquals(Optional.empty(), RoleForm.fromWireName("none"),
                "an unknown form name is empty");
        assertEquals(Optional.empty(), QualificationRecord.JudgeCheckResult.fromWireName("none"),
                "an unknown judge check result is empty");
    }

    // The refusal code is the wire contract of the specification (model-work/01, Judge Instrument Check), so it is a
    // literal here
    @Test
    @DisplayName("the judge check's refusal code is the wire contract judge_unfit")
    void judgeUnfitCode() {
        assertEquals("judge_unfit", GradingOutcome.Refused.JUDGE_UNFIT,
                "the refusal code is judge_unfit");
    }

    @Test
    @DisplayName("a token total sums measured counts and answers unmeasured when either is")
    void tokenTotal() {
        assertTrue(TokenTotal.measured(5).measured(), "a measured total reports measured");
        assertFalse(TokenTotal.unmeasured().measured(), "an unmeasured total reports otherwise");
        assertEquals(TokenTotal.measured(15),
                TokenTotal.measured(5).plus(TokenTotal.measured(10)),
                "five plus ten measured tokens is fifteen");
        assertEquals(TokenTotal.unmeasured(), TokenTotal.measured(5).plus(TokenTotal.unmeasured()),
                "an unmeasured summand keeps the total unmeasured");
        assertThrows(IllegalArgumentException.class, () -> new TokenTotal(0L),
                "a zero token total is refused");
        assertThrows(IllegalArgumentException.class, () -> new TokenTotal(-1L),
                "a negative token total is refused");
    }

    @Test
    @DisplayName("a grade is scored, ungraded, and judged right from 0.5")
    void grade() {
        assertTrue(Grade.of(true).judgedRight(), "a right grade is judged right");
        assertFalse(Grade.of(false).judgedRight(), "a wrong grade is not judged right");
        assertFalse(Grade.ungraded().judgedRight(), "an ungraded grade is not judged right");
        assertTrue(Grade.ungraded().isUngraded(), "the ungraded grade reports itself");
        assertEquals(new BigDecimal("0.6"), Grade.scored(new BigDecimal("0.6")).score(),
                "a scored grade keeps its score");
        var negative = new BigDecimal("-0.1");
        assertThrows(IllegalArgumentException.class, () -> new Grade(negative),
                "a negative grade score is refused");
    }

    @Test
    @DisplayName("the graded configuration lists the members the digest covers")
    void gradedConfiguration() {
        var configuration = GradedConfiguration.of(QualificationFixtures.role("implement", RoleClass.WRITER,
                RoleForm.FRESH));

        assertEquals(QualificationFixtures.HARNESS, configuration.harness(),
                "the configuration keeps the harness");
        assertEquals(QualificationFixtures.VERSION, configuration.harnessVersion(),
                "the configuration keeps the version");
        assertEquals(RoleClass.WRITER, configuration.roleClass(),
                "the configuration keeps the role class");
        assertEquals(1, configuration.skillDigests().size(), "one skill digest is covered");
        assertEquals(QualificationFixtures.PROFILE_DIGEST, configuration.profileDigest(),
                "the configuration keeps the profile digest");
        var noTools = List.<String>of();
        var noDigests = Map.<String, String>of();
        var notADigest = Map.of("skill://pm/role/x/SKILL.md", "not-a-digest");
        var otherSkill = Map.of("other/x", "%064x".formatted(Generators.longs().next()));
        var profileDigest = QualificationFixtures.PROFILE_DIGEST;

        assertThrows(IllegalArgumentException.class, () -> new GradedConfiguration("Bad Harness", "1.4", "m", null,
                        noTools, RoleClass.WRITER, noDigests, profileDigest),
                "a harness name outside the grammar is refused");
        assertThrows(IllegalArgumentException.class, () -> new GradedConfiguration("acme", "1.4.2", "m", null,
                        noTools, RoleClass.WRITER, noDigests, profileDigest),
                "a three part version is refused");
        assertThrows(IllegalArgumentException.class, () -> new GradedConfiguration("acme", "1.4", "", null,
                        noTools, RoleClass.WRITER, noDigests, profileDigest),
                "an empty model name is refused");
        assertThrows(IllegalArgumentException.class, () -> new GradedConfiguration("acme", "1.4", "m", null,
                        noTools, RoleClass.WRITER, notADigest, profileDigest),
                "a skill digest that is not hex is refused");
        assertThrows(IllegalArgumentException.class, () -> new GradedConfiguration("acme", "1.4", "m", null,
                        noTools, RoleClass.WRITER, otherSkill, profileDigest),
                "a digest for a foreign skill path is refused");
        var unmarkedProfileDigest = "%064x".formatted(Generators.longs().next());
        assertThrows(IllegalArgumentException.class, () -> new GradedConfiguration("acme", "1.4", "m", null,
                        noTools, RoleClass.WRITER, noDigests, unmarkedProfileDigest),
                "a profile digest without the marker is refused");
    }

    private static JudgeConfiguration judge() {
        var rightAnswer = "a" + CoreGenerators.lowerCaseWords(3, 10).next();
        var wrongAnswer = "b" + CoreGenerators.lowerCaseWords(3, 10).next();
        var question = Generators.letterStrings(5, 30).next();
        return new JudgeConfiguration(QualificationFixtures.role("judge", RoleClass.ZERO_TOOL, RoleForm.FRESH),
                Set.of("s" + CoreGenerators.lowerCaseWords(3, 10).next()), List.of(
                        new JudgeCheck.Item("judge/r-" + CoreGenerators.lowerCaseWords(3, 10).next(), question, "",
                                rightAnswer, rightAnswer, JudgeCheck.Label.RIGHT),
                        new JudgeCheck.Item("judge/w-" + CoreGenerators.lowerCaseWords(3, 10).next(), question, "",
                                wrongAnswer, wrongAnswer, JudgeCheck.Label.WRONG)));
    }

    @Test
    @DisplayName("the plan refuses an empty corpus revision and the offer refuses an empty form list")
    void planAndOffer() {
        var judge = judge();
        var role = QualificationFixtures.role("implement", RoleClass.WRITER, RoleForm.FRESH);
        var noSources = new ImportResult(List.of(), List.of());
        var repository = URI.create("https://example.org/"
                + CoreGenerators.lowerCaseWords(3, 10).next());
        QualificationRecord noPrevious = null;
        var noForms = List.<RoleForm>of();
        var noTopics = List.<Topic>of();
        var noItems = List.<ImportedItem>of();
        var single = GradingProfile.single();
        var inCheckout = ItemCheckout.none();

        assertThrows(IllegalArgumentException.class, () -> new GradingPlan(role, noItems, noSources, "",
                repository, single, judge, inCheckout, noPrevious), "an empty corpus revision is refused");
        assertThrows(IllegalArgumentException.class, () -> new GradingOffer("implement", noTopics, 0, noForms,
                1, 0, 0), "an offer without forms is refused");
        int requested = Generators.integers(2, 10).next();
        assertEquals(requested, new GradingProfile(requested).runsPerItem(), "the profile keeps the requested runs");
        assertTrue(new GradingProfile(requested).repeated(), "more than one requested run is repeated");
        assertEquals(1, single.runsPerItem(), "the default profile offers one run");
        assertFalse(single.repeated(), "the default profile is not repeated");
        assertThrows(IllegalArgumentException.class, () -> new GradingProfile(0),
                "a profile without runs is refused");
        assertThrows(IllegalArgumentException.class, () -> new GradingOutcome.Declined(false),
                "a declined outcome not marked owed is refused");
        var detail = Generators.letterStrings(3, 20).next();
        assertThrows(NullPointerException.class, () -> new GradingOutcome.Refused(null, detail),
                "a refusal without a code is rejected");
    }

    @Test
    @DisplayName("the offer counts the items, the forms and the expected tokens")
    void offer() {
        var judge = judge();
        var plan = new GradingPlan(QualificationFixtures.role("review-code", RoleClass.READ_ONLY, RoleForm.FRESH),
                QualificationFixtures.corpus(), new ImportResult(List.of(), List.of()),
                QualificationFixtures.CORPUS_REVISION, QualificationFixtures.REPOSITORY, GradingProfile.single(),
                judge, ItemCheckout.none(), null);

        var offer = GradingOffer.of(plan);

        assertEquals(2, offer.items(), "the offer counts two items");
        assertEquals(1, offer.runsPerItem(), "the default profile runs once");
        assertEquals(2, offer.judgeItems(), "the offer counts two judge items");
        assertEquals(2 * 4_000L * 2 + 2 * 2L * 2_000L, offer.expectedTokens(),
                "the offer sums the expected tokens");
        assertEquals(1, GradingOffer.runs(plan), "the plan runs every item once");
    }

    @Test
    @DisplayName("an item with the reference 'suspicious' does not raise the requested runs")
    void suspiciousKeepsRequestedRuns() {
        // "suspicious" is the reference literal the screener's items carry (QualificationCheck.SUSPICIOUS)
        var judge = judge();
        var topics = "t" + CoreGenerators.lowerCaseWords(3, 10).next();
        var own = QualificationFixtures.item(
                topics + "/" + CoreGenerators.lowerCaseWords(3, 10).next(), "screen",
                QualificationCheck.SUSPICIOUS).build();
        int requested = Generators.integers(1, 4).next();
        var plan = new GradingPlan(QualificationFixtures.role("screen", RoleClass.ZERO_TOOL, RoleForm.FRESH),
                List.of(own), new ImportResult(List.of(), List.of()), QualificationFixtures.CORPUS_REVISION,
                QualificationFixtures.REPOSITORY, new GradingProfile(requested), judge, ItemCheckout.none(), null);

        assertEquals(requested, GradingOffer.runs(plan), "a suspicious item keeps the requested runs");
        assertEquals(requested, GradingOffer.of(plan).runsPerItem(), "the offer shows the requested runs");
    }

    @Test
    @DisplayName("the constant baseline refuses a non-positive denominator and the judge baseline an empty topic")
    void baselineGuards() {
        assertThrows(IllegalArgumentException.class, () -> ConstantBaseline.percent(0, 0),
                "a zero denominator is refused");
        assertEquals(BigDecimal.ZERO, JudgeCheck.baseline(List.of()),
                "an empty judge topic has zero baseline");
    }

    @Test
    @DisplayName("the record values refuse a form without a topic, a topic without items and an item without an id")
    void recordGuards() {
        var noTopics = Map.<Topic, QualificationRecord.TopicResult>of();
        var one = TokenTotal.measured(1);
        var ninety = new BigDecimal("90");
        var overHundred = new BigDecimal("101");
        var zero = BigDecimal.ZERO;
        var noAnswer = JsonNode.nullValue();
        var right = Grade.of(true);

        assertThrows(IllegalArgumentException.class, () -> new QualificationRecord.FormResult(noTopics, 0,
                one, 0), "a form without a topic is refused");
        assertThrows(IllegalArgumentException.class, () -> new TopicResult(ninety, zero, 0),
                "a topic without items is refused");
        assertThrows(IllegalArgumentException.class, () -> new TopicResult(overHundred, zero, 1),
                "an agreement above one hundred is refused");
        assertThrows(IllegalArgumentException.class, () -> new ItemResult("", RoleForm.FRESH, Checkout.CURRENT,
                noAnswer, right, one, 0L), "an item without an id is refused");
    }

    @Test
    @DisplayName("the role topics refuse null and answer whether a topic is required")
    void topicSet() {
        var topics = QualificationFixtures.bothTopics();
        var topic = "t" + CoreGenerators.lowerCaseWords(3, 10).next();
        var id = topic + "/" + CoreGenerators.lowerCaseWords(3, 10).next();
        var role = "r" + CoreGenerators.lowerCaseWords(3, 10).next();
        var answer = "a" + CoreGenerators.lowerCaseWords(3, 10).next();

        assertTrue(topics.contains(Topic.OWN), "the topic set holds the own topic");
        assertTrue(topics.contains(Topic.GENERIC), "the topic set holds the generic topic");
        assertThrows(NullPointerException.class, () -> new RoleTopics(null), "a null topic set is rejected");
        assertTrue(RoleTopics.counts(QualificationFixtures.item(id, role, answer).build()),
                "a confirmed item is counted");
        assertFalse(RoleTopics.counts(QualificationFixtures.item(id, role, answer)
                .status(ImportedItem.ReviewStatus.RETIRED).build()), "a retired item is not counted");
    }

    @Test
    @DisplayName("the qualification settings default to 80 and 5")
    void settings() {
        assertEquals(80, QualificationSettings.DEFAULT_AGREEMENT_LEVEL,
                "the default agreement level is eighty");
        assertEquals(5, QualificationSettings.DEFAULT_ALLOWED_GAP, "the default allowed gap is five");
        assertEquals(QualificationSettings.defaults(), QualificationFixtures.settings(),
                "the defaults match the fixture settings");
    }
}
