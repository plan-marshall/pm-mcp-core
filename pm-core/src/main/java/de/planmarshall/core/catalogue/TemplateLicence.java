/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.catalogue;

import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.kit.LicenceReadFrom;

/**
 * The licence a server template states of its server (Domain Extensions § Local MCP Server Templates, PM-SVC-3). The
 * runtime finds no text of a local server that names its licence, so the record states it. A record whose licence is not
 * stated carries none of these, so a stated licence always has its name, unlike the licence of the kit registry.
 *
 * @param name         the licence's name
 * @param notice       the notice to keep, or {@code null}
 * @param reservedName a name the licence forbids to use, or {@code null}
 * @param readFrom     what the licence was read from
 * @since 0.1
 */
@Builder
public record TemplateLicence(String name, @Nullable String notice, @Nullable String reservedName,
LicenceReadFrom readFrom) {

    /**
     * @throws NullPointerException if the name or what the licence was read from is {@code null}
     */
    public TemplateLicence {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(readFrom, "readFrom");
    }
}
