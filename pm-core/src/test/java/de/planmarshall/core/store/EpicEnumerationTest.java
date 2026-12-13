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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.store.EpicEnumeration.Report;
import de.planmarshall.core.store.EpicHeader.Lifecycle;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The epic enumeration lists the epics of both roots and reports per root its existence, its scanned entries and the
 * directories it could not read, so "zero epics" differs from "root not scanned"; the sibling listing leaves out every
 * archived snapshot of the enumerating epic itself.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Epic enumeration")
class EpicEnumerationTest {

    @TempDir
    Path base;

    private Path activeRoot;
    private Path archivedRoot;
    private EpicEnumeration enumeration;

    @BeforeEach
    void createRoots() throws IOException {
        var project = CoreGenerators.lowerCaseWords(4, 12).next();
        activeRoot = base.resolve(".marshall").resolve("epics");
        archivedRoot = base.resolve(".marshall").resolve("archived-epics");
        Files.createDirectories(activeRoot);
        Files.createDirectories(archivedRoot);
        enumeration = new EpicEnumeration(new RecordingLockManager(), base, project);
    }

    private Report list() {
        return enumeration.list(activeRoot, archivedRoot);
    }

    @Test
    @DisplayName("both roots are listed with their scanned entries")
    void listsBothRoots() throws Exception {
        EpicLinkageTest.writeHeader(activeRoot.resolve("epic-one"), "epic-one", Lifecycle.ACTIVE);
        EpicLinkageTest.writeHeader(activeRoot.resolve("epic-two"), "epic-two", Lifecycle.DECOMPOSING);
        EpicLinkageTest.writeHeader(archivedRoot.resolve("epic-done-26-12-11"), "epic-done", Lifecycle.TERMINAL);

        var report = list();

        assertAll("the two roots",
                () -> assertEquals(activeRoot, report.active().root(), "the active root is reported"),
                () -> assertTrue(report.active().exists(), "the active root exists"),
                () -> assertEquals(2, report.active().listed().size(), "the active root lists its two epics"),
                () -> assertEquals(2L, report.active().entriesScanned(), "the active root scanned two entries"),
                () -> assertEquals(archivedRoot, report.archived().root(), "the archived root is reported"),
                () -> assertEquals(1, report.archived().listed().size(), "the archived root lists its one epic"),
                () -> assertEquals("epic-done", report.archived().listed().getFirst().epicId(),
                        "the archived epic is identified by its header"),
                () -> assertEquals(3, report.all().size(), "the enumeration holds every epic"));
    }

    @Test
    @DisplayName("a root that does not exist is reported as not scanned, not as zero epics")
    void absentRoot() {
        var report = enumeration.list(activeRoot, base.resolve("no-such-root"));

        assertAll("the absent root",
                () -> assertFalse(report.archived().exists(), "the absent root does not exist"),
                () -> assertTrue(report.archived().listed().isEmpty(), "the absent root lists nothing"),
                () -> assertEquals(0L, report.archived().entriesScanned(), "the absent root scanned nothing"));
    }

    @Test
    @DisplayName("a directory without a readable header is named and the others stay listed")
    void unreadableDirectory() throws Exception {
        EpicLinkageTest.writeHeader(activeRoot.resolve("epic-ok"), "epic-ok", Lifecycle.ACTIVE);
        Files.createDirectories(activeRoot.resolve("epic-empty"));

        var report = list();

        assertAll("the unreadable directory",
                () -> assertEquals(1, report.active().listed().size(), "the readable epic stays listed"),
                () -> assertEquals(1, report.active().unreadable().size(), "the empty directory is named"),
                () -> assertEquals(2L, report.active().entriesScanned(), "both entries are counted as scanned"));
    }

    @Test
    @DisplayName("an active directory holding another epic's header is named unreadable")
    void activeIdentityMismatch() throws Exception {
        EpicLinkageTest.writeHeader(activeRoot.resolve("epic-claimed"), "epic-other", Lifecycle.ACTIVE);

        var report = list();

        assertAll("the mismatch",
                () -> assertTrue(report.active().listed().isEmpty(), "another epic's header is not listed"),
                () -> assertEquals(1, report.active().unreadable().size(), "the directory is named unreadable"));
    }

    @Test
    @DisplayName("the sibling listing leaves out every archived snapshot of the enumerating epic")
    void siblingsLeaveOutOwnSnapshots() throws Exception {
        EpicLinkageTest.writeHeader(activeRoot.resolve("epic-self"), "epic-self", Lifecycle.ACTIVE);
        EpicLinkageTest.writeHeader(archivedRoot.resolve("epic-self-26-12-01"), "epic-self", Lifecycle.TERMINAL);
        EpicLinkageTest.writeHeader(archivedRoot.resolve("epic-self-26-12-11"), "epic-self", Lifecycle.TERMINAL);
        EpicLinkageTest.writeHeader(archivedRoot.resolve("epic-peer-26-12-01"), "epic-peer", Lifecycle.TERMINAL);

        var report = list();
        var siblings = report.siblings("epic-self");

        assertAll("the sibling listing",
                () -> assertEquals(4, report.all().size(), "the enumeration lists every snapshot"),
                () -> assertEquals(2, siblings.size(), "the siblings hold the self epic and the peer"),
                () -> assertTrue(siblings.stream().anyMatch(epic -> "epic-peer".equals(epic.epicId())),
                        "the peer stays a sibling"),
                () -> assertEquals(1, siblings.stream().filter(epic -> "epic-self".equals(epic.epicId())).count(),
                        "only the active self stays in the listing"));
    }

    @Test
    @DisplayName("every listed epic names its directory and lifecycle")
    void listedEpicCarriesItsDirectory() throws Exception {
        EpicLinkageTest.writeHeader(activeRoot.resolve("epic-full"), "epic-full", Lifecycle.ACTIVE);

        var listed = list().active().listed().getFirst();

        assertAll("the listed epic",
                () -> assertEquals(activeRoot.resolve("epic-full"), listed.directory(), "the directory is reported"),
                () -> assertEquals(Lifecycle.ACTIVE, listed.lifecycle(), "the lifecycle is reported"));
    }

    @Test
    @DisplayName("the sibling listing of an epic no snapshot names is the whole enumeration")
    void siblingsWithoutOwnSnapshots() throws Exception {
        EpicLinkageTest.writeHeader(activeRoot.resolve("epic-a"), "epic-a", Lifecycle.ACTIVE);

        List<EpicEnumeration.EpicSummary> siblings = list().siblings("epic-a");

        assertEquals(1, siblings.size(), "the active epic is its own listing");
    }
}
