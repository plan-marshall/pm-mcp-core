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
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Who brought an item to the machine (PM-SKILL-6): the release ({@code shipped}), the operator for the machine
 * ({@code machine}) or one project ({@code project:<project_id>}).
 *
 * @param value the origin's wire text
 * @since 0.1
 */
public record KitOrigin(String value) {

    private static final String PROJECT_PREFIX = "project:";
    private static final Pattern PROJECT = Pattern.compile("^project:[a-z0-9][a-z0-9-]{1,62}[a-z0-9]$");

    /** An item of the release. */
    public static final KitOrigin SHIPPED = new KitOrigin("shipped");

    /** An item the operator added for the machine. */
    public static final KitOrigin MACHINE = new KitOrigin("machine");

    /**
     * @throws KitRefusal if the text names no origin
     */
    public KitOrigin {
        Objects.requireNonNull(value, "value");
        if (!"shipped".equals(value) && !"machine".equals(value) && !PROJECT.matcher(value).matches()) {
            throw KitRefusal.item("the origin is neither 'shipped', 'machine' nor 'project:<project_id>'");
        }
    }

    /**
     * @param projectId the project that brought the item
     * @return the origin
     * @throws KitRefusal if the text is no project id
     */
    public static KitOrigin project(String projectId) {
        return new KitOrigin(PROJECT_PREFIX + Objects.requireNonNull(projectId, "projectId"));
    }

    /** @return the project that brought the item; empty for another origin */
    public Optional<String> projectId() {
        return value.startsWith(PROJECT_PREFIX) ? Optional.of(value.substring(PROJECT_PREFIX.length()))
                : Optional.empty();
    }
}
