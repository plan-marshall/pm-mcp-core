/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.execute;

import java.util.List;
import java.util.Objects;

/**
 * The port through which the exit barrier asks for the freshness of the evidence of the verify sweep: whether the
 * builds the change ledger records cover the tree that has a given working-tree hash now. The derivation itself is
 * not built here; its adapter belongs to the assembly.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface FreshnessVerdictSource {

    /**
     * @param worktreeSha the working-tree hash of the tree as it is now
     * @return the freshness of the evidence for that tree
     */
    Freshness verdict(String worktreeSha);

    /** The closed states of the freshness gate. */
    enum State {
        /** The evidence covers the tree. */
        FRESH,
        /** The tree needs no evidence. */
        EXEMPT,
        /** The evidence does not cover the tree. */
        STALE,
        /** Whether the evidence covers the tree could not be decided. */
        UNDECIDABLE
    }

    /**
     * The verdict of the freshness gate.
     *
     * @param state        the state
     * @param staleReasons the reasons of a {@link State#STALE} or {@link State#UNDECIDABLE} verdict, from the closed
     *                     list of the specification; empty for the other states
     * @since 0.1
     */
    record Freshness(State state, List<String> staleReasons) {

        /** @throws NullPointerException if a component is {@code null} */
        public Freshness {
            Objects.requireNonNull(state, "state");
            staleReasons = List.copyOf(Objects.requireNonNull(staleReasons, "staleReasons"));
        }
    }
}
