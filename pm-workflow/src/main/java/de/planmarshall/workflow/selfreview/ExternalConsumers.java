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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.selfreview.ConsumerLookup.Consumer;
import de.planmarshall.workflow.selfreview.ConsumerLookup.Found;
import de.planmarshall.workflow.selfreview.ConsumerLookup.NotDerived;

/**
 * Who uses the changed symbols from outside the footprint. The consumers are context of the review and no candidates.
 *
 * @param symbols one entry per changed symbol that exists at the head and that another file can use
 * @since 0.1
 */
public record ExternalConsumers(List<SymbolConsumers> symbols) {

    /** The most consumers listed per symbol. */
    static final int PER_SYMBOL = 20;

    /** The most consumers listed per round. */
    static final int PER_ROUND = 200;

    private static final Comparator<Consumer> BY_PLACE = Comparator.comparing(Consumer::path)
            .thenComparing(consumer -> consumer.lines().first()).thenComparing(consumer -> consumer.lines().last());

    /** Whether a test reaches a symbol. A pointer for the reviewer and no evidence that the change is tested. */
    public enum Tested {
        /** A test uses the symbol itself. */
        DIRECT("direct"),
        /** A test uses a direct consumer of the symbol. */
        VIA_CALLER("via_caller"),
        /** No test uses the symbol or one of its direct consumers. */
        NONE("none"),
        /** No test was found, and the consumers of the symbol or of one of its consumers are not known. */
        NOT_DERIVED("not_derived");

        private final String wireName;

        Tested(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the facts of a round */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The consumers of one symbol.
     *
     * @param symbol      the changed symbol
     * @param reason      why its consumers are not known; {@code null} when they are
     * @param listed      the consumers outside the footprint within the bounds, ordered by path and line
     * @param total       the number of consumers outside the footprint
     * @param tested      whether a test reaches the symbol
     * @param via         the direct consumer a test was reached through; {@code null} unless one was
     * @param nearestTest the test that was reached through it; {@code null} unless one was
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record SymbolConsumers(DeclaredSymbol symbol, @Nullable String reason, List<Consumer> listed, int total,
    Tested tested, @Nullable Consumer via, @Nullable Consumer nearestTest) {

        /** @throws NullPointerException if a required component is {@code null} */
        public SymbolConsumers {
            Objects.requireNonNull(symbol, "symbol");
            Objects.requireNonNull(tested, "tested");
            listed = List.copyOf(Objects.requireNonNull(listed, "listed"));
        }

        /** @return whether the consumers of the symbol are known */
        public boolean derived() {
            return reason == null;
        }

        /** @return the consumers the bounds left out */
        public int omitted() {
            return total - listed.size();
        }
    }

    /**
     * Copies the list.
     *
     * @throws NullPointerException if the list or an element is {@code null}
     */
    public ExternalConsumers {
        symbols = List.copyOf(Objects.requireNonNull(symbols, "symbols"));
    }

    /**
     * Derives the consumers of the changed symbols.
     *
     * @param changed   the symbols the change declares or changes
     * @param footprint the paths of the footprint
     * @param lookup    finds the consumers
     * @return the consumers of every symbol that exists at the head and is visible outside its file
     */
    static ExternalConsumers of(List<DeclaredSymbol> changed, Set<String> footprint, ConsumerLookup lookup) {
        var symbols = new ArrayList<SymbolConsumers>();
        var left = PER_ROUND;
        for (var symbol : changed) {
            if (symbol.visible() && symbol.atHead().isPresent()) {
                var derived = derive(symbol, footprint, lookup);
                var bound = Math.min(left, Math.min(PER_SYMBOL, derived.listed().size()));
                symbols.add(derived.toBuilder().listed(derived.listed().subList(0, bound)).build());
                left -= bound;
            }
        }
        return new ExternalConsumers(symbols);
    }

    private static SymbolConsumers derive(DeclaredSymbol symbol, Set<String> footprint, ConsumerLookup lookup) {
        return switch (lookup.consumers(symbol)) {
            case NotDerived(var reason) -> SymbolConsumers.builder().symbol(symbol).reason(reason).listed(List.of())
                    .tested(Tested.NOT_DERIVED).build();
            case Found(var consumers) -> {
                var external = consumers.stream().filter(consumer -> !footprint.contains(consumer.path()))
                        .sorted(BY_PLACE).toList();
                var known = SymbolConsumers.builder().symbol(symbol).listed(external).total(external.size())
                        .tested(Tested.DIRECT).build();
                yield consumers.stream().anyMatch(Consumer::test) ? known
                        : throughCaller(known, consumers.stream().sorted(BY_PLACE).toList(), lookup);
            }
        };
    }

    private static SymbolConsumers throughCaller(SymbolConsumers known, List<Consumer> callers,
            ConsumerLookup lookup) {
        var asked = new HashSet<DeclaredSymbol>();
        var tested = Tested.NONE;
        for (var caller : callers) {
            var within = caller.within();
            if (within != null && asked.size() < PER_SYMBOL && asked.add(within)) {
                var answer = lookup.consumers(within);
                if (answer instanceof Found(var next)) {
                    var test = next.stream().filter(Consumer::test).min(BY_PLACE);
                    if (test.isPresent()) {
                        return known.toBuilder().tested(Tested.VIA_CALLER).via(caller).nearestTest(test.get()).build();
                    }
                } else {
                    tested = Tested.NOT_DERIVED;
                }
            } else if (within == null || !asked.contains(within)) {
                tested = Tested.NOT_DERIVED;
            }
        }
        return known.toBuilder().tested(tested).build();
    }

    /** @return the symbols whose consumers are not known */
    public int notDerived() {
        return (int) symbols.stream().filter(symbol -> !symbol.derived()).count();
    }

    /** @return the consumers as the facts of the review task carry them, one entry per symbol */
    List<Map<String, Object>> asFacts() {
        return symbols.stream().map(ExternalConsumers::asFact).toList();
    }

    private static Map<String, Object> asFact(SymbolConsumers consumers) {
        var fact = new LinkedHashMap<String, Object>();
        fact.put("symbol", consumers.symbol().name());
        fact.put("path", consumers.symbol().path());
        fact.put("tested", consumers.tested().wireName());
        var reason = consumers.reason();
        if (reason != null) {
            fact.put("consumers", "not_derived");
            fact.put("reason", reason);
            return fact;
        }
        fact.put("external_consumers", consumers.listed().stream().map(ExternalConsumers::place).toList());
        fact.put("consumers_total", consumers.total());
        fact.put("consumers_omitted", consumers.omitted());
        var via = consumers.via();
        var test = consumers.nearestTest();
        if (via != null && test != null) {
            fact.put("via", place(via));
            fact.put("nearest_test", place(test));
        }
        return fact;
    }

    private static Map<String, Object> place(Consumer consumer) {
        return Map.of("path", consumer.path(), "first_line", consumer.lines().first(), "last_line",
                consumer.lines().last(), "test", consumer.test());
    }
}
