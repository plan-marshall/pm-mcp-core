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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.service.NeedsOperator.Changed;
import de.planmarshall.core.service.NeedsOperator.ScopeType;
import de.planmarshall.core.service.NeedsOperatorSource.Entry;
import de.planmarshall.core.service.NeedsOperatorSource.Kind;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The {@code needs_operator} composer: the closed kinds in their specification order at each scope, an unreadable
 * store as {@code unavailable} and never {@code 0}, and exactly one change event per change.
 */
@EnableGeneratorController
@DisplayName("Needs operator composer")
class NeedsOperatorTest {

    private static final Instant AT = Instant.parse("2026-12-01T08:00:00Z");

    private static String message() {
        return CoreGenerators.lowerCaseWords(3, 10).next();
    }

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

    private static Entry entry(Kind kind, long count, @Nullable String address) {
        return entry(kind, count, address, null);
    }

    private static Entry entry(Kind kind, long count, @Nullable String address, @Nullable Instant since) {
        return new Entry(kind, count, address == null ? "/api/v1/plans/p/items/" + kind.wireName() : address, since);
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
                        "the summary lists every kind in closed order"),
                () -> assertEquals(16L, summary.total(), "the total sums the counts of all kinds"));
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
        expect(failing.contributions()).andThrow(new UncheckedIOException(new IOException(message())));
        expect(failing.ownedKinds()).andReturn(List.of(Kind.DECISION));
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
        expect(silent.ownedKinds()).andReturn(List.of(Kind.DECISION, Kind.WAIVER_REQUEST));
        replay(silent);

        var summary = NeedsOperator.summarize(List.of(silent));

        assertFalse(summary.available(), "a null contribution marks the summary unavailable");
        assertTrue(summary.entries().isEmpty(), "an unavailable summary claims no kind count");
        verify(silent);
    }

    @Test
    @DisplayName("yields the closed order at each of the four scopes")
    void closedOrderAtEachScope() {
        var kinds = List.of(Kind.OPERATOR_WAIT, Kind.INTEGRITY_HOLD, Kind.STALLED, Kind.SETUP);
        var source = repeatedSource(
                kinds.reversed().stream().map(kind -> entry(kind, 1, null)).toArray(Entry[]::new));

        for (var scope : ScopeType.values()) {
            var summary = NeedsOperator.summarize(scope, List.of(source));
            assertEquals(kinds, summary.entries().stream().map(Entry::kind).toList(),
                    "each of the four scopes lists the kinds in closed order");
        }
    }

    @Test
    @DisplayName("a refused kit item counts for the machine and the project alone")
    void kitRefusedCountsForMachineAndProject() {
        var source = repeatedSource(entry(Kind.KIT_REFUSED, 1, null));

        var machine = NeedsOperator.summarize(ScopeType.MACHINE, List.of(source));
        var project = NeedsOperator.summarize(ScopeType.PROJECT, List.of(source));
        var plan = NeedsOperator.summarize(ScopeType.PLAN, List.of(source));

        assertAll("kit_refused has its scopes",
                () -> assertEquals(List.of(Kind.KIT_REFUSED),
                        machine.entries().stream().map(Entry::kind).toList(), "the machine keeps kit_refused"),
                () -> assertEquals(List.of(Kind.KIT_REFUSED),
                        project.entries().stream().map(Entry::kind).toList(), "the project keeps kit_refused"),
                () -> assertTrue(plan.entries().isEmpty(), "a plan has no kit_refused"));
    }

    @Test
    @DisplayName("scope restricts the kinds: machine keeps machine kinds, project keeps project kinds")
    void scopeRestrictsKinds() {
        var source = repeatedSource(entry(Kind.DECISION, 1, null), entry(Kind.CREDENTIAL, 1, null),
                entry(Kind.SETUP, 1, null));

        var machine = NeedsOperator.summarize(ScopeType.MACHINE, List.of(source));
        var project = NeedsOperator.summarize(ScopeType.PROJECT, List.of(source));

        assertAll("each scope composes its own kinds",
                () -> assertEquals(List.of(Kind.SETUP, Kind.CREDENTIAL),
                        machine.entries().stream().map(Entry::kind).toList(),
                        "the machine keeps machine kinds and setup"),
                () -> assertEquals(List.of(Kind.DECISION, Kind.SETUP),
                        project.entries().stream().map(Entry::kind).toList(),
                        "the project keeps project kinds and setup"));
    }

    @Test
    @DisplayName("a failed source names the kinds it makes unavailable")
    void failedSourceNamesUnavailableKinds() {
        NeedsOperatorSource failing = createMock(NeedsOperatorSource.class);
        expect(failing.contributions()).andThrow(new IllegalStateException(message()));
        expect(failing.ownedKinds()).andReturn(List.of(Kind.DECISION, Kind.WAIVER_REQUEST));
        replay(failing);

        var summary = NeedsOperator.summarize(ScopeType.PLAN, List.of(failing));

        assertAll("a failed source reports unavailable kinds, not one flag",
                () -> assertFalse(summary.available(), "the summary is unavailable"),
                () -> assertEquals(List.of(Kind.DECISION, Kind.WAIVER_REQUEST), summary.unavailableKinds(),
                        "only the failed source's kinds are named unavailable"));
    }

    @Test
    @DisplayName("a failed findings source leaves a readable decision source available")
    void failedSourceNamesOnlyItsOwnedKinds() {
        var reading = source(entry(Kind.DECISION, 1, null));
        NeedsOperatorSource findings = createMock(NeedsOperatorSource.class);
        expect(findings.contributions()).andThrow(new IllegalStateException(message()));
        expect(findings.ownedKinds()).andReturn(List.of(Kind.FINDINGS));
        replay(findings);

        var summary = NeedsOperator.summarize(ScopeType.PROJECT, List.of(reading, findings));

        assertAll("a failed source marks only its owned kind unavailable",
                () -> assertEquals(List.of(Kind.DECISION), summary.entries().stream().map(Entry::kind).toList(),
                        "the readable source still contributes its decision"),
                () -> assertEquals(List.of(Kind.FINDINGS), summary.unavailableKinds(),
                        "the failed findings source marks only findings unavailable"));
        verify(reading, findings);
    }

    @Test
    @DisplayName("duplicate addresses aggregate before summing, independent of source order")
    void duplicateAddressesAggregateIndependentOfOrder() {
        var setupA = entry(Kind.SETUP, 1, "/api/v1/projects/p/workspace/setup/Q-001");
        var setupB = entry(Kind.SETUP, 1, "/api/v1/projects/p/workspace/setup/Q-002");
        var first = NeedsOperator.summarize(ScopeType.PROJECT,
                List.of(source(setupA, setupB, setupB)));
        var second = NeedsOperator.summarize(ScopeType.PROJECT,
                List.of(source(setupB, setupB, setupA)));

        assertAll("duplicate addresses are counted once regardless of order",
                () -> assertEquals(2L, first.entries().getFirst().count(),
                        "A then B, B counts each address once"),
                () -> assertEquals(2L, second.entries().getFirst().count(),
                        "B, B then A counts each address once"),
                () -> assertEquals(first.total(), second.total(), "the total is independent of source order"));
    }

    @Test
    @DisplayName("the workspace setup count is not multiplied by the number of plans")
    void workspaceSetupNotMultiplied() {
        var setup = entry(Kind.SETUP, 1, "/api/v1/projects/project-1/workspace/setup/Q-001");
        var project = NeedsOperator.summarize(ScopeType.PROJECT, List.of(source(setup), source(setup)));

        assertAll("the workspace setup appears once",
                () -> assertEquals(1L, project.entries().stream().filter(entry -> entry.kind() == Kind.SETUP)
                        .findFirst().orElseThrow().count(), "the setup count is one, not one per plan"),
                () -> assertEquals(List.of(Kind.SETUP), project.entries().stream().map(Entry::kind).toList(),
                        "the project summary carries the workspace setup"));
    }

    @Test
    @DisplayName("a kind waits since its oldest item, whichever source counts it")
    void aKindWaitsSinceItsOldestItem() {
        var younger = source(entry(Kind.DECISION, 1, "/api/v1/plans/p/decisions/Q-001", AT.plusSeconds(60)));
        var older = source(entry(Kind.DECISION, 2, "/api/v1/plans/q/decisions/Q-002", AT));

        var entry = NeedsOperator.summarize(List.of(younger, older)).entries().getFirst();

        assertAll("the merged entry",
                () -> assertEquals(Optional.of(AT), entry.waitsSince(), "the entry waits since the oldest item"),
                () -> assertEquals("/api/v1/plans/p/decisions/Q-001", entry.address(),
                        "the address stays the first item's"));
    }

    @Test
    @DisplayName("a source that cannot tell since when leaves the merged instant open")
    void anUntoldInstantStaysOpen() {
        var telling = source(entry(Kind.SETUP, 1, "/api/v1/plans/p/setup/Q-001", AT));
        var silent = source(entry(Kind.SETUP, 1, "/api/v1/plans/q/setup/Q-002", null));

        var entry = NeedsOperator.summarize(List.of(telling, silent)).entries().getFirst();

        assertAll("the merged entry",
                () -> assertEquals(2L, entry.count(), "both items are counted"),
                () -> assertEquals(Optional.empty(), entry.waitsSince(), "the oldest item may be the silent one"));
    }

    @Test
    @DisplayName("two summaries that differ in an instant alone announce nothing")
    void anInstantAloneIsNoChange() {
        var before = NeedsOperator.summarize(List.of(source(entry(Kind.DECISION, 1, null, AT))));
        var later = NeedsOperator.summarize(List.of(source(entry(Kind.DECISION, 1, null, AT.plusSeconds(5)))));
        var two = NeedsOperator.summarize(List.of(source(entry(Kind.DECISION, 2, null, AT))));
        var elsewhere = NeedsOperator.summarize(
                List.of(source(entry(Kind.DECISION, 1, "/api/v1/plans/p/decisions/Q-009", AT))));
        var events = new ArrayList<Changed>();

        var instant = NeedsOperator.announceChange(ScopeType.PLAN, "p", before, later, events::add);
        var count = NeedsOperator.announceChange(ScopeType.PLAN, "p", before, two, events::add);
        var address = NeedsOperator.announceChange(ScopeType.PLAN, "p", before, elsewhere, events::add);

        assertAll("what counts as a change",
                () -> assertNotEquals(before, later, "the two summaries do differ"),
                () -> assertFalse(instant, "a changed instant alone is no change"),
                () -> assertTrue(count, "a changed count is a change"),
                () -> assertTrue(address, "a changed address is a change"),
                () -> assertEquals(List.of(two, elsewhere), events.stream().map(Changed::summary).toList(),
                        "only the two changes are announced"));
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
