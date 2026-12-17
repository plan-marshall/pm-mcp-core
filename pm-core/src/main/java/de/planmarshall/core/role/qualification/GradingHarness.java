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
import lombok.Builder;

import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.corpus.ImportedItem;

/**
 * The port through which a grading run offers one item to the configuration it grades (Model Work § Grading): the task
 * protocol of the role's configuration implements it. The run never starts a worker itself, so the grading engine stays
 * independent of the harness's launch contract.
 * <p>
 * The adapter owns the launch contract the run cannot see: it runs an item in the granted {@link Checkout}, it runs the
 * warm form with one supervised worker taking the offered items in order and never shares a worker across items whose
 * {@code contamination} notes name each other, and it serves the zero-tool role's item in the server-fixed prompt. It
 * also answers whether a commit of the project's repository is present, through {@link ItemCheckout}.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface GradingHarness {

    /**
     * @param offered one item offered in one form and run
     * @return the result of the task; empty when the harness could not run the item at all, which leaves it ungraded
     *         without a closing reason
     */
    Optional<Result> answer(Offered offered);

    /**
     * Ends the workers the run still holds and releases what they run in, so no worker and no checkout of the run
     * outlives it. The engine calls this once its forms are graded; a harness that holds no worker answers without
     * effect. An implementation may fail with any runtime exception; the grading engine reports the fault and never
     * replaces the grading outcome with it.
     *
     * @since 0.1
     */
    default void close() {
        // A harness that holds no worker of its own has nothing to end.
    }

    /**
     * What one offered task did: it submitted an answer, or it closed without one for a reason the grading weighs
     * (Model Work § Grading, An Item without an Answer).
     *
     * @since 0.1
     */
    sealed interface Result permits Result.Submitted, Result.Closed {

        /**
         * The item's task submitted an answer.
         *
         * @param answer the submitted answer, with what its task measured
         * @since 0.1
         */
        record Submitted(GradedAnswer answer) implements Result {

            /** @throws NullPointerException if the answer is {@code null} */
            public Submitted {
                Objects.requireNonNull(answer, "answer");
            }
        }

        /**
         * The item's task closed without an answer, for the stated reason.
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

    /**
     * One item offered to the harness.
     *
     * @param item     the corpus item
     * @param form     the form it is offered in
     * @param checkout where it must run
     * @param run      the run of the item, from {@code 1} up to the {@code runsPerItem} the caller requested, one by
     *                 default
     * @since 0.1
     */
    @Builder
    record Offered(ImportedItem item, RoleForm form, Checkout checkout, int run) {

        /**
         * @throws IllegalArgumentException if the run is below one
         */
        public Offered {
            Objects.requireNonNull(item, "item");
            Objects.requireNonNull(form, "form");
            Objects.requireNonNull(checkout, "checkout");
            if (run < 1) {
                throw new IllegalArgumentException("'run' starts at 1: " + run);
            }
        }
    }

    /**
     * The answer of one offered item, with what its task measured.
     *
     * @param answer     the submitted answer
     * @param totalTokens the tokens the answer used
     * @param durationMs how long the answer took
     * @since 0.1
     */
    record GradedAnswer(String answer, TokenTotal totalTokens, long durationMs) {

        /**
         * @throws IllegalArgumentException if the duration is negative
         */
        public GradedAnswer {
            Objects.requireNonNull(answer, "answer");
            Objects.requireNonNull(totalTokens, "totalTokens");
            if (durationMs < 0) {
                throw new IllegalArgumentException("'durationMs' must not be negative: " + durationMs);
            }
        }
    }
}
