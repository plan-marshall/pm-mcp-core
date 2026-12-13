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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.qualification.DecisionCalibrationRecord.Declaration;
import de.planmarshall.core.role.qualification.DecisionCalibrationRecord.RoleConfig;
import de.planmarshall.core.store.DecisionPart.DecisionKind;

/**
 * The declaration digest names a calibration record (Store Schemas § Decision Calibration Record, {@code
 * declaration_digest}): the SHA-256 in bare lower-case hexadecimal digits over the RFC 8785 canonical JSON of the
 * decision kind, the listed roles in their declared order with their qualification digests and forms, and the score
 * (Model Work § Quorum Calibration; the operator's decision of 2026-12-10).
 */
@EnableGeneratorController
@DisplayName("Declaration digest")
class DeclarationDigestTest {

    private static final DecisionKind KIND = DecisionKind.APPROACH;

    @Test
    @DisplayName("the same declaration read twice gives one digest")
    void sameDeclarationSameDigest() {
        var entry = calibration(KIND, List.of(role("review-code", RoleForm.FRESH), role("review-plan", RoleForm.WARM)),
                score());

        assertAll(
                () -> assertEquals(DeclarationDigest.of(entry), DeclarationDigest.of(entry),
                        "a declaration read twice gives one digest"),
                () -> assertEquals(DeclarationDigest.of(entry),
                        DeclarationDigest.of(copy(entry)),
                        "the same declaration gives one digest"));
    }

    @Test
    @DisplayName("two units with identical declarations share one digest")
    void identicalDeclarationsShare() {
        var project = calibration(KIND, List.of(role("review-code", RoleForm.FRESH)), score());
        var binary = copy(project);

        assertAll(
                () -> assertNotEquals(project.declarationDigest(), binary.declarationDigest(),
                        "the two units carry their own record digests"),
                () -> assertEquals(DeclarationDigest.of(project), DeclarationDigest.of(binary),
                        "identical declarations share one digest"));
    }

    @Test
    @DisplayName("a change of the kind, a role, the order, a digest, a form or the score changes the digest")
    void eachMemberChangesTheDigest() {
        var fresh = role("review-code", RoleForm.FRESH);
        var warm = role("review-plan", RoleForm.WARM);
        var base = calibration(KIND, List.of(fresh, warm), score());
        var digest = DeclarationDigest.of(base);

        assertAll(
                () -> assertNotEquals(digest,
                        DeclarationDigest.of(calibration(DecisionKind.SCOPE, List.of(fresh, warm), base.declaration().score())),
                        "a change of the decision kind changes the digest"),
                () -> assertNotEquals(digest,
                        DeclarationDigest.of(calibration(KIND, List.of(renamed(fresh, "review-other"), warm),
                                base.declaration().score())),
                        "a change of a role changes the digest"),
                () -> assertNotEquals(digest,
                        DeclarationDigest.of(calibration(KIND, List.of(warm, fresh), base.declaration().score())),
                        "a change of the declared order changes the digest"),
                () -> assertNotEquals(digest,
                        DeclarationDigest.of(calibration(KIND,
                                List.of(redigested(fresh, otherDigest(fresh.qualificationDigest())), warm),
                                base.declaration().score())),
                        "a change of a qualification digest changes the digest"),
                () -> assertNotEquals(digest,
                        DeclarationDigest.of(calibration(KIND, List.of(reform(fresh, RoleForm.WARM), warm),
                                base.declaration().score())),
                        "a change of a form changes the digest"),
                () -> assertNotEquals(digest,
                        DeclarationDigest.of(calibration(KIND, List.of(fresh, warm),
                                otherScore(base.declaration().score()))),
                        "a change of the score changes the digest"));
    }

    @Test
    @DisplayName("the digest of a declaration equals the one its record carries")
    void declarationFormEqualsTheRecordForm() {
        var entry = calibration(KIND, List.of(role("review-code", RoleForm.FRESH)), score());

        assertEquals(DeclarationDigest.of(entry),
                DeclarationDigest.of(entry.decisionKind(), entry.roles(), entry.declaration().score()),
                "the declaration form gives the record's digest");
    }

    @Test
    @DisplayName("a change outside the declaration leaves the digest unchanged")
    void measurementChangesKeepTheDigest() {
        var base = calibration(KIND, List.of(role("review-code", RoleForm.FRESH), role("review-plan", RoleForm.WARM)),
                score());
        var changed = new DecisionCalibrationRecord(base.decisionKind(), base.declarationDigest(), base.declaration(),
                base.roles(), base.corpusRevision() + "-changed", base.itemsGraded() + 1,
                otherShare(base.autoShare()), otherShare(base.falseAutoShare()), otherShare(base.constantBaseline()),
                base.gradedAt().plusSeconds(1), base.items());

        assertAll(
                () -> assertNotEquals(base.corpusRevision(), changed.corpusRevision(), "the corpus revision changed"),
                () -> assertEquals(DeclarationDigest.of(base), DeclarationDigest.of(changed),
                        "a measurement change leaves the digest unchanged"));
    }

    @Test
    @DisplayName("the digest is 64 lower-case hexadecimal digits without a scheme prefix")
    void digestShape() {
        var digest = DeclarationDigest.of(calibration(KIND, List.of(role("review-code", RoleForm.FRESH)), score()));

        assertAll(
                () -> assertTrue(digest.matches("[0-9a-f]{64}"), "the digest is 64 lower-case hex digits"),
                () -> assertFalse(digest.startsWith("sha256:"), "the digest carries no scheme prefix"),
                () -> assertEquals(64, digest.length(), "the digest has 64 digits"));
    }

    private static DecisionCalibrationRecord calibration(DecisionKind kind, List<RoleConfig> roles, int score) {
        return new DecisionCalibrationRecord(kind, digest(), new Declaration(names(roles), score), roles,
                "corpus-" + number(), number(), share(), share(), share(),
                Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next()), List.of());
    }

    private static DecisionCalibrationRecord copy(DecisionCalibrationRecord base) {
        return new DecisionCalibrationRecord(base.decisionKind(), digest(), base.declaration(), base.roles(),
                base.corpusRevision() + "-again", base.itemsGraded() + 1, base.autoShare(), base.falseAutoShare(),
                base.constantBaseline(), base.gradedAt(), base.items());
    }

    private static List<String> names(List<RoleConfig> roles) {
        return roles.stream().map(RoleConfig::role).toList();
    }

    private static RoleConfig role(String name, RoleForm form) {
        return new RoleConfig(name, form, digest(), "opencode", "model-" + number());
    }

    private static RoleConfig renamed(RoleConfig config, String name) {
        return new RoleConfig(name, config.form(), config.qualificationDigest(), config.harness(), config.model());
    }

    private static RoleConfig reform(RoleConfig config, RoleForm form) {
        return new RoleConfig(config.role(), form, config.qualificationDigest(), config.harness(), config.model());
    }

    private static RoleConfig redigested(RoleConfig config, String qualificationDigest) {
        return new RoleConfig(config.role(), config.form(), qualificationDigest, config.harness(), config.model());
    }

    private static String digest() {
        return "%064x".formatted(Generators.longs().next());
    }

    private static String otherDigest(String digest) {
        return (digest.charAt(0) == 'a' ? "b" : "a") + digest.substring(1);
    }

    private static int score() {
        return Generators.integers(50, 100).next();
    }

    private static int otherScore(int score) {
        return score == 100 ? 50 : score + 1;
    }

    private static int number() {
        return Generators.integers(1, 9_999).next();
    }

    private static BigDecimal share() {
        return BigDecimal.valueOf(Generators.integers(0, 100).next());
    }

    private static BigDecimal otherShare(BigDecimal share) {
        return share.compareTo(BigDecimal.valueOf(100)) < 0 ? share.add(BigDecimal.ONE) : share.subtract(BigDecimal.ONE);
    }
}
