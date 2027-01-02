/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.time.Instant;
import java.util.Objects;

/**
 * The last recorded push of a plan's branch, the status member {@code branch_pushed_at} (Workflow DSL,
 * {@code git.commit_and_push}): the instant of the push and the commit it pushed.
 *
 * @param at      when the push succeeded
 * @param headSha the commit that was pushed
 * @since 0.1
 */
public record BranchPush(Instant at, String headSha) {

    /** @throws NullPointerException if a value is {@code null} */
    public BranchPush {
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(headSha, "headSha");
    }
}
