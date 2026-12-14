/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.role;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The builders of {@link HarnessProfile} and of its nested {@link HarnessProfile.Resumability} build the values the
 * canonical constructors build. Kept beside the generated check: the profile's restriction set is populated here, and
 * the check's empty-set placeholder would not see a setter that drops a populated set.
 */
@EnableGeneratorController
@DisplayName("Harness profile builders")
class HarnessProfileBuilderContractTest {

    // static: only the canonical value the builder copies, so any text passes the round trip
    private static final String HARNESS_ID = Generators.letterStrings(3, 10).next();
    // static: only the canonical model the builder copies, never compared with another draw
    private static final String MODEL = Generators.letterStrings(3, 10).next();

    @Test
    @DisplayName("the profile builder builds the constructor's value")
    void shouldBuildProfileLikeTheConstructor() {
        // Contract: the profile digest's wire form, sha256: and 64 lower-case hexadecimal digits
        var canonical = new HarnessProfile(HARNESS_ID, true, true, Set.of("acme/*"),
                Map.of(RoleClass.WRITER, HarnessProfile.ToolSet.ENFORCED), Map.of(MODEL, List.of("medium", "high")),
                Map.of("standard", MODEL), 200_000, 3,
                new HarnessProfile.Resumability(true, 300, true, 600), "ask_user",
                "sha256:" + "0".repeat(64));
        var built = HarnessProfile.builder().harnessId(canonical.harnessId()).eligible(canonical.eligible())
                .restrictedModelsDeclared(canonical.restrictedModelsDeclared())
                .restrictedModels(canonical.restrictedModels()).classes(canonical.classes())
                .modelEfforts(canonical.modelEfforts()).modelTiers(canonical.modelTiers())
                .contextBudgetTokens(canonical.contextBudgetTokens()).idleWakeups(canonical.idleWakeups())
                .resumability(canonical.resumability()).askUserTool(canonical.askUserTool())
                .profileDigest(canonical.profileDigest()).build();

        assertEquals(canonical, built, "the builder builds the constructor's value");
    }

    @Test
    @DisplayName("the profile refuses an absent digest")
    void shouldRefuseAnAbsentProfileDigest() {
        Set<String> restrictedModels = Set.of();
        Map<RoleClass, HarnessProfile.ToolSet> classes = Map.of();
        Map<String, List<String>> efforts = Map.of();
        Map<String, String> tiers = Map.of();
        var resumability = new HarnessProfile.Resumability(false, null, false, null);

        assertThrows(NullPointerException.class,
                () -> new HarnessProfile(HARNESS_ID, true, true, restrictedModels, classes, efforts, tiers, null, null,
                        resumability, "ask_user", null),
                "the constructor refuses an absent profile digest");
    }

    @Test
    @DisplayName("the resumability builder builds the constructor's value")
    void shouldBuildResumabilityLikeTheConstructor() {
        var canonical = new HarnessProfile.Resumability(true, 300, true, 600);
        var built = HarnessProfile.Resumability.builder().hold(canonical.hold())
                .maxHoldSeconds(canonical.maxHoldSeconds()).resume(canonical.resume())
                .maxResumeAgeSeconds(canonical.maxResumeAgeSeconds()).build();

        assertEquals(canonical, built, "the builder builds the constructor's value");
    }
}
