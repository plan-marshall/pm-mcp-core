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
 * What a project's whitelist of the kit rests on (PM-SKILL-6; Kits § The Levels): the default while the operator has not
 * chosen, or the operator's own choice. The four cases are types of their own, because a caller that takes one for
 * another either ignores the operator's choice or invents a default.
 * <p>
 * {@link #kit()} is the whitelist in each case, so a transition of {@link KitLevelOperations} starts from the default
 * where the project records no {@code kit} yet.
 *
 * @since 0.1
 */
public sealed interface ProjectWhitelist {

    /** @return the whitelist; the default's items are switched on and nothing else is decided */
    ProjectKit kit();

    /**
     * The project records no {@code kit}: the shipped items that match what the project detects.
     *
     * @param kit the default
     * @since 0.1
     */
    record DetectedDefault(ProjectKit kit) implements ProjectWhitelist {

        /** @throws NullPointerException if the kit is {@code null} */
        public DetectedDefault {
            Objects.requireNonNull(kit, "kit");
        }
    }

    /**
     * The project records no {@code kit} and detects nothing: the shipped items of the ecosystem {@code general} that
     * name no technology.
     *
     * @param kit the default
     * @since 0.1
     */
    record UndetectedDefault(ProjectKit kit) implements ProjectWhitelist {

        /** @throws NullPointerException if the kit is {@code null} */
        public UndetectedDefault {
            Objects.requireNonNull(kit, "kit");
        }
    }

    /**
     * The operator chose no item.
     *
     * @param kit the recorded {@code kit}, which may still name items switched off
     * @since 0.1
     */
    record NoneChosen(ProjectKit kit) implements ProjectWhitelist {

        /**
         * @throws NullPointerException     if the kit is {@code null}
         * @throws IllegalArgumentException if the kit has an item switched on
         */
        public NoneChosen {
            if (!Objects.requireNonNull(kit, "kit").items().isEmpty()) {
                throw new IllegalArgumentException("A choice of no item has no item switched on");
            }
        }
    }

    /**
     * The operator chose items.
     *
     * @param kit the recorded {@code kit}
     * @since 0.1
     */
    record Chosen(ProjectKit kit) implements ProjectWhitelist {

        /**
         * @throws NullPointerException     if the kit is {@code null}
         * @throws IllegalArgumentException if the kit has no item switched on
         */
        public Chosen {
            if (Objects.requireNonNull(kit, "kit").items().isEmpty()) {
                throw new IllegalArgumentException("A choice of items has an item switched on");
            }
        }
    }
}
