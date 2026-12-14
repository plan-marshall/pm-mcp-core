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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.LoadedProfile;
import de.planmarshall.core.profile.ProfileSetKind;

/**
 * The guard of PM-WATCH-DISP-88: the qualification digest binds the harness profile a role's workers load, never another
 * document. The same role resolved under a compiled, a machine and a project profile of one {@code harness_id} gives three
 * qualification digests, each carrying the digest of the document its set resolves; the machine configuration, where the
 * connection overrides live, is outside the digest; and a changed profile of another harness leaves it equal (the matched
 * control).
 * <p>
 * The job record of a launched worker carries the same {@code profile_digest}; that record and the digest a grading run
 * reads at its start are written by the assembly, so this test covers the role side of the guard.
 */
@EnableGeneratorController
@DisplayName("The qualification digest binds the harness profile")
class RoleProfileDigestGuardTest {

    @BeforeEach
    void reseedFixtures() {
        RoleFixtures.reseed();
    }

    @Test
    @DisplayName("three set resolutions of one harness give three qualification digests")
    void threeResolutions() {
        var shipped = loaded(ProfileSetKind.SHIPPED, "compiled-launch");
        var machine = loaded(ProfileSetKind.MACHINE, "machine-launch");
        var project = loaded(ProfileSetKind.PROJECT, "project-launch");
        var shippedRole = resolve(shipped);
        var machineRole = resolve(machine);
        var projectRole = resolve(project);

        assertAll(
                () -> assertEquals(shipped.digest(), shippedRole.profileDigest(),
                        "the compiled resolution carries its profile digest"),
                () -> assertEquals(machine.digest(), machineRole.profileDigest(),
                        "the machine resolution carries its profile digest"),
                () -> assertEquals(project.digest(), projectRole.profileDigest(),
                        "the project resolution carries its profile digest"),
                () -> assertNotEquals(shippedRole.qualificationDigest(), machineRole.qualificationDigest(),
                        "the compiled and machine profiles give different digests"),
                () -> assertNotEquals(machineRole.qualificationDigest(), projectRole.qualificationDigest(),
                        "the machine and project profiles give different digests"),
                () -> assertNotEquals(shippedRole.qualificationDigest(), projectRole.qualificationDigest(),
                        "the compiled and project profiles give different digests"));
    }

    @Test
    @DisplayName("the machine configuration leaves the qualification digest equal")
    void machineConfigurationIsOutside() {
        var withDefault = resolve(RoleFixtures.environment()
                .machineConfiguration(new MachineConfiguration(RoleFixtures.HARNESS)));
        var withoutDefault = resolve(RoleFixtures.environment().machineConfiguration(new MachineConfiguration(null)));

        assertEquals(withDefault.qualificationDigest(), withoutDefault.qualificationDigest(),
                "the machine configuration leaves the digest equal");
    }

    @Test
    @DisplayName("another harness's profile leaves the qualification digest equal")
    void otherHarnessIsOutside() {
        var before = resolve(RoleFixtures.environment());
        var other = "z" + Generators.letterStrings(3, 10).next();
        var after = resolve(RoleFixtures.environment().profile(other, HarnessProfile.of(loaded(other,
                ProfileSetKind.PROJECT, "other-launch"))));

        assertEquals(before.qualificationDigest(), after.qualificationDigest(),
                "another harness's profile leaves the digest equal");
    }

    private static EffectiveRole resolve(LoadedProfile profile) {
        return resolve(RoleFixtures.environment().profile(profile.harnessId(), HarnessProfile.of(profile)));
    }

    private static EffectiveRole resolve(RoleFixtures.TestEnvironment environment) {
        var catalog = new RoleCatalog(RoleFixtures.shippedValid(), environment);
        var resolution = catalog.resolve(RoleFixtures.ROLE, RoleAssignment.none());
        return assertInstanceOf(RoleResolution.Defined.class, resolution,
                "the fixture role resolves").role();
    }

    private static LoadedProfile loaded(ProfileSetKind kind, String launch) {
        return loaded(RoleFixtures.HARNESS, kind, launch);
    }

    /**
     * @param harnessId the harness id the document names
     * @param kind      the set the profile was read from
     * @param launch    the launch argv, the one member the documents of this test differ in
     * @return the profile the loader read, with the digest of that document
     */
    private static LoadedProfile loaded(String harnessId, ProfileSetKind kind, String launch) {
        var document = """
                {"harness_id":"%s",
                 "launch":{"argv":["%s"]},
                 "tools":{"ask_user":"ask_user"},
                 "worker":{"eligible":true,"restricted_models":["*"],"idle_wakeups":3},
                 "headless":{
                   "classes":{"writer":{"args":[],"tool_set":"enforced"},
                              "read_only":{"args":[],"tool_set":"advisory"},
                              "zero_tool":{"args":[]}},
                   "model_efforts":{"*":["medium","high"]},
                   "model_tiers":{"frontier":"%s","standard":"%s","fast":"%s"},
                   "context_budget_tokens":400000,
                   "resumability":{"hold":true,"max_hold_seconds":300,
                     "resume":{"argv":["--resume","{{session_id}}"],"session_id":"/session",
                       "max_age_seconds":86400}}}}
                """.formatted(harnessId, launch, RoleFixtures.FRONTIER_MODEL, RoleFixtures.MODEL,
                RoleFixtures.FAST_MODEL);
        var bytes = document.getBytes(StandardCharsets.UTF_8);
        return new LoadedProfile(harnessId, kind, JsonDocument.parse(bytes, harnessId + ".json"), bytes,
                LoadedProfile.State.VERIFIED, null);
    }
}
