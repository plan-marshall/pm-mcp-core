/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.sanity;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The result of one sanity-check step (Phase Workflows § Sanity Check, Steps; State Catalogue § Sanity Check): the
 * step id, its state ({@code clean}, {@code items} or {@code indeterminate}), the items it found and, for an
 * indeterminate step, the cause it names.
 * <p>
 * A step that returns no item is {@code clean}. A step that cannot read what it needs (an input marked unreadable, a
 * failing build listing, an unreadable change ledger) is {@code indeterminate}, never {@code clean}; the run re-runs
 * it within the compiled server-rule retry budget.
 *
 * @param step  the step id
 * @param state the outcome state
 * @param items the items the step found; empty for {@code clean} and {@code indeterminate}
 * @param cause the cause of an {@code indeterminate} step; {@code null} otherwise
 * @since 0.1
 */
@Builder
public record SanityStepResult(String step, State state, List<SanityItem> items, @Nullable String cause) {

    private static final String ITEMS_WIRE_NAME = "items";

    /**
     * @throws NullPointerException if a required component is {@code null}
     */
    public SanityStepResult {
        Objects.requireNonNull(step, "step");
        Objects.requireNonNull(state, "state");
        items = List.copyOf(Objects.requireNonNull(items, ITEMS_WIRE_NAME));
    }

    /**
     * The state of a step result.
     *
     * @since 0.1
     */
    public enum State {

        /** The step found no item. */
        CLEAN("clean"),

        /** The step found one or more items. */
        ITEMS(ITEMS_WIRE_NAME),

        /** The step could not read what it needs; never clean. */
        INDETERMINATE("indeterminate");

        private final String wireName;

        State(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the state in the specification */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a state
         * @return the state of that name; empty when none has it
         */
        public static Optional<State> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * @param step the step id
     * @return a clean result
     */
    public static SanityStepResult clean(String step) {
        return SanityStepResult.builder().step(step).state(State.CLEAN).items(List.of()).build();
    }

    /**
     * @param step  the step id
     * @param items the items the step found
     * @return an items result
     */
    public static SanityStepResult items(String step, List<SanityItem> items) {
        Objects.requireNonNull(items, ITEMS_WIRE_NAME);
        return SanityStepResult.builder().step(step).state(items.isEmpty() ? State.CLEAN : State.ITEMS)
                .items(items).build();
    }

    /**
     * @param step  the step id
     * @param cause the cause of the unreadable input
     * @return an indeterminate result, never clean
     */
    public static SanityStepResult indeterminate(String step, String cause) {
        Objects.requireNonNull(cause, "cause");
        return SanityStepResult.builder().step(step).state(State.INDETERMINATE).items(List.of()).cause(cause)
                .build();
    }
}
