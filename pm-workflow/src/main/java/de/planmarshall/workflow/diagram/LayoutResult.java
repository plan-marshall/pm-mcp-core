/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.diagram;

import java.util.Objects;
import java.util.Optional;

/**
 * The answer of {@link PositionedLayout} for a graph: either the positioned form, or the refusal
 * {@link TooLarge} for a graph that is too large to be laid out (Workflow DSL Specification, Positioned Layout,
 * Bound).
 *
 * @since 0.1
 */
sealed interface LayoutResult {

    /**
     * @return the positioned form when the graph was laid out; empty when it was refused
     */
    Optional<LayoutForm> positionedForm();

    /**
     * The graph was laid out.
     *
     * @param form the positioned form
     */
    record Laid(LayoutForm form) implements LayoutResult {

        /** Refuses an answer without a form. */
        public Laid {
            Objects.requireNonNull(form, "form");
        }

        @Override
        public Optional<LayoutForm> positionedForm() {
            return Optional.of(form);
        }
    }

    /**
     * The graph was not laid out, because it has more nodes than {@link PositionedLayout#MAX_NODES}; the client shows
     * the tree or the text diagram instead.
     *
     * @param nodeCount the number of nodes the graph has
     */
    record TooLarge(int nodeCount) implements LayoutResult {

        @Override
        public Optional<LayoutForm> positionedForm() {
            return Optional.empty();
        }
    }
}
