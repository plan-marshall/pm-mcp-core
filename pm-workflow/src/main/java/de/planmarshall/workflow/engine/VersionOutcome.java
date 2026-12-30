/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.engine;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * What the composition of a version answered, as the engine reads it: the composed version, or why none was composed
 * (PM-IMPL-5, Workflow DSL § Versions &amp; Composition Events).
 * <p>
 * The engine owns this interface; the package that composes the versions of a plan instance implements it with its own
 * result type. The engine asks only what it acts on: the number and the event of a composed version, which it puts in
 * force, and the reason and the violations of a refusal, which it reports as the facts of a condition.
 *
 * @param <C> the composed version as its composer hands it back, of which the engine reads the number and the event and hands the rest back to its composition
 * @since 0.1
 */
public interface VersionOutcome<C extends VersionOutcome.Version> {

    /** @return the composed version; empty for a refusal */
    Optional<C> composedVersion();

    /** @return why no version was composed; empty for a composed version */
    Optional<Declined> refusedBecause();

    /**
     * A composed version as the engine reads it.
     *
     * @since 0.1
     */
    interface Version {

        /** @return the number of the version, which the status names as the version in force */
        int version();

        /** @return the event the version was composed for */
        CompositionEvent event();
    }

    /**
     * Why no version was composed.
     *
     * @param reason     the wire name of the refusal
     * @param violations what the refused version violated; empty where the refusal names none
     * @since 0.1
     */
    record Declined(String reason, List<String> violations) {

        /** @throws NullPointerException if the reason or the violations are {@code null} */
        public Declined {
            Objects.requireNonNull(reason, "reason");
            violations = List.copyOf(violations);
        }
    }
}
