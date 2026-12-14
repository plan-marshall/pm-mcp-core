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
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.store.SchemaParity;

/**
 * The qualification record keeps parity with {@code qualification-record.schema.json}: the codec writes the file's
 * members in its order, every required member of the record, the form and the item is written, the closed enumerations
 * are the file's, and the bounds are the record's own limits. The optional {@code judge_check} member is written where
 * the record carries a result and absent otherwise; the {@code thin} mark of a topic result is derived from the count
 * and written with it. The codec writes no token split, as the file declares only {@code total_tokens}.
 */
@EnableGeneratorController
@DisplayName("Qualification record schema parity")
class QualificationRecordSchemaParityTest {

    @BeforeEach
    void reseedFixtures() {
        QualificationFixtures.reseed();
    }

    private static final String SCHEMA = "de/planmarshall/core/role/qualification/qualification-record.schema.json";

    private static QualificationRecord sample() {
        return QualificationFixtures.qualification(Map.of(Topic.OWN, BigDecimal.valueOf(90)));
    }

    private static QualificationRecord judged() {
        var base = sample();
        return QualificationRecord.builder().role(base.role())
                .qualificationDigest(base.qualificationDigest()).configuration(base.configuration())
                .corpusRevision(base.corpusRevision()).missedSources(base.missedSources()).forms(base.forms())
                .warmFreshGap(base.warmFreshGap()).ungraded(base.ungraded())
                .judgeCheck(QualificationRecord.JudgeCheckResult.PASSED).gradedAt(base.gradedAt())
                .items(base.items()).build();
    }

    private static byte[] written() {
        return QualificationRecordCodec.write(judged());
    }

    private static Map<?, ?> document() {
        return SchemaParity.document(written());
    }

    @Test
    @DisplayName("the codec writes the file's members, the optional judge check included")
    void membersAreTheFiles() {
        var schema = SchemaParity.load(SCHEMA);

        assertEquals(List.of(), SchemaParity.memberDiffs(SchemaParity.members(written()), schema),
                "the codec writes exactly the file's members");
    }

    @Test
    @DisplayName("a record without a judge check writes no such member")
    void optionalMemberIsAbsent() {
        var schema = SchemaParity.load(SCHEMA);
        var withoutCheck = SchemaParity.members(QualificationRecordCodec.write(sample()));

        assertEquals(List.of("file-only:judge_check"), SchemaParity.memberDiffs(withoutCheck, schema),
                "the optional member is the one the record does not carry");
    }

    @Test
    @DisplayName("every required member is written")
    void requiredAreWritten() {
        var schema = SchemaParity.load(SCHEMA);
        var withoutCheck = SchemaParity.members(QualificationRecordCodec.write(sample()));

        assertEquals(Set.copyOf(SchemaParity.required(schema)), Set.copyOf(withoutCheck),
                "the required members should be written");
    }

    @Test
    @DisplayName("the closed enumerations are the file's")
    void enumerationsAreTheFiles() {
        var schema = SchemaParity.load(SCHEMA);
        var configuration = SchemaParity.member(schema, "configuration");
        var item = SchemaParity.object(SchemaParity.member(schema, "items").get("items"));

        assertAll(
                () -> assertEquals(SchemaParity.enumOf(configuration, "class"),
                        SchemaParity.wireNames(RoleClass.values(), RoleClass::wireName),
                        "the role classes should equal the file's"),
                () -> assertEquals(SchemaParity.enumOf(item, "form"),
                        SchemaParity.wireNames(RoleForm.values(), RoleForm::wireName),
                        "the role forms should equal the file's"),
                () -> assertEquals(SchemaParity.enumOf(item, "checkout"),
                        SchemaParity.wireNames(Checkout.values(), Checkout::wireName),
                        "the checkouts should equal the file's"));
    }

    @Test
    @DisplayName("the codec's form members are the file's, without a token split")
    void formMembersAreTheFiles() {
        var schema = SchemaParity.load(SCHEMA);
        var form = SchemaParity.object(SchemaParity.object(schema.get("$defs")).get("formResult"));
        var writtenForm = SchemaParity.object(SchemaParity.object(document().get("forms")).get("fresh"));

        assertEquals(List.of(),
                SchemaParity.memberDiffs(SchemaParity.members(writtenForm), form),
                "the form members should equal the schema's");
    }

    @Test
    @DisplayName("every required name of the item is one of its properties")
    void itemRequiredAreProperties() {
        var schema = SchemaParity.load(SCHEMA);
        var item = SchemaParity.object(SchemaParity.member(schema, "items").get("items"));

        assertEquals(Set.copyOf(SchemaParity.properties(item)), Set.copyOf(SchemaParity.required(item)),
                "the item's required names should be properties");
    }

    @Test
    @DisplayName("the bounds are the record's own limits")
    void boundsAreTheLimits() {
        var schema = SchemaParity.load(SCHEMA);
        var ungraded = SchemaParity.member(schema, "ungraded");
        var base = sample();
        var role = base.role();
        var digest = base.qualificationDigest();
        var configuration = base.configuration();
        var corpusRevision = base.corpusRevision();
        var missedSources = base.missedSources();
        var forms = base.forms();
        var warmFreshGap = base.warmFreshGap();
        var gradedAt = base.gradedAt();
        var items = base.items();

        assertAll(
                () -> assertEquals(0, SchemaParity.bound(ungraded, "minimum"),
                        "the ungraded minimum should be zero"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new QualificationRecord(role, digest, configuration,
                                corpusRevision, missedSources, forms, warmFreshGap,
                                -1, null, gradedAt, items),
                        "the record should refuse a negative count"));
    }

    @Test
    @DisplayName("the configuration members are the file's, the profile digest among them")
    void configurationMembersAreTheFiles() {
        var schema = SchemaParity.load(SCHEMA);
        var configuration = SchemaParity.object(SchemaParity.member(schema, "configuration"));
        var writtenConfiguration = SchemaParity.object(document().get("configuration"));

        assertAll(
                () -> assertEquals(List.of(),
                        SchemaParity.memberDiffs(SchemaParity.members(writtenConfiguration), configuration),
                        "the configuration members should equal the schema's"),
                () -> assertTrue(SchemaParity.required(configuration).contains("profile_digest"),
                        "the schema should require the profile digest"));
    }

    @Test
    @DisplayName("the comparison reports a member one side alone has")
    void negativeControls() {
        var schema = SchemaParity.load(SCHEMA);
        var members = SchemaParity.members(written());

        assertAll(
                () -> assertEquals(List.of("file-only:synthetic_member"),
                        SchemaParity.withFileOnly(members, schema, "synthetic_member"),
                        "a file-only member should be reported"),
                () -> assertEquals(List.of("record-only:role"),
                        SchemaParity.withRecordOnly(members, schema, "role"),
                        "a record-only member should be reported"));
    }
}
