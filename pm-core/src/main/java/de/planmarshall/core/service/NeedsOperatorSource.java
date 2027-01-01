/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.service;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The port through which a store owner contributes the kinds of work that need the operator to the summary of a plan,
 * an epic, a project or the machine (Runtime &amp; Interaction Model § What Needs the Operator, at a Glance). Each
 * store owner implements it for the kinds it owns, because the stores of the kinds live in different modules that do
 * not depend on each other; the summary composer is the consumer and merges the contributions by kind in the closed
 * order of {@link Kind}.
 * <p>
 * A source contributes one {@link Entry} for each kind and address group for which it has work and no entry for a
 * kind whose count is zero; a kind may carry more than one entry when its items have distinct addresses, as the plan
 * source's own setups and the workspace setups do. The composer merges counts per kind and address with
 * {@code Math::max}, so entries of one address count once and entries of distinct addresses sum. The kinds no source
 * of the running product owns yet contribute their empty state at the composer, never an entry here. This port is
 * declared by the plan that first needed it for a kind that lives in the workflow engine ({@code findings}, Epic
 * Review) so that the composer of the overview plan can add the remaining producers without an edge between the
 * modules.
 *
 * @since 0.1
 */
public interface NeedsOperatorSource {

    /**
     * @return one entry for each kind and address group this source has item(s) waiting for, in any order; empty when
     *         nothing waits
     */
    List<Entry> contributions();

    /**
     * @return the kinds this source owns, so a failed read names only the counts it left undetermined
     */
    List<Kind> ownedKinds();

    /**
     * @param instants since when each of the counted items waits; {@code null} for an item that cannot tell
     * @return the oldest of them; empty when one of them cannot tell, because it may be the oldest, and when there is none
     */
    static Optional<Instant> oldest(List<@Nullable Instant> instants) {
        if (instants.stream().anyMatch(Objects::isNull)) {
            return Optional.empty();
        }
        return instants.stream().filter(Objects::nonNull).min(Comparator.naturalOrder());
    }

    /**
     * The closed list of the kinds of what needs the operator, in the specification's order (Runtime &amp;
     * Interaction Model § What Needs the Operator, at a Glance).
     *
     * @since 0.1
     */
    enum Kind {
        /** An open decision waits for the operator. */
        DECISION("decision"),
        /** An open waiver request waits for the operator. */
        WAIVER_REQUEST("waiver_request"),
        /** A scope rests in an operator wait. */
        OPERATOR_WAIT("operator_wait"),
        /** An integrity hold waits for its resolution. */
        INTEGRITY_HOLD("integrity_hold"),
        /** A stalled plan holds. */
        STALLED("stalled"),
        /** An overdue wait holds. */
        OVERDUE("overdue"),
        /** A condition holds. */
        CONDITION("condition"),
        /** A held item holds. */
        HELD("held"),
        /** A short or epic landing failed. */
        LANDING_FAILED("landing_failed"),
        /** New open findings of an epic wait for the operator's review. */
        FINDINGS("findings"),
        /** The setup waits for the operator. */
        SETUP("setup"),
        /** A credential needs the operator. */
        CREDENTIAL("credential"),
        /** A bundle drift needs the operator. */
        BUNDLE_DRIFT("bundle_drift"),
        /** Cleanup is due. */
        CLEANUP_DUE("cleanup_due"),
        /** The disk of the machine store or of a project is short of space. */
        DISK_SHORT("disk_short"),

        /** A refused kit item needs the operator. */
        KIT_REFUSED("kit_refused");

        private final String wireName;

        Kind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the specification and the summary */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * One kind's contribution to the summary: its count, the address of the first item waiting, and since when the oldest
     * of its items waits.
     *
     * @param kind    the kind contributed
     * @param count   how many items of the kind wait; at least 1
     * @param address the local-API address of the first item waiting; not blank
     * @param since   the instant from which the oldest of the counted items waits; {@code null} where the source cannot
     *                tell
     * @since 0.1
     */
    @Builder
    record Entry(Kind kind, long count, String address, @Nullable Instant since) {

        /**
         * @throws NullPointerException     if the kind or the address is {@code null}
         * @throws IllegalArgumentException if the count is below 1 or the address is blank
         */
        public Entry {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(address, "address");
            if (count < 1) {
                throw new IllegalArgumentException("A contributed kind carries at least one item: " + count);
            }
            if (address.isBlank()) {
                throw new IllegalArgumentException("A contributed kind carries an address");
            }
        }

        /** @return the instant from which the oldest of the counted items waits; empty where the source cannot tell */
        public Optional<Instant> waitsSince() {
            return Optional.ofNullable(since);
        }
    }
}
