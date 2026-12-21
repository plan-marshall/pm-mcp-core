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
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * A qualification record has exactly one wire shape (Store Schemas § Role Qualification Record): every member is
 * written, an ungraded score and an unmeasured token count keep their marks, an object answer survives, and whatever
 * does not parse is a refusal naming the file, never an empty record.
 */
@EnableGeneratorController
@DisplayName("Qualification record codec")
class QualificationRecordCodecTest {

    @BeforeEach
    void reseedFixtures() {
        QualificationFixtures.reseed();
    }

    // static: only written into and read back from the same record, never compared across draws
    private static final String DIGEST = "%064x".formatted(Generators.longs().next());
    // static: only written into and read back from the same record, never compared across draws
    private static final String CORPUS_REVISION = "corpus-" + Generators.integers(1, 99).next();

    @TempDir
    Path directory;

    @Test
    @DisplayName("the configuration carries the profile digest and keeps it on rewrite")
    void profileDigest() {
        var entry = fullRecord();
        var document = QualificationRecordCodec.write(entry);
        var read = QualificationRecordCodec.read(directory.resolve("review-code.json"), document);

        assertAll(
                () -> assertTrue(new String(document, StandardCharsets.UTF_8)
                        .contains("\"profile_digest\":\"" + QualificationFixtures.PROFILE_DIGEST + "\""),
                        "the record writes the graded profile digest"),
                () -> assertTrue(new String(QualificationRecordCodec.write(read), StandardCharsets.UTF_8)
                        .contains("\"profile_digest\":\"" + QualificationFixtures.PROFILE_DIGEST + "\""),
                        "the profile digest survives the round trip"));
    }

    @Test
    @DisplayName("a record without the profile digest is refused, naming the member")
    void profileDigestRequired() {
        var file = directory.resolve("record.json");
        var document = text()
                .replace("\"profile_digest\":\"" + QualificationFixtures.PROFILE_DIGEST + "\",", "")
                .getBytes(StandardCharsets.UTF_8);

        var refused = assertThrows(StoreRefusal.class, () -> QualificationRecordCodec.read(file, document),
                "a record without the profile digest is refused");

        assertAll(
                () -> assertFalse(new String(document, StandardCharsets.UTF_8).contains("\"profile_digest\""),
                        "the document holds no profile digest"),
                () -> assertTrue(refused.getMessage().contains("profile_digest"),
                        "the refusal names the profile digest"));
    }

    @Test
    @DisplayName("a record round-trips through its canonical text")
    void roundTrip() {
        var entry = fullRecord();

        var document = QualificationRecordCodec.write(entry);
        var read = QualificationRecordCodec.read(directory.resolve("review-code.json"), document);

        assertAll(
                () -> assertEquals(entry, read, "the record survives the round trip"),
                () -> assertEquals(new String(document, StandardCharsets.UTF_8),
                        new String(QualificationRecordCodec.write(read), StandardCharsets.UTF_8),
                        "the canonical text is stable on rewrite"));
    }

    // The value 'failed' is the wire contract the record no longer admits, so the document is a literal
    @Test
    @DisplayName("a stored record marked judge_check 'failed' is refused, naming the member and the value")
    void failedJudgeCheckIsRefused() {
        var file = directory.resolve("record.json");
        var document = text().replace("\"judge_check\":\"passed\"", "\"judge_check\":\"failed\"")
                .getBytes(StandardCharsets.UTF_8);

        var refused = assertThrows(StoreRefusal.class, () -> QualificationRecordCodec.read(file, document),
                "a record marked with a failed check is refused whole");

        assertAll(
                () -> assertEquals(file, refused.file(), "the refusal names the record file"),
                () -> assertTrue(refused.getMessage().contains("judge_check"), "the refusal names the member"),
                () -> assertTrue(refused.getMessage().contains("undeclared value 'failed'"),
                        "the refusal names the undeclared value"));
    }

    @Test
    @DisplayName("a topic below the compiled item count is marked thin and one at it is not")
    void thinMark() {
        var below = recordWithTopicItems(QualificationRecord.TopicResult.THIN_LIMIT - 1);
        var at = recordWithTopicItems(QualificationRecord.TopicResult.THIN_LIMIT);
        var belowText = new String(QualificationRecordCodec.write(below), StandardCharsets.UTF_8);
        var atText = new String(QualificationRecordCodec.write(at), StandardCharsets.UTF_8);

        assertAll(
                () -> assertEquals(19, QualificationRecord.TopicResult.THIN_LIMIT - 1,
                        "the compiled limit is twenty"),
                () -> assertTrue(belowText.contains("\"thin\":true"), "the thinner topic is marked"),
                () -> assertTrue(atText.contains("\"thin\":false"), "the topic at the limit is not marked"),
                () -> assertTrue(below.topic(Topic.OWN).orElseThrow().thin(),
                        "the record answers the mark from the count"),
                () -> assertEquals(below,
                        QualificationRecordCodec.read(directory.resolve("thin.json"),
                                QualificationRecordCodec.write(below)),
                        "the marked topic round-trips"));
    }

    @Test
    @DisplayName("a record without a judge check round-trips without the member")
    void judgeCheckAbsent() {
        var entry = recordWithTopicItems(QualificationRecord.TopicResult.THIN_LIMIT);
        var document = QualificationRecordCodec.write(entry);
        var read = QualificationRecordCodec.read(directory.resolve("judge.json"), document);

        assertAll(
                () -> assertNull(entry.judgeCheck(), "the fixture carries no judge check"),
                () -> assertFalse(new String(document, StandardCharsets.UTF_8).contains("\"judge_check\""),
                        "the absent member is not written"),
                () -> assertEquals(entry, read, "the record survives the round trip"));
    }

    @Test
    @DisplayName("the document holds every required member and the canonical text has one form")
    void canonicalText() {
        var text = new String(QualificationRecordCodec.write(fullRecord()), StandardCharsets.UTF_8);

        assertAll(
                () -> assertTrue(text.startsWith("{\"configuration\":"), "the configuration member comes first"),
                () -> assertTrue(text.contains("\"format_version\":1"), "the format version is written as one"),
                () -> assertTrue(text.contains("\"score\":\"ungraded\""), "the ungraded score keeps its mark"),
                () -> assertTrue(text.contains("\"total_tokens\":\"unmeasured\""),
                        "the unmeasured total keeps its mark"),
                () -> assertTrue(text.contains("\"total_tokens\":4000"), "the measured total is written"),
                () -> assertFalse(text.contains("\"tokens_in\""), "no form or item writes an input split"),
                () -> assertFalse(text.contains("\"tokens_out\""), "no form or item writes an output split"),
                () -> assertTrue(text.contains("\"answer\":{\"detail\":\"a defect\"}"),
                        "an object answer keeps its members"),
                () -> assertFalse(text.contains("\"missed_sources\""),
                        "a record names no missed source"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unreadableDocuments")
    @DisplayName("an unreadable document is refused with the file named")
    void unreadable(Unreadable row) {
        var file = directory.resolve("review-code.json");
        var bytes = row.document().getBytes(StandardCharsets.UTF_8);

        var refused = assertThrows(StoreRefusal.class,
                () -> QualificationRecordCodec.read(file, bytes), "a record outside the one shape is refused");

        assertEquals(file, refused.file(), "the refusal names the record file");
    }

    /** @return each invalid document as a discriminator; the documents are the wire contract, the fixture is drawn */
    static Stream<Unreadable> unreadableDocuments() {
        return Stream.of(Unreadable.values());
    }

    /** One unreadable document: the provider yields it, the test writes the document inside the seed. */
    private enum Unreadable {

        NO_MEMBERS("no members"),
        ANOTHER_VERSION("another version"),
        CONTENT_AFTER("content after"),
        A_STRING_AGREEMENT("a string agreement"),
        ANOTHER_SCORE_WORD("another score word"),
        ZERO_TOKENS("zero tokens"),
        ANOTHER_FORM("another form"),
        ANOTHER_CHECKOUT("another checkout"),
        A_THIN_MARK_THAT_CONTRADICTS_THE_COUNT("a thin mark that contradicts the count"),
        ANOTHER_JUDGE_CHECK_RESULT("another judge check result");

        private final String label;

        Unreadable(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }

        /** @return the document, written from the fixture inside the seed the test's {@code @BeforeEach} set */
        private String document() {
            return switch (this) {
                // the format_version literals are the wire contract of the codec
                case NO_MEMBERS -> "{\"format_version\":1}";
                case ANOTHER_VERSION -> "{\"format_version\":2}";
                case CONTENT_AFTER -> text() + "{}";
                case A_STRING_AGREEMENT -> text().replace("\"agreement\":90", "\"agreement\":\"90\"");
                case ANOTHER_SCORE_WORD -> text().replace("\"score\":\"ungraded\"", "\"score\":\"lost\"");
                case ZERO_TOKENS -> text().replace("\"total_tokens\":\"unmeasured\"", "\"total_tokens\":0");
                case ANOTHER_FORM -> text().replace("\"form\":\"fresh\"", "\"form\":\"lukewarm\"");
                case ANOTHER_CHECKOUT -> text().replace("\"checkout\":\"current\"", "\"checkout\":\"elsewhere\"");
                case A_THIN_MARK_THAT_CONTRADICTS_THE_COUNT ->
                    text().replace("\"thin\":true", "\"thin\":false");
                case ANOTHER_JUDGE_CHECK_RESULT ->
                    text().replace("\"judge_check\":\"passed\"", "\"judge_check\":\"unknown\"");
            };
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("undeclaredMembers")
    @DisplayName("an undeclared member is refused and the refusal names it")
    void undeclaredMember(Undeclared row) {
        var file = directory.resolve("review-code.json");
        var bytes = row.document().getBytes(StandardCharsets.UTF_8);

        var refused = assertThrows(StoreRefusal.class,
                () -> QualificationRecordCodec.read(file, bytes), "a record with an undeclared member is refused");

        assertAll(
                () -> assertEquals(file, refused.file(), "the refusal names the record file"),
                () -> assertTrue(refused.getMessage().contains(row.member),
                        "the refusal names the undeclared member"));
    }

    /**
     * @return each planted undeclared member as a discriminator; the member names are the wire contract, so they are
     *         literals
     */
    static Stream<Undeclared> undeclaredMembers() {
        return Stream.of(Undeclared.values());
    }

    /** One planted undeclared member: the provider yields it, the test writes the document inside the seed. */
    private enum Undeclared {

        A_RECORD_MEMBER("a record member", "role_"),
        TOKENS_IN_ON_A_FORM("tokens_in on a form", "tokens_in"),
        TOKENS_OUT_ON_A_FORM("tokens_out on a form", "tokens_out"),
        TOKENS_IN_ON_AN_ITEM("tokens_in on an item", "tokens_in"),
        TOKENS_OUT_ON_AN_ITEM("tokens_out on an item", "tokens_out");

        private final String label;
        private final String member;

        Undeclared(String label, String member) {
            this.label = label;
            this.member = member;
        }

        @Override
        public String toString() {
            return label;
        }

        /** @return the document, written from the fixture inside the seed the test's {@code @BeforeEach} set */
        private String document() {
            return switch (this) {
                case A_RECORD_MEMBER -> text().replace("\"role\"", "\"role_\"");
                case TOKENS_IN_ON_A_FORM ->
                    text().replace("\"total_tokens\":4000", "\"total_tokens\":4000,\"tokens_in\":3000");
                case TOKENS_OUT_ON_A_FORM ->
                    text().replace("\"total_tokens\":4000", "\"total_tokens\":4000,\"tokens_out\":1000");
                case TOKENS_IN_ON_AN_ITEM ->
                    text().replace("\"total_tokens\":1200", "\"total_tokens\":1200,\"tokens_in\":900");
                case TOKENS_OUT_ON_AN_ITEM ->
                    text().replace("\"total_tokens\":1200", "\"total_tokens\":1200,\"tokens_out\":300");
            };
        }
    }

    @Test
    @DisplayName("the providers draw nothing, so the seeded statics survive them")
    void providersDrawNothing() {
        var harness = QualificationFixtures.HARNESS;
        var digest = QualificationFixtures.DIGEST;

        var unreadable = QualificationRecordCodecTest.unreadableDocuments().toList();
        var undeclared = QualificationRecordCodecTest.undeclaredMembers().toList();

        assertAll(
                () -> assertNotNull(harness, "the premise holds: the seed set the harness"),
                () -> assertEquals(harness, QualificationFixtures.HARNESS,
                        "the providers leave the harness as the seed drew it"),
                () -> assertEquals(digest, QualificationFixtures.DIGEST,
                        "the providers leave the digest as the seed drew it"),
                () -> assertEquals(10, unreadable.size(), "the unreadable provider yields ten documents"),
                () -> assertEquals(5, undeclared.size(), "the undeclared provider yields five rows"));
    }

    @Test
    @DisplayName("a form total that carries a split is refused at the write, not dropped")
    void formSplitRefusedAtWrite() {
        var base = recordWithTopicItems(QualificationRecord.TopicResult.THIN_LIMIT);
        var fresh = base.forms().get(RoleForm.FRESH);
        var split = new QualificationRecord.FormResult(fresh.topics(), fresh.items(),
                TokenTotal.measured(1_000, 700, 300), fresh.durationMs());
        var entry = new QualificationRecord(base.role(), base.qualificationDigest(), base.configuration(),
                base.corpusRevision(), Map.of(RoleForm.FRESH, split), null, 0, null,
                base.gradedAt(), List.of());

        var refused = assertThrows(IllegalArgumentException.class, () -> QualificationRecordCodec.write(entry),
                "a form total with a split is refused");

        assertTrue(refused.getMessage().contains("split"), "the refusal names the carried split");
    }

    @Test
    @DisplayName("an item total that carries a split is refused at the write, not dropped")
    void itemSplitRefusedAtWrite() {
        var base = fullRecord();
        var first = base.items().getFirst();
        var split = new QualificationRecord.ItemResult(first.itemId(), first.form(), first.checkout(),
                first.answer(), first.score(), TokenTotal.measured(1_200, 900, 300), first.durationMs());
        var items = List.of(split, base.items().get(1));
        var entry = new QualificationRecord(base.role(), base.qualificationDigest(), base.configuration(),
                base.corpusRevision(), base.forms(), base.warmFreshGap(), base.ungraded(),
                base.judgeCheck(), base.gradedAt(), items);

        var refused = assertThrows(IllegalArgumentException.class, () -> QualificationRecordCodec.write(entry),
                "an item total with a split is refused");

        assertTrue(refused.getMessage().contains("split"), "the refusal names the carried split");
    }

    @Test
    @DisplayName("a record without the fresh form is refused at construction")
    void freshRequired() {
        assertRefused(() -> new QualificationRecord(
                QualificationFixtures.ROLE, DIGEST, QualificationFixtures.configuration(), CORPUS_REVISION, Map.of(), null, 0, null, QualificationFixtures.GRADED_AT, List.of()));
    }

    @Test
    @DisplayName("a gap without both forms is refused at construction")
    void gapNeedsBothForms() {
        var fresh = QualificationFixtures.form(Map.of(Topic.OWN, new BigDecimal("90")), 10);
        assertRefused(() -> new QualificationRecord(
                QualificationFixtures.ROLE, DIGEST, QualificationFixtures.configuration(), CORPUS_REVISION, Map.of(RoleForm.FRESH, fresh), BigDecimal.ONE, 0, null,
                QualificationFixtures.GRADED_AT, List.of()));
    }

    private static void assertRefused(Executable executable) {
        assertThrows(IllegalArgumentException.class, executable, "the record construction is refused");
    }

    @Test
    @DisplayName("the ungraded count is the number of ungraded items, never a separate claim")
    void ungradedCountDerived() {
        var graded = QualificationFixtures.recordWithBaseline(Map.of(Topic.OWN, new BigDecimal("90")),
                new BigDecimal("10"));

        assertRefused(() -> new QualificationRecord(graded.role(),
                graded.qualificationDigest(), graded.configuration(), graded.corpusRevision(), graded.forms(), null, 1, null, graded.gradedAt(), List.of()));
    }

    @Test
    @DisplayName("the token split is a measured pair that sums to the total")
    void tokenSplitMustSum() {
        var total = TokenTotal.measured(120, 100, 20);

        assertAll(() -> assertTrue(total.measured(), "the token total is measured"),
                () -> assertEquals(OptionalLong.of(100), total.splitIn(), "the input split is one hundred"),
                () -> assertEquals(OptionalLong.of(20), total.splitOut(), "the output split is twenty"),
                () -> assertEquals(TokenTotal.measured(240, 200, 40), total.plus(total),
                        "adding the total doubles both splits"));
        assertRefused(() -> TokenTotal.measured(120, 100, 10));
        assertRefused(() -> new TokenTotal(120L, 100L, null));
        assertRefused(() -> new TokenTotal(null, 1L, 0L));
    }

    private static String text() {
        return new String(QualificationRecordCodec.write(fullRecord()), StandardCharsets.UTF_8);
    }

    /**
     * @param items the graded items of the one topic
     * @return a fresh-only record measured on a single own topic with that count
     */
    private static QualificationRecord recordWithTopicItems(int items) {
        var topic = new QualificationRecord.TopicResult(new BigDecimal("90"), new BigDecimal("10"), items);
        var form = new QualificationRecord.FormResult(Map.of(Topic.OWN, topic), items,
                TokenTotal.measured(1_000), 100);
        return new QualificationRecord(QualificationFixtures.ROLE, DIGEST, QualificationFixtures.configuration(),
                CORPUS_REVISION, Map.of(RoleForm.FRESH, form), null, 0, null,
                QualificationFixtures.GRADED_AT, List.of());
    }

    private static QualificationRecord fullRecord() {
        var itemId = "t" + CoreGenerators.lowerCaseWords(3, 10).next() + "/clean-plan";
        var itemAnswer = Generators.letterStrings(3, 10).next();
        var fresh = new QualificationRecord.FormResult(
                Map.of(
                        Topic.OWN, new QualificationRecord.TopicResult(new BigDecimal("90"),
                                new BigDecimal("80"), 10),
                        Topic.GENERIC, new QualificationRecord.TopicResult(new BigDecimal("83.33"),
                                new BigDecimal("70"), 12)),
                22, TokenTotal.measured(4_000), 1_000);
        var warm = new QualificationRecord.FormResult(
                Map.of(
                        Topic.OWN, new QualificationRecord.TopicResult(new BigDecimal("85"),
                                new BigDecimal("80"), 10),
                        Topic.GENERIC, new QualificationRecord.TopicResult(new BigDecimal("80"),
                                new BigDecimal("70"), 12)),
                22, TokenTotal.unmeasured(), 2_000);
        var items = List.of(
                new QualificationRecord.ItemResult(itemId, RoleForm.FRESH, Checkout.CURRENT,
                        JsonNode.string(itemAnswer), Grade.of(true), TokenTotal.measured(1_200), 500L),
                new QualificationRecord.ItemResult(itemId, RoleForm.WARM, Checkout.ITEM_COMMIT,
                        JsonNode.object(Map.of("detail", JsonNode.string("a defect"))), Grade.ungraded(),
                        TokenTotal.unmeasured(), null));
        return new QualificationRecord(QualificationFixtures.ROLE, DIGEST, QualificationFixtures.configuration(),
                CORPUS_REVISION,
                Map.of(RoleForm.FRESH, fresh, RoleForm.WARM, warm), new BigDecimal("5"), 1,
                QualificationRecord.JudgeCheckResult.PASSED, QualificationFixtures.GRADED_AT, items);
    }

    @Test
    @DisplayName("a record with a kit-item topic result is read and written")
    void kitItemTopicRoundTrips() {
        var ownAgreement = BigDecimal.valueOf(Generators.integers(0, 100).next());
        var kitAgreement = BigDecimal.valueOf(Generators.integers(0, 100).next());
        var baseline = BigDecimal.valueOf(Generators.integers(0, 100).next());
        var items = Generators.integers(1, 100).next();
        var totalTokens = Generators.integers(1_000, 10_000).next();
        var durationMs = Generators.integers(1, 1_000).next();
        var fresh = new QualificationRecord.FormResult(
                Map.of(Topic.OWN, new QualificationRecord.TopicResult(ownAgreement, baseline, items),
                        Topic.KIT_ITEM, new QualificationRecord.TopicResult(kitAgreement, baseline, items)),
                items, TokenTotal.measured(totalTokens), durationMs);
        var entry = new QualificationRecord(QualificationFixtures.ROLE, DIGEST,
                QualificationFixtures.configuration(), CORPUS_REVISION,
                Map.of(RoleForm.FRESH, fresh), null, 0, null, QualificationFixtures.GRADED_AT, List.of());

        var document = QualificationRecordCodec.write(entry);
        var read = QualificationRecordCodec.read(directory.resolve("kit-item.json"), document);
        var text = new String(document, StandardCharsets.UTF_8);

        assertAll(
                () -> assertEquals(entry, read, "the kit-item topic survives the round trip"),
                () -> assertTrue(text.contains("\"kit-item\":{\"agreement\":" + kitAgreement.toPlainString()),
                        "the written record carries the kit-item topic"),
                () -> assertTrue(text.contains("\"format_version\":1"),
                        "the record keeps format version one"));
    }

    @Test
    @DisplayName("a topic name outside the three is still refused")
    void unknownTopicIsRefused() {
        var file = directory.resolve("review-code.json");
        var document = text().replace("\"own\"", "\"elsewhere\"").getBytes(StandardCharsets.UTF_8);

        var refused = assertThrows(StoreRefusal.class, () -> QualificationRecordCodec.read(file, document),
                "a topic outside the closed set is refused");

        assertAll(
                () -> assertEquals(file, refused.file(), "the refusal names the record file"),
                () -> assertTrue(refused.getMessage().contains("elsewhere"),
                        "the refusal names the unknown topic"));
    }

    @Test
    @DisplayName("the record's topic accessor finds the fresh topic result")
    void topicAccessor() {
        var entry = fullRecord();

        assertEquals(new BigDecimal("90"), entry.topic(Topic.OWN).orElseThrow().agreement(),
                "the own topic agreement is ninety");
        assertEquals(2, entry.offered(), "the record counts two offered items");
    }
}
