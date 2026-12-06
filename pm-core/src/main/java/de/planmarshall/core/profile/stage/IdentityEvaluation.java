/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile.stage;

import org.jspecify.annotations.Nullable;

import de.planmarshall.core.profile.ProfileRefusal;
import de.planmarshall.core.profile.SupportedVersions;
import de.planmarshall.core.profile.VerificationStages;

/**
 * The stage {@code identity} evaluated (PM-CLIENT-5, Harness Profiles § Profile Verification, row {@code identity}): the
 * version the serving program's probe printed against the version the profile's {@code headless.supported_versions}
 * requires.
 * <p>
 * Only the version is compared, never the probe's whole output: the runner reads the version out of the untrusted text
 * and hands it here. The required value is the profile's range, so an exact version is the range {@code =x.y.z} and a
 * harness inside {@code >=2.0.0 <3.0.0} passes at any of its versions. A probe that printed no version leaves it
 * {@code null}, which is a mismatch and never a pass.
 *
 * @param requiredVersion the version, or version range, the profile requires
 * @param observedVersion the version the probe printed; {@code null} when it printed none
 * @since 0.1
 */
public record IdentityEvaluation(String requiredVersion, @Nullable String observedVersion) implements StageEvaluation {

    /**
     * @throws NullPointerException     if the required version is {@code null}
     * @throws IllegalArgumentException if a version is blank, longer than 64 characters or carries a control character
     * @throws ProfileRefusal           if the required value is no version and no valid range
     */
    public IdentityEvaluation {
        Observations.token(requiredVersion, "requiredVersion", Observations.MAX_NAME);
        SupportedVersions.parse(requiredVersion, "identity", "required_version");
        if (observedVersion != null) {
            Observations.token(observedVersion, "observedVersion", Observations.MAX_NAME);
        }
    }

    @Override
    public String stage() {
        return VerificationStages.IDENTITY;
    }

    /** @return whether the probe printed a version the required range contains */
    public boolean matched() {
        if (observedVersion == null) {
            return false;
        }
        try {
            return SupportedVersions.parse(requiredVersion, "identity", "required_version").contains(observedVersion);
        } catch (IllegalArgumentException | ProfileRefusal _) {
            return false;
        }
    }

    @Override
    public StageStatus status() {
        return matched() ? StageStatus.PASSED : StageStatus.FAILED;
    }

    @Override
    public String code() {
        return matched() ? "version_probe_matched" : "version_probe_mismatched";
    }
}
