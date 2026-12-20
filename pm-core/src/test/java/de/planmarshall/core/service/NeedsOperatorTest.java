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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.service.NeedsOperator.Changed;
import de.planmarshall.core.service.NeedsOperator.ScopeType;
import de.planmarshall.core.service.NeedsOperatorSource.Entry;
import de.planmarshall.core.service.NeedsOperatorSource.Kind;

/**
 * The {@code needs_operator} composer: the closed 14 kinds in their specification order at each scope, an unreadable
 * store as {@code unavailable} and never {@code 0}, and exactly one change event per change.
 */
@DisplayName("Needs operator composer")
class NeedsOperatorTest {

    private static NeedsOperatorSource source(Entry... entries) {
        NeedsOperatorSource source = createMock(NeedsOperatorSource.class);
        expect(source.contributions()).andReturn(List.of(entries));
        replay(source);
        return source;
    }

    private static NeedsOperatorSource repeatedSource(Entry... entries) {
        NeedsOperatorSource source = createMock(NeedsOperatorSource.class);
        expect(source.contributions()).andReturn(List.of(entries)).anyTimes();
        replay(source);
        return source;
    }

    private static List<Kind> closedOrder() {
        return List.of(Kind.values());
    }

    private static Entry entry(Kind kind, long count, String address) {
        return new Entry(kind, count, address == null ? "/api/v1/plans/p/items/" + kind.wireName() : address);
    }

    @Test
    @DisplayName("lists the kinds in the closed order and merges counts per kind")
    void listsKindsInClosedOrder() {
        var all = new ArrayList<Entry>();
        for (var kind : closedOrder()) {
            all.add(entry(kind, 1, null));
        }
        var shuffled = new ArrayList<>(all);
        Collections.reverse(shuffled);
        var first = source(shuffled.get(0), shuffled.get(1));
        var second = source(shuffled.subList(2, shuffled.size()).toArray(Entry[]::new));

        var summary = NeedsOperator.summarize(List.of(first, second));

        assertAll(
                () -> assertTrue(summary.available(), "every source answered, summary is available"),
                () -> assertEquals(closedOrder(), summary.entries().stream().map(Entry::kind).toList(),
                        "the summary lists the 14 kinds in closed order"),
                () -> assertEquals(14L, summary.total(), "the total sums the counts of all kinds"));
        verify(first, second);
    }

    @Test
    @DisplayName("merges two contributions of one kind into one entry with both counts")
    void mergesSameKindCounts() {
        var first = source(entry(Kind.DECISION, 1, "/api/v1/plans/p/decisions/Q-001"));
        var second = source(entry(Kind.DECISION, 2, "/api/v1/plans/p/decisions/Q-002"));

        var summary = NeedsOperator.summarize(List.of(first, second));

        assertEquals(1, summary.entries().size(), "one kind yields exactly one entry");
        assertEquals(3L, summary.entries().getFirst().count(), "the counts of one kind are summed");
        assertEquals("/api/v1/plans/p/decisions/Q-001", summary.entries().getFirst().address(),
                "the first contributor keeps the first item address");
        verify(first, second);
    }

    @Test
    @DisplayName("an unreadable source makes the summary unavailable and never zero")
    void unreadableSourceIsUnavailable() {
        var reading = source(entry(Kind.DECISION, 1, null));
        NeedsOperatorSource failing = createMock(NeedsOperatorSource.class);
        expect(failing.contributions()).andThrow(new UncheckedIOException(new IOException("store")));
        replay(failing);

        var summary = NeedsOperator.summarize(List.of(reading, failing));

        assertAll(
                () -> assertFalse(summary.available(), "a failing source marks the summary unavailable"),
                () -> assertEquals(List.of(Kind.DECISION), summary.entries().stream().map(Entry::kind).toList(),
                        "the readable source still contributes its one kind"),
                () -> assertEquals(1L, summary.total(), "the failed source is never counted as zero items"));
        verify(reading, failing);
    }

    @Test
    @DisplayName("a null contribution is treated as an unreadable source")
    void nullContributionIsUnavailable() {
        NeedsOperatorSource silent = createMock(NeedsOperatorSource.class);
        expect(silent.contributions()).andReturn(null);
        replay(silent);

        var summary = NeedsOperator.summarize(List.of(silent));

        assertFalse(summary.available(), "a null contribution marks the summary unavailable");
        assertTrue(summary.entries().isEmpty(), "an unavailable summary claims no kind count");
        verify(silent);
    }

    @Test
    @DisplayName("yields the same closed order at each of the four scopes")
    void closedOrderAtEachScope() {
        var kinds = closedOrder().subList(0, 4);
        var source = repeatedSource(
                kinds.reversed().stream().map(kind -> entry(kind, 1, null)).toArray(Entry[]::new));

        for (var scope : ScopeType.values()) {
            var summary = NeedsOperator.summarize(scope, List.of(source));
            assertEquals(kinds, summary.entries().stream().map(Entry::kind).toList(),
                    "each of the four scopes lists the kinds in closed order");
        }
    }

    @Test
    @DisplayName("announces exactly one change event when the summary changes")
    void announcesOneChangeEvent() {
        var before = NeedsOperator.summarize(List.of(source(entry(Kind.DECISION, 1, null))));
        var after = NeedsOperator.summarize(List.of());
        var unchanged = NeedsOperator.summarize(List.of(source(entry(Kind.DECISION, 1, null))));
        var events = new ArrayList<Changed>();

        var changed = NeedsOperator.announceChange(ScopeType.PLAN, "p", before, after, events::add);
        var same = NeedsOperator.announceChange(ScopeType.PLAN, "p", before, unchanged, events::add);

        assertAll(
                () -> assertTrue(changed, "a different summary is announced as a change"),
                () -> assertFalse(same, "an equal summary is announced as no change"),
                () -> assertEquals(1, events.size(), "exactly one change event is emitted"),
                () -> assertEquals(ScopeType.PLAN, events.getFirst().scope(), "the event carries the scope type"),
                () -> assertEquals("p", events.getFirst().scopeId(), "the event carries the scope id"),
                () -> assertEquals(after, events.getFirst().summary(), "the event carries the new summary"));
    }
}
