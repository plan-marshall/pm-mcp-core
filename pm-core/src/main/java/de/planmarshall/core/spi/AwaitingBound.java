/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * One reference to a {@link BoundSource} in a row of the bounds of the awaiting primitives (PM-WF-8).
 *
 * @param source the source the bound of the wait comes from
 * @param name the counter or deadline key the specification gives the source, or the anchor of the specification
 *        section that states it; {@code null} or blank for a source that takes none
 * @since 0.1
 */
public record AwaitingBound(BoundSource source, @Nullable String name) {

    /**
     * @throws NullPointerException if the source is {@code null}
     */
    public AwaitingBound {
        Objects.requireNonNull(source, "source");
    }

    /**
     * @param source the source the bound of the wait comes from
     */
    public AwaitingBound(BoundSource source) {
        this(source, null);
    }
}
