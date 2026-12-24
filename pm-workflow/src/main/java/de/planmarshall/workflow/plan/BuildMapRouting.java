/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import java.util.Objects;

/**
 * The routes of the project's build map as the scope functions read them (Phase Workflows § Footprint-Driven Scope
 * &amp; Relocation Override): for one repository-relative path, the module that claims it, the build-neutral
 * classification {@code no_module}, a claim no module owns, no claim at all, or the refusal of a build map that is
 * absent or invalid.
 * <p>
 * The port names paths and module ids only. The build map's route types carry a glob and a role and no module, and
 * the owning module is attributed apart from them, so the routing enters as this function and the scope functions
 * compile against no type of the build map; the caller wires the build map's route precedence and the owning-module
 * lookup behind it.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface BuildMapRouting {

    /**
     * @param path a repository-relative path
     * @return how the build map routes the path
     */
    Route route(String path);

    /** How the build map routes one path. */
    sealed interface Route permits Module, NoModule, Unowned, Unclaimed, Refused {
    }

    /**
     * A module claims the path.
     *
     * @param moduleId the id of the claiming module
     * @since 0.1
     */
    record Module(String moduleId) implements Route {

        /**
         * @throws NullPointerException     if the module id is {@code null}
         * @throws IllegalArgumentException if the module id is blank
         */
        public Module {
            if (Objects.requireNonNull(moduleId, "moduleId").isBlank()) {
                throw new IllegalArgumentException("A claiming module names its id");
            }
        }
    }

    /**
     * No module claims the path and the build map routes it as build-neutral (for example {@code .github/**}).
     *
     * @since 0.1
     */
    record NoModule() implements Route {
    }

    /**
     * No route of the build map claims the path.
     *
     * @since 0.1
     */
    record Unclaimed() implements Route {
    }

    /**
     * A route of the build map claims the path, and no module owns it. The scope widens to the whole tree, as the
     * verification derivation does for such a path: a module-scoped build cannot name a module.
     *
     * @since 0.1
     */
    record Unowned() implements Route {
    }

    /**
     * The build map routes nothing: it is absent or invalid. A refusal is no route, so a missing or broken map cannot
     * pass for a map that claims nothing.
     *
     * @param reason the refusal as the specification spells it, {@code build_map_unseeded} or
     *               {@code build_map_invalid}
     * @since 0.1
     */
    record Refused(String reason) implements Route {

        /**
         * @throws NullPointerException     if the reason is {@code null}
         * @throws IllegalArgumentException if the reason is blank
         */
        public Refused {
            if (Objects.requireNonNull(reason, "reason").isBlank()) {
                throw new IllegalArgumentException("A refusal names its reason");
            }
        }
    }
}
