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
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.profile.LoadedProfile;
import de.planmarshall.core.profile.ProfileSetKind;

/**
 * The guard of PM-WATCH-DISP-88, as far as this repository can show it: the qualification digest binds the profile
 * document a role's workers load, never another document. The same role resolved under a compiled, a machine and a
 * project profile of one {@code harness_id} gives three qualification digests, each carrying the digest of the document
 * its set resolves; a changed profile of another harness leaves the digest equal (the matched control).
 * <p>
 * Two parts of the watch's guard are not modelled in this repository and are listed there as owed: the connection
 * overrides of {@code machine-config.json} are a member of that store's {@code harness_profiles} block that
 * {@link MachineConfiguration} does not project, so no test here can change one; and the launched worker's job record,
 * whose worker block {@code LaunchComposer} of {@code pm-runtime} composes, does not yet carry {@code profile_digest}
 * ({@code PM-WATCH-JOB-46}). The shape guard below is what this repository can show of the first point: the machine
 * configuration the role reads carries only its default harness, so no member of it can enter the digest without
 * failing this test.
 */
@EnableGeneratorController
@DisplayName("The qualification digest binds the harness profile")
class RoleProfileDigestGuardTest {

    @BeforeEach
    void reseedFixtures() {
        RoleFixtures.reseed();
    }

    static Stream<Arguments> resolutions() {
        return Stream.of(
                Arguments.of(ProfileSetKind.SHIPPED, "compiled-launch"),
                Arguments.of(ProfileSetKind.MACHINE, "machine-launch"),
                Arguments.of(ProfileSetKind.PROJECT, "project-launch"));
    }

    @ParameterizedTest(name = "{0} profile")
    @MethodSource("resolutions")
    @DisplayName("each set resolution carries the digest of its own document")
    void resolutionCarriesItsDocumentDigest(ProfileSetKind kind, String launch) {
        var loaded = RoleFixtures.loaded(kind, launch);
        var role = resolve(loaded);

        assertEquals(loaded.digest(), role.profileDigest(),
                "the resolution carries the digest of its document");
    }

    @Test
    @DisplayName("the three set resolutions give three qualification digests")
    void threeResolutionsAreDistinct() {
        var compiled = resolve(RoleFixtures.loaded(ProfileSetKind.SHIPPED, "compiled-launch"));
        var machine = resolve(RoleFixtures.loaded(ProfileSetKind.MACHINE, "machine-launch"));
        var project = resolve(RoleFixtures.loaded(ProfileSetKind.PROJECT, "project-launch"));

        assertAll(
                () -> assertNotEquals(compiled.qualificationDigest(), machine.qualificationDigest(),
                        "the compiled and machine profiles give different digests"),
                () -> assertNotEquals(machine.qualificationDigest(), project.qualificationDigest(),
                        "the machine and project profiles give different digests"),
                () -> assertNotEquals(compiled.qualificationDigest(), project.qualificationDigest(),
                        "the compiled and project profiles give different digests"));
    }

    @Test
    @DisplayName("another harness's profile leaves the qualification digest equal")
    void otherHarnessIsOutside() {
        var before = resolve(RoleFixtures.environment());
        var other = "z" + Generators.letterStrings(3, 10).next();
        var after = resolve(RoleFixtures.environment().profile(other, HarnessProfile.of(RoleFixtures.loaded(other,
                ProfileSetKind.PROJECT, "other-launch"))));

        assertEquals(before.qualificationDigest(), after.qualificationDigest(),
                "another harness's profile leaves the digest equal");
    }

    @Test
    @DisplayName("the machine configuration carries no profile fact")
    void machineConfigurationCarriesNoProfileFact() {
        var components = Arrays.stream(MachineConfiguration.class.getRecordComponents())
                .map(RecordComponent::getName).toList();

        assertEquals(List.of("defaultHarness"), components,
                "the machine configuration carries only the default harness");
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
}
