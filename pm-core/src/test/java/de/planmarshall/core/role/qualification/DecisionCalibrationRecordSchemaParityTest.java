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
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.id.HarnessId;
import de.planmarshall.core.id.RoleName;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.qualification.DecisionCalibrationRecord.Declaration;
import de.planmarshall.core.role.qualification.DecisionCalibrationRecord.RoleConfig;
import de.planmarshall.core.store.DecisionPart.DecisionKind;
import de.planmarshall.core.store.SchemaParity;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The decision calibration record keeps parity with {@code decision-calibration-record.schema.json} (the file stays
 * byte-stable): the codec writes the file's members, every required member is written and refused when it is missing, the
 * decision kinds and the forms are the file's enumerations, the patterns are the grammars the record validates with, and
 * the bounds are the record's own limits.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Decision calibration record schema parity")
class DecisionCalibrationRecordSchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/core/role/qualification/decision-calibration-record.schema.json";
    private static final String DIGEST = "%064x".formatted(Generators.longs().next());

    private static DecisionCalibrationRecord sample() {
        return CoreGenerators.decisionCalibrationRecords().next();
    }

    private static byte[] written() {
        return DecisionCalibrationRecordCodec.write(sample());
    }

    private static Map<?, ?> document() {
        return SchemaParity.document(written());
    }

    private static Map<?, ?> schema() {
        return SchemaParity.load(SCHEMA);
    }

    private static Map<?, ?> declarationSchema() {
        return SchemaParity.member(schema(), "declaration");
    }

    private static Map<?, ?> roleConfigSchema() {
        return SchemaParity.object(SchemaParity.object(schema().get("$defs")).get("roleConfig"));
    }

    private static Map<?, ?> itemSchema() {
        return SchemaParity.object(SchemaParity.member(schema(), "items").get("items"));
    }

    private static Map<?, ?> voteSchema() {
        return SchemaParity.object(SchemaParity.member(itemSchema(), "votes").get("items"));
    }

    private static Map<?, ?> elementOf(Map<?, ?> declaration) {
        return SchemaParity.object(declaration.get("items"));
    }

    @Test
    @DisplayName("the codec writes the file's members")
    void membersAreTheFiles() {
        assertEquals(List.of(), SchemaParity.memberDiffs(SchemaParity.members(written()), schema()),
                "the members should equal the schema's");
    }

    @Test
    @DisplayName("every required member is written and refused when missing")
    void requiredAreWrittenAndRefused() {
        var required = Set.copyOf(SchemaParity.required(schema()));

        assertAll(
                () -> assertEquals(required, Set.copyOf(SchemaParity.members(written())),
                        "the required members should be written"),
                () -> assertEquals(required,
                        SchemaParity.requiredByCodec(written(), DecisionCalibrationRecordCodec::read),
                        "the codec should refuse each missing required member"));
    }

    @Test
    @DisplayName("the decision kinds are the file's")
    void decisionKindsAreTheFiles() {
        assertEquals(SchemaParity.enumOf(schema(), "decision_kind"),
                SchemaParity.wireNames(DecisionKind.values(), DecisionKind::wireName),
                "the decision kinds should equal the file's");
    }

    @Test
    @DisplayName("the forms are the file's")
    void formsAreTheFiles() {
        assertEquals(SchemaParity.enumOf(roleConfigSchema(), "form"),
                SchemaParity.wireNames(RoleForm.values(), RoleForm::wireName),
                "the forms should equal the file's");
    }

    @Test
    @DisplayName("every nested object writes the file's members")
    void nestedMembersAreTheFiles() {
        var written = document();
        var declaration = SchemaParity.object(written.get("declaration"));
        var role = SchemaParity.object(SchemaParity.array(written.get("roles")).getFirst());
        var item = SchemaParity.object(SchemaParity.array(written.get("items")).getFirst());
        var vote = SchemaParity.object(SchemaParity.array(item.get("votes")).getFirst());

        assertAll(
                () -> assertEquals(List.of(),
                        SchemaParity.memberDiffs(SchemaParity.members(declaration), declarationSchema()),
                        "the declaration members should equal the file's"),
                () -> assertEquals(List.of(),
                        SchemaParity.memberDiffs(SchemaParity.members(role), roleConfigSchema()),
                        "the role members should equal the file's"),
                () -> assertEquals(List.of(),
                        SchemaParity.memberDiffs(SchemaParity.members(item), itemSchema()),
                        "the item members should equal the file's"),
                () -> assertEquals(List.of(),
                        SchemaParity.memberDiffs(SchemaParity.members(vote), voteSchema()),
                        "the vote members should equal the file's"));
    }

    @Test
    @DisplayName("the patterns are the grammars the record validates with")
    void patternsAreTheGrammars() {
        var declaredRoles = elementOf(SchemaParity.member(declarationSchema(), "roles"));

        assertAll(
                () -> assertEquals("^[0-9a-f]{64}$", SchemaParity.member(schema(), "declaration_digest").get("pattern"),
                        "the declaration digest is 64 lower-case hex digits"),
                () -> assertEquals(RoleName.PATTERN.pattern(), declaredRoles.get("pattern"),
                        "the declared roles use the role grammar"),
                () -> assertEquals(RoleName.PATTERN.pattern(),
                        SchemaParity.member(roleConfigSchema(), "role").get("pattern"),
                        "the role configuration uses the role grammar"),
                () -> assertEquals("^[0-9a-f]{64}$",
                        SchemaParity.member(roleConfigSchema(), "qualification_digest").get("pattern"),
                        "the qualification digest is 64 lower-case hex digits"),
                () -> assertEquals(HarnessId.PATTERN.pattern(),
                        SchemaParity.member(roleConfigSchema(), "harness").get("pattern"),
                        "the harness uses the harness grammar"));
    }

    @Test
    @DisplayName("the record refuses a digest outside the schema's pattern")
    void digestGrammarFollowsTheSchema() {
        var base = sample();

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new DecisionCalibrationRecord(base.decisionKind(), "a".repeat(63), base.declaration(),
                                base.roles(), base.corpusRevision(), base.itemsGraded(), base.autoShare(),
                                base.falseAutoShare(), base.constantBaseline(), base.gradedAt(), base.items()),
                        "a short digest is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new DecisionCalibrationRecord(base.decisionKind(), "A".repeat(64), base.declaration(),
                                base.roles(), base.corpusRevision(), base.itemsGraded(), base.autoShare(),
                                base.falseAutoShare(), base.constantBaseline(), base.gradedAt(), base.items()),
                        "an upper-case digest is refused"));
    }

    @Test
    @DisplayName("the bounds are the record's own limits")
    void boundsAreTheLimits() {
        var base = sample();
        var score = SchemaParity.member(declarationSchema(), "score");
        var graded = SchemaParity.member(schema(), "items_graded");
        var share = SchemaParity.member(schema(), "auto_share");
        var role = roleConfigSchema();
        var item = itemSchema();

        assertAll(
                () -> assertEquals(50, SchemaParity.bound(score, "minimum"), "the score minimum is fifty"),
                () -> assertEquals(100, SchemaParity.bound(score, "maximum"), "the score maximum is one hundred"),
                () -> assertEquals(0, SchemaParity.bound(graded, "minimum"), "the item count minimum is zero"),
                () -> assertEquals(0, SchemaParity.bound(share, "minimum"), "the share minimum is zero"),
                () -> assertEquals(100, SchemaParity.bound(share, "maximum"), "the share maximum is one hundred"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new DecisionCalibrationRecord(base.decisionKind(), base.declarationDigest(),
                                new Declaration(List.of("review-code"), 49), base.roles(), base.corpusRevision(),
                                base.itemsGraded(), base.autoShare(), base.falseAutoShare(), base.constantBaseline(),
                                base.gradedAt(), base.items()),
                        "the declaration should refuse a score below its minimum"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new DecisionCalibrationRecord(base.decisionKind(), base.declarationDigest(),
                                new Declaration(List.of("review-code"), 101), base.roles(), base.corpusRevision(),
                                base.itemsGraded(), base.autoShare(), base.falseAutoShare(), base.constantBaseline(),
                                base.gradedAt(), base.items()),
                        "the declaration should refuse a score above its maximum"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new DecisionCalibrationRecord(base.decisionKind(), base.declarationDigest(),
                                base.declaration(), base.roles(), base.corpusRevision(), -1, base.autoShare(),
                                base.falseAutoShare(), base.constantBaseline(), base.gradedAt(), base.items()),
                        "the record should refuse a negative item count"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new DecisionCalibrationRecord(base.decisionKind(), base.declarationDigest(),
                                base.declaration(), base.roles(), base.corpusRevision(), base.itemsGraded(),
                                BigDecimal.valueOf(101), base.falseAutoShare(), base.constantBaseline(),
                                base.gradedAt(), base.items()),
                        "the record should refuse a share above its maximum"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new DecisionCalibrationRecord(base.decisionKind(), base.declarationDigest(),
                                base.declaration(), List.of(roleOf("aa"), roleOf("bb"), roleOf("cc"), roleOf("dd")),
                                base.corpusRevision(), base.itemsGraded(), base.autoShare(), base.falseAutoShare(),
                                base.constantBaseline(), base.gradedAt(), base.items()),
                        "the record should refuse a fourth role configuration"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new Declaration(List.of("aa", "bb", "cc", "dd"), 50),
                        "the declaration should refuse a fourth role"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new Declaration(List.of("aa", "aa"), 50),
                        "the declaration should refuse a role twice"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> TokenTotal.measured(0), "the item should refuse a zero token total"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new DecisionCalibrationRecord.Vote("review-code", null, 101),
                        "the vote should refuse a confidence above its maximum"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new DecisionCalibrationRecord.Item("item-1", List.of(), true, null, false,
                                TokenTotal.measured(1), -1L),
                        "the item should refuse a negative duration"),
                () -> assertEquals(3, ((Number) SchemaParity.member(declarationSchema(), "roles").get("maxItems"))
                        .intValue(), "the declaration lists at most three roles"),
                () -> assertEquals(3, ((Number) SchemaParity.member(schema(), "roles").get("maxItems")).intValue(),
                        "the record carries at most three role configurations"),
                () -> assertEquals("unmeasured", SchemaParity.object(
                                SchemaParity.array(SchemaParity.member(item, "total_tokens").get("oneOf")).get(1))
                                .get("const"),
                        "the token total keeps the unmeasured mark"),
                () -> assertEquals("^[0-9a-f]{64}$",
                        SchemaParity.member(role, "qualification_digest").get("pattern"),
                        "the qualification digest is 64 lower-case hex digits"));
    }

    @Test
    @DisplayName("the comparison reports a member one side alone has")
    void negativeControls() {
        var members = SchemaParity.members(written());

        assertAll(
                () -> assertEquals(List.of("file-only:synthetic_member"),
                        SchemaParity.withFileOnly(members, schema(), "synthetic_member"),
                        "a file-only member should be reported"),
                () -> assertEquals(List.of("record-only:corpus_revision"),
                        SchemaParity.withRecordOnly(members, schema(), "corpus_revision"),
                        "a record-only member should be reported"));
    }

    private static RoleConfig roleOf(String name) {
        return new RoleConfig(name, RoleForm.FRESH, DIGEST, "opencode", "model-1");
    }
}
