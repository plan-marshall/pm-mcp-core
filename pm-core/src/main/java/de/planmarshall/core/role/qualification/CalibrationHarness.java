/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.role.qualification;

import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.corpus.ImportedItem;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The vote-task port of the quorum calibration (Model Work § Quorum Calibration; ADR {@code core-role/004}, ADR
 * {@code core-role/013}): the run offers one corpus item to one listed role as one task in the form of a vote task and
 * in the form of the role's artifact, never starting a worker itself.
 * <p>
 * The assembly supplies the port; it runs the vote task under the model slots and the launch contract of production,
 * keeps a warm role on one worker taking the offered items in order, and maps a task that closed without a vote to the
 * close or to an empty answer. A role that answered for an option the item does not offer counts as without a vote.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface CalibrationHarness {

    /**
     * @param offered one item offered to one listed role as a vote task
     * @return the submitted vote, the closing reason of a task that ended without one, or empty when the harness could
     *         not run the task at all
     */
    Optional<Result> answer(Offered offered);

    /**
     * Ends the workers the run still holds, so no worker outlives the calibration. A harness that holds no worker
     * answers without effect; the engine calls this once the run's offers are done.
     */
    default void close() {
        // A harness that holds no worker of its own has nothing to end.
    }

    /**
     * One item offered to one listed role.
     *
     * @param role the listed role
     * @param item the corpus item
     * @param form the role's artifact form, {@code fresh} or {@code warm}
     * @since 0.1
     */
    record Offered(String role, ImportedItem item, RoleForm form) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the role is blank
         */
        public Offered {
            Objects.requireNonNull(role, "role");
            if (role.isBlank()) {
                throw new IllegalArgumentException("'role' must not be blank");
            }
            Objects.requireNonNull(item, "item");
            Objects.requireNonNull(form, "form");
        }
    }

    /**
     * What one vote task did.
     *
     * @since 0.1
     */
    sealed interface Result permits Submitted, Closed {
    }

    /**
     * The vote task submitted its vote.
     *
     * @param choice     the option key chosen; one of the item's choices
     * @param confidence the voter's confidence, 0 to 100
     * @param rationale  the voter's rationale; {@code null} when it gave none
     * @param totalTokens the tokens the answer used
     * @param durationMs how long the answer took
     * @since 0.1
     */
    @Builder
    record Submitted(String choice, int confidence, @Nullable String rationale, TokenTotal totalTokens,
    long durationMs) implements Result {

        /**
         * @throws NullPointerException     if the choice or the token total is {@code null}
         * @throws IllegalArgumentException if the confidence is outside 0 to 100 or the duration is negative
         */
        public Submitted {
            Objects.requireNonNull(choice, "choice");
            if (confidence < 0 || confidence > 100) {
                throw new IllegalArgumentException("'confidence' lies outside 0 to 100: " + confidence);
            }
            Objects.requireNonNull(totalTokens, "totalTokens");
            if (durationMs < 0) {
                throw new IllegalArgumentException("'durationMs' must not be negative: " + durationMs);
            }
        }
    }

    /**
     * The vote task closed without a vote.
     *
     * @param reason why the task closed
     * @since 0.1
     */
    record Closed(ClosingReason reason) implements Result {

        /** @throws NullPointerException if the reason is {@code null} */
        public Closed {
            Objects.requireNonNull(reason, "reason");
        }
    }
}
