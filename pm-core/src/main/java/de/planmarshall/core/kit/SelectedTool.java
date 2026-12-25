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

import java.util.List;
import java.util.Objects;

/**
 * An upstream tool of a task's kit (PM-SKILL-6, PM-SVC-3).
 *
 * @param server  the server of the tool
 * @param tool    the tool
 * @param matches the labels that matched: on an axis the tool narrows its own, else the server's
 * @since 0.1
 */
public record SelectedTool(BoundServer server, BoundTool tool, List<LabelMatch> matches) implements KitSelection {

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public SelectedTool {
        Objects.requireNonNull(server, "server");
        Objects.requireNonNull(tool, "tool");
        matches = List.copyOf(Objects.requireNonNull(matches, "matches"));
    }

    @Override
    public String id() {
        return server.upstreamName(tool);
    }

    @Override
    public long countedBytes() {
        return tool.schemaBytes();
    }
}
