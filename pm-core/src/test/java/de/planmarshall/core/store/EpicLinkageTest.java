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
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.store.EpicHeader.Lifecycle;
import de.planmarshall.core.store.EpicHeader.TerminalReason;
import de.planmarshall.core.store.EpicLinkage.Resolution;
import de.planmarshall.core.store.EpicLinkage.State;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The epic linkage resolver derives the four states from {@code origin.epic_id} and the two roots, identifies an archived
 * epic by the {@code epic_id} of its header and not by the dated suffix of its directory, and reads an unreadable header
 * as {@code indeterminate}, never as {@code not_orchestrated}.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Epic linkage")
class EpicLinkageTest {

    @TempDir
    Path base;

    private String project;
    private Path activeRoot;
    private Path archivedRoot;
    private EpicLinkage linkage;

    @BeforeEach
    void createRoots() throws IOException {
        project = CoreGenerators.lowerCaseWords(4, 12).next();
        activeRoot = base.resolve(".marshall").resolve("epics");
        archivedRoot = base.resolve(".marshall").resolve("archived-epics");
        Files.createDirectories(activeRoot);
        Files.createDirectories(archivedRoot);
        linkage = new EpicLinkage(new RecordingLockManager(), base, project);
    }

    /** Writes an epic header the way the epic ledger holds it. */
    static void writeHeader(Path directory, String epicId, Lifecycle lifecycle) throws IOException {
        Files.createDirectories(directory);
        Files.write(directory.resolve("epic.json"), EpicHeaderCodec.write(header(epicId, lifecycle)));
    }

    private static EpicHeader header(String epicId, Lifecycle lifecycle) {
        return EpicHeader.builder()
                .formatVersion(EpicHeader.FORMAT_VERSION)
                .epicId(epicId)
                .title("epic " + epicId)
                .createdAt(Instant.parse("2026-12-13T00:00:00Z"))
                .sources(List.of())
                .workstreams(List.of())
                .parallelizationScope(1)
                .autoStart(false)
                .overlapMaxFiles(0)
                .lifecycle(lifecycle)
                .terminalReason(lifecycle == Lifecycle.TERMINAL ? TerminalReason.COMPLETED : null)
                .build();
    }

    private Resolution resolve(String epicId) {
        return linkage.resolve(epicId, activeRoot, archivedRoot);
    }

    @Test
    @DisplayName("a plan without an epic id is not orchestrated")
    void notOrchestrated() {
        var resolution = resolve(null);

        assertAll("the not-orchestrated linkage",
                () -> assertEquals(State.NOT_ORCHESTRATED, resolution.state(), "a null epic id is not orchestrated"),
                () -> assertNull(resolution.epicId(), "the linkage names no epic"),
                () -> assertFalse(resolution.reachesAnInbox(), "a not-orchestrated plan reaches no inbox"));
    }

    @Test
    @DisplayName("an epic readable in the active root is orchestrated")
    void orchestrated() throws IOException {
        writeHeader(activeRoot.resolve("epic-live"), "epic-live", Lifecycle.ACTIVE);

        var resolution = resolve("epic-live");

        assertAll("the orchestrated linkage",
                () -> assertEquals(State.ORCHESTRATED, resolution.state(), "the active header is orchestrated"),
                () -> assertEquals(activeRoot.resolve("epic-live"), resolution.directory(),
                        "the linkage names the active directory"),
                () -> assertTrue(resolution.reachesAnInbox(), "an orchestrated plan reaches an inbox"));
    }

    @Test
    @DisplayName("an archived epic is detached and identified by its header, not its dated directory")
    void detachedByIdentity() throws IOException {
        writeHeader(archivedRoot.resolve("epic-gone-26-12-11"), "epic-gone", Lifecycle.TERMINAL);

        var resolution = resolve("epic-gone");

        assertAll("the detached linkage",
                () -> assertEquals(State.DETACHED, resolution.state(), "the archived header is detached"),
                () -> assertEquals("epic-gone", resolution.epicId(), "the plan keeps its origin epic id"),
                () -> assertEquals(archivedRoot.resolve("epic-gone-26-12-11"), resolution.directory(),
                        "the linkage names the archived snapshot the header identifies"),
                () -> assertFalse(resolution.reachesAnInbox(), "a detached plan reaches no inbox"));
    }

    @Test
    @DisplayName("an epic readable in neither root is indeterminate")
    void indeterminateWhenAbsent() {
        var resolution = resolve("epic-unknown");

        assertAll("the indeterminate linkage",
                () -> assertEquals(State.INDETERMINATE, resolution.state(), "an absent header is indeterminate"),
                () -> assertNull(resolution.directory(), "the linkage names no directory"),
                () -> assertTrue(resolution.reason().contains("epic-unknown"), "the reason names the epic"));
    }

    @Test
    @DisplayName("an unreadable header is indeterminate, never not orchestrated")
    void indeterminateWhenUnreadable() throws IOException {
        var directory = activeRoot.resolve("epic-broken");
        Files.createDirectories(directory);
        Files.writeString(directory.resolve("epic.json"), "not a header", UTF_8);

        var resolution = resolve("epic-broken");

        assertAll("the unreadable header",
                () -> assertEquals(State.INDETERMINATE, resolution.state(), "an unreadable header is indeterminate"),
                () -> assertTrue(resolution.reason().contains("unreadable"), "the reason names the unreadable header"));
    }

    @Test
    @DisplayName("an active directory holding another epic's header is indeterminate")
    void indeterminateOnIdentityMismatch() throws IOException {
        writeHeader(activeRoot.resolve("epic-claimed"), "epic-other", Lifecycle.ACTIVE);

        var resolution = resolve("epic-claimed");

        assertEquals(State.INDETERMINATE, resolution.state(), "another epic's header does not orchestrate the plan");
    }

    @Test
    @DisplayName("the resolver reads the header through the epic header store")
    void readsThroughTheStore() throws IOException {
        writeHeader(activeRoot.resolve("epic-store"), "epic-store", Lifecycle.DECOMPOSING);

        var resolution = resolve("epic-store");

        assertAll("the store read",
                () -> assertEquals(State.ORCHESTRATED, resolution.state(), "the stored header is readable"),
                () -> assertEquals(LandingDelivery.Linkage.ORCHESTRATED, resolution.landingLinkage(),
                        "the linkage maps onto the landing stores' vocabulary"));
    }

    @Test
    @DisplayName("the four states map onto the landing stores' four linkages by their wire names")
    void landingVocabulary() {
        assertAll("the vocabulary",
                () -> assertEquals(LandingDelivery.Linkage.values().length, State.values().length,
                        "both vocabularies hold four values"),
                () -> assertEquals(State.NOT_ORCHESTRATED.wireName(),
                        LandingDelivery.Linkage.NOT_ORCHESTRATED.wireName(), "not_orchestrated is one value"),
                () -> assertEquals(State.DETACHED.wireName(), LandingDelivery.Linkage.DETACHED.wireName(),
                        "detached is one value"),
                () -> assertEquals(State.INDETERMINATE.wireName(),
                        LandingDelivery.Linkage.INDETERMINATE.wireName(), "indeterminate is one value"),
                () -> assertEquals(State.ORCHESTRATED.wireName(), LandingDelivery.Linkage.ORCHESTRATED.wireName(),
                        "orchestrated is one value"));
    }
}
