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
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.role.corpus.JsonValue.JsonObject;

/**
 * One tool of a server as its tool list was fetched and screened (PM-SVC-3).
 *
 * @param name         the server's name of the tool
 * @param description  the tool's description, or {@code null} where the server gives none
 * @param inputSchema  the JSON Schema of the tool's input
 * @param outputSchema the JSON Schema of the tool's result, or {@code null} where the server gives none
 * @param annotations  the server's annotations of the tool, or {@code null} where it gives none
 * @since 0.1
 */
@Builder(toBuilder = true)
public record KitTool(String name, @Nullable String description, JsonObject inputSchema,
@Nullable JsonObject outputSchema, @Nullable JsonObject annotations) {

    /**
     * @throws NullPointerException if the name or the input schema is {@code null}
     * @throws KitRefusal           if the name is blank
     */
    public KitTool {
        if (Objects.requireNonNull(name, "name").isBlank()) {
            throw KitRefusal.item("a tool names itself");
        }
        Objects.requireNonNull(inputSchema, "inputSchema");
    }
}
