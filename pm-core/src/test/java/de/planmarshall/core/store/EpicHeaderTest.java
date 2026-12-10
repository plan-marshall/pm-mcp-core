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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.EpicHeader.Lifecycle;
import de.planmarshall.core.store.EpicHeader.Source;
import de.planmarshall.core.store.EpicHeader.SourceKind;
import de.planmarshall.core.store.EpicHeader.TerminalReason;
import de.planmarshall.core.store.EpicHeader.Workstream;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The epic header record keeps the one invariant of its schema file — {@code terminal_reason} is set exactly when
 * {@code lifecycle} is {@code terminal} — and the copy methods of the groups a consumer changes.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds its value under test in the assertion, by design
@DisplayName("Epic header record")
class EpicHeaderTest {

    private static final Instant AT = Instant.parse("2026-12-10T09:00:00Z");

    private static EpicHeader header() {
        return CoreGenerators.epicHeaders().next();
    }

    /** A fresh builder of the header's own members, so a case mutates one member of an otherwise valid header. */
    private static EpicHeader.EpicHeaderBuilder copyOf(EpicHeader header) {
        return EpicHeader.builder()
                .formatVersion(header.formatVersion())
                .epicId(header.epicId())
                .title(header.title())
                .createdAt(header.createdAt())
                .sources(header.sources())
                .intent(header.intent())
                .workstreams(header.workstreams())
                .parallelizationScope(header.parallelizationScope())
                .autoStart(header.autoStart())
                .overlapMaxFiles(header.overlapMaxFiles())
                .lifecycle(header.lifecycle())
                .terminalReason(header.terminalReason())
                .archivedAt(header.archivedAt());
    }

    @Test
    @DisplayName("a terminal reason is set exactly when the lifecycle is terminal")
    void terminalReasonCouplesToLifecycle() {
        var header = header();

        var nonTerminal = assertThrows(IllegalArgumentException.class,
                () -> copyOf(header).terminalReason(TerminalReason.COMPLETED).build(),
                "a non-terminal header refuses a terminal reason");
        var terminal = assertThrows(IllegalArgumentException.class,
                () -> copyOf(header).lifecycle(Lifecycle.TERMINAL).build(),
                "a terminal header refuses a missing terminal reason");

        assertAll(
                () -> assertTrue(nonTerminal.getMessage().contains("'terminal_reason'"),
                        "the refusal names the member terminal_reason"),
                () -> assertTrue(terminal.getMessage().contains("'terminal_reason'"),
                        "the refusal names the member terminal_reason"));
    }

    @Test
    @DisplayName("terminated sets the terminal lifecycle, the reason and the archive instant")
    void terminatedSetsTheTerminalGroup() {
        var header = header();

        var terminal = header.terminated(TerminalReason.CANCELLED, AT);

        assertAll("the termination's group",
                () -> assertEquals(Lifecycle.TERMINAL, terminal.lifecycle(), "the lifecycle is terminal"),
                () -> assertEquals(TerminalReason.CANCELLED, terminal.terminalReason(), "the terminal reason is kept"),
                () -> assertEquals(AT, terminal.archivedAt(), "the archive instant is kept"),
                () -> assertEquals(header.epicId(), terminal.epicId(), "the identity is unchanged"),
                () -> assertEquals(header.sources(), terminal.sources(), "the sources are unchanged"));
    }

    @Test
    @DisplayName("withSettings changes only the three settings")
    void withSettingsChangesOnlyTheSettings() {
        var header = header();

        var changed = header.withSettings(7, !header.autoStart(), header.overlapMaxFiles() + 1);

        assertAll("the settings' group",
                () -> assertEquals(7, changed.parallelizationScope(), "the scope is the new one"),
                () -> assertEquals(!header.autoStart(), changed.autoStart(), "the mode is the new one"),
                () -> assertEquals(header.overlapMaxFiles() + 1, changed.overlapMaxFiles(),
                        "the overlap bound is the new one"),
                () -> assertEquals(header.lifecycle(), changed.lifecycle(), "the lifecycle is unchanged"),
                () -> assertEquals(header.intent(), changed.intent(), "the intent is unchanged"));
    }

    @Test
    @DisplayName("withDecomposition sets the intent, the workstreams and the lifecycle")
    void withDecompositionSetsItsGroup() {
        var header = header();
        var intent = CoreGenerators.epicIntents().next();
        var workstreams = List.of(new Workstream("ws-1", "The first workstream", 1));

        var decomposed = header.withDecomposition(intent, workstreams, Lifecycle.ACTIVE);

        assertAll("the decomposition's group",
                () -> assertEquals(intent, decomposed.intent(), "the intent is the new one"),
                () -> assertEquals(workstreams, decomposed.workstreams(), "the workstreams are the new ones"),
                () -> assertEquals(Lifecycle.ACTIVE, decomposed.lifecycle(), "the lifecycle is active"),
                () -> assertEquals(header.terminalReason(), decomposed.terminalReason(),
                        "the terminal reason is unchanged"),
                () -> assertEquals(header.parallelizationScope(), decomposed.parallelizationScope(),
                        "the settings are unchanged"));
    }

    @Test
    @DisplayName("an intent may be absent after a decomposition")
    void decompositionMayLeaveTheIntentAbsent() {
        var decomposed = header().withDecomposition(null, List.of(), Lifecycle.DECOMPOSING);

        assertAll("an absent intent",
                () -> assertNull(decomposed.intent(), "the intent stays absent"),
                () -> assertTrue(decomposed.workstreams().isEmpty(), "the workstreams are empty"),
                () -> assertEquals(Lifecycle.DECOMPOSING, decomposed.lifecycle(), "the lifecycle is decomposing"));
    }

    @Test
    @DisplayName("the bounds of the header are the schema file's")
    void headerBounds() {
        var header = header();

        assertAll("the header's bounds",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(header).formatVersion(2).build(), "another format version is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(header).epicId("Epic_Id").build(), "a non-identifier epic id is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(header).title("").build(), "an empty title is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(header).title(Generators.letterStrings(201, 250).next()).build(),
                        "a title above 200 characters is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(header).parallelizationScope(0).build(), "a scope below 1 is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(header).overlapMaxFiles(-1).build(), "an overlap bound below 0 is refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> copyOf(header).lifecycle(null).build(), "an absent lifecycle is refused"));
    }

    @Test
    @DisplayName("the source's bounds are the schema file's")
    void sourceBounds() {
        var digest = header().sources().getFirst().digest();

        assertAll("the source's bounds",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> Source.builder().sourceId("").kind(SourceKind.DESCRIPTION).digest(digest).build(),
                        "an empty source id is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> Source.builder().sourceId("s-1").kind(SourceKind.DESCRIPTION)
                                .reference(Generators.letterStrings(2049, 2100).next()).digest(digest).build(),
                        "a reference above 2048 characters is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> Source.builder().sourceId("s-1").kind(SourceKind.DESCRIPTION)
                                .digest("A".repeat(64)).build(),
                        "an upper-case digest is refused"));
    }

    @Test
    @DisplayName("the workstream's bounds are the schema file's")
    void workstreamBounds() {
        assertAll("the workstream's bounds",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new Workstream("-ws", "A workstream", 1), "a leading dash is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new Workstream("ws-1", "ab", 1), "a title below 3 characters is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new Workstream("ws-1", "A workstream", 0), "an order below 1 is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new Workstream("ws-1", "A workstream", 1000), "an order above 999 is refused"));
    }

    @Test
    @DisplayName("a supplementary character counts as one character of a bound")
    void supplementaryCharactersCountAsOneCharacter() {
        var header = header();
        var supplementary = "\uD83D\uDE00";
        var digest = header.sources().getFirst().digest();

        assertAll("supplementary characters",
                () -> assertDoesNotThrow(() -> copyOf(header).title(supplementary.repeat(200)).build(),
                        "200 supplementary characters are a valid title"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(header).title(supplementary.repeat(201)).build(),
                        "201 supplementary characters are refused"),
                () -> assertDoesNotThrow(() -> new Workstream("ws-1", supplementary.repeat(3), 1),
                        "three supplementary characters are a workstream title"),
                () -> assertDoesNotThrow(() -> Source.builder().sourceId("s-1").kind(SourceKind.DESCRIPTION)
                                .reference(supplementary.repeat(2048)).digest(digest).build(),
                        "2048 supplementary characters are a reference"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> Source.builder().sourceId("s-1").kind(SourceKind.DESCRIPTION)
                                .reference(supplementary.repeat(2049)).digest(digest).build(),
                        "2049 supplementary characters are refused"));
    }
}
