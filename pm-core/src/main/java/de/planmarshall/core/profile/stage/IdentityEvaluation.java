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

import de.planmarshall.core.profile.VerificationStages;

/**
 * The stage {@code identity} evaluated (PM-CLIENT-5, Harness Profiles § Profile Verification, row {@code identity}): the
 * version the serving program's probe printed against the version the profile's {@code headless.supported_versions}
 * requires.
 * <p>
 * Only the version is compared, never the probe's whole output: the runner reads the version out of the untrusted text
 * and hands it here. A probe that printed no version leaves it {@code null}, which is a mismatch and never a pass.
 *
 * @param requiredVersion the version the profile requires
 * @param observedVersion the version the probe printed; {@code null} when it printed none
 * @since 0.1
 */
public record IdentityEvaluation(String requiredVersion, @Nullable String observedVersion) implements StageEvaluation {

    /**
     * @throws NullPointerException     if the required version is {@code null}
     * @throws IllegalArgumentException if a version is blank, longer than 64 characters or carries a control character
     */
    public IdentityEvaluation {
        Observations.token(requiredVersion, "requiredVersion", Observations.MAX_NAME);
        if (observedVersion != null) {
            Observations.token(observedVersion, "observedVersion", Observations.MAX_NAME);
        }
    }

    @Override
    public String stage() {
        return VerificationStages.IDENTITY;
    }

    /** @return whether the probe printed the required version */
    public boolean matched() {
        return requiredVersion.equals(observedVersion);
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
