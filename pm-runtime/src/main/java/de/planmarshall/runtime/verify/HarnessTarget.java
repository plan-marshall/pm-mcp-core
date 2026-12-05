/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.verify;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

import lombok.Builder;

import de.planmarshall.core.id.HarnessId;
import de.planmarshall.core.profile.SupportedVersions;

/**
 * One harness as the scan probes it (PM-CLIENT-5, Harness Profiles § Harness Scan): the profile's harness id, display
 * name and install hint, the executable the scan found, the argument vectors of its three probes, its supported version
 * range and whether the profile may serve workers.
 * <p>
 * The target is the scan's input, not its result: the {@link HarnessScanner} probes the executable and builds the
 * {@link de.planmarshall.core.profile.HarnessCandidate} from what the version probe answered.
 *
 * @param harnessId         the id of the profile, the {@code harness_id} of the schema
 * @param displayName       the profile's display name
 * @param executable        the absolute path of the executable the scan found
 * @param versionArguments  the arguments of the version probe, after the executable
 * @param loginArguments    the arguments of the login probe, after the executable
 * @param modelsArguments   the arguments of the models probe, after the executable
 * @param supportedVersions the profile's {@code headless.supported_versions} range
 * @param workerEligible    whether the profile may serve workers at all
 * @param installHint       how to install the harness, the profile's {@code headless.install_hint}
 * @since 0.1
 */
@Builder
public record HarnessTarget(String harnessId, String displayName, Path executable, List<String> versionArguments,
        List<String> loginArguments, List<String> modelsArguments, String supportedVersions, boolean workerEligible,
        String installHint) {

    /**
     * @throws NullPointerException     if a non-nullable component is {@code null}
     * @throws IllegalArgumentException if the harness id does not match the profile schema, a name is blank, or the
     *                                  executable is not absolute
     */
    public HarnessTarget {
        Objects.requireNonNull(harnessId, "harnessId");
        if (!HarnessId.matches(harnessId)) {
            throw new IllegalArgumentException("Not a harness id: " + harnessId);
        }
        requireName(displayName, "display name");
        requireName(installHint, "install hint");
        Objects.requireNonNull(executable, "executable");
        if (!executable.isAbsolute()) {
            throw new IllegalArgumentException("A probe runs an absolute executable: " + executable);
        }
        versionArguments = List.copyOf(Objects.requireNonNull(versionArguments, "versionArguments"));
        loginArguments = List.copyOf(Objects.requireNonNull(loginArguments, "loginArguments"));
        modelsArguments = List.copyOf(Objects.requireNonNull(modelsArguments, "modelsArguments"));
        Objects.requireNonNull(supportedVersions, "supportedVersions");
    }

    /**
     * @param version the version the probe printed
     * @return whether the version lies in the profile's supported range
     * @throws IllegalArgumentException if the version or the range does not parse
     */
    public boolean supports(String version) {
        return SupportedVersions.parse(supportedVersions, harnessId, "headless.supported_versions").contains(version);
    }

    /** @return the directory the version probe runs in, the executable's own directory */
    public Path workingDirectory() {
        var parent = executable.getParent();
        return parent != null ? parent : executable;
    }

    private static void requireName(String value, String name) {
        Objects.requireNonNull(value, "The harness " + name);
        if (value.isBlank()) {
            throw new IllegalArgumentException("A harness carries its " + name + ": " + value);
        }
    }
}
