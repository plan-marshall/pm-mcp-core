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
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * Whether a registered item can be used (PM-SKILL-6). An available update never changes the item: the recorded pin
 * stays in use until the operator applies the update through the intake.
 *
 * @param state     the state
 * @param reason    why the item is refused; {@code null} in every other state
 * @param newSource the source at its newer pin; {@code null} unless an update is available
 * @since 0.1
 */
public record KitStatus(State state, @Nullable String reason, @Nullable KitSource newSource) {

    /** The states of a registered item. */
    public enum State {

        /** The item can be switched on. */
        ACTIVE("active"),

        /** The item cannot be used. */
        REFUSED("refused"),

        /** The item is in use at its recorded pin, and its source has a newer one. */
        UPDATE_AVAILABLE("update_available");

        private final String wire;

        State(String wire) {
            this.wire = wire;
        }

        /** @return the state's wire name */
        public String wire() {
            return wire;
        }

        /**
         * @param wire a wire name
         * @return the state of that name; empty if there is none
         */
        public static Optional<State> ofWire(String wire) {
            return Arrays.stream(values()).filter(state -> state.wire.equals(wire)).findFirst();
        }
    }

    /**
     * @throws NullPointerException if the state is {@code null}
     * @throws KitRefusal           if a refusal has no reason, an update no new source, or another state either of them
     */
    public KitStatus {
        Objects.requireNonNull(state, "state");
        if ((state == State.REFUSED) != (reason != null) || reason != null && reason.isBlank()) {
            throw KitRefusal.item("the status names a reason exactly when it is 'refused'");
        }
        if ((state == State.UPDATE_AVAILABLE) != (newSource != null)) {
            throw KitRefusal.item("the status names a new source exactly when it is 'update_available'");
        }
    }

    /** @return the status of an item that can be used */
    public static KitStatus active() {
        return new KitStatus(State.ACTIVE, null, null);
    }

    /**
     * @param reason why the item cannot be used
     * @return the status of a refused item
     */
    public static KitStatus refused(String reason) {
        return new KitStatus(State.REFUSED, Objects.requireNonNull(reason, "reason"), null);
    }

    /**
     * @param newSource the item's source at its newer pin
     * @return the status of an item whose source has a newer pin
     */
    public static KitStatus updateAvailable(KitSource newSource) {
        return new KitStatus(State.UPDATE_AVAILABLE, null, Objects.requireNonNull(newSource, "newSource"));
    }

    /** @return whether the item can be used */
    public boolean usable() {
        return state != State.REFUSED;
    }
}
