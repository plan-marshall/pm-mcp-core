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
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.store.DecisionPart.DecisionKind;

/**
 * The builders of {@link DecisionCalibrationRecord}, {@link DecisionCalibrationRecord.RoleConfig} and
 * {@link DecisionCalibrationRecord.Item} build what their canonical constructors build, and a missing required
 * component is refused with the same refusal.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Decision calibration record builders")
class DecisionCalibrationRecordBuilderContractTest {

    @Test
    @DisplayName("the record builder builds the constructor's value and refuses an absent digest alike")
    void shouldBuildRecordLikeTheConstructorAndRefuseAnAbsentDigestAlike() {
        var canonical = calibration();
        var built = DecisionCalibrationRecord.builder()
                .decisionKind(canonical.decisionKind())
                .declarationDigest(canonical.declarationDigest())
                .declaration(canonical.declaration())
                .roles(canonical.roles())
                .corpusRevision(canonical.corpusRevision())
                .itemsGraded(canonical.itemsGraded())
                .autoShare(canonical.autoShare())
                .falseAutoShare(canonical.falseAutoShare())
                .constantBaseline(canonical.constantBaseline())
                .gradedAt(canonical.gradedAt())
                .items(canonical.items())
                .build();

        assertAll(
                () -> assertEquals(canonical, built, "the builder builds the constructor's value"),
                () -> {
                    var fromConstructor = assertThrows(NullPointerException.class,
                            () -> new DecisionCalibrationRecord(canonical.decisionKind(), null,
                                    canonical.declaration(), canonical.roles(), canonical.corpusRevision(),
                                    canonical.itemsGraded(), canonical.autoShare(), canonical.falseAutoShare(),
                                    canonical.constantBaseline(), canonical.gradedAt(), canonical.items()),
                            "the constructor refuses a null digest");
                    var incomplete = DecisionCalibrationRecord.builder()
                            .decisionKind(canonical.decisionKind())
                            .declaration(canonical.declaration())
                            .roles(canonical.roles())
                            .corpusRevision(canonical.corpusRevision())
                            .itemsGraded(canonical.itemsGraded())
                            .autoShare(canonical.autoShare())
                            .falseAutoShare(canonical.falseAutoShare())
                            .constantBaseline(canonical.constantBaseline())
                            .gradedAt(canonical.gradedAt())
                            .items(canonical.items());
                    var fromBuilder = assertThrows(NullPointerException.class, incomplete::build,
                            "the builder refuses a missing digest");
                    assertEquals(fromConstructor.getMessage(), fromBuilder.getMessage(),
                            "both refuse an absent digest with the same message");
                });
    }

    @Test
    @DisplayName("the role configuration builder builds the constructor's value and refuses an absent harness alike")
    void shouldBuildRoleConfigLikeTheConstructorAndRefuseAnAbsentHarnessAlike() {
        var canonical = roleConfig();
        var built = DecisionCalibrationRecord.RoleConfig.builder()
                .role(canonical.role())
                .form(canonical.form())
                .qualificationDigest(canonical.qualificationDigest())
                .harness(canonical.harness())
                .model(canonical.model())
                .build();

        assertAll(
                () -> assertEquals(canonical, built, "the builder builds the constructor's value"),
                () -> {
                    var fromConstructor = assertThrows(NullPointerException.class,
                            () -> new DecisionCalibrationRecord.RoleConfig(canonical.role(), canonical.form(),
                                    canonical.qualificationDigest(), null, canonical.model()),
                            "the constructor refuses a null harness");
                    var incomplete = DecisionCalibrationRecord.RoleConfig.builder()
                            .role(canonical.role())
                            .form(canonical.form())
                            .qualificationDigest(canonical.qualificationDigest())
                            .model(canonical.model());
                    var fromBuilder = assertThrows(NullPointerException.class, incomplete::build,
                            "the builder refuses a missing harness");
                    assertEquals(fromConstructor.getMessage(), fromBuilder.getMessage(),
                            "both refuse an absent harness with the same message");
                });
    }

    @Test
    @DisplayName("the item builder builds the constructor's value and refuses an absent item id alike")
    void shouldBuildItemLikeTheConstructorAndRefuseAnAbsentItemIdAlike() {
        var canonical = item();
        var built = DecisionCalibrationRecord.Item.builder()
                .itemId(canonical.itemId())
                .votes(canonical.votes())
                .decided(canonical.decided())
                .agreedOption(canonical.agreedOption())
                .falseAuto(canonical.falseAuto())
                .totalTokens(canonical.totalTokens())
                .durationMs(canonical.durationMs())
                .build();

        assertAll(
                () -> assertEquals(canonical, built, "the builder builds the constructor's value"),
                () -> {
                    var fromConstructor = assertThrows(NullPointerException.class,
                            () -> new DecisionCalibrationRecord.Item(null, canonical.votes(), canonical.decided(),
                                    canonical.agreedOption(), canonical.falseAuto(), canonical.totalTokens(),
                                    canonical.durationMs()),
                            "the constructor refuses a null item id");
                    var incomplete = DecisionCalibrationRecord.Item.builder()
                            .votes(canonical.votes())
                            .decided(canonical.decided())
                            .agreedOption(canonical.agreedOption())
                            .falseAuto(canonical.falseAuto())
                            .totalTokens(canonical.totalTokens())
                            .durationMs(canonical.durationMs());
                    var fromBuilder = assertThrows(NullPointerException.class, incomplete::build,
                            "the builder refuses a missing item id");
                    assertEquals(fromConstructor.getMessage(), fromBuilder.getMessage(),
                            "both refuse an absent item id with the same message");
                });
    }

    private static DecisionCalibrationRecord calibration() {
        return new DecisionCalibrationRecord(DecisionKind.APPROACH, digest(),
                new DecisionCalibrationRecord.Declaration(List.of("review-code"), score()),
                List.of(roleConfig()), "corpus-" + word(), itemsGraded(), share(), share(), share(),
                Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next()), List.of(item()));
    }

    private static DecisionCalibrationRecord.RoleConfig roleConfig() {
        return new DecisionCalibrationRecord.RoleConfig("review-code", RoleForm.FRESH, digest(), "opencode",
                "model-" + word());
    }

    private static DecisionCalibrationRecord.Item item() {
        return new DecisionCalibrationRecord.Item("item-" + word(),
                List.of(new DecisionCalibrationRecord.Vote("review-code", null,
                        Generators.integers(0, 100).next())),
                true, null, false, TokenTotal.measured(120, 100, 20),
                Generators.longs(0, 1_000).next());
    }

    private static String digest() {
        return "%064x".formatted(Generators.longs().next());
    }

    private static int score() {
        return Generators.integers(50, 100).next();
    }

    private static int itemsGraded() {
        return Generators.integers(0, 100).next();
    }

    private static BigDecimal share() {
        return BigDecimal.valueOf(Generators.integers(0, 100).next());
    }

    private static String word() {
        return "w" + Generators.integers(1_000, 999_999).next();
    }
}
