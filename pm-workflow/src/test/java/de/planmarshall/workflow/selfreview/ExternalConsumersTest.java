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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.workflow.finalize.LineRange;
import de.planmarshall.workflow.selfreview.ConsumerLookup.Consumer;
import de.planmarshall.workflow.selfreview.ConsumerLookup.Found;
import de.planmarshall.workflow.selfreview.ConsumerLookup.NotDerived;
import de.planmarshall.workflow.selfreview.DeclaredSymbol.Kind;
import de.planmarshall.workflow.selfreview.ExternalConsumers.Tested;

/** The bounds, the member names and the values of the facts are the contract; the paths only differ. */
@DisplayName("The consumers of a changed symbol outside the footprint")
class ExternalConsumersTest {

    private static final Set<String> FOOTPRINT = Set.of("A.java");
    private static final DeclaredSymbol CHANGED = symbol("A.java", "store", true);

    private final ConsumerLookup lookup = createMock(ConsumerLookup.class);

    private static DeclaredSymbol symbol(String path, String name, boolean visible) {
        return new DeclaredSymbol(path, name, Kind.MEMBER, new LineRange(1, 2), visible);
    }

    private static Consumer consumer(String path, boolean test, @Nullable DeclaredSymbol within) {
        return new Consumer(path, new LineRange(7, 7), test, within);
    }

    private ExternalConsumers derive(DeclaredSymbol... symbols) {
        replay(lookup);
        var consumers = ExternalConsumers.of(List.of(symbols), FOOTPRINT, lookup);
        verify(lookup);
        return consumers;
    }

    @Test
    @DisplayName("two callers outside the footprint are listed, the one of a test source set as test")
    void direct() {
        expect(lookup.consumers(CHANGED)).andReturn(new Found(List.of(consumer("b/CTest.java", true, null),
                consumer("A.java", false, null), consumer("b/B.java", false, null))));

        var fact = derive(CHANGED).asFacts().getFirst();

        assertEquals(Map.of("symbol", "store", "path", "A.java", "tested", "direct", "consumers_total", 2,
                        "consumers_omitted", 0, "external_consumers", List.of(
                                Map.of("path", "b/B.java", "first_line", 7, "last_line", 7, "test", false),
                                Map.of("path", "b/CTest.java", "first_line", 7, "last_line", 7, "test", true))),
                fact, "both consumers, ordered by path");
    }

    @Test
    @DisplayName("without a test consumer the nearest test through a caller is named with the caller")
    void viaCaller() {
        var caller = symbol("b/B.java", "run", true);
        var throughB = consumer("b/B.java", false, caller);
        var test = consumer("b/BTest.java", true, null);
        expect(lookup.consumers(CHANGED)).andReturn(new Found(List.of(throughB)));
        expect(lookup.consumers(caller)).andReturn(new Found(List.of(test)));

        var consumers = derive(CHANGED);

        var derived = consumers.symbols().getFirst();
        assertAll(
                () -> assertEquals(Tested.VIA_CALLER, derived.tested(), "the test is reached through a caller"),
                () -> assertEquals(throughB, derived.via(), "the caller is named with it"),
                () -> assertEquals(test, derived.nearestTest(), "the test is named with it"),
                () -> assertTrue(consumers.asFacts().getFirst().keySet().containsAll(Set.of("via", "nearest_test")),
                        "the facts carry the caller and the test"));
    }

    @Test
    @DisplayName("consumers that cannot be derived are not_derived with the reason and never an empty list")
    void notDerived() {
        expect(lookup.consumers(CHANGED)).andReturn(new NotDerived("index_incomplete"));

        var consumers = derive(CHANGED);

        assertAll(
                () -> assertEquals(Map.of("symbol", "store", "path", "A.java", "tested", "not_derived", "consumers",
                                "not_derived", "reason", "index_incomplete"), consumers.asFacts().getFirst(),
                        "the fact has a reason and no list"),
                () -> assertEquals(1, consumers.notDerived(), "the round counts the symbol"),
                () -> assertThrows(IllegalArgumentException.class, () -> new NotDerived(" "),
                        "an answer without a reason is refused"));
    }

    @Test
    @DisplayName("of 25 callers 20 are listed, the total is 25 and 5 are omitted")
    void boundPerSymbol() {
        var callers = IntStream.range(0, 25).mapToObj(index -> consumer("b/B%02d.java".formatted(index), index == 24,
                null)).toList();
        expect(lookup.consumers(CHANGED)).andReturn(new Found(callers));

        var derived = derive(CHANGED).symbols().getFirst();

        assertAll(
                () -> assertEquals(callers.subList(0, 20), derived.listed(), "the first twenty by path"),
                () -> assertEquals(25, derived.total(), "the total counts every caller"),
                () -> assertEquals(5, derived.omitted(), "five callers are left out"),
                () -> assertEquals(Tested.DIRECT, derived.tested(), "a test beyond the bound still counts"));
    }

    @Test
    @DisplayName("a round lists at most 200 consumers and still says how many each symbol has")
    void boundPerRound() {
        var callers = IntStream.range(0, 20).mapToObj(index -> consumer("b/T%02d.java".formatted(index), true, null))
                .toList();
        var symbols = new ArrayList<DeclaredSymbol>();
        for (var index = 0; index < 11; index++) {
            var symbol = symbol("A.java", "m" + index, true);
            symbols.add(symbol);
            expect(lookup.consumers(symbol)).andReturn(new Found(callers));
        }

        var last = derive(symbols.toArray(DeclaredSymbol[]::new)).symbols().getLast();

        assertTrue(last.listed().isEmpty(), "the round has listed its two hundred");
        assertEquals(20, last.omitted(), "the omitted ones are counted");
    }

    @Test
    @DisplayName("a private symbol and one that is gone at the head have no entry (matched control)")
    void notVisible() {
        var gone = new DeclaredSymbol("A.java", "old", Kind.MEMBER, null, true);

        assertTrue(derive(symbol("A.java", "hidden", false), gone).symbols().isEmpty(), "nobody is asked for them");
    }

    @Test
    @DisplayName("a caller whose own consumers are not known leaves the test not_derived, not none")
    void callerNotDerived() {
        var caller = symbol("b/B.java", "run", true);
        expect(lookup.consumers(CHANGED)).andReturn(new Found(List.of(consumer("b/B.java", false, caller))));
        expect(lookup.consumers(caller)).andReturn(new NotDerived("lsp_unavailable"));

        var derived = derive(CHANGED).symbols().getFirst();

        assertEquals(Tested.NOT_DERIVED, derived.tested(), "a test may still be there");
        assertTrue(derived.derived(), "the direct consumers are known");
    }

    @Test
    @DisplayName("a symbol nobody uses, or whose callers no test uses, is tested none")
    void none() {
        var caller = symbol("b/B.java", "run", true);
        var unused = symbol("A.java", "unused", true);
        expect(lookup.consumers(CHANGED)).andReturn(new Found(List.of(consumer("b/B.java", false, caller))));
        expect(lookup.consumers(caller)).andReturn(new Found(List.of(consumer("b/D.java", false, null))));
        expect(lookup.consumers(unused)).andReturn(new Found(List.of()));

        var consumers = derive(CHANGED, unused);

        assertEquals(List.of(Tested.NONE, Tested.NONE),
                consumers.symbols().stream().map(ExternalConsumers.SymbolConsumers::tested).toList(),
                "no test reaches either of them");
        assertFalse(consumers.asFacts().getLast().containsKey("reason"), "a known zero has no reason");
    }
}
