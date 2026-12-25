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

import java.util.HashSet;
import java.util.List;
import java.util.Objects;

/**
 * An MCP server of the bound set with the tools its whitelist allows (PM-SKILL-6, PM-SVC-3). A task gets tools of a
 * server, never the server.
 *
 * @param item   the item, whose id is the {@code server_id}
 * @param digest the digest of the server's tool list
 * @param tools  the allowed tools
 * @since 0.1
 */
public record BoundServer(KitItem item, String digest, List<BoundTool> tools) implements BoundItem {

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if two tools have one upstream name
     */
    public BoundServer {
        Objects.requireNonNull(item, "item");
        Objects.requireNonNull(digest, "digest");
        tools = List.copyOf(Objects.requireNonNull(tools, "tools"));
        var names = new HashSet<String>();
        for (var tool : tools) {
            var name = UpstreamToolName.of(item.id(), tool.name());
            if (!names.add(name)) {
                throw new IllegalArgumentException("Two tools have the upstream name '%s'".formatted(name));
            }
        }
    }

    /**
     * @param tool a tool of the server
     * @return the name the tool is offered to a worker under
     */
    public String upstreamName(BoundTool tool) {
        return UpstreamToolName.of(item.id(), tool.name());
    }
}
