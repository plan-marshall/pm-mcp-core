/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.kit;

import java.util.Objects;

import de.planmarshall.core.config.ProjectKit;

/**
 * What an operation on a level of the kit gave (PM-SKILL-6).
 *
 * @since 0.1
 */
public sealed interface KitChange {

    /** Why a level refuses a change. The set is closed. */
    enum Reason {

        /** The level above offers no such item. */
        ITEM_NOT_REGISTERED("item_not_registered"),

        /** The server offers no such tool. */
        TOOL_NOT_OFFERED("tool_not_offered"),

        /** Another item in effect, or one that waits for its ecosystem, does the same job. */
        PROVIDES_CONFLICT(ProvidesCheck.PROVIDES_CONFLICT),

        /** The machine does not have the item's ecosystem. */
        ECOSYSTEM_NOT_ON_MACHINE("ecosystem_not_on_machine"),

        /** The item to replace is not offered or does another job. */
        REPLACEMENT_INVALID("replacement_invalid"),

        /** An item refines another one that is not of a layer above its own. */
        REFINES_INVALID("refines_invalid");

        private final String wire;

        Reason(String wire) {
            this.wire = wire;
        }

        /** @return the reason's wire name */
        public String wire() {
            return wire;
        }
    }

    /**
     * The level after the change, which equals the one before where the operation had nothing to do.
     *
     * @param kit the value to record
     * @since 0.1
     */
    record Changed(ProjectKit kit) implements KitChange {

        /** @throws NullPointerException if the kit is {@code null} */
        public Changed {
            Objects.requireNonNull(kit, "kit");
        }
    }

    /**
     * The level stays as it is.
     *
     * @param reason the closed reason
     * @param detail what is refused, naming the items
     * @since 0.1
     */
    record Refused(Reason reason, String detail) implements KitChange {

        /** @throws NullPointerException if a component is {@code null} */
        public Refused {
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(detail, "detail");
        }
    }
}
