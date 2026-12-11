/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import java.util.Objects;

import de.planmarshall.core.store.ConfinementOutcome;

/**
 * The outcome of a discovery crawl (R09: a refused project path is a value).
 * <p>
 * The crawl either discovers the modules of the confined project root, or it refuses the root through the
 * confinement check of {@code core.store} and names the path it refused. A refusal is the {@link ConfinementOutcome}
 * value, never a checked exception.
 *
 * @since 0.1
 */
public sealed interface DiscoveryOutcome permits DiscoveryOutcome.Discovered, DiscoveryOutcome.Refused {

    /**
     * The project root is confined and crawled.
     *
     * @param snapshot the structural snapshot, never {@code null}
     */
    record Discovered(ModuleDiscoverySnapshot snapshot) implements DiscoveryOutcome {

        /**
         * @param snapshot the snapshot
         */
        public Discovered {
            Objects.requireNonNull(snapshot, "snapshot");
        }
    }

    /**
     * The project root lies outside the workspace and is refused.
     *
     * @param path    the path as the caller passed it, never {@code null}
     * @param refusal the confinement refusal, never {@code null}
     */
    record Refused(String path, ConfinementOutcome.Rejected refusal) implements DiscoveryOutcome {

        /**
         * @param path    the refused path
         * @param refusal the confinement refusal
         */
        public Refused {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(refusal, "refusal");
        }

        /**
         * @return the closed outcome code, {@link ConfinementOutcome#PATH_TRAVERSAL_REJECTED}
         */
        public String code() {
            return refusal.code();
        }
    }
}
