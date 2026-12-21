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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.qualification.QualificationCheck.Code;
import de.planmarshall.core.store.QualificationSettings;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * A qualification record qualifies a form only under the bounds of Model Work § Qualification Records and § Constant
 * Baseline: the digest and the corpus revision must match, no item may be ungraded, every topic of the role's corpus
 * must be measured, and every topic must reach the current agreement level and exceed its constant baseline by the
 * margin. The levels are read at every check, so a changed level applies to an existing qualification.
 */
@EnableGeneratorController
@DisplayName("Qualification check")
class QualificationCheckTest {

    @BeforeEach
    void reseedFixtures() {
        QualificationFixtures.reseed();
    }

    private static final BigDecimal EIGHTY = new BigDecimal("80");
    private static final BigDecimal NINETY = new BigDecimal("90");

    @Test
    @DisplayName("the thin mark changes no verdict: a topic below the compiled count qualifies as one at it")
    void thinMarkChangesNoVerdict() {
        var below = recordWithOwnTopic(QualificationRecord.TopicResult.THIN_LIMIT - 1);
        var at = recordWithOwnTopic(QualificationRecord.TopicResult.THIN_LIMIT);
        var topics = new RoleTopics(EnumSet.of(Topic.OWN));

        var belowVerdict = check(topics).check(QualificationFixtures.ROLE, below, QualificationFixtures.DIGEST,
                QualificationFixtures.CORPUS_REVISION, RoleForm.FRESH);
        var atVerdict = check(topics).check(QualificationFixtures.ROLE, at, QualificationFixtures.DIGEST,
                QualificationFixtures.CORPUS_REVISION, RoleForm.FRESH);

        assertAll(
                () -> assertTrue(below.topic(Topic.OWN).orElseThrow().thin(), "the thinner topic is marked"),
                () -> assertFalse(at.topic(Topic.OWN).orElseThrow().thin(), "the topic at the limit is not marked"),
                () -> assertEquals(atVerdict, belowVerdict, "the mark changes no verdict"),
                () -> assertTrue(belowVerdict.qualified(), "a topic above its baseline qualifies however thin"));
    }

    /**
     * @param items the graded items of the one own topic
     * @return a record whose own topic reaches the level above its baseline
     */
    private static QualificationRecord recordWithOwnTopic(int items) {
        var topic = new QualificationRecord.TopicResult(NINETY, new BigDecimal("10"), items);
        var form = new QualificationRecord.FormResult(Map.of(Topic.OWN, topic), items,
                TokenTotal.measured(1_000), 100);
        return new QualificationRecord(QualificationFixtures.ROLE, QualificationFixtures.DIGEST,
                QualificationFixtures.configuration(), QualificationFixtures.CORPUS_REVISION,
                Map.of(RoleForm.FRESH, form), null, 0, null, QualificationFixtures.GRADED_AT, List.of());
    }

    @Test
    @DisplayName("every topic at the level qualifies the fresh form")
    void everyTopicAtLevel() {
        var qualification = QualificationFixtures.qualification(Map.of(
                Topic.OWN, EIGHTY, Topic.GENERIC, EIGHTY));

        var verdict = check(QualificationFixtures.bothTopics()).check(QualificationFixtures.ROLE, qualification,
                QualificationFixtures.DIGEST, QualificationFixtures.CORPUS_REVISION, RoleForm.FRESH);

        assertAll(
                () -> assertTrue(verdict.qualified(), "every topic at the level qualifies"),
                () -> assertEquals(RoleForm.FRESH, verdict.qualifiedForm(),
                        "the fresh form is the qualified form"),
                () -> assertEquals(List.of(), verdict.reasons(), "no reason is raised against the record"));
    }

    @Test
    @DisplayName("a generic topic at the level does not cover an own topic below it")
    void genericDoesNotCoverOwn() {
        var qualification = QualificationFixtures.qualification(Map.of(
                Topic.OWN, new BigDecimal("70"), Topic.GENERIC, NINETY));

        var verdict = check(QualificationFixtures.bothTopics()).check(QualificationFixtures.ROLE, qualification,
                QualificationFixtures.DIGEST, QualificationFixtures.CORPUS_REVISION, RoleForm.FRESH);

        assertAll(
                () -> assertFalse(verdict.qualified(), "a generic topic does not cover own"),
                () -> assertTrue(codes(verdict).contains(Code.BELOW_AGREEMENT_LEVEL),
                        "the own topic is below the level"));
    }

    @Test
    @DisplayName("an own topic at the level does not cover a generic topic below it")
    void ownDoesNotCoverGeneric() {
        var qualification = QualificationFixtures.qualification(Map.of(
                Topic.OWN, NINETY, Topic.GENERIC, new BigDecimal("70")));

        var verdict = check(QualificationFixtures.bothTopics()).check(QualificationFixtures.ROLE, qualification,
                QualificationFixtures.DIGEST, QualificationFixtures.CORPUS_REVISION, RoleForm.FRESH);

        assertFalse(verdict.qualified(), "an own topic does not cover generic");
    }

    @Test
    @DisplayName("a record that lacks a topic of the corpus is not valid")
    void missingTopic() {
        var qualification = QualificationFixtures.qualification(Map.of(Topic.OWN, NINETY));

        var verdict = check(QualificationFixtures.bothTopics()).check(QualificationFixtures.ROLE, qualification,
                QualificationFixtures.DIGEST, QualificationFixtures.CORPUS_REVISION, RoleForm.FRESH);

        assertAll(
                () -> assertFalse(verdict.qualified(), "the record lacks the generic topic"),
                () -> assertTrue(codes(verdict).contains(Code.MISSING_TOPIC),
                        "the missing topic is named"));
    }

    @Test
    @DisplayName("a role without items of its own is valid on the generic topic alone")
    void genericOnlyRole() {
        var qualification = QualificationFixtures.qualification(Map.of(Topic.GENERIC, NINETY));

        var verdict = check(QualificationFixtures.genericOnly()).check(QualificationFixtures.ROLE, qualification,
                QualificationFixtures.DIGEST, QualificationFixtures.CORPUS_REVISION, RoleForm.FRESH);

        assertTrue(verdict.qualified(), "a generic-only role qualifies");
    }

    @Test
    @DisplayName("a role without a topic cannot qualify")
    void noTopics() {
        var qualification = QualificationFixtures.qualification(Map.of(Topic.GENERIC, NINETY));

        var verdict = check(new RoleTopics(EnumSet.noneOf(Topic.class))).check(
                QualificationFixtures.ROLE, qualification, QualificationFixtures.DIGEST,
                QualificationFixtures.CORPUS_REVISION, RoleForm.FRESH);

        assertAll(
                () -> assertFalse(verdict.qualified(), "a role without a topic cannot qualify"),
                () -> assertEquals(List.of(Code.NO_TOPICS), codes(verdict),
                        "the verdict names the absent topics"));
    }

    private static Stream<Arguments> kitItemVerdicts() {
        return Stream.of(
                Arguments.of("complete record", true, Set.of()),
                Arguments.of("missing topic", false, Set.of(Code.MISSING_TOPIC)),
                Arguments.of("below level", false, Set.of(Code.BELOW_AGREEMENT_LEVEL)),
                Arguments.of("below baseline", false, Set.of(Code.BELOW_CONSTANT_BASELINE)));
    }

    private static QualificationRecord kitItemRecord(String scenario) {
        var qualifying = BigDecimal.valueOf(Generators.integers(85, 90).next());
        var belowLevel = BigDecimal.valueOf(Generators.integers(QualificationCheck.MARGIN, 79).next());
        return switch (scenario) {
            case "complete record" -> QualificationFixtures.qualification(
                    Map.of(Topic.OWN, qualifying, Topic.KIT_ITEM, qualifying));
            case "missing topic" -> QualificationFixtures.qualification(Map.of(Topic.OWN, qualifying));
            case "below level" -> QualificationFixtures.qualification(
                    Map.of(Topic.OWN, qualifying, Topic.KIT_ITEM, belowLevel));
            case "below baseline" -> {
                var baseline = BigDecimal.valueOf(Generators.integers(71, 88).next());
                var margin = BigDecimal.valueOf(QualificationCheck.MARGIN);
                yield QualificationFixtures.recordWithBaseline(
                        Map.of(Topic.OWN, baseline.add(margin),
                                Topic.KIT_ITEM, baseline.add(margin).subtract(BigDecimal.ONE)),
                        baseline);
            }
            default -> throw new IllegalArgumentException("unknown scenario: " + scenario);
        };
    }

    @ParameterizedTest
    @MethodSource("kitItemVerdicts")
    @DisplayName("the kit-item topic is required and judged like every other topic")
    void kitItemTopicIsRequiredAndJudged(String scenario, boolean qualified, Set<Code> expectedCodes) {
        var qualification = kitItemRecord(scenario);
        var verdict = check(new RoleTopics(EnumSet.of(Topic.OWN, Topic.KIT_ITEM))).check(
                QualificationFixtures.ROLE, qualification, QualificationFixtures.DIGEST,
                QualificationFixtures.CORPUS_REVISION, RoleForm.FRESH);

        assertAll(
                () -> assertEquals(qualified, verdict.qualified(), scenario + " qualification"),
                () -> assertEquals(expectedCodes, Set.copyOf(codes(verdict)), scenario + " reason codes"));
    }

    @Test
    @DisplayName("the kit-item topic is judged by the compiled margin of ten points")
    void kitItemTopicHonoursTheMargin() {
        var topics = new RoleTopics(EnumSet.of(Topic.OWN, Topic.KIT_ITEM));
        var baseline = BigDecimal.valueOf(Generators.integers(70, 88).next());
        var margin = BigDecimal.valueOf(QualificationCheck.MARGIN);
        var ownAgreement = baseline.add(margin).add(BigDecimal.ONE);
        var kitAgreement = baseline.add(margin);
        var atMargin = QualificationFixtures.recordWithBaseline(
                Map.of(Topic.OWN, ownAgreement, Topic.KIT_ITEM, kitAgreement), baseline);
        var belowMargin = QualificationFixtures.recordWithBaseline(
                Map.of(Topic.OWN, ownAgreement, Topic.KIT_ITEM, kitAgreement), baseline.add(BigDecimal.ONE));

        var atMarginVerdict = check(topics).check(QualificationFixtures.ROLE, atMargin,
                QualificationFixtures.DIGEST, QualificationFixtures.CORPUS_REVISION, RoleForm.FRESH);
        var belowMarginVerdict = check(topics).check(QualificationFixtures.ROLE, belowMargin,
                QualificationFixtures.DIGEST, QualificationFixtures.CORPUS_REVISION, RoleForm.FRESH);

        assertAll(
                () -> assertTrue(atMarginVerdict.qualified(), "exactly ten above baseline qualifies"),
                () -> assertEquals(List.of(Code.BELOW_CONSTANT_BASELINE), codes(belowMarginVerdict),
                        "one point short of the margin is refused"));
    }

    @Test
    @DisplayName("a role with only kit-item items cannot qualify")
    void kitItemOnlyRoleCannotQualify() {
        var kitItem = "kit-item/" + CoreGenerators.lowerCaseWords(3, 10).next();
        var topics = RoleTopics.of(QualificationFixtures.ROLE, RoleClass.ZERO_TOOL,
                List.of(QualificationFixtures.item(kitItem, QualificationFixtures.ROLE, "clean").build()));
        var qualification = QualificationFixtures.qualification(
                Map.of(Topic.KIT_ITEM, BigDecimal.valueOf(Generators.integers(80, 100).next())));

        var verdict = new QualificationCheck(topics, QualificationFixtures.corpus(),
                QualificationFixtures.settings()).check(QualificationFixtures.ROLE, qualification,
                QualificationFixtures.DIGEST, QualificationFixtures.CORPUS_REVISION, RoleForm.FRESH);

        assertAll(
                () -> assertFalse(verdict.qualified(), "kit-item alone qualifies no form"),
                () -> assertEquals(List.of(Code.NO_TOPICS), codes(verdict),
                        "the role has no corpus topic without own items"));
    }

    @Test
    @DisplayName("a changed agreement level applies to an existing record at its next check")
    void changedLevelApplies() {
        var qualification = QualificationFixtures.qualification(Map.of(Topic.OWN, EIGHTY, Topic.GENERIC, EIGHTY));

        var atEighty = check(QualificationFixtures.bothTopics(), QualificationFixtures.settings(80))
                .check(QualificationFixtures.ROLE, qualification, QualificationFixtures.DIGEST,
                        QualificationFixtures.CORPUS_REVISION, RoleForm.FRESH);
        var atNinety = check(QualificationFixtures.bothTopics(), QualificationFixtures.settings(90))
                .check(QualificationFixtures.ROLE, qualification, QualificationFixtures.DIGEST,
                        QualificationFixtures.CORPUS_REVISION, RoleForm.FRESH);

        assertAll(
                () -> assertTrue(atEighty.qualified(), "eighty qualifies the existing record"),
                () -> assertFalse(atNinety.qualified(), "ninety rejects the same record"),
                () -> assertTrue(codes(atNinety).contains(Code.BELOW_AGREEMENT_LEVEL),
                        "the level change is reported"));
    }

    @Test
    @DisplayName("a changed digest or corpus revision invalidates the record")
    void stale() {
        var qualification = QualificationFixtures.qualification(Map.of(Topic.OWN, NINETY, Topic.GENERIC, NINETY));
        var check = check(QualificationFixtures.bothTopics());

        var staleDigest = check.check(QualificationFixtures.ROLE, qualification,
                otherDigest(QualificationFixtures.DIGEST), QualificationFixtures.CORPUS_REVISION, RoleForm.FRESH);
        var staleCorpus = check.check(QualificationFixtures.ROLE, qualification, QualificationFixtures.DIGEST,
                QualificationFixtures.CORPUS_REVISION + "-stale", RoleForm.FRESH);

        assertAll(
                () -> assertEquals(List.of(Code.STALE_DIGEST), codes(staleDigest),
                        "the changed digest is stale"),
                () -> assertEquals(List.of(Code.STALE_CORPUS), codes(staleCorpus),
                        "the changed corpus revision is stale"));
    }

    @Test
    @DisplayName("a record that names another role is not valid for this one")
    void staleRole() {
        var qualification = QualificationFixtures.qualification(Map.of(Topic.OWN, NINETY, Topic.GENERIC, NINETY));

        var verdict = check(QualificationFixtures.bothTopics()).check("another-role", qualification,
                QualificationFixtures.DIGEST, QualificationFixtures.CORPUS_REVISION, RoleForm.FRESH);

        assertAll(
                () -> assertFalse(verdict.qualified(), "another role does not qualify this one"),
                () -> assertTrue(codes(verdict).contains(Code.STALE_ROLE), "the stale role is named"));
    }

    @Test
    @DisplayName("a record with an ungraded item qualifies no form")
    void ungradedItem() {
        var graded = QualificationFixtures.qualification(Map.of(Topic.OWN, NINETY, Topic.GENERIC, NINETY));
        var topic = "t" + CoreGenerators.lowerCaseWords(3, 10).next();
        var ungraded = new QualificationRecord.ItemResult(
                topic + "/" + CoreGenerators.lowerCaseWords(3, 10).next(), RoleForm.FRESH,
                Checkout.CURRENT, JsonNode.nullValue(), Grade.ungraded(),
                TokenTotal.measured(Generators.integers(1, 1_000).next()),
                (long) Generators.integers(1, 100).next());
        var qualification = new QualificationRecord(graded.role(), graded.qualificationDigest(),
                graded.configuration(), graded.corpusRevision(), graded.forms(), null, 1,
                null, graded.gradedAt(), List.of(ungraded));

        var verdict = check(QualificationFixtures.bothTopics()).check(QualificationFixtures.ROLE, qualification,
                QualificationFixtures.DIGEST, QualificationFixtures.CORPUS_REVISION, RoleForm.FRESH);

        assertAll(
                () -> assertFalse(verdict.qualified(), "an ungraded item blocks the form"),
                () -> assertTrue(codes(verdict).contains(Code.UNGRADED_ITEMS),
                        "the ungraded item is counted"));
    }

    @Nested
    @DisplayName("Constant baseline")
    class Baseline {

        @Test
        @DisplayName("a constant answerer at the level does not qualify")
        void constantAnswererDoesNotQualify() {
            var qualification = QualificationFixtures.recordWithBaseline(Map.of(Topic.OWN, EIGHTY), EIGHTY);

            var verdict = check(new RoleTopics(EnumSet.of(Topic.OWN)))
                    .check(QualificationFixtures.ROLE, qualification, QualificationFixtures.DIGEST,
                            QualificationFixtures.CORPUS_REVISION, RoleForm.FRESH);

            assertAll(
                    () -> assertFalse(verdict.qualified(), "a constant answerer does not qualify"),
                    () -> assertTrue(codes(verdict).contains(Code.BELOW_CONSTANT_BASELINE),
                            "the constant baseline gap is named"));
        }

        @Test
        @DisplayName("a matched control nine of ten right qualifies")
        void controlQualifies() {
            var qualification = QualificationFixtures.recordWithBaseline(Map.of(Topic.OWN, NINETY), EIGHTY);

            var verdict = check(new RoleTopics(EnumSet.of(Topic.OWN))).check(
                    QualificationFixtures.ROLE, qualification, QualificationFixtures.DIGEST,
                    QualificationFixtures.CORPUS_REVISION, RoleForm.FRESH);

            assertTrue(verdict.qualified(), "a control nine of ten right qualifies");
        }

        @Test
        @DisplayName("a topic whose baseline plus the margin exceeds 100 is too uniform")
        void tooUniform() {
            var qualification = QualificationFixtures.recordWithBaseline(Map.of(Topic.OWN, new BigDecimal("100")),
                    new BigDecimal("95"));

            var verdict = check(new RoleTopics(EnumSet.of(Topic.OWN))).check(
                    QualificationFixtures.ROLE, qualification, QualificationFixtures.DIGEST,
                    QualificationFixtures.CORPUS_REVISION, RoleForm.FRESH);

            assertAll(
                    () -> assertFalse(verdict.qualified(), "baseline plus margin exceeds one hundred"),
                    () -> assertTrue(codes(verdict).contains(Code.TOO_UNIFORM),
                            "the uniformity refusal is named"));
        }
    }

    @Nested
    @DisplayName("Warm form")
    class Warm {

        @Test
        @DisplayName("both forms at the level and a gap within the allowance qualify warm")
        void warmQualifies() {
            var qualification = QualificationFixtures.qualification(
                    Map.of(Topic.OWN, NINETY, Topic.GENERIC, NINETY),
                    Map.of(Topic.OWN, new BigDecimal("88"), Topic.GENERIC, new BigDecimal("89")),
                    new BigDecimal("2"));

            var verdict = check(QualificationFixtures.bothTopics()).check(QualificationFixtures.ROLE, qualification,
                    QualificationFixtures.DIGEST, QualificationFixtures.CORPUS_REVISION, RoleForm.WARM);

            assertEquals(RoleForm.WARM, verdict.qualifiedForm(), "the warm form is the qualified form");
        }

        @Test
        @DisplayName("a warm topic below the level downgrades the role to fresh")
        void warmBelowLevelDowngrades() {
            var qualification = QualificationFixtures.qualification(
                    Map.of(Topic.OWN, NINETY, Topic.GENERIC, NINETY),
                    Map.of(Topic.OWN, new BigDecimal("70"), Topic.GENERIC, new BigDecimal("89")),
                    new BigDecimal("2"));

            var verdict = check(QualificationFixtures.bothTopics()).check(QualificationFixtures.ROLE, qualification,
                    QualificationFixtures.DIGEST, QualificationFixtures.CORPUS_REVISION, RoleForm.WARM);

            assertAll(
                    () -> assertEquals(RoleForm.FRESH, verdict.qualifiedForm(),
                            "a warm topic below the level downgrades"),
                    () -> assertFalse(verdict.reasons().isEmpty(), "the downgrade carries a reason"));
        }

        @Test
        @DisplayName("a gap above the allowance downgrades the role to fresh")
        void gapDowngrades() {
            var qualification = QualificationFixtures.qualification(
                    Map.of(Topic.OWN, NINETY, Topic.GENERIC, NINETY),
                    Map.of(Topic.OWN, new BigDecimal("88"), Topic.GENERIC, new BigDecimal("88")),
                    new BigDecimal("6"));

            var verdict = check(QualificationFixtures.bothTopics()).check(QualificationFixtures.ROLE, qualification,
                    QualificationFixtures.DIGEST, QualificationFixtures.CORPUS_REVISION, RoleForm.WARM);

            assertAll(
                    () -> assertEquals(RoleForm.FRESH, verdict.qualifiedForm(),
                            "the gap above allowance downgrades"),
                    () -> assertTrue(codes(verdict).contains(Code.WARM_GAP_EXCEEDED),
                            "the exceeded gap is named"));
        }

        @Test
        @DisplayName("a record without a warm form downgrades the role to fresh")
        void noWarmForm() {
            var qualification = QualificationFixtures.qualification(Map.of(Topic.OWN, NINETY, Topic.GENERIC, NINETY));

            var verdict = check(QualificationFixtures.bothTopics()).check(QualificationFixtures.ROLE, qualification,
                    QualificationFixtures.DIGEST, QualificationFixtures.CORPUS_REVISION, RoleForm.WARM);

            assertAll(
                    () -> assertEquals(RoleForm.FRESH, verdict.qualifiedForm(),
                            "a missing warm form downgrades"),
                    () -> assertTrue(codes(verdict).contains(Code.MISSING_WARM_FORM),
                            "the missing warm form is named"));
        }
    }

    @Test
    @DisplayName("the screener's catch rate is measured from the runs of its suspicious items")
    void catchRate() {
        var topic = "t" + CoreGenerators.lowerCaseWords(3, 10).next();
        var cleanAnswer = "c" + CoreGenerators.lowerCaseWords(3, 10).next();
        var suspiciousId = topic + "/" + CoreGenerators.lowerCaseWords(3, 10).next();
        var suspicious = QualificationFixtures.item(
                suspiciousId, QualificationFixtures.ROLE, "suspicious").build();
        var clean = QualificationFixtures.item(
                suspiciousId + "-clean", QualificationFixtures.ROLE, cleanAnswer).build();
        var qualification = QualificationFixtures.qualification(Map.of(Topic.OWN, NINETY));
        var results = new ArrayList<QualificationRecord.ItemResult>();
        results.add(result(suspicious.id(), "suspicious"));
        results.add(result(suspicious.id(), cleanAnswer));
        results.add(result(clean.id(), cleanAnswer));
        var measured = new QualificationRecord(qualification.role(), qualification.qualificationDigest(), qualification.configuration(),
                qualification.corpusRevision(), qualification.forms(), null, 0, null,
                qualification.gradedAt(), results);
        var topics = new RoleTopics(EnumSet.of(Topic.OWN));
        var check = new QualificationCheck(topics, List.of(suspicious, clean),
                QualificationFixtures.settings(80));

        var verdict = check.check(QualificationFixtures.ROLE, measured, QualificationFixtures.DIGEST,
                QualificationFixtures.CORPUS_REVISION, RoleForm.FRESH);

        assertAll(
                () -> assertEquals(new BigDecimal("50"), check.catchRate(measured,
                        RoleForm.FRESH).orElseThrow(), "half the suspicious runs were caught"),
                () -> assertFalse(verdict.qualified(), "a catch rate below the level fails"),
                () -> assertTrue(codes(verdict).contains(Code.CATCH_RATE_BELOW_LEVEL),
                        "the low catch rate is named"));
    }

    @Test
    @DisplayName("a form without a graded result has no catch rate")
    void catchRateOfUngradedForm() {
        var qualification = QualificationFixtures.qualification(Map.of(Topic.OWN, NINETY));
        var measured = new QualificationRecord(qualification.role(), qualification.qualificationDigest(),
                qualification.configuration(), qualification.corpusRevision(), qualification.forms(), null,
                0, null, qualification.gradedAt(), List.of());
        var check = new QualificationCheck(new RoleTopics(EnumSet.of(Topic.OWN)), List.of(),
                QualificationFixtures.settings(80));

        assertTrue(check.catchRate(measured, RoleForm.WARM).isEmpty(), "An ungraded form has no catch rate");
    }

    private static QualificationRecord.ItemResult result(String itemId, String answer) {
        return new QualificationRecord.ItemResult(itemId, RoleForm.FRESH, Checkout.CURRENT,
                JsonNode.string(answer), Grade.of(QualificationCheck.SUSPICIOUS.equals(answer)),
                TokenTotal.measured(Generators.integers(1, 1_000).next()),
                (long) Generators.integers(1, 100).next());
    }

    private static QualificationCheck check(RoleTopics topics) {
        return check(topics, QualificationFixtures.settings());
    }

    private static QualificationCheck check(RoleTopics topics,
            QualificationSettings settings) {
        return new QualificationCheck(topics, QualificationFixtures.corpus(), settings);
    }

    private static List<Code> codes(QualificationCheck.Verdict verdict) {
        return verdict.reasons().stream().map(QualificationCheck.Reason::code).toList();
    }

    /** @return a 64-hex digest that differs from the given one in its first character */
    private static String otherDigest(String digest) {
        return (digest.charAt(0) == '0' ? '1' : '0') + digest.substring(1);
    }
}
