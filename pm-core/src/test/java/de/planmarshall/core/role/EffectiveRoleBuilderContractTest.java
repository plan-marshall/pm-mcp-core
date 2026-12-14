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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The builder of {@link EffectiveRole} builds the value the canonical constructor builds, and a missing artifact is
 * refused with the same refusal.
 */
@EnableGeneratorController
@DisplayName("Effective role builder")
class EffectiveRoleBuilderContractTest {

    @BeforeEach
    void reseedFixtures() {
        RoleFixtures.reseed();
    }

    // static: only fed to the constructor and the builder, which are compared with each other
    private static final String HARNESS = Generators.letterStrings(3, 10).next();
    // static: only fed to the constructor and the builder, which are compared with each other
    private static final String MODEL = Generators.letterStrings(3, 10).next();

    @Test
    @DisplayName("the builder builds the constructor's value and refuses an absent artifact alike")
    void shouldBuildLikeTheConstructorAndRefuseAnAbsentArtifactAlike() {
        var skill = new RoleSkill("skill://pm/role/implement/SKILL.md", RoleFixtures.SKILL_DIGEST);
        var canonical = new EffectiveRole(RoleFixtures.valid().artifact(), HARNESS, MODEL, new EffortValue("high"),
                List.of(skill), "1.4", "weights-identity", new RoleArtifact.Questions(300, 600), Map.of(), 200_000,
                3, RoleFixtures.PROFILE_DIGEST);
        var built = EffectiveRole.builder().artifact(canonical.artifact()).harness(canonical.harness())
                .model(canonical.model()).effort(canonical.effort()).skills(canonical.skills())
                .harnessVersion(canonical.harnessVersion()).weightsIdentity(canonical.weightsIdentity())
                .questions(canonical.questions()).offTrack(canonical.offTrack())
                .contextBudgetTokens(canonical.contextBudgetTokens()).idleWakeups(canonical.idleWakeups())
                .profileDigest(canonical.profileDigest()).build();

        assertAll(
                () -> assertEquals(canonical, built, "the builder builds the constructor's value"),
                () -> {
                    Map<RoleArtifact.OffTrackSignal, RoleArtifact.OffTrackSetting> offTrack = Map.of();
                    var fromConstructor = assertThrows(NullPointerException.class,
                            () -> new EffectiveRole(null, HARNESS, MODEL, canonical.effort(), canonical.skills(),
                                    "1.4", null, canonical.questions(), offTrack, 200_000, null,
                                    canonical.profileDigest()),
                            "the constructor refuses a null artifact");
                    var incomplete = EffectiveRole.builder().harness(HARNESS).model(MODEL)
                            .effort(canonical.effort()).skills(canonical.skills()).harnessVersion("1.4")
                            .questions(canonical.questions()).offTrack(Map.of())
                            .contextBudgetTokens(200_000).idleWakeups(null);
                    var fromBuilder = assertThrows(NullPointerException.class, incomplete::build,
                            "the builder refuses a missing artifact");
                    assertEquals(fromConstructor.getMessage(), fromBuilder.getMessage(),
                            "both refuse an absent artifact with the same message");
                },
                () -> {
                    var artifact = canonical.artifact();
                    var effort = canonical.effort();
                    var skills = canonical.skills();
                    var questions = canonical.questions();
                    Map<RoleArtifact.OffTrackSignal, RoleArtifact.OffTrackSetting> offTrack = Map.of();
                    assertThrows(NullPointerException.class,
                            () -> new EffectiveRole(artifact, HARNESS, MODEL, effort, skills, "1.4", null, questions,
                                    offTrack, 200_000, null, null),
                            "the constructor refuses an absent profile digest");
                });
    }
}
