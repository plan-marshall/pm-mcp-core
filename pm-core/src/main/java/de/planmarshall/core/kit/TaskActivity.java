/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.kit;

import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * What a task does, which decides its label on the activity axis (PM-SKILL-6): the profile of a plan task, or the review
 * of a review state. A {@link #VERIFICATION} task has no activity and gets no kit.
 *
 * @since 0.1
 */
public enum TaskActivity {

    /** The profile {@code implementation}. */
    IMPLEMENTATION("implementation", "implementation"),

    /** The profile {@code module_testing}. */
    MODULE_TESTING("module_testing", "module-testing"),

    /** The profile {@code integration_testing}. */
    INTEGRATION_TESTING("integration_testing", "integration-testing"),

    /** The profile {@code documentation}. */
    DOCUMENTATION("documentation", "documentation"),

    /** The task of a review state, which no profile names. */
    REVIEW(null, "review"),

    /** The profile {@code verification}. */
    VERIFICATION("verification", null);

    private final @Nullable String profile;

    private final @Nullable String label;

    TaskActivity(@Nullable String profile, @Nullable String label) {
        this.profile = profile;
        this.label = label;
    }

    /** @return the label on the activity axis; empty for a verification */
    public Optional<String> label() {
        return Optional.ofNullable(label);
    }

    /**
     * @param profile the wire name of a plan task's profile
     * @return the activity of that profile; empty for a name no profile has
     */
    public static Optional<TaskActivity> ofProfile(String profile) {
        Objects.requireNonNull(profile, "profile");
        return Arrays.stream(values()).filter(activity -> profile.equals(activity.profile)).findFirst();
    }
}
