/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * One outcome of a primitive (PM-IMPL-5). The outcomes of a primitive are the constants of one enum that implements
 * this interface, so the set is closed: a workflow routes every constant, and nothing but a constant can be returned.
 *
 * @since 0.1
 */
public interface PrimitiveOutcome {

    /**
     * The grammar of an outcome's wire name, {@code [a-z][a-z0-9_-]{0,31}}: a lower-case letter, then at most 31
     * lower-case letters, digits, {@code _} or {@code -}. The registry and the settlement read this one definition (ADR
     * {@code core-spi/020}); the history line keeps its own, wider stored-format pattern.
     */
    Pattern WIRE_NAME_GRAMMAR = Pattern.compile("[a-z][a-z0-9_-]{0,31}");

    /**
     * @return the name a workflow routes this outcome by, for example {@code nothing_to_commit}; unique within the
     *         outcome enum of its primitive, and one of {@link #WIRE_NAME_GRAMMAR}
     */
    String wireName();

    /**
     * @return the class of this outcome. The class, never the wire name, decides which step record is written for
     *         the outcome.
     */
    OutcomeClass outcomeClass();

    /**
     * @return {@code true} for an outcome with which a primitive reports the job it started. Only a primitive whose
     *         {@link Primitive#enqueuesJob()} is {@code true} declares such an outcome, and it declares at least one.
     */
    default boolean startsJob() {
        return false;
    }

    /**
     * @return the closed enum of reasons an outcome of this primitive may carry; empty when it carries none. Only an
     *         outcome of class {@link OutcomeClass#FAILURE}, {@link OutcomeClass#INDETERMINATE} or
     *         {@link OutcomeClass#SKIP} may declare one, and the registry refuses any other (PM-IMPL-5). The rule and
     *         the closed table to conditions are stated in
     *         {@code doc/specification/workflow-dsl/05-primitives.adoc#outcomes-and-reasons}.
     */
    default Optional<Class<? extends OutcomeReason>> reasonType() {
        return Optional.empty();
    }
}
