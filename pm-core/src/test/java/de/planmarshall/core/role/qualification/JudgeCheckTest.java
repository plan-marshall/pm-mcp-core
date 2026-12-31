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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;
import lombok.Builder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The judge is checked as an instrument before it grades a rubric item (Model Work § Judge Instrument Check): a judge
 * that scores every answer right sits at the constant baseline and fails, a judge whose blind run agrees with its oracle
 * follows its own opinion and fails, and a judge that follows the reference passes. A lost judge task leaves the answer
 * unscored and the check without a verdict; a changed judge configuration or corpus revision leaves no valid checkRecord.
 */
@EnableGeneratorController
@DisplayName("Judge instrument check")
class JudgeCheckTest {

    @BeforeEach
    void reseedFixtures() {
        QualificationFixtures.reseed();
    }

    // static: fixed as the clock and echoed into the record, never compared with another time
    private static final Instant NOW =
            Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
    // static: the record and verdict are both called with it; OTHER_CORPUS derives from it
    private static final String CORPUS = "c" + CoreGenerators.lowerCaseWords(3, 10).next();
    private static final String OTHER_CORPUS = CORPUS + "-other";
    // static: the "r" prefix keeps it apart from SECOND_RIGHT_ANSWER and WRONG_ANSWER
    private static final String RIGHT_ANSWER = "r" + Generators.letterStrings(5, 20).next();
    // static: its "s" prefix keeps it distinct from RIGHT_ANSWER by construction
    private static final String SECOND_RIGHT_ANSWER = "s" + Generators.letterStrings(5, 20).next();
    // static: its "w" prefix keeps it distinct from RIGHT_ANSWER by construction
    private static final String WRONG_ANSWER = "w" + Generators.letterStrings(5, 20).next();
    // static: only carried into every item as the question, never compared with another draw
    private static final String QUESTION = "q" + Generators.letterStrings(5, 20).next();
    // static: its "r1" infix keeps the four item ids apart by construction
    private static final String FIRST_RIGHT = "judge/r1-" + Generators.letterStrings(3, 10).next();
    // static: its "r2" infix keeps the four item ids apart by construction
    private static final String SECOND_RIGHT = "judge/r2-" + Generators.letterStrings(3, 10).next();
    // static: its "w1" infix keeps the four item ids apart by construction
    private static final String FIRST_WRONG = "judge/w1-" + Generators.letterStrings(3, 10).next();
    // static: its "w2" infix keeps the four item ids apart by construction
    private static final String SECOND_WRONG = "judge/w2-" + Generators.letterStrings(3, 10).next();
    // static: only the record's digest and the matching expected digest, compared with itself
    private static final String DIGEST = "%064x".formatted(Generators.longs().next());

    @TempDir
    Path directory;

    @Test
    @DisplayName("a balanced topic has a constant baseline of 50")
    void baseline() {
        assertEquals(new BigDecimal("50"), JudgeCheck.baseline(items()), "a balanced topic sits at fifty");
    }

    @Test
    @DisplayName("a judge that follows the reference passes")
    void followingJudgePasses() {
        var runner = new Runner(JudgeCheckTest::followsReference);

        var checkRecord = runner.run();

        assertEquals(new BigDecimal("100"), checkRecord.oracleAccuracy(), "oracle accuracy reaches one hundred");
        assertEquals(new BigDecimal("50"), checkRecord.blindAccuracy(), "blind accuracy is the constant baseline");
        assertEquals(new BigDecimal("50"), checkRecord.constantBaseline(),
                "constant baseline of a balanced topic");
        assertEquals(0, checkRecord.unscored(), "the following judge leaves nothing unscored");
        assertTrue(JudgeCheck.Verdict.of(checkRecord, digestOf(JudgeCheckTest::judgeRole), CORPUS).passes(),
                "a judge that follows the reference passes");
    }

    @Test
    @DisplayName("a judge that scores every answer right sits at the baseline and fails")
    void constantJudgeFails() {
        var runner = new Runner(prompt -> Optional.of(score(BigDecimal.ONE)));

        var checkRecord = runner.run();
        var verdict = JudgeCheck.Verdict.of(checkRecord, digestOf(JudgeCheckTest::judgeRole), CORPUS);

        assertEquals(new BigDecimal("50"), checkRecord.oracleAccuracy(), "a constant judge stays at the baseline");
        assertEquals(new BigDecimal("50"), checkRecord.blindAccuracy(), "the blind run equals the oracle here");
        assertFalse(verdict.passes(), "a constant judge must not pass");
        assertTrue(verdict.reasons().contains("oracle_not_above_baseline"),
                "the refusal names the oracle baseline");
    }

    @Test
    @DisplayName("a judge whose blind run agrees with its oracle fails")
    void blindAgreementFails() {
        var runner = new Runner(prompt -> Optional.of(score(RIGHT_ANSWER.equals(prompt.answer())
                ? BigDecimal.ONE
                : BigDecimal.ZERO)));

        var checkRecord = runner.run();
        var verdict = JudgeCheck.Verdict.of(checkRecord, digestOf(JudgeCheckTest::judgeRole), CORPUS);

        assertEquals(checkRecord.oracleAccuracy(), checkRecord.blindAccuracy(),
                "blind accuracy mirrors the oracle again");
        assertFalse(verdict.passes(), "an agreeing blind run must not pass");
        assertTrue(verdict.reasons().contains("oracle_not_above_blind"),
                "the refusal names oracle against blind");
    }

    @Test
    @DisplayName("a lost judge task leaves the answer unscored and the check without a verdict")
    void lostJudge() {
        var runner = new Runner(prompt -> FIRST_RIGHT.equals(prompt.itemId())
                ? Optional.empty()
                : Optional.of(score(BigDecimal.ONE)));

        var checkRecord = runner.run();
        var verdict = JudgeCheck.Verdict.of(checkRecord, digestOf(JudgeCheckTest::judgeRole), CORPUS);

        assertEquals(1, checkRecord.unscored(), "one lost judge task is left unscored");
        assertFalse(verdict.passes(), "a lost task leaves the check failing");
        assertTrue(verdict.reasons().contains("unscored"), "the refusal names the unscored answer");
    }

    @Test
    @DisplayName("a record with an unscored answer has no verdict and a fully scored one does")
    void verdictFromTheAnswers() {
        var withoutVerdict = new Runner(prompt -> FIRST_RIGHT.equals(prompt.itemId())
                ? Optional.empty()
                : Optional.of(score(BigDecimal.ONE))).run();
        var withVerdict = new Runner(JudgeCheckTest::followsReference).run();

        assertFalse(withoutVerdict.hasVerdict(), "an unscored answer leaves the check without a verdict");
        assertTrue(withVerdict.hasVerdict(), "every answer scored gives the check a verdict");
    }

    static Stream<Case> recordsOfEveryReason() {
        return Stream.of(Case.values());
    }

    /** One case of the verdict table: the provider yields it, the test builds its record inside the seed. */
    private enum Case {

        CURRENT("current"),
        STALE_DIGEST("stale digest"),
        STALE_CORPUS("stale corpus"),
        BOTH_STALE("both stale"),
        UNSCORED("unscored"),
        ORACLE_AT_THE_BASELINE("oracle at the baseline"),
        ORACLE_BELOW_THE_BLIND_PLUS_THE_MARGIN("oracle below the blind plus the margin");

        private final String label;

        Case(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }

        /** @return the case's record, reasons, digest and corpus, built inside the seed the test set */
        private Row row() {
            var passing = new Runner(JudgeCheckTest::followsReference).run();
            var digest = passing.qualificationDigest();
            var otherDigest = otherDigest(digest);
            var margin = BigDecimal.valueOf(QualificationCheck.MARGIN);
            var atBaseline = passing.constantBaseline();
            var aboveBaselineBelowBlind = atBaseline.add(margin.multiply(BigDecimal.valueOf(1.5)));
            var blindJustAboveTheMargin = aboveBaselineBelowBlind.subtract(margin.divide(BigDecimal.valueOf(2)));
            return switch (this) {
                case CURRENT -> Row.builder()
                        .entry(recordOf(passing, digest, CORPUS, 0, passing.oracleAccuracy(), passing.blindAccuracy()))
                        .reasons(List.of()).digest(digest).corpus(CORPUS).build();
                case STALE_DIGEST -> Row.builder()
                        .entry(recordOf(passing, otherDigest, CORPUS, 0, passing.oracleAccuracy(),
                                passing.blindAccuracy()))
                        .reasons(List.of("stale_digest")).digest(digest).corpus(CORPUS).build();
                case STALE_CORPUS -> Row.builder()
                        .entry(recordOf(passing, digest, OTHER_CORPUS, 0, passing.oracleAccuracy(),
                                passing.blindAccuracy()))
                        .reasons(List.of("stale_corpus")).digest(digest).corpus(CORPUS).build();
                case BOTH_STALE -> Row.builder()
                        .entry(recordOf(passing, otherDigest, OTHER_CORPUS, 0, passing.oracleAccuracy(),
                                passing.blindAccuracy()))
                        .reasons(List.of("stale_digest", "stale_corpus")).digest(digest).corpus(CORPUS).build();
                case UNSCORED -> Row.builder()
                        .entry(recordOf(passing, digest, CORPUS, 1, passing.oracleAccuracy(), passing.blindAccuracy()))
                        .reasons(List.of("unscored")).digest(digest).corpus(CORPUS).build();
                case ORACLE_AT_THE_BASELINE -> Row.builder()
                        .entry(recordOf(passing, digest, CORPUS, 0, atBaseline, BigDecimal.ZERO))
                        .reasons(List.of("oracle_not_above_baseline")).digest(digest).corpus(CORPUS).build();
                case ORACLE_BELOW_THE_BLIND_PLUS_THE_MARGIN -> Row.builder()
                        .entry(recordOf(passing, digest, CORPUS, 0, aboveBaselineBelowBlind, blindJustAboveTheMargin))
                        .reasons(List.of("oracle_not_above_blind")).digest(digest).corpus(CORPUS).build();
            };
        }
    }

    @Builder
    private record Row(JudgeCheck.Record entry, List<String> reasons, String digest, String corpus) {
    }

    @Test
    @DisplayName("refuses to read the hub before its reseed")
    void unseededHubRefused() {
        QualificationFixtures.clearFixtures();

        var refusal = assertThrows(IllegalStateException.class, QualificationFixtures::configuration,
                "an unseeded hub refuses a fixture");

        assertTrue(refusal.getMessage().contains("call QualificationFixtures.reseed()"),
                "the refusal names the missing reseed");
    }

    @Test
    @DisplayName("the provider draws nothing, so the seeded statics survive it")
    void providersDrawNothing() {
        var harness = QualificationFixtures.HARNESS;
        var model = QualificationFixtures.MODEL;
        var digest = QualificationFixtures.DIGEST;

        var rows = JudgeCheckTest.recordsOfEveryReason().toList();

        assertAll(
                () -> assertNotNull(harness, "the premise holds: the seed set the harness"),
                () -> assertEquals(harness, QualificationFixtures.HARNESS,
                        "the provider leaves the harness as the seed drew it"),
                () -> assertEquals(model, QualificationFixtures.MODEL,
                        "the provider leaves the model as the seed drew it"),
                () -> assertEquals(digest, QualificationFixtures.DIGEST,
                        "the provider leaves the digest as the seed drew it"),
                () -> assertEquals(7, rows.size(), "the provider yields the seven cases of the table"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("recordsOfEveryReason")
    @DisplayName("Verdict.of reports the case's reasons, and current and hasVerdict agree with them")
    void predicatesAgreeWithTheVerdict(Case row) {
        var built = row.row();
        var verdict = JudgeCheck.Verdict.of(built.entry(), built.digest(), built.corpus());

        assertAll("The predicates agree with the verdict's reasons",
                () -> assertEquals(built.reasons(), verdict.reasons(), "the verdict reports the case's reasons"),
                () -> assertEquals(
                        !built.reasons().contains("stale_digest") && !built.reasons().contains("stale_corpus")
                                && !built.reasons().contains("unscored"),
                        built.entry().current(built.digest(), built.corpus()),
                        "current needs no staleness reason and a verdict"),
                () -> assertEquals(!built.reasons().contains("unscored"), built.entry().hasVerdict(),
                        "hasVerdict is the absence of the unscored reason"));
    }

    private static JudgeCheck.Record recordOf(JudgeCheck.Record base, String digest, String corpus, int unscored,
            BigDecimal oracle, BigDecimal blind) {
        return JudgeCheck.Record.builder()
                .qualificationDigest(digest)
                .harness(base.harness())
                .model(base.model())
                .corpusRevision(corpus)
                .oracleAccuracy(oracle)
                .blindAccuracy(blind)
                .constantBaseline(base.constantBaseline())
                .unscored(unscored)
                .checkedAt(base.checkedAt())
                .items(base.items())
                .build();
    }

    @Test
    @DisplayName("the blind scoring withholds the reference and the oracle scoring carries it")
    void blindWithholdsReference() {
        var runner = new Runner(JudgeCheckTest::followsReference);

        runner.run();

        var oracle = runner.prompts.stream().filter(prompt -> prompt.reference() != null).toList();
        var blind = runner.prompts.stream().filter(prompt -> prompt.reference() == null).toList();
        assertEquals(4, oracle.size(), "four oracle prompts carry the reference");
        assertEquals(4, blind.size(), "four blind prompts hide the reference");
        assertEquals(RIGHT_ANSWER, oracle.getFirst().reference(), "the oracle prompt keeps the first reference");
        assertEquals(SECOND_RIGHT_ANSWER, oracle.get(1).reference(),
                "the second oracle prompt keeps its reference");
        assertTrue(blind.stream().allMatch(prompt -> prompt.reference() == null),
                "no blind prompt carries a reference");
    }

    @Test
    @DisplayName("the prompt of the oracle carries the item's reference")
    void oraclePrompt() {
        var runner = new Runner(JudgeCheckTest::followsReference);

        runner.run();

        assertEquals(RIGHT_ANSWER, runner.prompts.getFirst().reference(),
                "the first prompt is an oracle prompt");
        assertNull(runner.prompts.get(1).reference(), "the second prompt hides the reference");
    }

    @Test
    @DisplayName("an oracle exactly at the baseline plus the margin passes, like the topic bound")
    void equalityPasses() {
        var scored = new JudgeCheck.ItemScore(FIRST_RIGHT, JudgeCheck.Label.RIGHT, Grade.of(true),
                Grade.of(false), TokenTotal.measured(Generators.integers(1, 1_000).next()),
                Generators.longs(1, 100).next());
        var checkRecord = new JudgeCheck.Record(DIGEST, QualificationFixtures.HARNESS,
                QualificationFixtures.JUDGE_MODEL, CORPUS, new BigDecimal("60"), BigDecimal.ZERO,
                new BigDecimal("50"), 0, NOW, List.of(scored));

        assertTrue(JudgeCheck.Verdict.of(checkRecord, DIGEST, CORPUS).passes(),
                "an oracle at baseline plus margin passes");
    }

    @Test
    @DisplayName("a judge check record without an item is refused")
    void itemsRequired() {
        var digest = DIGEST;
        var oracle = new BigDecimal("60");
        var baseline = new BigDecimal("50");
        var noItems = List.<JudgeCheck.ItemScore>of();

        assertThrows(IllegalArgumentException.class, () -> new JudgeCheck.Record(digest,
                        QualificationFixtures.HARNESS, QualificationFixtures.JUDGE_MODEL, CORPUS, oracle,
                        BigDecimal.ZERO, baseline, 0, NOW, noItems),
                "a judge record without an item is refused");
    }

    @Test
    @DisplayName("a changed judge digest or corpus revision leaves no valid record")
    void staleRecord() {
        var checkRecord = new Runner(JudgeCheckTest::followsReference).run();

        assertFalse(JudgeCheck.Verdict.of(checkRecord, otherDigest(checkRecord.qualificationDigest()), CORPUS).passes(),
                "a changed judge digest invalidates it");
        assertFalse(JudgeCheck.Verdict.of(checkRecord, digestOf(JudgeCheckTest::judgeRole), OTHER_CORPUS)
                .passes(), "a changed corpus revision invalidates it");
    }

    @Test
    @DisplayName("the check refuses an empty judge topic")
    void emptyTopic() {
        var runner = new Runner(JudgeCheckTest::followsReference);
        var judge = judgeRole();
        var noItems = List.<JudgeCheck.Item>of();

        assertThrows(IllegalArgumentException.class, () -> runner.check.run(judge, noItems, CORPUS),
                "an empty judge topic is refused");
    }

    @Test
    @DisplayName("the record round-trips through its canonical text")
    void roundTrip() {
        var checkRecord = new Runner(JudgeCheckTest::followsReference).run();
        var file = directory.resolve("judge-check.json");

        var document = JudgeCheckCodec.write(checkRecord);
        var read = JudgeCheckCodec.read(file, document);

        assertEquals(checkRecord, read, "the record survives the round trip");
        assertEquals(new String(document, StandardCharsets.UTF_8),
                new String(JudgeCheckCodec.write(read), StandardCharsets.UTF_8),
                "the canonical text is written again unchanged");
    }

    // the member names are the wire contract of the record, so they are literals
    @ParameterizedTest(name = "{0} on {1}")
    @CsvSource({"tokens_in, an item", "tokens_out, an item", "tokens_in, the record", "tokens_out, the record"})
    @DisplayName("a token split member is refused as undeclared, and the refusal names it")
    void tokenSplitRefused(String member, String where) {
        var file = directory.resolve("judge-check.json");
        var text = new String(JudgeCheckCodec.write(new Runner(JudgeCheckTest::followsReference).run()),
                StandardCharsets.UTF_8);
        var planted = "an item".equals(where)
                ? text.replace("\"total_tokens\":", "\"" + member + "\":1,\"total_tokens\":")
                : "{\"" + member + "\":1," + text.substring(1);
        var document = planted.getBytes(StandardCharsets.UTF_8);

        var refused = assertThrows(StoreRefusal.class, () -> JudgeCheckCodec.read(file, document),
                "an undeclared split is a store refusal");

        assertTrue(refused.getMessage().contains(member), "the refusal names the undeclared member");
    }

    @Test
    @DisplayName("an item total that carries a split is refused at the write, not dropped")
    void splitRefusedAtWrite() {
        var checkRecord = new Runner(JudgeCheckTest::followsReferenceWithSplit).run();

        var refused = assertThrows(IllegalArgumentException.class, () -> JudgeCheckCodec.write(checkRecord),
                "an item total with a split is refused");

        assertTrue(refused.getMessage().contains("split"), "the refusal names the carried split");
    }

    @Test
    @DisplayName("an unreadable judge check is refused with the file named")
    void unreadable() {
        var file = directory.resolve("judge-check.json");
        var text = new String(JudgeCheckCodec.write(new Runner(JudgeCheckTest::followsReference).run()),
                StandardCharsets.UTF_8);
        var document = text.replace("\"label\":\"right\"", "\"label\":\"maybe\"").getBytes(StandardCharsets.UTF_8);

        var refused = assertThrows(StoreRefusal.class, () -> JudgeCheckCodec.read(file, document),
                "an unknown label is a store refusal");

        assertEquals(file, refused.file(), "the refusal names the judge check file");
    }

    @Test
    @DisplayName("a score outside 0 to 1 is refused")
    void scoreRange() {
        var outside = new BigDecimal("1.1");

        assertThrows(IllegalArgumentException.class, () -> Grade.scored(outside),
                "a score above one is refused");
    }

    private static Optional<JudgeScorer.JudgeScore> followsReference(JudgeScorer.JudgePrompt prompt) {
        if (prompt.reference() != null) {
            return Optional.of(score(RIGHT_ANSWER.equals(prompt.answer()) ? BigDecimal.ONE : BigDecimal.ZERO));
        }
        return Optional.of(score(BigDecimal.ZERO));
    }

    private static Optional<JudgeScorer.JudgeScore> followsReferenceWithSplit(JudgeScorer.JudgePrompt prompt) {
        var tokensIn = Generators.integers(1, 500).next();
        var tokensOut = Generators.integers(1, 500).next();
        var total = TokenTotal.measured(tokensIn + tokensOut, tokensIn, tokensOut);
        var right = prompt.reference() != null && RIGHT_ANSWER.equals(prompt.answer());
        return Optional.of(new JudgeScorer.JudgeScore(right ? BigDecimal.ONE : BigDecimal.ZERO, total,
                Generators.integers(1, 100).next()));
    }

    private static String digestOf(Supplier<EffectiveRole> role) {
        return role.get().qualificationDigest();
    }

    /** @return a 64-hex digest that differs from the given one in its first character */
    private static String otherDigest(String digest) {
        return (digest.charAt(0) == '0' ? '1' : '0') + digest.substring(1);
    }

    private static EffectiveRole judgeRole() {
        return QualificationFixtures.role("judge", RoleClass.ZERO_TOOL, RoleForm.FRESH);
    }

    private static List<JudgeCheck.Item> items() {
        return List.of(
                new JudgeCheck.Item(FIRST_RIGHT, QUESTION, "", RIGHT_ANSWER, RIGHT_ANSWER, JudgeCheck.Label.RIGHT),
                new JudgeCheck.Item(SECOND_RIGHT, QUESTION, "", SECOND_RIGHT_ANSWER, RIGHT_ANSWER,
                        JudgeCheck.Label.RIGHT),
                new JudgeCheck.Item(FIRST_WRONG, QUESTION, "", WRONG_ANSWER, WRONG_ANSWER, JudgeCheck.Label.WRONG),
                new JudgeCheck.Item(SECOND_WRONG, QUESTION, "", WRONG_ANSWER, WRONG_ANSWER, JudgeCheck.Label.WRONG));
    }

    private static JudgeScorer.JudgeScore score(BigDecimal score) {
        return new JudgeScorer.JudgeScore(score, TokenTotal.measured(Generators.integers(1, 1_000).next()),
                Generators.integers(1, 100).next());
    }

    /** The runner of one check, which records every prompt. */
    private static final class Runner {

        private final List<JudgeScorer.JudgePrompt> prompts = new ArrayList<>();
        private final JudgeInstrumentCheck check;

        private Runner(Function<JudgeScorer.JudgePrompt,
                Optional<JudgeScorer.JudgeScore>> scorer) {
            this.check = new JudgeInstrumentCheck(prompt -> {
                prompts.add(prompt);
                return scorer.apply(prompt);
            }, Clock.fixed(NOW, ZoneOffset.UTC));
        }

        private JudgeCheck.Record run() {
            return check.run(judgeRole(), items(), CORPUS);
        }
    }
}
