/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import java.util.Objects;

import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The context of a plan's process tree at the moment of reading (Runtime &amp; Interaction Model § The Plan's Process
 * as a Structure): the project and its display name, the epic and its title, the activity derived from the operator's
 * pause record, the tokens used so far with their split and coverage, and the instance version in force.
 *
 * @param project         the project and its display name
 * @param epic            the epic and its title; {@code null} when the plan is not orchestrated by an epic
 * @param activity        the activity of the plan, {@code running}, {@code pausing} or {@code paused}; {@code null}
 *                        for a terminal plan
 * @param tokens          the plan's tokens so far
 * @param instanceVersion the instance version in force
 * @since 0.1
 */
@Builder
public record ProcessContext(Project project, @Nullable Epic epic, @Nullable String activity, PlanTokens tokens,
        int instanceVersion) {

    /**
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if the instance version is below 1
     */
    public ProcessContext {
        Objects.requireNonNull(project, "project");
        Objects.requireNonNull(tokens, "tokens");
        if (instanceVersion < 1) {
            throw new IllegalArgumentException("the instance version is at least 1: " + instanceVersion);
        }
    }

    /**
     * The project of the plan.
     *
     * @param id          the project id
     * @param displayName the project's display name
     * @since 0.1
     */
    public record Project(String id, String displayName) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if either value is blank
         */
        public Project {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(displayName, "displayName");
            if (id.isBlank() || displayName.isBlank()) {
                throw new IllegalArgumentException("the project id and display name must not be blank");
            }
        }
    }

    /**
     * The epic of the plan.
     *
     * @param id    the epic id
     * @param title the epic's title
     * @since 0.1
     */
    public record Epic(String id, String title) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if either value is blank
         */
        public Epic {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(title, "title");
            if (id.isBlank() || title.isBlank()) {
                throw new IllegalArgumentException("the epic id and title must not be blank");
            }
        }
    }
}
