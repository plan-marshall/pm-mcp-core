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
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * The typed status member {@code counters} and its allocator (Store Schemas § Workflow State Store, {@code counters}):
 * the scope's identifier counters, per counted identifier kind the number of the last identifier allocated in the
 * scope, 0 (or absent) before the first. Every counted kind of the schema is read and written strictly.
 * <p>
 * The next identifier of a kind is {@code counter + 1}, allocated and counted as a target of the caller's
 * {@link ScopeTransaction} ({@link #allocate(Kind, ScopeTransaction)}), so a rolled-back transaction leaves the
 * counter unchanged and an identifier that committed is never reused. A counter is never decremented or reset
 * (PM-WF-19): {@link #with(Kind, long)} refuses a lower value, and because the canonical constructor and a builder
 * have no previous value to compare with, {@link #requireNotBelow(IdentifierCounters)} holds the rule wherever
 * counters built that way replace others: in {@link WorkflowStatus#withCounters(IdentifierCounters)} against the
 * status's own counters, and in {@link WorkflowStatusStore#update} and {@link WorkflowStatusStore#write} against the
 * staged or stored document.
 *
 * @param values the counter of every counted kind present in the document, each at least 0
 * @since 0.1
 */
public record IdentifierCounters(Map<Kind, Long> values) {

    /**
     * Builds the counters from a map. The constructor knows no previous value, so it cannot refuse a decrease; the
     * places that replace counters compare through {@link #requireNotBelow(IdentifierCounters)}.
     *
     * @throws NullPointerException     if the map or a value is {@code null}
     * @throws IllegalArgumentException if a value is negative
     */
    public IdentifierCounters {
        Objects.requireNonNull(values, "values");
        var copy = new LinkedHashMap<Kind, Long>();
        for (var kind : Kind.values()) {
            if (!values.containsKey(kind)) {
                continue;
            }
            var value = Objects.requireNonNull(values.get(kind), "counter of " + kind.wireName());
            if (value < 0) {
                throw new IllegalArgumentException(
                        "the counter '%s' must not be negative: %d".formatted(kind.wireName(), value));
            }
            copy.put(kind, value);
        }
        values = Collections.unmodifiableMap(copy);
    }

    /** @return the counters with no kind counted yet */
    public static IdentifierCounters empty() {
        return new IdentifierCounters(Map.of());
    }

    /**
     * @param kind a counted identifier kind
     * @return the counter of the kind; 0 when it is absent
     */
    public long counter(Kind kind) {
        Objects.requireNonNull(kind, "kind");
        return values.getOrDefault(kind, 0L);
    }

    /**
     * @param kind a counted identifier kind
     * @return the next identifier number of the kind, counter + 1
     */
    public long next(Kind kind) {
        return Math.addExact(counter(kind), 1);
    }

    /**
     * @param kind  a counted identifier kind
     * @param value the new counter, at least 0 and not below the current counter
     * @return the counters with the kind set to the value
     * @throws IllegalArgumentException if the value is negative or below the current counter
     */
    public IdentifierCounters with(Kind kind, long value) {
        Objects.requireNonNull(kind, "kind");
        if (value < 0) {
            throw new IllegalArgumentException(
                    "the counter '%s' must not be negative: %d".formatted(kind.wireName(), value));
        }
        var current = counter(kind);
        if (value < current) {
            throw new IllegalArgumentException(
                    "the counter '%s' must not decrease from %d to %d".formatted(kind.wireName(), current, value));
        }
        var copy = new LinkedHashMap<>(values);
        copy.put(kind, value);
        return new IdentifierCounters(copy);
    }

    /**
     * Refuses these counters as the replacement of others when a kind would count less than before; a kind these
     * counters omit counts 0.
     *
     * @param previous the counters these replace
     * @return these counters
     * @throws IllegalArgumentException if a kind counts less than in the previous counters, naming the kind
     */
    public IdentifierCounters requireNotBelow(IdentifierCounters previous) {
        Objects.requireNonNull(previous, "previous");
        previous.values.forEach((kind, current) -> {
            var value = counter(kind);
            if (value < current) {
                throw new IllegalArgumentException(
                        "the counter '%s' must not decrease from %d to %d".formatted(kind.wireName(), current, value));
            }
        });
        return this;
    }

    /** @return whether no kind is counted */
    public boolean isEmpty() {
        return values.isEmpty();
    }

    /**
     * Allocates the next identifier number of a kind and counts it as a replace target of the caller's transaction: the
     * scope's status document is read under the caller's lock, its counter of the kind is set to counter + 1 and the
     * updated status is added to the transaction. A transaction that is not committed leaves the counter unchanged, so
     * a later allocation takes the same number again; a committed number is never reused.
     *
     * @param kind        a counted identifier kind
     * @param transaction an open transaction of the scope whose identifier is allocated
     * @return the allocated identifier number, counter + 1
     * @throws IllegalStateException if the scope has no status document or the transaction was committed
     */
    public static long allocate(Kind kind, ScopeTransaction transaction) {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(transaction, "transaction");
        var store = new WorkflowStatusStore(transaction.scope());
        var status = store.read(transaction).orElseThrow(() -> new IllegalStateException(
                "The scope %s has no status document to allocate an identifier in".formatted(transaction.scope().pathBase())));
        var next = status.counters().next(kind);
        store.update(transaction, current -> current.withCounters(current.counters().with(kind, next)));
        return next;
    }

    /**
     * One counted identifier kind of the status schema ({@code counters} properties), in schema order. The constants
     * mirror the schema's counted kinds; {@code WorkflowStatusSchemaParityTest} pins their names and order, because the
     * byte-stable schema is the contract and the engine adds no code-generation plugin.
     *
     * @since 0.1
     */
    public enum Kind {

        /** Finding identifiers, {@code F-<n>}. */
        FINDING_ID("finding_id"),
        /** Amendment identifiers, {@code A-<n>}. */
        AMENDMENT_ID("amendment_id"),
        /** Owed-item identifiers. */
        OWED_ID("owed_id"),
        /** Request identifiers. */
        REQUEST_ID("request_id"),
        /** Failure identifiers. */
        FAILURE_ID("failure_id"),
        /** Evidence identifiers. */
        EVIDENCE_ID("evidence_id"),
        /** Batch identifiers. */
        BATCH_ID("batch_id"),
        /** Proposal identifiers. */
        PROPOSAL_ID("proposal_id"),
        /** Re-planning identifiers. */
        REPLAN_ID("replan_id"),
        /** Follow-up identifiers. */
        FOLLOW_UP_ID("follow_up_id"),
        /** Waiver identifiers. */
        WAIVER_ID("waiver_id"),
        /** Question identifiers. */
        QUESTION_ID("question_id"),
        /** Decision identifiers, {@code D-<n>}. */
        DECISION_ID("decision_id"),
        /** Envelope identifiers. */
        ENVELOPE_ID("envelope_id"),
        /** Plan task identifiers. */
        TASK_ID("task_id");

        private final String wireName;

        Kind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the kind in the schema and in the status document */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a kind in the status document
         * @return the kind of that name; empty if no kind has it
         */
        public static Optional<Kind> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }
}
