/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Who has an item switched on (PM-SKILL-6): a project, or one epic of a project.
 *
 * @param projectId the project
 * @param epicId    the epic of the project, or {@code null} where the project itself uses the item
 * @since 0.1
 */
public record KitItemUser(String projectId, @Nullable String epicId) {

    /**
     * @throws NullPointerException if the project is {@code null}
     */
    public KitItemUser {
        Objects.requireNonNull(projectId, "projectId");
    }

    /**
     * @param projectId the project whose whitelist holds the item
     * @return the project as a user
     */
    public static KitItemUser project(String projectId) {
        return new KitItemUser(projectId, null);
    }

    /**
     * @param projectId the project of the epic
     * @param epicId    the epic whose selection holds the item
     * @return the epic as a user
     */
    public static KitItemUser epic(String projectId, String epicId) {
        return new KitItemUser(projectId, Objects.requireNonNull(epicId, "epicId"));
    }

    /** @return the user as an operator reads it */
    public String text() {
        return epicId == null ? "project '%s'".formatted(projectId)
                : "epic '%s' of project '%s'".formatted(epicId, projectId);
    }
}
