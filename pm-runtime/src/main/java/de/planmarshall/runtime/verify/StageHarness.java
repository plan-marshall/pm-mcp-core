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
import java.util.Set;
import lombok.Builder;

import de.planmarshall.core.id.HarnessId;

/**
 * The harness facts the five process stages of the standard list are built from (PM-CLIENT-5, Harness Profiles § Profile
 * Verification): the executable the scan found, the argument vectors of its version probe and its headless worker, the
 * version the profile requires, and the signals, activity kinds and usage figures the profile declares.
 *
 * @param harnessId         the id of the profile, the {@code harness_id} of the schema
 * @param executable        the absolute path of the executable
 * @param versionArguments  the arguments of the version probe, after the executable
 * @param headlessArguments the arguments of a headless worker run, after the executable and before the task
 * @param requiredVersion   the version the profile requires
 * @param declaredSignals   the environment variable names the profile declares as its signals
 * @param declaredEvents    the activity kinds the profile declares; not empty
 * @param usageFigures      the usage figures the profile declares
 * @since 0.1
 */
@Builder
public record StageHarness(String harnessId, Path executable, List<String> versionArguments,
List<String> headlessArguments, String requiredVersion, Set<String> declaredSignals,
Set<String> declaredEvents, Set<String> usageFigures) {

    /**
     * @throws NullPointerException     if a non-nullable component is {@code null}
     * @throws IllegalArgumentException if the harness id does not match the profile schema, the executable is not
     *                                  absolute, the required version is blank, or the profile declares no activity kind
     */
    public StageHarness {
        Objects.requireNonNull(harnessId, "harnessId");
        if (!HarnessId.matches(harnessId)) {
            throw new IllegalArgumentException("Not a harness id: " + harnessId);
        }
        Objects.requireNonNull(executable, "executable");
        if (!executable.isAbsolute()) {
            throw new IllegalArgumentException("A stage harness runs an absolute executable: " + executable);
        }
        versionArguments = List.copyOf(Objects.requireNonNull(versionArguments, "versionArguments"));
        headlessArguments = List.copyOf(Objects.requireNonNull(headlessArguments, "headlessArguments"));
        Objects.requireNonNull(requiredVersion, "requiredVersion");
        if (requiredVersion.isBlank()) {
            throw new IllegalArgumentException("A stage harness names the version it requires");
        }
        declaredSignals = Set.copyOf(Objects.requireNonNull(declaredSignals, "declaredSignals"));
        declaredEvents = Set.copyOf(Objects.requireNonNull(declaredEvents, "declaredEvents"));
        if (declaredEvents.isEmpty()) {
            throw new IllegalArgumentException("A stage harness declares at least one activity kind");
        }
        usageFigures = Set.copyOf(Objects.requireNonNull(usageFigures, "usageFigures"));
    }

    /** @return the directory the harness's jobs run in, the executable's own directory */
    public Path workingDirectory() {
        var parent = executable.getParent();
        return parent != null ? parent : executable;
    }
}
