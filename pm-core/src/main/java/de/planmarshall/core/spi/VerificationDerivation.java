/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import java.util.List;
import java.util.Objects;

/**
 * The port through which the task derivation asks the project's build map for the verification commands of a task's
 * declared paths ({@code derive-verification}, Domain Extensions § Module Discovery, Build Map).
 * <p>
 * The port lives in {@code pm-core}; the engine's {@code derive-verification} is
 * {@link de.planmarshall.core.discovery.DeriveVerification}, and the adapter that wraps it behind this port and its
 * wiring to the build map are owed to {@code plan-marshall-mcp} ({@code doc/plans/owed-outside.adoc}).
 * The second derivation over the declared paths plus a task's {@code target_files}
 * ({@code plan.describe-tasks}, {@code plan.revise-tasks}) and the Q-Gate of the plan read through the same port. A
 * refusal of the build map is a value of {@link Refused}, naming
 * {@link Refused#BUILD_MAP_UNSEEDED} or {@link Refused#BUILD_MAP_INVALID}; it is never an exception the derivation
 * catches.
 *
 * @since 0.1
 */
public interface VerificationDerivation {

    /**
     * Derives the verification commands over the declared paths.
     *
     * @param declaredPaths the task's declared paths, in order
     * @return the commands with the unverified paths, or the build map's refusal
     * @throws NullPointerException if the list or an entry is {@code null}
     */
    Outcome derive(List<String> declaredPaths);

    /** The result of one derivation call. */
    sealed interface Outcome permits Derived, Refused {
    }

    /**
     * The derived commands and the declared paths that derive no verification.
     * <p>
     * {@code unverified} is {@code derive-verification}'s own list: a path no route of the build map claims, and a
     * build-neutral path whose domain declares no validating verb. It is carried, never dropped, so the task derivation
     * can refuse a deliverable none of whose paths is verified and name the paths of one that is verified in part.
     *
     * @param commands   the commands, in order
     * @param unverified the declared paths that derive no verification, in the derivation's order
     * @since 0.1
     */
    record Derived(List<String> commands, List<String> unverified) implements Outcome {

        /**
         * @throws NullPointerException if a list or an entry is {@code null}
         */
        public Derived {
            commands = List.copyOf(Objects.requireNonNull(commands, "commands"));
            unverified = List.copyOf(Objects.requireNonNull(unverified, "unverified"));
        }

        /**
         * The derivation of paths that are all verified.
         *
         * @param commands the commands, in order
         * @throws NullPointerException if the list or an entry is {@code null}
         */
        public Derived(List<String> commands) {
            this(commands, List.of());
        }
    }

    /**
     * The build map refused the derivation.
     *
     * @param reason {@link #BUILD_MAP_UNSEEDED} or {@link #BUILD_MAP_INVALID}
     * @since 0.1
     */
    record Refused(String reason) implements Outcome {

        /** The build map holds no entry for the project yet. */
        public static final String BUILD_MAP_UNSEEDED = "build_map_unseeded";

        /** The build map cannot be read or is invalid. */
        public static final String BUILD_MAP_INVALID = "build_map_invalid";

        /**
         * @param reason the refusal reason
         * @throws NullPointerException     if the reason is {@code null}
         * @throws IllegalArgumentException if the reason is neither of the two build map refusals
         */
        public Refused {
            Objects.requireNonNull(reason, "reason");
            if (!BUILD_MAP_UNSEEDED.equals(reason) && !BUILD_MAP_INVALID.equals(reason)) {
                throw new IllegalArgumentException("Not a build map refusal: " + reason);
            }
        }
    }
}
