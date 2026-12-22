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

import java.util.Arrays;
import java.util.Optional;

/**
 * What a registered item is (PM-SKILL-6).
 *
 * @since 0.1
 */
public enum KitItemKind {

    /** Text a worker reads: a {@code SKILL.md} with its supporting files. */
    SKILL("skill"),

    /** An MCP server whose tools a worker may call. */
    SERVER("server");

    private final String wire;

    KitItemKind(String wire) {
        this.wire = wire;
    }

    /** @return the kind's wire name */
    public String wire() {
        return wire;
    }

    /**
     * @param wire a wire name
     * @return the kind of that name; empty if there is none
     */
    public static Optional<KitItemKind> ofWire(String wire) {
        return Arrays.stream(values()).filter(kind -> kind.wire.equals(wire)).findFirst();
    }
}
