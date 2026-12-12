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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.store.DecisionPart.DecisionKind;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * A decision calibration record has exactly one wire shape (Store Schemas § Decision Calibration Record): every member is
 * written, the token split is written as the pair it is or as {@code unmeasured} at each part, and whatever does not
 * parse is a refusal naming the file, never an empty record. The members, the marks and the bounds are the record's wire
 * contract, so the documents of this test are their literals.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Decision calibration record codec")
class DecisionCalibrationRecordCodecTest {

    private static final String DIGEST = "%064x".formatted(Generators.longs().next());

    @TempDir
    Path directory;

    @Test
    @DisplayName("a record round-trips through its canonical text")
    void roundTrip() {
        var entry = sample();

        var document = DecisionCalibrationRecordCodec.write(entry);
        var read = DecisionCalibrationRecordCodec.read(directory.resolve("record.json"), document);

        assertAll(
                () -> assertEquals(entry, read, "the record survives the round trip"),
                () -> assertEquals(new String(document, UTF_8),
                        new String(DecisionCalibrationRecordCodec.write(read), UTF_8),
                        "the canonical text is stable on rewrite"));
    }

    @Test
    @DisplayName("a generated record round-trips through its canonical text")
    void generatedRoundTrip() {
        var entry = CoreGenerators.decisionCalibrationRecords().next();

        var read = DecisionCalibrationRecordCodec.read(directory.resolve("generated.json"),
                DecisionCalibrationRecordCodec.write(entry));

        assertEquals(entry, read, "the generated record survives the round trip");
    }

    @Test
    @DisplayName("a share with another scale is normalized and round-trips")
    void shareScaleNormalized() {
        var entry = withShares(sample(), new BigDecimal("50.00"), new BigDecimal("25.50"),
                new BigDecimal("60.00"));

        var read = DecisionCalibrationRecordCodec.read(directory.resolve("shares.json"),
                DecisionCalibrationRecordCodec.write(entry));

        assertAll(
                () -> assertEquals(new BigDecimal("50"), entry.autoShare(), "the share is normalized"),
                () -> assertEquals(entry, read, "the normalized record round-trips"));
    }

    @Test
    @DisplayName("a measured split is written as a pair and an unmeasured one keeps its mark")
    void tokenSplitForms() {
        var text = text();

        assertAll(
                () -> assertTrue(text.contains("\"total_tokens\":120"), "the measured total is written"),
                () -> assertTrue(text.contains("\"tokens_in\":100"), "the input split is written"),
                () -> assertTrue(text.contains("\"tokens_out\":20"), "the output split is written"),
                () -> assertTrue(text.contains("\"total_tokens\":\"unmeasured\""),
                        "the unmeasured total keeps its mark"),
                () -> assertTrue(text.contains("\"tokens_in\":\"unmeasured\""),
                        "the unmeasured input split keeps its mark"),
                () -> assertTrue(text.contains("\"tokens_out\":\"unmeasured\""),
                        "the unmeasured output split keeps its mark"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusals")
    @DisplayName("a document outside the one shape is refused with the file named")
    void refused(Refusal row) {
        var file = directory.resolve("record.json");

        var refused = assertThrows(StoreRefusal.class,
                () -> DecisionCalibrationRecordCodec.read(file, row.document().getBytes(UTF_8)),
                "a document outside the one shape is refused");

        assertAll(
                () -> assertEquals(file, refused.file(), "the refusal names the record file"),
                () -> assertTrue(refused.getMessage().contains(row.member),
                        "the refusal names the refused member"));
    }

    static Stream<Refusal> refusals() {
        return Stream.of(Refusal.values());
    }

    /** One refused document; the names and marks are the record's wire contract. */
    private enum Refusal {

        AN_UNDECLARED_MEMBER("an undeclared member", "synthetic_member"),
        A_MISSING_REQUIRED_MEMBER("a missing required member", "corpus_revision"),
        AN_UNDECLARED_DECISION_KIND("an undeclared decision kind", "decision_kind"),
        A_COUNT_BELOW_ITS_MINIMUM("a count below its minimum", "items_graded"),
        A_SHARE_ABOVE_ITS_MAXIMUM("a share above its maximum", "auto_share"),
        AN_EXPONENT_THAT_OVERFLOWS("an exponent that overflows", "auto_share"),
        A_MEMBER_OF_ANOTHER_TYPE("a member of another type", "items_graded");

        private final String label;
        private final String member;

        Refusal(String label, String member) {
            this.label = label;
            this.member = member;
        }

        @Override
        public String toString() {
            return label;
        }

        /** @return the document, mutated from the sample's canonical text */
        private String document() {
            return switch (this) {
                case AN_UNDECLARED_MEMBER -> "{\"synthetic_member\":1," + text().substring(1);
                case A_MISSING_REQUIRED_MEMBER -> text().replace("\"corpus_revision\":\"corpus-1\",", "");
                case AN_UNDECLARED_DECISION_KIND -> text().replace("\"decision_kind\":\"approach\"",
                        "\"decision_kind\":\"gambling\"");
                case A_COUNT_BELOW_ITS_MINIMUM -> text().replace("\"items_graded\":2", "\"items_graded\":-1");
                case A_SHARE_ABOVE_ITS_MAXIMUM -> text().replace("\"auto_share\":50", "\"auto_share\":101");
                case AN_EXPONENT_THAT_OVERFLOWS -> text().replace("\"auto_share\":50",
                        "\"auto_share\":1e2147483648");
                case A_MEMBER_OF_ANOTHER_TYPE -> text().replace("\"items_graded\":2", "\"items_graded\":\"two\"");
            };
        }
    }

    private static String text() {
        return new String(DecisionCalibrationRecordCodec.write(sample()), UTF_8);
    }

    private static DecisionCalibrationRecord withShares(DecisionCalibrationRecord base, BigDecimal auto,
            BigDecimal falseAuto, BigDecimal baseline) {
        return new DecisionCalibrationRecord(base.decisionKind(), base.declarationDigest(), base.declaration(),
                base.roles(), base.corpusRevision(), base.itemsGraded(), auto, falseAuto, baseline, base.gradedAt(),
                base.items());
    }

    static DecisionCalibrationRecord sample() {
        var fresh = new DecisionCalibrationRecord.RoleConfig("review-code", RoleForm.FRESH, DIGEST, "opencode",
                "model-1");
        var warm = new DecisionCalibrationRecord.RoleConfig("review-plan", RoleForm.WARM, DIGEST, "opencode",
                "model-2");
        var declaration = new DecisionCalibrationRecord.Declaration(List.of("review-code", "review-plan"), 90);
        var measured = new DecisionCalibrationRecord.Item("item-1",
                List.of(new DecisionCalibrationRecord.Vote("review-code", "branch-1", 80)),
                true, "option-1", false, TokenTotal.measured(120, 100, 20), 500L);
        var unmeasured = new DecisionCalibrationRecord.Item("item-2",
                List.of(new DecisionCalibrationRecord.Vote("review-plan", null, null)),
                false, null, true, TokenTotal.unmeasured(), null);
        return new DecisionCalibrationRecord(DecisionKind.APPROACH, DIGEST, declaration, List.of(fresh, warm),
                "corpus-1", 2, BigDecimal.valueOf(50), BigDecimal.valueOf(25), BigDecimal.valueOf(60),
                Instant.parse("2026-12-10T10:00:00Z"), List.of(measured, unmeasured));
    }
}
