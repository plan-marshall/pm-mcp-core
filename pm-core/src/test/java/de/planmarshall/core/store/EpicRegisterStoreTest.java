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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.newCapture;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.EpicRegisterItem.Origin;
import de.planmarshall.core.store.EpicRegisterItem.OriginKind;
import de.planmarshall.core.store.EpicRegisterItem.Register;
import de.planmarshall.core.store.EpicRegisterItem.State;
import de.planmarshall.core.store.EpicRegisterItem.Trigger;
import de.planmarshall.core.store.EpicRegisterItem.TriggerKind;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The register store appends under the epic lock, allocates an item id that is never reused (an unparseable line's id
 * included), reads every item at its last readable line while naming an unreadable one, filters the open findings, and
 * refuses a change of an unknown item and a change that does not keep the item's identity.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Epic register store")
class EpicRegisterStoreTest {

    private static final Instant AT = Instant.parse("2026-12-11T09:00:00Z");

    @TempDir
    Path base;

    private Path ledgerDirectory;
    private LockKey epicLock;
    private RecordingLockManager locks;
    private AuditSink audit;
    private EpicRegisterStore store;

    @BeforeEach
    void createStore() throws Exception {
        var project = "project-" + CoreGenerators.lowerCaseWords(4, 8).next();
        var epicId = "epic-" + CoreGenerators.lowerCaseWords(4, 8).next();
        ledgerDirectory = base.resolve("epics").resolve(epicId);
        Files.createDirectories(ledgerDirectory);
        epicLock = LockKey.epic(base, project, epicId);
        locks = new RecordingLockManager();
        audit = AuditSinkDoubles.capturing(newCapture());
        store = new EpicRegisterStore(ledgerDirectory, epicLock, locks);
    }

    private static Origin observation() {
        return new Origin(OriginKind.OBSERVATION, null);
    }

    private EpicRegisterItem openFinding(String statement) {
        return store.open(Register.FINDINGS, statement, List.of("PM-WF-15"), observation(), null, AT, audit);
    }

    private EpicRegisterItem openWatch() {
        return store.open(Register.WATCHES, "A watch", List.of("PM-WF-15"), observation(),
                new Trigger(TriggerKind.BASE_ADVANCED, null, List.of("pm-core/src/main/java")), AT, audit);
    }

    @Test
    @DisplayName("an opened item takes the next id and reads back as its current record")
    void opensAndReads() {
        var first = openFinding("A finding");
        var second = openFinding("Another finding");

        assertAll("the opened items",
                () -> assertEquals("EI-1", first.itemId(), "the first item takes the first id"),
                () -> assertEquals("EI-2", second.itemId(), "the second item takes the next id"),
                () -> assertEquals(List.of(first, second), store.current().items(),
                        "both items are the current records"),
                () -> assertEquals(first, store.item("EI-1").orElseThrow(), "an item reads by its id"),
                () -> assertEquals(List.of(first, second), store.openFindings(), "both are open findings"));
    }

    @Test
    @DisplayName("the current record of an item is its last readable line")
    void currentIsTheLastReadableLine() {
        var finding = openFinding("A finding");
        var kept = EpicRegisterItem.builder().formatVersion(1).itemId(finding.itemId()).register(Register.FINDINGS)
                .statement(finding.statement()).rules(finding.rules()).origin(finding.origin()).state(State.KEPT)
                .openedAt(finding.openedAt()).updatedAt(AT).build();
        store.change(kept, audit);
        var dropped = EpicRegisterItem.builder().formatVersion(1).itemId(finding.itemId()).register(Register.FINDINGS)
                .statement(finding.statement()).rules(finding.rules()).origin(finding.origin()).state(State.DROPPED)
                .dropReason("fixed already").openedAt(finding.openedAt()).updatedAt(AT).build();
        store.change(dropped, audit);

        assertAll("the current record",
                () -> assertEquals(dropped, store.item(finding.itemId()).orElseThrow(),
                        "the last readable line is the current record"),
                () -> assertEquals(List.of(), store.openFindings(), "a dropped finding is no open finding"));
    }

    @Test
    @DisplayName("a finding moved to the watches reads as a watch")
    void movesToTheWatches() {
        var finding = openFinding("A finding");
        var watch = EpicRegisterItem.builder().formatVersion(1).itemId(finding.itemId()).register(Register.WATCHES)
                .statement(finding.statement()).rules(finding.rules()).origin(finding.origin()).state(State.KEPT)
                .trigger(new Trigger(TriggerKind.LANDING, "plan-one", List.of()))
                .openedAt(finding.openedAt()).updatedAt(AT).build();

        store.change(watch, audit);

        assertAll("the move",
                () -> assertEquals(watch, store.item(finding.itemId()).orElseThrow(),
                        "the item is a watch now"),
                () -> assertEquals(List.of(), store.openFindings(), "a watch is no open finding"),
                () -> assertEquals(Register.WATCHES,
                        store.current().items().getFirst().register(), "the register is the watches"));
    }

    @Test
    @DisplayName("an id is never reused, an unparseable line's id included")
    void idsAreNeverReused() {
        openFinding("A finding");
        appendRaw("{\"format_version\":1,\"item_id\":\"EI-7\",\"register\":");
        var next = openFinding("Another finding");

        assertEquals("EI-8", next.itemId(), "the unparseable line's id counts");
    }

    @Test
    @DisplayName("an unreadable line is named while the other items stay readable")
    void unreadableLineIsNamed() {
        var finding = openFinding("A finding");
        appendRaw("{\"format_version\":1,\"item_id\":\"EI-9\",\"register\":\"findings\",");

        var listing = store.current();

        assertAll("the unreadable line",
                () -> assertEquals(List.of(finding), listing.items(), "the readable item stays readable"),
                () -> assertEquals(1, listing.refused().size(), "the refused line is named"),
                () -> assertEquals(2L, listing.refused().getFirst().line(), "the second line is refused"));
    }

    @Test
    @DisplayName("a change of an unknown item is refused and writes nothing")
    void refusesAnUnknownChange() {
        var unknown = CoreGenerators.epicRegisterItems().next();
        var before = lines();

        var refusal = assertThrows(IllegalArgumentException.class, () -> store.change(unknown, audit),
                "an unknown item is refused");

        assertAll("the unknown item",
                () -> assertTrue(refusal.getMessage().contains(unknown.itemId()), "the refusal names the item"),
                () -> assertEquals(before, lines(), "nothing was written to the store"));
    }

    @Test
    @DisplayName("a change that does not keep the item's identity is refused")
    void refusesAChangedIdentity() {
        var finding = openFinding("A finding");
        var changed = EpicRegisterItem.builder().formatVersion(1).itemId(finding.itemId())
                .register(Register.FINDINGS).statement(finding.statement()).rules(finding.rules())
                .origin(finding.origin()).state(State.KEPT)
                .openedAt(finding.openedAt().plusSeconds(1)).updatedAt(AT).build();

        var refusal = assertThrows(IllegalArgumentException.class, () -> store.change(changed, audit),
                "a changed opening is refused");

        assertTrue(refusal.getMessage().contains("identity"), "the refusal names the identity");
    }

    @Test
    @DisplayName("every write takes the epic lock")
    void writesUnderTheEpicLock() {
        locks.reset();
        var finding = openFinding("A finding");
        locks.reset();
        var kept = EpicRegisterItem.builder().formatVersion(1).itemId(finding.itemId()).register(Register.FINDINGS)
                .statement(finding.statement()).rules(finding.rules()).origin(finding.origin()).state(State.KEPT)
                .openedAt(finding.openedAt()).updatedAt(AT).build();
        store.change(kept, audit);

        assertAll("the locks",
                () -> assertEquals(List.of(epicLock), locks.acquisitions(), "the change takes the epic lock"));
    }

    @Test
    @DisplayName("a watch opens with its trigger and an open finding without one")
    void opensTheTwoRegisters() {
        var watch = openWatch();
        var finding = openFinding("A finding");

        assertAll("the registers",
                () -> assertEquals(Register.WATCHES, watch.register(), "the watch is in the watches"),
                () -> assertEquals(TriggerKind.BASE_ADVANCED, watch.trigger().kind(), "the watch has its trigger"),
                () -> assertEquals(Register.FINDINGS, finding.register(), "the finding is in the findings"),
                () -> assertNull(finding.trigger(), "the finding has no trigger"));
    }

    private void appendRaw(String line) {
        try {
            Files.write(store.store(), (line + "\n").getBytes(UTF_8), StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private long lines() {
        try {
            if (Files.notExists(store.store())) {
                return 0;
            }
            return Files.readAllLines(store.store()).size();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
