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

import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

/**
 * The name a server's tool is offered to a worker under (PM-SVC-3): {@code pm_up_<server_id>_<tool>}, every character of
 * the tool's name outside {@code [a-z0-9_]} replaced by {@code _}.
 *
 * @since 0.1
 */
@UtilityClass
public class UpstreamToolName {

    /** The most characters of an upstream tool name, its prefix included. */
    public static final int MAX_LENGTH = 64;

    /** The prefix of every upstream tool name. */
    public static final String PREFIX = "pm_up_";

    private static final Pattern OUTSIDE_NAME = Pattern.compile("[^a-z0-9_]");

    /**
     * @param serverId the server's id
     * @param tool     the server's name of the tool
     * @return the upstream name; its length is not checked here
     */
    public static String of(String serverId, String tool) {
        return PREFIX + serverId + "_" + OUTSIDE_NAME.matcher(tool).replaceAll("_");
    }
}
