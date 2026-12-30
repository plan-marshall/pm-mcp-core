/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.selfreview;

import java.util.List;
import java.util.Objects;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.finalize.LineRange;

/**
 * The port that finds who uses a symbol (PM-EXT-5): the incoming calls of a member at depth 1, the references of a type
 * or a field. The assembly implements it over the language server of the symbol's language. It answers
 * {@link NotDerived} for an index that is incomplete or in an unknown state, for a language without a server and for a
 * timeout, and never an empty list instead.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface ConsumerLookup {

    /**
     * @param symbol a symbol at the head
     * @return its direct consumers in the whole project, or why they could not be derived
     */
    Answer consumers(DeclaredSymbol symbol);

    /** What a lookup gave. */
    sealed interface Answer permits Found, NotDerived {
    }

    /**
     * The complete list of the direct consumers.
     *
     * @param consumers the consumers; empty when nobody uses the symbol
     * @since 0.1
     */
    record Found(List<Consumer> consumers) implements Answer {

        /** @throws NullPointerException if the list or an element is {@code null} */
        public Found {
            consumers = List.copyOf(Objects.requireNonNull(consumers, "consumers"));
        }
    }

    /**
     * The consumers are not known.
     *
     * @param reason why, as the name of a cause such as {@code index_incomplete} or {@code lsp_unavailable}
     * @since 0.1
     */
    record NotDerived(String reason) implements Answer {

        /**
         * @throws NullPointerException     if the reason is {@code null}
         * @throws IllegalArgumentException if it is blank
         */
        public NotDerived {
            if (Objects.requireNonNull(reason, "reason").isBlank()) {
                throw new IllegalArgumentException("consumers that are not derived have a reason");
            }
        }
    }

    /**
     * A place that uses a symbol.
     *
     * @param path   the repository-relative path
     * @param lines  the lines of the use
     * @param test   whether the owning build system holds the file in a test source set; never told from its name
     * @param within the symbol the use stands in, whose own consumers can be asked for; {@code null} when it is in none
     * @since 0.1
     */
    @Builder
    record Consumer(String path, LineRange lines, boolean test, @Nullable DeclaredSymbol within) {

        /** @throws NullPointerException if the path or the lines are {@code null} */
        public Consumer {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(lines, "lines");
        }
    }
}
