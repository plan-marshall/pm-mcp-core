/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.config;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * One active project or active epic as the mark proposal and the pair-in-use refusal read it: the project id (or the
 * epic's title), from which the letters are proposed, and the letters pair the record currently holds, when it holds a
 * mark. An unmarked record has no pair and therefore takes none; its id still takes part in dropping the shared leading
 * words of the proposal.
 *
 * @param id      the project id or the epic title
 * @param letters the letters pair in use; {@code null} when the active project or epic carries no mark
 * @since 0.1
 */
public record ActiveIdentity(String id, @Nullable String letters) {

    /** @throws NullPointerException if the id is {@code null} */
    public ActiveIdentity {
        Objects.requireNonNull(id, "id");
    }
}
