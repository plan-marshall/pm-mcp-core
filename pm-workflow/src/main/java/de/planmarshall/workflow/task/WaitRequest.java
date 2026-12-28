/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.task;

import java.util.Objects;
import java.util.regex.Pattern;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.id.RoleName;
import de.planmarshall.core.queue.QueueTaskRecord;

/**
 * What a worker's {@code pm_wait} asks the task protocol: a task of the caller's role, for the caller's generation.
 * <p>
 * The generation's digest and the role's current digest are both named. They differ after an artifact edit or an
 * assignment change: the generation is then offered no new task and ends, so a task queued before the edit goes to a
 * generation started with the new configuration.
 *
 * @param generationId     the caller's generation, {@code l-} and 16 hex digits
 * @param role             the role whose task the worker takes
 * @param generationDigest the digest the generation was started with
 * @param roleDigest       the role's current digest at the offer
 * @param reOfferBudget    the re-offer budget of the state whose task the worker takes; a caller passes
 *                         {@link #RE_OFFER_BUDGET}, the one value of every task
 * @since 0.1
 */
@Builder
public record WaitRequest(String generationId, String role, String generationDigest, String roleDigest,
int reOfferBudget) {

    /**
     * The compiled re-offer budget of every queue task (Timeouts &amp; Budgets § Re-offer budget): {@value}
     * re-offers after an attempt that ended without a result. The value is fixed; the calls that take the budget as
     * an argument are handed this constant, and the plan's counter {@code re_offers.<task>} names it as its cap.
     */
    public static final int RE_OFFER_BUDGET = 3;

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the generation, the role or a digest breaks its form, or the budget is
     *                                  negative
     */
    public WaitRequest {
        Objects.requireNonNull(generationId, "generationId");
        if (!Pattern.matches("l-[0-9a-f]{16}", generationId)) {
            throw new IllegalArgumentException("Not a generation (l- and 16 hex digits): " + generationId);
        }
        Objects.requireNonNull(role, "role");
        if (!RoleName.matches(role)) {
            throw new IllegalArgumentException("Not a role name: " + role);
        }
        requireDigest(generationDigest, "generationDigest");
        requireDigest(roleDigest, "roleDigest");
        if (reOfferBudget < 0) {
            throw new IllegalArgumentException("A re-offer budget is not negative: " + reOfferBudget);
        }
    }

    private static void requireDigest(@Nullable String digest, String name) {
        if (digest == null || !digest.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("Not a SHA-256 digest for " + name + ": " + digest);
        }
    }

    /**
     * @param task a task the protocol considers for an offer
     * @return whether the task is of the caller's role
     */
    boolean matchesRole(QueueTaskRecord task) {
        return role.equals(task.role());
    }
}
