/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.util.Arrays;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * What a decision blocks (Model Work Specification, The Decision Structure; Store Schemas Specification, Question
 * Record): one of {@code plan}, {@code epic}, {@code setup}, {@code entry}, {@code task} or {@code nothing}.
 * <p>
 * The value is derived on every read from the scope's current runnable work and never stored: the scope while it has no
 * other runnable work, else {@code task} while the asking task waits for the answer, else {@code nothing}. A
 * server-raised question keeps the value its declaration states, a statement about the class and no field of the
 * record. The decision and the needs-operator list show this one value.
 *
 * @since 0.1
 */
public enum DecisionBlocks {

    /** The plan of the decision while it has no other runnable work. */
    PLAN("plan"),
    /** The epic of the decision while it has no other runnable work. */
    EPIC("epic"),
    /** The workspace setup while it has no other runnable work. */
    SETUP("setup"),
    /** The start's pending entry while it has no other runnable work. */
    ENTRY("entry"),
    /** The asking task, which waits for the answer. */
    TASK("task"),
    /** Nothing: the scope has other runnable work and the asking task does not wait. */
    NOTHING("nothing");

    private final String wireName;

    DecisionBlocks(String wireName) {
        this.wireName = wireName;
    }

    /** @return the name of the value in a record */
    public String wireName() {
        return wireName;
    }

    /**
     * @param wireName the name of a value in a record
     * @return the value of that name; empty if no value has it
     */
    public static Optional<DecisionBlocks> fromWireName(String wireName) {
        return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
    }

    /**
     * Derives what a decision blocks from the scope's current runnable work (Model Work Specification, The Decision
     * Structure). A server-raised class keeps the value its declaration states.
     *
     * @param scope                    the kind of scope the decision belongs to
     * @param scopeHasOtherRunnableWork whether the scope has runnable work beside the decision
     * @param askingTaskWaits          whether the asking task waits for the answer
     * @param declared                 the value a server-raised class declares; {@code null} for a worker's question
     * @return the value the decision shows
     */
    public static DecisionBlocks derive(ScopeKind scope, boolean scopeHasOtherRunnableWork, boolean askingTaskWaits,
            @Nullable DecisionBlocks declared) {
        if (declared != null) {
            return declared;
        }
        if (!scopeHasOtherRunnableWork) {
            return scope.block();
        }
        return askingTaskWaits ? TASK : NOTHING;
    }

    /**
     * The kind of scope a decision belongs to, as the derivation of what it blocks needs it: the block a scope has
     * while it has no other runnable work.
     *
     * @since 0.1
     */
    public enum ScopeKind {

        /** A plan scope. */
        PLAN(DecisionBlocks.PLAN),
        /** An epic scope. */
        EPIC(DecisionBlocks.EPIC),
        /** The workspace setup of a project. */
        SETUP(DecisionBlocks.SETUP),
        /** The pending entry of a start. */
        ENTRY(DecisionBlocks.ENTRY);

        private final DecisionBlocks block;

        ScopeKind(DecisionBlocks block) {
            this.block = block;
        }

        /** @return what the scope blocks while it has no other runnable work */
        public DecisionBlocks block() {
            return block;
        }
    }
}
