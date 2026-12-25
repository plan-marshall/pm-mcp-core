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

import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * One tool of a server of the bound set that the whitelist allows (PM-SKILL-6, PM-SVC-3).
 *
 * @param name        the server's name of the tool
 * @param labels      the labels that narrow the server's for this tool; {@code null} where it has the server's alone
 * @param schemaBytes the UTF-8 bytes of the tool's schema and description that stay resident in a worker
 * @since 0.1
 */
public record BoundTool(String name, @Nullable ItemLabels labels, long schemaBytes) {

    /**
     * @throws NullPointerException     if the name is {@code null}
     * @throws IllegalArgumentException if the name is blank or the byte count is negative
     */
    public BoundTool {
        if (Objects.requireNonNull(name, "name").isBlank()) {
            throw new IllegalArgumentException("A tool names itself");
        }
        if (schemaBytes < 0) {
            throw new IllegalArgumentException("The tool '%s' has a negative byte count".formatted(name));
        }
    }

    /** @return the labels that narrow the server's; empty where the tool has the server's alone */
    public Optional<ItemLabels> narrowing() {
        return Optional.ofNullable(labels);
    }
}
