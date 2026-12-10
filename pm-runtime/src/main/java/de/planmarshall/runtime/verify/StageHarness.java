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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.id.HarnessId;
import de.planmarshall.core.profile.ProfileRefusal;
import de.planmarshall.core.profile.SupportedVersions;
import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.role.RoleClass;

/**
 * The harness facts the five process stages of the standard list are built from (PM-CLIENT-5, Harness Profiles § Profile
 * Verification): the executable the scan found, the argument vectors of its version probe and its headless worker, the
 * version the profile requires, and the signals, activity kinds and usage figures the profile declares.
 * <p>
 * The declared activity kinds and the required version are the two profile values an evaluator would otherwise read
 * unchecked: a kind outside {@link VerificationStages#EVENT_KINDS} and a required version that is no range would throw in
 * the middle of a run, from an evaluator the runner had already started. The record therefore refuses them here, where
 * the profile enters the run, so a run that cannot be evaluated is refused before its first stage starts.
 *
 * @param harnessId         the id of the profile, the {@code harness_id} of the schema
 * @param executable        the absolute path of the executable
 * @param versionArguments  the arguments of the version probe, after the executable
 * @param headlessArguments the arguments of a headless worker run, after the executable and before the task
 * @param requiredVersion   the version the profile requires
 * @param declaredSignals   the environment variable names the profile declares as its signals
 * @param declaredEvents    the activity kinds the profile declares; not empty
 * @param usageFigures      the usage figures the profile declares
 * @param classArguments    the per-class arguments the harness appends to the headless base arguments, one entry per
 *                          class it runs; empty when the harness declares none, so every class runs the base arguments
 * @param resumeArguments   the arguments of the resume form the draft declares ({@code headless.resumability.resume
 *                          .argv}), with exactly one {@value #SESSION_ID_PLACEHOLDER} token that the stage replaces by the
 *                          session id the first job returned; {@code null} when the draft declares no resume form
 * @throws ProfileRefusal if a declared activity kind is outside the closed vocabulary, or the required version is no
 *                        valid range
 * @since 0.1
 */
@Builder
public record StageHarness(String harnessId, Path executable, List<String> versionArguments,
List<String> headlessArguments, String requiredVersion, Set<String> declaredSignals,
Set<String> declaredEvents, Set<String> usageFigures, Map<RoleClass, List<String>> classArguments,
@Nullable List<String> resumeArguments) {

    /** The token of a declared resume form that the stage replaces by the session id of the first job. */
    public static final String SESSION_ID_PLACEHOLDER = "{{session_id}}";

    /**
     * @throws NullPointerException     if a non-nullable component is {@code null}
     * @throws IllegalArgumentException if the harness id does not match the profile schema, the executable is not
     *                                  absolute, the required version is blank, the profile declares no activity kind, or
     *                                  a declared resume form does not carry the session-id token exactly once
     * @throws ProfileRefusal           if a declared activity kind is outside the closed vocabulary, or the required
     *                                  version is no range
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
        for (var kind : declaredEvents) {
            if (!VerificationStages.EVENT_KINDS.contains(kind)) {
                throw ProfileRefusal.invalid(harnessId, "/headless/events", "Not an activity kind: " + kind);
            }
        }
        SupportedVersions.parse(requiredVersion, harnessId, "/headless/supported_versions");
        usageFigures = Set.copyOf(Objects.requireNonNull(usageFigures, "usageFigures"));
        classArguments = classArguments == null ? Map.of() : Map.copyOf(classArguments);
        resumeArguments = resumeArguments == null ? null : List.copyOf(resumeArguments);
        if (resumeArguments != null && resumeArguments.stream()
                .mapToLong(argument -> occurrences(argument, SESSION_ID_PLACEHOLDER)).sum() != 1) {
            throw new IllegalArgumentException("A resume form names the session id exactly once: " + resumeArguments);
        }
    }

    /** @return how often the token occurs in the argument, so one argument cannot carry it twice */
    private static long occurrences(String argument, String token) {
        var count = 0L;
        for (var index = argument.indexOf(token); index >= 0; index = argument.indexOf(token, index + token.length())) {
            count++;
        }
        return count;
    }

    /**
     * @param roleClass a role class
     * @return the base headless arguments with the class's own arguments appended, or the base arguments when the class
     *         declares none
     */
    public List<String> argumentsFor(RoleClass roleClass) {
        var own = classArguments.get(roleClass);
        if (own == null || own.isEmpty()) {
            return headlessArguments;
        }
        var combined = new ArrayList<>(headlessArguments);
        combined.addAll(own);
        return List.copyOf(combined);
    }

    /** @return whether the draft declares a resume form the stage can run */
    public boolean resumeDeclared() {
        return resumeArguments != null;
    }

}
