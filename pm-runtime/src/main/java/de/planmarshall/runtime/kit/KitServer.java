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

import java.util.List;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What a registered item of kind {@code server} has beyond every item (PM-SVC-3). Its {@code server_id} is the item's
 * id and its address or template the item's source.
 *
 * @param authenticated         whether the server is called with a credential, under the key {@code mcp-<server_id>}
 * @param connectTimeoutSeconds the connect timeout of a call, or {@code null} for the runtime's default
 * @param readTimeoutSeconds    the read timeout of a call, or {@code null} for the runtime's default
 * @param tools                 the fetched tool list, each tool name once
 * @since 0.1
 */
@Builder
public record KitServer(boolean authenticated, @Nullable Integer connectTimeoutSeconds,
@Nullable Integer readTimeoutSeconds, List<KitTool> tools) {

    /** The lowest call timeout, in seconds. */
    static final int MIN_TIMEOUT_SECONDS = 1;

    /**
     * @throws NullPointerException if the tool list is {@code null}
     * @throws KitRefusal           if a timeout is below one second or a tool is named twice
     */
    public KitServer {
        requireTimeout(connectTimeoutSeconds, "connect");
        requireTimeout(readTimeoutSeconds, "read");
        tools = List.copyOf(Objects.requireNonNull(tools, "tools"));
        if (tools.stream().map(KitTool::name).distinct().count() != tools.size()) {
            throw KitRefusal.item("the tool list names a tool twice");
        }
    }

    private static void requireTimeout(@Nullable Integer seconds, String name) {
        if (seconds != null && seconds < MIN_TIMEOUT_SECONDS) {
            throw KitRefusal.item("the %s timeout is below %d second".formatted(name, MIN_TIMEOUT_SECONDS));
        }
    }
}
